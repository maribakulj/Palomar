;; Where the losses are: each value the audit finds reported lost, by its
;; field and its class (plan L0).
;;
;;   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/losses.clj <corpus-dir> <max-records> <out.edn> [<target>…]
;;
;; Each record of the corpus (its first <max-records>) is audited as the
;; campaign audits it (facts only) for each target that describes it,
;; default marc21 mods dc ntriples linked-art. Each value the audit finds
;; reported lost is counted under its target, its field and its class:
;;
;; - :record  a field that describes the record or a copy (ADR 0091,
;;            `palomar.retention/record-field?`);
;; - :written-elsewhere  a canonical field, or a native field a mapping
;;            lifts to one, that this target does not write;
;; - :unread  any other native field: no mapping reads it to the floor.
;;
;; <out.edn> gets the whole tally `{[target field class cause] n}` and the
;; totals per target; stdout the share of each class and the 15 fields that
;; lose the most per class.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid]
         '[palomar.plugins.export-coverage :as cov]
         '[palomar.retention :as retention])

(def format->spoke
  {"intermarc" [:intermarc {}] "unimarc" [:unimarc {}] "marc21" [:marc21 {}] "mods" [:mods {}]
   "oai" [:oai {:metadata-prefix "oai_dc"}] "oai-lido" [:oai {:metadata-prefix "lido"}] "iiif" [:iiif {}]})

(defn klass [p]
  (cond (retention/record-field? p)                                 :record
        (or (= "canon" (namespace p)) (contains? cov/native-targets p)) :written-elsewhere
        :else                                                        :unread))

(let [[dir mx out & tos] *command-line-args*
      mx      (parse-long mx)
      targets (if (seq tos) (mapv keyword tos) [:marc21 :mods :dc :ntriples :linked-art])
      man     (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (format->spoke (:format man))
      tally   (atom {})
      totals  (atom {})
      seen    (atom 0)]
  (doseq [{:keys [file]} (:pages man) :while (< @seen mx)]
    (let [{:keys [records ingest]} (try (convert/to-wemi from opts (slurp (io/file dir file)))
                                        ;; a page that does not import is counted by run.clj as an import error
                                        (catch Exception _ nil))]
      (doseq [rec records :while (< @seen mx)]
        (swap! seen inc)
        (doseq [to targets :when (convert/accepts? to (convert/resource-type rec))]
          (let [a (fid/audit-record to rec ingest {:with-proposals? false})]
            (swap! totals update to #(merge-with + % (select-keys a [:checked :present :reported :record-checked :record-present])))
            (doseq [[[p cause] n] (:lost-fields a)]
              (swap! tally update [to p (klass p) cause] (fnil + 0) n)))))))
  (spit out (pr-str {:source (:source man) :records @seen :totals @totals :tally @tally}))
  (println (format "%s: %d records" (:source man) @seen))
  (doseq [to targets :let [t (get @totals to)] :when t]
    (let [rows (for [[[to2 p k _] n] @tally :when (= to2 to)] [p k n])
          lost (reduce + (map #(nth % 2) rows))
          by   (reduce (fn [m [_ k n]] (update m k (fnil + 0) n)) {} rows)
          {:keys [raw descriptive]} (retention/retention t)]
      (println (format "  %-11s checked=%d present=%d lost=%d retention=%.3f descriptive=%.3f  %s"
                       (name to) (:checked t) (:present t) lost (or raw 0.0) (or descriptive 0.0)
                       (str/join " " (for [k [:record :written-elsewhere :unread]]
                                       (format "%s=%.0f%%" (name k) (* 100.0 (/ (get by k 0) (max 1 lost))))))))
      (doseq [k [:written-elsewhere :unread]]
        (println (format "    %-18s %s" (name k)
                         (->> rows (filter #(= k (second %)))
                              (reduce (fn [m [p _ n]] (update m p (fnil + 0) n)) {})
                              (sort-by (comp - val)) (take 15)
                              (map (fn [[p n]] (str (subs (str p) 1) " " n))) (str/join ", ")))))))
  (shutdown-agents))
