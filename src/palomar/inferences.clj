(ns palomar.inferences
  "The relations a projection states as facts, rule by rule (ADR 0055).

   A projection (`:pass :infer`) asserts relations between the nodes it
   makes. Most transcribe what the source says in another model: a LIDO
   production is the object's `P108i`. Some are inferences: the source does
   not say them, a rule of this projection reads them so, and that rule is
   a choice worth knowing. A relation the source does not support at all is
   no fact: it is a proposal (ADR 0042), as is a design's use by a
   production.

   `declared` lists, for each rule, the relations it transcribes and those it
   infers, each with the reason it may state it. `undeclared` finds, in
   records, an asserted relation no rule declares: the fidelity audit reports
   it, and the test suite holds every corpus to none. A new rule, or a rule
   that starts to state a new relation, must say which it is."
  (:require [palomar.model :as model]
            [palomar.plugins.lido-rules :as lido-rules]))

(def ^:private by-code
  "Rule → `{:transcribes #{predicate…} :infers {predicate reason}}`, for the
   rules written as code."
  {:rule.lido/project
   {:transcribes #{:crm/P108i_was_produced_by :crm/P24i_changed_ownership_through :crm/P31i_was_modified_by
                   :crm/P2_has_type :crm/P1_is_identified_by :crm/P4_has_time-span :crm/P7_took_place_at
                   :crm/P43_has_dimension :crm/P91_has_unit :crm/P104_is_subject_to :crm/P138i_has_representation
                   :crm/P32_used_general_technique :crm/P126_employed :crm/P94_has_created
                   :crm/P49_has_former_or_current_keeper}
    :infers
    {:crm/P12i_was_present_at
     "an event of the object that is no production, acquisition, modification or design, nor precedes it (a commissioning, a planning), is one it was present at"
     :crm/P45_consists_of
     "the object consists of its production's materials, and of those of an event of no stated kind that says nothing else (museum-digital's practice)"
     :crm/P50_has_current_keeper
     "a repository set not typed as a former one names the current keeper"}}

   :rule.ead/project
   {:transcribes #{:rico/hasRecordSetType :rico/isOrWasIncludedIn}
    :infers
    {:rico/hasCreator
     "every name of an origination is read as a creator, whatever its label or relator: RiC-O tells a creator from an accumulator or a collector, EAD's origination need not"}}

   :rule.eac/project
   {:transcribes #{}}

   :rule.events/manifestation-creation
   {:transcribes #{:lrmoo/R24_created :crm/P4_has_time-span :crm/P7_took_place_at :crm/P14_carried_out_by}}

   :rule.creation/creation
   {:transcribes #{:crm/P14_carried_out_by}
    :infers
    {:lrmoo/R16_created
     "the record's creators created the Work its Expression realises: the record names who made what it carries, not which Work that is"
     :lrmoo/R17_created
     "the record's creators created the Expression its Manifestation embodies, the record's own, when no Work is stated and no translator named (ADR 0070)"}}

   :rule.subjects/link
   {:infers
    {:crm/P129_is_about
     "a subject the record states is what the record's own Expression is about, the one its Manifestation embodies, as sure as that link: the record indexes what it carries, not a Work it does not identify (ADR 0075)"
     :crm/P2_has_type
     "a form or genre the record states is the type of the record's own Expression, as sure as the link to it (ADR 0075)"}}

   :rule.iconography/translate
   {:infers
    (let [why "what the source says its object shows or its text is about, said in another vocabulary: by a mapping a person decided, of the same concept or of a broader one, its own or an ancestor's (ADR 0092)"]
      {:crm/P62_depicts why :crm/P129_is_about why :crm/P2_has_type why :canon/subject why})}

   ;; the LRMoo floor proposes its Work, and states only the record's own
   ;; Expression
   :rule.lrmoo/project
   {:infers
    {:lrmoo/R4_embodies
     "the record's manifestation embodies an expression, as every manifestation does; it is the record's own, not identified with another record's (ADR 0070)"}}

   :rule.intermarc/derive-wemi
   {:infers
    {:lrmoo/R3_is_realised_in
     "the Work is Palomar's, minted from the author's authority (100 $3) and the uniform title (145): the record identifies no Work, it realises one"
     :lrmoo/R4_embodies
     "the record's manifestation embodies the one expression of the Work its 145 names (ADR 0013), else an expression of its own (ADR 0070)"}}})

(def declared
  "Rule → `{:transcribes #{predicate…} :infers {predicate reason}}`: the
   rules written as code, declared by hand, and the rules written as data,
   whose declarations are derived from them."
  (merge by-code (lido-rules/declared)))

(defn- relation? [a]
  (and (= :asserted (:status a))
       (= :infer (get-in a [:provenance :pass]))
       (model/reference-value? (:value a))
       (not (model/out-of-force? a))))

(defn- kind-of [rule predicate]
  (let [{:keys [transcribes infers]} (declared rule)]
    (cond (contains? transcribes predicate) :transcribes
          (contains? infers predicate)      :infers)))

(defn- rules-of
  "The projection rules that derive `a`: its own, and those of its
   alternative justifications (`:also`)."
  [a]
  (let [p (:provenance a)]
    (distinct (for [q (cons p (:also p)) :when (= :infer (:pass q))] (:rule q)))))

(defn undeclared
  "The asserted relations of `records` a projection stated with a rule that
   does not declare them: `[{:subject :predicate :rule}…]`, distinct, one per
   rule that derives the relation (its own and its `:also`). What a curator
   accepted is a decision of theirs, not a rule's, and is not looked at;
   nor are entities and literal values: this is about relations."
  [records]
  (vec (distinct (for [r records a (:assertions r) :when (relation? a)
                       rule (rules-of a)
                       :when (nil? (kind-of rule (:predicate a)))]
                   {:subject (:subject a) :predicate (:predicate a) :rule rule}))))

(defn inferred
  "How many of the asserted relations of `records` each declared inference
   stated: `{[rule predicate] n}`. What the source does not say in so many
   words, and a rule reads into it."
  [records]
  (frequencies (for [r records a (:assertions r) :when (relation? a)
                     :let [rule (get-in a [:provenance :rule])]
                     :when (= :infers (kind-of rule (:predicate a)))]
                 [rule (:predicate a)])))
