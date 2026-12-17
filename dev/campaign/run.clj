;; Scale campaign: every harvested corpus through every target that accepts it.
;;
;;   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/run.clj <corpus-dir> [<max-records>] [<out-dir>]
;;
;; <corpus-dir> is one directory written by dev/campaign/harvest.py (its
;; manifest.json names the format). For each page: import (to-wemi), then for
;; each record and each target that accepts it: the fidelity audit of that
;; record (palomar.fidelity/audit-record) and the plain export convert writes
;; (no proposals), each timed, each exception caught. One EDN map per
;; (record, target) goes to <out-dir>/<corpus>.edn, the import failures to
;; <out-dir>/<corpus>.errors.edn, and a summary per target to stdout. With
;; DUMP=1 in the environment, the published output of each page and target
;; (convert's export, no proposals) is written to <out-dir>/out/<corpus>/, for
;; the independent oracle (dev/campaign/oracle.py).

(require '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[clojure.data.json :as json]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid])

(def format->spoke
  {"intermarc" [:intermarc {}]
   "unimarc"   [:unimarc {}]
   "marc21"    [:marc21 {}]
   "mods"      [:mods {}]
   "oai"       [:oai {:metadata-prefix "oai_dc"}]
   "oai-lido"  [:oai {:metadata-prefix "lido"}]
   "iiif"      [:iiif {}]
   "ead"       [:ead {}]
   "eac-cpf"   [:eac-cpf {}]
   "lido"      [:lido {}]})

(def targets (sort (disj (convert/target-formats) :edn)))

(defn ms [t0] (/ (- (System/nanoTime) t0) 1e6))

(defn- short-ex [e]
  (let [m (or (ex-message e) (str (class e)))]
    (str (.getSimpleName (class e)) ": " (subs m 0 (min 300 (count m))))))

(defn- counts [a]
  {:checked (:checked a) :present (:present a) :reported (:reported a)
   :unaccounted (count (:unaccounted a))
   :invented (count (:invented a))
   :rel-unaccounted (count (:unaccounted (:relations a)))
   :roles-unaccounted (count (:unaccounted (:roles a)))
   :roles-unchecked (boolean (:unchecked (:roles a)))})

(defn- sample [a]
  (cond-> {}
    (seq (:unaccounted a)) (assoc :unaccounted (vec (take 3 (:unaccounted a))))
    (seq (:invented a)) (assoc :invented (vec (take 3 (:invented a))))
    (seq (:unaccounted (:relations a))) (assoc :rel (vec (take 3 (:unaccounted (:relations a)))))
    (seq (:unaccounted (:roles a))) (assoc :roles (vec (take 3 (:unaccounted (:roles a)))))))

(defn run-record [w page rec ingest]
  (let [type (convert/resource-type rec)]
    (doseq [to targets :when (convert/accepts? to type)]
      (let [t0  (System/nanoTime)
            exp (try (let [{:keys [output loss]} (convert/export-records to [rec] {})]
                       {:bytes (count output) :losses (count loss)})
                     (catch Throwable e {:error (short-ex e)}))
            t1  (System/nanoTime)
            aud (try (fid/audit-record to rec ingest)
                     (catch Throwable e {:error (short-ex e)}))
            row (cond-> {:page page :record (:id rec) :kind (:kind rec) :to to
                         :export-ms (/ (- t1 t0) 1e6) :audit-ms (ms t1)}
                  (:error exp) (assoc :export-error (:error exp))
                  (:bytes exp) (assoc :bytes (:bytes exp) :export-losses (:losses exp))
                  (:error aud) (assoc :audit-error (:error aud))
                  (and (not (:error aud)) (not (:unchecked aud)))
                  (merge (counts aud) {:verdict (fid/verdict aud)} (let [s (sample aud)] (when (seq s) {:sample s})))
                  (:unchecked aud) (assoc :verdict :unchecked))]
        (.write w (pr-str row))
        (.write w "\n")))))

(defn dump-page [out name file recs]
  (let [d (io/file out "out" name)]
    (.mkdirs d)
    (doseq [to [:dc :marc21 :mods :ntriples :linked-art]
            :let [rs (filter #(convert/accepts? to (convert/resource-type %)) recs)]
            :when (seq rs)]
      (try (spit (io/file d (str (str/replace file #"\.[a-z]+$" "") "." (clojure.core/name to)))
                 (:output (convert/export-records to rs {})))
           (catch Throwable _ nil)))))

(defn summarise [rows]
  (for [[to rs] (sort-by key (group-by :to rows))]
    (let [n   (count rs)
          sum #(reduce + (keep % rs))
          vs  (frequencies (map #(or (:verdict %) (when (:audit-error %) :audit-error)) rs))]
      {:to to :n n
       :verdicts vs
       :export-errors (count (filter :export-error rs))
       :retention (let [c (sum :checked)] (when (pos? c) (double (/ (sum :present) c))))
       :reported-share (let [c (sum :checked)] (when (pos? c) (double (/ (sum :reported) c))))
       :ms-per-record (double (/ (sum :export-ms) (max 1 n)))
       :audit-ms-per-record (double (/ (sum :audit-ms) (max 1 n)))})))

(let [[dir mx out] *command-line-args*
      mx     (if mx (parse-long mx) Long/MAX_VALUE)
      out    (or out "target/campaign")
      man    (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (format->spoke (:format man))
      name   (:source man)
      _      (.mkdirs (io/file out))
      rows-f (io/file out (str name ".edn"))
      errs   (atom [])
      seen   (atom 0)
      t0     (System/nanoTime)]
  (with-open [w (io/writer rows-f)]
    (doseq [{:keys [file]} (:pages man) :while (< @seen mx)]
      (let [src (slurp (io/file dir file))
            imp (try (convert/to-wemi from opts src)
                     (catch Throwable e (swap! errs conj {:page file :import-error (short-ex e)}) nil))]
        (when (and imp (System/getenv "DUMP"))
          (dump-page out name file (take (- mx @seen) (:records imp))))
        (when (and imp (empty? (:records imp)))
          (swap! errs conj {:page file :import-error "no record"}))
        (doseq [rec (:records imp) :while (< @seen mx)]
          (swap! seen inc)
          (try (run-record w file rec (:ingest imp))
               (catch Throwable e (swap! errs conj {:page file :record (:id rec) :error (short-ex e)})))))))
  (spit (io/file out (str name ".errors.edn")) (pr-str @errs))
  (let [rows (with-open [r (io/reader rows-f)] (doall (map edn/read-string (line-seq r))))
        summ (summarise rows)]
    (spit (io/file out (str name ".summary.edn")) (pr-str {:source name :from from :records @seen
                                                          :errors (count @errs) :seconds (ms t0)
                                                          :targets (vec summ)}))
    (println (format "%s (%s): %d records, %d import errors, %.0f s" name (clojure.core/name from) @seen (count @errs) (/ (ms t0) 1000)))
    (doseq [{:keys [to n verdicts export-errors retention reported-share ms-per-record]} summ]
      (println (format "  %-17s n=%-5d %-60s exp-err=%-3d retention=%s reported=%s %.1f ms/rec"
                       (clojure.core/name to) n (pr-str verdicts) export-errors
                       (if retention (format "%.3f" retention) "-") (if reported-share (format "%.3f" reported-share) "-")
                       ms-per-record)))))
(shutdown-agents)
