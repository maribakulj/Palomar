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
   {:transcribes #{:rico/hasRecordSetType :rico/isOrWasIncludedIn :rico/isOrWasConstituentOf :rico/hasCollector
                   :rico/hasOrganicOrFunctionalProvenance}
    :infers
    {:rico/hasCreator
     "a name of an origination of which neither its relator nor the label says otherwise is read as a creator: RiC-O tells a creator from an accumulator, EAD's origination need not"}}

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

   ;; what a statement of the record says of its resource, each on the entity
   ;; that has it (ADR 0198)
   :rule.description/describe
   {:transcribes #{:crm/P67i_is_referred_to_by :crm/P2_has_type :crm/P16_used_specific_object :lrmoo/R27_materialized
                   :crm/P4_has_time-span :crm/P14_carried_out_by}
    :infers
    {:crm/P72_has_language
     "the language the record codes for the text of its resource is the one of the record's own Expression"
     :crm/P7_took_place_at
     "a distribution or a manufacture took place where its statement says; the country the record codes is that of its one publication or production"}}

   :rule.contributions/contribute
   {:transcribes #{:crm/P14_carried_out_by :crm/P2_has_type :crm/P16_used_specific_object :lrmoo/R27_materialized
                   :crm/P140_assigned_attribute_to :crm/P141_assigned :crm/P177_assigned_property_of_type
                   :crm/P67i_is_referred_to_by :crm/P98i_was_born :crm/P100i_died_in :crm/P4_has_time-span}
    :infers
    {:crm/P9_consists_of
     "a function of making content, on a resource of that content, is a part in the making of its Expression; a publisher's, a part in the record's one publication (ADR 0199)"
     :lrmoo/R17_created
     "the Expression the record's Manifestation embodies has one creation, of which its contributors' work is a part"}}

   :rule.subjects/link
   {:transcribes #{:crm/P71_lists :crm/P67_refers_to :crm/P67i_is_referred_to_by}
    :infers
    {:crm/P129_is_about
     "a subject the record states is what the record's own Expression is about, the one its Manifestation embodies, as sure as that link: the record indexes what it carries, not a Work it does not identify (ADR 0075)"
     :crm/P2_has_type
     "a form or genre the record states is the type of the record's own Expression when its scheme defines forms of content, as sure as the link to it (ADR 0075), and of its Manifestation when it defines carriers (ADR 0230)"}}

   ;; the texts of terms, and the elements of headings
   :rule.subjects/term
   {:transcribes #{:crm/P2_has_type :crm/P67i_is_referred_to_by :crm/P71_lists}
    :infers
    {:crm/P94i_was_created_by
     "a heading built of elements that have their own authority records is a concept made from theirs (ADR 0230)"
     :crm/P15_was_influenced_by
     "the concept of a heading built of elements was made from the concept of each (ADR 0230)"}}

   ;; the LRMoo floor proposes its Work, but for a BnF UNIMARC record that links
   ;; it, and states the record's own Expression
   :rule.lrmoo/project
   {:infers
    {:lrmoo/R3_is_realised_in
     "the Work is the one whose title authority the record's 500 $3 names (ADR 0226), else Palomar's, minted from the creator and the title, and proposed: the record's Expression, its own, realises it"
     :lrmoo/R4_embodies
     "the record's manifestation embodies an expression, as every manifestation does; it is the record's own, not identified with another record's (ADR 0070)"}}

   :rule.intermarc/derive-wemi
   {:infers
    {:lrmoo/R3_is_realised_in
     "the Work is the one whose title authority the record's 145 or 144 $3 names (ADR 0171, 0226), else Palomar's, minted from the author and the transcribed title, and proposed: the record's Expression, its own, realises it"
     :lrmoo/R4_embodies
     "the record's manifestation embodies an expression, its own, not identified with another record's (ADR 0070, 0171)"}}})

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
