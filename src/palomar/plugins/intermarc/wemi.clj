(ns palomar.plugins.intermarc.wemi
  "INTERMARC → WEMI derivation (WP-3, ADR 0016). A compiled `:infer` rule that
   reads `:intermarc/*` assertions and mints LRMoo entities, using the embedded
   authority link (the `f145_3` lookup validated in the WP-0 spike) — no fuzzy
   inference for authority-controlled records.

   This slice models the link the data carries directly:

     <mxc:record>                 -> F3_Manifestation (id from ARK)
     its own text                 -> F2_Expression    (id from the record, ADR 0070)
     145 $3 (title authority)     -> F1_Work          (id from f145_3, ADR 0171)
     R4_embodies                  Manifestation -> Expression
     R3_is_realised_in            Work -> Expression

   So records sharing a 145 `$3` share one Work by id alone (ADR 0008):
   lookup-based clustering, no batch state. They share no Expression: the
   link is to the authority of the title, whose record is the work's, and an
   original and its translations carry the same one (ADR 0171). A record
   without `f145` realises a Work keyed by the author and the transcribed
   title, proposed.
   Commit policy (ADR 0014/0016): claims resting on a determinate identifier
   (the ARK, the `145 $3` link) are `:asserted` (certified); the Work of the
   author and the title stays `:proposed`. The string-key floor projection
   (`lrmoo.project`) proposes every Work.

   A `compiled-rule` (not a data rule): it computes content-derived ids, which
   the data DSL deliberately cannot express (the mapping compiler does the same)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]))

(defn- field
  "First value of `record`'s assertion with predicate `pred`, or nil."
  [record pred]
  (->> (:assertions record) (filter #(= pred (:predicate %))) first :value))

(defn- entity-prod
  "An `:entity` production of the entity minted from `key`. `iri` (optional) is
   the external authority IRI."
  ([id kind key prov] (entity-prod id kind key prov nil))
  ([id kind key prov iri]
   {:kind  :entity
    :value (model/entity (cond-> {:id id :kind kind :key key :provenance prov}
                           iri (assoc :iri iri)))}))

(defn- assert-prod
  "An `:assertion` production. `status` is the commit decision: `:asserted`
   for claims resting on a determinate identifier (the ARK, the `145 $3` link),
   `:proposed` for inferred-but-unproven claims. Defaults to `:proposed`."
  ([subject predicate value prov] (assert-prod subject predicate value prov :proposed))
  ([subject predicate value prov status]
   {:kind  :assertion
    :value (model/assertion {:subject subject :predicate predicate :value value
                             :status status :provenance prov})}))

(defn- work-link
  "The title authority `record`'s 145 links to: `{:id $3 :title $a}`, both of
   one field, the first that has a `$3` (`:title` nil when it has no `$a`);
   nil when none has."
  [record]
  (let [in-field #(set (keep :fragment (model/evidence-of %)))
        of       (fn [p] (filter #(= p (:predicate %)) (:assertions record)))]
    (when-let [link (first (of :intermarc/f145_3))]
      {:id    (:value link)
       :title (some #(when (= (in-field link) (in-field %)) (:value %)) (of :intermarc/f145_a))})))

(defn- wemi-productions
  "WEMI entity and link productions for one INTERMARC record (see ns doc): its
   Manifestation, the Expression it embodies, its own, and the Work this
   realises, the one its 145 `$3` names, else one of its author and title.

   Commit policy (ADR 0014/0016): what rests on a determinate identifier is
   `:asserted` (certified): the Manifestation and its Expression are the
   record's (ARK), the linked Work is its authority's (`145 $3`). The Work of
   an author and a transcribed title is a guess, and stays `:proposed`."
  [record]
  (let [rid   (:id record)
        prov  (model/provenance {:pass :infer :rule :rule.intermarc/derive-wemi :derivation [rid]})
        mkey  [(str rid)]
        manif (model/mint-entity-id :lrmoo/F3_Manifestation mkey)
        link  (work-link record)
        ;; the title as the floor reads it: a part's title is the part's
        ;; (ADR 0151)
        m245  (or (field record :canon/title) (field record :intermarc/f245_a))
        title (or m245 (:title link))
        auth  (or (field record :intermarc/f100_3) (field record :intermarc/f100_a))
        ;; the Work: [key title status]
        [wkey wttl wst] (cond
                          link            [(:id link) (:title link) :asserted]
                          (and m245 auth) [[auth (text/norm m245)] m245 :proposed])]
    ;; the Manifestation is Palomar's node: the data.bnf.fr IRI its ARK
    ;; would give names the BnF's description of it, a `skos:Concept`
    ;; (ADR 0158); the record's 003 states the ARK, an identifier of it
    (cond-> [(entity-prod manif :lrmoo/F3_Manifestation mkey prov)]
      m245 (conj (assert-prod manif :lrmoo/R33_has_string m245 prov :asserted))
      ;; the Manifestation embodies an Expression, its own (ADR 0070), keyed
      ;; as the floor projection keys it, a record with no title too
      :always
      (into (let [ekey (cond-> [:record rid] title (conj (text/norm title)))
                  expr (model/mint-entity-id :lrmoo/F2_Expression ekey)
                  work (when wkey (model/mint-entity-id :lrmoo/F1_Work wkey))]
              (cond-> [(entity-prod expr :lrmoo/F2_Expression ekey prov)
                       (assert-prod manif :lrmoo/R4_embodies (model/reference expr) prov :asserted)]
                work          (into [(entity-prod work :lrmoo/F1_Work wkey prov)
                                     (assert-prod work :lrmoo/R3_is_realised_in (model/reference expr) prov wst)])
                (and work wttl) (conj (assert-prod work :lrmoo/R33_has_string wttl prov wst))))))))

(def mapped-source-fields
  "INTERMARC fields the current LRMoo projection represents. Every other
   `:intermarc/*` field a record carries is reported as loss (ADR 0015); as
   WEMI derivation grows (agents, more attributes, …) this set grows and loss
   shrinks — the loss report tracks the improvement."
  #{:intermarc/f145_3   ; -> F1_Work id
    :intermarc/f145_a   ; -> F1_Work title
    :intermarc/f100_3   ; -> F1_Work key (author authority), with no 145 $3
    :intermarc/f245_a   ; -> Manifestation title
    :intermarc/f245_h   ; -> its part's number (ADR 0151)
    :intermarc/f245_i}) ; -> its part's title

(defn- mapped?
  "Whether the projection represents `record`'s field `p`. The author's
   authority keys the Work only when no 145 names it."
  [record p]
  (and (contains? mapped-source-fields p)
       (not (and (= :intermarc/f100_3 p) (work-link record)))))

(defn- source-fields [record]
  (->> (:assertions record)
       (map :predicate)
       (filter #(= "intermarc" (namespace %)))
       distinct))

(defn- loss-productions
  "A loss diagnostic (ADR 0015) for each source field the projection drops."
  [record]
  (for [p (source-fields record)
        :when (not (mapped? record p))]
    {:kind  :diagnostic
     :value (dx/loss {:category     :dropped
                      :subject      (:id record)
                      :edge         :projection
                      :source-field p
                      :message      (str (name p) " not represented in the LRMoo view")})}))

(defn- further-link-losses
  "A loss for each title authority `record` links to beyond the first
   (`work-link`): a resource that carries several works realises, in this
   view, one."
  [record]
  (for [v (rest (distinct (keep #(when (= :intermarc/f145_3 (:predicate %)) (:value %)) (:assertions record))))]
    {:kind  :diagnostic
     :value (dx/loss {:category :dropped :subject (:id record) :edge :projection :source-field :intermarc/f145_3 :value v
                      :message  (str "the record links to several title authorities; the Work of " v " is not projected")})}))

(defn coverage
  "How much of a record's INTERMARC fields the LRMoo projection represents:
   `{:mapped M :total T :pct P}`."
  [record]
  (let [fs (source-fields record)
        m  (count (filter (partial mapped? record) fs))
        t  (count fs)]
    {:mapped m :total t :pct (if (pos? t) (quot (* 100 m) t) 0)}))

(defn runner
  "WEMI-derivation productions for one record: the WEMI projection plus a loss
   diagnostic per dropped source field (ADR 0015 / 0016)."
  [record]
  (-> (wemi-productions record) (into (loss-productions record)) (into (further-link-losses record))))

(def rule
  "Compiled `:infer` WEMI-derivation rule (ADR 0016)."
  (rules/compiled-rule {:id :rule.intermarc/derive-wemi :phase :infer :runner runner}))

(defn derive-wemi
  "Run INTERMARC WEMI derivation over `record` (the `:infer` phase). Returns the
   enriched record — Manifestation/Expression entities and the R4 link."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))

(defn- isni->uri
  "ISNI authority URI from an INTERMARC 100 $1 value like \"ISNI0000000122762442\"
   (keep the 16 ISNI characters)."
  [isni]
  (str "https://isni.org/isni/" (str/replace (str isni) #"[^0-9X]" "")))

(defn with-identified-agent
  "Mint a first-class, authority-identified agent when the INTERMARC main entry
   carries an ISNI (100 $1): a `:crm/E21_Person` entity whose `:iri` is the ISNI
   URI. Because that IRI is a *determinate* identifier the agent identity is
   certified — the gold for agent reconciliation, which the string-only
   canonical floor (ADR 0003) cannot hold. The Person's name is the controlled
   `:canon/agent` already on the record; the Linked Art export surfaces the
   identified Person.

   V1 scope, stated plainly: one agent (the 100 main entry); no explicit creation
   event (the association is implicit — one main author per record); no
   cross-record agent de-duplication (that is ADR 0018 proper, though two records
   with the same ISNI already mint the same id by content); other spokes carry no
   authority id, so they get a label-only creator. A no-op without an ISNI."
  [record]
  (if-let [isni (field record :intermarc/f100_1)]
    (let [iri  (isni->uri isni)
          id   (model/mint-entity-id :crm/E21_Person iri)
          prov (model/provenance {:pass :infer :rule :rule.intermarc/derive-wemi :derivation [(:id record)]})]
      (update record :entities (fnil conj [])
              (model/entity {:id id :kind :crm/E21_Person :iri iri :key iri :provenance prov})))
    record))
