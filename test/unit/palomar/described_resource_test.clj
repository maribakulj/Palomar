(ns palomar.described-resource-test
  "What the RDF view and Linked Art say of the resource a MARC record
   describes: its language, its statements, its agents and their functions,
   its class and its label (ADR 0198, 0199, 0200), and that the fidelity audit
   refuses an output that says one of them of the wrong node, in the wrong
   function or as the wrong thing."
  (:require [clojure.data.json :as json]
            [clojure.set :as set]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]
            [palomar.plugins.content :as content]
            [palomar.plugins.contributions :as contributions]
            [palomar.plugins.lrmoo.description :as description]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.linked-art :as linked-art]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.statements :as statements]))

(defn- sf [[c v]] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>"))

(defn- marc
  "A MarcXchange record of `format` with `leader` and `fields`, each `[tag
   code value ..]`."
  [format leader fields]
  (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" format "\" id=\"ark:/12148/cb00000001x\" type=\"Bibliographic\">"
       "<mxc:leader>" leader "</mxc:leader>"
       "<mxc:controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cb00000001x</mxc:controlfield>"
       (str/join (for [[tag & cvs] fields]
                   (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">" (str/join (map sf (partition 2 cvs))) "</mxc:datafield>")))
       "</mxc:record>"))

(defn- intermarc [type fields]
  (first (:records (convert/to-wemi :intermarc {} (marc "Intermarc" (str "00842c0 m 22000272  45" type " ") fields)))))

(defn- unimarc [type fields]
  (first (:records (convert/to-wemi :unimarc {} (marc "Unimarc" (str "00000n" type "m  2200000   450 ") fields)))))

(def ^:private text-fields
  [["041" "a" "fre" "c" "eng"]
   ["051" "a" "txt"]
   ["100" "a" "Durand" "m" "Paul" "d" "1901-1970" "4" "0070"]
   ["245" "a" "Le titre" "d" "Texte imprimé" "e" "le sous-titre" "f" "Paul Durand" "g" "préface de Jean Petit"]
   ["250" "a" "2e édition"]
   ["260" "a" "Paris" "c" "Éditions du Sud" "d" "1950"]
   ["280" "a" "200 p." "d" "20 cm"]
   ["295" "a" "La collection" "v" "12"]
   ["700" "a" "Petit" "m" "Jean" "4" "0550"]
   ["700" "a" "Legrand" "m" "Anne" "d" "19..-...." "4" "4010"]
   ["700" "a" "Dubois" "m" "Marie" "d" "19..-1990?"]])

(def ^:private text-record (delay (intermarc "a" text-fields)))

(def ^:private own-record
  "The same record of a text that is its author's own, no translation."
  (delay (intermarc "a" (assoc text-fields 0 ["041" "a" "fre"]))))

(defn- triples [record] (export/triples record))

(defn- value [t] (if (map? t) (or (:iri t) (:lit t)) t))

(defn- objects
  "The objects of property `p` (a local name) in `ts`, of subject `s` when given."
  ([ts p] (for [[_ q o] ts :when (str/ends-with? (str (value q)) (str "/" p))] (value o)))
  ([ts s p] (for [[s' q o] ts :when (and (= s (value s')) (str/ends-with? (str (value q)) (str "/" p)))] (value o))))

(defn- subjects-with [ts p o] (for [[s q o'] ts :when (and (= o (value o')) (str/ends-with? (str (value q)) (str "/" p)))] (value s)))

(defn- strings-of [ts node] (for [i (objects ts node "P1_is_identified_by") c (objects ts i "P190_has_symbolic_content")] c))

(defn- statements-by-type [ts node]
  (into {} (for [s (objects ts node "P67i_is_referred_to_by")]
             [(first (strings-of ts (first (objects ts s "P2_has_type")))) (first (objects ts s "P190_has_symbolic_content"))])))

(deftest the-fixture-leader-says-its-type
  (is (= :txt (content/leader-type @text-record)))
  (is (= #{:txt} (content/types @text-record))))

(deftest the-language-is-the-expression-s
  (let [ts    (triples @text-record)
        expr  (export/entity-iri (:id (first (view/expressions @text-record))))]
    (testing "the language of the text, not the original's of a translation (041 $c)"
      (is (= ["http://id.loc.gov/vocabulary/iso639-2/fre"] (objects ts "P72_has_language")))
      (is (= ["http://id.loc.gov/vocabulary/iso639-2/fre"] (objects ts expr "P72_has_language"))))
    (testing "its code identifies it"
      (is (= ["fre"] (strings-of ts "http://id.loc.gov/vocabulary/iso639-2/fre"))))
    (testing "the original's language is no loss: a text says it"
      (is (not-any? #(= :intermarc/f041_c (dx/loss-source-field %)) (export/export-losses @text-record))))
    (testing "a code that names no language states none, and one the list does not have is Palomar's node"
      (is (nil? (description/language "zxx")))
      (is (nil? (:iri (description/language "qaa"))))
      (is (= ["qaa"] (:identifiers (description/language "qaa")))))))

(deftest the-statements-refer-to-the-manifestation
  (let [ts    (triples @text-record)
        manif (export/entity-iri (:id (first (view/manifestations @text-record))))]
    (is (= {"Statement of Responsibility" "Paul Durand ; préface de Jean Petit"
            "Edition Statement"           "2e édition"
            "Publication Statement"       "Paris : Éditions du Sud, 1950"
            "Physical Statement"          "200 p. ; 20 cm"
            "Series Statement"            "La collection ; 12"
            "Language of the Original"    "anglais"
            "Provenance Statement"        "Ancien possesseur : Legrand, Anne (19..-....)"}
           (statements-by-type ts manif)))
    (testing "the whole title is a second name of the Manifestation"
      (is (set/subset? #{"Le titre" "Le titre : le sous-titre"} (set (strings-of ts manif)))))))

(deftest every-agent-is-stated-in-its-function
  (let [r    @own-record
        uses (into {} (for [{n :name us :uses} (contributions/occurrences r)] [n (mapv (juxt :in :code) us)]))
        ts   (triples r)
        doing (fn [n] (for [a (objects ts "P14_carried_out_by") :when (some #{n} (strings-of ts a))
                            e (subjects-with ts "P14_carried_out_by" a) t (objects ts e "P2_has_type")]
                        (first (remove #{"0070" "0550"} (strings-of ts t)))))]
    (is (= {"Durand, Paul" [[:author "0070"]] "Petit, Jean" [[:creation "0550"]] "Dubois, Marie" [[:related nil]]} uses)
        "a former owner of a copy is no agent of the resource")
    (is (= ["Auteur du texte"] (distinct (doing "Durand, Paul"))))
    (is (= ["Préfacier"] (distinct (doing "Petit, Jean"))))
    (testing "a preface writer did not create the whole"
      (let [f28 (some #(when (str/includes? (str (value (first %))) "F28") (value (first %))) ts)
            nd  (into #{} (mapcat #(strings-of ts %)) (objects ts f28 "P14_carried_out_by"))]
        (is (not (nd "Petit, Jean")))))
    (testing "an agent of no function is related to the Manifestation, and no more"
      (is (= [["Dubois, Marie"]] (map #(strings-of ts %) (objects ts "P141_assigned"))))
      (is (empty? (objects ts "P177_assigned_property_of_type"))))
    (testing "a copy's agent is no agent of the resource: a text says who it is"
      (is (not-any? #{"Legrand, Anne"} (map value (mapcat rest ts))))
      (is (some #(= "Ancien possesseur : Legrand, Anne (19..-....)" %) (map value (mapcat rest ts))))
      (is (not-any? #(= :intermarc/f700_a (dx/loss-source-field %)) (export/export-losses r))))))

(deftest the-author-of-a-translated-text-is-related-to-it
  (let [os (into {} (for [{n :name us :uses} (contributions/occurrences @text-record)] [n (mapv (juxt :in :code) us)]))]
    (is (= [[:related "0070"]] (os "Durand, Paul")) "041 $c eng: the French text is not the author's")
    (is (= [["Durand, Paul" "Auteur du texte"]]
           (for [a (get (first (linked-art/documents @text-record)) "attributed_by") :when (get a "_label")]
             [(get-in a ["assigned" 0 "_label"]) (get a "_label")])))))

(deftest a-certain-year-is-a-birth-and-an-uncertain-one-is-not
  (let [ts (triples @text-record)
        years (for [t (concat (objects ts "P98i_was_born") (objects ts "P100i_died_in")) s (objects ts t "P4_has_time-span") y (objects ts s "P82_at_some_time_within")] y)]
    (is (= #{"1901" "1970"} (set years)) "19..-1990? states no birth and no death")
    (is (= #{"1901-1970" "19..-1990?"}
           (set (for [[_ q o] ts :when (and (str/ends-with? (str (value q)) "/P190_has_symbolic_content") (re-find #"^19..-" (str (value o))))]
                  (value o)))))))

(deftest a-function-of-another-content-is-a-relation-only
  (testing "who wrote the preface of a book of pictures made no part of the pictures"
    (let [r (intermarc "i" [["051" "a" "sti"] ["245" "a" "Une image"] ["700" "a" "Petit" "m" "Jean" "4" "0550"]])]
      (is (= [[:related "0550"]] (mapcat (fn [o] (map (juxt :in :code) (:uses o))) (contributions/occurrences r)))))))

(deftest a-distribution-and-a-manufacture-are-their-own-events
  (let [r  (unimarc "a" [["200" "a" "Titre"] ["214" "a" "Lyon" "c" "Le Diffuseur" "d" "1999"]
                         ["210" "a" "Paris" "c" "L'Éditeur" "d" "1998" "e" "Tours" "g" "L'Imprimerie nationale" "h" "1997"]])
        ts (triples r)]
    (testing "a printer produced copies (F32), and is no publisher"
      (let [f32 (some #(when (str/includes? (str (value (first %))) "F32") (value (first %))) ts)
            f30 (some #(when (str/includes? (str (value (first %))) "F30") (value (first %))) ts)]
        (is (= ["L'Imprimerie nationale"] (mapcat #(strings-of ts %) (objects ts f32 "P14_carried_out_by"))))
        (is (not-any? #{"L'Imprimerie nationale"} (mapcat #(strings-of ts %) (objects ts f30 "P14_carried_out_by"))))))))

(deftest a-record-with-no-title-has-its-expression-and-says-it-has-none
  (doseq [r [(intermarc "i" [["051" "a" "sti"] ["280" "a" "1 photographie"]])
             (unimarc "k" [["215" "a" "1 photographie"]])]]
    (is (= 1 (count (view/expression-of r (:id (first (view/manifestations r)))))))
    (let [d (first (linked-art/documents r))]
      (is (= "[no title in its source]" (get d "_label")))
      (is (not-any? #(= "Name" (get % "type")) (get d "identified_by"))))))

(deftest a-record-titled-by-243-only-has-that-title-in-brackets
  (let [r  (intermarc "a" [["051" "a" "txt"] ["243" "a" "Recueil. Affiches"]])
        ts (triples r)
        m  (export/entity-iri (:id (first (view/manifestations r))))]
    (is (= ["[Recueil. Affiches]"] (remove #(str/starts-with? % "http") (strings-of ts m))))
    (is (= "[Recueil. Affiches]" (get (first (linked-art/documents r)) "_label")))))

(deftest the-class-of-a-document-is-what-the-record-says
  (doseq [[type code cls] [["a" "txt" "LinguisticObject"] ["i" "sti" "VisualItem"] ["e" "cri" "VisualItem"] ["h" "tdi" "VisualItem"]
                           ["g" "prm" "PropositionalObject"] ["g" "spw" "LinguisticObject"] ["c" "ntm" "PropositionalObject"]
                           ["o" "tdf" "HumanMadeObject"] ["s" "cop" "DigitalObject"] ["r" nil "PropositionalObject"]]]
    (testing (str type " " code)
      (is (= cls (get (first (linked-art/documents (intermarc type (cond-> [["245" "a" "T"]] code (conj ["051" "a" code]))))) "type")))))
  (testing "and by the leader when none is coded, in each format"
    (is (= "VisualItem" (get (first (linked-art/documents (unimarc "k" [["200" "a" "T"]]))) "type")))
    (is (= "PropositionalObject" (get (first (linked-art/documents (unimarc "j" [["200" "a" "T"]]))) "type")))))

(deftest mods-says-the-type-of-the-resource
  (let [mods (fn [r] (:output (convert/export-records :mods [r] {})))]
    (doseq [[type code v] [["a" "txt" "text"] ["i" "sti" "still image"] ["g" "prm" "sound recording-musical"] ["o" "tdf" "three dimensional object"]]
            :let [r (intermarc type [["051" "a" code] ["245" "a" "T"]])]]
      (is (str/includes? (mods r) (str "<typeOfResource>" v "</typeOfResource>")))
      (is (= :faithful (fidelity/verdict (fidelity/audit-record :mods r)))))
    (is (not (str/includes? (str (mods (intermarc "v" [["245" "a" "T"]]))) "typeOfResource")) "MODS has none for a performance")))

(deftest the-graph-has-the-type-of-a-resource-of-no-designation
  (let [nt (fn [r] (:output (convert/export-records :ntriples [r] {})))
        r  (intermarc "a" [["051" "a" "txt"] ["245" "a" "T"]])]
    (is (str/includes? (nt r) "P190_has_symbolic_content> \"text\""))
    (is (not (str/includes? (nt (intermarc "a" [["051" "a" "txt"] ["245" "a" "T" "d" "Texte"]])) "\"text\"")))
    (doseq [to [:ntriples :linked-art]] (is (= :faithful (fidelity/verdict (fidelity/audit-record to r)))))))

(deftest linked-art-says-what-the-record-describes
  (let [d    (first (linked-art/documents @own-record))
        said (into {} (for [s (get d "referred_to_by")] [(get-in s ["classified_as" 0 "_label"]) (get s "content")]))]
    (is (= [{"id" "http://id.loc.gov/vocabulary/iso639-2/fre" "type" "Language" "_label" "français"}] (get d "language")))
    (is (= "2e édition" (said "Edition Statement")))
    (is (= "200 p. ; 20 cm" (said "Physical Statement")))
    (is (= ["Texte imprimé"] (map #(get % "_label") (get d "classified_as"))))
    (is (= ["Durand, Paul"] (map #(get % "_label") (get-in d ["created_by" "carried_out_by"]))))
    (is (= #{["Auteur du texte" "Durand, Paul"] ["Préfacier" "Petit, Jean"]}
           (set (for [p (get-in d ["created_by" "part"])] [(get-in p ["classified_as" 0 "_label"]) (get-in p ["carried_out_by" 0 "_label"])]))))
    (is (= [["Dubois, Marie" nil]] (for [a (get d "attributed_by") :when (nil? (get a "classified_as")) :when (nil? (get a "assigned_property"))] [(get-in a ["assigned" 0 "_label"]) (get a "_label")])))
    (is (= [["conceptually_part_of" "Le titre"]] (for [a (get d "attributed_by") :when (get a "assigned_property")] [(get a "assigned_property") (get-in a ["assigned" 0 "_label"])]))
        "the work, which the schema of a text has no property for (ADR 0243)")
    (testing "of an image, the language the record codes is a statement"
      (let [d (first (linked-art/documents (intermarc "i" [["041" "a" "fre"] ["051" "a" "sti"] ["245" "a" "T"]])))]
        (is (nil? (get d "language")))
        (is (= [["Language Statement" "français"]] (for [s (get d "referred_to_by")] [(get-in s ["classified_as" 0 "_label"]) (get s "content")])))))))

(deftest an-identifier-has-the-type-of-its-kind-only
  (let [r (intermarc "a" [["020" "a" "978-2-07-036822-8"] ["038" "a" "3325480000124"] ["245" "a" "T"]])
        t (into {} (for [i (get (first (linked-art/documents r)) "identified_by") :when (= "Identifier" (get i "type"))]
                     [(get i "content") (get-in i ["classified_as" 0 "_label"])]))]
    (is (= "ISBN" (t "978-2-07-036822-8")))
    (is (nil? (t "3325480000124")) "no AAT term for an EAN is known here")))

(deftest every-part-kind-has-a-place-or-a-reason
  (doseq [[area kinds] statements/part-kinds k kinds
          :let [{:keys [rdf linked-art why] :as p} (get-in description/places [area k])]]
    (testing (str area " " k)
      (is (some? p))
      (is (or (and rdf linked-art) (string? why))))))

(def ^:private samples
  (delay {:text  @text-record
          :image (intermarc "i" [["041" "a" "fre"] ["051" "a" "sti"] ["100" "a" "Durand" "m" "Paul" "4" "0520"] ["245" "a" "Une vue" "f" "P. Durand"]
                                 ["260" "a" "Paris" "c" "[s.n.]" "d" "1900"] ["700" "a" "Petit" "m" "Jean" "4" "3210"]])
          :music (unimarc "j" [["101" "a" "fre"] ["200" "a" "Chansons" "f" "Anne Legrand"] ["210" "a" "Paris" "c" "Disques" "d" "2001"]
                               ["700" "a" "Legrand" "b" "Anne" "4" "230"] ["702" "a" "Petit" "b" "Jean" "4" "721"]])
          :bare  (unimarc "k" [["215" "a" "1 photographie"]])}))

(defn- faults [{:keys [unaccounted relations invented misattributed]}]
  (concat unaccounted (:unaccounted relations) invented misattributed))

(deftest honest-outputs-are-faithful
  (doseq [[k r] @samples t [:ntriples :turtle :jsonld :nquads :trig :crm :linked-art]]
    (testing (str k " " t) (is (= [] (vec (faults (fidelity/audit-record t r))))))))

(deftest iiif-declares-the-statements-it-does-not-write
  (doseq [[k r] @samples]
    (testing k
      (is (= [] (vec (faults (fidelity/audit-record :iiif r)))))
      (is (= 1 (count (filter #(= :canon/statement (dx/loss-source-field %))
                              ((get-in convert/exporters [:iiif :losses]) r))))))))

(defn- wrong
  "The reasons the audit of `r`'s output, changed by `f`, gives; the change must
   be one."
  [t r f]
  (let [render (get-in convert/exporters [t :render])
        o      (render r)]
    (is (not= o (f o)) "the sabotage changes something")
    (with-redefs [convert/exporters (update-in convert/exporters [t :render] (fn [g] (comp f g)))]
      (into #{} (map :reason) (:misattributed (fidelity/audit-record t r))))))

(deftest the-audit-refuses-a-wrong-graph
  (let [r     @text-record
        iri   (fn [k] (export/entity-iri (:id (first (view/entities-of r k)))))
        nt    (fn [f] (wrong :ntriples r f))
        lines (fn [f] (fn [o] (str/join "\n" (map f (str/split-lines o)))))]
    (testing "the language of the Work"
      (is ((nt (lines #(if (str/includes? % "P72_has_language") (str/replace % (iri :lrmoo/F2_Expression) (iri :lrmoo/F1_Work)) %))) :language-of-text)))
    (testing "another language"
      (is ((nt #(str/replace % "iso639-2/fre" "iso639-2/eng")) :language-of-text)))
    (testing "a statement of something else than the resource"
      (is ((nt (lines #(if (str/includes? % "P67i") (str/replace % (iri :lrmoo/F3_Manifestation) (iri :lrmoo/F1_Work)) %))) :statement)))
    (testing "an edition statement no field says, or of another area"
      (is ((nt #(str/replace % "\"2e édition\"" "\"3e édition\"")) :statement))
      (is ((nt #(str/replace % "\"2e édition\"" "\"200 p. ; 20 cm\"")) :statement)))
    (testing "two agents whose functions are exchanged"
      (is ((nt #(-> % (str/replace "\"Durand, Paul\"" "\"@@\"") (str/replace "\"Petit, Jean\"" "\"Durand, Paul\"") (str/replace "\"@@\"" "\"Petit, Jean\""))) :function)))
    (testing "dates of another person"
      (is ((nt #(str/replace % "\"1901-1970\"" "\"1801-1870\"")) :life-dates)))))

(deftest the-audit-refuses-a-wrong-document
  (let [r  @text-record
        la (fn [f] (wrong :linked-art r (fn [o] (json/write-str (f (json/read-str o)) :escape-slash false))))]
    (is ((la #(assoc % "type" "VisualItem")) :resource-class))
    (is ((la #(assoc % "type" "DigitalObject")) :resource-class))
    (is ((la #(assoc % "_label" (get % "id"))) :label))
    (is ((la #(assoc-in % ["language" 0] {"id" "http://id.loc.gov/vocabulary/iso639-2/eng" "type" "Language" "_label" "eng"})) :language-of-text))
    (is ((la #(update % "referred_to_by" (partial mapv (fn [s] (if (= "2e édition" (get s "content")) (assoc s "content" "Paris") s))))) :statement))
    (is ((la #(assoc-in % ["created_by" "part" 0 "classified_as" 0 "_label"] "Imprimeur")) :function))
    (is ((la #(assoc-in % ["attributed_by" 0 "assigned" 0 "_label"] "Petit, Jean")) :function))
    (testing "an image that is called a text"
      (is ((wrong :linked-art (:image @samples) #(str/replace % "\"VisualItem\"" "\"LinguisticObject\"")) :resource-class)))))
