;; Palomar's reading of a corpus, record by record, as the facts V5 compares
;; with an institution's own conversion of the same records.
;;
;;   clojure -J-Xmx3g -M:sandbox:dev dev/oracle/facts.clj <corpus-dir> <out.jsonl> [<target>]
;;
;; With a <target> (dc, mods or marc21), the facts are those of Palomar's
;; output, not of its reading: each record is written to the target as
;; `convert` writes it, and the output is read back with Palomar's reader
;; of that format. The comparison then judges what Palomar publishes,
;; apart from what it reads (review of 2026-12-26, point 6). A record the
;; target cannot write has no facts, and "refused" true.
;;
;; One JSON line per record: {"key": the record's key in the source (the
;; MARC 001, the OAI identifier, the LIDO record id), "facts": [[field role
;; value] …]}, the canonical facts the fidelity audit compares
;; (`fidelity/canonical-facts`), with field and role as strings, and
;; "known": every other string value Palomar holds of the record (its
;; native values) or reports it did not read (its import losses), which a
;; fact the institution writes and Palomar does not is to be found among.
;; An agent's role is the one Dublin Core and MODS write it in
;; (`agents/written-role`, ADR 0119): a creator by its field whose every
;; coded function denies it created is a contributor.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid]
         '[palomar.plugins.agents :as agents])

(def ^:private spoke
  {"marc21" [:marc21 {}] "intermarc" [:intermarc {}] "unimarc" [:unimarc {}] "mods" [:mods {}]
   "oai" [:oai {:metadata-prefix "oai_dc"}] "oai-lido" [:oai {:metadata-prefix "lido"}] "iiif" [:iiif {}]})

(def ^:private facts
  (let [cf (var-get #'fid/canonical-facts)]
    (fn [r]
      ;; the roles each name and field role is written in
      (let [written (reduce (fn [m o] (update m [(:name o) (:role o)] (fnil conj #{}) (agents/written-role o)))
                            {} (agents/occurrences r))]
        (distinct
         (for [[f ro v :as fact] (cf (remove #(= :retracted (:status %)) (:assertions r)))
               w (if (= :canon/agent f) (get written [v ro] #{ro}) [ro])]
           (if (= :canon/agent f) [f w v] fact)))))))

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

(def ^:private reread-opts {:dc {:record-id :oracle/output} :mods {} :marc21 {}})

(defn- output-facts
  "The facts of record `r` as target `via` writes it and Palomar reads it
   back, or nil when the target writes nothing of it."
  [via r]
  (let [{:keys [output written]} (convert/export-records via [r])]
    (when (pos? written)
      (when-let [back (first (:records (convert/to-wemi via (reread-opts via) output)))]
        (facts back)))))

(let [[dir out via] *command-line-args*
      via (some-> via keyword)
      _   (when (and via (not (reread-opts via))) (throw (ex-info (str "no reader for " via) {:via via})))
      man (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (spoke (:format man))]
  (with-open [w (io/writer out)]
    (doseq [{:keys [file]} (:pages man)
            :let [res  (try (convert/to-wemi from opts (slurp (io/file dir file)))
                            (catch Exception e (binding [*out* *err*] (println file (ex-message e))) {}))
                  ;; the import losses: the batch's and each record's own
                  lost (group-by :subject (filter #(some? (get-in % [:detail :loss/value]))
                                                  (concat (:ingest res) (mapcat :diagnostics (:records res)))))]
            r (:records res)
            :let [fs (if via (output-facts via r) (facts r))]]
      (.write w (json/write-str {:key (key-of r) :id (s (:id r))
                                 :refused (boolean (and via (nil? fs)))
                                 :facts (sort-by str (for [[f ro v] fs] [(s f) (s ro) (s v)]))
                                 :known (sort (distinct (concat (keep #(when (and (string? (:value %)) (not= "canon" (namespace (:predicate %))))
                                                                         (:value %))
                                                                      (:assertions r))
                                                                 ;; a structured value (a MODS name and its role)
                                                                 ;; by its strings
                                                                (keep #(let [v (get-in % [:detail :loss/value])]
                                                                         (cond (string? v) v
                                                                               (map? v) (clojure.string/join " " (filter string? (vals v)))))
                                                                      (lost (:id r))))))}))
      (.write w "\n")))
  (shutdown-agents))
