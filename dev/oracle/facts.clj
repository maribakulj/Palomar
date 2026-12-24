;; Palomar's reading of a corpus, record by record, as the facts V5 compares
;; with an institution's own conversion of the same records.
;;
;;   clojure -J-Xmx3g -M:sandbox:dev dev/oracle/facts.clj <corpus-dir> <out.jsonl>
;;
;; One JSON line per record: {"key": the record's key in the source (the
;; MARC 001, the OAI identifier, the LIDO record id), "facts": [[field role
;; value] …]}, the canonical facts the fidelity audit compares
;; (`fidelity/canonical-facts`), with field and role as strings.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid])

(def ^:private spoke
  {"marc21" [:marc21 {}] "intermarc" [:intermarc {}] "unimarc" [:unimarc {}] "mods" [:mods {}]
   "oai" [:oai {:metadata-prefix "oai_dc"}] "oai-lido" [:oai {:metadata-prefix "lido"}] "iiif" [:iiif {}]})

(def ^:private facts
  (let [cf (var-get #'fid/canonical-facts)]
    (fn [r] (cf (remove #(= :retracted (:status %)) (:assertions r))))))

(defn- key-of
  "The record's key in its source: the value of the native field the
   record id was read from (MARC 001, MODS recordIdentifier), else the
   record id's name."
  [r]
  (or (some #(when (#{:marc21/f001 :intermarc/f001 :unimarc/f001 :mods/record-identifier} (:predicate %))
               (str (:value %)))
            (:assertions r))
      ;; a museum-digital object: its instance and number, as its JSON is named
      (some #(when (= :lido/record-link (:predicate %))
               (when-let [[_ host oid] (re-matches #"https?://([\w-]+)\.museum-digital\.(?:de|org)/object/(\d+)" (str (:value %)))]
                 (str host "-" oid)))
            (:assertions r))
      (name (:id r))))

(defn- s [x] (cond (keyword? x) (subs (str x) 1) (nil? x) nil (vector? x) (mapv s x) :else (str x)))

(let [[dir out] *command-line-args*
      man (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (spoke (:format man))]
  (with-open [w (io/writer out)]
    (doseq [{:keys [file]} (:pages man)
            :let [recs (try (:records (convert/to-wemi from opts (slurp (io/file dir file))))
                            (catch Exception e (binding [*out* *err*] (println file (ex-message e))) []))]
            r recs]
      (.write w (json/write-str {:key (key-of r) :id (s (:id r))
                                 :facts (sort-by str (for [[f ro v] (facts r)] [(s f) (s ro) (s v)]))}))
      (.write w "\n")))
  (shutdown-agents))
