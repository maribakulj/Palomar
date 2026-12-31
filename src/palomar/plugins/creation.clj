(ns palomar.plugins.creation
  "The creation of what a record carries (ADR 0069): its authors and its
   translators are the actors of the creation of its Work, or of its
   Expression, as CIDOC-CRM and LRMoo say a creator is.

     F27_Work_Creation —R16_created→ the Work the record's Expression realises
       —P14_carried_out_by→ the author's agent —P190→ \"name\"
     (else F28_Expression_Creation —R17_created→ the Expression, the
      record's own, when the Work is not stated)
     F28_Expression_Creation —R17_created→ the record's Expression
       —P14_carried_out_by→ the translator's agent, when it names one

   Who created what is read from the responsibility the source attests
   (ADR 0071, 0072): an author is an occurrence attesting a relator of a
   creator of the Work (`agents/author-relators`: the author, the composer,
   the artist, ...), or a creator's (a MARC 100, a UNIMARC 700, an INTERMARC
   100) attesting none; a translator is one attesting `trl`; an occurrence
   attesting any other MARC21 relator (an editor, an illustrator) carries
   out no creation, its relator staying on the floor
   (`palomar.plugins.relators`). A creator's occurrence the BnF codes as a
   presumed author (`unimarc:330`) carries out the authors' creation,
   proposed (`agents/presumed-author?`); one attesting only a function
   Palomar cannot read carries out none (ADR 0180). A translated text is
   its translator's Expression: its authors created the Work. An agent is
   the one the source identifies under that name (the INTERMARC ISNI
   Person, ADR 0046), else the occurrence's local agent (ADR 0063), the node
   reconciliation links to an authority. Its name is written without the
   ISBD punctuation that ends a transcribed heading.

   Each event is keyed by the record's Manifestation. Its claims are as sure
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
  "What `record`'s authors and translators created, by Manifestation
   `manif` (ADR 0070, ADR 0071): `{:authors target :translators target}`,
   each `{:kind :link :target :status}` or nil. A translator created the
   record's own Expression (F28), as sure as R4. The authors created the
   Work (F27), as sure as R4 and R3, when it is stated and asserted, or when
   the text is a translation (the Expression is then the translator's);
   else the Expression (F28), as sure as R4; nothing for a translation whose
   Work is not stated."
  [record manif translated?]
  (when-let [{:keys [expr r4 work r3]} (chain record manif)]
    (let [work-c {:kind :lrmoo/F27_Work_Creation :link :lrmoo/R16_created :target work :status (weak r4 r3)}
          expr-c {:kind :lrmoo/F28_Expression_Creation :link :lrmoo/R17_created :target expr :status (weak r4)}]
      {:translators expr-c
       :authors     (cond
                      (and r3 (= :asserted (weak r4 r3))) work-c
                      translated?                         (when r3 work-c)
                      :else                               expr-c)})))

(defn- occurrences
  "`record`'s agent occurrences, each `{:name :mention :evidence :author?
   :presumed? :translator?}`, the whole name (`mentions/full-name`: a
   body's subordinate units with it, ADR 0113) without its ISBD punctuation: an
   author, a presumed author or a translator by the responsibility the
   source attests (`mentions/attested-relators`, read as `agents/author?`,
   `agents/presumed-author?` and `agents/translator?` read the floor, ADR
   0071 and 0072)."
  [record]
  (for [m (mentions/mentions record)
        :when (= :agent (:type m))
        :let [n  (events/clean (mentions/full-name record m))
              rs (mentions/attested-relators m)]
        :when (and n (not-empty (text/norm n)))]
    {:name n :mention m :evidence (first (or (:evidence m) (get-in m [:source :evidence])))
     :author? (agents/author? (:responsibility m) rs)
     :presumed? (boolean (agents/presumed-author? (:responsibility m) rs))
     :translator? (agents/translator? rs)}))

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
        known  (into {} (for [{:keys [id name via]} (agents/identified record)
                              :when (and name (= :source via))]
                          [(text/norm (or (events/clean name) name)) id]))
        ids    (set (map :id (:entities record)))
        local  (mentions/local-agents record)]
    (concat
     [(entity event kind ekey)
      (claim (if (every? :presumed? cs) :proposed status) event link (model/reference target) nil)]
     (mapcat (fn [{n :name m :mention ev :evidence p? :presumed?}]
               (let [st (if p? :proposed status)]
                 (if-let [id (known (text/norm n))]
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
  (let [occs    (occurrences record)
        authors (seq (filter #(or (:author? %) (:presumed? %)) occs))
        trans   (seq (filter :translator? occs))
        targets (when (or authors trans) (creation-targets record manif (boolean trans)))]
    (concat
     (when-let [t (and authors (:authors targets))] (creation record manif t authors))
     (when-let [t (and trans (:translators targets))] (creation record manif t trans)))))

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
