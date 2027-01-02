(ns palomar.plugins.contributions
  "Every named agent of the resource, with what its function says (ADR 0199).

   The creation step (`palomar.plugins.creation`) states who created the Work
   or the Expression, by its authors and translators. This one states the
   functions of those, and every other agent an occurrence names, each by the
   relation that claims no more than its function does:

   - a part in the making of the content, when the function is one of making
     content of the kind the record says its resource is
     (`vocab/functions.edn`): F28 Expression Creation —P9_consists_of→
     E7 Activity —P2→ the function, —P14_carried_out_by→ the agent. An
     author's function is so stated of the creation it carries out, F27 or F28;
   - a part in the event of the Manifestation the function names: its
     publisher's, in the record's one publication (F30); its distributor's, an
     activity it was used for (P16); its printer's, the production of its
     copies (F32 —R27_materialized→ F3);
   - for any other function, or none: E13 Attribute Assignment
     —P140_assigned_attribute_to→ the Manifestation, —P141_assigned→ the agent,
     —P177_assigned_property_of_type→ the function. The record relates the
     agent to the resource, in that function, and the graph says exactly that:
     a presumed or alleged author, the author of the work adapted, a dedicatee,
     the director of a play whose photographs these are, a name with no code.

   Who performed in the performance a record describes has a part in that activity
   (E7 —P9→ E7 —P14→ the agent); any other agent of it, and of a made thing, is
   related to it by its function.

   F28 has other agents than its main authors only through such parts: what an
   editor, a preface writer, the composer of a film or an author named in an
   added entry did is not the creation of the whole. The author of a text that
   was translated took no part in making the translation, nor its composer in
   making a recording: each is related to the resource in that function. A
   copy's agent (a former owner, a binder) is none of these: the record
   describes no copy as an entity of its own, and the agent is a loss.

   The dates a heading gives a person are stated as it writes them, a text
   that refers to the person (E33, by P67i), and as its birth and its death
   (P98i, P100i) for a year it gives for certain: \"18..-1870?\" states
   neither."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.authorship :as authorship]
            [palomar.plugins.content :as content]
            [palomar.plugins.events :as events]
            [palomar.plugins.intermarc :as intermarc]
            [palomar.plugins.lrmoo.description :as description]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]))

(def ^:private functions
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/functions.edn")))))

(defn- listed? [entry fmt code] (boolean (some #{code} (get entry fmt))))

(defn- performer?
  "Whether function `code` is in the list of performers of its format as a
   whole: INTERMARC's 1010-1990, UNIMARC's codes of medium of performance,
   three lower-case letters."
  [fmt code]
  (boolean (case fmt
             :intermarc (re-matches #"1\d{3}" code)
             :unimarc   (re-matches #"[a-z]{3}" code)
             nil)))

(defn placement
  "What function `code` of format `fmt` is a part in, for a resource of
   `contents` (`content/types`): `:creation` of the content, `:publication`,
   `:distribution`, `:manufacture`, `:copy` for what was done to one copy, or
   nil for a function that is a part in none of them."
  [fmt code contents]
  (when code
    (cond
      (or (listed? (:copies @functions) fmt code)
          (and (= :intermarc fmt) (intermarc/copy-function? code))) :copy
      (listed? (:publishes @functions) fmt code)    :publication
      (listed? (:distributes @functions) fmt code)  :distribution
      (listed? (:manufactures @functions) fmt code) :manufacture
      (some (fn [{:keys [content performers] :as e}]
              (and (seq contents) (every? content contents)
                   (or (listed? e fmt code) (and performers (performer? fmt code)))))
            (:makes @functions))
      :creation)))

(defn function-type
  "The E55 Type of function `code` of format `fmt`: the code its source gives
   identifies it; its label is the list's own (`vocab/functions.edn`), if it
   is known here. A MARC 21 code is the Library of Congress's own node; a term
   (`$e`) is a type of that name. The relator of the Library of Congress that says the
   same as a code of no label is its `:equivalent`, `{:iri :label}`."
  [fmt code]
  (let [label (get-in @functions [:labels fmt code])
        iri   (when (and (= :marc21 fmt) label) (str "http://id.loc.gov/vocabulary/relators/" code))
        code? (or label (not= :marc21 fmt) (re-matches #"[a-z]{3}" code))
        k     (or iri ["function" (name fmt) code])
        [relator term] (get-in @functions [:equivalents fmt code])]
    (cond-> {:id (model/mint-entity-id :crm/E55_Type k) :kind :crm/E55_Type :key k :iri iri :label (or label (when-not code? code))}
      code? (assoc :identifiers [code])
      (and relator (nil? label)) (assoc :equivalent {:iri (str "http://id.loc.gov/vocabulary/relators/" relator) :label term}))))

(defn- function-codes
  "The functions occurrence `m` states, as `[code relator]`: each code or
   term as its source writes it, trimmed, with the relator it attests
   (`mentions/attested-relators`)."
  [m]
  (let [fmt  (get-in m [:source :format])
        one  (fn [k c] (first (mentions/attested-relators (assoc m :relators (if (= :relators k) [c] []) :roles [c]))))
        code (for [c (:relators m) :let [c (some-> c str/trim not-empty)] :when c]
               [(if (= :marc21 fmt) (or (one :relators c) c) c) (one :relators c)])
        ;; a term the list does not hold is the name of a function as it stands
        term (when (= :marc21 fmt)
               (for [t (remove (set (:relators m)) (:roles m)) :let [r (one :roles t)] :when r]
                 [(if (str/starts-with? r "marc21:") (str/trim (str/replace t #"(?<![\s.,;:])[\s.,;:]+$" "")) r) r]))]
    (distinct (concat code term))))

(defn- agent-node
  "The node of occurrence `m`, as the creation step makes it: the agent the
   source identifies in its field (`known`, `authorship/source-nodes`), else the
   occurrence's local agent."
  [known local m]
  (or (when-let [id (known (:fragment (first (get-in m [:source :evidence]))))] {:id id})
      (local (:name m) {:mention (:id m) :kind (:kind m)})))

(defn- place
  "Where evidence `e` was read: its fragment, or, of a format whose fields are
   none, its selector."
  [e]
  (or (:fragment e) (:selector e)))

(defn- created-by
  "`[actor place] -> [event status]` for the actors of the creation events of
   `record`."
  [record]
  (into {} (for [a (:assertions record)
                 :when (and (= :crm/P14_carried_out_by (:predicate a)) (= :rule.creation/creation (get-in a [:provenance :rule]))
                            (not (model/out-of-force? a)))
                 f (keep place (model/evidence-of a))]
             [[(get-in a [:value :value/target]) f] [(:subject a) (:status a)]])))

(defn- authored?
  "Whether a function attesting `relator` is what makes occurrence `m` the
   author or the translator the creation step states."
  [m relator]
  (or (agents/translator? [relator])
      (agents/author? nil [relator])
      (agents/presumed-author? (:responsibility m) [relator])))

(defn- expression-creation
  "The F28 of the record's Expression and how sure its link is: `{:id :claims
   :status}`, `:claims` those that state it when the creation step has not.
   Nil with no single Expression."
  [record {:keys [entity claim]} manif]
  (let [links (filter #(and (= manif (:subject %)) (= :lrmoo/R4_embodies (:predicate %)) (not (model/out-of-force? %))) (:assertions record))]
    (when (= 1 (count links))
      (let [k  [manif :creation]
            id (model/mint-entity-id :lrmoo/F28_Expression_Creation k)
            st (if (= :asserted (:status (first links))) :asserted :proposed)]
        {:id id :status st
         :claims (when-not (some #(= id (:id %)) (:entities record))
                   [(entity {:id id :kind :lrmoo/F28_Expression_Creation :key k})
                    (claim id :lrmoo/R17_created (:value (first links)) nil st)])}))))

(defn- exact-year
  "The year of point `p` of a life when its source gives one year, for
   certain; nil otherwise."
  [{:keys [from to approximate? uncertain? text]}]
  (when (and from (= from to) (not approximate?) (not uncertain?) (re-matches #"\s*\d{4}\s*" (str text)))
    (str/trim text)))

(defn- life-claims
  "The claims of the dates occurrence `m` gives the person of node `id`."
  [{:keys [entity claim text]} id {:keys [kind dates]} ev]
  (when (and dates (= :person kind))
    (concat
     (text id [id "life-dates" (:text dates)] (description/statement-type :life-dates) (:text dates) ev)
     (for [[k cls link] [[:birth :crm/E67_Birth :crm/P98i_was_born] [:death :crm/E69_Death :crm/P100i_died_in]]
           :let [y (exact-year (get dates k))] :when y
           :let [ek [id (name k)] e (model/mint-entity-id cls ek) tk [e [y]] t (model/mint-entity-id :crm/E52_Time-Span tk)]
           p [(entity {:id e :kind cls :key ek}) (claim id link (model/reference e) ev)
              (entity {:id t :kind :crm/E52_Time-Span :key tk}) (claim e :crm/P4_has_time-span (model/reference t) ev)
              (claim t :crm/P82_at_some_time_within y ev)]]
       p))))

(defn occurrences
  "`record`'s agent occurrences and what is stated of each: `{:mention :name
   :node :fragment :evidence :uses}`, `:uses` one `{:code :type :in :event
   :status}` per function (one with no code when it states none), `:in` the
   placement (`placement`), `:author` for the function that makes it an author
   or a translator the creation step states for certain, `:related` for any other; an
   occurrence whose every function is a copy's is not among them."
  [record]
  (let [contents (content/types record)
        created  (created-by record)
        published (description/event-of record)
        publication? (= :publication (get (events/kinds record) published))
        translation? (authorship/translated? record)
        cls      (:kind (first (view/described record)))
        known    (authorship/source-nodes record)
        local    (mentions/local-agents record)]
    (for [m (mentions/mentions record)
          :when (= :agent (:type m))
          :let [n    (events/clean (mentions/full-name record m))
                node (when (and n (not-empty (text/norm n)) (not (events/unnamed? n))) (agent-node known local m))]
          :when node
          :let [ev  (first (get-in m [:source :evidence]))
                [event status] (created [(:id node) (place ev)])
                fmt (get-in m [:source :format])
                fs  (function-codes m)]
          :when (not (and (seq fs) (every? #(= :copy (placement fmt (first %) contents)) fs)))]
      {:mention m :name n :node node :fragment (:fragment ev) :evidence [ev]
       :uses (for [[code relator] (or (seq fs) [[nil nil]])
                   :let [at (placement fmt code contents)
                         ;; the original's author has no part in its translation
                         at (when-not (and translation? (= :creation at) (agents/author-relators relator)) at)
                         ;; who performs carries out a performance; nothing else
                         ;; is made, nor produced in copies, of one or of a thing
                         at (case cls
                              :crm/E7_Activity (cond (performer? fmt (str code)) :performance (= :copy at) at)
                              :crm/E22_Human-Made_Object (#{:copy :distribution} at)
                              at)]]
               (merge {:code code :relator relator :type (when code (function-type fmt code)) :status :asserted}
                      (cond
                        (and event (= :asserted status) (or (nil? code) (authored? m relator))) {:in :author :event event :status status}
                        (and (= :publication at) (not publication?))       {:in :related}
                        at                                                 {:in at}
                        :else                                              {:in :related})))})))

(defn- use-claims
  "The claims that state use `u` of the agent `node` about Manifestation `manif`."
  [{:keys [entity claim typed]} manif f28 published node ev {:keys [code type in event status]}]
  (let [actor (:id node)
        done  (fn [cls key link-in status]
                (let [id (model/mint-entity-id cls key)]
                  (concat [(entity {:id id :kind cls :key key})]
                          (link-in id)
                          (typed id type ev status)
                          [(claim id :crm/P14_carried_out_by (model/reference actor) ev status)])))
        part  (fn [whole st] (done :crm/E7_Activity [whole code actor]
                                   (fn [id] [(claim whole :crm/P9_consists_of (model/reference id) ev st)]) st))]
    (case in
      :author       (when code (part event status))
      :creation     (when f28 (concat (:claims f28) (part (:id f28) (:status f28))))
      :publication  (part published :asserted)
      :performance  (part manif :asserted)
      :distribution (done :crm/E7_Activity [manif "distribution" code actor]
                          (fn [id] (cons (claim id :crm/P16_used_specific_object (model/reference manif) ev)
                                         (typed id (description/distributing) ev))) :asserted)
      :manufacture  (done :lrmoo/F32_Item_Production_Event [manif "manufacture" code actor]
                          (fn [id] [(claim id :lrmoo/R27_materialized (model/reference manif) ev)]) :asserted)
      :copy         nil
      :related      (let [k [manif "relation" (or code "") actor] id (model/mint-entity-id :crm/E13_Attribute_Assignment k)]
                      (cond-> [(entity {:id id :kind :crm/E13_Attribute_Assignment :key k})
                               (claim id :crm/P140_assigned_attribute_to (model/reference manif) ev)
                               (claim id :crm/P141_assigned (model/reference actor) ev)]
                        type (into (cond-> [(entity type) (claim id :crm/P177_assigned_property_of_type (model/reference (:id type)) ev)]
                                     (:label type) (conj (claim (:id type) :crm/P190_has_symbolic_content (:label type) nil)))))))))

(defn- runner
  "The claims of `record`'s agents, when it describes exactly one resource
   (`view/described`)."
  [record]
  (let [ms (view/described record)]
    (if (= 1 (count ms))
      (let [manif     (:id (first ms))
            mk        (description/makers record :rule.contributions/contribute)
            f28       (expression-creation record mk manif)
            published (description/event-of record)
            held      (into #{} (map :id) (:entities record))]
        (vec (mapcat (fn [{:keys [mention name node evidence uses]}]
                       (concat
                        (when-not (held (:id node)) [((:entity mk) node)])
                        [((:claim mk) (:id node) :crm/P190_has_symbolic_content name evidence
                                      (if (every? #(= :proposed (:status %)) uses) :proposed :asserted))]
                        (mapcat #(use-claims mk manif f28 published node evidence %) uses)
                        (life-claims mk (:id node) mention evidence)))
                     (occurrences record))))
      [])))

(def rule
  "The compiled `:infer` rule that states every agent (ADR 0199)."
  (rules/compiled-rule {:id :rule.contributions/contribute :phase :infer :runner runner}))

(defn add-contributions
  "`record`, projected, with its creation and its events, with every agent it
   names (see the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))

;; --- what is written, for the losses -----------------------------------------

(def ^:private field-codes
  "Format -> the subfields of an agent's field: its name, its function, its
   dates."
  {:intermarc {:name #{"a" "m" "b" "h" "e"} :function #{"4"} :dates #{"d"}}
   :unimarc   {:name #{"a" "b"} :function #{"4"} :dates #{"f"}}
   :marc21    {:name #{"a" "b"} :function #{"4" "e" "j"} :dates #{"d"}}})

(defn written?
  "A predicate on `record`'s facts: true for the function of an agent the
   graph states, for its dates, unless `:dates?` is false, and for the name in
   the subfields it was read from."
  ([record] (written? record {}))
  ([record {:keys [dates?] :or {dates? true}}]
   (let [os   (into {} (map (juxt :fragment identity)) (when (= 1 (count (view/described record))) (occurrences record)))
         same (fn [x y] (= (text/norm x) (text/norm y)))]
     (fn [{:keys [predicate value] :as a}]
       (boolean
        (when (string? value)
          (when-let [{:keys [mention name uses]} (some os (keep :fragment (model/evidence-of a)))]
            (if (= :canon/relator predicate)
              (some (fn [u] (and (not= :copy (:in u)) (= value (:relator u)))) (filter :code uses))
              (when-let [[_ code] (description/source-key a)]
                (let [{names :name fns :function dates :dates} (field-codes (get-in mention [:source :format]))
                      v (str/trim value)]
                  (cond
                    (fns code)   (some #(or (= v (:code %)) (same v (:code %))) (filter #(and (:code %) (not= :copy (:in %))) uses))
                    (dates code) (and dates? (= :person (:kind mention)) (= v (get-in mention [:dates :text])))
                    (names code) (re-find (re-pattern (str "(?iu)(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote (or (events/clean v) v)) "(?![\\p{L}\\p{N}])")) name))))))))))))
