(ns palomar.plugins.intermarc-ng
  "INTERMARC-NG importer — the **entity-relation spoke** (ADR 0019). INTERMARC-NG
   (the BnF's NOEMI / Transition-bibliographique production format) is not a flat
   documentary record but a *graph*: each record describes one OEMI entity (Œuvre /
   Expression / Manifestation / Item / agents…), and the fundamental `7xx` relations
   link them by the `$3` identifier of the entity in relation. So this importer maps
   **graph → graph** straight onto the LRMoo view — no string floor, no WEMI-derivation
   inference (the distinctions are given).

   It reuses the shared `marcxml` parse (NG is still marcxchange field/subfield XML);
   the NG-specific layer is reading the entity *type* and the OEMI relations:

   | NG field (kitcat manual)                    | LRMoo                              |
   |---------------------------------------------|------------------------------------|
   | record entity type                          | `:lrmoo/F1_Work…F5_Item` (entity)  |
   | `150 $a` Œuvre / `140 $a` Expression / `245 $a` Manifestation | `:lrmoo/R33_has_string` (label) |
   | `730 Exemplifie  $3` (Item→Manifestation)   | `R7_exemplifies`  (F5→F3)          |
   | `740 Matérialise $3` (Manifestation→Expression) | `R4_embodies` (F3→F2)          |
   | `750 Réalise     $3` (Expression→Œuvre)     | `R3_is_realised_in` (F1→F2, *flipped*) |

   The result is one IR record holding all the entities + their WEMI relations — the
   exact shape `derive-wemi` synthesises, but *read*, not inferred. It serialises through
   the existing LRMoo / CIDOC-CRM / Linked Art exporters unchanged, and round-trips
   back via `lrmoo.crm-import` (ADR 0019).

   **Scope: experimental, a demonstration on one document (ADR 0208).** It
   reads the entities of one Manifestation, their access points, their OEMI
   relations, creators and subjects; every other subfield is an import loss
   (`palomar.plugins.unread`), and a document of several Manifestations is
   refused. Its one test document is *synthetic*
   (`test/fixtures/documentary/intermarc-ng/examples/`): public BnF SRU does not
   serve native NG entity exports (they live in NOEMI), so there are no real native
   records to test against. The OEMI relation/label codes are the kitcat manual's;
   the record-level entity-type encoding (the `type` attribute here) is the one
   synthetic convention, to be reconciled with a real native export when available.
   Agents (Person entity-records + the `700 A pour créateur` relation) surface as the
   identified Linked Art creator, and subjects (`92x` vedette matière → a Concept /
   Place entity, `:crm/P129_is_about`) reach the CRM graph; collectivities, events
   and finer attributes are a later slice."
  (:require [clojure.string :as str]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.marcxml :as marcxml]
            [palomar.plugins.unread :as unread]
            [palomar.xml :as rx]))

(def ^:private type->kind
  "INTERMARC-NG record entity type → LRMoo WEMI class."
  {"Work"          :lrmoo/F1_Work
   "Oeuvre"        :lrmoo/F1_Work
   "Expression"    :lrmoo/F2_Expression
   "Manifestation" :lrmoo/F3_Manifestation
   "Item"          :lrmoo/F5_Item})

(def ^:private label-tag
  "The access-point field carrying each entity's authorised label."
  {:lrmoo/F1_Work          "150"
   :lrmoo/F2_Expression    "140"
   :lrmoo/F3_Manifestation "245"
   :lrmoo/F5_Item          "200"})

(def ^:private subject-type->kind
  "Subject entity types → their CIDOC-CRM class (the subject is a first-class
   entity, the Work `P129_is_about` it)."
  {"Concept" :crm/E55_Type
   "Place"   :crm/E53_Place})

(def ^:private subject-label-tag
  {:crm/E55_Type "166"     ; 166 Point d'accès autorisé pour un Concept
   :crm/E53_Place "170"})  ; 17x Point d'accès autorisé pour un lieu

(def ^:private subject-heading-tags
  "The 92x vedette-matière fields whose `$3` links the holder to a subject entity."
  ["920" "921" "922" "925" "926" "927"])

(def ^:private relation-tag
  "Fundamental OEMI relation field → `{:pred LRMoo-R-property :flip?}`. `:flip?`
   is true when the NG relation runs opposite to the LRMoo domain→range direction
   (750 Réalise is Expression→Work, but LRMoo R3 is Work→Expression)."
  {"730" {:pred :lrmoo/R7_exemplifies    :flip? false}   ; Item → Manifestation (F5→F3)
   "740" {:pred :lrmoo/R4_embodies       :flip? false}   ; Manifestation → Expression (F3→F2)
   "750" {:pred :lrmoo/R3_is_realised_in :flip? true}})  ; Expression → Œuvre ⇒ Work R3 Expression

;; --- field access: each node an element with its path (`palomar.plugins.unread`)

(defn- kids
  "`[[element path] …]`: the element children of `node` named `nm`."
  [[el path] nm]
  (map-indexed (fn [i c] [c (str path "/*[local-name()='" nm "'][" (inc i) "]")])
               (filter #(= nm (marcxml/local-name %)) (marcxml/elements el))))

(defn- datafields [record tag]
  (filter #(= tag (marcxml/attr (first %) "tag")) (kids record "datafield")))

(defn- subfield
  "The first `code` of `field`, `[text path]`, or nil."
  [field code]
  (some (fn [[sf path]] (when (= code (marcxml/attr sf "code"))
                          (when-let [t (marcxml/text-of sf)] [t path])))
        (when field (kids field "subfield"))))

(defn- first-sub [record tag code] (subfield (first (datafields record tag)) code))

(defn- isni->uri
  "The ISNI's IRI of a `100 $1` that states one (`ISNI0000000121221863`), nil
   for an id of another authority."
  [s]
  (when-let [[_ digits] (re-matches #"(?i)\s*ISNI[\s:]*((?:\d\s*){15}[\dX])\s*" (str s))]
    (str "https://isni.org/isni/" (str/upper-case (str/replace digits #"\s" "")))))

;; --- ingest -----------------------------------------------------------------

(def ^:private ignored
  "What this reader does not report, and why (`palomar.plugins.unread`)."
  {"@schemaLocation" "where the schema is, not the entity"
   "@tag"            "names the field the report names"
   "@code"           "names the subfield the report names"
   "@format"         "the format itself"
   "@id"             "the entity's ARK, which keys it"
   "@type"           "the entity's type, which decides its class"
   "leader"          "the length and layout of the exchange record"})

(defn- unread-losses
  "An import loss for each subfield of `records` no value was read from (ADR
   0205), named by its field and code (`f700_4`)."
  [rid root records read]
  (let [named (into {} (for [r records, [f _ :as field] (kids r "datafield"), [sf path] (kids field "subfield")]
                         [path (str "f" (marcxml/attr f "tag") "_" (marcxml/attr sf "code"))]))
        ids   (into #{} (for [[el :as r] records, [c path] (kids r "controlfield")
                              :when (= (marcxml/attr el "id") (marcxml/text-of c))] path))]
    (unread/losses {:subject rid :format "intermarc-ng" :label "INTERMARC-NG" :read (into ids read) :ignored ignored}
                   (for [l (unread/xml-leaves root read)]
                     (if-let [n (named (:path l))] (assoc l :field n :name n) l)))))

(defn- read-graph
  "Parse an INTERMARC-NG marcxchange `xml-string`, the entity-records of one
   Manifestation, into `{:record :losses}`, a single IR record and what of
   the document it does not hold (several Manifestations are an error: one
   record would mix their titles and creators):
   - one LRMoo entity per OEMI entity-record (Œuvre/Expression/Manifestation/Item),
     with its `7xx $3` fundamental relations as `:lrmoo/*` assertions;
   - one `:crm/E21_Person` per Person entity-record (ISNI `:iri` from `100 $1`), and
     each `700 A pour créateur $3` as a `:canon/agent` (the controlled name)
     on a fragment of its own, of role `:creator` on a Work, `:contributor` on
     an Expression or a Manifestation, whose creator (a translator) is not
     the Work's — so the Linked Art export carries the *identified* creator;
   - a floor projection of the Manifestation (`:canon/title`, `:canon/identifier`),
     so the entity graph also converts to the floor targets (DC/MARC21/…).

   `opts` may carry `:record-id` for the graph record id."
  [xml-string opts]
  (let [prov  (model/provenance {:pass :ingest})
        rid   (or (:record-id opts) :intermarc-ng/graph)
        root  (rx/parse-str xml-string)
        root  [root (str "/*[local-name()='" (marcxml/local-name root) "'][1]")]
        recs  (kids root "record")
        ;; the values read, by their paths: `value` is the text of a subfield
        read  (volatile! #{})
        value (fn [[t path]] (when t (vswap! read conj path) t))
        wemi  (for [[el :as r] recs
                    :let [ark (marcxml/attr el "id") kind (type->kind (marcxml/attr el "type"))]
                    :when (and ark kind)]
                {:elem r :ark ark :kind kind :id (model/mint-entity-id kind ark)})
        _     (when (< 1 (count (filter #(= :lrmoo/F3_Manifestation (:kind %)) wemi)))
                (throw (ex-info "intermarc-ng: the document holds several Manifestations; convert the entities of one at a time (ADR 0208)"
                                {:manifestations (map :ark (filter #(= :lrmoo/F3_Manifestation (:kind %)) wemi))})))
        ;; eager, so every read is marked before the accounting
        persons (vec (for [[el :as r] recs
                           :let [ark (marcxml/attr el "id")]
                           :when (and ark (= "Person" (marcxml/attr el "type")))]
                       (let [[a m isni] (map #(first-sub r "100" %) ["a" "m" "1"])
                             iri        (isni->uri (first isni))]
                         (when iri (value isni))
                         {:ark ark :id (model/mint-entity-id :crm/E21_Person ark) :iri iri
                          ;; \"Surname, Forename\"
                          :name (when a (str/join ", " (keep value [a m])))})))
        subjects (for [[el :as r] recs
                       :let [ark (marcxml/attr el "id") kind (subject-type->kind (marcxml/attr el "type"))]
                       :when (and ark kind)]
                   {:elem r :ark ark :kind kind :id (model/mint-entity-id kind ark)})
        wemi-by-ark    (into {} (map (juxt :ark :id)) wemi)
        person-by-ark  (into {} (map (juxt :ark identity)) persons)
        subject-by-ark (into {} (map (juxt :ark identity)) subjects)
        entities (concat
                  (for [c wemi]
                    ;; each entity record is Palomar's node, its ARK an
                    ;; identifier of it, never its IRI (ADR 0158); the
                    ;; Manifestation's is the record's own (`floor`)
                    (model/entity (cond-> {:id (:id c) :kind (:kind c) :key (:ark c) :provenance prov}
                                    (not= :lrmoo/F3_Manifestation (:kind c)) (assoc :identifiers [(:ark c)]))))
                  (for [p persons]
                    (model/entity (cond-> {:id (:id p) :kind :crm/E21_Person :key (:ark p) :provenance prov}
                                    (:iri p) (assoc :iri (:iri p)))))
                  (for [s subjects]
                    (model/entity {:id (:id s) :kind (:kind s) :key (:ark s) :identifiers [(:ark s)] :provenance prov})))
        target (fn [by-ark f] (let [sf (subfield f "3") t (by-ark (first sf))] (when t (value sf) t)))
        labels (for [c wemi
                     :let [lbl (value (first-sub (:elem c) (label-tag (:kind c)) "a"))] :when lbl]
                 (model/assertion {:subject (:id c) :predicate :lrmoo/R33_has_string
                                   :value lbl :status :asserted :provenance prov}))
        links (for [c   wemi
                    [tag {:keys [pred flip?]}] relation-tag
                    f   (datafields (:elem c) tag)
                    :let [tgt (target wemi-by-ark f)] :when tgt
                    :let [[s o] (if flip? [tgt (:id c)] [(:id c) tgt])]]
                (model/assertion {:subject s :predicate pred :value (model/reference o)
                                  :status :asserted :provenance prov}))
        ;; each creator on a fragment of its own, with the role the
        ;; relation states (ADR 0130)
        named    (distinct (for [c wemi
                                 f (datafields (:elem c) "700")
                                 :let [p (target person-by-ark f)] :when (and p (:name p))]
                             [(:name p) (if (= :lrmoo/F1_Work (:kind c)) :creator :contributor)]))
        frags    (map-indexed (fn [i _] (model/fragment {:id (keyword "frag" (str (name rid) ".creator." i)) :source [:intermarc-ng "700" i]}))
                              named)
        creators (mapcat (fn [[nm role] {fid :id}]
                           [(model/assertion {:subject rid :predicate :canon/agent :value (model/reference fid)
                                              :status :asserted :provenance prov})
                            (model/assertion {:subject fid :predicate :canon/agent :value nm :status :asserted :provenance prov})
                            (model/assertion {:subject fid :predicate :canon/role :value role :status :asserted :provenance prov})])
                         named frags)
        subject-labels (for [s subjects
                             :let [lbl (value (first-sub (:elem s) (subject-label-tag (:kind s)) "a"))] :when lbl]
                         (model/assertion {:subject (:id s) :predicate :crm/P190_has_symbolic_content
                                           :value lbl :status :asserted :provenance prov}))
        subject-links (for [c wemi
                            f (mapcat #(datafields (:elem c) %) subject-heading-tags)
                            :let [s (target subject-by-ark f)] :when s]
                        (model/assertion {:subject (:id c) :predicate :crm/P129_is_about
                                          :value (model/reference (:id s)) :status :asserted :provenance prov}))
        manif (first (filter #(= :lrmoo/F3_Manifestation (:kind %)) wemi))
        floor (when manif
                (cond-> [(model/assertion {:subject rid :predicate :canon/identifier
                                           :value (:ark manif) :provenance prov})]
                  (first-sub (:elem manif) "245" "a")
                  (conj (model/assertion {:subject rid :predicate :canon/title
                                          :value (first (first-sub (:elem manif) "245" "a")) :provenance prov}))))
        record (model/record {:id         rid
                              :kind       :intermarc-ng/graph
                              :entities   (vec entities)
                              :fragments  (vec frags)
                              :assertions (vec (concat labels links creators subject-labels subject-links floor))})]
    {:record record
     ;; every read is marked: the record is built
     :losses (vec (unread-losses rid root recs @read))}))

(defn ingest
  "The one record of INTERMARC-NG `xml-string` (`importer`), in a vector."
  [xml-string opts]
  [(:record (read-graph xml-string opts))])

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics [...]})`.
   Every subfield it does not read is an import loss."
  [opts source]
  (let [{:keys [record losses]} (read-graph (if (string? source) source (input/text source)) opts)]
    {:records [record] :diagnostics losses}))

(def plugin
  "INTERMARC-NG entity-relation importer plugin (ADR 0007/0019). No `:mapping`: the
   importer emits the LRMoo entities/relations and the floor projection directly,
   so the `:normalize` phase has nothing to do (the WEMI view is *read*, not
   inferred)."
  {:plugin/spec-version 1
   :id                  :palomar/intermarc-ng
   :input-format        :xml
   :mapping             []
   :importer            importer
   :doc                 "INTERMARC-NG (BnF NOEMI) entity-relation importer — OEMI entity-records onto the LRMoo view, agents + a Manifestation floor projection."})
