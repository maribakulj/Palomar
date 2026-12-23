;; Mutation bench for the fidelity audit (ADR 0065).
;;
;; Each mutation wraps one exporter's renderer with a deliberate, semantically
;; wrong rewrite of its output. A sound audit must flag every one of them
;; (verdict :flagged). A mutation the audit lets through as :faithful is a
;; blind spot. Run from the repository root:
;;
;;   clojure -M:sandbox:dev dev/audit-2026-12-17/mutations.clj
;;
;; Prints one line per mutation: target, mutation, whether the output changed,
;; the verdict on the honest exporter and on the mutated one.

(require '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid])

(def fixtures
  {:intermarc "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"
   :lido      "test/fixtures/documentary/lido/staedel-lido-wrap.xml"
   :iiif      "test/fixtures/documentary/iiif/manifest_book_simple.json"})

(def marc21-src
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<controlfield tag=\"008\">850101s1862    fr            000 1 fre d</controlfield>"
       "<datafield tag=\"041\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">fre</subfield></datafield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Hugo, Victor</subfield><subfield code=\"d\">1802-1885</subfield><subfield code=\"e\">author</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Les misérables</subfield><subfield code=\"b\">roman</subfield></datafield>"
       "<datafield tag=\"246\" ind1=\"3\" ind2=\" \"><subfield code=\"a\">Misérables</subfield></datafield>"
       "<datafield tag=\"264\" ind1=\" \" ind2=\"1\"><subfield code=\"a\">Paris</subfield><subfield code=\"b\">Pagnerre</subfield><subfield code=\"c\">1862</subfield></datafield>"
       "<datafield tag=\"500\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Édition originale.</subfield></datafield>"
       "<datafield tag=\"600\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Zola, Émile</subfield></datafield>"
       "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Bayard, Émile</subfield><subfield code=\"e\">illustrator</subfield></datafield>"
       "</record>"))

(defn records [from]
  (:records (convert/to-wemi from {} (if (= :marc21 from) marc21-src (slurp (fixtures from))))))

(defn swap [s a b] (-> s (str/replace a "\u0000") (str/replace b a) (str/replace "\u0000" b)))

(defn first-match [re s] (second (re-find re s)))

(def mutations
  "[source target name rewrite] — rewrite: output string -> output string."
  [;; --- XML record targets: re-import audit (decision 6) ---
   [:marc21 :dc "creator also written as subject"
    (fn [s] (if-let [c (first-match #"<dc:creator>([^<]+)</dc:creator>" s)]
              (str/replace s "</metadata>" (str "  <dc:subject>" c "</dc:subject>\n</metadata>")) s))]
   [:marc21 :dc "creator demoted to contributor"
    (fn [s] (str/replace s "dc:creator" "dc:contributor"))]
   [:marc21 :dc "subject promoted to creator"
    (fn [s] (str/replace s "dc:subject" "dc:creator"))]
   [:marc21 :dc "date moved to coverage"
    (fn [s] (str/replace s "dc:date" "dc:coverage"))]
   [:marc21 :marc21 "main entry 100 moved to added entry 700"
    (fn [s] (str/replace s "tag=\"100\"" "tag=\"700\""))]
   [:marc21 :marc21 "title proper 245 written as variant 246"
    (fn [s] (str/replace s "tag=\"245\"" "tag=\"246\""))]
   [:marc21 :marc21 "illustrator 700 promoted to main entry 100"
    (fn [s] (-> s (swap "tag=\"100\"" "tag=\"700\"")))]
   [:marc21 :marc21 "author duplicated as subject 600"
    (fn [s] (if-let [f (first-match #"(<datafield tag=\"100\".*?</datafield>)" s)]
              (str/replace s "</record>" (str (str/replace f "tag=\"100\"" "tag=\"600\"") "\n</record>")) s))]
   [:marc21 :mods "author role term changed to illustrator"
    (fn [s] (str/replace s #"<roleTerm([^>]*)>[^<]*</roleTerm>" "<roleTerm$1>ill</roleTerm>"))]
   [:marc21 :mods "author name typed as subject"
    (fn [s] (if-let [n (first-match #"<namePart>([^<]+)</namePart>" s)]
              (str/replace s "</mods>" (str "  <subject><name><namePart>" n "</namePart></name></subject>\n</mods>")) s))]
   [:marc21 :mods "title written as alternative title"
    (fn [s] (str/replace-first s "<titleInfo>" "<titleInfo type=\"alternative\">"))]
   ;; --- RDF targets: graph audit ---
   [:marc21 :ntriples "language tag changed"
    (fn [s] (str/replace s #"\"@fr" "\"@en"))]
   [:marc21 :ntriples "language tag dropped"
    (fn [s] (str/replace s #"\"@[a-z-]+" "\""))]
   [:marc21 :ntriples "typed literal made plain"
    (fn [s] (str/replace s #"\"\^\^<[^>]+>" "\""))]
   [:marc21 :ntriples "one triple duplicated onto another subject"
    (fn [s] (let [ls (str/split-lines s)
                  lit (first (filter #(re-find #"P190" %) ls))
                  other (first (filter #(and (re-find #"F1_Work" %) (re-find #"rdf-syntax-ns#type" %)) ls))]
              (if (and lit other)
                (str (str/trimr s) "\n" (first (str/split other #" ")) " " (str/join " " (rest (str/split lit #" "))) "\n")
                s)))]
   [:intermarc :turtle "a Work's creation event re-attributed (P14 target swapped)"
    (fn [s] (let [ps (distinct (re-seq #"crm:P14_carried_out_by <[^>]+>" s))]
              (if (<= 2 (count ps)) (swap s (first ps) (second ps)) s)))]
   [:intermarc :jsonld "language tag changed"
    (fn [s] (str/replace s "\"@language\":\"fr\"" "\"@language\":\"en\""))]
   ;; --- IIIF ---
   [:iiif :iiif "label and summary swapped"
    (fn [s] (swap s "\"label\"" "\"summary\""))]
   [:iiif :iiif "metadata label/value pairs crossed"
    (fn [s] (let [vs (re-seq #"\"value\":\{[^}]*\}" s)]
              (if (<= 2 (count vs)) (swap s (first vs) (second vs)) s)))]
   ;; --- Linked Art ---
   [:lido :linked-art "maker also written as what the image is about"
    (fn [s] (let [m (first-match #"\"carried_out_by\":\[(\{[^\]]*?\})\]" s)]
              (if m (str/replace-first s "\"about\":[" (str "\"about\":[" m ",")) s)))]
   [:lido :linked-art "production dates swapped (begin/end)"
    (fn [s] (swap s "begin_of_the_begin" "end_of_the_end"))]
   [:lido :linked-art "title written as a note (identified_by → referred_to_by)"
    (fn [s] (str/replace-first s "\"identified_by\"" "\"referred_to_by\""))]])

(def real (var-get #'palomar.convert/exporters))

(defn audit [to recs]
  (let [per (map #(fid/audit-record to %) recs)
        sum (fn [k] (reduce + (keep k per)))]
    {:verdict (fid/verdict {:unaccounted (mapcat :unaccounted per)
                            :invented (mapcat :invented per)
                            :relations {:unaccounted (mapcat (comp :unaccounted :relations) per)}
                            :roles {:unaccounted (mapcat (comp :unaccounted :roles) per)}})
     :checked (sum :checked) :present (sum :present) :reported (sum :reported)}))

(println "source\ttarget\tmutation\tchanged\thonest\tmutated")
(doseq [[from to nm f] mutations]
  (let [recs   (records from)
        f      (fn [s] (try (f s) (catch Exception _ s)))
        honest (audit to recs)
        out0   (:output (convert/export-records to recs {:with-proposals? true}))]
    (with-redefs [palomar.convert/exporters (update-in real [to :render] (fn [r] (comp f r)))]
      (let [out1 (:output (convert/export-records to recs {:with-proposals? true}))
            bad  (try (audit to recs) (catch Exception e {:verdict (keyword (str "audit-threw: " (ex-message e)))}))]
        (println (str/join "\t" [(name from) (name to) nm (not= out0 out1) (name (:verdict honest)) (name (:verdict bad))]))))))
(shutdown-agents)
