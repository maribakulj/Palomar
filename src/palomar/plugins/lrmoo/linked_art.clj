(ns palomar.plugins.lrmoo.linked-art
  "Linked Art (https://linked.art) JSON-LD export of the WEMI view (museum-sector
   output, the Louvre target). Linked Art is a profile of CIDOC-CRM as structured
   JSON-LD; unlike `lrmoo.export`'s triple-based JSON-LD this builds the nested
   resource tree Linked Art consumers expect.

   The WEMI→Linked Art mapping follows the official Linked Art model for textual
   documents (https://linked.art/model/document/, see `docs/eval/linked-art.md`):

     F3 Manifestation (+ its F2 Expression) ->  LinguisticObject  --part_of-->  PropositionalObject
     F1 Work                                 ->  PropositionalObject
     F5 Item                                 ->  HumanMadeObject   --carries-->  LinguisticObject

   A Manifestation is an edition — an abstract publication — not a physical
   object: in Linked Art the text is a LinguisticObject, which the physical
   copies (HumanMadeObjects) `carry`. Only an F5 Item is a HumanMadeObject
   (before 2026-10-25 the Manifestation was wrongly rooted as one).
   Linked Art deliberately has no edition level between the text and the
   abstract work, so each Expression folds into its Manifestation's
   LinguisticObject, reported as `:under-specified`. One document is emitted per
   Manifestation, each following its own R4/R3 links, and one per Item (its R7).

   Field patterns (each from a Getty AAT-classified example):
   - title (R33)            -> `identified_by` Name, classified_as aat:300404670 (Primary Name)
   - ARK / `:canon/identifier` -> `identified_by` Identifier, aat:300435704 (System-Assigned Number)
   - creator (`:canon/agent`, role `:creator` or unstated) -> `created_by` Creation,
     carried_out_by Person.
   - publisher (`:canon/agent`, role `:publisher`) -> `used_for` Activity classified
     aat:300054686 (Publishing), carried_out_by Group.
   - a contributor is neither, and is reported as export loss.
   - a publication event (ADR 0036) -> a Publishing `used_for` Activity with its
     actors, `took_place_at` Place and `timespan` (named by the date as
     transcribed); with events, they replace the publishers' bare activity.
   - note (`:canon/note`)      -> `referred_to_by` LinguisticObject (Description / Brief Text);
     an attribution (`:canon/note-kind :attribution`) a Credit Line (aat:300026687)
   - digital (`:canon/digital-object`) -> a text's `subject_of`, a LinguisticObject `digitally_carried_by` an unclassified DigitalObject (ADR 0149); an image's (IIIF, LIDO) `representation` VisualItem digitally_shown_by DigitalObject;
     the image's own rights (`:canon/image-rights`) a rights statement about that VisualItem
   - rights (`:canon/rights`)  -> a URI: `subject_to` Right classified_as the URI; a text, or any
     rights of a IIIF manifest's DigitalObject (which has no `subject_to`): `referred_to_by`
     LinguisticObject classified aat:300435434 (Copyright/License Statement)

   Honest scope (V1): a Linked Art-*profile* serialisation, **not** conformance-
   validated against a Linked Art processor. INTERMARC's creator lives in
   `:intermarc/f100_a` (not lifted to `:canon/agent`), so `created_by` is emitted
   only when a `:canon/agent` is present (the floor spokes). Dates, relations and
   native predicates are not expressed and are reported as export loss (ADR 0015).
   Like the sibling exporters this is kept out of the plugin `:exporter` slot to
   avoid a require cycle."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.walk :as walk]
            [palomar.diagnostics :as dx]
            [palomar.identity :as identity]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.lido :as lido]
            [palomar.plugins.lido-rules :as lido-rules]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.qualified :as qualified]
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

(def ^:private identifier-kinds
  "The AAT kind of an identifier, by the source field it was read from (a
   MARC tag per family, a MODS `@type`): only what that field states (ADR
   0152). An LCCN, a 024 or an untyped identifier has none here."
  (let [isbn ["http://vocab.getty.edu/aat/300417443" "ISBN"]
        issn ["http://vocab.getty.edu/aat/300417430" "ISSN"]
        rec  [aat-system-number "System-Assigned Number"]]
    {"marc21"    {"020" isbn "022" issn "035" rec}
     "unimarc"   {"001" rec "003" rec "010" isbn "011" issn}
     "intermarc" {"001" rec "003" rec}
     "mods"      {"isbn" isbn "issn" issn}}))

(defn- identifier-kind
  "`[aat label]` of identifier `v` in `record`, by the field it was read
   from (`identifier-kinds`); nil when no field it was read from states one,
   or when two state different ones."
  [record v]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))
        fam   (some #(let [ns (some-> (:predicate %) namespace)] (when (identifier-kinds ns) ns)) (:assertions record))
        locs  (for [a (:assertions record)
                    :when (and (= :canon/identifier (:predicate a)) (= v (:value a)))]
                (some frags (keep :fragment (model/evidence-of a))))
        ks    (set (map #(get-in identifier-kinds [fam (or (:type %) (:tag %))]) locs))]
    (when (= 1 (count ks)) (first ks))))

(defn- of-its-kind?
  "Whether `content` has the form of the identifier `label` names: an ISBN
   of ten or thirteen digits (the last of ten an X), an ISSN of eight, with
   hyphens or spaces between; any other kind, any content. A 020 `$a` of
   AACR2 holds a qualifier and ISBD punctuation (\"1856979253 (lib. bdg.)
   :\"): its content is no ISBN, and is not typed one (ADR 0167)."
  [label content]
  (let [ds (str/replace (str content) #"[\s-]" "")]
    (case label
      "ISBN" (boolean (re-matches #"\d{9}[\dXx]|\d{13}" ds))
      "ISSN" (boolean (re-matches #"\d{7}[\dXx]" ds))
      true)))

(defn- identifier-obj [record content]
  (let [[aat label] (let [k (identifier-kind record content)] (when (and k (of-its-kind? (second k) content)) k))]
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
  "The names of the agents that created the text `record` carries, as the
   creation step reads them (`palomar.plugins.creation`, ADR 0071): its
   translators when it names any (a translation is its translator's text),
   else its authors (`agents/authors`). A translator the floor does not hold
   (an INTERMARC added entry, which its mapping does not lift) is read from
   the source's occurrence, as the creation reads it."
  [record]
  (let [key    #(text/lower (str/replace (str %) #"[\s:;,/=.]+$" ""))
        held   (into #{} (map (comp key :name)) (agents/occurrences record))
        unheld (for [m (mentions/mentions record)
                     :when (and (= :agent (:type m)) (not (held (key (mentions/full-name record m))))
                                (agents/translator? (mentions/attested-relators m)))]
                 (mentions/full-name record m))
        ts     (distinct (concat (agents/translators record) unheld))]
    (if (seq ts) ts (agents/authors record))))

(defn- creator-locals
  "`{name [local-agent ..]}`: the local agents of `record`'s occurrences
   (`palomar.mentions`) of the text's creators (`text-creators`), by name,
   in document order: its translators', else its authors', by the
   responsibility and the relators they attest. An occurrence of no stated
   responsibility is no creator's (ADR 0130). A creator whose occurrences
   attest none of this (a MODS name an author by the relator code the
   floor holds, which no occurrence's MARC relators give) has the local
   agents of its name's occurrences, so that its actor is referenced
   (ADR 0138)."
  [record]
  (let [ms     (map #(assoc % ::relators (mentions/attested-relators %))
                    (filter #(= :agent (:type %)) (mentions/mentions record)))
        trans  (filter #(agents/translator? (::relators %)) ms)
        cs     (if (seq trans) trans (filter #(agents/author? (:responsibility %) (::relators %)) ms))
        by     (fn [os] (reduce (fn [m {:keys [local] :as o}] (if local (update m (mentions/full-name record o) (fnil conj []) local) m)) {} os))
        names  (set (text-creators record))]
    (merge (by (filter #(names (mentions/full-name record %)) ms)) (by cs))))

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
                       (for [l ls :let [n (or (claim-of l) l)]] (person-obj nm (export/entity-iri n) (type-of nm n)))
                       ;; the creator's own local agent, when a claim identifies
                       ;; it; with no occurrence read (a record with no native
                       ;; fields), the one local agent of that name a claim identifies
                       ;; else the occurrence's own local agent: a node of
                       ;; the record's, no identity beyond it (ADR 0133)
                       (let [own (if (seq ls)
                                   (some claim-of ls)
                                   (let [cs (distinct (map :id (by-name nm)))] (when (= 1 (count cs)) (first cs))))
                             node (or own (first ls))]
                         [(person-obj nm (or (iris nm) (some-> node export/entity-iri)) (type-of nm (or (src-ids nm) node)))]))))
                 names))))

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
  "A publication or production event (ADR 0036) as a Linked Art `Activity`,
   classified Publishing or, for a production, Production (ADR 0120), and
   unclassified when no field states its kind (ADR 0134): who
   carried it out (an E74 Group a `Group`, an E21 Person a `Person`, an
   actor of no stated kind a statement, `publisher-parts`), where, and its
   time-span named by the date as transcribed (the source gives no ISO date
   to bound it)."
  [{:keys [agents places dates kind]}]
  (cond-> (merge {"type" "Activity"}
                 ;; a production states no publication (ADR 0120), and an
                 ;; event of no stated kind neither (ADR 0134)
                 (case kind
                   :production  {"classified_as" [(type-obj aat-production "Production")]}
                   :publication {"classified_as" [(type-obj aat-publishing "Publishing")]}
                   {})
                 (publisher-parts (for [[id n k] agents]
                                    [n (case k :crm/E74_Group "Group" :crm/E21_Person "Person" nil) (export/entity-iri id)])))
    (seq places) (assoc "took_place_at" (mapv (fn [[id n]] {"id" (export/entity-iri id) "type" "Place" "_label" n}) places))
    (seq dates)  (assoc "timespan" {"type" "TimeSpan"
                                    "identified_by" (mapv (fn [d] {"type" "Name" "content" d}) dates)})))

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
  (vec (for [[url occs] (by-value record :canon/digital-object [:canon/image-rights :canon/canvas-rights])]
         (digital-obj url (distinct (keep identity (mapcat (juxt :canon/image-rights :canon/canvas-rights) occs)))))))

(defn- link-objs
  "The links of the text `record` describes (a MARC 856, a MODS `url`), as
   Linked Art writes a web page: the content (a `LinguisticObject`) a
   `DigitalObject` at that address digitally carries, unclassified, since
   no such source says the link is an image (ADR 0149); the rights of one
   link alone are a statement about its DigitalObject."
  [record]
  (vec (for [[url occs] (by-value record :canon/digital-object [:canon/image-rights :canon/canvas-rights])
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

(def ^:private event-predicates
  "The predicates of a publication event (ADR 0036), which `event-activity` writes."
  #{:lrmoo/R24_created :crm/P4_has_time-span :crm/P82_at_some_time_within
    :crm/P7_took_place_at :crm/P14_carried_out_by})

(defn- objects [record s p]
  (keep #(when (and (= s (:subject %)) (= p (:predicate %))) (:value %)) (:assertions record)))

(defn- targets [record s p] (keep #(when (model/reference-value? %) (:value/target %)) (objects record s p)))

(defn- events-of
  "The publication events whose R24 created Manifestation `manif-id`, each as
   `{:id :kind :agents :places :dates :nodes}` (`:kind` the event the field
   states, `events/kinds`): the actors and places as `[id name
   kind]`
   (a minted node has an IRI, so Linked Art can reference it), and `:nodes`,
   the time-span, place and actor nodes it reaches."
  [record manif-id]
  (for [a (:assertions record)
        :when (and (= :lrmoo/R24_created (:predicate a)) (= manif-id (get-in a [:value :value/target])))
        :let [ev  (:subject a)
              ts  (targets record ev :crm/P4_has_time-span)
              pl  (targets record ev :crm/P7_took_place_at)
              ac  (targets record ev :crm/P14_carried_out_by)
              ks  (into {} (map (juxt :id :kind)) (:entities record))
              nm  (fn [ids] (vec (for [id (distinct ids)
                                       :let [n (first (filter string? (objects record id :crm/P190_has_symbolic_content)))]
                                       :when n]
                                   [id n (ks id)])))]]
    {:id     ev
     ;; a kind no field states is none (ADR 0134)
     :kind   (get (events/kinds record) ev)
     :agents (nm ac)
     :places (nm pl)
     :dates  (vec (distinct (mapcat #(filter string? (objects record % :crm/P82_at_some_time_within)) ts)))
     :nodes  (set (concat [ev] ts pl ac))}))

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
  "The subjects the WEMI view links to Expression `expr`
   (`subjects/add-subject-links`): `{:assertion :subject :iri}`, the subject
   as `subjects/occurrences` reads it, its node's IRI."
  [record expr]
  (let [occ  (into {} (map (juxt :fragment identity)) (subjects/occurrences record))
        ents (into {} (map (juxt :id identity)) (:entities record))]
    (for [a (:assertions record)
          :when (and expr (= expr (:subject a)) (#{:crm/P129_is_about :crm/P2_has_type} (:predicate a))
                     (= :rule.subjects/link (get-in a [:provenance :rule])) (not (model/out-of-force? a)))
          :let [node (get-in a [:value :value/target])
                s    (some occ (keep :fragment (model/evidence-of a)))]
          :when s]
      {:assertion a :subject s :iri (or (:iri (ents node)) (export/entity-iri node))})))

(defn- subject-refs
  "`[about classified]` for the text of Expression `expr`: what it is about,
   each a reference of its kind (`subject-types`); its forms, each a `Type`
   classified as a genre (aat:300435443)."
  [record expr]
  (let [ls (subject-links record expr)]
    [(vec (for [{a :assertion {:keys [heading] :as s} :subject iri :iri} ls :when (= :crm/P129_is_about (:predicate a))]
            {"id" iri "type" (subject-type s) "_label" heading}))
     (vec (for [{a :assertion {:keys [heading]} :subject iri :iri} ls :when (= :crm/P2_has_type (:predicate a))]
            {"id" iri "type" "Type" "_label" heading "classified_as" [(type-obj aat-genre "Genre")]}))]))

(defn la-read-back
  "Subject `s` as its Linked Art reference says it: its heading, its
   relation, its kind as far as the reference's type tells it (a `Type` is
   a genre as a classification, a topic as what the text is about; a
   `Group` says no kind), its id when it is an IRI; no scheme, source,
   language or subdivision: a reference's `_label` has no language."
  [{:keys [kind relation] :as s}]
  (let [t (if (= :form relation) "Type" (subject-type s))]
    (assoc s
           :kind (case t
                   "Type"  (if (= :form relation) :genre :topic)
                   "Group" nil
                   kind)
           :id (subjects/iri-id s) :scheme nil :source nil :lang nil :subdivisions [])))

(defn- texts
  "One `{:manif :expr :work}` per Manifestation of `record`, each following its own
   R4 (to its Expression) and that Expression's R3 (to its Work) — never the
   record's first Expression or Work."
  [record]
  (for [m (view/manifestations record)
        :let [e (first (view/expression-of record (:id m)))
              w (when e (first (view/work-of record e)))]]
    {:manif m :expr e :work w}))

(defn- text-doc
  "The Linked Art `LinguisticObject` for one Manifestation: the text as published
   (Linked Art has no edition level, so the Expression folds into it). With
   `record-fields?`, the record-level canonical fields (creators, publishers,
   notes, images, identifiers) attach to it."
  [record {:keys [manif expr work]} record-fields?]
  (let [work-title (when work (title-of record work))
        ;; every string of the Manifestation, then of the Expression that folds
        ;; into it, is a Name of this text; the first is its primary name
        names      (distinct (concat (titles-of record (:id manif)) (when expr (titles-of record expr))))
        title      (or (first names) work-title)
        others     (map #(dissoc (name-obj %) "classified_as") (rest names))
        creators   (when record-fields? (text-creators record))
        publishers (when record-fields? (seq (remove events/unnamed? (agents/with-role record :publisher))))
        events     (events-of record (:id manif))
        ;; the notes, and the rights stated as text; a rights URI is a Right
        ;; the text is subject to
        rights     (when record-fields? (own-rights record))
        notes      (when record-fields? (into (note-objs record) (map rights-statement (remove rights-uri? rights))))
        links      (when record-fields? (link-objs record))
        [abouts forms] (when record-fields? (subject-refs record expr))
        ;; the node's IRI is Palomar's (ADR 0158); the identifiers are
        ;; those the record states (ADR 0123)
        idents     (if record-fields? (mapv (partial identifier-obj record) (canon-vals record :canon/identifier)) [])]
    (cond-> {"@context" context
             "id"       (text-iri manif)
             "type"     "LinguisticObject"
             "_label"   (or title (text-iri manif))}
      (or title (seq idents)) (assoc "identified_by" (-> (if title [(name-obj title)] [])
                                                         (into others)
                                                         (into idents)))
      (seq creators)          (assoc "created_by" (creation-obj (persons record creators)))
      ;; the publication events say who published, where and when; without
      ;; them the record's publishers make one Publishing activity
      (seq events)            (assoc "used_for" (mapv event-activity events))
      (and (empty? events) (seq publishers)) (assoc "used_for" [(publishing record publishers)])
      work                    (assoc "part_of" [(let [we (or (view/entity-by-id record work) {:id work})]
                                                  (cond-> {"id" (text-iri we) "type" "PropositionalObject"}
                                                    work-title (assoc "_label" work-title)
                                                    ;; the identifiers its source states (an
                                                    ;; INTERMARC-NG work's ARK, ADR 0158)
                                                    (seq (:identifiers we)) (assoc "identified_by" (mapv (partial identifier-obj record) (:identifiers we)))))])
      (some rights-uri? rights) (assoc "subject_to" (mapv right-obj (filter rights-uri? rights)))
      (seq notes)             (assoc "referred_to_by" notes)
      (seq links)             (assoc "subject_of" links)
      (seq forms)             (assoc "classified_as" forms)
      (seq abouts)            (assoc "about" abouts))))

(defn- item-doc
  "The Linked Art `HumanMadeObject` for one F5 Item: a physical copy that
   `carries` the text of the Manifestation it exemplifies (R7)."
  [record item]
  (let [m     (some->> (first (view/manifestation-of record (:id item))) (view/entity-by-id record))
        title (or (title-of record (:id item)) (when m (title-of record (:id m))))
        iri   (or (:iri item) (export/entity-iri (:id item)))]
    (cond-> {"@context" context
             "id"       iri
             "type"     "HumanMadeObject"
             "_label"   (or title iri)}
      title (assoc "identified_by" [(name-obj title)])
      m     (assoc "carries" [(cond-> {"id" (text-iri m) "type" "LinguisticObject"}
                                title (assoc "_label" title))]))))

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
  (let [ms     (view/manifestations record)
        names  (distinct (mapcat #(titles-of record (:id %)) ms))
        url    (let [s (:source record)] (when (and (string? s) (re-find #"^https?://" s)) s))
        ;; a DigitalObject has no `subject_to` (digital.json): its rights, a
        ;; URI or a text, are a rights statement about it
        notes  (into (note-objs record) (map rights-statement (canon-vals record :canon/rights)))
        digis  (digital-objs record)
        idents (canon-vals record :canon/identifier)]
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
                   (assoc "representation" (vec (distinct (map #(digital-obj (:url %)) (filter #(re-find #"(?i)image" (str (:format %))) (flds :lido/resource))))))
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

(defn- documents*
  [record]
  (cond
    (manifest? record) [(manifest-doc record)]
    ;; Linked Art has no class but HumanMadeObject: an object its record names
    ;; a natural one (a fossil, a mineral) is not called one
    (object? record)   (if (and (lido/natural? record) (not (lido/human-made? record))) [] (object-docs record))
    :else
    (let [ts (texts record)]
      (into (mapv #(text-doc record % (= 1 (count ts))) ts)
            (map #(item-doc record %) (view/items record))))))

(defn documents
  "The Linked Art JSON-LD documents for `record`'s WEMI view: one
   `LinguisticObject` per Manifestation (a Manifestation is an edition, not a
   physical object), then one `HumanMadeObject` per F5 Item. The record-level
   canonical fields attach to the text when the record has exactly one
   Manifestation; with none or several they cannot be attributed and are
   reported as loss (`export-losses`). Empty for a record with neither. An
   actor of an accepted identity claim carries the authority as its
   `equivalent` (`with-equivalents`)."
  [record]
  (let [eqs  (equivalents record)
        docs (documents* record)
        amb  (if (seq eqs) (unclear-names record docs) #{})]
    (mapv #(with-equivalents % eqs amb) docs)))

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

(defn- non-creator-losses
  "One `:dropped` loss per agent the profile expresses neither as a creator
   of the text (`created_by`, `text-creators`) nor as a publisher
   (`used_for` Publishing): a contributor, an editor, the author of a
   translated text (Linked Art would need a distinct part of the Creation,
   or the Work, for it), a presumed author (ADR 0072: Linked Art states no
   uncertain creation), a publisher the source says it does not name
   (`s. n.`, ADR 0114: no Group is made of it)."
  [record]
  (let [expressed (into (set (text-creators record)) (remove events/unnamed? (agents/with-role record :publisher)))
        presumed  (set (agents/presumed-authors record))]
    (for [{nm :name role :role} (distinct (agents/occurrences record))
          :when (and (= 1 (count (texts record)))       ; else no agent is attributed (`structure-losses`)
                     (not (contains? expressed nm)))]
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :export
                :source-field :canon/agent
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
              :message (str "rights " (pr-str (:value o)) " hold for a digital surrogate, not for the text; not written on its LinguisticObject")})))

(defn- structure-losses
  "Losses of the WEMI → Linked Art structure: each Expression folded into its
   Manifestation's LinguisticObject (`:under-specified` — Linked Art has no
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
             "Expression and Manifestation are one LinguisticObject in Linked Art (no edition level)"))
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
     (for [r (native-fields record :lido/resource) :when (not (re-find #"(?i)image" (str (:format r))))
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
   [subject predicate]; one per agent left out (`non-creator-losses`); and the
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
    (cond-> (vec (object-losses record))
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
        ls  (when (= 1 (count ts)) (subject-links record (:expr (first ts))))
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
   Group or a statement of a Creation or a Publishing activity (a creator
   or a publisher of no stated kind, ADR 0117 and 0118), `:identifiers` the content of an Identifier, `:all` every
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
                  ;; a creator or a publisher of no stated kind: a
                  ;; statement of its Creation or Publishing activity
                  ;; (`creation-obj`, `publisher-parts`)
                  (when (or (= "Creation" t) (and (= "Activity" t) (some #(= aat-publishing (get % "id")) (get x "classified_as"))))
                    (doseq [st (get x "referred_to_by")] (add :actors (get st "content"))))
                  (when (= "Identifier" t) (add :identifiers (get x "content")))
                  (doseq [[k v] x]
                    (if (string? v) (when-not (= "id" k) (add :all v)) (walk* v (or time? (= "timespan" k))))))
                (sequential? x) (doseq [y x] (walk* y in-time?))))]
      (doseq [d (documents record)] (walk* d false)))
    @acc))

(defn- written-in-document
  "A predicate on `record`'s facts, true when the Linked Art document writes
   the fact's value where the profile puts it: a title as a Name, a date on
   a time-span, an agent as a Person or Group, an identifier as an
   Identifier, a subject the text is linked to, any other expressed field's
   value anywhere unless its loss is `reported`; and a native field through
   its canonical twin so written (`cov/written-through-twin`, ADR 0094)."
  [record reported]
  (let [{:keys [names times actors identifiers all]} (document-strings record)
        {:keys [links frags]} (written-subjects record)
        canon? (fn [{:keys [subject predicate value] :as a}]
                 (or (contains? links a)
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
      (if (= "canon" (namespace predicate)) (canon? a) (twin? a)))))

(defn- every-written
  "The `[subject predicate]` pairs of `record` every value of which
   `written?` accepts."
  [record written?]
  (->> (:assertions record)
       (group-by (juxt :subject :predicate))
       (into #{} (keep (fn [[k as]] (when (every? written? as) k))))))

(defn- non-object-losses
  "The losses of a bibliographic record or a IIIF manifest (see `export-losses`).
   A native field written through its canonical twin, and a title or date
   written where the profile puts it, is no loss (ADR 0094)."
  [record]
  (let [ls (non-object-losses* record)
        reported (into #{} (map (juxt :subject dx/loss-source-field)) ls)
        written  (every-written record (cov/through-fragments record (written-in-document record reported)))]
    (into [] (remove #(and (= :dropped (dx/loss-category %))
                           (= :export (dx/loss-edge %))
                           (let [p (dx/loss-source-field %)]
                             (and (keyword? p)
                                  (or (not= "canon" (namespace p)) (#{:canon/title :canon/date} p))
                                  (contains? written [(:subject %) p])))))
          ls)))

(defn- non-object-losses*
  [record]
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
           (remove (let [written (into #{} (comp (mapcat #(events-of record (:id (:manif %)))) (mapcat :nodes))
                                       (texts record))]
                     #(and (written (:subject %))
                           (or (event-predicates (:predicate %)) (= :crm/P190_has_symbolic_content (:predicate %))))))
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
      (into (if (manifest? record) (manifest-losses record) (concat (non-creator-losses record) (surrogate-rights-losses record))))
      (into (let [{:keys [frags]} (written-subjects record)]
              (subjects/unwritten-coords record "Linked Art" #(if (contains? frags (:fragment %)) (la-read-back %) %))))
      (into (when-not (manifest? record) (structure-losses record)))))

(defn exporter
  "ADR 0007 exporter: render the Linked Art view of `records` (JSON-LD documents,
   newline-separated, see `documents`) and report what the profile cannot express.
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep #(let [s (->jsonld %)] (when (seq s) s))) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
