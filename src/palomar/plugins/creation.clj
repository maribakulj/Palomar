(ns palomar.plugins.creation
  "The creation of what a record carries: who made the whole of it are the
   actors of the creation of its Work, or of its Expression, as CIDOC-CRM and
   LRMoo say a creator is (ADR 0069).

     F27_Work_Creation —R16_created→ the Work the record's Expression realises
       —P14_carried_out_by→ the author's agent —P190→ \"name\"
     (else F28_Expression_Creation —R17_created→ the Expression, the
      record's own, when the Work is not stated)
     F28_Expression_Creation —R17_created→ the record's Expression
       —P14_carried_out_by→ the translator's agent, when it names one

   Who made what is `palomar.plugins.authorship`'s reading: the record's main
   authors, and the translators of a translated text. An added entry, whatever
   its function, made a part of it at most, which `palomar.plugins.contributions`
   states. Of a translation and of a recording or a film, the main authors made
   the Work and not the Expression: with no Work stated, their creation is that
   of a proposed Work, and what the published graph says of them is their
   function (ADR 0221).

   A main entry the BnF codes as a presumed author carries out the creation,
   proposed (`agents/presumed-author?`). An agent is the one the source
   identifies in that very field (the ISNI of an INTERMARC 100,
   `authorship/source-nodes`), else the occurrence's local agent (ADR 0063),
   the node reconciliation links to an authority: never one found again by its
   name. Its name is written without the ISBD punctuation that ends a
   transcribed heading.

   Each event is keyed by the record's Manifestation. Its claims are as sure
   as the chain from the Manifestation to what it created (R4, and R3 for a
   Work): the record's own Expression is stated, and so is its creation; the
   Work's, where the source identifies the Work; proposed where the floor
   proposes it (ADR 0070). A creation of a proposed Work, stated, would be a
   fact about a node the published graph does not hold."
  (:require [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.authorship :as authorship]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.runtime :as runtime]
            [palomar.rules :as rules]))

(defn- link-status
  "The status of `record`'s in-force claim `[s p o]`, or nil when it has none."
  [record s p o]
  (some #(when (and (= s (:subject %)) (= p (:predicate %)) (not (model/out-of-force? %))
                    (= o (get-in % [:value :value/target])))
           (:status %))
        (:assertions record)))

(defn- targets
  "The subjects or objects of `record`'s in-force `p` claims that `pred` keeps:
   `(pred subject object)`."
  [record p pred side]
  (distinct (keep #(let [o (get-in % [:value :value/target])]
                     (when (and (= p (:predicate %)) o (not (model/out-of-force? %)) (pred (:subject %) o))
                       (side %)))
                  (:assertions record))))

(defn- chain
  "The record's own Expression, embodied by Manifestation `manif`, and the
   Work it realises, with how sure each link is (ADR 0070): `{:expr :r4
   :work :r3}`, `:work` and `:r3` nil when no single Work is stated. Nil when
   there is no single Expression."
  [record manif]
  (let [exprs (targets record :lrmoo/R4_embodies (fn [s _] (= manif s)) #(get-in % [:value :value/target]))]
    (when (= 1 (count exprs))
      (let [expr  (first exprs)
            works (targets record :lrmoo/R3_is_realised_in (fn [_ o] (= expr o)) :subject)]
        {:expr expr
         :r4   (link-status record manif :lrmoo/R4_embodies expr)
         :work (when (= 1 (count works)) (first works))
         :r3   (when (= 1 (count works)) (link-status record (first works) :lrmoo/R3_is_realised_in expr))}))))

(defn- weak
  "The weakest of statuses `ss`: asserted only when all are."
  [& ss]
  (if (every? #{:asserted} ss) :asserted :proposed))

(defn- creation-targets
  "What `record`'s authors and translators created, by Manifestation `manif`:
   `{:authors target :translators target}`, each `{:kind :link :target
   :status}` or nil. A translator created the record's own Expression (F28), as
   sure as R4. The authors created the Work (F27), as sure as R4 and R3, when
   it is stated, or when the Expression is not `own?`, theirs; else the
   Expression (F28), as sure as R4; nothing for an Expression not theirs whose
   Work the record gives no clue of."
  [record manif own?]
  (when-let [{:keys [expr r4 work r3]} (chain record manif)]
    (let [work-c {:kind :lrmoo/F27_Work_Creation :link :lrmoo/R16_created :target work :status (weak r4 r3)}
          expr-c {:kind :lrmoo/F28_Expression_Creation :link :lrmoo/R17_created :target expr :status (weak r4)}]
      {:translators expr-c
       :authors     (cond
                      (and r3 (= :asserted (weak r4 r3))) work-c
                      own?                                expr-c
                      r3                                  work-c)})))

(defn- creation
  "The claims of one creation event of `kind`, keyed by Manifestation
   `manif`, that created `target` at `status`, carried out by the agents
   of occurrences `cs`. A presumed author's part is proposed, and so is the
   event's link when it has no other actor."
  [record manif {:keys [kind link target status]} cs]
  (let [prov   (fn [ev] (cond-> {:pass :infer :rule :rule.creation/creation :derivation [(:id record)]}
                          ev (assoc :evidence [ev])))
        claim  (fn [st s p v ev] {:kind  :assertion
                                  :value (model/assertion {:subject s :predicate p :value v :status st
                                                           :provenance (model/provenance (prov ev))})})
        entity (fn [id k key] {:kind :entity :value (model/entity {:id id :kind k :key key
                                                                   :provenance (model/provenance (prov nil))})})
        ekey   [manif :creation]
        event  (model/mint-entity-id kind ekey)
        known  (authorship/source-nodes record)
        ids    (set (map :id (:entities record)))
        local  (mentions/local-agents record)]
    (concat
     [(entity event kind ekey)
      (claim (if (every? :presumed? cs) :proposed status) event link (model/reference target) nil)]
     (mapcat (fn [{n :name m :mention ev :evidence p? :presumed?}]
               (let [st (if p? :proposed status)]
                 (if-let [id (known (:fragment ev))]
                   [(claim st event :crm/P14_carried_out_by (model/reference id) ev)
                    (claim st id :crm/P190_has_symbolic_content n ev)]
                   (when-let [{:keys [id] lk :kind lkey :key} (local (:name m) {:mention (:id m) :kind (:kind m)})]
                     (cond-> [(claim st event :crm/P14_carried_out_by (model/reference id) ev)
                              (claim st id :crm/P190_has_symbolic_content n ev)]
                       (not (ids id)) (conj (entity id lk lkey)))))))
             cs))))

(defn- productions
  "The creations of what `record`'s Manifestation `manif` carries: its
   authors', and its translators' (see the ns doc)."
  [record manif]
  (let [{:keys [authors translators own?]} (authorship/makers record)
        targets (when (or (seq authors) (seq translators)) (creation-targets record manif own?))]
    (concat
     (when-let [t (and (seq authors) (:authors targets))] (creation record manif t authors))
     (when-let [t (and (seq translators) (:translators targets))] (creation record manif t translators)))))

(defn- runner
  "The creation of what `record` carries, when it has exactly one Manifestation."
  [record]
  (let [ms (view/manifestations record)]
    (if (= 1 (count ms))
      (vec (productions record (:id (first ms))))
      [])))

(def rule
  "The compiled `:infer` rule that adds the creation of what a record
   carries (ADR 0069)."
  (rules/compiled-rule {:id :rule.creation/creation :phase :infer :runner runner}))

(defn add-creation
  "`record` with the creation of what it carries (see the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
