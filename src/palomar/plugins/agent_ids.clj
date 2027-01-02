(ns palomar.plugins.agent-ids
  "The identifiers a MARC-family heading gives its agent, kept on the
   canonical floor as the source writes them (ADR 0110).

   A heading links its name to an authority record, and may identify the
   agent itself. This step reads both from each agent occurrence's field and
   states them, asserted, on the agent's canonical fragment, evidenced by
   that field, as the relator step states its relators
   (`palomar.plugins.relators`):

     frag —:canon/agent→ \"Hugo, Victor\"
     frag —:canon/agent-authority→ \"(DE-588)118554727\"
     frag —:canon/agent-id→ \"http://id.loc.gov/rwo/agents/n79091479\"

   | Format    | `:canon/agent-authority` | `:canon/agent-id` |
   |-----------|--------------------------|-------------------|
   | MARC 21   | `$0`                     | `$1`              |
   | UNIMARC   | `$3`                     | `$o`              |
   | INTERMARC | `$3`                     | `$1`              |

   The value is the source's, trimmed: a MARC21 `(DE-588)` prefix, a BnF
   record number with no prefix. It is what the source says, not an id
   Palomar resolves: reconciliation reads the field's ids on its own
   (`mentions/field-ids`, `mentions/authority-record`). A field that names
   no agent of the resource (a copy's former owner) has no agent fragment,
   and none of its identifiers is stated; nor does a MARC21 name/title
   entry (`$t`), whose `$0` and `$1` identify the work."
  (:require [clojure.string :as str]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]))

(def id-subfields
  "Source format -> subfield code -> the canonical coord its value is."
  {:marc21    {"0" :canon/agent-authority "1" :canon/agent-id}
   :unimarc   {"3" :canon/agent-authority "o" :canon/agent-id}
   :intermarc {"3" :canon/agent-authority "1" :canon/agent-id}})

(def native-targets
  "Native predicate -> the canonical coords this step lifts it to, for every
   heading field a mention reads as an agent's (`export-coverage`)."
  (into {} (for [[fmt tags] {:marc21    ["100" "110" "111" "700" "710" "711" "720"]
                             :unimarc   ["700" "701" "702" "710" "711" "712" "720" "721" "722" "703" "713" "723"]
                             :intermarc ["100" "101" "110" "111" "700" "701" "702" "703" "710" "711" "712" "713"
                                         "720" "721" "722" "725" "726" "727" "730" "731" "732" "735" "736" "737"]}
                 tag tags
                 [code target] (id-subfields fmt)]
             [(keyword (name fmt) (str "f" tag "_" code)) #{target}])))

(defn- agent-fragments
  "Native field fragment -> the canonical agent fragments read from it."
  [record]
  (reduce (fn [m {:keys [subject predicate value] :as a}]
            (if (and (= :canon/agent predicate) (string? value) (not= subject (:id record)))
              (reduce #(update %1 %2 (fnil conj #{}) subject) m (keep :fragment (model/evidence-of a)))
              m))
          {} (:assertions record)))

(defn- runner
  "One claim per identifier an agent occurrence of `record` states, on the
   canonical fragment read from its field."
  [record]
  (let [frags (agent-fragments record)]
    (vec (for [m     (mentions/mentions record)
               :when (= :agent (:type m))
               :let  [{:keys [format subfields evidence]} (:source m)
                      codes (id-subfields format)]
               ;; a name/title entry's identifiers are the work's
               :when (and codes (not (and (= :marc21 format) (some #(= "t" (first %)) subfields))))
               f     (sort-by str (mapcat #(get frags (:fragment %)) evidence))
               [c v] (distinct (keep (fn [[c v]] (when-let [p (codes c)]
                                                   (when-let [t (some-> v str/trim not-empty)] [p t])))
                                     subfields))]
           {:kind  :assertion
            :value (model/assertion {:subject f :predicate c :value v :status :asserted
                                     :provenance (model/provenance {:pass :normalize :rule :rule.agent-ids/attested
                                                                    :evidence (vec evidence)})})}))))

(defn- source-keys
  "The source places assertion `a` was read from: each evidence's
   fragment, or its selector when it names none."
  [a]
  (into #{} (keep (fn [e] (or (some->> (:fragment e) (vector :fragment))
                              (some->> (:selector e) (vector :selector)))))
        (model/evidence-of a)))

(defn actor-nodes
  "Canonical agent fragment -> the actors the view states for it, as a
   fact: the entity an event is carried out by (`:crm/P14_carried_out_by`),
   or the record relates to its resource (`:crm/P141_assigned`, ADR 0199),
   whose name was read from the same source field as the fragment's agent,
   both claims in force. The RDF view writes the agent's authority and ids
   on that node (ADR 0111); a proposed actor (a presumed author) is not
   one, so its ids, which are facts, are not written about a proposal."
  [record]
  (let [live   (remove model/out-of-force? (:assertions record))
        facts  (filter model/in-force? live)
        actors (into #{} (keep #(when (#{:crm/P14_carried_out_by :crm/P141_assigned} (:predicate %)) (get-in % [:value :value/target]))) facts)
        by-key (reduce (fn [m a]
                         (if (and (actors (:subject a)) (= :crm/P190_has_symbolic_content (:predicate a)))
                           (reduce #(update %1 %2 (fnil conj #{}) (:subject a)) m (source-keys a))
                           m))
                       {} facts)]
    (reduce (fn [m a]
              (if (and (= :canon/agent (:predicate a)) (string? (:value a)) (not= (:id record) (:subject a)))
                (let [ns (into #{} (mapcat by-key) (source-keys a))]
                  (cond-> m (seq ns) (update (:subject a) (fnil into #{}) ns)))
                m))
            {} live)))

(def rule
  "The compiled `:normalize` rule that keeps each agent occurrence's
   identifiers on the floor."
  (rules/compiled-rule {:id :rule.agent-ids/attested :phase :normalize :runner runner}))

(defn add-agent-ids
  "`record`, normalised, with the identifiers its agent occurrences state
   (see the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :normalize)))
