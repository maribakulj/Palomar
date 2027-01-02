(ns palomar.plugins.lido
  "LIDO importer spoke (ADR 0052): a museum object record — LIDO 1.0 or 1.1,
   and so the French LIDO-MC profile, which is LIDO 1.1 — read as a CIDOC CRM
   human-made object, not as an edition.

   One record per `lido:lido` (bare, or in a `lidoWrap`, as an OAI-PMH
   `lido` record carries it), named by its `lidoRecID`. Every value it reads
   is a native `:lido/*` with the absolute XPath it was read at:
   - identification: the titles, the inventory number (a `workID` typed
     inventory number) and the other work ids, the repository and its location;
   - classification: the object work types and classifications, each a term and,
     when the record gives one, a concept URI (GND, AAT, Iconclass…);
   - measurements: as displayed, and each measured dimension (type, value, unit);
   - events: each event's type, date (as displayed, and its earliest and latest
     years), place, description, materials and techniques, and its actors with
     their role, identifier and life dates;
   - subjects, rights (of the work, the record, each resource), the record's
     own id, type, source and link, and each digital resource;
   - the object's description and inscriptions;
   - each title in its language (`:lido/title-name`).
   What the LIDO schema requires and a record lacks is a warning on the
   record (`missing-required`); LIDO-MC's own rules are not checked.
   Whatever it does not read is reported, value by value
   (`palomar.plugins.unread`, ADR 0205): every text no native was read from
   (related works, for one) and every attribute, but those `ignored` names.
   Of several names, titles or terms the one `lido:pref` says is preferred
   comes first, an alternative last. A life date typed one of activity is no
   birth and no death (ADR 0206).

   Terms come in several languages; each is a native string, and each concept
   is also kept whole (`{:uri :label}`, the English label else the first) for
   the views that link to it.

   The canonical floor gets what a generic description can say of an object
   (the titles, the production's actors as creators, its date, the inventory
   number, the descriptions, the images), so Dublin Core can describe one.
   `project` makes the CIDOC CRM object graph (an `E22_Human-Made_Object`, its
   production, dimensions, types, keeper and owner, subjects and images)."
  (:require [clojure.data.xml :as xml]
            [clojure.data.xml.tree :as xml-tree]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.digest-set :as digest-set]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.lido-rules :as lido-rules]
            [palomar.plugins.lido-schema :as lido-schema]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.unread :as unread]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]
            [palomar.xml :as rx])
  (:import [clojure.data.xml.event EmptyElementEvent EndElementEvent StartElementEvent]))

(defn- local [tag] (when tag (name tag)))

(defn- kids
  "`[[child path] …]`: the element children of `el` (at XPath `path`) named
   `nm`, each with its absolute path, by rank among its same-named siblings."
  [[el path] nm]
  (map-indexed (fn [i c] [c (str path "/*[local-name()='" nm "'][" (inc i) "]")])
               (filter #(= nm (local (:tag %))) (filter map? (:content el)))))

(defn- kid [node nm] (first (kids node nm)))

(defn- descend
  "The nodes reached from `node` through the element names `steps`."
  [node & steps]
  (reduce (fn [nodes nm] (mapcat #(kids % nm) nodes)) [node] steps))

(defn- text [[el]]
  (some-> (str/join " " (map str/trim (filter string? (tree-seq map? :content el))))
          (str/replace #"\s+" " ") str/trim not-empty))

(defn- attr [[el] nm] (some (fn [[k v]] (when (= nm (name k)) v)) (:attrs el)))

(def ^:private activity-re
  "What the type or label of a date says when it is one of activity."
  #"(?iu)activ|aktiv|attiv|floruit|wirk|tätig|schaffen")

(defn- active-date?
  "True when the life date `n` is typed or labelled one of activity: LIDO
   gives a person's earliest and latest dates for the life or the activity,
   and only the first are a birth and a death."
  [n]
  (boolean (some #(some->> (attr n %) (re-find activity-re)) ["type" "label"])))

(defn- vital
  "The nodes of an actor's `earliestDate` or `latestDate` (`nm`), a date of
   activity left out: no native says one, so it is reported (`unread`)."
  [actor nm]
  (remove active-date? (when actor (descend actor "vitalDatesActor" nm))))

(defn- pref-rank
  "0 for a node `lido:pref` says is preferred, 2 for an alternative, 1 for
   one it says neither of."
  [n]
  (let [p (or (attr n "pref") "")]
    (cond (re-find #"(?i)(?:^|/)preferred$" p) 0 (re-find #"(?i)(?:^|/)alternat\w*$" p) 2 :else 1)))

(defn- preferred-first
  "`nodes`, the names or terms of one thing, the preferred first and the
   alternatives last (`lido:pref`), in the record's order otherwise."
  [nodes]
  (sort-by pref-rank nodes))

(defn- lang [[el]] (some (fn [[k v]] (when (= "lang" (name k)) v)) (:attrs el)))

(def ^:private id-schemes
  "The authority sources a record may name an id by, with its code
   (`resources/palomar/vocab/lido/id-sources.edn`): source name or URI →
   `{:prefix :code}`."
  (delay
    (let [{:keys [schemes]} (edn/read-string (slurp (io/resource "palomar/vocab/lido/id-sources.edn")))]
      (into {} (for [{:keys [names uris prefix code]} schemes
                     k (concat names (map text/lower uris))]
                 [k {:prefix prefix :code (re-pattern code)}])))))

(defn- normal-iri
  "An IRI as the id sources write it: a Wikidata page or
   entity URL, `https://www.wikidata.org/wiki/Q90`, is the entity
   `http://www.wikidata.org/entity/Q90`; an Iconclass notation's spaces
   (`61BB2(JANAUSCHEK, Fanny)1`) are percent-encoded, so it is an IRI."
  [v]
  (let [v (if-let [[_ q] (re-matches #"https?://(?:www\.)?wikidata\.org/(?:wiki|entity)/(Q[1-9]\d*)" v)]
            (str "http://www.wikidata.org/entity/" q)
            v)]
    (if (re-find #"^https?://(?:www\.)?iconclass\.org/" v) (str/replace v " " "%20") v)))

(defn- id-iri
  "The IRI an id element names: its text when that is an IRI (`normal-iri`),
   else, given by its `lido:source` and a code of that source's form, the
   source's IRI for it (`AAT` and `300033618`:
   `http://vocab.getty.edu/aat/300033618`); nil for a local id or an unknown
   source."
  [n]
  (when-let [v (some-> (text n) normal-iri)]
    (if (nil? (nt/iri-problem v))
      v
      (let [src (some-> (attr n "source") str/trim text/lower (str/replace #"/+$" ""))
            {:keys [prefix code]} (get @id-schemes src)]
        (when (and prefix (re-find code v)) (str prefix v))))))

(def ^:private entity-sources
  "Which IRI names a represented person or place, and which may not
   (`id-sources.edn`, `:entity-preference` and `:not-an-entity`, N7 review)."
  (delay
    (let [{:keys [entity-preference not-an-entity]} (edn/read-string (slurp (io/resource "palomar/vocab/lido/id-sources.edn")))]
      {:preference (mapv re-pattern entity-preference)
       :not        (mapv (fn [{:keys [pattern what]}] [(re-pattern pattern) what]) not-an-entity)})))

(defn not-an-entity
  "What IRI `v` is when it names no person and no place (an Iconclass
   notation, a catalogue's page, a Wikipedia article), else nil."
  [v]
  (some (fn [[re what]] (when (re-find re (str v)) what)) (:not @entity-sources)))

(defn- entity-iris
  "Of the IRIs `iris` (in the record's order) a represented person or place
   is given, `[uri others]`: the one that names it, by the preference order
   of the id sources, then the record's, never one that names no person
   or place; and all the others, those included (N7 review)."
  [iris]
  (let [iris  (distinct iris)
        named (remove not-an-entity iris)
        rank  (fn [v] (or (first (keep-indexed (fn [i re] (when (re-find re v) i)) (:preference @entity-sources)))
                          (count (:preference @entity-sources))))
        uri   (first (sort-by rank named))]
    [uri (remove #{uri} iris)]))

(defn- marked-ids
  "The types of the ids `ids` that say what their subject is there, whatever
   its set's type (`subject-id-types.edn`: YCBA's `subjectActorAbout`),
   `; `-joined, or nil (N7 review)."
  [ids]
  (some->> ids
           (keep #(when-let [t (some-> (attr % "type") str/trim not-empty)]
                    (when (seq (filter seq (rules/vocab-concepts :lido/subject-id-types t))) t)))
           distinct seq (str/join "; ")))

(defn- named-in
  "Every element named `nm` under `node`, at any depth, as `[el nil]`."
  [[el] nm]
  (for [e (tree-seq map? :content el) :when (and (map? e) (= nm (local (:tag e))))] [e nil]))

(defn- agent-iri?
  "True when IRI `v` names an agent: a ULAN id (persons and corporate
   bodies), or an id the record gives an actor."
  [actor-iris v]
  (boolean (or (str/starts-with? v "http://vocab.getty.edu/ulan/") (contains? actor-iris v))))

(defn- vocab?
  "True when some `; `-joined part of `term` names `concept` in vocabulary
   `table`: the words that decide are data, under resources/palomar/vocab,
   read here as by the rules."
  [table term concept]
  (boolean (some #(contains? % concept) (rules/vocab-concepts table term))))

(defn actor-class
  "The CIDOC CRM class of a LIDO actor of type `t`, by
   resources/palomar/vocab/lido/actor-classes.edn: `E21_Person`,
   `E74_Group`, or `E39_Actor` for a type that states neither, or none
   (ADR 0115)."
  [t]
  (rules/lookup-value :lido/actor-classes (or t "")))

(defn group-types
  "True when a LIDO actor type is a group (CIDOC CRM `E74_Group`), not a
   person (`actor-class`)."
  [t]
  (= :crm/E74_Group (actor-class t)))

(defn person-type?
  "True when a LIDO actor type is a person (`actor-class`)."
  [t]
  (= :crm/E21_Person (actor-class t)))

(defn- concept
  "The concept of a LIDO concept element (`objectWorkType`, `roleActor`…):
   `{:uri :label}`, its preferred URI `conceptID` and its English term, else
   its first."
  [node]
  (let [ids   (descend node "conceptID")
        uri   (or (some #(when (= "preferred" (attr % "pref")) (id-iri %)) ids)
                  (some id-iri ids))
        terms (preferred-first (descend node "term"))
        label (or (some #(when (= "en" (lang %)) (text %)) terms) (some text terms))]
    (when (or uri label) (cond-> {} uri (assoc :uri uri) label (assoc :label label)))))

(def ^:private lido-terms
  "LIDO 1.1 terminology codes → the name LIDO 1.0 gave the same concept as the
   last segment of its URI (`http://terminology.lido-schema.org/lido00007` is
   `…/eventType/production`), from the LIDO Terminology (CC BY 4.0)."
  {"lido00001" "acquisition" "lido00002" "finding" "lido00003" "unspecified_event"
   "lido00005" "transfer_of_custody" "lido00006" "modification" "lido00007" "production"
   "lido00008" "part_addition" "lido00009" "loss" "lido00010" "collecting" "lido00011" "use"
   "lido00012" "creation" "lido00013" "type_creation" "lido00021" "part_removal"
   "lido00023" "type_assignment" "lido00024" "attribute_assignment" "lido00025" "completion"
   "lido00026" "destruction" "lido00027" "end_of_existence" "lido00028" "beginning_of_existence"
   "lido00029" "transformation" "lido00030" "performance" "lido00031" "execution_of_design"
   "lido00032" "planning" "lido00033" "excavation" "lido00034" "restoration"
   "lido00223" "move_of_object" "lido00224" "designing" "lido00225" "exhibition"
   "lido00226" "commissioning" "lido00228" "publication" "lido00484" "expression_creation"
   "lido00486" "work_conception" "lido00487" "carrier_production"
   "lido00131" "technique" "lido00132" "material"
   "lido00163" "person" "lido00165" "group_of_persons" "lido00166" "family" "lido00413" "organization"})

(defn term-name
  "The LIDO concept a type URI (or a bare `@type` value) names, by the last
   segment of a 1.0 URI or the code of a 1.1 one: `\"production\"`, `\"person\"`…"
  [v]
  (when v
    (let [seg (str/replace (str v) #"^.*/" "")]
      (get lido-terms seg seg))))

(def ^:private event-kinds
  "A LIDO event type → the event's kind: the events that make the object are
   its production; an acquisition changes its ownership."
  {"production" :production "creation" :production "execution_of_design" :production
   ;; a design is no production: it creates the design a production used
   "designing" :design "work_conception" :design
   "carrier_production" :production "acquisition" :acquisition
   ;; what changes the object without making it
   "restoration" :modification "modification" :modification "part_addition" :modification
   "part_removal" :modification "unspecified_event" :unspecified})

(def ^:private kind-labels
  "Event type terms, in the languages LIDO records use, when no URI says it."
  {"production" :production "herstellung" :production "entstehung" :production "création" :production
   "creation" :production "acquisition" :acquisition "erwerb" :acquisition "erwerbung" :acquisition
   "zugang" :acquisition "designing" :design "design" :design "entwurf" :design "entworfen" :design
   "conception" :design "produktion" :production "fabrication" :production "hergestellt" :production
   ;; museum-digital's: an event of no stated kind
   "event (non-specified)" :unspecified "event (unspecified)" :unspecified "unspecified event" :unspecified "restoration" :modification "restauration" :modification "restaurierung" :modification
   "conservation" :modification "konservierung" :modification "modification" :modification
   "veränderung" :modification
   ;; museum-digital's other portals: English, Hungarian
   "created" :production "made" :production "produced" :production "készítés" :production
   "felvétel készítése" :production "restored" :modification "restaurálás" :modification})

(defn- event-kind [c terms]
  (or (some-> (:uri c) term-name event-kinds)
      (some #(get kind-labels (text/lower (str/trim %))) (remove nil? (cons (:label c) terms)))
      :event))

(defn- activity-type?
  "True when an event's type, by its LIDO URI or code, or else its term, names
   an activity: something someone does, not something that befalls the object."
  [{:keys [type label]} terms]
  ;; by the vocabulary, data: resources/palomar/vocab/lido/event-types.edn (K5)
  (boolean (some #(vocab? :lido/event-types % :event/activity) (cons type (cons label terms)))))

(def ^:private creator-heads
  "The words a creator's role ends with, in the languages LIDO records use:
   the artist, author or maker. German compounds end with them too
   (Kupferstecher, Hofmaler, Holzschneider)."
  #"(painter|painters|maler|malerin|peintre|draughtsman|draftsman|zeichner|zeichnerin|dessinateur|dessinatrice|sculptor|sculptress|bildhauer|bildhauerin|sculpteur|artist|artists|künstler|künstlerin|artiste|author|autor|autorin|auteur|engraver|stecher|graveur|etcher|radierer|lithographer|printmaker|photographer|fotograf|fotografin|photographe|architect|architekt|architecte|maker|potter|töpfer|keramiker|ceramist|céramiste|goldsmith|silversmith|goldschmied|silberschmied|orfèvre|carver|schnitzer|weaver|weber|illuminator|illustrator|illustrateur|illustratorin|designer|entwerfer|woodcutter|schneider|creator|urheber|schöpfer|créateur|manufacturer|hersteller|fabricant)$")

(def ^:private not-creator
  "Words that make a role something else than the creator's, whatever word
   it ends with: who printed, published, sold, owned or kept it, a copy, a
   circle, an estate (\"lithographic printer\", \"after a painting by\")."
  #"\b(print(er|ing)?|drucker|druckerei|publish(er|ing)?|verleger|verlag|éditeur|imprimeur|studio|atelier|anstalt|estate|nachlass|collector|sammler|dealer|händler|owner|besitzer|after|nach|by|of|von|workshop|werkstatt|circle|kreis|school|schule|follower|copy|kopie|copie|attributed|zugeschrieben|cast(er|ing)?|founder|fondeur|\p{L}*gie(ß|ss)er(ei)?|colou?r(ist|er|ed)|kolorist\p{L}*|impression|reissue[ds]?|restrike)\b")

(def ^:private creator-role-uris
  "Role URIs that name a creator: AAT artists, painters, sculptors and
   photographers, and the GND Maler the Städel records use."
  #{"http://vocab.getty.edu/aat/300025103" "http://vocab.getty.edu/aat/300025136"
    "http://vocab.getty.edu/aat/300025181" "http://vocab.getty.edu/aat/300025687"
    "http://d-nb.info/gnd/4037215-7"})

(declare creator?)

(def ^:private attribution-order
  [:attribution/former :attribution/related :attribution/influence :attribution/uncertain
   :attribution/later-making :attribution/maker-role :attribution/other-role])

(defn attribution
  "What an attribution qualifier (`attributionQualifierActor`) says of who
   made the work, by `resources/palomar/vocab/lido/attribution-qualifiers.edn`:
   `:former`, `:related` (an unnamed hand related to the actor), `:influence`
   (made after the actor's work), `:uncertain`, `:later-making` (a posthumous
   cast, a restrike, a replica, a reproduction, a version, a forgery),
   `:maker-role`, `:other-role`,
   or nil when it says none of these."
  [qualifier]
  (when-let [q (some-> qualifier str/trim not-empty)]
    (let [cs (reduce into #{} (rules/vocab-concepts :lido/attribution-qualifiers q))]
      (some-> (some cs attribution-order) name keyword))))

(defn- maker?
  "True when an actor of a production, in role `terms` and `uris`, with
   attribution qualifier `q`, made the object: a qualifier that says another
   made it, or that the actor only took part, outweighs the roles; one that
   names the maker's role is one."
  [terms uris q]
  (case (attribution q)
    (:former :related :influence :uncertain :later-making :other-role) false
    :maker-role true
    (creator? terms uris)))

(defn creator?
  "True when an actor of a production, in role `terms` (the terms of all its
   roles, in every language) and role URIs `uris`, created the object
   (ADR 0054):
   - no role stated at all (neither term nor URI): an actor named alone in a
     production is its maker;
   - else, a term whose last word is a creator's (`creator-heads`, German
     compounds included) and which says nothing else (`not-creator`), or a
     creator's role URI."
  [terms uris]
  (let [terms (remove str/blank? terms)
        uris  (remove str/blank? (if (string? uris) [uris] uris))
        lower #(.toLowerCase (str/trim ^String %) java.util.Locale/ROOT)]
    (if (and (empty? terms) (empty? uris))
      true
      (boolean
       (or (some creator-role-uris uris)
           (some #(let [t (lower %)]
                    (and (not (re-find not-creator t))
                         (re-find creator-heads (last (str/split t #"[\s\-/]+")))))
                 terms))))))

(def ^:private event-path #"local-name\(\)='eventSet'\]\[(\d+)\]/\*\[local-name\(\)='event'\]\[(\d+)\]")

(defn event-key
  "The key of the LIDO event an XPath `path` (or a native, by its evidence)
   is in: `\"n.m\"`, its `eventSet`'s rank and its rank in it, or nil."
  [x]
  (let [path (if (string? x) x (some->> (model/evidence-of x) first :selector :value))]
    (when-let [[_ n m] (some->> path (re-find event-path))] (str n "." m))))

(defn event-order
  "A sort key for event keys `\"n.m\"`, in document order."
  [k]
  (mapv parse-long (str/split (str k) #"\.")))

(def ^:private ignored
  "The attributes this reader does not report, and why
   (`palomar.plugins.unread`)."
  (merge
   {"@schemaLocation"             "where the schema is, not the object"
    "descriptiveMetadata.lang"    "the language of a title that states none of its own"
    "administrativeMetadata.lang" "the language of the cataloguing"
    "actor.type"                  "the actor's class"
    "subject.type"                "how the object stands to its subject"
    "repositorySet.type"          "whether the keeper is a former one"
    "termMaterialsTech.type"      "whether the term is a material or a technique"
    "resourceRepresentation.type" "kept with the resource"
    "linkResource.formatResource" "kept with the resource"}
   (zipmap ["conceptID.type" "actorID.type" "placeID.type" "legalBodyID.type"]
           (repeat "whether the identifier is an IRI or a local one, which its text shows"))))

(defn- consulted?
  "True when the attribute `leaf` decided how another value is read: a
   preference this reader knows, the authority that makes a code an IRI, a
   date said to be the birth's or the death's, the type of an inventory
   number."
  [{:keys [field name value]}]
  (case name
    "@pref"   (boolean (re-find #"(?i)(?:^|/)(?:preferred|alternat\w*)$" value))
    "@source" (contains? @id-schemes (-> value str/trim text/lower (str/replace #"/+$" "")))
    "@type"   (boolean (case field
                         ("earliestDate.type" "latestDate.type") (re-find #"(?i)(?:birth|death)Date$" value)
                         "workID.type"                           (re-find #"(?i)invent|accession" value)
                         false))
    false))

(defn- within-structures
  "The paths of what only a structured native of `node` holds: the language
   of each title and the attribution qualifier of each actor."
  [node]
  (concat
   (for [ts (descend node "descriptiveMetadata" "objectIdentificationWrap" "titleWrap" "titleSet")
         n  (cons ts (kids ts "appellationValue"))]
     (str (second n) "/@lang"))
   (for [air (descend node "descriptiveMetadata" "eventWrap" "eventSet" "event" "eventActor" "actorInRole")]
     (second (first (filter text (kids air "attributionQualifierActor")))))))

(defn- unread-losses
  "An import loss for every value of `node` that no native of `natives` was
   read from (ADR 0205): a `lido:type`, a second `descriptiveMetadata`, a
   related work."
  [rid node natives]
  (let [read (into (set (within-structures node))
                   (keep (fn [[_ v path]] (when (string? v) (str/replace path #"/@\*\[local-name\(\)='([^']+)'\]$" "/@$1"))))
                   natives)]
    (unread/losses {:subject rid :format "lido" :label "LIDO" :read read :ignored ignored}
                   (remove consulted? (unread/xml-leaves node read)))))

(def ^:private placeholder-extents
  "Extents that name no part of the object, only the measurements: \"Dimensions\"
   (Städel). Not written as what a dimension measures (L4 review)."
  #{"dimensions" "dimension" "measurements" "maße" "masse" "abmessungen"})

(defn- extent-key [rid extent] [(str rid) "extent" extent])

(defn extent-node
  "The node of what a dimension of record `rid` measures, `extent` (the frame,
   the sheet): a type of its own, minted apart from the record's types named
   by a label only, which the CIDOC CRM view and Linked Art both name (L4)."
  [rid extent]
  (model/mint-entity-id :crm/E55_Type (extent-key rid extent)))

(defn number-value
  "The measurement `s` as a decimal number with a dot, or nil when it is none:
   a comma is a decimal mark only before one or two digits (\"12,5\"); before
   three it may separate thousands (\"1,234\"), so such a value is no number
   (F6 review)."
  [s]
  (let [t (str/trim (str s))]
    (cond (re-matches #"-?\d+(\.\d+)?" t)  t
          (re-matches #"-?\d+,\d{1,2}" t)  (str/replace t "," "."))))

(defn- inventory? [n] (re-find #"(?i)invent|accession" (or (attr n "type") "")))

(defn- former?
  "True when repository set `n` is a former one, by its `lido:type`, told by
   a whole word, and none says it current (\"current (formerly …)\")."
  [n]
  (let [t (or (attr n "type") "")]
    (boolean (and (re-find #"(?iu)(?<!\p{L})(?:former|previous|earlier|ehemalig\p{L}*|früher\p{L}*|vormalig\p{L}*|vorherig\p{L}*|ancien\p{L}*|précédent\p{L}*|antérieur\p{L}*)(?!\p{L})" t)
                  (not (re-find #"(?iu)(?<!\p{L})(?:current|present|aktuell\p{L}*|derzeitig\p{L}*|gegenwärtig\p{L}*|actuel\p{L}*)(?!\p{L})" t))))))

(defn- object-natives
  "The natives of one `lido:lido` node, as `[predicate value path]`."
  [node]
  (let [dm      (kid node "descriptiveMetadata")
        am      (kid node "administrativeMetadata")
        actor-iris (set (keep id-iri (named-in node "actorID")))
        ident   (some-> dm (kid "objectIdentificationWrap"))
        strings (fn [p nodes] (keep #(when-let [t (text %)] [p t (second %)]) nodes))
        ;; a concept's terms, and its identifiers (`p`-id), each as read
        terms   (fn [p cnode] (concat (strings p (descend cnode "term"))
                                      (strings (keyword "lido" (str (name p) "-id")) (descend cnode "conceptID"))))
        whole   (fn [p cnode] (when-let [c (concept cnode)] [[p (model/structured c) (second cnode)]]))
        cnodes  (fn [& steps] (apply descend dm steps))
        events  (descend dm "eventWrap" "eventSet" "event")]
    (concat
     (strings :lido/rec-id (kids node "lidoRecID"))
     ;; whose id it is: the institution its lido:source names
     (for [r (take 1 (kids node "lidoRecID")) :let [s (some-> (attr r "source") str/trim not-empty)] :when s]
       [:lido/rec-id-source s (str (second r) "/@*[local-name()='source']")])
     (strings :lido/object-id (kids node "objectPublishedID"))
     ;; classification
     (mapcat (fn [c] (concat (terms :lido/work-type c) (whole :lido/work-type-concept c)))
             (cnodes "objectClassificationWrap" "objectWorkTypeWrap" "objectWorkType"))
     (mapcat (fn [c] (concat (terms :lido/classification c) (whole :lido/classification-concept c)))
             (cnodes "objectClassificationWrap" "classificationWrap" "classification"))
     ;; identification
     (when ident
       (concat
        (strings :lido/title (preferred-first (descend ident "titleWrap" "titleSet" "appellationValue")))
        ;; each title in its language: its own, else its set's, else the
        ;; descriptive metadata's
        (for [ts (descend ident "titleWrap" "titleSet")
              t  (kids ts "appellationValue")
              ;; an empty xml:lang says no language (F7 review)
              :let [v (text t) l (some-> (some lang [t ts dm]) str/trim not-empty)]
              :when (and v l)]
          [:lido/title-name (model/structured {:content v :lang l}) (second t)])
        (let [repos (descend ident "repositoryWrap" "repositorySet")]
          (concat
           (strings :lido/repository (mapcat #(descend % "repositoryName" "legalBodyName" "appellationValue") repos))
           (strings :lido/repository-id (mapcat #(descend % "repositoryName" "legalBodyID") repos))
           (strings :lido/repository-weblink (mapcat #(descend % "repositoryName" "legalBodyWeblink") repos))
           ;; each keeper with its own id, set by set
           (for [r repos
                 :let [nm (some text (preferred-first (descend r "repositoryName" "legalBodyName" "appellationValue")))
                       id (some id-iri (descend r "repositoryName" "legalBodyID"))]
                 :when nm]
             ;; a repository set may be a former one (`lido:type`, LIDO's
             ;; "current" or "former"): it is no current keeper
             [:lido/keeper (model/structured (cond-> {:name nm} id (assoc :uri id) (former? r) (assoc :former true))) (second r)])
           (for [w (mapcat #(kids % "workID") repos) :let [t (text w)] :when t]
             [(if (inventory? w) :lido/inventory-number :lido/work-id) t (second w)])
           (strings :lido/location (mapcat #(descend % "repositoryLocation" "namePlaceSet" "appellationValue") repos))
           (strings :lido/location-id (mapcat #(descend % "repositoryLocation" "placeID") repos))
           (mapcat #(terms :lido/location-note %) (mapcat #(descend % "repositoryLocation" "placeClassification") repos))))
        (let [ms (descend ident "objectMeasurementsWrap" "objectMeasurementsSet")]
          (concat
           (strings :lido/measurements (mapcat #(kids % "displayObjectMeasurements") ms))
           (strings :lido/extent (mapcat #(descend % "objectMeasurements" "extentMeasurements") ms))
           ;; each dimension with the extent its measurements give: the
           ;; frame's height is the frame's (review of 2026-11-09, L4: YCBA)
           (for [om (mapcat #(kids % "objectMeasurements") ms)
                 :let [es     (keep #(when-let [t (some-> % text str/trim not-empty)] [t (lang %)]) (kids om "extentMeasurements"))
                       ;; as the measurement type: the English term first (L4 review)
                       extent (or (some (fn [[t l]] (when (= "en" l) t)) es) (ffirst es))
                       extent (when-not (some-> extent text/lower placeholder-extents) extent)]
                 s (kids om "measurementsSet")
                 :let [types (kids s "measurementType")
                       t     (or (some #(when (= "en" (lang %)) (text %)) types) (some text types))
                       v     (some-> (kid s "measurementValue") text)
                       u     (some-> (kid s "measurementUnit") text)]
                 :when v]
             [:lido/dimension (model/structured (cond-> {:value v} t (assoc :type t) u (assoc :unit u) extent (assoc :extent extent))) (second s)])
           (mapcat (fn [s] (concat (strings :lido/measurement-type (kids s "measurementType"))
                                   (strings :lido/measurement-unit (kids s "measurementUnit"))
                                   (strings :lido/measurement-value (kids s "measurementValue"))))
                   (mapcat #(descend % "objectMeasurements" "measurementsSet") ms))))
        (strings :lido/description (descend ident "objectDescriptionWrap" "objectDescriptionSet" "descriptiveNoteValue"))
        (strings :lido/inscription (descend ident "inscriptionsWrap" "inscriptions" "inscriptionDescription" "descriptiveNoteValue"))))
     ;; events: each with its rank, so its parts stay together
     (mapcat
      (fn [ev]
        (let [tc   (concept (kid ev "eventType"))
              kind (event-kind tc (keep text (descend ev "eventType" "term")))
              n    (event-key (second ev))
              ed   (kid ev "eventDate")
              lat  (fn [nm] (some-> ed (kid "date") (kid nm) text))]
          (concat
           [[:lido/event (model/structured (cond-> {:index n :kind (name kind)}
                                             (:uri tc) (assoc :type (:uri tc))
                                             (:label tc) (assoc :label (:label tc))
                                             ;; every term of its type, in every language: the rules
                                             ;; read its kind by any of them, as the code does (K5 review)
                                             (seq (keep text (descend ev "eventType" "term"))) (assoc :terms (str/join "; " (keep text (descend ev "eventType" "term"))))
                                             (some-> ed (kid "displayDate") text) (assoc :date (text (kid ed "displayDate")))
                                             (lat "earliestDate") (assoc :earliest (lat "earliestDate"))
                                             (lat "latestDate") (assoc :latest (lat "latestDate"))))
             (second ev)]]
           (terms :lido/event-type (kid ev "eventType"))
           (strings :lido/event-date (concat (some-> ed (kids "displayDate")) (descend ev "eventDate" "date" "earliestDate")
                                             (descend ev "eventDate" "date" "latestDate")))
           (strings :lido/event-place (concat (descend ev "eventPlace" "displayPlace")
                                              (descend ev "eventPlace" "place" "namePlaceSet" "appellationValue")))
           ;; the first of its ids that names a place's IRI: a local one names
           ;; none, nor does an agent's, a venue's institution (K1 review)
           (for [p (descend ev "eventPlace" "place")
                 :let [ids (kids p "placeID")
                       i   (first (filter #(when-let [v (id-iri %)] (not (agent-iri? actor-iris v))) ids))]
                 :when i]
             [:lido/event-place-id (id-iri i) (second i)])
           (strings :lido/event-description (descend ev "eventDescriptionSet" "descriptiveNoteValue"))
           (strings :lido/materials (descend ev "eventMaterialsTech" "displayMaterialsTech"))
           (mapcat (fn [m] (concat (terms :lido/material-term m)
                                   (when-let [c (concept m)]
                                     ;; its type on it, as LIDO has it, or on its conceptID,
                                     ;; as the Yale Center gives it, but not an id's type, uri or
                                     ;; local, which is no role
                                     [[:lido/material (model/structured (assoc c :event n :role (or (term-name (or (attr m "type") (some #(let [t (attr % "type")] (when-not (re-find #"(?i)identifier|^(?:uri|url|local|purl)$" (str t)) t))
                                                                                                                                         (kids m "conceptID"))))
                                                                                                    "material")))
                                       (second m)]])))
                   (descend ev "eventMaterialsTech" "materialsTech" "termMaterialsTech"))
           (apply concat
                  (map-indexed
                   (fn [ei ea]
                     (concat
                      (strings :lido/actor-display (kids ea "displayActorInRole"))
                      (for [[ai air] (map-indexed vector (kids ea "actorInRole"))
                            :let [a     (kid air "actor")
                                  names (when a (preferred-first (descend a "nameActorSet" "appellationValue")))
                                  id    (some id-iri (when a (kids a "actorID")))
                                  ;; every role it has, not only the first
                                  roles  (keep concept (kids air "roleActor"))
                                  rterms (keep text (descend air "roleActor" "term"))
                                  ruris  (keep :uri roles)
                                  vd    (fn [nm] (some-> (first (vital a nm)) text))
                                  nm    (some text names)
                                  ;; what its attribution says of who made it (K2)
                                  q     (some text (kids air "attributionQualifierActor"))
                                  at    (attribution q)]
                            :when nm]
                        ;; its position in the event: an actor is this occurrence, and
                        ;; two of one name are two until an authority says otherwise
                        [:lido/actor (model/structured (cond-> {:event n :name nm :position (str (inc ei) "." (inc ai))
                                                                :type (or (term-name (attr a "type")) "")
                                                                :responsibility (if (and (#{:production :design} kind) (maker? rterms ruris q))
                                                                                  "creator" "participant")}
                                                         id (assoc :uri id)
                                                         q  (assoc :qualifier q)
                                                         at (assoc :attribution (name at))
                                                         (seq (keep :label roles)) (assoc :role (str/join "; " (keep :label roles)))
                                                         ;; a qualifier that is a role stands for one none states
                                                         (and (empty? (keep :label roles)) (#{:maker-role :other-role} at)) (assoc :role q)
                                                         (seq ruris) (assoc :role-uri (first ruris))
                                                         (vd "earliestDate") (assoc :birth (vd "earliestDate"))
                                                         (vd "latestDate") (assoc :death (vd "latestDate"))))
                         (second air)])
                      (mapcat (fn [air]
                                (let [a (kid air "actor")]
                                  (concat (strings :lido/actor-name (when a (descend a "nameActorSet" "appellationValue")))
                                          (strings :lido/actor-id (when a (kids a "actorID")))
                                          (strings :lido/actor-dates (concat (vital a "earliestDate") (vital a "latestDate")))
                                          (mapcat #(terms :lido/actor-role %) (kids air "roleActor"))
                                          ;; a production's actor in a creator's role (or in none
                                          ;; stated) is the object's creator; any other took part
                                          (when (and (#{:production :design} kind) (maker? (keep text (descend air "roleActor" "term"))
                                                                                           (keep #(:uri (concept %)) (kids air "roleActor"))
                                                                                           (some text (kids air "attributionQualifierActor"))))
                                            (strings :lido/creator (take 1 (filter text (when a (preferred-first (descend a "nameActorSet" "appellationValue"))))))))))
                              (kids ea "actorInRole"))))
                   (kids ev "eventActor")))
           (when (= :production kind)
             (strings :lido/production-date (take 1 (some-> ed (kids "displayDate"))))))))
      events)
     ;; subjects
     ;; each concept with the type of its subject (`lido:type`): what the
     ;; work depicts, or what it means
     (mapcat (fn [s]
               (let [st (some-> (attr s "type") str/trim not-empty)]
                 (mapcat (fn [c] (concat (terms :lido/subject c)
                                         (when-let [cc (concept c)]
                                           ;; its other IRIs too: an Iconclass one among them says
                                           ;; what the image shows (N7 review)
                                           (let [others (remove #{(:uri cc)} (distinct (keep id-iri (descend c "conceptID"))))]
                                             [[:lido/subject-concept (model/structured (cond-> cc
                                                                                         st (assoc :subject-type st)
                                                                                         (seq others) (assoc :other-ids (str/join "; " others))))
                                               (second c)]]))))
                         (kids s "subjectConcept"))))
             (cnodes "objectRelationWrap" "subjectWrap" "subjectSet" "subject"))
     ;; the persons and places a work represents, each with the type of its
     ;; subject (`lido:type`), as its concepts: what the rules decide it
     ;; depicts or means (ADR 0056 amendment)
     (mapcat (fn [s]
               (let [st (some-> (attr s "type") str/trim not-empty)]
                 (concat
                  (mapcat (fn [sa]
                            (let [a  (kid sa "actor")
                                  ;; its name, else as displayed: a node of the record (N7 review)
                                  nm (or (some text (when a (preferred-first (descend a "nameActorSet" "appellationValue"))))
                                         (some-> (kid sa "displayActor") text))
                                  [id others] (entity-iris (keep id-iri (when a (kids a "actorID"))))
                                  it (marked-ids (when a (kids a "actorID")))
                                  vd (fn [k] (some-> (first (vital a k)) text))]
                              (concat (strings :lido/subject-actor-display (kids sa "displayActor"))
                                      (strings :lido/subject-actor (when a (descend a "nameActorSet" "appellationValue")))
                                      (strings :lido/subject-actor-id (when a (kids a "actorID")))
                                      (strings :lido/subject-actor-dates (concat (vital a "earliestDate") (vital a "latestDate")))
                                      (when nm [[:lido/subject-person (model/structured (cond-> {:name nm :type (or (term-name (attr a "type")) "")}
                                                                                          id (assoc :uri id)
                                                                                          (seq others) (assoc :other-ids (str/join "; " others))
                                                                                          it (assoc :id-type it)
                                                                                          st (assoc :subject-type st)
                                                                                          (vd "earliestDate") (assoc :birth (vd "earliestDate"))
                                                                                          (vd "latestDate") (assoc :death (vd "latestDate"))))
                                                 (second sa)]]))))
                          (kids s "subjectActor"))
                  (mapcat (fn [sp]
                            (let [pl (kid sp "place")
                                  nm (or (some text (when pl (preferred-first (descend pl "namePlaceSet" "appellationValue"))))
                                         (some-> (kid sp "displayPlace") text))
                                  [id others] (entity-iris (keep id-iri (when pl (kids pl "placeID"))))
                                  it (marked-ids (when pl (kids pl "placeID")))
                                  ;; its point, as given (`gml:coordinates` or `gml:pos`):
                                  ;; read, and reported where no view carries it
                                  co (when pl (concat (descend pl "gml" "Point" "coordinates") (descend pl "gml" "Point" "pos")))]
                              (concat (strings :lido/subject-place-display (kids sp "displayPlace"))
                                      (strings :lido/subject-place-name (when pl (descend pl "namePlaceSet" "appellationValue")))
                                      (strings :lido/subject-place-id (when pl (kids pl "placeID")))
                                      (strings :lido/subject-place-coordinates co)
                                      (when nm [[:lido/subject-place (model/structured (cond-> {:name nm}
                                                                                         id (assoc :uri id)
                                                                                         (seq others) (assoc :other-ids (str/join "; " others))
                                                                                         it (assoc :id-type it)
                                                                                         st (assoc :subject-type st)
                                                                                         (some text co) (assoc :coordinates (some text co))))
                                                 (second sp)]]))))
                          (kids s "subjectPlace")))))
             (cnodes "objectRelationWrap" "subjectWrap" "subjectSet" "subject"))
     ;; administrative metadata
     (when am
       (concat
        (mapcat (fn [r] (concat (whole :lido/rights-work-type r) (terms :lido/rights-work r)))
                (descend am "rightsWorkWrap" "rightsWorkSet" "rightsType"))
        (strings :lido/credit-line (descend am "rightsWorkWrap" "rightsWorkSet" "creditLine"))
        (strings :lido/record-id (descend am "recordWrap" "recordID"))
        (mapcat #(terms :lido/record-type %) (descend am "recordWrap" "recordType"))
        (strings :lido/record-source (descend am "recordWrap" "recordSource" "legalBodyName" "appellationValue"))
        (strings :lido/record-source-id (descend am "recordWrap" "recordSource" "legalBodyID"))
        (mapcat (fn [r] (concat (whole :lido/resource-rights-type r) (terms :lido/resource-rights r)))
                (descend am "resourceWrap" "resourceSet" "rightsResource" "rightsType"))
        (mapcat (fn [r] (concat (whole :lido/record-rights-type r) (terms :lido/record-rights r)))
                (descend am "recordWrap" "recordRights" "rightsType"))
        (strings :lido/record-link (descend am "recordWrap" "recordInfoSet" "recordInfoLink"))
        ;; who holds the rights, of the work, the record and each resource
        (let [holders (concat (descend am "rightsWorkWrap" "rightsWorkSet" "rightsHolder")
                              (descend am "recordWrap" "recordRights" "rightsHolder")
                              (descend am "resourceWrap" "resourceSet" "rightsResource" "rightsHolder"))]
          (concat (strings :lido/rights-holder (mapcat #(descend % "legalBodyName" "appellationValue") holders))
                  (strings :lido/rights-holder-id (mapcat #(descend % "legalBodyID") holders))))
        (for [rs (descend am "resourceWrap" "resourceSet")
              rr (kids rs "resourceRepresentation")
              lr (kids rr "linkResource")
              :let [u (text lr)] :when u]
          [:lido/resource (model/structured (cond-> {:url u}
                                              (attr lr "formatResource") (assoc :format (attr lr "formatResource"))
                                              (attr rr "type") (assoc :type (attr rr "type"))))
           (second lr)])
        (strings :lido/resource-url (descend am "resourceWrap" "resourceSet" "resourceRepresentation" "linkResource"))
        (strings :lido/resource-id (descend am "resourceWrap" "resourceSet" "resourceID"))
        (strings :lido/resource-credit (descend am "resourceWrap" "resourceSet" "rightsResource" "creditLine")))))))

(def ^:private required
  "Elements the LIDO schema (1.0 and 1.1) requires, as `[context child]`:
   every node reached by the element names `context` from `lido:lido` must
   have `child` (a path of element names, or `@xml:lang`). These are the
   schema's main requirements, not all of it."
  (let [dm  ["descriptiveMetadata"]
        am  ["administrativeMetadata"]
        ev  (conj dm "eventWrap" "eventSet" "event")
        air (conj ev "eventActor" "actorInRole")
        ms  (conj dm "objectIdentificationWrap" "objectMeasurementsWrap" "objectMeasurementsSet" "objectMeasurements" "measurementsSet")]
    [[[] ["lidoRecID"]]
     [[] dm]
     [dm ["@xml:lang"]]
     [dm ["objectClassificationWrap" "objectWorkTypeWrap" "objectWorkType"]]
     [dm ["objectIdentificationWrap" "titleWrap" "titleSet"]]
     [(conj dm "objectIdentificationWrap" "titleWrap" "titleSet") ["appellationValue"]]
     [ev ["eventType"]]
     [air ["actor"]]
     [(conj air "actor") ["nameActorSet"]]
     [ms ["measurementType"]]
     [ms ["measurementUnit"]]
     [ms ["measurementValue"]]
     [[] am]
     [am ["@xml:lang"]]
     [am ["recordWrap" "recordID"]]
     [am ["recordWrap" "recordType"]]
     [am ["recordWrap" "recordSource"]]]))

(defn missing-required
  "The paths (`context/child`) of `required` that the `lido:lido` `node`
   lacks, each once: a child is required of every node of its context (each
   descriptive metadata, each event), and checked only where that context is
   there. The rest of the schema, and LIDO-MC's own rules (its required
   elements and vocabularies), are not checked."
  [node]
  (distinct
   (for [[ctx child] required
         c (apply descend node ctx)
         :when (if (= ["@xml:lang"] child)
                 (str/blank? (lang c))
                 (empty? (apply descend c child)))]
     (str/join "/" (concat ctx child)))))

(defn- import-node
  "One `lido:lido` `node` (`[el path]`) as `{:record :losses}`; `xsd` is its
   schema validation (`lido-schema/errors`), or nil."
  [node xsd]
  (let [natives (vec (object-natives node))
        rec-id  (some-> (kid node "lidoRecID") text)
        ;; a local id is unique only within its source: the institution the
        ;; lidoRecID's lido:source names is part of the key
        src     (some-> (kid node "lidoRecID") (attr "source") str/trim not-empty)
        rid     (keyword "lido" (cond
                                  (and rec-id src) (str (model/encode-name src) "_-" (model/encode-name rec-id))
                                  rec-id           (model/encode-name rec-id)
                                  :else            (str "h" (model/sha256-hex (model/printed (first node)) 12))))
        as      (for [[p v path] natives]
                  (model/assertion {:subject rid :predicate p :value v
                                    :provenance (model/provenance {:pass :ingest
                                                                   :evidence [{:selector {:type :xpath :value path}}]})}))]
    ;; its source identifier is the lidoRecID as written (F6 review); what the
    ;; LIDO schema requires and the record lacks is a warning on the record,
    ;; which `validate` reports, and a record that is not
    ;; valid an error
    {:record (model/record {:id rid :kind :lido/object :source (or rec-id (name rid)) :assertions (vec as)
                            :diagnostics (concat
                                          (for [m (missing-required node)]
                                            (model/diagnostic {:severity :warning :code :lido/missing-required :subject rid
                                                               :message (str "the record lacks " m ", which the LIDO schema requires")
                                                               :detail {:lido/element m}}))
                                          (when-let [{:keys [version errors]} xsd]
                                            (when (seq errors)
                                              [(model/diagnostic {:severity :error :code :lido/schema-invalid :subject rid
                                                                  :message (str "not valid " (lido-schema/version-name version) ": " (first errors))
                                                                  :detail {:lido/schema version :lido/errors errors}})])))})
     :losses (concat
              (when-not rec-id
                [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :lido/lidoRecID
                           :message "the record states no lidoRecID: it is named by its content's digest, and changes whenever it does"})])
              (unread-losses rid node natives))}))

(defn- duplicate
  "`record` flagged as one whose id another record of the same document
   already has: two records of one source with one `lidoRecID` would merge
   into one object."
  [record]
  (update record :diagnostics (fnil conj [])
          (model/diagnostic {:severity :warning :code :lido/duplicate-id :subject (:id record)
                             :message (str "another record of this document has the same id " (pr-str (:source record))
                                           " (its lidoRecID and source, or, with no lidoRecID, the same content):"
                                           " their ids coincide, and they merge into one object")})))

(defn importer
  "ADR 0007 importer: one record per `lido:lido` of `source` (see the ns doc).
   Each is validated against the LIDO schema (`lido-schema`) unless
   `:validate?` is false in `opts`: a record that is not valid carries an
   `:error` diagnostic, `:lido/schema-invalid`."
  [opts source]
  (let [s     (if (string? source) source (input/text source))
        root  (rx/parse-str s)
        rn    (local (:tag root))
        _     (when-not (#{"lido" "lidoWrap"} rn)
                (throw (ex-info "lido: not a LIDO document" {:root rn})))
        top   [root (str "/*[local-name()='" rn "'][1]")]
        lidos (if (= "lido" rn) [top] (kids top "lido"))
        xsd   (when (get opts :validate? true) (lido-schema/errors s))
        out   (map-indexed (fn [i node] (import-node node (get xsd i))) lidos)
        recs  (second (reduce (fn [[seen acc] {r :record}]
                                [(conj seen (:id r)) (conj acc (cond-> r (seen (:id r)) duplicate))])
                              [#{} []] out))]
    {:records     recs
     :diagnostics (vec (mapcat :losses out))}))

(defn stream
  "Streaming importer (WP-7): a **lazy** seq of the records
   of a LIDO document `readable` (a `lidoWrap`, or a bare `lido`), in memory
   bounded by one record at a time: events are read, and only one `lido:lido`
   at a time is built as a tree, imported, validated (unless `:validate?` is
   false) and released. Each record is the batch importer's, with the same
   XPaths; its import-edge losses travel on its `:diagnostics`, so a streamed
   loss report counts them as the batch one does. The caller keeps `readable`
   open while it consumes the seq, and does not retain its head."
  [opts readable]
  (letfn [(start? [e] (instance? StartElementEvent e))
          (lido-start? [e] (and (or (start? e) (instance? EmptyElementEvent e)) (= "lido" (local (:tag e)))))
          (take-element [evs]
            (if (instance? EmptyElementEvent (first evs))
              [[(first evs)] (rest evs)]
              (loop [acc [(first evs)] depth 1 evs (rest evs)]
                (if-let [s (seq evs)]
                  (let [e (first s)]
                    (cond
                      (start? e)                    (recur (conj acc e) (inc depth) (rest s))
                      (instance? EndElementEvent e) (if (= 1 depth)
                                                      [(conj acc e) (rest s)]
                                                      (recur (conj acc e) (dec depth) (rest s)))
                      :else                         (recur (conj acc e) depth (rest s))))
                  (throw (ex-info "lido: the document ends inside a record" {}))))))
          (one [own prefix version k]
            (let [el   (xml-tree/event-tree own)
                  path (str prefix "/*[local-name()='lido'][" k "]")
                  xsd  (when (get opts :validate? true) (first (lido-schema/errors (xml/emit-str el) version)))
                  {:keys [record losses]} (import-node [el path] xsd)]
              (update record :diagnostics (fnil into []) losses)))
          ;; the wrap's children, one element at a time: a `lido` is a record,
          ;; any other child is passed over whole, a `lido` inside it
          ;; included, as the batch importer reads only the wrap's children
          ;; (G7 review); the wrap's end ends the records
          ;; `seen`: the ids streamed so far, to flag a duplicate as batch does;
          ;; the one state that grows with the dump, a 64-bit digest an id,
          ;; some 16 bytes (`digest-set`). A lazy cell is
          ;; realised once, so each record is added once, in order
          (records [evs prefix version k seen]
            (lazy-seq
             (when-let [s (seq evs)]
               (let [e (first s)]
                 (cond
                   (lido-start? e)                (let [[own more] (take-element s)
                                                        r (one own prefix version k)]
                                                    (cons (cond-> r (digest-set/seen! seen (:id r)) duplicate)
                                                          (records more prefix version (inc k) seen)))
                   (or (start? e) (instance? EmptyElementEvent e))
                   (records (second (take-element s)) prefix version k seen)
                   (instance? EndElementEvent e)  nil
                   :else                          (records (rest s) prefix version k seen))))))]
    (let [evs  (drop-while #(not (start? %)) (rx/event-seq readable))
          root (first evs)
          rn   (local (:tag root))]
      (case rn
        "lido"     (let [[own] (take-element evs)] [(one own "" nil 1)])
        "lidoWrap" (records (rest evs) "/*[local-name()='lidoWrap'][1]"
                            (lido-schema/declared-in (some (fn [[k v]] (when (= "schemaLocation" (name k)) v)) (:attrs root)))
                            1 (digest-set/create))
        (throw (ex-info "lido: not a LIDO document" {:root rn}))))))

(def mapping
  "LIDO natives → the canonical floor: what a generic description says of an object."
  [{:mapping/id :map/lido-title :mapping/from :lido/title :mapping/to :canon/title}
   {:mapping/id :map/lido-creator :mapping/from :lido/creator :mapping/to :canon/agent
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/lido-date :mapping/from :lido/production-date :mapping/to :canon/date}
   {:mapping/id :map/lido-inventory :mapping/from :lido/inventory-number :mapping/to :canon/identifier}
   {:mapping/id :map/lido-description :mapping/from :lido/description :mapping/to :canon/note}
   {:mapping/id :map/lido-resource :mapping/from :lido/resource-url :mapping/to :canon/digital-object}])

(def plugin
  "The LIDO importer plugin (ADR 0007)."
  {:plugin/spec-version 1
   :id                  :palomar/lido
   :input-format        :xml
   :mapping             mapping
   :importer            importer
   :stream-importer     stream
   :doc                 "LIDO 1.0 / 1.1 (and LIDO-MC) museum object records, as CIDOC CRM objects."})

;; --- projection: a CIDOC CRM object (ADR 0052) ---------------------------------

(defn- fields [a] (when (model/structured-value? (:value a)) (:value/fields (:value a))))

(defn production-keys
  "The keys of the events, among the structured `events`, that make the
   object (a production, a creation, an execution of a design; a design is
   no production, `design-keys`): their materials are the object's."
  [events]
  (set (keep #(when (= "production" (:kind %)) (:index %)) events)))

(defn design-keys
  "The keys of the designing events among the structured `events`: each
   created the design a production used."
  [events]
  (set (keep #(when (= "design" (:kind %)) (:index %)) events)))

(defn title-role
  "In an acquisition, `:from` when a role of an actor gave up the title and
   none received it, `:to` the other way round, else nil: one who brokered
   or carried it out, or both, which is not said (I3 review)."
  [role]
  (let [rs    (when role (str/split role #"; "))
        from? (some #(vocab? :lido/actor-roles % :role/gives-title) rs)
        to?   (some #(vocab? :lido/actor-roles % :role/receives-title) rs)]
    (cond (and from? (not to?)) :from
          (and to? (not from?)) :to)))

(defn- prior-type?
  "True when an event's type names one that precedes the object (its
   commissioning, its planning): the object was not present at it."
  [{:keys [type label]} terms]
  (boolean (some #(vocab? :lido/event-types % :event/prior) (cons type (cons label terms)))))

(defn passive?
  "True when every role of an actor (`;`-joined) is a passive one."
  [role]
  (let [cs (rules/vocab-concepts :lido/actor-roles role)]
    (boolean (and (seq cs) (every? #(contains? % :role/passive) cs)))))

(defn of-production?
  "True when a native read at event key `k` (nil: in no event) is said of the
   object itself: it is in no event, or in one of the `production-keys` `ks`."
  [ks k]
  (or (nil? k) (contains? ks k)))

(defn- type-terms [record]
  (keep #(when (and (#{:lido/work-type :lido/classification} (:predicate %)) (string? (:value %))
                    (not (model/out-of-force? %)))
           (:value %))
        (:assertions record)))

(defn natural?
  "True when a work type or classification of `record` names a natural object."
  [record]
  (boolean (some #(vocab? :lido/object-types % :object/natural) (type-terms record))))

(defn human-made?
  "True when `record` says its object was made: it has a production, which
   outweighs a natural term, or a work type or classification that names an
   artefact while none names a natural object. A design alone does not say
   it: what was designed may never have been made. A
   record that says neither (a fossil, a mineral, a specimen) is not said to
   be human-made."
  [record]
  ;; a production attested outweighs a natural term (a cast of a fossil was
  ;; made); a natural term vetoes only an artefact term
  (boolean (or (some #(and (= :lido/event (:predicate %)) (not (model/out-of-force? %)) (= "production" (:kind (fields %))))
                     (:assertions record))
               (and (not (natural? record))
                    (some #(vocab? :lido/object-types % :object/artefact) (type-terms record))))))

(defn material-keys
  "The keys of the events of `record` whose materials are the object's: its
   productions, and an event of no stated kind that says nothing but its
   materials (where aggregators such as museum-digital put an object's
   materials). One that has an actor, a date, a place or a description is
   something that happened (a cleaning, a restoration unnamed): its
   materials are its own, never the object's."
  [record]
  (let [as     (remove model/out-of-force? (:assertions record))
        busy   (into #{} (concat (keep #(when (= :lido/actor (:predicate %)) (:event (fields %))) as)
                                 (keep #(when (#{:lido/event-description :lido/event-place :lido/event-place-id} (:predicate %)) (event-key %)) as)))]
    (set (keep #(let [f (fields %)]
                  (when (and (= :lido/event (:predicate %))
                             (or (= "production" (:kind f))
                                 (and (= "unspecified" (:kind f))
                                      (not (busy (:index f)))
                                      (not-any? f [:date :earliest :latest]))))
                    (:index f)))
               as))))

(defn- production-event?
  "True when the event of key `n` is one whose materials are the object's
   (`mkeys`, `material-keys`), or when no event is known for it (a value read
   outside any event)."
  [events mkeys n]
  (or (nil? (get events n)) (contains? mkeys n)))

(defn- runner
  "An object's CIDOC CRM view: an `E22_Human-Made_Object` with its titles,
   types (`P2_has_type`, an `E55_Type` named by its concept URI), inventory
   number, dimensions (`P43` → `E54_Dimension`, `P90` value, `P91` unit),
   production (`P108i` → `E12_Production`, `P14` its actors, `P4` its
   time-span, `P32` its techniques, and `P45` the object's materials), keeper
   (`P50` → the repository's `E74_Group`), a restoration or other
   modification (`P31i` → `E11_Modification`, `P126` the materials it
   employed: never the object's), images
   (`P138i_has_representation` → `E36_Visual_Item`) and rights (`P104`), all
   `:asserted`: the record's own statements. What the object shows, its
   concepts and the persons and places it represents, is the rules'
   (`lido-rules/subject-rules`)."
  [record]
  (let [rid    (:id record)
        as     (remove model/out-of-force? (:assertions record))
        of     (fn [p] (filter #(= p (:predicate %)) as))
        prov   (fn [a] (cond-> {:pass :infer :rule :rule.lido/project :derivation [rid]}
                         (seq (some-> a model/evidence-of)) (assoc :evidence (model/evidence-of a))))
        claim  (fn [s p v a] {:kind :assertion :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                                        :provenance (model/provenance (prov a))})})
        ;; what the record does not say, only suggests: a proposal, which a
        ;; plain export withholds (ADR 0042)
        propose (fn [s p v a rule conf]
                  {:kind :assertion :value (model/assertion {:subject s :predicate p :value v :status :proposed :confidence conf
                                                             :provenance (model/provenance (assoc (prov a) :rule rule))})})
        ;; every id this runner mints, with what it was minted from, so that
        ;; its entity keeps its key (ADR 0066)
        minted (volatile! {})
        mint   (fn [kind key] (let [id (model/mint-entity-id kind key)] (vswap! minted assoc id [kind key]) id))
        entity (fn [id kind & [iri]] (let [[mk key] (get @minted id)]
                                       {:kind :entity :value (model/entity (cond-> {:id id :kind kind :provenance (model/provenance (prov nil))}
                                                                             key (assoc :key key :mint-kind mk)
                                                                             iri (assoc :iri iri)))}))
        ;; a human-made object only when the record says it was made; else
        ;; a physical object, and that is reported
        made?  (human-made? record)
        okind  (if made? :crm/E22_Human-Made_Object :crm/E19_Physical_Object)
        ;; its id is the record's, whatever its class: an E19 enriched into an
        ;; E22 is the same node, its type alone changes
        obj    (mint :lido/object [(str rid)])
        unsaid (fn [p msg] (for [a (of p)]
                             {:kind :diagnostic
                              :value (dx/loss (cond-> {:category :dropped :subject rid :edge :projection :source-field p :message msg}
                                                (fields a) (assoc :value (fields a))))}))
        typed  (fn [s p kind a {:keys [uri label]}]
                 (let [t (mint kind (if uri uri [(str rid) label]))]
                   (concat [(entity t kind uri) (claim s p (model/reference t) a)]
                           (when label [(claim t :crm/P190_has_symbolic_content label a)]))))
        events (into {} (for [a (of :lido/event) :let [f (fields a)]] [(:index f) [f a]]))
        mkeys  (material-keys record)]
    (concat
     [(entity obj okind)]
     (when (and made? (natural? record))
       [{:kind :diagnostic
         :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field :lido/object :aspect :class
                          :message "a type names a natural object, but the record attests a production: an E22_Human-Made_Object"})}])
     (when-not made?
       [{:kind :diagnostic
         :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field :lido/object :aspect :class
                          :message "the record says of no production nor work type that the object was made: an E19_Physical_Object, not an E22_Human-Made_Object"})}])
     (for [a (of :lido/title)] (claim obj :crm/P190_has_symbolic_content (:value a) a))
     (mapcat #(typed obj :crm/P2_has_type :crm/E55_Type % (fields %)) (of :lido/work-type-concept))
     (mapcat #(typed obj :crm/P2_has_type :crm/E55_Type % (fields %)) (of :lido/classification-concept))
     (mapcat (fn [a] (let [i (mint :crm/E42_Identifier [(str rid) (:value a)])]
                       [(entity i :crm/E42_Identifier) (claim obj :crm/P1_is_identified_by (model/reference i) a)
                        (claim i :crm/P190_has_symbolic_content (:value a) a)]))
             (of :lido/inventory-number))
     (mapcat (fn [a]
               (let [{:keys [type value unit extent]} (fields a)
                     d (mint :crm/E54_Dimension [(str rid) (str (some-> (model/evidence-of a) first :selector :value))])]
                 ;; P90 takes a number (E60); a value that is none is said as text
                 (if-let [n (number-value value)]
                   (concat [(entity d :crm/E54_Dimension) (claim obj :crm/P43_has_dimension (model/reference d) a)
                            (claim d :crm/P90_has_value n a)]
                           (when unit (typed d :crm/P91_has_unit :crm/E58_Measurement_Unit a {:label unit}))
                           (when type (typed d :crm/P2_has_type :crm/E55_Type a {:label type}))
                           ;; what is measured, the frame, the sheet: a type of the dimension
                           ;; too, a node of its own, apart from the label-only types (L4 review)
                           (when extent
                             (let [t (mint :crm/E55_Type (extent-key rid extent))]
                               [(entity t :crm/E55_Type) (claim d :crm/P2_has_type (model/reference t) a)
                                (claim t :crm/P190_has_symbolic_content extent a)])))
                   [(claim obj :crm/P3_has_note (str/join " " (remove nil? [(some-> extent (str ":")) (some-> type (str ":")) value unit])) a)])))
             (of :lido/dimension))
     (for [a (of :lido/measurements)] (claim obj :crm/P3_has_note (:value a) a))
     (for [a (of :lido/description)] (claim obj :crm/P3_has_note (:value a) a))
     ;; every event: a production (P108i), an acquisition (P24i) or another
     ;; event the object was present at (P12i), with its type, time-span,
     ;; place, actors, description and, for a production, its techniques
     ;; and the object's materials
     (mapcat
      (fn [[n [f a]]]
        (let [f* f
              in (fn [p] (filter #(= n (:event (fields %))) (of p)))
              ;; an event of an activity type, or one that used a technique, is
              ;; an E7_Activity, carried out (P14) by its actors; any other is an
              ;; E5_Event, which its actors took part in (P11): an actor named in
              ;; a loss or a find did not carry it out
              activity? (or (#{"production" "acquisition" "modification" "design"} (:kind f))
                            (some #(= "technique" (:role (fields %))) (in :lido/material))
                            ;; by its type, or any of its terms in any language
                            (activity-type? f (for [t (of :lido/event-type) :when (= n (event-key t))] (:value t))))
              terms     (for [t (of :lido/event-type) :when (= n (event-key t))] (:value t))
              ;; the object did not exist yet: it was not present at its own
              ;; commissioning or planning
              prior?    (and (not (#{"production" "acquisition" "modification" "design"} (:kind f))) (prior-type? f terms))
              ;; a commission or a planning is something someone does (I3 review)
              activity? (or activity? prior?)
              [kind via] (case (:kind f)
                           "production"  [:crm/E12_Production :crm/P108i_was_produced_by]
                           "acquisition" [:crm/E8_Acquisition :crm/P24i_changed_ownership_through]
                           "modification" [:crm/E11_Modification :crm/P31i_was_modified_by]
                           ;; a design: the creation of the design the
                           ;; productions used, not an event of the object
                           "design"       [:crm/E65_Creation nil]
                           (cond prior?    [:crm/E7_Activity nil]
                                 activity? [:crm/E7_Activity :crm/P12i_was_present_at]
                                 :else     [:crm/E5_Event :crm/P12i_was_present_at]))
              e  (mint kind [(str rid) n])
              ts (mint :crm/E52_Time-Span [(str rid) n])]
          (concat
           [(entity e kind)]
           (when via [(claim obj via (model/reference e) a)])
           (when prior?
             [{:kind :diagnostic
               :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field :lido/event :aspect :relation :value f
                                :message "an event that precedes the object (its commissioning, its planning): the object was not present at it, and no fact links them"})}])
           (when (= "design" (:kind f))
             (let [d     (mint :crm/E29_Design_or_Procedure [(str rid) n])
                   prods (keep (fn [[pn [pf]]] (when (= "production" (:kind pf)) pn)) events)]
               (concat [(entity d :crm/E29_Design_or_Procedure) (claim e :crm/P94_has_created (model/reference d) a)]
                       ;; LIDO links no event to another: that a production
                       ;; used this design is a guess, one per production
                       (for [pn prods]
                         (propose (mint :crm/E12_Production [(str rid) pn]) :crm/P33_used_specific_technique (model/reference d) a
                                  ;; below any promotion threshold: a guess,
                                  ;; however few the productions (I1 review)
                                  :rule.lido/design-used-by-production (/ 0.5 (count prods))))
                       ;; no fact links the design to the object: that is
                       ;; reported, with productions or not (I1 review)
                       [{:kind :diagnostic
                         :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field :lido/event :aspect :relation :value f
                                          :message (if (empty? prods)
                                                     "a design of no production: the design it created is not linked to the object"
                                                     "a design no production is said to have used: the design it created is linked to the object by no fact, each production's use of it only proposed")})}])))
           (when (:type f) (typed e :crm/P2_has_type :crm/E55_Type a {:uri (:type f) :label (:label f)}))
           (when (or (:date f) (:earliest f) (:latest f))
             (concat [(entity ts :crm/E52_Time-Span) (claim e :crm/P4_has_time-span (model/reference ts) a)]
                     (when (:date f) [(claim ts :crm/P82_at_some_time_within (:date f) a)])
                     (when (:earliest f) [(claim ts :crm/P82a_begin_of_the_begin (:earliest f) a)])
                     (when (:latest f) [(claim ts :crm/P82b_end_of_the_end (:latest f) a)])))
           ;; who did what in the event is the rules' (palomar.plugins.lido-rules);
           ;; the code reports only what they do not say:
           ;; that an unnamed hand related to an actor made the work
           (for [a (in :lido/actor)
                 :let [{:keys [name attribution qualifier]} (fields a)]
                 :when (and (#{"production" "design"} (:kind f)) (= "related" attribution))]
             {:kind :diagnostic
              :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field :lido/actor
                               :aspect :relation :value (fields a)
                               :message (str "made by an unnamed hand, \"" qualifier "\" " (pr-str name) ": who made it is not stated, only that it follows " name)})})
           ;; a material is what the object consists of only when its
           ;; production used it; a modification employed it; of any other
           ;; event, nothing is said of it
           (mapcat (fn [a] (let [f (fields a)]
                             (cond
                               (= "technique" (:role f))      (typed e :crm/P32_used_general_technique :crm/E55_Type a f)
                               (contains? mkeys n)            (typed obj :crm/P45_consists_of :crm/E57_Material a f)
                               (= "modification" (:kind f*))  (typed e :crm/P126_employed :crm/E57_Material a f)
                               :else [{:kind :diagnostic
                                       :value (dx/loss {:category :dropped :subject rid :edge :projection :source-field :lido/material :value f
                                                        :message (str "material " (pr-str (:label f)) " of a " (:kind f*)
                                                                      " event: neither the object's nor employed by a modification, not projected")})}])))
                   (in :lido/material))
           ;; the materials as displayed, of the production, are the object's;
           ;; any other event's are a note on that event
           (when-not (contains? mkeys n)
             (for [a (of :lido/materials) :when (= n (event-key a))] (claim e :crm/P3_has_note (:value a) a)))
           (for [a (of :lido/event-description) :when (= n (event-key a))] (claim e :crm/P3_has_note (:value a) a))
           (mapcat (fn [a] (typed e :crm/P7_took_place_at :crm/E53_Place a {:uri (:value a)}))
                   (filter #(= n (event-key %)) (of :lido/event-place-id))))))
      (sort-by (comp event-order key) events))
     (for [a (of :lido/materials) :when (production-event? events mkeys (event-key a))] (claim obj :crm/P3_has_note (:value a) a))
     (mapcat (fn [a] (let [{:keys [name uri]} (fields a)
                           g (mint :crm/E74_Group (or uri [(str rid) name]))]
                       [(entity g :crm/E74_Group uri)
                        (claim obj (if (:former (fields a)) :crm/P49_has_former_or_current_keeper :crm/P50_has_current_keeper) (model/reference g) a)
                        (claim g :crm/P190_has_symbolic_content name a)]))
             (of :lido/keeper))
     ;; only a human-made thing depicts (P62's domain is E24): what it
     ;; shows, a concept, a person or a place, is the rules' (K5, N7); its
     ;; point is read as given, and no reference system nor axis order with
     ;; it: no definition of the place is stated, and that is reported
     (concat
      ;; one IRI, one class: a person or a place whose IRI is a subject
      ;; concept of the record is that concept (N7 review)
      (let [concepts (set (keep #(:uri (fields %)) (of :lido/subject-concept)))]
        (for [p [:lido/subject-person :lido/subject-place] a (of p)
              :let [{:keys [name uri] :as f} (fields a)]
              :when (and made? (concepts uri))]
          {:kind :diagnostic
           :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field p :value f :fields [:name :uri]
                            :message (str (pr-str name) ", given as a " (if (= p :lido/subject-place) "place" "person")
                                          ", is named by " uri ", a subject concept of the record: one IRI is one class, it is that concept")})}))
      ;; an IRI that names no person and no place is not its node's (N7 review)
      (for [p [:lido/subject-person :lido/subject-place] a (of p)
            :let [{:keys [name uri other-ids] :as f} (fields a)]
            v (some-> other-ids (str/split #"; "))
            :let [what (not-an-entity v)]
            :when what]
        {:kind :diagnostic
         :value (dx/loss {:category :under-specified :subject rid :edge :projection :source-field p :value f :fields [:other-ids]
                          :message (str v ", an id of " (pr-str name) ", is " what ": no IRI of a "
                                        (if (= p :lido/subject-place) "place" "person") (if uri ", not its node's" ": its node is the record's"))})})
      (for [a (of :lido/subject-place) :let [{:keys [name coordinates] :as f} (fields a)] :when coordinates]
        {:kind :diagnostic
         :value (dx/loss {:category :dropped :subject rid :edge :projection :source-field :lido/subject-place :value f :fields [:coordinates]
                          :message (str "the coordinates " (pr-str coordinates) " of " (pr-str name)
                                        " are read with no reference system nor axis order: no P168_place_is_defined_by is stated")})})
      (when-not made?
        (concat (unsaid :lido/subject-concept "a subject of an object not said to be human-made: P62_depicts takes an E24, not projected")
                (unsaid :lido/subject-person "a person depicted by an object not said to be human-made: P62_depicts takes an E24, not projected")
                (unsaid :lido/subject-place "a place depicted by an object not said to be human-made: P62_depicts takes an E24, not projected"))))
     (mapcat (fn [a] (let [{:keys [url]} (fields a)
                           v (mint :crm/E36_Visual_Item url)]
                       [(entity v :crm/E36_Visual_Item url) (claim obj :crm/P138i_has_representation (model/reference v) a)]))
             (of :lido/resource))
     (mapcat #(typed obj :crm/P104_is_subject_to :crm/E30_Right % (fields %)) (of :lido/rights-work-type))
     ;; who did what in each event, and what a made object shows: rules and
     ;; vocabularies, data (palomar.plugins.lido-rules)
     (mapcat #(rules/apply-rule % record) lido-rules/compiled))))

(def rule
  "The compiled `:infer` projection of a museum object (ADR 0052)."
  (rules/compiled-rule {:id :rule.lido/project :phase :infer :runner (comp vec runner)}))

(defn project
  "`record` with its CIDOC CRM object view."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
