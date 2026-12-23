;; Reference sheets for the V1's human-verified corpus (plan V5).
;;
;;   clojure -J-Xmx4g -M:sandbox:dev dev/reference/sheets.clj <out-dir> [<n>] [<seed>]
;;
;; For each guaranteed source format, <n> records (default 300) are drawn at
;; random (a seeded shuffle, default seed 20261223) from the campaign's
;; corpora of that format, and every fact Palomar states of each is written
;; as one row of <out-dir>/<format>.tsv: the record, the source field it was
;; read in (its tag, indicators and subfields as the source gives them, or
;; its element), the fact (its canonical field, its role or kind) and its
;; value. A person of the trade fills the last three columns: `verdict`
;; (`ok`, or the error class E1 to E4 of ADR 0079), and a remark. Every
;; target writes these facts or reports them lost (the fidelity audit
;; checks it), so a fact verified here is verified on every target.
;;
;; A format with fewer records than <n> in its corpora gives all of them.
;; <out-dir>/draw.edn records, per format, the corpora, the seed and the
;; records drawn, so the draw can be repeated.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.model :as model])

(def formats
  "Guaranteed source format -> its corpora (`target/corpora/<name>`) and how
   they are read."
  {"marc21"    {:corpora ["loc-marc21" "dnb-marc21"] :from :marc21 :opts {}}
   "unimarc"   {:corpora ["bnf-unimarc-bib"] :from :unimarc :opts {}}
   "intermarc" {:corpora ["bnf-intermarc-bib"] :from :intermarc :opts {}}
   "mods"      {:corpora ["loc-mods"] :from :mods :opts {}}
   "dc"        {:corpora ["hal-dc"] :from :oai :opts {:metadata-prefix "oai_dc"}}
   "lido"      {:corpora ["staedel-lido" "museum-digital-lido" "ycba-lido"] :from :oai :opts {:metadata-prefix "lido"}}
   "iiif"      {:corpora ["iiif-manifests"] :from :iiif :opts {}}})

(defn- source-key
  "As the campaign's: the OAI header identifier, else the record's id."
  [r]
  (or (get-in r [:provenance :source :oai :identifier]) (str (:id r))))

(defn- each-record
  "`(f corpus record)` for every record of corpus `c` a target describes (a
   MARC authority record is none, ADR 0088), read as `from`, page by page."
  [c from opts f]
  (let [dir (io/file "target/corpora" c)
        man (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)]
    (doseq [{:keys [file]} (:pages man)
            r (:records (try (convert/to-wemi from opts (slurp (io/file dir file))) (catch Throwable _ nil)))
            :when (not= :marc-authority (convert/resource-type r))]
      (f c r))))

(defn- cell [s] (-> (str s) (str/replace #"[\t\r\n]+" " ") str/trim))

(defn- locator-text
  "The source field a fragment's locator names, as the source gives it: a
   MARC field's tag, indicators and subfields; else its element and text."
  [loc]
  (cond
    (:subfields loc) (str (:tag loc) " " (:ind1 loc) (:ind2 loc) " "
                          (str/join " " (for [[c v] (:subfields loc)] (str "$" c " " v))))
    (:value loc)     (str (:tag loc) " " (:value loc))
    loc              (pr-str (dissoc loc :occurrence))
    :else            ""))

(defn- evidence-text
  "Where assertion `a` was read: the source fields its evidence names, else
   the rule that stated it (a Dublin Core element's mapping names it)."
  [frags a]
  (let [t (str/join " | " (distinct (remove str/blank? (for [e (model/evidence-of a)] (locator-text (:locator (frags (:fragment e))))))))]
    (if (str/blank? t)
      (if-let [r (get-in a [:provenance :rule])] (str "(" (if (keyword? r) (subs (str r) 1) r) ")") "")
      t)))

(def ^:private qualifiers
  "Canonical coords written as the qualifier of the fact they qualify, not as
   rows of their own."
  #{:canon/role :canon/subject-kind :canon/subject-relation :canon/subject-scheme
    :canon/subject-id :canon/subject-source :canon/lang :canon/note-kind :canon/note-label
    :canon/rights-scope :canon/agent-id})

(defn- rows
  "One row per canonical fact `record` states in force."
  [corpus record]
  (let [live  (remove model/out-of-force? (:assertions record))
        frags (into {} (map (juxt :id identity)) (:fragments record))
        by-s  (group-by :subject live)
        coord (fn [s p] (some #(when (= p (:predicate %)) (:value %)) (by-s s)))
        qual  (fn [s] (str/join " " (keep (fn [p] (when-let [v (coord s p)] (str (name p) "=" (if (keyword? v) (name v) v))))
                                          [:canon/role :canon/subject-kind :canon/subject-relation :canon/subject-scheme
                                           :canon/subject-id :canon/note-kind :canon/lang :canon/rights-scope])))]
    (for [a live
          :let [p (:predicate a) v (:value a)]
          :when (and (= "canon" (namespace p)) (string? v) (not (qualifiers p)))]
      [corpus (source-key record) (evidence-text frags a) (name p) (qual (:subject a)) v "" "" ""])))

(let [[out n seed] *command-line-args*
      n    (if n (parse-long n) 300)
      seed (if seed (parse-long seed) 20261223)
      draw (atom {})]
  (.mkdirs (io/file out))
  (doseq [[fmt {:keys [corpora from opts]}] (sort formats)]
    (let [keys   (atom [])
          _      (doseq [c corpora] (each-record c from opts (fn [c r] (swap! keys conj [c (source-key r)]))))
          all    (vec (sort (distinct @keys)))
          rnd    (java.util.Random. seed)
          picked (vec (take n (doto (java.util.ArrayList. ^java.util.Collection all) (java.util.Collections/shuffle rnd))))
          want   (set picked)
          header ["corpus" "notice" "champ source" "fait" "qualificatifs" "valeur" "verdict" "classe" "remarque"]
          found  (atom {})]
      (doseq [c corpora]
        (each-record c from opts (fn [c r] (when (contains? want [c (source-key r)]) (swap! found assoc [c (source-key r)] (vec (rows c r)))))))
      (with-open [w (io/writer (io/file out (str fmt ".tsv")))]
        (.write w (str "# Fiches de référence V1 (plan V5), format " fmt ", " (count picked) " notices tirées sur " (count all)
                       " (graine " seed ", corpus " (str/join ", " corpora) "). À remplir : verdict = ok ou erreur ; classe = E1 à E4 (ADR 0079).\n"))
        (.write w (str (str/join "\t" header) "\n"))
        (doseq [k picked row (get @found k)]
          (.write w (str (str/join "\t" (map cell row)) "\n"))))
      (swap! draw assoc fmt {:corpora corpora :seed seed :of (count all) :records picked})
      (println (format "%-10s %4d records of %5d" fmt (count picked) (count all)))))
  (spit (io/file out "draw.edn") (pr-str @draw))
  (shutdown-agents))
