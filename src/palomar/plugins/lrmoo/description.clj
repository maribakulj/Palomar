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
     E7 Activity (distributing) —P16_used_specific_object→ F3
     F32 Item Production Event —R27_materialized→ F3

   A statement is a text the cataloguer transcribed or wrote about the
   Manifestation, and is stated as that: P67i says no more than that the text
   refers to it. The pattern is Linked Art's for a statement about a resource
   and the CRM's for a text about anything.

   `places` is the one table of where each part of a statement is written, in
   the RDF view and in Linked Art, or why it is not. The rule here, the losses
   of both exports and the audit of both read it."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.model :as model]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.statement-export :as statement-export]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.trade-marks :as trade-marks]
            [palomar.plugins.transforms :as tx]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]))

(def ^:private other-expression
  "it is the language of another text than the resource's own, and the view states no Expression but the record's")

(def ^:private date-type
  "the code says how to read the two years, and the period they make is what is written")

(def ^:private performance
  "a performance is no edition, and the view states none of it")

(def places
  "Area -> part kind -> where the view writes it: `{:rdf place :linked-art
   place}`, a place nil when it is not written, with `:why`.
   `:title`, the full title, a string of the Manifestation; `:medium`, a type
   of it; `:language`, the language of the Expression; `:country`, the place
   of the one publication or production; `:date`, its date when no field gives
   one (`statements/coded-period`); any other place, the statement of that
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
     :language    (merge (in :language :text :sung)
                         (lost other-expression :intermediate :original :summary :contents :title-page :title-proper :libretto
                               :accompanying :subtitles))
     :country     (in :country :iso-3166 :marc)
     :performance (lost performance :place :country :theatre :director :date)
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
   :trade-mark     {:label "Trade Mark"}
   ;; what Linked Art says as a text where it has no event to hang it on
   :country-of     {:label "Country of Publication or Production"}
   :date-of        {:label "Date of Publication or Production"}
   :life-dates     {:label "Life Dates Statement"}})

(defn statement-type
  "The E55 Type entity a statement of `place` has."
  [place]
  (let [{:keys [label iri]} (statement-types place)
        k ["statement" (name place)]]
    {:id (model/mint-entity-id :crm/E55_Type (or iri k)) :kind :crm/E55_Type :key (or iri k) :iri iri :label label}))

(defn distributing
  "The type of the activity of who distributes a Manifestation (Getty AAT)."
  []
  (let [iri (str aat "300137595")]
    {:id (model/mint-entity-id :crm/E55_Type iri) :kind :crm/E55_Type :key iri :iri iri :label "Distributing"}))

(def ^:private language-codes
  "The codes of ISO 639-2/B (`vocab/iso639-2b.edn`)."
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/iso639-2b.edn")))))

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
    (let [iri (when (@language-codes code) (str "http://id.loc.gov/vocabulary/iso639-2/" code))
          k   (or iri ["iso639-2" code])]
      {:id (model/mint-entity-id :crm/E56_Language k) :kind :crm/E56_Language :key k :iri iri :identifiers [code]})))

(defn- unmarked
  "`t` without the ISBD mark a MARC 21 subfield ends with, before the next."
  [t]
  (some-> t (str/replace #"(?<!\s)\s+[/:;=,+]\s*$" "")))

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
  "The statements floor statement `s` makes, by the table: `[{:place :part
   :text} ..]`, `:place` a key of `statement-types`, `:part` the places of the
   table its text composes. A title area makes the statement of
   responsibility only."
  [{:keys [area] :as s}]
  (for [place (distinct (keep :rdf (vals (places area))))
        :when (contains? statement-types place)
        :let [kinds (into #{} (keep (fn [[k p]] (when (= place (:rdf p)) k))) (places area))
              t     (unmarked (statements/compose s kinds))]
        :when t]
    {:place (if (= :publication place) (stated-event s) place) :part place :text t}))

(defn full-title
  "The title of title statement `s` with all that follows it (another title
   of the same resource, its complement, the part's number and title), as one
   string, without a mark of punctuation left at its end; nil when it has no
   title proper."
  [s]
  (let [kinds (into #{} (keep (fn [[k p]] (when (= :title (:rdf p)) k))) (places :title))]
    (when (seq (statements/texts s :proper))
      (unmarked (statements/compose s kinds)))))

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
    {:places (named place events/clean)
     :agents (named agent events/agent-name)
     :dates  (distinct (remove events/undated? (statements/texts s date)))}))

(defn- other-events
  "The events a publication statement `s` states that create no Manifestation:
   its distribution, and the manufacture of its copies, `[kind parts]`: each by
   the field's own event, or by what a name or a date of it says
   (`events/part-events`)."
  [{:keys [event parts] :as s}]
  (let [said (map vector parts (events/part-events parts))
        of   (fn [k kinds] (event-parts (assoc s :parts (for [[p e] said :when (= k (or e event))] p)) kinds))]
    (filter #(some seq (vals (second %)))
            [[:distribution (of :distribution [:place :agent :date])]
             [:manufacture (merge-with (comp distinct concat)
                                       (of :manufacture [:place :agent :date])
                                       (event-parts s [:manufacture-place :manufacturer :manufacture-date]))]])))

(defn- event-claims
  "The claims of event `kind` of statement `s` about Manifestation `manif`."
  [{:keys [entity claim typed]} manif s ev [kind {:keys [places agents dates]}]]
  (let [cls  (if (= :distribution kind) :crm/E7_Activity :lrmoo/F32_Item_Production_Event)
        key  [manif kind (:fragment s)]
        id   (model/mint-entity-id cls key)
        node (fn [k link n]
               (let [nkey [manif (text/norm n)] nid (model/mint-entity-id k nkey)]
                 [(entity {:id nid :kind k :key nkey}) (claim id link (model/reference nid) ev)
                  (claim nid :crm/P190_has_symbolic_content n ev)]))]
    (concat
     [(entity {:id id :kind cls :key key})
      (claim id (if (= :distribution kind) :crm/P16_used_specific_object :lrmoo/R27_materialized) (model/reference manif) ev)]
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

(def ^:private iso-countries (set (java.util.Locale/getISOCountries)))

(defn country?
  "Whether `code`, of code list `list` (a kind of the country area), names one
   country: a code ISO 3166-1 assigns, not one a catalogue uses for an unknown
   or a former one (XX, ZZ, OO); a MARC code but those of no place, an unknown
   one and several."
  [list code]
  (if (= :iso-3166 list)
    (contains? iso-countries (.toUpperCase ^String code java.util.Locale/ROOT))
    (not (or (#{"xx" "xxx" "vp"} (str/trim code)) (re-find #"[|#]" code)))))

(defn- country-node [manif code]
  (let [k [manif "country" code]] {:id (model/mint-entity-id :crm/E53_Place k) :kind :crm/E53_Place :key k :identifiers [code]}))

(defn- titles
  "The strings `record` gives node `id`, as they are compared."
  [record id]
  (into #{} (keep #(when (and (= id (:subject %)) (= :lrmoo/R33_has_string (:predicate %))) (cov/twin-text (:value %))))
        (:assertions record)))

(defn- statement-claims
  "The claims of statement `s`, read by evidence `ev`, about Manifestation
   `manif` and its Expression `expr`. Its full title is stated when it is not
   the title the Manifestation has."
  [record {:keys [claim typed entity] :as mk} manif expr ev {:keys [area fragment parts] :as s}]
  (concat
   (for [{:keys [place text]} (statements-of s)
         p ((:text mk) manif [manif (name place) fragment] (statement-type place) text ev)]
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
     :publication (mapcat #(event-claims mk manif s ev %) (other-events s))
     ;; the one publication or production has the coded date when none of its
     ;; fields gives it one
     :coded-date  (let [e (event-of record) {d :text} (events/coded-date record s)]
                    (when (and e d (empty? (event-dates record e)))
                      (let [k [e [d]] t (model/mint-entity-id :crm/E52_Time-Span k)]
                        [(entity {:id t :kind :crm/E52_Time-Span :key k})
                         (claim e :crm/P4_has_time-span (model/reference t) ev)
                         (claim t :crm/P82_at_some_time_within d ev)])))
     nil)))

(defn- mark-claims
  "The claims of the trade marks `record` names: a text about Manifestation
   `manif` each, of the type Trade Mark (`palomar.plugins.trade-marks`)."
  [record mk manif]
  (mapcat (fn [{:keys [text fragment evidence]}] ((:text mk) manif [manif "trade-mark" fragment] (statement-type :trade-mark) text evidence))
          (trade-marks/occurrences record)))

(defn- runner
  "The claims of `record`'s statements, when it has exactly one Manifestation."
  [record]
  (let [ms (view/manifestations record)]
    (if (= 1 (count ms))
      (let [manif (:id (first ms))
            exprs (view/expression-of record manif)
            ev    (evidence record)
            mk    (makers record :rule.description/describe)]
        (vec (concat (mapcat #(statement-claims record mk manif (when (= 1 (count exprs)) (first exprs)) (ev (:fragment %)) %)
                             (statements/occurrences record))
                     (mark-claims record mk manif))))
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
   by (`dates`)."
  [record view expr? event? dates {:keys [area] :as s} {:keys [kind text]}]
  (let [place (get-in places [area kind view])]
    (and (some? place)
         (= 1 (count (view/manifestations record)))
         (case place
           :language (and expr? (not (no-language text)))
           :country  (and event? (country? kind text))
           :title    (some? (full-title s))
           :date     (and (contains? dates (:text (events/coded-date record s)))
                          (contains? (statements/period-years s) kind))
           true))))

(defn- why [record event? {:keys [area] :as s} {:keys [kind text]} place]
  (or (get-in places [area kind :why])
      (case place
        :language (if (no-language text) (str (pr-str text) " names no language") "the record has no Expression to say it of")
        :country  (if (country? kind text)
                    "the record states no one publication or production to say it of"
                    (str (pr-str text) " names no country"))
        :title    "its field gives no title proper"
        :date     (cond (not event?) "the record states no one publication or production to date by it"
                        (:why (events/coded-date record s)) (:why (events/coded-date record s))
                        (not (contains? (statements/period-years s) kind)) "its type of date gives it no part in the period"
                        :else "the date the record transcribes is written instead")
        "the record has no single Manifestation to say it of")))

(defn parts
  "Every part of `record`'s statements, as `view` writes it: `{:statement
   :part :written? :why}`, in order. `accept?`, when given, further limits
   what a view writes, by place, and says why it does not:
   `(accept? place) -> nil | why`."
  ([record view] (parts record view (constantly nil)))
  ([record view accept?]
   (let [ms     (view/manifestations record)
         expr?  (boolean (and (= 1 (count ms)) (= 1 (count (view/expression-of record (:id (first ms)))))))
         event  (event-of record)
         event? (some? event)
         dates  (set (when event (event-dates record event)))]
     (for [s (statements/occurrences record) p (:parts s)
           :let [place (get-in places [(:area s) (:kind p) view])
                 no    (when place (accept? place))
                 w?    (and (nil? no) (written-part? record view expr? event? dates s p))]]
       (cond-> {:statement s :part p :written? w?}
         (not w?) (assoc :why (or no (why record event? s p place))))))))

(defn source-key
  "The source subfield assertion `a` states, as `[field-fragment code]`, or
   nil when it is no subfield's."
  [a]
  (when-let [[_ code] (some->> (:predicate a) name (re-matches #"f\d{3}_(.)"))]
    (when-let [f (some :fragment (model/evidence-of a))] [f code])))

(defn written?
  "A predicate on `record`'s facts: true for a statement, a part of one or
   the native subfield it was read from, that `view` writes (`parts`), and for
   a subfield of a trade mark it states."
  [record view & [accept?]]
  (let [ps    (parts record view (or accept? (constantly nil)))
        done  (into #{} (map (fn [{{:keys [fragment]} :statement p :part}] [fragment (:order p)])) (filter :written? ps))
        whole (into #{} (comp (filter #(every? :written? (val %))) (map key)) (group-by (comp :fragment :statement) ps))
        srcs  (evidence record)
        kinds (into #{} (for [{{:keys [fragment]} :statement {:keys [kind text]} :part w :written?} ps :when w
                              e (srcs fragment)] [(:fragment e) kind text]))
        tags  (into {} (map (juxt :id (comp :tag :locator))) (:fragments record))
        marks (into #{} (map :fragment) (when (= 1 (count (view/manifestations record))) (trade-marks/occurrences record)))]
    (fn [{:keys [subject predicate value] :as a}]
      (boolean
       (case predicate
         :canon/statement (whole (:value/target value))
         (:canon/statement-area :canon/statement-event) (whole subject)
         :canon/statement-part (done [subject (get-in value [:value/fields :order])])
         (when (string? value)
           (when-let [[f code] (source-key a)]
             (if (contains? trade-marks/natives predicate)
               (contains? marks f)
               (when-let [k (statements/kind-of (keyword (namespace predicate)) (tags f) code)]
                 ;; a language field holds codes, several of them run together
                 ;; or not; any other value is read by no statement
                 (let [vs (if (= "041" (tags f)) (when (re-matches #"\s*(?:[a-z]{3})+\s*" value) (re-seq #"[a-z]{3}" value)) [(tx/strip-space value)])]
                   (and (seq vs) (every? #(kinds [f k %]) vs))))))))))))
