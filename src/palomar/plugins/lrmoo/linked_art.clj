(ns palomar.plugins.lrmoo.linked-art
  "Linked Art (https://linked.art) JSON-LD export of the WEMI view. Linked Art is
   a profile of CIDOC CRM as structured JSON-LD; unlike `lrmoo.export`'s
   triple-based JSON-LD this builds the nested resource tree its consumers
   expect.

     F3 Manifestation (+ its F2 Expression) ->  what it is  --conceptually_part_of-->  PropositionalObject
     F1 Work                                 ->  PropositionalObject
     F5 Item                                 ->  HumanMadeObject

   A Manifestation is an edition, an abstract publication, not a physical
   object, and its document has the class of what the record says it is made
   of (`manifestation-class`, ADR 0200): a text a `LinguisticObject`, an image
   or a map a `VisualItem`, a program a `DigitalObject`, and anything else a
   `PropositionalObject`, the class of every work of the mind. Only an F5 Item
   is a `HumanMadeObject`. Linked Art has no edition level between the text and
   the work, so each Expression folds into its Manifestation's document,
   reported as `:under-specified`. One document is emitted per Manifestation,
   each following its own R4/R3 links, and one per Item (its R7).

   Field patterns:
   - title (R33) -> `identified_by` Name, the first classified Primary Name;
     a record with no title says so in its `_label` (`untitled`)
   - identifier  -> `identified_by` Identifier, of the kind its field states
     (`identifier-types`)
   - language    -> a text's `language`; of any other class a statement
   - the designation of the medium -> `classified_as`
   - the statements of the description -> `referred_to_by`, each classified by
     its type (`description/statement-types`)
   - creator     -> `created_by` Creation; what a contributor did, a part of
     it classified by the function (ADR 0199)
   - publication, distribution, manufacture -> `used_for` Activity with its
     actors, `took_place_at` Place and `timespan` (named by the date as
     transcribed)
   - any other agent -> `attributed_by` AttributeAssignment, which assigns the
     agent by the function its source gives
   - the work -> `conceptually_part_of`
   - note        -> `referred_to_by`; an attribution a Credit Line
   - digital     -> a text's `subject_of`, a LinguisticObject
     `digitally_carried_by` an unclassified DigitalObject (ADR 0149); an
     image's (IIIF, LIDO) `representation`
   - rights      -> a URI: `subject_to` Right; a text, or any rights of a IIIF
     manifest's DigitalObject: a rights statement

   Every document is valid against the published JSON schema of its class
   (ADR 0243). What the schema of one class has no property for
   (`class-properties`) is said another way, or declared lost: the events of a
   PropositionalObject are the statements of its description, and the agents
   they name by function are assigned to it; the work of a text or of a program,
   and the subjects of a program, are assigned to it by an AttributeAssignment
   of that very property (`assigned_property`), the model's pattern for a
   relation it has no other way to express; the rights of a program are
   statements. What the profile does not express is reported as
   export loss (ADR 0015). Kept out of the plugin `:exporter` slot to avoid a
   require cycle."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.walk :as walk]
            [palomar.diagnostics :as dx]
            [palomar.identity :as identity]
            [palomar.mentions :as mentions]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.authorship :as authorship]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.content :as content]
            [palomar.plugins.contributions :as contributions]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.lido :as lido]
            [palomar.plugins.lido-rules :as lido-rules]
            [palomar.plugins.lrmoo.description :as description]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.text :as text]))

(def context "https://linked.art/ns/v1/linked-art.json")

;; --- Getty AAT terms (verified against the Linked Art model examples) --------
(def ^:private aat-primary-name  "http://vocab.getty.edu/aat/300404670")
(def ^:private aat-system-number "http://vocab.getty.edu/aat/300435704")
(def ^:private aat-description   "http://vocab.getty.edu/aat/300435416")
(def ^:private aat-brief-text    "http://vocab.getty.edu/aat/300418049")
(def ^:private aat-digital-image "http://vocab.getty.edu/aat/300215302")
(def ^:private aat-publishing    "http://vocab.getty.edu/aat/300054686")
(def ^:private aat-production    "http://vocab.getty.edu/aat/300054713")
(def ^:private aat-credit        "http://vocab.getty.edu/aat/300026687")
(def ^:private aat-rights        "http://vocab.getty.edu/aat/300435434")
(def ^:private aat-genre         "http://vocab.getty.edu/aat/300435443")
(def ^:private aat-language      "http://vocab.getty.edu/aat/300435433")

(defn- type-obj [aat label] {"id" aat "type" "Type" "_label" label})
(defn- statement [content aat label]
  {"type" "LinguisticObject" "content" content "classified_as" [(type-obj aat label)]})
(defn- rights-statement [content] (statement content aat-rights "Copyright/License Statement"))
(defn- rights-uri? [s] (boolean (re-matches #"(?i)https?://\S+" (str s))))
(defn- right-obj
  "A Linked Art `Right` the resource is subject to, classified by the rights
   URI (a Creative Commons licence, a RightsStatements.org statement)."
  [uri]
  {"type" "Right" "classified_as" [{"id" uri "type" "Type" "_label" uri}]})
(defn- name-obj [content] {"type" "Name"
                           "classified_as" [(type-obj aat-primary-name "Primary Name")]
                           "content" content})
(def ^:private aat-languages
  "The AAT terms of the languages museum records are written in, by their
   ISO 639-1 code."
  {"en" ["http://vocab.getty.edu/aat/300388277" "English"]
   "de" ["http://vocab.getty.edu/aat/300388344" "German"]
   "fr" ["http://vocab.getty.edu/aat/300388306" "French"]
   "nl" ["http://vocab.getty.edu/aat/300388256" "Dutch"]
   "it" ["http://vocab.getty.edu/aat/300388474" "Italian"]
   "es" ["http://vocab.getty.edu/aat/300389311" "Spanish"]})

(defn- language-obj
  "The Linked Art `Language` of an `xml:lang` tag, by its primary subtag;
   nil when it has no AAT term here."
  [tag]
  (when-let [[aat label] (aat-languages (text/lower (first (str/split (str tag) #"[-_]"))))]
    {"id" aat "type" "Language" "_label" label}))

(def ^:private identifier-types
  "The AAT type of each kind of identifier (`identifiers/kinds`) the Getty
   vocabulary is known here to have a term for. An EAN, an ISMN, an LCCN and a
   publisher's number have none: they are written with no type."
  {:isbn          ["http://vocab.getty.edu/aat/300417443" "ISBN"]
   :issn          ["http://vocab.getty.edu/aat/300417430" "ISSN"]
   :record-number [aat-system-number "System-Assigned Number"]})

(defn- identifier-obj
  "The `Identifier` of `content` in `record`, typed by the kind the field it
   was read from states (`identifiers/occurrences`), and untyped when none
   does or two state different ones."
  [record content]
  (let [ks (distinct (keep #(when (= content (:value %)) [(:kind %)]) (identifiers/occurrences record)))
        [aat label] (when (= 1 (count ks)) (identifier-types (ffirst ks)))]
    (cond-> {"type" "Identifier" "content" content}
      aat (assoc "classified_as" [(type-obj aat label)]))))
(defn- note-obj [content] {"type" "LinguisticObject"
                           "classified_as" [(assoc (type-obj aat-description "Description")
                                                   "classified_as" [(type-obj aat-brief-text "Brief Text")])]
                           "content" content})
(defn- person-obj
  "A Linked Art actor of type `type`: a Person, or a Group when the
   occurrence names a group or a family (ADR 0113); `type` nil for a name
   whose source states no kind, which `creation-obj` writes as a
   statement (ADR 0118). `iri` (an authority id, e.g. an ISNI URI) is
   attached as `id` when present — an *identified* creator (D7-certified),
   not a bare label."
  [label iri type]
  (cond-> {"type" type "_label" label}
    iri (assoc "id" iri)))

(defn- creation-obj
  "The Creation of a text by `actors` (`person-obj`s): those of a stated
   type carry it out; a name of no stated kind is a statement of the
   Creation (Brief Text), as Linked Art has no actor of no kind (ADR
   0118)."
  [actors]
  (let [{typed true untyped false} (group-by (comp some? #(get % "type")) actors)]
    (cond-> {"type" "Creation"}
      (seq typed)   (assoc "carried_out_by" (vec typed))
      (seq untyped) (assoc "referred_to_by" (mapv #(statement (get % "_label") aat-brief-text "Brief Text") untyped)))))

(defn- text-creators
  "The names of the agents that created the whole of the resource `record`
   describes: of a MARC record, as the creation step reads them
   (`authorship/resource-makers`): the translators of a translated text, else
   the main authors of a content of their own; of any other, its authors
   (`agents/authors`), or its translators when it names any."
  [record]
  (if (authorship/marc? record)
    (distinct (map :name (authorship/resource-makers record)))
    (or (seq (distinct (agents/translators record))) (agents/authors record))))

(defn- creator-locals
  "`{name [node ..]}`: the nodes of `record`'s occurrences
   (`palomar.mentions`) of the text's creators (`text-creators`), by name, in
   document order, each the person its own field identifies
   (`authorship/source-nodes`) or the occurrence's local agent. In a record of
   no MARC family, an author's or a translator's occurrence by its
   responsibility; one of no stated responsibility is no creator's (ADR 0130);
   a creator whose occurrences attest none of this (a MODS name an author by the
   relator code the floor holds) has the local agents of its name's
   occurrences, so that its actor is referenced (ADR 0138)."
  [record]
  (let [by (fn [os] (reduce (fn [m [n node]] (if node (update m n (fnil conj []) node) m)) {} os))]
    (if (authorship/marc? record)
      (let [known (authorship/source-nodes record)]
        (by (for [{n :name m :mention {f :fragment} :evidence} (authorship/resource-makers record)]
              [n (or (known f) (:local m))])))
      (let [ms    (filter #(= :agent (:type %)) (mentions/mentions record))
            names (set (text-creators record))
            named (fn [os] (by (for [m os] [(mentions/full-name record m) (:local m)])))]
        (merge (named (filter #(names (mentions/full-name record %)) ms))
               (named (filter #(agents/author? (:responsibility %) nil) ms)))))))

(declare node-iri)

(defn- persons
  "Linked Art Person objects for the record's `names`. A name given by one
   creator occurrence is one Person: the authority id of the agent the
   source identifies by that name (`agents/identified`, `:via :source`), or
   the node of its local agent when an accepted identity claim identifies
   it (`:via :claim`, the actor is the local agent, and the
   authority, when the export rule allows it, its `equivalent`), else
   the node of its occurrence's local agent, which is the record's own and
   names no one beyond it (ADR 0133); two identified creators keep two ids. A
   name given by two creator occurrences or more is one Person per
   occurrence, each its own local agent's node: one name is no
   identity."
  [record names]
  (let [ids     (agents/identified record)
        iris    (into {} (keep (fn [{:keys [name iri via]}] (when (and name (= :source via)) [name iri]))) ids)
        claimed (set (keep #(when (= :claim (:via %)) (:id %)) ids))
        by-name (group-by :name (filter #(= :claim (:via %)) ids))
        locals  (creator-locals record)
        alts    (mentions/kind-nodes record)
        ;; the node a claim identifies an occurrence's local agent by: its
        ;; own, or, for one of no stated kind, the one an authority's
        ;; stated type gave it
        claim-of (fn [l] (first (filter claimed (cons l (sort (alts l))))))
        kinds   (reduce (fn [m x] (update m (mentions/full-name record x) (fnil conj #{}) (:kind x)))
                        {} (filter #(= :agent (:type %)) (mentions/mentions record)))
        classes (into {} (map (juxt :id :kind)) (:entities record))
        src-ids (into {} (keep (fn [{:keys [name id via]}] (when (and name (= :source via)) [name id]))) ids)
        ;; the type the occurrences of a name state, when they agree on one,
        ;; else the class of the node it is written as: an entity the
        ;; source identifies, or a local agent whose class an authority's
        ;; stated type gave (ADR 0118); none for an Actor of no kind
        type-of (fn [nm node]
                  (let [ks (disj (get kinds nm #{}) nil)]
                    (cond (and (seq ks) (every? #{:group :family} ks)) "Group"
                          (= #{:person} ks)                           "Person"
                          (seq ks)                                    nil
                          :else (case (classes node) :crm/E74_Group "Group" :crm/E21_Person "Person" nil))))]
    (vec (mapcat (fn [nm]
                   (let [ls (get locals nm)]
                     (if (< 1 (count ls))
                       (for [l ls :let [n (or (claim-of l) l)]] (person-obj nm (node-iri record n) (type-of nm n)))
                       ;; the creator's own local agent, when a claim identifies
                       ;; it; with no occurrence read (a record with no native
                       ;; fields), the one local agent of that name a claim identifies
                       ;; else the occurrence's own local agent: a node of
                       ;; the record's, no identity beyond it (ADR 0133)
                       (let [own (if (seq ls)
                                   (some claim-of ls)
                                   (let [cs (distinct (map :id (by-name nm)))] (when (= 1 (count cs)) (first cs))))
                             node (or own (first ls))]
                         ;; an identifier is of the agent of its own field: a name
                         ;; finds the identified one only where no field is read
                         [(person-obj nm
                                      (or (when (empty? ls) (iris nm)) (some->> node (node-iri record)))
                                      (type-of nm (or (when (empty? ls) (src-ids nm)) node)))]))))
                 names))))

(defn- actor-type
  "The Linked Art class of an actor of entity kind `k`, nil for one of none."
  [k]
  (case k :crm/E74_Group "Group" :crm/E21_Person "Person" nil))

(defn- publisher-parts
  "The `carried_out_by` and `referred_to_by` of a Publishing activity whose
   publishers are `ps`, each `[name type iri]`: a publisher whose source
   states its kind is its actor, a `Group` or a `Person`; one whose source
   states none is a statement of the activity (Brief Text), as Linked Art
   has no actor of no kind (ADR 0117)."
  [ps]
  (let [{actors true stated false} (group-by (comp boolean second) ps)]
    (cond-> {}
      (seq actors) (assoc "carried_out_by" (mapv (fn [[n t iri]] (cond-> {"type" t "_label" n} iri (assoc "id" iri))) actors))
      (seq stated) (assoc "referred_to_by" (mapv (fn [[n]] (statement n aat-brief-text "Brief Text")) stated)))))

(defn- publishing
  "A Publishing `Activity` of the publishers `names` — the Linked Art pattern
   for an edition's publication (model/document, Creation and Publication):
   a publisher of a group or family mention a `Group`, of a person mention
   a `Person`, each its mention's node, of none a statement
   (`publisher-parts`). A mention types a publisher only when the name is a
   publisher's alone: an author of the same name is no evidence of what the
   publisher is, one name being no identity (ADR 0133)."
  [record names]
  (let [ms    (group-by #(mentions/full-name record %) (filter :kind (mentions/mentions record)))
        other (into #{} (comp (remove #(= :publisher (:role %))) (map :name)) (agents/occurrences record))
        type  (fn [n] (let [ks (into #{} (map :kind) (get ms n))
                            ls (distinct (keep :local (get ms n)))]
                        (when (and (not (contains? other n)) (= 1 (count ls)))
                          [(cond (and (seq ks) (every? #{:group :family} ks)) "Group"
                                 (= #{:person} ks)                           "Person")
                           (export/entity-iri (first ls))])))]
    (merge {"type"          "Activity"
            "classified_as" [(type-obj aat-publishing "Publishing")]}
           (publisher-parts (for [n names :let [[t iri] (type n)]] [n t (when t iri)])))))

(defn- event-activity
  "An event of a Manifestation (`events-of`) as a Linked Art `Activity`,
   classified by its kind (Publishing, or Production for a production, ADR 0120,
   and none when no field states it, ADR 0134) and by the types it has: who
   carried it out (an E74 Group a `Group`, an E21 Person a `Person`, an
   actor of no stated kind a statement, `publisher-parts`), where, and its
   time-span named by the date as transcribed (the source gives no ISO date
   to bound it)."
  [{:keys [agents places dates kind types]}]
  (let [classes (into (case kind
                        (:production :manufacture) [(type-obj aat-production "Production")]
                        :publication               [(type-obj aat-publishing "Publishing")]
                        [])
                      types)]
    (cond-> (merge {"type" "Activity"}
                   (when (seq classes) {"classified_as" classes})
                   (publisher-parts (for [[id n k] agents]
                                      [n (actor-type k) id])))
      (seq places) (assoc "took_place_at" (mapv (fn [[id n]] {"id" id "type" "Place" "_label" n}) places))
      (seq dates)  (assoc "timespan" {"type" "TimeSpan"
                                      "identified_by" (mapv (fn [d] {"type" "Name" "content" d}) dates)}))))

(defn- address-uri?
  "Whether `s` is an absolute URI: the only thing an `access_point` names. A number of the
   catalogue's own, or a path, is the address of nothing."
  [s]
  (boolean (re-find #"^[A-Za-z][A-Za-z0-9+.-]*:\S" (str s))))

(defn- digital-obj
  "The `VisualItem` an image shows, digitally shown by the image; the rights of
   that image alone (`:canon/image-rights`), when given, are a rights statement
   about it (an embedded VisualItem has no `subject_to`)."
  ([url] (digital-obj url nil))
  ([url rights]
   (cond-> {"type" "VisualItem"
            "digitally_shown_by" [{"type" "DigitalObject"
                                   "classified_as" [(type-obj aat-digital-image "Digital Image")]
                                   "access_point" [{"id" url "type" "DigitalObject"}]}]}
     (seq rights) (assoc "referred_to_by" (mapv rights-statement rights)))))

;; --- reads off the WEMI record ----------------------------------------------

(def ^:private expressed
  "Predicates the Linked Art profile expresses (everything else is export loss)."
  #{:lrmoo/R33_has_string :lrmoo/R3_is_realised_in :lrmoo/R4_embodies :lrmoo/R7_exemplifies
    :canon/agent :canon/role :canon/note :canon/digital-object :canon/identifier
    :canon/rights :canon/image-rights :canon/canvas-rights :canon/rights-scope :canon/note-label})

(defn- titles-of
  "The distinct R33 strings of `subject`, in assertion order."
  [record subject]
  (->> (:assertions record)
       (filter #(and (= subject (:subject %))
                     (= :lrmoo/R33_has_string (:predicate %))
                     (string? (:value %))))
       (map :value)
       distinct
       vec))

(defn- title-of [record subject] (first (titles-of record subject)))

(defn- canon-vals [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value) distinct vec))

(defn- own-identifiers
  "The identifiers of the resource of `record`: not the number of a part of it
   (`identifiers/of-resource?`), which would identify the whole."
  [record]
  (filter (identifiers/of-resource? record) (canon-vals record :canon/identifier)))

(defn- by-value
  "`[[value occurrences] …]` of `pred` in `record` with `coords`, one per
   distinct value, in the order of first occurrence."
  [record pred coords]
  (let [occs (qualified/occurrences record pred coords)]
    (for [v (distinct (map :value occs))]
      [v (filter #(= v (:value %)) occs)])))

(defn- note-objs
  "The statements of `record`'s notes, in order, one per distinct text: an
   attribution (a IIIF `requiredStatement`) is a Credit Line named by its label,
   any other note a Description."
  [record]
  (vec (for [[v occs] (by-value record :canon/note [:canon/note-kind :canon/note-label])]
         (if-let [a (first (filter #(= :attribution (:canon/note-kind %)) occs))]
           (cond-> (statement v aat-credit "Credit Line")
             (:canon/note-label a) (assoc "_label" (:canon/note-label a)))
           (note-obj v)))))

(defn- digital-objs
  "The `representation` of `record`'s images, one per distinct image, each with
   the rights of that image (its own, its Canvas's)."
  [record]
  (vec (for [[url occs] (by-value record :canon/digital-object [:canon/image-rights :canon/canvas-rights])
             :when (address-uri? url)]
         (digital-obj url (distinct (keep identity (mapcat (juxt :canon/image-rights :canon/canvas-rights) occs)))))))

(defn- link-objs
  "The links of the text `record` describes (a MARC 856, a MODS `url`), as
   Linked Art writes a web page: the content (a `LinguisticObject`) a
   `DigitalObject` at that address digitally carries, unclassified, since
   no such source says the link is an image (ADR 0149); the rights of one
   link alone are a statement about its DigitalObject."
  [record]
  (vec (for [[url occs] (by-value record :canon/digital-object [:canon/image-rights :canon/canvas-rights])
             :when (address-uri? url)
             :let [rights (distinct (keep identity (mapcat (juxt :canon/image-rights :canon/canvas-rights) occs)))]]
         {"type" "LinguisticObject"
          "digitally_carried_by" [(cond-> {"type" "DigitalObject" "access_point" [{"id" url "type" "DigitalObject"}]}
                                    (seq rights) (assoc "referred_to_by" (mapv rights-statement rights)))]})))

(defn- own-rights
  "`record`'s rights statements with no scope: the described resource's own,
   which a text may be subject to. Those of a digital surrogate are not the
   text's (`surrogate-rights-losses`)."
  [record]
  (vec (distinct (keep #(when-not (:canon/rights-scope %) (:value %))
                       (qualified/occurrences record :canon/rights [:canon/rights-scope])))))

(defn- indexed
  "`record` with an index of its claims' values by subject and property, which
   `objects` reads: a document looks up every node of every event."
  [{:keys [assertions] :as record}]
  (vary-meta record assoc ::index
             {:of assertions
              :by (delay (persistent! (reduce (fn [m {:keys [subject predicate value]}]
                                                (if (nil? value) m (let [k [subject predicate]] (assoc! m k (conj (get m k []) value)))))
                                              (transient {}) assertions)))}))

(defn- objects
  "The values of property `p` of node `s` of `record`, in order, by its index
   (`indexed`) when it is of these very claims."
  [record s p]
  (let [{:keys [of by]} (::index (meta record))]
    (if (and by (identical? of (:assertions record)))
      (get @by [s p])
      (keep #(when (and (= s (:subject %)) (= p (:predicate %))) (:value %)) (:assertions record)))))

(defn- targets [record s p] (keep #(when (model/reference-value? %) (:value/target %)) (objects record s p)))

(defn- node-iri [record id] (or (:iri (view/entity-by-id record id)) (export/entity-iri id)))

(defn- node-label
  "What names node `id` of `record`: its string, else what the code that identifies
   it stands for (a language, a country), else that code (a function no list here
   names)."
  [record id]
  (or (first (filter string? (objects record id :crm/P190_has_symbolic_content)))
      (let [{:keys [kind identifiers]} (view/entity-by-id record id) code (first identifiers)
            lang (code-names/catalogue-language record)]
        (or (when code (case kind
                         :crm/E56_Language (code-names/language code lang)
                         :crm/E53_Place    (code-names/country code lang)
                         nil))
            code))))

(defn- types-of
  "The `Type` references of node `id` of `record`, by property `p`."
  [record id p]
  (vec (for [t (distinct (targets record id p))]
         {"id" (node-iri record t) "type" "Type" "_label" (node-label record t)})))

(def ^:private class-properties
  "Class of a resource's document -> the properties its JSON schema has among
   those this export writes of some classes only."
  {"LinguisticObject"    #{"language" "about" "subject_to" "used_for"}
   "VisualItem"          #{"conceptually_part_of" "about" "subject_to" "used_for"}
   "DigitalObject"       #{"used_for"}
   "PropositionalObject" #{"conceptually_part_of" "about" "subject_to"}
   "HumanMadeObject"     #{"used_for"}
   "Activity"            #{}})

(defn- has? [class property] (contains? (class-properties class) property))

(defn- event-of
  "Event `ev` of `record`: `{:id :kind :types :agents :places :dates :nodes}`,
   its actors and places as `[iri name kind]` and `:nodes` the event and the
   nodes it reaches."
  [record ev kind]
  (let [ts  (targets record ev :crm/P4_has_time-span)
        pl  (targets record ev :crm/P7_took_place_at)
        ac  (targets record ev :crm/P14_carried_out_by)
        nm  (fn [ids] (vec (for [id (distinct ids) :let [n (node-label record id)] :when n]
                             [(node-iri record id) n (:kind (view/entity-by-id record id))])))]
    {:id ev :kind kind
     :types  (types-of record ev :crm/P2_has_type)
     :agents (nm ac)
     :places (nm pl)
     :dates  (vec (distinct (mapcat #(filter string? (objects record % :crm/P82_at_some_time_within)) ts)))
     :nodes  (set (concat [ev] ts pl ac (targets record ev :crm/P2_has_type)))}))

(defn- by-publisher
  "Event `e` of a Manifestation and its `parts`, as one Activity each: when its
   field tells several publishers apart, each of them carried out a part of it
   that has a place and no function of its own (`events/part-groups`), which the
   date of the whole dates; the whole keeps what is no publisher's, its country,
   and goes when nothing is left."
  [e parts]
  (let [own? (fn [p] (and (empty? (:types p)) (or (seq (:places p)) (seq (:agents p)))))
        theirs (into #{} (comp (filter own?) (mapcat :agents) (map first)) parts)]
    (if (empty? theirs)
      (cons e parts)
      (let [whole (update e :agents (fn [as] (filterv #(not (theirs (first %))) as)))
            dated (map #(if (own? %) (update (assoc % :dates (:dates e)) :nodes into (:nodes e)) %) parts)]
        (if (or (seq (:agents whole)) (seq (:places whole))) (cons whole dated) dated)))))

(defn- events-of
  "The events of Manifestation `manif-id` (`event-of`), in order: those whose
   R24 created it, of the kind their field states (`events/kinds`), each with
   what was done in it, a part each (P9, `by-publisher`); the activities it was
   used for (P16, its distribution); the production of its copies (R27)."
  [record manif-id]
  (let [record (indexed record)
        kinds  (events/kinds record)
        by (fn [p] (distinct (for [a (:assertions record)
                                   :when (and (= p (:predicate a)) (= manif-id (get-in a [:value :value/target])))]
                               (:subject a))))]
    (concat
     (for [ev (by :lrmoo/R24_created)
           ;; a kind no field states is none (ADR 0134)
           :let [kind (get kinds ev)
                 at   #(event-of record % kind)]
           e (by-publisher (at ev) (map at (distinct (targets record ev :crm/P9_consists_of))))]
       e)
     (map #(event-of record % nil) (by :crm/P16_used_specific_object))
     (map #(event-of record % :manufacture) (by :lrmoo/R27_materialized)))))

(defn- makings
  "The productions of the made thing `id` of `record` (`event-of`)."
  [record id]
  (let [record (indexed record)] (map #(event-of record % nil) (distinct (targets record id :crm/P108i_was_produced_by)))))

(defn- production
  "The `Production` of the events `es` (`makings`), the property an object is made by:
   where, when and by whom; two, of two fields, are its parts. Nil of none."
  [es]
  (let [one (fn [e] (assoc (dissoc (event-activity e) "classified_as") "type" "Production"))]
    (case (count es) 0 nil 1 (one (first es)) {"type" "Production" "part" (mapv one es)})))

(defn- activity?
  "Whether event `e` (`event-of`) of `record` is written as an Activity of a
   document of `class`: its schema must have `used_for`, and the event say what
   it is. The creation of a resource whose record codes a country or a date, and
   does not say whether it was published or only made, is no Activity Linked Art
   could name: it is two statements (`event-statements`)."
  [record class {:keys [kind types]}]
  (and (has? class "used_for")
       (or (some? kind) (boolean (seq types)) (nil? (content/types record)))))

(defn- function-types
  "The types of event `e` that are functions of its agents, not its own kind."
  [{:keys [types]}]
  (remove #(= (get % "id") (:iri (description/distributing))) types))

(defn- typed-statement
  "A statement of `content`, of the type `place` has among those of the
   description (`description/statement-types`)."
  [content place]
  (let [{:keys [id iri label]} (description/statement-type place)]
    {"type" "LinguisticObject" "content" content
     "classified_as" [{"id" (or iri (export/entity-iri id)) "type" "Type" "_label" label}]}))

(defn- event-statements
  "What the `events` (`event-of`) of `record` that are no Activity say and the
   statements of its description, whose texts are `said`, do not: the country
   and the date its codes give."
  [record events said]
  (let [country? (fn [[_ n _]] (some #(= n (code-names/country % (code-names/catalogue-language record))) (mapcat #(statements/texts % :iso-3166 :marc) (statements/of-area record :country))))
        coded    (into #{} (keep #(:text (statements/coded-period %))) (statements/of-area record :coded-date))
        ;; by a statement of the date itself, or by the date a field transcribes
        dates    (mapcat #(statements/texts % :date :manufacture-date) (statements/of-area record :publication))
        held?    (fn [t] (or (some #(= (cov/twin-text %) (cov/twin-text t)) said) (some #(str/includes? % (str t)) dates)))]
    (distinct
     (concat (for [e events [_ n _ :as p] (:places e) :when (country? p)] (typed-statement n :country-of))
             (for [e events d (:dates e) :when (and (coded d) (not (held? d)))] (typed-statement d :date-of))))))

(defn- text-iri [m] (or (:iri m) (export/entity-iri (:id m))))

(def ^:private subject-types
  "Subject kind -> the type of its Linked Art reference; a family, a body
   and a meeting are each a `Group`, a kind not stated a `Type`."
  {:topic "Type" :genre "Type" :person "Person" :family "Group" :corporate "Group" :meeting "Group"
   :place "Place" :period "Period" :event "Event" :work "PropositionalObject"})

(defn- subject-type
  "The type of subject `s`'s Linked Art reference: a heading with
   subdivisions is a `Type`, a concept, whatever its entry element names
   (ADR 0123); any other by its kind (`subject-types`)."
  [{:keys [kind subdivisions]}]
  (if (seq subdivisions) "Type" (get subject-types kind "Type")))

(defn- subject-links
  "The subjects the WEMI view links (`subjects/links`), each with its node's
   IRI, `{:assertion :subject :iri}`."
  [record]
  (let [ents (into {} (map (juxt :id identity)) (:entities record))]
    (for [{:keys [node] :as l} (subjects/links record)]
      (assoc l :iri (or (:iri (ents node)) (export/entity-iri node))))))

(defn- subject-refs
  "`[about classified]` for the one text of `record`: what it is about,
   each a reference of its kind (`subject-types`); its forms, each a `Type`
   classified as a genre (aat:300435443), whether of the content or of the
   carrier: a Linked Art text has no level for either. An index term is a
   statement about the text (`description-objs`)."
  [record]
  (let [ls (subject-links record)]
    ;; two fields of one heading have one node, one reference
    [(vec (distinct (for [{{:keys [heading relation] :as s} :subject iri :iri} ls :when (= :about relation)]
                      {"id" iri "type" (subject-type s) "_label" heading})))
     (vec (distinct (for [{{:keys [heading relation]} :subject iri :iri} ls :when (= :form relation)]
                      {"id" iri "type" "Type" "_label" heading "classified_as" [(type-obj aat-genre "Genre")]})))]))

(defn la-read-back
  "Subject `s` as its Linked Art reference says it: its heading, its
   relation, its kind as far as the reference's type tells it (a `Type` is
   a genre as a classification, a topic as what the text is about; a
   `Group` says no kind), its id when it is an IRI; no scheme, source,
   language or subdivision: a reference's `_label` has no language."
  [{:keys [kind relation] :as s}]
  (let [t (cond (= :form relation) "Type" (= :index-term relation) (if (= :term kind) ::term "Group") :else (subject-type s))]
    (assoc s
           :kind (case t
                   "Type"  (if (= :form relation) :genre :topic)
                   "Group" nil
                   kind)
           :id (subjects/iri-id s) :element-ids {} :scheme nil :source nil :lang nil :subdivisions [])))

(defn- texts
  "One `{:manif :expr :work}` per Manifestation of `record`, each following its own
   R4 (to its Expression) and that Expression's R3 (to its Work) — never the
   record's first Expression or Work."
  [record]
  (for [m (view/described record)
        :let [e (first (view/expression-of record (:id m)))
              w (when e (first (view/work-of record e)))]]
    {:manif m :expr e :work w}))

(def ^:private untitled
  "The label of a resource whose source gives it no title."
  "[no title in its source]")

(defn- manifestation-class
  "The Linked Art class of the resource `record` describes, by what the record
   says it is made of (`content/types`, ADR 0200): a text (written, or
   spoken) is a `LinguisticObject`, with pictures too when its leader says it
   is a text or an electronic one; images and maps are a `VisualItem`;
   programs and data a `DigitalObject`. Music, notated or recorded, a published
   object, a mixture and what the record does not say are a
   `PropositionalObject`, which every Manifestation is. A performance is an
   `Activity`, and a made thing a `HumanMadeObject` (`content/described-class`).
   A record of a format with no such code is one of a text."
  [record]
  (let [ts (content/types record)]
    (cond
      (content/performance? record)              "Activity"
      (content/object? record)                   "HumanMadeObject"
      (nil? ts)                                  "LinguisticObject"
      (empty? ts)                                "PropositionalObject"
      (every? #{:txt :spw} ts)                   "LinguisticObject"
      (and (ts :txt) (#{:txt :software} (content/leader-type record))) "LinguisticObject"
      (every? #{:sti :cri :tdi} ts)              "VisualItem"
      (= #{:software} ts)                        "DigitalObject"
      :else                                      "PropositionalObject")))

(defn- actor-ref
  "The actor of node `node` (an entity, `contributions/occurrences`) as `record`
   has it, named `n`: `{:type :iri :name}`."
  [record node n]
  (let [e (or (view/entity-by-id record (:id node)) node)]
    {:type (actor-type (:kind e)) :iri (or (:iri e) (export/entity-iri (:id e))) :name n}))

(defn- done-by
  "What `m` says with its actor `a` (`actor-ref`) at `k`; one of no stated kind
   is a statement of `m`, as Linked Art has no actor of no kind (ADR 0118)."
  [m k {:keys [type iri name]}]
  (if type
    (assoc m k [{"id" iri "type" type "_label" name}])
    (assoc m "referred_to_by" [(statement name aat-brief-text "Brief Text")])))

(defn- function-ref
  "The Type of a function, by its name; nil of none, or of a code no list names, which a
   reference has no place for (ADR 0310)."
  [{:keys [type]}]
  (when (:label type) {"id" (or (:iri type) (export/entity-iri (:id type))) "type" "Type" "_label" (:label type)}))

(defn- assignment
  "The AttributeAssignment of an agent by the function of reference `f`, which classifies
   it, or by none. `assigned_property` names a relationship of Linked Art, and no such
   function is one: it is left out (ADR 0311)."
  [f]
  (cond-> {"type" "AttributeAssignment"} f (assoc "classified_as" [f] "_label" (get f "_label"))))

(defn- agent-objs
  "The functions of `record`'s agents its events do not write (ADR 0199):
   `{:parts [Creation ..] :assigned [AttributeAssignment ..]}`. A function of
   making the content is a part of its Creation, and so is an author's when
   the Creation is carried out by the author (`creators`, actor references); any other
   relation is an assignment of the agent, classified by its function
   (`assignment`). An agent of no
   function that the Creation or an event (`agents`, names) already says is
   not said to be related as well, nor one of a named function in another that no list
   names, unless the named one is of a copy, and said elsewhere."
  [record creators agents]
  (let [ids   (set (keep #(get % "id") creators))
        names (set (keep #(when-not (get % "type") (cov/twin-text (get % "_label"))) creators))
        said  (into #{} (map cov/twin-text) (concat (map #(get % "_label") creators) agents))
        named (fn [us] (or (seq (filter #(and (:label (:type %)) (not= :copy (:in %))) us)) us))
        uses  (for [{n :name node :node us :uses} (contributions/occurrences record) u (named us)]
                [(actor-ref record node n) u])
        made? (fn [{:keys [iri type name]} {:keys [in status]}]
                (or (= :creation in)
                    (and (= :author in) (not= :proposed status)
                         (or (contains? ids iri) (and (nil? type) (contains? names (cov/twin-text name)))))))]
    {:parts    (vec (distinct (for [[a u] uses :when (and (made? a u) (:type u))]
                                (done-by (if-let [f (function-ref u)] {"type" "Creation" "classified_as" [f]} {"type" "Creation"}) "carried_out_by" a))))
     :assigned (vec (distinct (for [[a u] uses :when (and (#{:author :related :performance} (:in u)) (not (made? a u))
                                                          (or (:type u) (not (said (cov/twin-text (:name a))))))
                                    :let [f (function-ref u)]]
                                (done-by (assignment f) "assigned" a))))}))

(defn- description-objs
  "What the statements of the description say of the text `manif`, of
   Expression `expr` (ADR 0198): `{:statements :types :languages}`, texts that
   refer to it, the designations of its medium, the languages of its text as
   `Language` references, by name: one whose code no list names is not said (ADR 0310)."
  [record manif expr]
  (let [;; a form the record states is a classification (`subject-refs`), not a
        ;; statement or a designation of the medium
        ruled  (fn [a] (get-in a [:provenance :rule]))
        record (indexed (update record :assertions
                                (fn [as] (remove #(and (= manif (:subject %))
                                                       (or (= :rule.subjects/term (ruled %))
                                                           (and (= :rule.subjects/link (ruled %)) (= :crm/P2_has_type (:predicate %)))))
                                                 as))))]
    {:statements (vec (for [n (distinct (targets record manif :crm/P67i_is_referred_to_by))
                            :let [t (first (objects record n :crm/P190_has_symbolic_content))] :when t]
                        {"type" "LinguisticObject" "content" t "classified_as" (types-of record n :crm/P2_has_type)}))
     :types      (types-of record manif :crm/P2_has_type)
     :languages  (vec (for [l (distinct (targets record expr :crm/P72_has_language))
                            :let [n (node-label record l)] :when (not= n (first (:identifiers (view/entity-by-id record l))))]
                        {"id" (node-iri record l) "type" "Language" "_label" n}))}))

(defn- event-assignments
  "The agents the `events` of a document that has no `used_for` name by function
   (the publisher of a heading), each assigned to the resource by it, as any
   other relation (`agent-objs`)."
  [events]
  (for [e events f (function-types e) [id n k] (:agents e)]
    (done-by (assignment f) "assigned" {:type (actor-type k) :iri id :name n})))

(defn- relation
  "The `attributed_by` that relates a resource to `refs` by `property`, one its
   schema does not have: an assignment of them by that property."
  [property refs]
  {"type" "AttributeAssignment" "assigned_property" property "assigned" refs})

(defn- work-ref
  "The reference to Work `work` of `record`, titled `title`; the identifiers
   its source states that are URIs (an INTERMARC-NG work's ARK, ADR 0158) are
   its `equivalent`, as a reference has no other place for one."
  [record work title]
  (let [we  (or (view/entity-by-id record work) {:id work})
        ids (filter #(re-matches #"(?i)(?:https?://|ark:/)\S+" (str %)) (:identifiers we))]
    (cond-> {"id" (text-iri we) "type" "PropositionalObject"}
      title     (assoc "_label" title)
      (seq ids) (assoc "equivalent" (mapv (fn [i] {"id" i "type" "PropositionalObject"}) ids)))))

(defn- performed
  "Where and when the performance `node` of `record` took place, and who carried it
   out, as properties of its own `Activity`: an event of no kind (`event-of`),
   whose agents are those of its parts, which Linked Art gives an Activity no
   place for: their functions are assignments (`agent-objs`)."
  [record node]
  (let [e (event-of record node nil)]
    (dissoc (event-activity (assoc e :types [] :agents (vec (distinct (mapcat #(:agents (event-of record % nil)) (targets record node :crm/P9_consists_of)))))) "type" "classified_as")))

(defn- text-doc
  "The Linked Art document of one Manifestation (`manifestation-class`): the
   resource as published (Linked Art has no edition level, so the Expression folds into it). With
   `record-fields?`, the record-level canonical fields (creators, publishers,
   notes, images, identifiers) attach to it. What the schema of its class has no
   property for (`class-properties`) is assigned to it or is a statement."
  [record {:keys [manif expr work]} record-fields?]
  (let [work-title (when work (title-of record work))
        ;; every string of the Manifestation, then of the Expression that folds
        ;; into it, is a Name of this text; the first is its primary name
        names      (distinct (concat (titles-of record (:id manif)) (when expr (titles-of record expr))))
        title      (or (first names) work-title)
        others     (map #(dissoc (name-obj %) "classified_as") (rest names))
        class      (manifestation-class record)
        ;; what has no Creation relates its author by function (`agent-objs`)
        creators   (when (and record-fields? (not (#{"Activity" "HumanMadeObject"} class))) (persons record (text-creators record)))
        publishers (when record-fields? (seq (remove events/unnamed? (agents/with-role record :publisher))))
        {events true untold false} (group-by #(activity? record class %) (events-of record (:id manif)))
        {:keys [parts assigned]} (when record-fields? (agent-objs record creators (concat publishers (mapcat (comp (partial map second) :agents) (concat events untold)))))
        {:keys [statements types languages]} (when record-fields? (description-objs record (:id manif) expr))
        text?      (= "LinguisticObject" class)
        ;; the notes, and the rights stated as text; a rights URI is a Right
        ;; the text is subject to
        rights     (when record-fields? (own-rights record))
        right?     (fn [r] (and (has? class "subject_to") (rights-uri? r)))
        shown      (when (and record-fields? (= "Activity" class)) (performed record (:id manif)))
        made       (when (= "HumanMadeObject" class) (production (makings record (:id manif))))
        notes      (when record-fields?
                     (-> statements
                         ;; a performer of no stated kind
                         (into (get shown "referred_to_by"))
                         (into (event-statements record untold (map #(get % "content") statements)))
                         ;; the publisher no event of a class without events says
                         (into (when (and (empty? events) (not (has? class "used_for")))
                                 (let [said (into #{} (comp (mapcat :agents) (map (comp cov/twin-text second))) untold)]
                                   (for [p publishers :when (not (or (said (cov/twin-text p)) (said (cov/twin-text (events/agent-name p)))
                                                                     (some #(str/includes? (cov/twin-text (get % "content")) (cov/twin-text p)) statements)))]
                                     (typed-statement p :publication)))))
                         ;; only a text has a language: of anything else the
                         ;; record's code for it is a statement
                         (into (when-not text? (for [n (keep #(get % "_label") languages)] (statement n aat-language "Language Statement"))))
                         (into (note-objs record))
                         (into (map rights-statement (remove right? rights)))))
        links      (when record-fields? (link-objs record))
        [abouts forms] (when record-fields? (subject-refs record))
        ;; the node's IRI is Palomar's (ADR 0158); the identifiers are
        ;; those the record states (ADR 0123)
        idents     (if record-fields? (mapv (partial identifier-obj record) (own-identifiers record)) [])
        works      (when work [(work-ref record work work-title)])
        assigned   (vec (distinct (concat assigned
                                          (when record-fields? (event-assignments untold))
                                          (when (and works (not (has? class "conceptually_part_of"))) [(relation "conceptually_part_of" works)])
                                          (when (and (seq abouts) (not (has? class "about"))) [(relation "about" abouts)]))))]
    (cond-> (merge {"@context" context
                    "id"       (text-iri manif)
                    "type"     class
                    "_label"   (or title untitled)}
                   (when shown (dissoc shown "referred_to_by")))
      (or title (seq idents)) (assoc "identified_by" (-> (if title [(name-obj title)] [])
                                                         (into others)
                                                         (into idents)))
      (or (seq creators) (seq parts))
      (assoc "created_by" (cond-> (creation-obj creators) (seq parts) (assoc "part" parts)))
      (seq assigned)          (assoc "attributed_by" assigned)
      made                    (assoc "produced_by" made)
      (and text? (seq languages)) (assoc "language" languages)
      ;; the publication events say who published, where and when; without
      ;; them the record's publishers make one Publishing activity
      (seq events)            (assoc "used_for" (mapv event-activity events))
      (and (empty? events) (empty? untold) (seq publishers) (has? class "used_for")) (assoc "used_for" [(publishing record publishers)])
      (and works (has? class "conceptually_part_of")) (assoc "conceptually_part_of" works)
      (some right? rights)    (assoc "subject_to" (mapv right-obj (filter right? rights)))
      (seq notes)             (assoc "referred_to_by" notes)
      (seq links)             (assoc "subject_of" links)
      (or (seq types) (seq forms)) (assoc "classified_as" (into types forms))
      (and (seq abouts) (has? class "about")) (assoc "about" abouts))))

(defn- item-doc
  "The Linked Art `HumanMadeObject` for one F5 Item: a physical copy that
   `carries` what the Manifestation it exemplifies (R7) publishes, or `shows`
   it when that is an image."
  [record item]
  (let [m     (some->> (first (view/manifestation-of record (:id item))) (view/entity-by-id record))
        title (or (title-of record (:id item)) (when m (title-of record (:id m))))
        class (manifestation-class record)
        iri   (or (:iri item) (export/entity-iri (:id item)))]
    (cond-> {"@context" context
             "id"       iri
             "type"     "HumanMadeObject"
             "_label"   (or title untitled)}
      title (assoc "identified_by" [(name-obj title)])
      m     (assoc (if (= "VisualItem" class) "shows" "carries")
                   [(cond-> {"id" (text-iri m) "type" class} title (assoc "_label" title))]))))

(def ^:private iiif-presentation "http://iiif.io/api/presentation/3/context.json")

(defn- manifest? [record] (= :iiif/manifest (:kind record)))

(defn- manifest-doc
  "The Linked Art `DigitalObject` for a IIIF manifest: the
   manifest is a digital presentation, which conforms to the IIIF Presentation
   API and is retrieved at its own URL. What it presents — a book, a painting,
   a sculpture — the manifest does not say, so no `LinguisticObject` or
   `HumanMadeObject` is asserted; its labels are the presentation's names, its
   summary a statement about it, its images its representations. Its rights
   and its `requiredStatement` are statements about it too (a rights statement,
   a credit line): the DigitalObject schema has no `subject_to`. Its providers
   have no place in it and are reported. Its
   metadata's agents are the presented thing's, not the manifest's, and are
   reported as loss (`export-losses`)."
  [record]
  (let [ms     (view/described record)
        names  (distinct (mapcat #(titles-of record (:id %)) ms))
        url    (let [s (:source record)] (when (and (string? s) (re-find #"^https?://" s)) s))
        ;; a DigitalObject has no `subject_to` (digital.json): its rights, a
        ;; URI or a text, are a rights statement about it
        notes  (into (note-objs record) (map rights-statement (canon-vals record :canon/rights)))
        digis  (digital-objs record)
        idents (own-identifiers record)]
    (cond-> {"@context"    context
             "id"          (or url (some-> (first ms) text-iri) (export/entity-iri (:id record)))
             "type"        "DigitalObject"
             "_label"      (or (first names) url "IIIF manifest")
             "conforms_to" [{"id" iiif-presentation "type" "InformationObject" "_label" "IIIF Presentation API 3"}]}
      (or (seq names) (seq idents)) (assoc "identified_by" (-> (if (seq names) [(name-obj (first names))] [])
                                                               (into (map #(dissoc (name-obj %) "classified_as") (rest names)))
                                                               (into (map (partial identifier-obj record) idents))))
      url             (assoc "access_point" [{"id" url "type" "DigitalObject"}])
      (seq notes)     (assoc "referred_to_by" notes)
      (seq digis)     (assoc "representation" digis))))

;; --- a museum object (LIDO, ADR 0052) -----------------------------------------

(def ^:private aat-accession   "http://vocab.getty.edu/aat/300312355")
(def ^:private aat-materials   "http://vocab.getty.edu/aat/300435429")
(def ^:private aat-dimensions  "http://vocab.getty.edu/aat/300435430")
(def ^:private aat-provenance  "http://vocab.getty.edu/aat/300444174")
(def ^:private aat-inscription "http://vocab.getty.edu/aat/300028702")

(def ^:private dimension-types
  "A LIDO measurement type → its AAT dimension type."
  {"height" ["http://vocab.getty.edu/aat/300055644" "Height"]
   "width"  ["http://vocab.getty.edu/aat/300055647" "Width"]
   "depth"  ["http://vocab.getty.edu/aat/300072633" "Depth"]
   "weight" ["http://vocab.getty.edu/aat/300056240" "Weight"]
   "diameter" ["http://vocab.getty.edu/aat/300055624" "Diameter"]})

(def ^:private units
  "A LIDO measurement unit → its AAT unit."
  {"cm" ["http://vocab.getty.edu/aat/300379098" "centimeters"]
   "mm" ["http://vocab.getty.edu/aat/300379097" "millimeters"]
   "m"  ["http://vocab.getty.edu/aat/300379099" "meters"]
   "in" ["http://vocab.getty.edu/aat/300379100" "inches"]
   "kg" ["http://vocab.getty.edu/aat/300379226" "kilograms"]
   "g"  ["http://vocab.getty.edu/aat/300379225" "grams"]})

(defn- object? [record] (= :lido/object (:kind record)))

(defn- native-strings [record p]
  (keep #(when (and (= p (:predicate %)) (string? (:value %))) (:value %)) (:assertions record)))

(defn- native-fields [record p]
  (keep #(when (and (= p (:predicate %)) (model/structured-value? (:value %))) (:value/fields (:value %)))
        (:assertions record)))

(defn- event-strings
  "The `p` strings of `record` read in its LIDO event `k` (`lido/event-key`)."
  [record p k]
  (keep #(when (and (= p (:predicate %)) (string? (:value %)) (= k (lido/event-key %))) (:value %))
        (:assertions record)))

(defn- production-strings
  "The `p` strings of `record` read in a production or in no event: what is
   said of the object itself."
  [record p]
  (let [ks (lido/material-keys record)]
    (keep #(when (and (= p (:predicate %)) (string? (:value %)) (lido/of-production? ks (lido/event-key %))) (:value %))
          (:assertions record))))

(defn- event-descriptions [record n] (event-strings record :lido/event-description n))

(defn- provenance-event?
  "True for a LIDO provenance event (`lido00227`, or so termed)."
  [{:keys [type label]}]
  (boolean (or (some-> type (str/ends-with? "lido00227"))
               (#{"provenance" "provenienz"} (some-> label text/lower)))))

(defn- type-ref [{:keys [uri label]} kind]
  (cond-> {"id" uri "type" kind} label (assoc "_label" label)))

(defn- instant
  "A LIDO year, month or date as an `xsd:dateTime`, the start (`end?` false)
   or the end of the period it names, or nil when it is none of them or names
   no day of the calendar (\"1890-02-30\", \"1890-13\"): such a bound is
   declared lost (`unwritable-bounds`, ADR 0141). A year has at least four
   digits in `xsd:dateTime`: 800 is `0800`; a month ends on its last day.
   A year before the common era, or zero, is none: its numbering
   (historical in the source, astronomical in XSD 1.1) is not established
   (`before-the-era?`, ADR 0156)."
  [s end?]
  (when s
    (when-let [[_ sign y m d] (re-matches #"(-?)(\d{1,4})(?:-(\d{2})(?:-(\d{2}))?)?" (str/trim s))]
      (let [year  (cond-> (parse-long y) (= "-" sign) -)
            month (if m (parse-long m) (if end? 12 1))]
        (when (and (pos? year) (<= 1 month 12))
          (let [last-day (.lengthOfMonth (java.time.YearMonth/of (int year) (int month)))
                day      (if d (parse-long d) (if end? last-day 1))]
            (when (<= 1 day last-day)
              (text/fmt "%s%04d-%02d-%02dT%s" sign (parse-long y) month day (if end? "23:59:59Z" "00:00:00Z")))))))))

(defn- before-the-era?
  "True for a LIDO date whose year is negative or zero (`-0200`, `0000`,
   the `-9999` of an open bound)."
  [s]
  (boolean (some->> s str/trim (re-matches #"(?:-\d{1,4}|0{1,4})(?:-\d{2}(?:-\d{2})?)?"))))

(defn- unwritable-bounds
  "The losses of the bounds of `record`'s dated events (its productions and
   acquisitions, the events this profile gives a time-span) that are no year,
   month or day of the calendar: not written as a time-span's begin or end
   (ADR 0141)."
  [record]
  (for [ev (native-fields record :lido/event)
        :when (#{"production" "acquisition"} (:kind ev))
        [k end?] [[:earliest false] [:latest true]]
        :let [v (get ev k)]
        :when (and (string? v) (not (str/blank? v)) (nil? (instant v end?)))]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/event :value ev :fields [k]
              :message (str "the " (name k) " date " (pr-str v) " of the " (:kind ev) " event "
                            (if (before-the-era? v)
                              (str "is before the common era, in a numbering the source does not state (`xsd:dateTime` of XSD 1.1"
                                   " numbers astronomically)")
                              "is no year, month or day of the calendar")
                            ": not written as a bound of its Linked Art time-span")})))

(defn- dimension-obj
  "The Linked Art `Dimension` of a LIDO measurement, or nil when its value is
   no number (\"ca. 5\", \"NaN\") or its unit has no AAT term (`object-losses`).
   What it measures (its extent: the frame, the sheet) is a type of it too,
   the node the CIDOC CRM view names (review of 2026-11-09, L4)."
  [rid {:keys [type value unit extent]}]
  (let [v (some-> (lido/number-value value) parse-double)
        [uid ulabel] (get units (some-> unit text/lower))
        [tid tlabel] (get dimension-types (some-> type text/lower))
        types (cond-> []
                tid    (conj (type-obj tid tlabel))
                extent (conj (type-obj (export/entity-iri (lido/extent-node rid extent)) extent)))]
    (when (and v uid)
      (cond-> {"type" "Dimension" "value" v "unit" {"id" uid "type" "MeasurementUnit" "_label" ulabel}}
        (seq types) (assoc "classified_as" types)))))

(defn- object-id [record]
  (export/entity-iri (or (some #(when (#{:crm/E22_Human-Made_Object :crm/E19_Physical_Object} (:kind %)) (:id %)) (:entities record))
                         (:id record))))

(defn- visual-iri [record] (str (object-id record) "/visual"))

(defn- stated-doings
  "`[event-node agent-node]` → what `record` states the agent did in that
   event (asserted only): `#{predicate…}`. By event: an
   authority's actor of two events did in each what that event says."
  [record]
  (reduce (fn [m a] (if (and (= :asserted (:status a)) (model/reference-value? (:value a))
                             (#{:crm/P14_carried_out_by :crm/P11_had_participant :crm/P15_was_influenced_by} (:predicate a)))
                      (update m [(:subject a) (:value/target (:value a))] (fnil conj #{}) (:predicate a))
                      m))
          {} (:assertions record)))

(defn- production-node
  "The node the CIDOC CRM view makes of production event `n` of record `rid`."
  [rid n]
  (model/mint-entity-id :crm/E12_Production [(str rid) n]))

(defn- object-docs
  "The Linked Art documents of a museum object (ADR 0052): its
   `HumanMadeObject` and, when its record names subjects or rights for the
   work's image content, the `VisualItem` it shows. They are read from the
   LIDO values: titles as names, the inventory number as an accession number,
   work types and classifications, dimensions (with their AAT type and unit),
   materials, its production (actors, time-span, place, techniques), its
   acquisitions, its keeper, its images, and statements for what Linked Art
   carries only as text (materials and measurements as displayed, the
   description, inscriptions, provenance)."
  [record]
  (let [strs     #(native-strings record %)
        flds     #(native-fields record %)
        titles   (distinct (strs :lido/title))
        ;; a title's languages, each a Linked Art Language
        in-langs (fn [nm t] (let [ls (distinct (keep #(when (= t (:content %)) (language-obj (:lang %))) (flds :lido/title-name)))]
                              (cond-> nm (seq ls) (assoc "language" (vec ls)))))
        events   (sort-by (comp lido/event-order :index) (flds :lido/event))
        actors   (flds :lido/actor)
        mats     (flds :lido/material)
        prod     (first (filter #(= "production" (:kind %)) events))
        ;; the object's other productions are parts of its production; a
        ;; design is none, which LIDO does not say which production used: it
        ;; is reported, not written
        more-prods (rest (filter #(= "production" (:kind %)) events))
        pkeys    (lido/material-keys record)
        acqs     (filter #(= "acquisition" (:kind %)) events)
        in-event (fn [n xs] (filter #(= n (:event %)) xs))
        ;; an actor with no authority id is the record's own node, as in the
        ;; CRM view (scoped to the record, ADR 0041): a reference, not an identity
        ;; a Person or a Group, as its type says; an actor whose type says
        ;; neither is no Linked Art actor (`untyped-actor-losses`, ADR 0115)
        actor    (fn [{:keys [name uri type position] :as a}]
                   (let [kind (lido/actor-class type)]
                     (when (#{:crm/E21_Person :crm/E74_Group} kind)
                       ;; an event's actor is the node the CRM view's rules make
                       ;; of it, its occurrence
                       {"id"     (or uri (export/entity-iri (if position
                                                              (lido-rules/agent-node (:id record) a)
                                                              (model/mint-entity-id kind [(str (:id record)) name]))))
                        "type"   (if (= :crm/E74_Group kind) "Group" "Person")
                        "_label" name})))
        timespan (fn [{:keys [date earliest latest]}]
                   (let [b (instant earliest false) e (instant latest true)]
                     (when (or date b e)
                       (cond-> {"type" "TimeSpan"}
                         date (assoc "identified_by" [(dissoc (name-obj date) "classified_as")])
                         b    (assoc "begin_of_the_begin" b)
                         e    (assoc "end_of_the_end" e)))))
        place-ids (fn [ev] (filter #(nil? (nt/iri-problem %)) (event-strings record :lido/event-place-id (:index ev))))
        ;; only a made object shows anything: of one not said to be made the
        ;; CRM view states neither what it depicts nor what it is about, and
        ;; reports its subjects lost; no role is guessed here (ADR 0098)
        made?    (lido/human-made? record)
        subjects (when made? (flds :lido/subject-concept))
        ;; the persons, groups and places it represents or is about, each
        ;; the node the CRM view's rules make of it (N7)
        shown    (for [p [:lido/subject-person :lido/subject-place] :when made? f (flds p)
                       ;; one IRI, one class: one a concept names is that concept (N7 review)
                       :when (not (contains? (set (keep :uri subjects)) (:uri f)))
                       :let [k (lido-rules/subject-class p f)]
                   ;; one whose type says neither a person nor a group is no
                   ;; Linked Art reference (ADR 0115)
                       :when (not= :crm/E39_Actor k)]
                   (let [n (lido-rules/subject-node (:id record) p f)]
                     {:node n
                      :ref  {"id"     (or (:uri f) (export/entity-iri n))
                             "type"   (case k :crm/E74_Group "Group" :crm/E53_Place "Place" "Person")
                             "_label" (:name f)}}))
        rights   (flds :lido/rights-work-type)
        ;; a former repository is no current custodian
        keepers  (remove :former (flds :lido/keeper))
        notes    (concat (map #(statement % aat-materials "Material Statement") (production-strings record :lido/materials))
                         (map #(statement % aat-dimensions "Dimension Statement") (strs :lido/measurements))
                         (map #(note-obj %) (strs :lido/description))
                         (map #(statement % aat-inscription "Inscription") (strs :lido/inscription))
                         (map #(statement % aat-credit "Credit Line") (strs :lido/credit-line)))
        ;; another event's description: a provenance statement for a
        ;; provenance event, else a description of the event
        prov     (for [ev events :when (not (#{"production" "acquisition"} (:kind ev)))
                       d  (event-descriptions record (:index ev))]
                   (if (provenance-event? ev)
                     (statement d aat-provenance "Provenance Statement")
                     (cond-> (note-obj d) (:label ev) (assoc "_label" (:label ev)))))
        ;; a Production: its creators carry it out; anyone else takes part in
        ;; it, in a part classified by its role
        stated   (stated-doings record)
        production-obj
        (fn [ev]
          (let [n  (:index ev)
                as (in-event n actors)
                ;; what the CRM view's rules state each actor did, read, not
                ;; decided again: carried it out (P14),
                ;; influenced it (P15); who only took part (a commissioner, a
                ;; publisher) or is only proposed or superseded is reported
                did  #(get stated [(production-node (:id record) n) (lido-rules/agent-node (:id record) %)])
                ;; an occurrence a former or uncertain attribution names is
                ;; no doing, though the actor it names did carry the
                ;; production out by another (ADR 0146)
                held (remove #(#{"former" "uncertain"} (:attribution %)) as)
                cs (filter #(and (= "creator" (:responsibility %)) (contains? (did %) :crm/P14_carried_out_by)) held)
                infl (filter #(contains? (did %) :crm/P15_was_influenced_by) as)
                os (filter #(and (not= "creator" (:responsibility %)) (contains? (did %) :crm/P14_carried_out_by)) held)
                ts (timespan ev)
                ps (place-ids ev)
                tq (filter #(and (:uri %) (= "technique" (:role %))) (in-event n mats))]
            (cond-> {"type" "Production"}
              ;; one node an authority names twice in the event (after, and
              ;; author of the text) is written once (K5 review)
              (seq (keep actor cs)) (assoc "carried_out_by" (vec (distinct (keep actor cs))))
              (seq (keep actor infl)) (assoc "influenced_by" (vec (distinct (keep actor infl))))
              (seq (filter actor os)) (assoc "part" (mapv (fn [a] (cond-> {"type" "Production" "carried_out_by" [(actor a)]}
                                                                    (:role a) (assoc "_label" (:role a))
                                                                    (:role-uri a) (assoc "classified_as" [(type-ref {:uri (:role-uri a) :label (:role a)} "Type")])))
                                                          (filter actor os)))
              ts       (assoc "timespan" ts)
              (seq ps) (assoc "took_place_at" (mapv (fn [u] {"id" u "type" "Place"}) ps))
              (seq tq) (assoc "technique" (mapv #(type-ref % "Type") tq)))))
        visual?  (or (seq subjects) (seq shown) (seq rights))
        hmo      (cond-> {"@context" context
                          "id"       (object-id record)
                          "type"     "HumanMadeObject"
                          "_label"   (or (first titles) (first (strs :lido/inventory-number)) (str (:id record)))}
                   (or (seq titles) (seq (strs :lido/inventory-number)))
                   (assoc "identified_by" (vec (concat (when (seq titles) [(in-langs (name-obj (first titles)) (first titles))])
                                                       (map #(in-langs (dissoc (name-obj %) "classified_as") %) (rest titles))
                                                       (map (fn [n] {"type" "Identifier" "content" n
                                                                     "classified_as" [(type-obj aat-accession "Accession Number")]})
                                                            (strs :lido/inventory-number)))))
                   (some :uri (concat (flds :lido/work-type-concept) (flds :lido/classification-concept)))
                   (assoc "classified_as" (vec (keep #(when (:uri %) (type-ref % "Type"))
                                                     (concat (flds :lido/work-type-concept) (flds :lido/classification-concept)))))
                   (seq (keep #(dimension-obj (:id record) %) (flds :lido/dimension)))
                   (assoc "dimension" (vec (keep #(dimension-obj (:id record) %) (flds :lido/dimension))))
                   (seq (filter #(and (:uri %) (not= "technique" (:role %)) (pkeys (:event %))) mats))
                   ;; what it is made of is what its production used
                   (assoc "made_of" (vec (for [m mats :when (and (:uri m) (not= "technique" (:role m)) (pkeys (:event m)))]
                                           (type-ref m "Material"))))
                   prod
                   (assoc "produced_by"
                          ;; the object's other productions (a portfolio's
                          ;; sheets, a print's designing) are parts of it, each
                          ;; with its own creators and participants (G6, review)
                          (cond-> (production-obj prod)
                            (seq more-prods) (update "part" (fnil into [])
                                                     (for [ev more-prods]
                                                       (cond-> (production-obj ev) (:label ev) (assoc "_label" (:label ev)))))))
                   (seq acqs)
                   (assoc "changed_ownership_through"
                          (vec (for [ev acqs
                                     :let [ts (timespan ev)
                                           ds (event-descriptions record (:index ev))]]
                                 (cond-> {"type" "Acquisition"}
                                   (:label ev) (assoc "_label" (:label ev))
                                   ts          (assoc "timespan" ts)
                                   (seq ds)    (assoc "referred_to_by" (mapv #(statement % aat-provenance "Provenance Statement") ds))))))
                   (seq (filter :uri keepers))
                   (assoc "current_custodian" (vec (for [{n :name i :uri} keepers :when i] {"id" i "type" "Group" "_label" n})))
                   (seq (concat notes prov)) (assoc "referred_to_by" (vec (concat notes prov)))
                   (seq (flds :lido/resource))
                   (assoc "representation" (vec (distinct (map #(digital-obj (:url %)) (filter #(and (address-uri? (:url %)) (re-find #"(?i)image" (str (:format %)))) (flds :lido/resource))))))
                   visual? (assoc "shows" [{"id" (visual-iri record) "type" "VisualItem"}]))
        depicted (set (for [a (:assertions record)
                            :when (and (= :crm/P62_depicts (:predicate a)) (= :asserted (:status a)) (model/reference-value? (:value a)))]
                        (:value/target (:value a))))
        ;; what the CRM view's rules say it depicts it represents; any other
        ;; subject, a concept, a person or a place, it is about (K5, N7)
        ;; one node the CRM view says it depicts and is about (two subject
        ;; sets) is written in both (N7 review)
        meant    (set (for [a (:assertions record)
                            :when (and (= :crm/P129_is_about (:predicate a)) (= :asserted (:status a)) (model/reference-value? (:value a)))]
                        (:value/target (:value a))))
        about?   (fn [n] (or (meant n) (not (depicted n))))
        node     #(lido-rules/concept-node (:id record) %)
        ;; one id once: one AAT term YCBA gives twice ("shops", "stores") is
        ;; one node, written under its first label (N7 review)
        once     (fn [refs] (second (reduce (fn [[seen out :as acc] r] (if (seen (get r "id")) acc [(conj seen (get r "id")) (conj out r)])) [#{} []] refs)))
        rep      (once (concat (for [c subjects :when (and (:uri c) (depicted (node c)))] (type-ref c "Type"))
                               (for [{n :node r :ref} shown :when (depicted n)] r)))
        abt      (once (concat (for [c subjects :when (and (:uri c) (about? (node c)))] (type-ref c "Type"))
                               (for [{n :node r :ref} shown :when (about? n)] r)))
        vi       (when visual?
                   (cond-> {"@context" context "id" (visual-iri record) "type" "VisualItem"
                            "_label" (str "Visual content of " (get hmo "_label"))}
                     (seq rep) (assoc "represents" rep)
                     (seq abt) (assoc "about" abt)
                     (seq rights) (assoc "subject_to" (vec (for [r rights]
                                                             (cond-> {"type" "Right"}
                                                               (:label r) (assoc "_label" (:label r))
                                                               (:uri r) (assoc "classified_as" [(type-ref r "Type")])))))))]
    (cond-> [(cond-> hmo (empty? (get hmo "representation")) (dissoc "representation"))]
      vi (conj vi))))

(defn- equivalents
  "The identity claims of `record` Linked Art writes as an `equivalent`
   (`identity/linked-art-equivalent?`: in force, a curator's decision, in
   no conflict, the authority's stated type the agent's kind), each with
   the IRI of its local agent (`:node`), its name, the authority's IRI and
   the actor's Linked Art type, by the agent's kind."
  [record]
  (let [ctx   (identity/context record)
        ents  (:entities ctx)
        names (into {} (for [a (:assertions record) :when (= :crm/P190_has_symbolic_content (:predicate a))]
                         [(:subject a) (:value a)]))]
    (for [a (:assertions record)
          :when (and (identity/relation? (:predicate a)) (model/reference-value? (:value a)))
          :let [iri (:iri (ents (:value/target (:value a))))]
          :when (and (string? iri) (nil? (nt/iri-problem iri)) (identity/linked-art-equivalent? a ctx)
                     (#{:crm/E74_Group :crm/E21_Person} (:kind (ents (:subject a)))))]
      {:claim a :node (export/entity-iri (:subject a)) :name (names (:subject a)) :iri iri
       ;; an actor of no stated kind is no Linked Art actor (ADR 0118)
       :type  (case (:kind (ents (:subject a))) :crm/E74_Group "Group" :crm/E21_Person "Person" nil)})))

(defn- actors-of
  "Every Linked Art `Person` and `Group` of `docs`."
  [docs]
  (let [acc (atom [])]
    (walk/postwalk #(do (when (and (map? %) (#{"Person" "Group"} (get % "type"))) (swap! acc conj %)) %) docs)
    @acc))

(defn- ambiguous-names
  "The names that, on actors bearing no id, are actors of more than one
   type in `docs` (a creator Person and a publisher Group of one name): no
   name of them says which actor a claim is about."
  [docs]
  (into #{} (keep (fn [[nm as]] (when (< 1 (count (distinct (map #(get % "type") as)))) nm)))
        (group-by #(get % "_label") (remove #(get % "id") (actors-of docs)))))

(defn- homonym-names
  "The names of more than one agent occurrence of `record` (a creator's and
   a publisher's of one name, each its own local agent, ADR 0041): an actor
   bearing only that name does not say which of them a claim is about."
  [record]
  (into #{} (keep (fn [[nm ms]] (when (< 1 (count ms)) nm)))
        (group-by #(mentions/full-name record %) (filter #(= :agent (:type %)) (mentions/mentions record)))))

(defn- unclear-names
  "The names an actor bearing no id cannot take an `equivalent` by: on
   actors of several types in `docs` (`ambiguous-names`), or of several
   actor nodes of `record` (`homonym-names`)."
  [record docs]
  (into (ambiguous-names docs) (homonym-names record)))

(defn- with-equivalents
  "`doc` with each Linked Art `Person` or `Group` that stands for a local
   agent of an accepted identity claim given the authority as its
   `equivalent` (ADR 0061: Linked Art's own pattern for an external
   IRI of the same entity, which, unlike `exact_match`, makes no
   `skos:Concept` of the actor). An actor is the agent's when its type is
   the claim's (a Person for a person agent, a Group for a group) and it
   bears the agent's IRI, or, bearing none, its name (the local agent is
   scoped to the record, ADR 0041) — unless the name is on actors of
   several types or of several actor nodes of the record (`ambiguous`,
   `unclear-names`), where it is none's. An actor that already
   is the authority gets none."
  [doc eqs ambiguous]
  (if (empty? eqs)
    doc
    (walk/postwalk
     (fn [m]
       (if (and (map? m) (#{"Person" "Group"} (get m "type")))
         (let [id   (get m "id")
               mine (filter #(and (= (get m "type") (:type %))
                                  (or (= id (:node %))
                                      (and (nil? id) (= (get m "_label") (:name %)) (not (ambiguous (:name %)))))
                                  (not= id (:iri %)))
                            eqs)
               refs (vec (for [[iri es] (sort-by key (group-by :iri mine))]
                           (cond-> {"id" iri "type" (:type (first es))}
                             (:name (first es)) (assoc "_label" (:name (first es))))))]
           (cond-> m (seq refs) (assoc "equivalent" refs)))
         m))
     doc)))

(defn- with-life-dates
  "Document `doc` of `record` with the dates of the life of each person it names
   (ADR 0292). A reference to a person is an id, a type and a label, and no more: the
   first activity or assignment that refers to him is described by a text that gives
   them, `Hugo, Victor (1802-1885)`."
  [record doc]
  (let [lives (into {} (for [{:keys [node mention]} (contributions/occurrences record)
                             :when (and (= :person (:kind mention)) (get-in mention [:dates :text]))]
                         [(:iri (actor-ref record node nil)) (get-in mention [:dates :text])]))
        said  (volatile! #{})
        named (fn [m] (for [k ["carried_out_by" "assigned"] :when (sequential? (get m k))
                            {:strs [id type _label]} (get m k)
                            :when (and (= "Person" type) (lives id) _label (not (@said id)))]
                        (do (vswap! said conj id) (str _label " (" (lives id) ")"))))
        visit (fn visit [x]
                (cond
                  (map? x)        (let [ts (vec (named x)) x (into (empty x) (map (fn [[k v]] [k (visit v)])) x)]
                                    (cond-> x (seq ts) (update "referred_to_by" (fnil into []) (mapv #(typed-statement % :life-dates) ts))))
                  (sequential? x) (mapv visit x)
                  :else           x))]
    (if (empty? lives) doc (visit doc))))

(defn- documents*
  [record]
  (cond
    (manifest? record) [(manifest-doc record)]
    ;; Linked Art has no class but HumanMadeObject: an object its record names
    ;; a natural one (a fossil, a mineral) is not called one
    (object? record)   (if (and (lido/natural? record) (not (lido/human-made? record))) [] (object-docs record))
    :else
    (let [ts (texts record)]
      (into (mapv #(with-life-dates record (text-doc record % (= 1 (count ts)))) ts)
            (map #(item-doc record %) (view/items record))))))

(defn- said-once
  "Document `d` without what its lists of statements and of events say again in the same
   words (ADR 0313). Two agents of one name its Creation states are two (ADR 0118)."
  [d]
  (reduce (fn [d k] (cond-> d (get d k) (update k (comp vec distinct)))) d ["referred_to_by" "used_for"]))

(defn documents
  "The Linked Art JSON-LD documents for `record`'s WEMI view: one per
   Manifestation, of its class (`manifestation-class`), then one `HumanMadeObject` per F5 Item. The record-level
   canonical fields attach to it when the record has exactly one
   Manifestation; with none or several they cannot be attributed and are
   reported as loss (`export-losses`). Empty for a record with neither. An
   actor of an accepted identity claim carries the authority as its
   `equivalent` (`with-equivalents`)."
  [record]
  (let [record (indexed record)
        eqs  (equivalents record)
        docs (documents* record)
        amb  (if (seq eqs) (unclear-names record docs) #{})]
    (mapv #(said-once (with-equivalents % eqs amb)) docs)))

(defn- written-equivalents
  "The ids of `record`'s identity claims its documents write as an
   `equivalent`."
  [record]
  (let [eqs  (equivalents record)
        refs (when (seq eqs)
               (let [acc (atom #{})]
                 (walk/postwalk #(do (when (and (map? %) (contains? % "equivalent"))
                                       (swap! acc into (for [e (get % "equivalent")] [(get % "id") (get % "_label") (get e "id")])))
                                     %)
                                (documents record))
                 @acc))]
    (into #{} (for [{:keys [claim node name iri]} eqs
                    :when (some (fn [[id label e]] (and (= e iri) (or (= id node) (and (nil? id) (= label name))))) refs)]
                (model/assertion-id claim)))))

(defn- ambiguous-equivalents
  "The claims of `record` Linked Art would write as an `equivalent` but
   for their name being unclear (`unclear-names`) and no actor bearing
   their local agent's id: `[[claim name types] ..]`."
  [record]
  (let [eqs (equivalents record)]
    (when (seq eqs)
      (let [docs (documents* record)
            amb  (unclear-names record docs)]
        (for [{:keys [claim name node]} eqs
              ;; an actor bearing the claim's local agent takes it by its id
              :when (and (amb name) (not-any? #(= node (get % "id")) (actors-of docs)))]
          [claim name (sort (distinct (map #(get % "type") (filter #(and (nil? (get % "id")) (= name (get % "_label"))) (actors-of docs)))))])))))

(defn- json-leaves [x]
  (cond (string? x)     [x]
        (number? x)     [(str x)]
        (map? x)        (mapcat json-leaves (vals x))
        (sequential? x) (mapcat json-leaves x)
        :else           []))

(defn event-scopes
  "Where, in the Linked Art `output` of a museum object `record`, each of its
   events is written: `{:predicates #{…} :strings {event-key #{string…}}}`,
   the strings of the production's `produced_by` and of each acquisition's
   `changed_ownership_through`. The fidelity audit looks for an event's
   actors and dates there, not anywhere in the document.
   Nil for any other record."
  [record output]
  (when (and (object? record) (not (str/blank? output)))
    (let [hmo    (some #(let [d (json/read-str %)] (when (= "HumanMadeObject" (get d "type")) d)) (str/split-lines output))
          events (sort-by (comp lido/event-order :index) (native-fields record :lido/event))
          acqs   (filter #(= "acquisition" (:kind %)) events)]
      {:predicates #{:lido/actor :lido/event}
       :strings    (merge (into {} (map (fn [ev doc] [(:index ev) (set (json-leaves doc))])
                                        acqs (get hmo "changed_ownership_through")))
                          ;; the first production is produced_by, the others
                          ;; its last parts: each is looked for in its own (G6 review)
                          (let [prods (filter #(= "production" (:kind %)) events)
                                pb    (get hmo "produced_by")
                                n     (max 0 (dec (count prods)))
                                parts (vec (get pb "part"))
                                own   (subvec parts 0 (max 0 (- (count parts) n)))
                                more  (subvec parts (max 0 (- (count parts) n)))]
                            (into (if-let [p (first prods)]
                                    {(:index p) (set (json-leaves (if (seq own) (assoc pb "part" own) (dissoc pb "part"))))}
                                    {})
                                  (map (fn [ev part] [(:index ev) (set (json-leaves part))]) (rest prods) more))))})))

(defn ->jsonld
  "Render `record`'s WEMI view as Linked Art JSON-LD, one document per line
   (`documents`), or \"\" when there is none."
  [record]
  (str/join "\n" (map #(json/write-str % :escape-slash false) (documents record))))

(defn- unwritten-agent-losses
  "One `:dropped` loss per agent of `record` its document does not write,
   `actors` being the names it writes (`document-strings`): a contributor of a
   format whose functions no table here reads, a presumed author of one (ADR
   0072: Linked Art states no uncertain creation), a publisher the source says
   it does not name (`s. n.`, ADR 0114: no Group is made of it)."
  [record actors]
  (let [presumed (set (agents/presumed-authors record))]
    (for [{nm :name role :role} (distinct (agents/occurrences record))
          :when (and (= 1 (count (texts record)))       ; else no agent is attributed (`structure-losses`)
                     (not-any? #(contains? actors (cov/twin-text %)) (keep identity [nm (events/clean nm)])))]
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :export
                :source-field :canon/agent
                :value        nm
                :cause        (if (events/unnamed? nm) :inexpressible :unimplemented)
                :message      (cond
                                (events/unnamed? nm)
                                (str "agent " (pr-str nm) " says the resource names no publisher: no Group is made of it")
                                (presumed nm)
                                (str "agent " (pr-str nm) " is a presumed author: its relator is of another scheme,"
                                     " which Palomar does not read; Linked Art states no uncertain creation")
                                :else
                                (str "agent " (pr-str nm) " (" (if role (name role) "no role")
                                     ") is neither creator nor publisher; not expressed in the Linked Art profile (V1)"))}))))

(defn- surrogate-rights-losses
  "One `:dropped` loss per rights statement of a digital surrogate on a record
   exported as a text: they are not the text's, so it is not subject to them."
  [record]
  (for [o (qualified/occurrences record :canon/rights [:canon/rights-scope]) :when (:canon/rights-scope o)]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/rights :value (:value o)
              :message (str "rights " (pr-str (:value o)) " hold for a digital surrogate, not for the resource; not written on its document")})))

(defn- address-losses
  "One `:dropped` loss per address of a digital object of `record` that is no URI (`address-uri?`)."
  [record]
  (for [[p v fields] (concat (for [[url] (by-value record :canon/digital-object [])] [:canon/digital-object url])
                             (for [r (native-fields record :lido/resource) :when (:url r)] [:lido/resource (:url r) [:url]]))
        :when (not (address-uri? v))]
    (dx/loss (cond-> {:category :dropped :subject (:id record) :edge :export :source-field p :value v
                      :message (str (pr-str v) " is no URI: no access_point names it")}
               fields (assoc :fields fields)))))

(defn- other-name-losses
  "One `:dropped` loss per name of a place or of an agent of the events of `record`'s text
   that its reference, which has one label (`node-label`), does not give: `Thessaloniki`
   where the same place is `Thessaloníkī` in another imprint. Its source field is the one
   that transcribes it."
  [record]
  (let [record  (indexed record)
        imprint (for [a (:assertions record)
                      :when (and (string? (:value a)) (re-matches #"f2(?:[67]\d|1[04])_[a-g]" (name (:predicate a))))] a)]
    (for [{:keys [manif]} (texts record)
          [f kind] [[:places events/place-name] [:agents events/agent-name]]
          [id label] (distinct (for [e (events-of record (:id manif)) node (:nodes e)
                                     :let [l (node-label record node)] :when (some #(= l (second %)) (f e))] [node l]))
          n (distinct (filter string? (mapcat #(objects record % :crm/P190_has_symbolic_content) (cons id (targets record id :crm/P1_is_identified_by)))))
          :when (not= n label)]
      (dx/loss {:category :dropped :subject (:id record) :edge :export :value n
                :source-field (or (some #(when (= n (kind (:value %))) (:predicate %)) imprint) :crm/P190_has_symbolic_content)
                :message (str (pr-str n) " is another name of " (pr-str label) ", whose reference has one label: it is in the statement alone")}))))

(defn- structure-losses
  "Losses of the WEMI → Linked Art structure: each Expression folded into its
   Manifestation's document (`:under-specified` — Linked Art has no
   edition level), each WEMI entity no document reaches (`:dropped`), and, when
   the record has no Manifestation or several, its record-level canonical
   fields, which no text carries (`:dropped`, none) or which cannot be
   attributed to one of them (`:under-specified`, several)."
  [record]
  (let [ts      (texts record)
        reached (into (set (mapcat (fn [{:keys [manif expr work]}] [(:id manif) expr work]) ts))
                      (map :id (view/items record)))
        loss    (fn [cat subject field msg]
                  (dx/loss {:category cat :subject subject :edge :export :source-field field :message msg
                            :aspect (if (and (= :under-specified cat) (= :lrmoo/F2_Expression field)) :class :value)}))]
    (concat
     (for [{:keys [manif expr]} ts :when expr]
       (loss :under-specified (:id manif) :lrmoo/F2_Expression
             "Expression and Manifestation are one document in Linked Art (no edition level)"))
     (for [e (:entities record)
           :when (and (#{:lrmoo/F1_Work :lrmoo/F2_Expression :lrmoo/F3_Manifestation :lrmoo/F5_Item} (:kind e))
                      (not (contains? reached (:id e))))]
       (loss :dropped (:id e) (:kind e)
             (str (name (:kind e)) " is reached by no Manifestation or Item; not exported")))
     (when (not= 1 (count ts))
       (for [p [:canon/agent :canon/role :canon/note :canon/digital-object :canon/identifier :canon/rights]
             :when (some #(= p (:predicate %)) (:assertions record))]
         (loss (if (empty? ts) :dropped :under-specified) (:id record) p
               (str (name p) " is record-level but the record has " (count ts)
                    " Manifestations; not attributed to any of them")))))))

(defn- manifest-losses
  "What a IIIF manifest's `DigitalObject` leaves out: each agent of its
   metadata (the presented thing's creator or publisher, not the
   manifest's), and the WEMI entities the projection made, which the
   presentation is not."
  [record]
  (concat
   (for [nm (distinct (map :name (remove #(= :provider (:role %)) (agents/occurrences record))))]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/agent
               :message (str "agent " (pr-str nm) " is the presented thing's, not the IIIF manifest's;"
                             " not attributed to the DigitalObject")}))
   (for [nm (agents/with-role record :provider)]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/agent :value nm
               :message (str "provider " (pr-str nm) " of the IIIF manifest: the Linked Art DigitalObject has no place for who provides it")}))
   (for [e (:entities record)
         :when (#{:lrmoo/F1_Work :lrmoo/F2_Expression :lrmoo/F3_Manifestation :lrmoo/F5_Item} (:kind e))]
     (dx/loss {:category :dropped :subject (:id e) :edge :export :source-field (:kind e) :aspect :class
               :message (str (name (:kind e)) ": a IIIF manifest is a digital presentation; what it presents is not asserted")}))))

(def ^:private object-written
  "The LIDO natives a museum object's documents write (ADR 0052)."
  #{:lido/title :lido/inventory-number :lido/work-type-concept :lido/classification-concept :lido/dimension
    :lido/material :lido/event :lido/actor :lido/event-description :lido/event-place-id :lido/subject-concept
    :lido/subject-person :lido/subject-place :lido/rights-work-type :lido/keeper :lido/repository :lido/repository-id :lido/materials :lido/measurements
    :lido/description :lido/inscription :lido/credit-line :lido/resource :lido/title-name})

(defn- object-losses
  "What a museum object's documents leave out: each LIDO native they do not
   write, each measurement that makes no `Dimension` (its value is no number,
   or its unit has no AAT term), and each keeper with no IRI, which a Linked
   Art reference cannot name."
  [record]
  (let [ps    (distinct (map :predicate (:assertions record)))
        lido? #(= "lido" (namespace %))
        loss  (fn [cat p msg & [cause]]
                (dx/loss (cond-> {:category cat :subject (:id record) :edge :export :source-field p :message msg}
                           cause (assoc :cause cause))))]
    (concat
     (for [p ps :when (and (lido? p) (not (object-written p)) (not= :lido/extent p))]
       (loss :dropped p (str (pr-str p) " is not expressed in the Linked Art object profile (ADR 0052)") :unimplemented))
     ;; an extent is written in the dimensions it measures; one that none
     ;; carries (\"Dimensions\", which names no part) is said (L4 review)
     (let [carried (set (keep #(when (dimension-obj (:id record) %) (:extent %)) (native-fields record :lido/dimension)))]
       (for [e (distinct (native-strings record :lido/extent)) :when (not (carried e))]
         (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/extent :value e
                   :message (str "extent " (pr-str e) " is what no dimension written measures: not written in the Linked Art object profile")})))
     (for [d (native-fields record :lido/dimension) :when (nil? (dimension-obj (:id record) d))]
       (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :lido/dimension :value d
                 :message (str "measurement " (pr-str (:value d)) " " (:unit d) " is no number in a known unit: written only in the measurements statement")}))
     ;; only the production has actors in this profile, and only it and the
     ;; acquisitions a time-span (F5 review)
     (let [evs (native-fields record :lido/event)]
       (concat
        (for [a (native-fields record :lido/actor) :when (not (contains? (lido/production-keys evs) (:event a)))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/actor :value a
                    :message (str "actor " (pr-str (:name a)) " of an event other than the production is not written in the Linked Art object profile")}))
        ;; who only took part in a production (a commissioner, a publisher,
        ;; the author of a text) carried it out in no Linked Art statement (K5)
        (let [stated (stated-doings record)]
          (for [a (native-fields record :lido/actor)
                :when (and (contains? (lido/production-keys evs) (:event a))
                           (not (#{"former" "uncertain"} (:attribution a)))
                           (not (some #{:crm/P14_carried_out_by :crm/P15_was_influenced_by}
                                      (get stated [(production-node (:id record) (:event a)) (lido-rules/agent-node (:id record) a)]))))]
            (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/actor :value a
                      :message (str (pr-str (:name a)) " took part in the production and did not carry it out: the Linked Art object profile has no place for who only took part")})))
        ;; an actor whose type says neither a person nor a group: Linked Art
        ;; states an actor only as one or the other (ADR 0115)
        (for [a (native-fields record :lido/actor)
              :when (and (contains? (lido/production-keys evs) (:event a))
                         (= :crm/E39_Actor (lido/actor-class (:type a))))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/actor :value a :cause :inexpressible
                    :message (str "actor " (pr-str (:name a)) ": its source says neither a person nor a group, and Linked Art"
                                  " states an actor only as one or the other")}))
        (for [a (native-fields record :lido/actor)
              :when (and (contains? (lido/production-keys evs) (:event a)) (= "creator" (:responsibility a))
                         (= :crm/E39_Actor (lido/actor-class (:type a))))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/agent :value (:name a) :cause :inexpressible
                    :message (str "the creator " (pr-str (:name a)) " is written nowhere: its source says neither a person nor a group")}))
        (for [f (native-fields record :lido/subject-person)
              :when (and (lido/human-made? record) (= :crm/E39_Actor (lido/actor-class (:type f))))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/subject-person :value f :cause :inexpressible
                    :message (str "subject " (pr-str (:name f)) ": its source says neither a person nor a group, and Linked Art"
                                  " references an actor only as one or the other")}))
        ;; a former or uncertain attribution of the making is no fact (K2)
        (for [a (native-fields record :lido/actor)
              :when (and (contains? (lido/production-keys evs) (:event a)) (#{"former" "uncertain"} (:attribution a)))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/actor :value a
                    :message (str "the " (:attribution a) " attribution of the making to " (pr-str (:name a)) " (" (pr-str (:qualifier a)) ") is no fact: the Linked Art object profile states it nowhere")}))
        ;; a designer is the object's creator, a canonical agent too: a design
        ;; is no part of a production LIDO does not say used it, so it is
        ;; written nowhere
        (for [a (native-fields record :lido/actor) :when (and (= "creator" (:responsibility a)) (contains? (lido/design-keys evs) (:event a)))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/agent :value (:name a)
                    :message (str "the designer " (pr-str (:name a)) ", a creator, is written nowhere: LIDO does not say which production used the design, and Linked Art has no place for it but a production")}))
        (unwritable-bounds record)
        (for [ev evs :when (and (not (#{"production" "acquisition"} (:kind ev)))
                                (some ev [:date :earliest :latest]))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/event :value ev :fields [:date :earliest :latest]
                    :message (str "the date of the " (:kind ev) " event is not written in the Linked Art object profile")}))))
     ;; what the documents write of each structured value, and what they do not
     (cov/unwritten-fields record
                           {:lido/actor            #(if (or (= "creator" (:responsibility %)) (#{"influence" "related"} (:attribution %)))
                                                      #{:name :uri} #{:name :uri :role :role-uri})
                            :lido/event            #{:date :earliest :latest}
                            :lido/dimension        #{:value :extent}
                            :lido/resource         #{:url}
                            :lido/subject-concept  #{:uri :label}
                            ;; a reference names a person or a place, no more:
                            ;; its life dates, its point, its subject's type are not
                            ;; written (N7)
                            :lido/subject-person   #{:name :uri}
                            :lido/subject-place    #{:name :uri}
                            :lido/material         #{:uri :label}
                            :lido/rights-work-type #{:uri :label}
                            :lido/keeper           #{:name :uri}
                            :lido/title-name       #{:content}}
                           "in the Linked Art object profile (types and units are AAT terms there)")
     (for [p [:lido/work-type-concept :lido/classification-concept]
           c (native-fields record p) :when (nil? (:uri c))]
       (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :value c
                 :message (str "type " (pr-str (:label c)) " has no URI: classified_as cannot name it")}))
     ;; each loss names its own value, so it accounts for no other (F7 review)
     (for [t (native-fields record :lido/title-name) :when (nil? (language-obj (:lang t)))]
       (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/title-name :aspect :qualifier :value t :fields [:lang]
                 :message (str "title language " (pr-str (:lang t)) " has no AAT term here: " (pr-str (:content t)) " is written with no language")}))
     ;; a material is made_of, a technique the production's, only by a URI
     (let [prod  (:index (first (filter #(= "production" (:kind %)) (native-fields record :lido/event))))
           pkeys (lido/material-keys record)]
       (for [m (native-fields record :lido/material)
             :let [tq? (= "technique" (:role m))]
             :when (or (nil? (:uri m)) (if tq? (not= prod (:event m)) (not (pkeys (:event m)))))]
         (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/material :value m
                   :message (str (if tq? "technique " "material ") (pr-str (:label m))
                                 (if (:uri m)
                                   (if tq? " is not the production's: no event of this profile has a technique"
                                       " is not the production's: not what the object is made of, not written")
                                   (str " has no URI: " (if tq? "technique" "made_of") " cannot name it")))})))
     (let [pkeys (lido/material-keys record)]
       (for [a (:assertions record)
             :when (and (= :lido/materials (:predicate a)) (string? (:value a)) (not (lido/of-production? pkeys (lido/event-key a))))]
         (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/materials :value (:value a)
                   :message (str "materials " (pr-str (:value a)) " of another event than the production are not the object's: not written")})))
     ;; a resource that is no image (a IIIF manifest, a web page) is no
     ;; representation of the object
     (for [r (native-fields record :lido/resource) :when (and (address-uri? (:url r)) (not (re-find #"(?i)image" (str (:format r)))))
           [p v] [[:lido/resource r] [:canon/digital-object (:url r)]]]
       ;; its url: its format and type are reported with every resource's
       (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :value v :fields (when (= p :lido/resource) [:url])
                 :message (str "resource " (pr-str (:url r)) " of format " (pr-str (:format r)) " is no image: the Linked Art object profile writes it nowhere")}))
     (for [k (native-fields record :lido/keeper) :when (:former k)
           [p v] (cond-> [[:lido/keeper k] [:lido/repository (:name k)]] (:uri k) (conj [:lido/repository-id (:uri k)]))]
       (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :value v
                 :message (str "former keeper " (pr-str (:name k)) " is no current custodian, and the Linked Art object profile writes no former one")}))
     (for [k (native-fields record :lido/keeper) :when (and (nil? (:uri k)) (not (:former k)))]
       (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/keeper :value k
                 :message (str "keeper " (pr-str (:name k)) " has no IRI: a Linked Art reference cannot name it")}))
     ;; of an object not said to be made, nothing it shows is written: the
     ;; CRM view states no role for it, and none is guessed (ADR 0098)
     (if-not (lido/human-made? record)
       (for [p [:lido/subject-concept :lido/subject-person :lido/subject-place] f (native-fields record p)]
         (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :value f
                   :message (str (pr-str (or (:label f) (:name f))) ": the record does not say the object was made, so neither what it depicts nor what it is about: not written")}))
       (concat
        ;; a subject concept's IRI is written once, under its first label (N7 review)
        (let [first-label (reduce (fn [m {:keys [uri label]}] (if (or (nil? uri) (contains? m uri)) m (assoc m uri label))) {} (native-fields record :lido/subject-concept))]
          (for [c (native-fields record :lido/subject-concept) :when (and (:uri c) (not= (:label c) (first-label (:uri c))))]
            (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/subject-concept :value c :fields [:label]
                      :message (str "subject " (pr-str (:label c)) " has the IRI of " (pr-str (first-label (:uri c))) ", " (:uri c) ": a VisualItem names it once, under that label")})))
        ;; so is a person's or a place's, under its first name (Wales, Cymru)
        (let [first-name (reduce (fn [m {:keys [uri name]}] (if (or (nil? uri) (contains? m uri)) m (assoc m uri name)))
                                 {} (mapcat #(native-fields record %) [:lido/subject-person :lido/subject-place]))]
          (for [p [:lido/subject-person :lido/subject-place] f (native-fields record p)
                :when (and (:uri f) (not= (:name f) (first-name (:uri f))))]
            (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :value f :fields [:name]
                      :message (str (pr-str (:name f)) " has the IRI of " (pr-str (first-name (:uri f))) ", " (:uri f) ": a VisualItem names it once, under that name")})))
        (let [concepts (set (keep :uri (native-fields record :lido/subject-concept)))]
          (for [p [:lido/subject-person :lido/subject-place] f (native-fields record p) :when (concepts (:uri f))]
            (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :value f :fields [:name :uri]
                      :message (str (pr-str (:name f)) " is named by " (:uri f) ", a subject concept of the record: written once, as that concept")})))
        (for [c (native-fields record :lido/subject-concept) :when (nil? (:uri c))]
          (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/subject-concept :value c
                    :message (str "subject " (pr-str (:label c)) " has no URI: a VisualItem cannot be about it")}))))
     (for [k (native-fields record :lido/keeper) :when (nil? (:uri k))]
       (loss :dropped :lido/repository (str "keeper " (pr-str (:name k)) " has no IRI: a Linked Art reference cannot name it")))
     ;; a keeper's id that is no IRI (an ISIL) names no Linked Art reference
     ;; one given by source and code is written as the IRI it names (K1 review)
     (for [v (native-strings record :lido/repository-id) :when (nt/iri-problem v)
           :let [iri (some #(when (some-> (:uri %) (str/ends-with? (str "/" v))) (:uri %)) (native-fields record :lido/keeper))]]
       (if iri
         (dx/loss {:category :coerced :subject (:id record) :edge :export :source-field :lido/repository-id :value v
                   :message (str "the keeper's id " (pr-str v) " is written as the IRI its source names, " iri)})
         (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :lido/repository-id :value v
                   :message (str "the keeper's id " (pr-str v) " is no IRI: a Linked Art reference cannot name it (G6)")})))
     ;; only the production says where it took place in this profile
     (let [prod (:index (first (filter #(= "production" (:kind %)) (native-fields record :lido/event))))]
       (when (some #(and (= :lido/event-place-id (:predicate %)) (not= prod (lido/event-key %))) (:assertions record))
         [(loss :dropped :lido/event-place-id "the place of an event other than the production is not written in the Linked Art object profile")])))))

(declare non-object-losses)

(declare export-losses*)

(defn export-losses
  "Export-edge loss (ADR 0015): every predicate the Linked Art profile does not
   express (dates, relations, native source predicates), one per distinct
   [subject predicate]; one per agent left out (`unwritten-agent-losses`); and the
   structural losses (`structure-losses`). An identity claim written as an
   `equivalent` is no loss: a subject's claims of one relation are reported
   only while one of them is not written."
  [record]
  (let [written (written-equivalents record)
        all?    (fn [s p] (every? #(contains? written (model/assertion-id %))
                                  (filter #(and (= s (:subject %)) (= p (:predicate %))) (:assertions record))))]
    (cond-> (cond->> (export-losses* record)
              (seq written) (into [] (remove #(let [p (dx/loss-source-field %)]
                                                (and (identity/relation? p) (all? (:subject %) p))))))
      true (into (for [[claim nm types] (ambiguous-equivalents record)]
                   (dx/loss {:category     :dropped
                             :subject      (:subject claim)
                             :edge         :export
                             :source-field (:predicate claim)
                             :aspect       :relation
                             :message      (str "the name " (pr-str nm)
                                                (if (< 1 (count types))
                                                  (str " names actors of different types (" (str/join ", " types) ")")
                                                  " names several agents of the record")
                                                ": no equivalent written")}))))))

(defn- export-losses*
  [record]
  (cond
    (and (object? record) (lido/natural? record) (not (lido/human-made? record)))
    (for [p (distinct (map :predicate (:assertions record)))]
      (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p :aspect :class
                :message (str (pr-str p) ": the record names a natural object, and Linked Art has no class but HumanMadeObject: not exported")}))
    (object? record)
    (cond-> (into (vec (object-losses record)) (address-losses record))
      (not (lido/human-made? record))
      (conj (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :lido/object :aspect :class
                      :message "the record does not say the object was made: written as a HumanMadeObject, Linked Art's only class for a physical object"})))
    :else            (non-object-losses record)))

(def ^:private subject-preds
  #{:canon/subject :canon/subject-kind :canon/subject-relation :canon/subject-scheme
    :canon/subject-id :canon/subject-source :canon/subject-subdivision :canon/lang})

(defn- written-subjects
  "What the text document writes of `record`'s subjects: the links, the
   subject fragments and nodes it writes (`subject-refs`), when the record
   has one text, which takes the record's fields. Two subjects of one heading
   and kind share a node and one link, which names both fragments: both are
   written."
  [record]
  (let [ts  (texts record)
        ls  (when (= 1 (count ts)) (subject-links record))
        occ (into #{} (map :fragment) (subjects/occurrences record))]
    {:links (set (map :assertion ls))
     :frags (into (set (map (comp :fragment :subject) ls))
                  (comp (mapcat #(model/evidence-of (:assertion %))) (keep :fragment) (filter occ))
                  ls)
     :nodes (set (map #(get-in % [:assertion :value :value/target]) ls))}))

(declare non-object-losses*)

(defn- document-strings
  "The strings `record`'s Linked Art documents write, by where they sit:
   `:names` the content of a Name outside a time-span, `:times` the
   content or label of a time-span, `:actors` the label of a Person or a
   Group or a statement of a Creation, an Activity or an
   AttributeAssignment (an agent of no stated kind, ADR 0117 and 0118), `:identifiers` the content of an Identifier, `:all` every
   string, each as `cov/twin-text` compares it."
  [record]
  (let [acc (volatile! {:names #{} :times #{} :actors #{} :identifiers #{} :all #{}})
        add (fn [k s] (when (string? s) (vswap! acc update k conj (cov/twin-text s))))]
    (letfn [(walk* [x in-time?]
              (cond
                (map? x)
                (let [t (get x "type") time? (or in-time? (= "TimeSpan" t))]
                  (when (= "Name" t) (add (if time? :times :names) (get x "content")))
                  (when (= "TimeSpan" t) (add :times (get x "_label")))
                  (when (#{"Person" "Group"} t) (add :actors (get x "_label")))
                  ;; an agent of no stated kind is a statement of what it did
                  (when (#{"Creation" "Activity" "AttributeAssignment"} t)
                    (doseq [st (get x "referred_to_by")] (add :actors (get st "content"))))
                  (when (= "Identifier" t) (add :identifiers (get x "content")))
                  (doseq [[k v] x]
                    (if (string? v) (when-not (= "id" k) (add :all v)) (walk* v (or time? (= "timespan" k))))))
                (sequential? x) (doseq [y x] (walk* y in-time?))))]
      (doseq [d (documents record)] (walk* d false))
      ;; where no event is written, the statement of a publication says whom and
      ;; when: each part of it, in its own role
      (when-not (has? (manifestation-class record) "used_for")
        (doseq [s (statements/of-area record :publication) {:keys [kind text]} (:parts s)]
          (case kind
            (:agent :manufacturer) (run! #(add :actors %) (keep identity [text (events/clean text) (events/agent-name text)]))
            (:date :manufacture-date) (add :times text)
            nil))))
    @acc))

(defn- written-in-document
  "A predicate on `record`'s facts, true when the Linked Art document writes
   the fact's value where the profile puts it: a part of a statement where
   the description table does (`description/places`), an agent's function
   (`contributions/written?`; its dates in a text, `with-life-dates`), a title as a Name, a date on
   a time-span, an agent as a Person or Group, an identifier as an
   Identifier, a subject the text is linked to, any other expressed field's
   value anywhere unless its loss is `reported`; and a native field through
   its canonical twin so written (`cov/written-through-twin`, ADR 0094)."
  [record reported {:keys [names times actors identifiers all]}]
  (let [{:keys [links frags]} (written-subjects record)
        strs    (delay (str/join "\n" all))
        ;; a code is written as the language or the place it names
        ;; a function of a code no list names is not said
        unnamed (into #{} (comp (mapcat :uses) (filter #(and (:type %) (nil? (:label (:type %))))) (mapcat (juxt :code :relator))) (contributions/occurrences record))
        code?   (fn [{:keys [predicate value]}]
                  (let [k (if (string? value)
                            (let [[_ tag code] (re-matches #"f(\d{3})_(.)" (name predicate))]
                              (statements/kind-of (keyword (namespace predicate)) tag code))
                            (get-in value [:value/fields :kind]))]
                    (case k
                      (:text :sung)     (some? (code-names/language (if (string? value) value (get-in value [:value/fields :text])) :fr))
                      (:iso-3166 :marc) true
                      false)))
        held?   (fn [{:keys [value] :as a}]
                  (let [t (if (string? value) value (get-in value [:value/fields :text]))]
                    (or (not (string? t)) (code? a) (str/includes? @strs (cov/twin-text t)))))
        stated? (some-fn (comp (description/told record) ledger/fact) (every-pred (description/written? record :linked-art) held?))
        agent?  (let [dates (contributions/written? record) other (contributions/written? record {:dates? false})]
                  (fn [{:keys [predicate value] :as a}]
                    (and (or (other a) (and (dates a) (held? a)))
                         (not (and (contains? unnamed value) (or (= :canon/relator predicate) (re-matches #"f\d{3}_4" (name predicate))))))))
        canon? (fn [{:keys [subject predicate value] :as a}]
                 (or (contains? links a) (stated? a) (agent? a)
                     (and (subject-preds predicate) (contains? frags subject))
                     (and (string? value)
                          (let [v (cov/twin-text value)]
                            (case predicate
                              :canon/title      (contains? names v)
                              :canon/date       (contains? times v)
                              :canon/agent      (contains? actors v)
                              :canon/identifier (contains? identifiers v)
                              (and (contains? expressed predicate)
                                   (not (contains? reported [subject predicate]))
                                   (contains? all v)))))))
        twin?  (cov/written-through-twin record canon?)]
    (fn [{:keys [predicate] :as a}]
      (if (= "canon" (namespace predicate)) (canon? a) (or (stated? a) (agent? a) (twin? a))))))

(defn- every-written
  "The `[subject predicate]` pairs of `record` every value of which
   `written?` accepts."
  [record written?]
  (->> (:assertions record)
       (group-by (juxt :subject :predicate))
       (into #{} (keep (fn [[k as]] (when (every? written? as) k))))))

(def ^:private value-by-value
  "The canonical fields whose loss is said by what the document writes of
   their values, not by the predicate alone."
  #{:canon/title :canon/date :canon/relator
    :canon/statement :canon/statement-area :canon/statement-event :canon/statement-part})

(defn- non-object-losses
  "The losses of a bibliographic record or a IIIF manifest (see `export-losses`).
   A native field written through its canonical twin, and a title or date
   written where the profile puts it, is no loss (ADR 0094)."
  [record]
  (let [strings  (document-strings record)
        ls       (non-object-losses* record strings)
        reported (into #{} (map (juxt :subject dx/loss-source-field)) ls)
        written  (every-written record (cov/through-fragments record (written-in-document record reported strings)))]
    (into (if (manifest? record) [] (vec (other-name-losses record)))
          (remove #(and (= :dropped (dx/loss-category %))
                        (= :export (dx/loss-edge %))
                        (let [p (dx/loss-source-field %)]
                          (and (keyword? p)
                               (or (not= "canon" (namespace p)) (value-by-value p))
                               (contains? written [(:subject %) p])))))
          (concat ls (description/identity-losses record)))))

(def ^:private written-of-a-node
  "The predicates a document writes of a node it writes (`written-claims`)."
  #{:lrmoo/R24_created :lrmoo/R17_created :lrmoo/R27_materialized :crm/P16_used_specific_object
    :crm/P4_has_time-span :crm/P82_at_some_time_within :crm/P7_took_place_at :crm/P14_carried_out_by :crm/P9_consists_of
    :crm/P2_has_type :crm/P190_has_symbolic_content :crm/P140_assigned_attribute_to :crm/P141_assigned
    :crm/P177_assigned_property_of_type})

(defn- written-claims
  "A predicate on `record`'s claims, true for those of its view a document
   writes: of its events and their nodes, and, when the record has one text,
   which takes the record's fields, of its description and of what its agents
   did."
  [record]
  (let [ts    (texts record)
        one   (when (= 1 (count ts)) (first ts))
        manif (:id (:manif one))
        class (manifestation-class record)
        nodes (into #{} (comp (mapcat #(events-of record (:id (:manif %))))
                              (mapcat (fn [e] (if (activity? record class e)
                                                (:nodes e)
                                                ;; only an agent of a function, and that function
                                                (when (seq (function-types e)) (:nodes e))))))
                    ts)
        nodes (into nodes (when (= "HumanMadeObject" class) (mapcat #(mapcat :nodes (makings record (:id (:manif %)))) ts)))
        said  (when one (into (set (targets record manif :crm/P67i_is_referred_to_by)) (targets record (:expr one) :crm/P72_has_language)))
        ;; an event the class has no property for is told by its statement alone
        untold (into #{} (comp (mapcat #(events-of record (:id (:manif %)))) (remove #(or (activity? record class %) (seq (function-types %)))) (mapcat (fn [e] (cons (:id e) (:nodes e))))) ts)
        did   (when one (into #{} (comp (filter #(#{:lrmoo/F27_Work_Creation :lrmoo/F28_Expression_Creation :crm/E7_Activity :crm/E13_Attribute_Assignment} (:kind %)))
                                        (map :id) (remove untold))
                              (:entities record)))
        links #{:crm/P14_carried_out_by :crm/P141_assigned :crm/P177_assigned_property_of_type :crm/P2_has_type}
        reach (into (into nodes said) (concat did (for [a (:assertions record)
                                                        :when (and (links (:predicate a)) (or (contains? said (:subject a)) (contains? did (:subject a)) (= manif (:subject a)))
                                                                   (model/reference-value? (:value a)))]
                                                    (:value/target (:value a)))))]
    (fn [{:keys [subject predicate]}]
      (or (and (contains? reach subject) (contains? written-of-a-node predicate))
          (and one (= manif subject) (#{:crm/P67i_is_referred_to_by :crm/P2_has_type} predicate))
          (and one (= manif subject) (= :crm/P108i_was_produced_by predicate) (= "HumanMadeObject" class))
          (and one (= (:expr one) subject) (= :crm/P72_has_language predicate))))))

(defn- non-object-losses*
  [record strings]
  (-> (->> (:assertions record)
           (remove #(contains? expressed (:predicate %)))
           ;; a subject the text is about or classified as: its link, its
           ;; node's label, its fragment's claims and the record's reference
           ;; to it are written; what the reference does not say is reported
           ;; below (`la-read-back`)
           (remove (let [{:keys [links frags nodes]} (written-subjects record)]
                     #(or (contains? links %)
                          (and (contains? nodes (:subject %)) (= :crm/P190_has_symbolic_content (:predicate %)))
                          (and (subject-preds (:predicate %))
                               (or (contains? frags (:subject %)) (contains? frags (get-in % [:value :value/target])))))))
           ;; an attribution is written as a Credit Line: its kind is said
           (remove #(and (= :canon/note-kind (:predicate %)) (= :attribution (:value %))))
           ;; a IIIF manifest's rights, attribution and image rights are written
           ;; as statements: their natives are not lost (their canonical
           ;; fields' own losses name any value that is)
           (remove #(and (= "iiif" (namespace (:predicate %)))
                         (seq (cov/native-targets (:predicate %)))
                         (every? #{:canon/rights :canon/note :canon/image-rights :canon/canvas-rights}
                                 (cov/native-targets (:predicate %)))))
           (remove (written-claims record))
           (remove #(= :canon/loss-marker (:predicate %)))
           (map (juxt :subject :predicate))
           distinct
           (mapv (fn [[s p]]
                   (dx/loss {:category     :dropped
                             :subject      s
                             :edge         :export
                             :source-field p
                             :cause        :unimplemented
                             :message      (str (pr-str p) " not expressed in the Linked Art profile (V1)")}))))
      (into (if (manifest? record) (manifest-losses record) (concat (unwritten-agent-losses record (:actors strings)) (surrogate-rights-losses record))))
      (into (address-losses record))
      (into (let [{:keys [frags]} (written-subjects record)]
              (subjects/unwritten-coords record "Linked Art" #(if (contains? frags (:fragment %)) (la-read-back %) %))))
      (into (when-not (manifest? record) (structure-losses record)))
      (into (description/without-told (identifiers/part-losses record "Linked Art") record))))

(defn exporter
  "ADR 0007 exporter: render the Linked Art view of `records` (JSON-LD documents,
   newline-separated, see `documents`) and report what the profile cannot express.
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep #(let [s (->jsonld %)] (when (seq s) s))) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
