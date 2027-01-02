(ns palomar.plugins.lrmoo.description
  "What the record describes of its resource area by area (the statements of
   the floor, `palomar.plugins.statements`), in LRMoo and CIDOC CRM (ADR 0198).

     F2 Expression —P72_has_language→ E56 Language, its ISO 639-2 code
     F3 Manifestation —P67i_is_referred_to_by→ E33 Linguistic Object
                        —P190_has_symbolic_content→ \"2e édition revue\"
                        —P2_has_type→ E55 Type (an edition statement)
     F3 —R33_has_string→ \"Title : subtitle. Part\" (an appellation, as its title)
     F3 —P2_has_type→ E55 Type \"Image fixe\" (the designation of its medium)
     F3 —P67i→ E33 \"Rice records\", of the type Trade Mark (ADR 0241)
     E7 Activity (a performance) —P7_took_place_at→ E53 Place, —P4_has_time-span→
     E7 Activity (distributing) —P16_used_specific_object→ F3
     F32 Item Production Event —R27_materialized→ F3
     E22 Human-Made Object (a made thing) —P108i_was_produced_by→ E12 Production

   A statement is a text the cataloguer transcribed or wrote about the
   Manifestation, and is stated as that: P67i says no more than that the text
   refers to it. The pattern is Linked Art's for a statement about a resource
   and the CRM's for a text about anything.

   `places` is the one table of where each part of a statement is written, in
   the RDF view and in Linked Art, or why it is not. The rule here, the losses
   of both exports and the audit of both read it."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.asides :as asides]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.credits :as credits]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.statement-export :as statement-export]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.content :as content]
            [palomar.plugins.links :as links]
            [palomar.plugins.transforms :as tx]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]))

(def ^:private date-type
  "the code says how to read the two years, and the period they make is what is written")

(def places
  "Area -> part kind -> where the view writes it: `{:rdf place :linked-art
   place}`, a place nil when it is not written, with `:why`.
   `:title`, the full title, a string of the Manifestation; `:medium`, a type
   of it; `:language`, the language of the Expression, or the statement of it
   when the view states none (a performance, a made thing); `:language-of`, the
   statement of the language of another text (`language-types`); `:country`, the
   place of the one publication or production, or the statement of it when there is none; `:date`, its date
   when no field gives one (`statements/coded-period`), or the statement of it
   when the date transcribed is another; any other place, the statement of that
   type (`statement-types`)."
  (let [in   (fn [place & kinds] (into {} (map #(vector % {:rdf place :linked-art place})) kinds))
        lost (fn [why & kinds] (into {} (map #(vector % {:rdf nil :linked-art nil :why why})) kinds))]
    {:title       (merge (in :title :proper :other :parallel :further :other-author :remainder :part-number :part-name)
                         (in :medium :medium)
                         (in :responsibility :responsibility))
     :edition     (in :edition :edition :additional :parallel :responsibility)
     :material    (in :material :scale :projection :coordinates :resource-type :music-format)
     :numbering   (in :numbering :numbering :first :last)
     :publication (in :publication :place :address :agent :date
                      :manufacture-place :manufacture-address :manufacturer :manufacture-date)
     :physical    (in :physical :extent :details :dimensions :accompanying)
     :series      (in :series :title :parallel :other :responsibility :part-number :part-name :number :issn)
     :series-entry (in :series-entry :title :part-number :part-name :number :issn)
     :host        (in :host :title :number :issn)
     :variant     (in :variant :label :proper :qualifier :other :responsibility :part-number :part-name :date)
     :related     (in :related :title :other :imprint :date :number :reference :issn :isbn :url :holder)
     :classification (merge (in :classification :number :scheme)
                            (lost "the text of its statement is the class mark, and nothing in it would say what this is" :edition :caption))
     :language    (merge (in :language :text :sung)
                         (in :language-of :intermediate :original :summary :contents :title-page :title-proper :libretto
                             :accompanying :subtitles))
     :country     (in :country :iso-3166 :marc)
     :performance (in :performance :place :country :theatre :director :date)
     :coded-date  (merge (in :date :first :second) (lost date-type :type))}))

(def ^:private aat "http://vocab.getty.edu/aat/")

(def statement-types
  "Place -> the type of the statement written there: its label and, where the
   Getty AAT has the term and Linked Art uses it so, its IRI. The others are
   Palomar's own types, named and no more."
  {:edition        {:label "Edition Statement" :iri (str aat "300435435")}
   :physical       {:label "Physical Statement" :iri (str aat "300435452")}
   :production     {:label "Production Statement" :iri (str aat "300435436")}
   :responsibility {:label "Statement of Responsibility"}
   :material       {:label "Material Specific Statement"}
   :numbering      {:label "Numbering Statement"}
   :publication    {:label "Publication Statement"}
   ;; the imprint of a resource whose record does not say that it was published
   :imprint        {:label "Imprint Statement"}
   :distribution   {:label "Distribution Statement"}
   :manufacture    {:label "Manufacture Statement"}
   :copyright      {:label "Copyright Statement"}
   :series         {:label "Series Statement"}
   :series-entry   {:label "Series Entry"}
   :host           {:label "Host Publication Statement"}
   ;; where and when a performance was given, and which of its versions it was
   :performance    {:label "Performance Statement"}
   :version        {:label "Version Statement"}
   :classification {:label "Classification"}
   :trade-mark     {:label "Trade Mark"}
   ;; who did something to one copy of it, and the number of one of its parts
   :provenance     {:label "Provenance Statement" :iri (str aat "300435438")}
   :part-number    {:label "Number of a Part"}
   :wrong-number   {:label "Canceled or Invalid Number"}
   ;; of a work the view does not state
   :uniform-title  {:label "Uniform Title"}
   ;; the language of what has no Expression
   :language-of    {:label "Language Statement" :iri (str aat "300435433")}
   ;; where a digital copy of it, or the resource itself, is found
   :location       {:label "Electronic Location"}
   ;; what Linked Art says as a text where it has no event to hang it on
   :country-of     {:label "Country of Publication or Production"}
   :date-of        {:label "Date of Publication or Production"}
   :life-dates     {:label "Life Dates Statement"}})

(def language-types
  "Part kind of a language area -> the label of the type of the statement of
   the language of that text, which is not the resource's own."
  {:intermediate "Language of the Intermediate Translation" :original "Language of the Original" :summary "Language of the Summary"
   :contents "Language of the Table of Contents" :title-page "Language of the Title Page" :title-proper "Language of the Title Proper"
   :libretto "Language of the Libretto" :accompanying "Language of the Accompanying Material" :subtitles "Language of the Subtitles"})

(defn- type-of
  "The entry of `statement-types` for `place`; for `[area event]`, a variant
   title, a related resource or a class mark of a scheme, one named after what it
   is; for `[:language kind]`, the language of another text, one named after that
   text."
  [place]
  (if (vector? place)
    (let [[area event] place] {:label (if (= :language area) (language-types event) (statements/event-label area event))})
    (statement-types place)))

(defn- place-name [place] (if (vector? place) (str/join "-" (map name place)) (name place)))

(defn statement-type
  "The E55 Type entity a statement of `place` has."
  [place]
  (let [{:keys [label iri]} (type-of place)
        k ["statement" (place-name place)]]
    {:id (model/mint-entity-id :crm/E55_Type (or iri k)) :kind :crm/E55_Type :key (or iri k) :iri iri :label label}))

(defn distributing
  "The type of the activity of who distributes a Manifestation (Getty AAT)."
  []
  (let [iri (str aat "300137595")]
    {:id (model/mint-entity-id :crm/E55_Type iri) :kind :crm/E55_Type :key iri :iri iri :label "Distributing"}))

(def no-language
  "The codes that name no one language: no linguistic content, several, not
   determined, not coded."
  #{"zxx" "mul" "und" "mis"})

(defn language
  "The E56 Language entity of ISO 639-2 code `code`, nil when the code names
   none. Its IRI is the Library of Congress's, the registration authority's,
   for a code in its list, and none for another (a withdrawn code, one of the
   range for local use): that one is Palomar's node, which its code
   identifies."
  [code]
  (when-not (no-language code)
    (let [iri (when (statements/one-language? code) (str "http://id.loc.gov/vocabulary/iso639-2/" code))
          k   (or iri ["iso639-2" code])]
      {:id (model/mint-entity-id :crm/E56_Language k) :kind :crm/E56_Language :key k :iri iri :identifiers [code]})))

(defn- unmarked
  "`t` without the ISBD mark a MARC 21 subfield ends with, before the next. The
   `+` of an accompanying item is `statements/compose`'s to read: a title may end
   with one (`Dokeo +`)."
  [t]
  (some-> t (str/replace #"(?<!\s)\s+[/:;=,]\s*$" "")))

(defn- stated-event
  "The key of `statement-types` a publication statement `s` has: the event it
   states (`statement-export/nature`), which is a production for the imprint of
   an unpublished resource, and `:imprint` for one that may be of several."
  [s]
  (case (statement-export/nature s)
    nil          :publication
    :creation    :production
    :unspecified :imprint
    (:event s)))

(defn statements-of
  "The statements floor statement `s` makes of a resource of class `cls`, by the table: `[{:place :part
   :text} ..]`, `:place` a key of `statement-types`, `:part` the places of the
   table its text composes. A title area makes the statement of
   responsibility only."
  [cls {:keys [area] :as s}]
  (for [place (distinct (keep :rdf (vals (places area))))
        :when (or (contains? (dissoc statement-types :language-of) place) (#{:variant :related} place))
        :let [kinds (into #{} (keep (fn [[k p]] (when (= place (:rdf p)) k))) (places area))
              ;; a scheme the type of the statement names
              kinds (cond-> kinds (and (= :classification area) (:event s)) (disj :scheme))
              t     (unmarked (statements/compose s kinds))]
        :when t]
    {:place (cond (and (= :edition place) (= :crm/E7_Activity cls))                          :version
                  ;; a made thing was made, whoever's place and date its record gives
                  (and (= :publication place) (= :crm/E22_Human-Made_Object cls) (= :publication (stated-event s))) :production
                  (= :publication place)                                                     (stated-event s)
                  (and (#{:variant :related :classification} place) (:event s)) [place (:event s)]
                  :else                                                                      place)
     :part place :text t}))

(defn full-title
  "The title of title statement `s` with all that follows it (another title
   of the same resource, its complement, the part's number and title), as one
   string, without a mark of punctuation left at its end, in square brackets
   when the cataloguer made it; nil when it has no title proper."
  [s]
  (let [kinds (into #{} (keep (fn [[k p]] (when (= :title (:rdf p)) k))) (places :title))]
    (when (seq (statements/texts s :proper))
      (cond-> (unmarked (statements/compose s kinds)) (statements/supplied? s) statements/bracketed))))

(defn- claims
  "The production makers of `record` for a rule: `{:entity :claim}`."
  [record rule]
  (let [prov (fn [ev] (model/provenance (cond-> {:pass :infer :rule rule :derivation [(:id record)]} (seq ev) (assoc :evidence (vec ev)))))]
    {:entity (fn [{:keys [id kind key iri identifiers]}]
               {:kind :entity :value (model/entity (cond-> {:id id :kind kind :key key :provenance (prov nil)}
                                                     iri (assoc :iri iri) (seq identifiers) (assoc :identifiers identifiers)))})
     :claim  (fn [s p v ev & [status]]
               {:kind :assertion :value (model/assertion {:subject s :predicate p :value v :status (or status :asserted)
                                                          :provenance (model/provenance (prov ev))})})}))

(defn makers
  "The production makers of the rule `rule` over `record`: `:entity`, an
   entity from its map; `:claim`, a claim `[s p v evidence status?]`; `:typed`,
   the claims that give node `id` the E55 Type `t`; and `:text`, those that
   state a text of type `t` referring to node `id` by `key`."
  [record rule]
  (let [{:keys [entity claim] :as m} (claims record rule)
        typed (fn [id {:keys [label] :as t} ev & [status]]
                (cond-> [(entity t) (claim id :crm/P2_has_type (model/reference (:id t)) ev status)]
                  label (conj (claim (:id t) :crm/P190_has_symbolic_content label nil))))]
    (assoc m :typed typed
           :text (fn [id key t s ev]
                   (let [n (model/mint-entity-id :crm/E33_Linguistic_Object key)]
                     (into [(entity {:id n :kind :crm/E33_Linguistic_Object :key key})
                            (claim id :crm/P67i_is_referred_to_by (model/reference n) ev)
                            (claim n :crm/P190_has_symbolic_content s ev)]
                           (typed n t ev)))))))

(defn- evidence
  "Statement fragment -> the evidence it was read by."
  [record]
  (into {} (for [a (:assertions record)
                 :when (and (= :canon/statement (:predicate a)) (model/reference-value? (:value a)))]
             [(get-in a [:value :value/target]) (model/evidence-of a)])))

(defn- event-parts
  "The place, agents and dates a publication statement gives the event of
   `kinds` (its place, agent and date kinds): `{:places :agents :dates}`,
   without the formulas that name none, an agent by its name alone
   (`events/agent-name`)."
  [s [place agent date]]
  (let [named (fn [k read] (distinct (for [t (statements/texts s k) :let [c (read t)]
                                           :when (and c (not-empty (text/norm c)) (not (events/unnamed? c)))] c)))]
    {:places (named place events/place-name)
     :agents (named agent events/agent-name)
     :dates  (distinct (remove events/undated? (statements/texts s date)))}))

(defn- other-events
  "The events a publication statement `s` states that create no Manifestation:
   its distribution, and the manufacture of its copies, `[kind parts]`: each by
   the field's own event, or by what a name or a date of it says
   (`events/part-events`)."
  [{:keys [event parts] :as s}]
  (let [said (map vector parts (events/part-events parts event))
        of   (fn [k kinds] (event-parts (assoc s :parts (for [[p e] said :when (= k (or e event))] p)) kinds))]
    (filter #(some seq (vals (second %)))
            [[:distribution (of :distribution [:place :agent :date])]
             [:manufacture (merge-with (comp distinct concat)
                                       (of :manufacture [:place :agent :date])
                                       (event-parts s [:manufacture-place :manufacturer :manufacture-date]))]])))

(defn- making
  "The production a publication statement `s` of a made thing states, `[[:production
   parts]]`: a thing was made, and its imprint says where, when and by whom; what it
   says of its distribution or its copyright is none of that."
  [{:keys [parts] :as s}]
  (let [p (event-parts (assoc s :parts (remove #(#{:distribution :copyright :manufacture} (statement-export/nature s %)) parts)) [:place :agent :date])]
    (when (some seq (vals p)) [[:production p]])))

(defn- event-claims
  "The claims of event `kind` of statement `s` about `manif`, a Manifestation or,
   of a `:production`, a made thing."
  [{:keys [entity claim typed]} manif s ev [kind {:keys [places agents dates]}]]
  (let [cls  (case kind :distribution :crm/E7_Activity :production :crm/E12_Production :lrmoo/F32_Item_Production_Event)
        key  [manif kind (:fragment s)]
        id   (model/mint-entity-id cls key)
        node (fn [k link n]
               (let [nkey [manif (text/norm n)] nid (model/mint-entity-id k nkey)]
                 [(entity {:id nid :kind k :key nkey}) (claim id link (model/reference nid) ev)
                  (claim nid :crm/P190_has_symbolic_content n ev)]))]
    (concat
     [(entity {:id id :kind cls :key key})
      (if (= :production kind)
        (claim manif :crm/P108i_was_produced_by (model/reference id) ev)
        (claim id (if (= :distribution kind) :crm/P16_used_specific_object :lrmoo/R27_materialized) (model/reference manif) ev))]
     (when (= :distribution kind) (typed id (distributing) ev))
     (when (seq dates)
       (let [tkey [id (vec dates)] t (model/mint-entity-id :crm/E52_Time-Span tkey)]
         (into [(entity {:id t :kind :crm/E52_Time-Span :key tkey}) (claim id :crm/P4_has_time-span (model/reference t) ev)]
               (for [d dates] (claim t :crm/P82_at_some_time_within d ev)))))
     (mapcat #(node :crm/E53_Place :crm/P7_took_place_at %) places)
     (mapcat #(node :crm/E39_Actor :crm/P14_carried_out_by %) agents))))

(defn event-of
  "The record's one F30 (its publication or production), or nil when it has
   none or several."
  [record]
  (let [es (view/entities-of record :lrmoo/F30_Manifestation_Creation)]
    (when (= 1 (count es)) (:id (first es)))))

(defn- event-dates
  "The dates the time-spans of event `e` of `record` give."
  [record e]
  (let [objects (fn [s p] (for [a (:assertions record) :when (and (= s (:subject a)) (= p (:predicate a)))] (:value a)))]
    (filter string? (mapcat #(objects (:value/target %) :crm/P82_at_some_time_within) (objects e :crm/P4_has_time-span)))))

(defn- medium-type [m]
  (let [k ["medium" m]] {:id (model/mint-entity-id :crm/E55_Type k) :kind :crm/E55_Type :key k :label m}))

(defn country?
  "Whether `code`, of code list `list` (a kind of the country area), names one
   country, by the list's own names (`code-names/country`): a code ISO 3166-1 assigns, not one a catalogue uses for an unknown
   or a former one (XX, ZZ, OO); a MARC code but those of no place, an unknown
   one and several."
  [list code]
  (some? (code-names/country (cond-> code (= :iso-3166 list) text/upper) :en)))

(defn- country-node [manif code]
  (let [k [manif "country" code]] {:id (model/mint-entity-id :crm/E53_Place k) :kind :crm/E53_Place :key k :identifiers [code]}))

(defn- titles
  "The strings `record` gives node `id`, as they are compared."
  [record id]
  (into #{} (keep #(when (and (= id (:subject %)) (= :lrmoo/R33_has_string (:predicate %))) (cov/twin-text (:value %))))
        (:assertions record)))

(defn- day-of-performance
  "The dates of the performance `record` describes: the ones its field gives, or
   the year it codes, when it gives none (`events/coded-date`)."
  [record]
  (or (seq (remove events/undated? (mapcat #(statements/texts % :date) (statements/of-area record :performance))))
      (take 1 (keep #(:text (events/coded-date record %)) (statements/of-area record :coded-date)))))

(defn- dated-by-code?
  "Whether the coded date statement `s` of a `record` of class `cls` with no event
   of publication dates it: its field gives none, and the year is stated of it, a
   made thing in a statement, a performance in its time-span."
  [record cls s]
  (let [d (:text (events/coded-date record s))]
    (boolean (and d (case cls
                      :crm/E7_Activity (= [d] (day-of-performance record))
                      :crm/E22_Human-Made_Object (empty? (remove events/undated? (mapcat #(statements/texts % :date :manufacture-date) (statements/of-area record :publication))))
                      false)))))

(defn- performance-claims
  "The places and the time-span of the performance of node `id`: the town and the
   theatre, each where it took place."
  [record {:keys [entity claim]} id ev {:keys [area] :as s}]
  (concat
   (when (= :performance area)
     (for [n (distinct (concat (keep events/place-name (statements/texts s :place)) (keep events/agent-name (statements/texts s :theatre)))) :when (and (not-empty (text/norm n)) (not (events/unnamed? n)))
           :let [k [id (text/norm n)] p (model/mint-entity-id :crm/E53_Place k)]
           c [(entity {:id p :kind :crm/E53_Place :key k}) (claim id :crm/P7_took_place_at (model/reference p) ev)
              (claim p :crm/P190_has_symbolic_content n ev)]]
       c))
   (let [ds (day-of-performance record)]
     (when (or (and (= :performance area) (some (set ds) (statements/texts s :date)))
               (and (= :coded-date area) (dated-by-code? record :crm/E7_Activity s)))
       (let [k [id (vec ds)] t (model/mint-entity-id :crm/E52_Time-Span k)]
         (into [(entity {:id t :kind :crm/E52_Time-Span :key k}) (claim id :crm/P4_has_time-span (model/reference t) ev)]
               (for [d ds] (claim t :crm/P82_at_some_time_within d ev))))))))

(defn- dated-by-event?
  "Whether the coded date statement `s` of a `record` of class `cls` dates the
   performance, or the one publication or production `e`, whose field gives no
   date."
  [record cls e s]
  (or (and (not= :crm/E22_Human-Made_Object cls) (dated-by-code? record cls s))
      (boolean (and e (:text (events/coded-date record s)) (empty? (event-dates record e))))))

(defn- coded-claims
  "What a code of the record says of its resource, of node `id`, that no node of its own
   holds, a statement each: the country it was published or made in, when no one publication or production
   `e` took place there; the period, when it dates none; the language, when the resource has no Expression
   `expr`; the language of another text. A reader has each by its name."
  [record {:keys [text]} {id :id cls :kind} expr e ev {:keys [area fragment parts] :as s}]
  (case area
    :country    (when-not e
                  (for [{c :text k :kind} parts :when (country? k c) p (text id [id "country" fragment c] (statement-type :country-of) (code-names/country c (code-names/catalogue-language record)) ev)] p))
    :coded-date (when-let [t (when-not (dated-by-event? record cls e s) (statements/coded-apart record s))]
                  (text id [id "date" fragment] (statement-type :date-of) t ev))
    :language   (for [[k cs] (group-by :kind parts) c (distinct (map :text cs))
                      :let [place (if (#{:text :sung} k) (when-not expr :language-of) [:language k])
                            named (when-not (no-language c) (code-names/language c (code-names/catalogue-language record)))]
                      :when (and place named)
                      p (text id [id (place-name place) fragment c] (statement-type place) named ev)]
                  p)
    nil))

(defn- statement-claims
  "The claims of statement `s`, read by evidence `ev`, about the resource `manif`,
   of class `cls`, a Manifestation with its Expression `expr`, a performance or a
   made thing. Its full title is stated when it is not the title the resource
   has."
  [record {:keys [claim typed entity] :as mk} {manif :id cls :kind :as resource} expr ev {:keys [area fragment parts] :as s}]
  (concat
   (when (= :crm/E7_Activity cls) (performance-claims record mk manif ev s))
   (coded-claims record mk resource expr (event-of record) ev s)
   (for [{:keys [place text]} (statements-of cls s)
         p ((:text mk) manif [manif (place-name place) fragment] (statement-type place) text ev)]
     p)
   (case area
     :title       (concat (when-let [t (full-title s)]
                            (when-not (contains? (titles record manif) (cov/twin-text t)) [(claim manif :lrmoo/R33_has_string t ev)]))
                          (mapcat #(typed manif (medium-type %) ev) (distinct (map statement-export/unmarked (statements/texts s :medium)))))
     :language    (when expr
                    (for [c (distinct (statements/texts s :text :sung)) :let [l (language c)] :when l
                          p [(entity l) (claim expr :crm/P72_has_language (model/reference (:id l)) ev)]]
                      p))
     :country     (when-let [e (event-of record)]
                    (for [{c :text k :kind} parts :when (country? k c) :let [n (country-node manif c)]
                          p [(entity n) (claim e :crm/P7_took_place_at (model/reference (:id n)) ev)]]
                      p))
     ;; a copy is produced of a Manifestation
     :publication (mapcat #(event-claims mk manif s ev %)
                          (concat (when (= :crm/E22_Human-Made_Object cls) (making s))
                                  (remove #(and (= :manufacture (first %)) (not= :lrmoo/F3_Manifestation cls)) (other-events s))))
     ;; the one publication or production has the coded date when none of its
     ;; fields gives it one
     :coded-date  (let [e (event-of record) {d :text} (events/coded-date record s)]
                    (when (and e d (empty? (event-dates record e)))
                      (let [k [e [d]] t (model/mint-entity-id :crm/E52_Time-Span k)]
                        [(entity {:id t :kind :crm/E52_Time-Span :key k})
                         (claim e :crm/P4_has_time-span (model/reference t) ev)
                         (claim t :crm/P82_at_some_time_within d ev)])))
     nil)))

(defn- graph-asides
  "What `record` says of its resource in words (`palomar.plugins.asides`), but a uniform
   title that the work or the text it names is stated to have: one only proposed is not
   in the view (`lrmoo.export/triples`)."
  [record]
  (let [named (into #{} (keep #(when (and (= :lrmoo/R33_has_string (:predicate %)) (model/asserted? %)) (:value %))) (:assertions record))]
    (remove #(and (= :uniform-title (:kind %)) (named (:text %))) (asides/occurrences record :graph))))

(defn- aside-claims
  "The claims of what `record` says of its resource `manif` in words
   (`palomar.plugins.asides`), a text about it each: a trade mark or a label, of the type
   Trade Mark; the agent of a copy; the number of a part, or a wrong one; a uniform title."
  [record mk manif]
  (mapcat (fn [{:keys [kind text fragment evidence]}]
            (let [place (if (= :label kind) :trade-mark kind)]
              ((:text mk) manif (cond-> [manif (name place) fragment] (#{:part-number :wrong-number} kind) (conj text)) (statement-type place) text evidence)))
          (graph-asides record)))

(defn- content-claims
  "The claims of the contents the record codes, as types of `manif`, when no
   designation of its medium says what it is."
  [record {:keys [typed]} manif]
  (when (every? #(empty? (statements/texts % :medium)) (statements/of-area record :title))
    (mapcat #(typed manif (medium-type %) nil) (content/type-names record))))

(defn- link-claims
  "The claims of the addresses `record` gives for its resource
   (`palomar.plugins.links`): a text about `manif` each."
  [record mk manif]
  (for [a (links/addresses record)
        p ((:text mk) manif [manif "location" (:value a)] (statement-type :location) (:value a) (model/evidence-of a))]
    p))

(defn- runner
  "The claims of `record`'s statements, when it describes exactly one resource
   (`view/described`)."
  [record]
  (let [ms (view/described record)]
    (if (= 1 (count ms))
      (let [manif (:id (first ms))
            exprs (view/expression-of record manif)
            ev    (evidence record)
            mk    (makers record :rule.description/describe)]
        (vec (concat (mapcat #(statement-claims record mk (first ms) (when (= 1 (count exprs)) (first exprs)) (ev (:fragment %)) %)
                             (statements/occurrences record))
                     (aside-claims record mk manif)
                     (content-claims record mk manif)
                     (link-claims record mk manif))))
      [])))

(def rule
  "The compiled `:infer` rule that states the description (ADR 0198)."
  (rules/compiled-rule {:id :rule.description/describe :phase :infer :runner runner}))

(defn add-description
  "`record`, projected, with what its statements describe (see the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))

;; --- what is written, for the losses -----------------------------------------

(defn- written-part?
  "Whether `view` (`:rdf` or `:linked-art`) writes part `p` of statement `s`
   of `record`: the table gives it a place, and the record a node to hang it
   on. A language must be one; a coded year, one of a period the event is dated
   by (`dates`), or that is stated beside it (`statements/coded-apart`)."
  [record view dates {:keys [area] :as s} {:keys [kind text]}]
  (let [place (get-in places [area kind view])
        [{cls :kind} & more] (view/described record)]
    (and (some? place) (some? cls) (empty? more)
         (boolean
          (case place
           ;; of what has no Expression, a text says it, by its name
            :language    (and (not (no-language text)) (or (seq (view/expressions record)) (some? (code-names/language text :fr))))
            :language-of (and (not (no-language text)) (some? (code-names/language text :fr)))
            :country  (country? kind text)
            :title    (some? (full-title s))
            :date     (and (or (contains? dates (:text (events/coded-date record s))) (dated-by-code? record cls s) (statements/coded-apart record s))
                           (contains? (statements/period-years record s) kind))
            true)))))

(defn- why [record {:keys [area] :as s} {:keys [kind text]} place]
  (or (get-in places [area kind :why])
      (case place
        :language    (cond (no-language text)                            (str (pr-str text) " names no language")
                           (nil? (code-names/language text :fr)) (str (pr-str text) " is the code of no language the list names"))
        :language-of (when (or (no-language text) (nil? (code-names/language text :fr))) (str (pr-str text) " is the code of no language the list names"))
        :country  (when-not (country? kind text) (str (pr-str text) " names no country"))
        :title    "its field gives no title proper"
        :date     (cond (and (:why (statements/coded-period s)) (empty? (statements/period-years record s))) (:why (statements/coded-period s))
                        (not (contains? (statements/period-years record s) kind)) "its type of date gives it no part in the period"
                        :else "the date the record transcribes is written instead")
        "the record has no single Manifestation to say it of")))

(defn parts
  "Every part of `record`'s statements, as `view` writes it: `{:statement
   :part :written? :why}`, in order. `accept?`, when given, further limits
   what a view writes, by place, and says why it does not:
   `(accept? place) -> nil | why`."
  ([record view] (parts record view (constantly nil)))
  ([record view accept?]
   (let [event  (event-of record)
         dates  (set (when event (event-dates record event)))]
     (for [s (statements/occurrences record) p (:parts s)
           :let [place (get-in places [(:area s) (:kind p) view])
                 no    (when place (accept? place))
                 w?    (and (nil? no) (written-part? record view dates s p))]]
       (cond-> {:statement s :part p :written? w?}
         (not w?) (assoc :why (or no (why record s p place))))))))

(defn source-key
  "The source subfield assertion `a` states, as `[field-fragment code]`, or
   nil when it is no subfield's."
  [a]
  (when-let [[_ code] (some->> (:predicate a) name (re-matches #"f\d{3}_(.)"))]
    (when-let [f (some :fragment (model/evidence-of a))] [f code])))

(defn told
  "The facts of `record` the views say in words (`palomar.plugins.asides`)."
  [record]
  (into #{} (mapcat :facts) (when (= 1 (count (view/described record))) (graph-asides record))))

(defn without-told
  "`losses` of `record` without those of the facts the views say in words (`told`)."
  [losses record]
  (credits/without-told losses (told record)))

(defn written?
  "A predicate on `record`'s facts: true for a statement, a part of one or
   the native subfield it was read from, that `view` writes (`parts`), and for
   a fact of what it says in words (`told`)."
  [record view & [accept?]]
  (let [urls  (into #{} (map :value) (when (and (= :rdf view) (= 1 (count (view/described record)))) (links/addresses record)))
        ps    (parts record view (or accept? (constantly nil)))
        done  (into #{} (map (fn [{{:keys [fragment]} :statement p :part}] [fragment (:order p)])) (filter :written? ps))
        whole (into #{} (comp (filter #(every? :written? (val %))) (map key)) (group-by (comp :fragment :statement) ps))
        srcs  (evidence record)
        kinds (into #{} (for [{{:keys [fragment]} :statement {:keys [kind text]} :part w :written?} ps :when w
                              e (srcs fragment)] [(:fragment e) kind text]))
        tags  (into {} (map (juxt :id (comp :tag :locator))) (:fragments record))
        told  (told record)]
    (fn [{:keys [subject predicate value] :as a}]
      (boolean
       (or
        (contains? told (ledger/fact a))
        (case predicate
          :canon/statement (whole (:value/target value))
          (:canon/statement-area :canon/statement-event) (whole subject)
          :canon/digital-object (urls value)
          :canon/statement-part (done [subject (get-in value [:value/fields :order])])
          (when (string? value)
            (when-let [[f code] (source-key a)]
              (when-let [k (statements/kind-of (keyword (namespace predicate)) (tags f) code)]
                 ;; a language field holds codes, several of them run together
                 ;; or not; any other value is read by no statement
                (let [vs (if (= "041" (tags f)) (when (re-matches #"\s*(?:[a-z]{3})+\s*" value) (re-seq #"[a-z]{3}" value)) [(tx/strip-space value)])]
                  (and (seq vs) (every? #(kinds [f k %]) vs))))))))))))

(defn identity-losses
  "What `record` transcribes of an imprint or a performance and identifies no place or
   nobody by, a loss each, of the subfield it was read from: it is written in its
   statement, and no node is made of it, since it is no plain name
   (`events/unidentified`, ADR 0295)."
  [record]
  (let [tags (into {} (map (juxt :id (comp :tag :locator))) (:fragments record))]
    (distinct
     (for [{:keys [subject predicate value] :as a} (:assertions record)
           :when (and (string? value) (not (model/out-of-force? a)) (#{"marc21" "unimarc" "intermarc"} (namespace predicate)))
           :let [[f code] (source-key a)
                 kind (when f (statements/kind-of (keyword (namespace predicate)) (tags f) code))
                 why  (when kind (events/unidentified kind value))]
           :when why]
       (dx/loss {:category :under-specified :subject subject :edge :export :source-field predicate
                 :aspect :relation :cause :unimplemented :value value :message why})))))
