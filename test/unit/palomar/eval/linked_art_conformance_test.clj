(ns palomar.eval.linked-art-conformance-test
  "Linked Art conformance (DoD #4) — the REAL draft-2020-12 validator, not the old
   root-only check. Uses `com.networknt/json-schema-validator` (a test-only Maven
   dependency) against the **official** Linked Art json-validator schema set
   (`test/fixtures/conformance/linked-art/schema/`, committed verbatim), with all
   14 schemas preloaded so the cross-file `$ref`s (`object.json` → `core.json` …)
   resolve offline.

   ## The honest calibration: the official schema is *stricter than real Linked Art*

   The json-validator schema is draft-2020-12 with `additionalProperties:false`
   throughout, and it models `carries` / `part_of` / `member_of` as **id-only
   references**. Real Linked Art — including Getty's own published examples —
   *embeds* fuller objects there. So the schema does **not** accept all valid Linked
   Art: validating Getty's own **Mona Lisa** example against it yields errors
   (`additionalProperties` on `notation`/`language`, a `const` type mismatch, a
   missing `id` on a ref). \"Validates strictly against this schema\" is therefore a
   *stronger* bar than \"is valid Linked Art\". This eval asserts that failure
   explicitly (calibration, not hidden) so the result below is read correctly.

   ## What we prove about our output

   Every document validates against the schema of its class, with no error
   (ADR 0243): a Manifestation of a text is a `LinguisticObject` (`text.json`),
   an image a `VisualItem` (`image.json`), a program a `DigitalObject`
   (`digital.json`), a recording or a score a `PropositionalObject`
   (`abstract.json`), a copy a `HumanMadeObject` (`object.json`). It is checked
   of every bibliographic fixture (`every-fixture-s-documents-validate`).

   ## One documented normalization (applied at load, fixtures stay pristine)

   LA's `core.json` declares draft-2020-12 but uses the draft-7 `items:[…]` tuple
   form in `ContextStringOrArray`; under a 2020-12 validator that fails to compile.
   `normalize-2020-12` rewrites that one keyword to `prefixItems` (the exact 2020-12
   equivalent — identical syntax and semantics) at load time. The committed schema
   files are byte-for-byte upstream; the normalization lives here, in code, and the
   affected branch is not exercised by our output or the Mona Lisa (both use the
   string `@context`) anyway."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.plugins.lrmoo.linked-art :as linked-art])
  (:import [com.networknt.schema SchemaLocation SchemaRegistry SpecificationVersion]
           [com.networknt.schema.serialization JsonMapperFactory]
           [java.util HashMap]
           [java.util.function Consumer]))

(def ^:private schema-dir "test/fixtures/conformance/linked-art/schema/")
(def ^:private iri-base "https://linked.art/api/1.0/schema/")

(defn- normalize-2020-12
  "Rewrite the draft-7 `items:[…]` tuple to the draft-2020-12 `prefixItems:[…]`
   (identical syntax + semantics). LA's core.json declares 2020-12 but ships the
   draft-7 form in ContextStringOrArray; without this it will not compile under a
   strict 2020-12 validator. See ns doc."
  [s]
  (str/replace s #"\"items\"(\s*):(\s*)\[" "\"prefixItems\"$1:$2["))

(def ^:private registry
  ;; All schemas preloaded under their filename IRI (what `$ref`s resolve to), so
  ;; the cross-file references resolve with no network. Keyed by filename, not the
  ;; declared `$id`, which is deterministic and sidesteps an upstream `$id`
  ;; collision (abstract.json mis-declares text.json's `$id`).
  (delay
    (let [m (HashMap.)]
      (doseq [f (.listFiles (io/file schema-dir))
              :when (str/ends-with? (.getName f) ".json")]
        (.put m (str iri-base (.getName f)) (normalize-2020-12 (slurp f))))
      (SchemaRegistry/withDefaultDialect
       SpecificationVersion/DRAFT_2020_12
       (reify Consumer (accept [_ b] (.schemas b m)))))))

(def ^:private object-schema
  (delay (.getSchema @registry (SchemaLocation/of (str iri-base "object.json")))))

(def ^:private text-schema
  (delay (.getSchema @registry (SchemaLocation/of (str iri-base "text.json")))))

(def ^:private mapper (delay (JsonMapperFactory/getInstance)))

(defn- errors-against
  "Validate a JSON string against `schema`. Returns `[{:key message-key :at
   instance-location} …]`."
  [schema json-str]
  (->> (.validate @schema (.readTree @mapper json-str))
       (mapv (fn [e] {:key (.getMessageKey e) :at (str (.getInstanceLocation e))}))))

(defn- errors
  "Validate a JSON string against the Linked Art `object.json` schema."
  [json-str]
  (errors-against object-schema json-str))

(defn- text-errors
  "Validate a JSON string against the Linked Art `text.json` schema."
  [json-str]
  (errors-against text-schema json-str))

(defn- root-errors [errs] (filter #(= "" (:at %)) errs))

(def ^:private mona
  (delay (slurp "test/fixtures/conformance/linked-art/example-object-mona-lisa.json")))

(def ^:private our-docs
  (delay (->> (:output (convert/convert {:from   :marc21
                                         :to     :linked-art
                                         :source (slurp "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")}))
              str/split-lines
              (remove str/blank?))))

(deftest the-deep-validator-runs-and-resolves-cross-file-refs
  (testing "the schema compiles with all $refs preloaded, and validation actually runs"
    (is (some? @object-schema)))
  (testing "a wrong root type is caught (the validator is real, not a no-op)"
    (let [errs (errors "{\"@context\":\"https://linked.art/ns/v1/linked-art.json\",\"id\":\"https://x/1\",\"type\":\"NotAType\",\"_label\":\"y\"}")]
      (is (some #(= "const" (:key %)) errs))))                       ; type must be the const "HumanMadeObject"
  (testing "ref-resolution is exercised: the Mona Lisa's errors are in nested objects (not the root)"
    (is (seq (remove #(= "" (:at %)) (errors @mona))))))            ; nested errors ⇒ object.json followed its $refs

(deftest the-official-schema-is-stricter-than-real-linked-art
  (testing "Getty's own Mona Lisa example does NOT strictly validate — the schema is stricter than real LA"
    (let [errs (errors @mona)
          kinds (set (map :key errs))]
      (is (seq errs))                                               ; > 0 errors on the canonical example
      (is (contains? kinds "additionalProperties"))                 ; notation/language rejected
      (is (contains? kinds "const"))                                ; a nested type mismatch
      (testing "but its root object is fine — the strictness bites only nested/embedded objects"
        (is (empty? (root-errors errs)))))))

(def ^:private digital-schema
  (delay (.getSchema @registry (SchemaLocation/of (str iri-base "digital.json")))))

(def ^:private abstract-schema
  (delay (.getSchema @registry (SchemaLocation/of (str iri-base "abstract.json")))))

(deftest our-marc-output-validates-strictly
  (testing "the LoC sample: a sound recording, a PropositionalObject, and a web site, a DigitalObject"
    (is (= {"PropositionalObject" 1 "DigitalObject" 1} (frequencies (map #(get (json/read-str %) "type") @our-docs))))
    (doseq [d @our-docs]
      (is (= [] (errors-against ({"PropositionalObject" abstract-schema "DigitalObject" digital-schema} (get (json/read-str d) "type")) d))))))

(def ^:private rich-doc
  (delay (:output (convert/convert
                   {:from :dc :to :linked-art :opts {:record-id :dc/x}
                    :source (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                                 "<dc:title>Les Misérables</dc:title><dc:creator>Victor Hugo</dc:creator>"
                                 "<dc:publisher>Gallimard</dc:publisher><dc:description>n</dc:description>"
                                 "</metadata>")}))))

(deftest a-rich-record-validates
  (testing "a creator and a publisher of no stated kind are statements, no actor without an id (ADR 0118), and the work
            is assigned to the text, whose schema has no part_of for one (ADR 0243)"
    (is (= [] (text-errors @rich-doc)))
    (is (not (contains? (json/read-str @rich-doc) "part_of")))))

(deftest an-item-document-validates-as-a-human-made-object
  (testing "an F5 Item is a HumanMadeObject that carries the text, with zero schema errors"
    (let [rec {:id :record/g :kind :lrmoo/graph
               :entities [{:id :ent/m :kind :lrmoo/F3_Manifestation :iri "http://ex/m"}
                          {:id :ent/i :kind :lrmoo/F5_Item :iri "http://ex/i"}]
               :assertions [{:subject :ent/i :predicate :lrmoo/R7_exemplifies
                             :value {:value/kind :reference :value/target :ent/m}}
                            {:subject :ent/m :predicate :lrmoo/R33_has_string :value "T"}]}
          item (last (str/split-lines (:output (linked-art/exporter {} [rec]))))]
      (is (str/includes? item "\"type\":\"HumanMadeObject\""))
      (is (empty? (errors item)) (str "unexpected error: " (errors item))))))

(deftest a-iiif-manifest-is-a-digital-object
  (testing "a IIIF manifest is exported as the digital presentation it is, not as a text (post-audit 3, E2)"
    (let [{:keys [output loss]} (convert/convert {:from :iiif :to :linked-art
                                                  :source (slurp "test/fixtures/documentary/iiif/manifest_book_simple.json")})
          doc (json/read-str output)]
      (is (= "DigitalObject" (get doc "type")))
      (is (= [] (errors-against digital-schema output)) "it validates strictly against digital.json")
      (is (= "http://iiif.io/api/presentation/3/context.json" (get-in doc ["conforms_to" 0 "id"])))
      (is (str/starts-with? (get-in doc ["access_point" 0 "id"]) "https://"))
      (testing "and nothing is said of what it presents"
        (is (not (contains? doc "created_by")))
        (is (some #{:lrmoo/F3_Manifestation} (:source-fields loss)) "the projected Manifestation is reported, not written")))))

(def ^:private image-schema
  (delay (.getSchema @registry (SchemaLocation/of (str iri-base "image.json")))))

(deftest a-museum-object-is-a-human-made-object
  (testing "every Städel LIDO record (real, CC0) is a HumanMadeObject and its VisualItem, validating strictly (post-audit 3, E5)"
    (let [{:keys [output records]} (convert/convert {:from :oai :opts {:metadata-prefix "lido"} :to :linked-art
                                                     :source (slurp "test/fixtures/documentary/lido/staedel-oai-lido-sample.xml")})
          docs (map json/read-str (str/split-lines output))
          hmos (filter #(= "HumanMadeObject" (get % "type")) docs)
          vis  (filter #(= "VisualItem" (get % "type")) docs)]
      (is (= 5 records (count hmos)))
      (doseq [d hmos] (is (= [] (errors-against object-schema (json/write-str d))) (get d "_label")))
      (doseq [d vis] (is (= [] (errors-against image-schema (json/write-str d))) (get d "_label")))
      (testing "what the record says, in Linked Art's own terms"
        (let [d (first hmos)]
          (is (= "Bildnis einer Dame in einem schwarzen Kleid" (get-in d ["identified_by" 0 "content"])))
          (is (some #(= "13" (get % "content")) (get d "identified_by")) "the inventory number is an accession number")
          (is (= "http://d-nb.info/gnd/4122164-3" (get-in d ["classified_as" 0 "id"])) "a painting, by its GND concept")
          (is (= "http://d-nb.info/gnd/122131924" (get-in d ["produced_by" "carried_out_by" 0 "id"])) "Nicolaes Maes, by his GND id")
          (is (= "1668-01-01T00:00:00Z" (get-in d ["produced_by" "timespan" "begin_of_the_begin"])))
          (is (= 85.6 (get-in d ["dimension" 0 "value"])))
          (is (= "Acquisition" (get-in d ["changed_ownership_through" 0 "type"])))
          (is (= (get-in d ["shows" 0 "id"]) (get (first vis) "id")) "it shows its VisualItem, which is about the subjects"))))))

(deftest represented-persons-and-places-validate
  (testing "a VisualItem that represents, or is about, persons, a group and places, by authority or the record's own node, validates strictly (N7)"
    (let [la   (fn [from opts src] (filter #(= "VisualItem" (get % "type"))
                                           (map json/read-str (remove str/blank? (str/split-lines (:output (convert/convert {:from from :opts opts :to :linked-art :source src})))))))
          subj (fn [type body]
                 (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>N-7</lido:lidoRecID><lido:descriptiveMetadata>"
                      "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>painting</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
                      "<lido:objectRelationWrap><lido:subjectWrap><lido:subjectSet><lido:subject lido:type=\"" type "\">" body
                      "</lido:subject></lido:subjectSet></lido:subjectWrap></lido:objectRelationWrap></lido:descriptiveMetadata></lido:lido>"))
          body (str "<lido:subjectActor><lido:actor lido:type=\"person\"><lido:actorID lido:source=\"ULAN\">500012489</lido:actorID><lido:nameActorSet><lido:appellationValue>Blake</lido:appellationValue></lido:nameActorSet></lido:actor></lido:subjectActor>"
                    "<lido:subjectActor><lido:actor lido:type=\"organization\"><lido:nameActorSet><lido:appellationValue>Guild</lido:appellationValue></lido:nameActorSet></lido:actor></lido:subjectActor>"
                    "<lido:subjectPlace><lido:place><lido:placeID lido:source=\"TGN\">7011961</lido:placeID><lido:namePlaceSet><lido:appellationValue>Dorset</lido:appellationValue></lido:namePlaceSet></lido:place></lido:subjectPlace>"
                    "<lido:subjectPlace><lido:displayPlace>Arkadia</lido:displayPlace></lido:subjectPlace>")
          vis  (concat (la :lido {} (subj "description" body)) (la :lido {} (subj "interpretation" body))
                       (la :oai {:metadata-prefix "lido"} (slurp "test/fixtures/documentary/lido/ycba-oai-lido.xml"))
                       (la :oai {:metadata-prefix "lido"} (slurp "test/fixtures/documentary/lido/museum-digital-westfalen-lido.xml")))]
      (is (= #{"Person" "Group" "Place"} (set (for [v vis k ["represents" "about"] s (get v k) :when (not= "Type" (get s "type"))] (get s "type")))))
      (doseq [d vis] (is (= [] (errors-against image-schema (json/write-str d))) (get d "_label"))))))

(deftest a-production-with-participants-validates
  (testing "creators carry out the production, participants a part of it: still a valid HumanMadeObject (post-audit 4, F2)"
    (let [xml (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>R-2</lido:lidoRecID><lido:descriptiveMetadata>"
                   "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Bronze</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
                   "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:conceptID>http://terminology.lido-schema.org/lido00007</lido:conceptID></lido:eventType>"
                   "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:actorID>http://d-nb.info/gnd/118603353</lido:actorID><lido:nameActorSet><lido:appellationValue>Rodin</lido:appellationValue></lido:nameActorSet></lido:actor>"
                   "<lido:roleActor><lido:term xml:lang=\"en\">sculptor</lido:term></lido:roleActor></lido:actorInRole></lido:eventActor>"
                   "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>Rudier</lido:appellationValue></lido:nameActorSet></lido:actor>"
                   "<lido:roleActor><lido:conceptID>http://vocab.getty.edu/aat/300025249</lido:conceptID><lido:term xml:lang=\"en\">founder</lido:term></lido:roleActor></lido:actorInRole></lido:eventActor>"
                   "</lido:event></lido:eventSet></lido:eventWrap></lido:descriptiveMetadata></lido:lido>")
          out (:output (convert/convert {:from :lido :to :linked-art :source xml}))
          hmo (first (str/split-lines out))]
      (is (= [] (errors-against object-schema hmo)))
      (is (= "http://vocab.getty.edu/aat/300025249" (get-in (json/read-str hmo) ["produced_by" "part" 0 "classified_as" 0 "id"]))))))

(deftest prints-drawings-and-photographs-validate
  (testing "the Städel's graphic arts (real, CC0) are valid HumanMadeObjects, their titles in their languages (post-audit 4, F7)"
    (let [{:keys [output records]} (convert/convert {:from :oai :opts {:metadata-prefix "lido"} :to :linked-art
                                                     :source (slurp "test/fixtures/documentary/lido/staedel-oai-lido-graphics.xml")})
          docs (map json/read-str (str/split-lines output))
          hmos (filter #(= "HumanMadeObject" (get % "type")) docs)]
      (is (= 6 records (count hmos)))
      (doseq [d hmos] (is (= [] (errors-against object-schema (json/write-str d))) (get d "_label")))
      (doseq [d docs :when (= "VisualItem" (get d "type"))] (is (= [] (errors-against image-schema (json/write-str d))) (get d "_label")))
      (let [names (mapcat #(filter (fn [n] (= "Name" (get n "type"))) (get % "identified_by")) hmos)]
        (is (some #(= [{"id" "http://vocab.getty.edu/aat/300388344" "type" "Language" "_label" "German"}] (get % "language")) names))
        (is (some #(= [{"id" "http://vocab.getty.edu/aat/300388277" "type" "Language" "_label" "English"}] (get % "language")) names)))
      (testing "Dürer, inventor and engraver, carries out the production of his print"
        (is (some (fn [d] (some #(= "http://d-nb.info/gnd/11852786X" (get % "id")) (get-in d ["produced_by" "carried_out_by"]))) hmos))))))

(deftest a-language-with-no-aat-term-is-reported
  (let [xml (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>L-2</lido:lidoRecID><lido:descriptiveMetadata xml:lang=\"la\">"
                 "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>engraving</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
                 "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Melencolia</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
                 "</lido:descriptiveMetadata></lido:lido>")
        {:keys [records]} (convert/to-wemi :lido {} xml)
        {:keys [output loss]} (convert/export-records :linked-art records)
        d (json/read-str (first (str/split-lines output)))]
    (is (nil? (get-in d ["identified_by" 0 "language"])))
    (is (some #(and (= :lido/title-name (get-in % [:detail :loss/source-field])) (str/includes? (:message %) "\"la\"")) loss))
    (is (= [] (errors-against object-schema (json/write-str d))))))

(def ^:private aat-rights-statement "http://vocab.getty.edu/aat/300435434")

(defn- classified? [stmt aat] (some #(= aat (get % "id")) (get stmt "classified_as")))

(deftest a-iiif-manifest-carries-its-rights
  (testing "the DigitalObject of a manifest states its rights and attribution, and still validates (M1)"
    (let [{:keys [output loss]} (convert/convert {:from :iiif :to :linked-art
                                                  :source (slurp "test/fixtures/documentary/iiif/manifest_rights.json")})
          doc   (json/read-str output)
          stmts (get doc "referred_to_by")]
      (is (= [] (errors-against digital-schema output)) "it validates strictly against digital.json")
      (testing "the rights URI is a rights statement (digital.json has no subject_to for a DigitalObject)"
        (is (some #(and (classified? % aat-rights-statement)
                        (= "http://creativecommons.org/licenses/by/4.0/" (get % "content")))
                  stmts)))
      (testing "the requiredStatement is a credit line named by its label"
        (is (some #(and (classified? % "http://vocab.getty.edu/aat/300026687")
                        (= "Provided by the Example Herbarium" (get % "content"))
                        (= "Attribution" (get % "_label")))
                  stmts)))
      (testing "what is written as a statement is not reported as dropped (M1 review)"
        (let [recs (:records (convert/to-wemi :iiif {} (slurp "test/fixtures/documentary/iiif/manifest_rights.json")))
              fs   (set (map #(get-in % [:detail :loss/source-field]) (mapcat linked-art/export-losses recs)))]
          (is (not-any? fs [:iiif/rights :iiif/required-statement :iiif/canvas-rights :canon/rights]))))
      (testing "the second image's own rights ride on its representation"
        (let [rep (first (filter #(str/includes? (json/write-str %) "leaf-2.jpg") (get doc "representation")))]
          (is (some #(and (classified? % aat-rights-statement)
                          (= "http://rightsstatements.org/vocab/InC/1.0/" (get % "content")))
                    (get rep "referred_to_by")))))
      (testing "the provider has no place in a Linked Art DigitalObject: reported"
        (is (some #{:canon/agent} (:source-fields loss)))
        (is (not (str/includes? output "\"_label\":\"Example Herbarium\"")))))))

(deftest a-text-s-rights-uri-is-a-right
  (testing "a rights URI on a text is a Right it is subject to, classified by the URI; it validates (M1)"
    (let [xml (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>T</dc:title>"
                   "<dc:rights>http://creativecommons.org/licenses/by/4.0/</dc:rights>"
                   "<dc:rights>Some rights reserved.</dc:rights></metadata>")
          {:keys [output]} (convert/convert {:from :dc :opts {:record-id :dc/r} :to :linked-art :source xml})
          doc (json/read-str output)]
      (is (= "LinguisticObject" (get doc "type")))
      (is (= [] (text-errors output)))
      (is (= "http://creativecommons.org/licenses/by/4.0/" (get-in doc ["subject_to" 0 "classified_as" 0 "id"])))
      (is (= "Right" (get-in doc ["subject_to" 0 "type"])))
      (testing "a rights text is a rights statement"
        (is (some #(and (classified? % aat-rights-statement) (= "Some rights reserved." (get % "content")))
                  (get doc "referred_to_by")))))))

(deftest a-surrogate-s-rights-are-not-the-text-s
  (testing "rights of a digital reproduction (IIIF -> MODS or MARC21 -> re-import) are not put on the text's
            LinguisticObject (M1 review)"
    ;; IIIF writes no MARC 21 record (it states no type of record, ADR
    ;; 0081): the MARC 21 is the record a MARC 21 export of it would be
    (doseq [[via mid] [[:mods (:output (convert/convert {:from :iiif :to :mods
                                                         :source (slurp "test/fixtures/documentary/iiif/manifest_rights.json")}))]
                       [:marc21 (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                                     "<leader>00000nam a2200000uu 4500</leader><controlfield tag=\"001\">r1</controlfield>"
                                     "<datafield tag=\"245\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Two leaves of a herbarium</subfield></datafield>"
                                     "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"3\">digital reproduction</subfield>"
                                     "<subfield code=\"u\">http://creativecommons.org/licenses/by/4.0/</subfield></datafield>"
                                     "</record></collection>")]]]
      (testing via
        (let [{:keys [output loss]} (convert/convert {:from via :to :linked-art :source mid})
              doc (json/read-str (first (str/split-lines output)))]
          (is (= "LinguisticObject" (get doc "type")))
          (is (nil? (get doc "subject_to")))
          (is (not (str/includes? output "creativecommons.org/licenses/by/4.0")))
          (is (some #{:canon/rights} (:source-fields loss)) "they are reported")
          (is (= [] (text-errors (first (str/split-lines output))))))))))

(deftest an-unidentified-creator-is-a-valid-actor-reference
  (testing "a creator the source does not identify is referenced by its record's own node: no schema error under created_by (ADR 0133)"
    (let [d (:output (convert/convert
                      {:from :mods :to :linked-art
                       :source (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><recordInfo><recordIdentifier>1</recordIdentifier></recordInfo>"
                                    "<titleInfo><title>T</title></titleInfo>"
                                    "<name type=\"personal\"><namePart>Dupont, Jean</namePart><role><roleTerm type=\"text\">creator</roleTerm></role></name>"
                                    "<name type=\"corporate\"><namePart>Société X</namePart><role><roleTerm type=\"text\">creator</roleTerm></role></name>"
                                    "</mods>")}))]
      (is (str/includes? d "\"created_by\""))
      (is (empty? (filter #(str/starts-with? (:at %) "/created_by") (text-errors (first (str/split-lines d)))))))))

(deftest every-fixture-s-documents-validate
  (testing "each document of every bibliographic fixture, of every class, is valid against the schema of its class (ADR 0243)"
    (let [schema  (fn [t] (.getSchema @registry (SchemaLocation/of (str iri-base ({"LinguisticObject" "text" "VisualItem" "image" "DigitalObject" "digital"
                                                                                   "PropositionalObject" "abstract" "HumanMadeObject" "object" "Activity" "event"} t) ".json"))))
          schemas (into {} (map (juxt identity #(delay (schema %)))) ["LinguisticObject" "VisualItem" "DigitalObject" "PropositionalObject" "HumanMadeObject" "Activity"])
          from    (fn [f] (let [h (slurp f)]
                            (cond (re-find #"(?i)format=\"intermarc\"" h) :intermarc
                                  (re-find #"(?i)format=\"unimarc\"" h)   :unimarc
                                  (str/includes? h "http://www.loc.gov/MARC21/slim") :marc21)))
          files   (for [d ["test/fixtures/record-gold" "test/fixtures/documentary/unimarc" "test/fixtures/documentary/intermarc" "test/fixtures/documentary/marc21"]
                        f (file-seq (io/file d)) :when (and (.isFile f) (str/ends-with? (.getName f) ".xml") (not (str/starts-with? (.getName f) "aut-")))
                        :let [fmt (from f)] :when fmt]
                    [f fmt])
          seen    (atom {})]
      (doseq [[f fmt] files
              ;; a fixture Linked Art is no target of (holdings, authorities) is refused, not written
              l (str/split-lines (try (str (:output (convert/convert {:from fmt :to :linked-art :source (slurp f)})))
                                      (catch clojure.lang.ExceptionInfo _ ""))) :when (not (str/blank? l))
              :let [t (get (json/read-str l) "type") errs (errors-against (schemas t) l)]]
        (swap! seen update t (fnil inc 0))
        (is (= [] errs) (str (.getName f) " " (subs l 0 (min 200 (count l))))))
      (is (every? @seen ["LinguisticObject" "VisualItem" "PropositionalObject"]) (str @seen)))))
