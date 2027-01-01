(ns palomar.plugins.lrmoo.linked-art-test
  "Unit tests for the Linked Art JSON-LD export (museum spoke). The WEMI→Linked Art
   mapping is verified against the official Linked Art model examples
   (docs/eval/linked-art.md, model/document): F3 (+ its F2) → LinguisticObject
   assigned F1 (`conceptually_part_of`, ADR 0243) → PropositionalObject; only an F5 Item is a HumanMadeObject, which
   carries the text. AAT-classified Names/Identifiers."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.model :as model]
            [palomar.plugins :as plug]
            [palomar.plugins.dc :as dc]
            [palomar.plugins.lrmoo.linked-art :as la]
            [palomar.plugins.lrmoo.project :as project]
            [palomar.plugins.mapping :as mapping]
            [palomar.runtime :as runtime]))

(def rec
  (model/record
   {:id :record/r1 :kind :book
    :entities [(model/entity {:id :ent/work :kind :lrmoo/F1_Work})
               (model/entity {:id :ent/expr :kind :lrmoo/F2_Expression})
               (model/entity {:id :ent/manif :kind :lrmoo/F3_Manifestation
                              :iri "http://data.bnf.fr/ark:/12148/cbX"})]
    :assertions [(model/assertion {:subject :ent/work :predicate :lrmoo/R3_is_realised_in
                                   :value (model/reference :ent/expr)})
                 (model/assertion {:subject :ent/manif :predicate :lrmoo/R4_embodies
                                   :value (model/reference :ent/expr)})
                 (model/assertion {:subject :ent/manif :predicate :lrmoo/R33_has_string :value "Madame Bovary"})
                 (model/assertion {:subject :ent/expr :predicate :lrmoo/R33_has_string :value "Madame Bovary"})
                 (model/assertion {:subject :ent/work :predicate :lrmoo/R33_has_string :value "Madame Bovary"})
                 (model/assertion {:subject :record/r1 :predicate :canon/agent :value "Flaubert"})
                 ;; a creator the source states: one of no stated role is none (ADR 0130)
                 (model/assertion {:subject :record/r1 :predicate :canon/role :value :creator})
                 (model/assertion {:subject :record/r1 :predicate :canon/note :value "a novel"})
                 (model/assertion {:subject :record/r1 :predicate :canon/digital-object :value "http://img/1.jpg"})
                 (model/assertion {:subject :record/r1 :predicate :canon/date :value "1857"})]}))

(defn- work-of
  "The work document `d` is conceptually a part of, by an assignment of that
   property, or nil."
  [d]
  (some #(when (= "conceptually_part_of" (get % "assigned_property")) (get-in % ["assigned" 0])) (get d "attributed_by")))

(deftest builds-the-wemi-chain-as-linked-art
  (let [doc (json/read-str (la/->jsonld rec))]
    (testing "root is the Manifestation's text, a LinguisticObject (an edition is not a physical object, audit S01)"
      (is (= "https://linked.art/ns/v1/linked-art.json" (get doc "@context")))
      (is (= "http://data.bnf.fr/ark:/12148/cbX" (get doc "id")))
      (is (= "LinguisticObject" (get doc "type")))
      (is (nil? (get doc "carries")))
      (is (= "Madame Bovary" (get doc "_label"))))
    (testing "identified_by: a Primary Name; the node's IRI is its id, no identifier the record states (ADR 0123)"
      (let [ib    (get doc "identified_by")
            named (first (filter #(= "Name" (get % "type")) ib))
            ident (first (filter #(= "Identifier" (get % "type")) ib))]
        (is (= "Madame Bovary" (get named "content")))
        (is (= "http://vocab.getty.edu/aat/300404670" (get-in named ["classified_as" 0 "id"])))
        (is (nil? ident))))
    (testing "the text is created_by the author and conceptually part of the Work"
      (is (= "Creation" (get-in doc ["created_by" "type"])))
      ;; a name of no stated kind is a statement of the Creation, no Person (ADR 0118)
      (is (= "Flaubert" (get-in doc ["created_by" "referred_to_by" 0 "content"])))
      (is (nil? (get-in doc ["created_by" "carried_out_by"])))
      (is (= "PropositionalObject" (get (work-of doc) "type"))))
    (testing "the note is a referred_to_by LinguisticObject; a text's link, which no source says is an image, a subject_of LinguisticObject digitally carried by an unclassified DigitalObject (ADR 0149)"
      (is (= "a novel" (get-in doc ["referred_to_by" 0 "content"])))
      (is (nil? (get doc "representation")))
      (is (= "http://img/1.jpg"
             (get-in doc ["subject_of" 0 "digitally_carried_by" 0 "access_point" 0 "id"])))
      (is (nil? (get-in doc ["subject_of" 0 "digitally_carried_by" 0 "classified_as"]))))))

(deftest reports-unexpressed-predicates-as-export-loss
  (testing "fields the profile does not express (date, …) are :export :dropped"
    (let [ls     (la/export-losses rec)
          fields (set (map #(get-in % [:detail :loss/source-field]) ls))]
      (is (contains? fields :canon/date))
      (is (not (contains? fields :canon/agent)))     ; agent IS expressed
      (is (not (contains? fields :lrmoo/R33_has_string)))
      (is (every? #(= :export (get-in % [:detail :loss/edge])) ls))
      (testing "the Expression folded into the Manifestation's text is :under-specified"
        (is (= [:lrmoo/F2_Expression]
               (map #(get-in % [:detail :loss/source-field])
                    (filter #(= :loss/under-specified (:code %)) ls))))))))

(deftest empty-record-and-exporter-contract
  (testing "a record with no Manifestation yields the empty string"
    (is (= "" (la/->jsonld (model/record {:id :record/x :kind :book})))))
  (testing "the ADR 0007 exporter renders and reports loss"
    (let [{:keys [output diagnostics]} (la/exporter {} [rec])]
      (is (str/includes? output "LinguisticObject"))
      (is (seq diagnostics)))))

(deftest a-creatorless-floor-record-omits-created-by-and-work
  (testing "IIIF-style: title but no creator -> LinguisticObject without created_by, no PropositionalObject"
    (let [reg   (plug/register plug/empty-registry dc/plugin)
          comp  (mapping/compile-mappings (plug/all-mappings reg) (plug/effective-transforms reg))
          ;; a DC record with a title but no creator
          rec*  (project/project
                 (:record (runtime/run-phase
                           (first (:records (dc/importer {:record-id :dc/t}
                                                         "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>Anonymous Chronicle</dc:title></metadata>")))
                           comp :normalize)))
          doc   (json/read-str (la/->jsonld rec*))]
      (is (= "Anonymous Chronicle" (get doc "_label")))
      (is (= "LinguisticObject" (get doc "type")))
      (is (nil? (get doc "created_by")))            ; no creator
      (is (nil? (work-of doc))))))            ; no Work

(deftest an-identified-agent-entity-puts-its-iri-on-the-person
  (testing "a :crm/E21_Person entity with an ISNI iri -> created_by Person carries that id (D7)"
    (let [r (model/record
             {:id :record/r1 :kind :book
              :entities [(model/entity {:id :ent/m :kind :lrmoo/F3_Manifestation})
                         (model/entity {:id :ent/e :kind :lrmoo/F2_Expression})
                         (model/entity {:id :ent/a :kind :crm/E21_Person
                                        :iri "https://isni.org/isni/0000000122762442"})]
              :assertions [(model/assertion {:subject :ent/m :predicate :lrmoo/R4_embodies
                                             :value (model/reference :ent/e)})
                           (model/assertion {:subject :ent/m :predicate :lrmoo/R33_has_string
                                             :value "Madame Bovary"})
                           (model/assertion {:subject :record/r1 :predicate :canon/agent
                                             :value "Flaubert, Gustave"})
                           (model/assertion {:subject :record/r1 :predicate :canon/role :value :creator})]})
          person (-> (la/->jsonld r) json/read-str
                     (get-in ["created_by" "carried_out_by" 0]))]
      (is (= "Person" (get person "type")))
      (is (= "Flaubert, Gustave" (get person "_label")))
      (is (= "https://isni.org/isni/0000000122762442" (get person "id"))))))

(defn- dc->wemi
  "Import a DC `xml` document, normalise it and project it to the WEMI view."
  [xml]
  (let [reg  (plug/register plug/empty-registry dc/plugin)
        comp (mapping/compile-mappings (plug/all-mappings reg) (plug/effective-transforms reg))]
    (project/project
     (:record (runtime/run-phase (first (:records (dc/importer {:record-id :dc/p} xml)))
                                 comp :normalize)))))

(deftest a-publisher-is-not-the-creator
  (testing "dc:creator + dc:publisher: the creator is created_by, the publisher carries out the Publishing"
    (let [rec*    (dc->wemi (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                                 "<dc:title>Les Misérables</dc:title>"
                                 "<dc:publisher>Gallimard</dc:publisher>"
                                 "<dc:creator>Victor Hugo</dc:creator></metadata>"))
          doc     (json/read-str (la/->jsonld rec*))
          names   (map #(get % "content") (get-in doc ["created_by" "referred_to_by"]))
          pub     (first (get doc "used_for"))
          dropped (filter #(= :canon/agent (get-in % [:detail :loss/source-field]))
                          (la/export-losses rec*))]
      (is (= ["Victor Hugo"] names))
      (is (= "http://vocab.getty.edu/aat/300054686" (get-in pub ["classified_as" 0 "id"])))
      ;; a publisher of no stated kind is a statement of the activity, not
      ;; a Group (ADR 0117)
      (is (nil? (get pub "carried_out_by")))
      (is (= ["Gallimard"] (map #(get % "content") (get pub "referred_to_by"))))
      (is (empty? dropped))))
  (testing "a contributor of no stated function is neither creator nor publisher: the record relates it to the resource (ADR 0199)"
    (let [rec*    (dc->wemi (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                                 "<dc:title>Les Misérables</dc:title>"
                                 "<dc:creator>Victor Hugo</dc:creator>"
                                 "<dc:contributor>Gustave Brion</dc:contributor></metadata>"))
          doc     (json/read-str (la/->jsonld rec*))
          dropped (filter #(= :canon/agent (get-in % [:detail :loss/source-field]))
                          (la/export-losses rec*))]
      (is (empty? dropped))
      (is (= ["Victor Hugo"] (map #(get % "content") (get-in doc ["created_by" "referred_to_by"]))))
      (is (= ["Gustave Brion"] (for [a (get doc "attributed_by") s (get a "referred_to_by")] (get s "content"))))))
  (testing "a publisher alone: no created_by, no Work (audit test 1)"
    (let [rec* (dc->wemi (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                              "<dc:title>Les Misérables</dc:title>"
                              "<dc:publisher>Gallimard</dc:publisher></metadata>"))
          doc  (json/read-str (la/->jsonld rec*))]
      (is (nil? (get doc "created_by")))
      (is (nil? (work-of doc)))
      (is (= "Gallimard" (get-in doc ["used_for" 0 "referred_to_by" 0 "content"]))))))

(def ^:private two-editions-and-a-copy
  "A graph record (INTERMARC-NG style): one Work, two Expressions, a Manifestation
   of each, and an Item of the second Manifestation."
  (model/record
   {:id :record/g :kind :lrmoo/graph
    :entities (mapv model/entity [{:id :ent/w :kind :lrmoo/F1_Work}
                                  {:id :ent/e1 :kind :lrmoo/F2_Expression}
                                  {:id :ent/e2 :kind :lrmoo/F2_Expression}
                                  {:id :ent/m1 :kind :lrmoo/F3_Manifestation :iri "http://ex/m1"}
                                  {:id :ent/m2 :kind :lrmoo/F3_Manifestation :iri "http://ex/m2"}
                                  {:id :ent/i2 :kind :lrmoo/F5_Item :iri "http://ex/i2"}
                                  {:id :ent/orphan :kind :lrmoo/F2_Expression}])
    :assertions (mapv model/assertion
                      [{:subject :ent/w :predicate :lrmoo/R3_is_realised_in :value (model/reference :ent/e1)}
                       {:subject :ent/w :predicate :lrmoo/R3_is_realised_in :value (model/reference :ent/e2)}
                       {:subject :ent/m1 :predicate :lrmoo/R4_embodies :value (model/reference :ent/e1)}
                       {:subject :ent/m2 :predicate :lrmoo/R4_embodies :value (model/reference :ent/e2)}
                       {:subject :ent/i2 :predicate :lrmoo/R7_exemplifies :value (model/reference :ent/m2)}
                       {:subject :ent/m1 :predicate :lrmoo/R33_has_string :value "Les Misérables"}
                       {:subject :ent/m2 :predicate :lrmoo/R33_has_string :value "Les Misérables (trad.)"}
                       {:subject :record/g :predicate :canon/note :value "a note"}])}))

(deftest every-manifestation-and-item-gets-its-own-document
  (testing "two Manifestations -> two LinguisticObjects, each conceptually part of the Work; the Item is a HumanMadeObject (audit S10)"
    (let [docs (mapv json/read-str (str/split-lines (la/->jsonld two-editions-and-a-copy)))]
      (is (= ["LinguisticObject" "LinguisticObject" "HumanMadeObject"] (map #(get % "type") docs)))
      (is (= ["http://ex/m1" "http://ex/m2" "http://ex/i2"] (map #(get % "id") docs)))
      (is (= ["Les Misérables" "Les Misérables (trad.)"] (map #(get % "_label") (take 2 docs))))
      (is (every? #(= "PropositionalObject" (get (work-of %) "type")) (take 2 docs)))
      (testing "the copy carries the text of the Manifestation it exemplifies"
        (is (= "http://ex/m2" (get-in (nth docs 2) ["carries" 0 "id"]))))
      (testing "a record-level note cannot be attributed to one of two Manifestations"
        (is (not-any? #(contains? % "referred_to_by") docs)))))
  (testing "the losses name the unreached Expression and the unattributed note"
    (let [ls (la/export-losses two-editions-and-a-copy)]
      (is (some #(and (= :loss/dropped (:code %)) (= :ent/orphan (:subject %))) ls))
      (is (some #(and (= :loss/under-specified (:code %))
                      (= :canon/note (get-in % [:detail :loss/source-field]))) ls)))))

(deftest names-work-iri-and-unattributed-fields
  (let [base {:id :record/z :kind :book
              :entities [(model/entity {:id :ent/w :kind :lrmoo/F1_Work :iri "http://ex/work"})
                         (model/entity {:id :ent/e :kind :lrmoo/F2_Expression})
                         (model/entity {:id :ent/m :kind :lrmoo/F3_Manifestation :iri "http://ex/m"})]
              :assertions [(model/assertion {:subject :ent/w :predicate :lrmoo/R3_is_realised_in :value (model/reference :ent/e)})
                           (model/assertion {:subject :ent/m :predicate :lrmoo/R4_embodies :value (model/reference :ent/e)})
                           (model/assertion {:subject :ent/m :predicate :lrmoo/R33_has_string :value "Titre"})
                           (model/assertion {:subject :ent/m :predicate :lrmoo/R33_has_string :value "Title"})]}
        doc  (json/read-str (la/->jsonld (model/record base)))]
    (testing "every string of the Manifestation is a Name; the Work is given its own IRI and only its own title (audit L8/L9)"
      (is (= ["Titre" "Title"] (map #(get % "content") (filter #(= "Name" (get % "type")) (get doc "identified_by")))))
      (is (= "http://ex/work" (get (work-of doc) "id")))
      (is (nil? (get (work-of doc) "_label")) "the Work has no title of its own"))
    (testing "with no Manifestation, the record-level fields are reported dropped, each agent once"
      (let [r  (model/record {:id :record/y :kind :book
                              :assertions [(model/assertion {:subject :record/y :predicate :canon/agent :value "Illustr."})
                                           (model/assertion {:subject :record/y :predicate :canon/note :value "n"})]})
            ls (la/export-losses r)]
        (is (= "" (la/->jsonld r)))
        (is (= 1 (count (filter #(= :canon/agent (get-in % [:detail :loss/source-field])) ls))))
        (is (every? #(= :loss/dropped (:code %))
                    (filter #(#{:canon/agent :canon/note} (get-in % [:detail :loss/source-field])) ls)))))))

(deftest an-event-of-no-stated-kind-is-no-publishing
  (testing "a Manifestation Creation whose kind no field of the record states is an Activity, not said a publishing (ADR 0134)"
    (let [r   (-> rec
                  (update :entities conj (model/entity {:id :ent/ev :kind :lrmoo/F30_Manifestation_Creation}))
                  (update :assertions conj (model/assertion {:subject :ent/ev :predicate :lrmoo/R24_created
                                                             :value (model/reference :ent/manif)})))
          doc (json/read-str (la/->jsonld r))
          act (first (get doc "used_for"))]
      (is (= "Activity" (get act "type")))
      (is (nil? (get act "classified_as"))))))
