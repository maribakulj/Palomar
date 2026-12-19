(ns palomar.plugins.creation
  "The creation of what a record carries (ADR 0069): its creators are the
   actors of the creation of its Work, or of its Expression, as CIDOC-CRM and
   LRMoo say a creator is.

     F27_Work_Creation —R16_created→ the Work the record's Expression realises
       —P14_carried_out_by→ the creator's agent —P190→ \"name\"
     (else F28_Expression_Creation —R17_created→ the Expression, the
      record's own, when the Work is not stated)

   A creator is an occurrence the source gives the creator's responsibility
   (`palomar.mentions`: a MARC 100, a UNIMARC 700, an INTERMARC 100). Its
   agent is the one the source identifies under that name (the INTERMARC
   ISNI Person, ADR 0046), else the occurrence's local agent (ADR 0063), the
   node reconciliation links to an authority. Its name is written without the
   ISBD punctuation that ends a transcribed heading.

   The event is keyed by the record's Manifestation. Its claims are as sure
   as the chain from the Manifestation to what it created (R4, and R3 for a
   Work): the record's own Expression is stated, and so is its creation; the
   Work's, where the source identifies the Work; proposed where the floor
   proposes it (ADR 0070). A creation of a proposed Work, stated, would be a
   fact about a node the published graph does not hold."
  (:require [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.events :as events]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.runtime :as runtime]
            [palomar.rules :as rules]
            [palomar.text :as text]))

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

(defn- creation-target
  "What the creators of `record`, of Manifestation `manif`, created, and how
   sure the chain from the Manifestation to it is (ADR 0070). The one
   Expression the Manifestation embodies is the record's own: its creators
   made it (an F28 Expression Creation), as sure as R4. When the Work it
   realises is stated too (R3), the creation is the Work's (an F27 Work
   Creation). When the record names a translator, the Expression is the
   translator's: the creators' creation is the Work's, as sure as R4 and R3.
   Nil when there is no single Expression, or no Work to give a translated
   text's author. The status is the weakest of the links walked."
  [record manif]
  (let [exprs (targets record :lrmoo/R4_embodies (fn [s _] (= manif s)) #(get-in % [:value :value/target]))]
    (when (= 1 (count exprs))
      (let [expr  (first exprs)
            works (targets record :lrmoo/R3_is_realised_in (fn [_ o] (= expr o)) :subject)
            r4    (link-status record manif :lrmoo/R4_embodies expr)
            r3    (when (= 1 (count works)) (link-status record (first works) :lrmoo/R3_is_realised_in expr))
            weak  (fn [& ss] (if (every? #{:asserted} ss) :asserted :proposed))
            work  {:kind :lrmoo/F27_Work_Creation :link :lrmoo/R16_created :target (first works) :status (weak r4 r3)}
            trans (some #(and (= :agent (:type %)) (mentions/translator? %)) (mentions/mentions record))]
        (cond
          (and r3 (= :asserted (weak r4 r3))) work
          trans                               (when r3 work)
          :else {:kind :lrmoo/F28_Expression_Creation :link :lrmoo/R17_created :target expr :status (weak r4)})))))

(defn- creators
  "`record`'s creators: its agent occurrences of the creator's
   responsibility, each `{:name :mention :evidence}`, the name without its
   ISBD punctuation."
  [record]
  (for [m (mentions/mentions record)
        :when (and (= :agent (:type m)) (= :creator (:responsibility m)))
        :let [n (events/clean (:name m))]
        :when (and n (not-empty (text/norm n)))]
    {:name n :mention m :evidence (first (or (:evidence m) (get-in m [:source :evidence])))}))

(defn- productions
  "The creation of what `record`'s Manifestation `manif` carries, carried out
   by its creators (see the ns doc)."
  [record manif]
  (let [cs (seq (creators record))
        {:keys [kind link target status]} (when cs (creation-target record manif))]
    (when kind
      (let [prov   (fn [ev] (cond-> {:pass :infer :rule :rule.creation/creation :derivation [(:id record)]}
                              ev (assoc :evidence [ev])))
            claim  (fn [s p v ev] {:kind  :assertion
                                   :value (model/assertion {:subject s :predicate p :value v :status status
                                                            :provenance (model/provenance (prov ev))})})
            entity (fn [id k key] {:kind :entity :value (model/entity {:id id :kind k :key key
                                                                       :provenance (model/provenance (prov nil))})})
            ekey   [manif :creation]
            event  (model/mint-entity-id kind ekey)
            known  (into {} (for [{:keys [id name via]} (agents/identified record)
                                  :when (and name (= :source via))]
                              [(text/norm (or (events/clean name) name)) id]))
            ids    (set (map :id (:entities record)))]
        (concat
         [(entity event kind ekey)
          (claim event link (model/reference target) nil)]
         (mapcat (fn [{n :name m :mention ev :evidence}]
                   (if-let [id (known (text/norm n))]
                     [(claim event :crm/P14_carried_out_by (model/reference id) ev)
                      (claim id :crm/P190_has_symbolic_content n ev)]
                     (when-let [{:keys [id] lk :kind lkey :key} (mentions/local-agent record (:name m) {:mention (:id m)})]
                       (cond-> [(claim event :crm/P14_carried_out_by (model/reference id) ev)
                                (claim id :crm/P190_has_symbolic_content n ev)]
                         (not (ids id)) (conj (entity id lk lkey))))))
                 cs))))))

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
