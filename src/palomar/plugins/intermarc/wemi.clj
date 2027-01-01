(ns palomar.plugins.intermarc.wemi
  "INTERMARC → WEMI derivation (WP-3, ADR 0016). A compiled `:infer` rule that
   reads `:intermarc/*` assertions and mints LRMoo entities, using the embedded
   authority link (the `f145_3` lookup validated in the WP-0 spike) — no fuzzy
   inference for authority-controlled records.

   This slice models the link the data carries directly:

     <mxc:record>                 -> F3_Manifestation (id from ARK)
     its own text                 -> F2_Expression    (id from the record, ADR 0070)
     145 or 144 $3 (title authority) -> F1_Work       (id from the $3, ADR 0171, 0226)
     R4_embodies                  Manifestation -> Expression
     R3_is_realised_in            Work -> Expression

   So records sharing a 145 `$3` share one Work by id alone (ADR 0008):
   lookup-based clustering, no batch state. They share no Expression: the
   link is to the authority of the title, whose record is the work's, and an
   original and its translations carry the same one (ADR 0171). A record
   without `f145` realises a Work keyed by the author and the transcribed
   title, proposed. A record of a performance (type `v`) has no such view: an
   event is no Manifestation (ADR 0223).
   Commit policy (ADR 0014/0016): claims resting on a determinate identifier
   (the ARK, the `145 $3` link) are `:asserted` (certified); the Work of the
   author and the title stays `:proposed`. The string-key floor projection
   (`lrmoo.project`) proposes every Work.

   A `compiled-rule` (not a data rule): it computes content-derived ids, which
   the data DSL deliberately cannot express (the mapping compiler does the same)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.isni :as isni]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.content :as content]
            [palomar.plugins.marcxml :as marcxml]
            [palomar.plugins.statements :as statements]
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

(def ^:private link-fields
  "The fields of a conventional title that link the authority record of a work,
   145 (a title), then 144 (of music), each `[$3 $a]`; and the subfield of a
   144 that says the resource holds but a part of it (`Choix`, `Extraits`)."
  [[:intermarc/f145_3 :intermarc/f145_a nil]
   [:intermarc/f144_3 :intermarc/f144_a :intermarc/f144_l]])

(defn- work-links
  "The title authorities `record`'s 145, then 144, link to: `{:id $3 :title
   :source-field}`, both of one field, the title that of the work, with its part
   and, of music, its medium and number (`marcxml/work-title`; nil when it has
   none), in order. A 144 of a selection names a work of which the resource holds a part,
   and links none."
  [record]
  (let [in-field #(set (keep :fragment (model/evidence-of %)))
        locs     (into {} (map (juxt :id :locator)) (:fragments record))
        of       (fn [p] (when p (filter #(= p (:predicate %)) (:assertions record))))]
    (for [[p title part] link-fields, link (of p)
          :let [beside (fn [q] (some #(when (= (in-field link) (in-field %)) (:value %)) (of q)))]
          :when (not (and part (re-find #"(?iu)^(?:choix|extraits?)$" (str/trim (str (beside part))))))]
      {:id (:value link) :title (or (some #(marcxml/work-title (locs %)) (in-field link)) (beside title)) :source-field p})))

(defn- work-link
  "The first title authority `record` links to (`work-links`), or nil."
  [record]
  (first (work-links record)))

(defn- wemi-productions
  "WEMI entity and link productions for one INTERMARC record (see ns doc): its
   Manifestation, the Expression it embodies, its own, and the Work this
   realises, the one its 145 or 144 `$3` names, else one of its author and title.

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
        ;; the title the resource has in the view: in brackets when the
        ;; cataloguer made it
        shown (fn [t] (cond-> t (some statements/supplied? (statements/of-area record :title)) statements/bracketed))
        m245  (or (field record :canon/title) (field record :intermarc/f245_a))
        title (or m245 (:title link))
        auth  (or (field record :intermarc/f100_3) (agents/work-key record) (field record :intermarc/f100_a))
        ;; the Work: [key title status]
        [wkey wttl wst] (cond
                          link            [(:id link) (:title link) :asserted]
                          (and m245 auth) [[auth (text/norm m245)] m245 :proposed])]
    ;; the Manifestation is Palomar's node: the data.bnf.fr IRI its ARK
    ;; would give names the BnF's description of it, a `skos:Concept`
    ;; (ADR 0158); the record's 003 states the ARK, an identifier of it
    (cond-> [(entity-prod manif :lrmoo/F3_Manifestation mkey prov)]
      m245 (conj (assert-prod manif :lrmoo/R33_has_string (shown m245) prov :asserted))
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
    :intermarc/f144_3   ; -> the same, of music (not of a selection)
    :intermarc/f144_a
    :intermarc/f145_a   ; -> F1_Work title
    :intermarc/f100_3   ; -> F1_Work key (author authority), with no 145 $3
    :intermarc/f245_a   ; -> Manifestation title
    :intermarc/f245_h   ; -> its part's number (ADR 0151)
    :intermarc/f245_i}) ; -> its part's title

(defn- mapped?
  "Whether the projection represents `record`'s field `p`. The author's
   authority keys the Work only when no link names it; a 144 is represented when
   it is the one that does."
  [record p]
  (let [{link :source-field} (work-link record)]
    (and (contains? mapped-source-fields p)
         (not (and (= :intermarc/f100_3 p) link))
         (or (not (#{:intermarc/f144_3 :intermarc/f144_a} p)) (= :intermarc/f144_3 link)))))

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
  (for [[v p] (rest (reduce (fn [m {:keys [id source-field]}] (if (some #(= id (first %)) m) m (conj m [id source-field]))) [] (work-links record)))]
    {:kind  :diagnostic
     :value (dx/loss {:category :dropped :subject (:id record) :edge :projection :source-field p :value v
                      :message  (str "the record links to several title authorities; the Work of " v " is not projected")})}))

(defn coverage
  "How much of a record's INTERMARC fields the LRMoo projection represents:
   `{:mapped M :total T :pct P}`."
  [record]
  (let [fs (source-fields record)
        m  (count (filter (partial mapped? record) fs))
        t  (count fs)]
    {:mapped m :total t :pct (if (pos? t) (quot (* 100 m) t) 0)}))

(defn- performance-loss
  "Why a performance has no WEMI view: the record describes an event. It is no
   Manifestation, and LRMoo's own class of it, the F31 Performance, performs
   one identified Work, which a `Spectacle` record seldom names (a programme
   has several)."
  [record]
  {:kind  :diagnostic
   :value (dx/loss {:category :dropped :subject (:id record) :edge :projection :source-field :intermarc/leader :aspect :class
                    :severity :warning :cause :unimplemented
                    :message  "the record describes a performance, an event, not a publication: no Work, Expression or Manifestation is made of it, and the RDF views and Linked Art do not write it"})})

(defn runner
  "WEMI-derivation productions for one record: the WEMI projection plus a loss
   diagnostic per dropped source field (ADR 0015 / 0016). A performance has no
   projection (ADR 0223), and is declared whole."
  [record]
  (if (content/performance? record)
    [(performance-loss record)]
    (-> (wemi-productions record) (into (loss-productions record)) (into (further-link-losses record)))))

(def rule
  "Compiled `:infer` WEMI-derivation rule (ADR 0016)."
  (rules/compiled-rule {:id :rule.intermarc/derive-wemi :phase :infer :runner runner}))

(defn derive-wemi
  "Run INTERMARC WEMI derivation over `record` (the `:infer` phase). Returns the
   enriched record — Manifestation/Expression entities and the R4 link."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))

(defn with-identified-agent
  "`record` with the person its main entry names, when the field gives that
   person's ISNI (100 `$1`): a `:crm/E21_Person` whose `:iri` is the ISNI URI
   (`isni/iri`), evidenced by the field, so that it is the person of that field
   and of no other. A value that is no valid ISNI identifies nobody, and is
   reported (`isni/unread`). A family has no ISNI of a person, and the 100 of a
   copy's former owner names no agent of the resource: neither makes one."
  [record]
  (let [mains (for [m (when-not (content/performance? record) (mentions/mentions record))
                    :when (and (= "100" (get-in m [:source :field])) (= :agent (:type m)) (= :person (:kind m)))
                    :let [v (some (fn [[c v]] (when (= "1" c) (not-empty (str/trim (str v))))) (get-in m [:source :subfields]))]
                    :when v]
                [v (isni/iri v) (get-in m [:source :evidence])])
        prov  (fn [ev] (model/provenance {:pass :infer :rule :rule.intermarc/derive-wemi :derivation [(:id record)] :evidence ev}))
        bad   (for [[v iri] mains :when (nil? iri)] (isni/unread (:id record) :intermarc/f100_1 v))]
    (cond-> record
      (seq bad) (update :diagnostics (fnil into []) bad)
      true      (update :entities (fnil into [])
                        (for [[_ iri ev] mains :when iri]
                          (model/entity {:id (model/mint-entity-id :crm/E21_Person iri) :kind :crm/E21_Person
                                         :iri iri :key iri :provenance (prov ev)}))))))
