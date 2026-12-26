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
;; the independent oracle (dev/campaign/oracle.py): one JSON line per record,
;; its source key (`source-key`) and its output.
;;
;; The audit judges the output the export writes: facts only, as convert
;; writes by default (`{:with-proposals? false}`). What the reading of the
;; source lost counts against the retention (ADR 0068): each row carries the
;; import losses about its record (`:ingest-lost`), and <out-dir>/<corpus>.pages.edn
;; the page's losses about no record (`:unattributed`).
;; The summary gives the descriptive retention beside it: the same, without
;; the facts of fields that describe the record or a copy (ADR 0091,
;; `palomar.retention`).
;; Every output of a perimeter target is checked against what every output is
;; (ADR 0081, `palomar.eval.output-invariants`): a row carries its first
;; violations as `:invariant-errors`, and the summary counts them.

(require '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[clojure.data.json :as json]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.diagnostics :as dx]
         '[palomar.eval.output-invariants :as inv]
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
   :record-checked (:record-checked a 0) :record-present (:record-present a 0)
   :unaccounted (count (:unaccounted a))
   :invented (count (:invented a))
   :rel-unaccounted (count (:unaccounted (:relations a)))
   :roles-unaccounted (count (:unaccounted (:roles a)))
   :roles-unchecked (boolean (:unchecked (:roles a)))
   :misattributed (count (:misattributed a))})

(defn- sample [a]
  (cond-> {}
    (seq (:unaccounted a)) (assoc :unaccounted (vec (take 3 (:unaccounted a))))
    (seq (:invented a)) (assoc :invented (vec (take 3 (:invented a))))
    (seq (:unaccounted (:relations a))) (assoc :rel (vec (take 3 (:unaccounted (:relations a)))))
    (seq (:unaccounted (:roles a))) (assoc :roles (vec (take 3 (:unaccounted (:roles a)))))
    (seq (:misattributed a)) (assoc :misattributed (vec (take 3 (:misattributed a))))))

(def proposals?
  "PROPOSALS=1: export and audit with the proposals, as the audit of a
   Palomar older than the review of 2026-12-20 can only do (`audit-record`
   of arity 3 observes the export with them): the same measure on both sides
   of a before/after comparison."
  (= "1" (System/getenv "PROPOSALS")))

(def export-opts
  "What the campaign exports and audits: the facts, as convert writes them,
   or with the proposals (`proposals?`)."
  {:with-proposals? proposals?})

(defn audit [to rec ingest]
  (if proposals?
    (fid/audit-record to rec ingest)
    (fid/audit-record to rec ingest export-opts)))

(defn import-losses
  "The import-edge losses of `ingest`."
  [ingest]
  (filter #(= :import (dx/loss-edge %)) (dx/losses ingest)))

(defn subjects-of
  "The subjects `rec` holds: its id, its fragments', its assertions'."
  [rec]
  (into #{(:id rec)} (concat (map :id (:fragments rec)) (map :subject (:assertions rec)))))

(defn source-key
  "The key the oracle finds a record by in the raw source, as the importer
   kept it: its OAI header identifier, else its MARC 001, else its LIDO
   record id."
  [rec]
  (or (get-in rec [:provenance :source :oai :identifier])
      (some (fn [p] (some #(when (and (= (:id rec) (:subject %)) (= p (:predicate %)) (string? (:value %))) (str/trim (:value %)))
                          (:assertions rec)))
            [:marc21/f001 :intermarc/f001 :unimarc/f001 :lido/lidoRecID])))

(defn run-record [w page rec ingest]
  (let [type (convert/resource-type rec)
        mine (subjects-of rec)
        lost (count (distinct (concat (filter #(contains? mine (:subject %)) (import-losses ingest))
                                      (fid/carried-import-losses rec))))]
    (doseq [to targets :when (convert/accepts? to type)]
      (let [t0  (System/nanoTime)
            exp (try (let [{:keys [output loss]} (convert/export-records to [rec] export-opts)]
                       ;; what every output is (ADR 0081)
                       {:bytes (count output) :losses (count loss) :blank (str/blank? output)
                        :invariants (when (inv/checked-targets to) (inv/errors to (str output)))})
                     (catch Throwable e {:error (short-ex e)}))
            t1  (System/nanoTime)
            aud (try (audit to rec ingest)
                     (catch Throwable e {:error (short-ex e)}))
            row (cond-> {:page page :record (:id rec) :key (source-key rec) :kind (:kind rec) :to to
                         :ingest-lost lost
                         :export-ms (/ (- t1 t0) 1e6) :audit-ms (ms t1)}
                  (:error exp) (assoc :export-error (:error exp))
                  (:bytes exp) (assoc :bytes (:bytes exp) :export-losses (:losses exp))
                  (seq (:invariants exp)) (assoc :invariant-errors (vec (take 3 (:invariants exp))))
                  (:error aud) (assoc :audit-error (:error aud))
                  (and (not (:error aud)) (not (:unchecked aud)))
                  (merge (counts aud)
                         ;; an empty output that reports every value lost is
                         ;; no conversion: it is counted apart, never faithful
                         {:verdict (let [v (fid/verdict aud)] (if (and (= :faithful v) (:blank exp)) :empty v))}
                         (let [s (sample aud)] (when (seq s) {:sample s})))
                  (:unchecked aud) (assoc :verdict :unchecked))]
        (.write w (pr-str row))
        (.write w "\n")))))

(defn dump-page
  "The published output (facts, as convert writes them by default) of each
   record of a page, per oracle target: one
   JSON line per record, `{\"key\": source-key, \"record\": id, \"output\":
   string}`, in <out>/out/<corpus>/<page>.<target>.jsonl."
  [out name file recs]
  (let [d (io/file out "out" name)]
    (.mkdirs d)
    (doseq [to [:dc :marc21 :mods :ntriples :linked-art]
            :let [rs (filter #(convert/accepts? to (convert/resource-type %)) recs)]
            :when (seq rs)]
      (with-open [w (io/writer (io/file d (str (str/replace file #"\.[a-z]+$" "") "." (clojure.core/name to) ".jsonl")))]
        (doseq [r rs]
          (let [o (try (:output (convert/export-records to [r] {:with-proposals? false})) (catch Throwable _ nil))]
            (when o
              (.write w (json/write-str {"key" (source-key r) "record" (str (:id r)) "output" o}))
              (.write w "\n"))))))))

(defn summarise
  "Per target: the verdicts, the export errors, and the retention, the
   present values over the checked ones plus what the reading of the source
   lost (each row's `:ingest-lost`, and the pages' losses about no record,
   `unattributed`), as `fidelity/audit` reckons it (ADR 0068)."
  [rows unattributed]
  (for [[to rs] (sort-by key (group-by :to rows))]
    (let [n   (count rs)
          sum #(reduce + (keep % rs))
          vs  (frequencies (map #(or (:verdict %) (when (:audit-error %) :audit-error)) rs))
          den (+ (sum :checked) (sum :ingest-lost) unattributed)]
      {:to to :n n
       :verdicts vs
       :export-errors (count (filter :export-error rs))
       :invariant-errors (count (filter :invariant-errors rs))
       :checked (sum :checked) :present (sum :present) :ingest-lost (+ (sum :ingest-lost) unattributed)
       :retention (when (pos? den) (double (/ (sum :present) den)))
       ;; the same, without the facts of fields that describe the record or
       ;; a copy (ADR 0091); what the reading lost counts as descriptive
       :descriptive-retention (let [d (- den (sum :record-checked))]
                                (when (pos? d) (double (/ (- (sum :present) (sum :record-present)) d))))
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
      pages  (atom [])
      seen   (atom 0)
      t0     (System/nanoTime)]
  (with-open [w (io/writer rows-f)]
    (doseq [{:keys [file]} (:pages man) :while (< @seen mx)]
      (let [src (slurp (io/file dir file))
            imp (try (convert/to-wemi from opts src)
                     (catch Throwable e (swap! errs conj {:page file :import-error (short-ex e)}) nil))]
        (when (and imp (System/getenv "DUMP"))
          (dump-page out name file (take (- mx @seen) (:records imp))))
        (when imp
          (let [subs (into #{} (mapcat subjects-of) (:records imp))
                ls   (import-losses (:ingest imp))]
            (swap! pages conj {:page file :records (count (:records imp)) :ingest-lost (count ls)
                               :unattributed (count (remove #(contains? subs (:subject %)) ls))
                               ;; records not converted, and repeats written once (ADR 0122, 0127)
                               :unidentified (count (:unidentified imp))
                               :collisions (reduce + (map (comp count :at) (:collisions imp)))
                               :repeats (count (:repeats imp))})))
        (when (and imp (empty? (:records imp)))
          (swap! errs conj {:page file :import-error "no record"}))
        ;; the records of a page are run in parallel and their rows written
        ;; in the page's order: the rows are those of a sequential run
        (let [recs (take (- mx @seen) (:records imp))]
          (swap! seen + (count recs))
          (doseq [[rec rows err] (pmap (fn [rec]
                                         (let [sw (java.io.StringWriter.)]
                                           (try (run-record sw file rec (:ingest imp)) [rec (str sw) nil]
                                                (catch Throwable e [rec (str sw) (short-ex e)]))))
                                       recs)]
            (.write w ^String rows)
            (when err (swap! errs conj {:page file :record (:id rec) :error err})))))))
  (spit (io/file out (str name ".errors.edn")) (pr-str @errs))
  (spit (io/file out (str name ".pages.edn")) (pr-str @pages))
  (let [rows (with-open [r (io/reader rows-f)] (doall (map edn/read-string (line-seq r))))
        summ (summarise rows (reduce + (map :unattributed @pages)))]
    (spit (io/file out (str name ".summary.edn")) (pr-str {:source name :from from :records @seen
                                                           :errors (count @errs) :seconds (/ (ms t0) 1000)
                                                           :targets (vec summ)}))
    (println (format "%s (%s): %d records, %d import errors, %.0f s" name (clojure.core/name from) @seen (count @errs) (/ (ms t0) 1000)))
    (doseq [{:keys [to n verdicts export-errors invariant-errors retention descriptive-retention reported-share ms-per-record]} summ]
      (println (format "  %-17s n=%-5d %-60s exp-err=%-3d inv-err=%-3d retention=%s descriptive=%s reported=%s %.1f ms/rec"
                       (clojure.core/name to) n (pr-str verdicts) export-errors invariant-errors
                       (if retention (format "%.3f" retention) "-")
                       (if descriptive-retention (format "%.3f" descriptive-retention) "-")
                       (if reported-share (format "%.3f" reported-share) "-")
                       ms-per-record)))))
(shutdown-agents)
