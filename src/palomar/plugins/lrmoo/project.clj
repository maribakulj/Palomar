(ns palomar.plugins.lrmoo.project
  "Canonical → WEMI projection — the *generic* pivot (ADR 0013 §2: the LRMoo
   plugin owns projection).

   It reads only the canonical floor (`:canon/agent`, `:canon/title`) and mints a
   WEMI graph, so **any** spoke that maps to canonical (via shape + mapping) gets
   an LRMoo view — not just INTERMARC. This is the two-rung ladder's graceful
   degradation (ADR 0013) made real: where `intermarc/derive-wemi` is the *enriched*
   projection that exploits the native `145 $3` authority link, this is the
   floor projection every format shares.

   Honest limits:
   - Canonical carries **no link to a title's authority**, so a Work is a guess,
     keyed by the creator (its name, and the authority numbers its source gives
     it) and the normalised title, but for a BnF UNIMARC record that links its
     uniform title (`linked-work`). That key under-merges title variants
     (measured: recall ~0.43, `docs/spikes/entity-resolution.md`) — the price of
     projecting from the floor.
   - WEMI needs an Expression to connect Work and Manifestation (LRMoo has no
     direct Work–Manifestation link); canonical gives nothing to characterise it
     (language/form), so a minimal Expression is minted to carry the chain: the
     record's own, its R4 stated, since every Manifestation embodies one
     (ADR 0070); only the Work, which clusters editions, is proposed.
   - Loss (ADR 0015, projection edge — ADR 0033): unrepresented `:canon/*` fields are `:dropped`;
     >=2 distinct languages (parallel-language titles = multiple Expressions) make
     the floor's single Expression `:under-specified` (ADR 0013 graceful
     degradation); an `uncertain` title collapsed to one alternative is
     `:ambiguity-collapsed`. Minted claims default to `:proposed` (ADR 0005)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.lrmoo.described :as described]
            [palomar.plugins.marcxml :as marcxml]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.statement-export :as statement-export]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]))

(defn- first-literal
  "First string-valued assertion for `pred` in `record`. Works whether the
   canonical value is a record-level literal (`:canon/agent \"Hugo\"`) or lives on
   a qualified fragment (`:canon/title` referencing a fragment that carries the
   string), so the projection is agnostic to how a spoke shaped its canonical."
  [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       first
       :value))

(defn- uncertain-title
  "First `uncertain` (ADR 0001 multiplicity) `:canon/title` value in `record`,
   or nil. Used only when no literal title is present."
  [record]
  (->> (:assertions record)
       (filter #(= :canon/title (:predicate %)))
       (map :value)
       (filter model/uncertain-value?)
       first))

(defn- title-of
  "The title string for the Work/Expression: a literal when present, else the
   first string alternative of an uncertain `:canon/title`. Without this, an
   uncertain title would be silently skipped and no Expression minted."
  [record]
  (or (first-literal record :canon/title)
      (first (filter string? (:value/alternatives (uncertain-title record))))))

(defn- work-title-of
  "The title that keys the Work/Expression and so decides whether a Work is minted:
   the *uniform* title (`:canon/uniform-title`) when present, the part of it
   that names the work when its field says which (`marcxml/uniform-work-title`:
   not its language or \"Selections\", ADR 0155), else the transcribed
   `title-of`. The single source of the 'the Expression has a title' condition — the
   loss accounting (`language-losses`/`ambiguity-losses`) keys on this too, so it
   stays consistent with what `wemi-productions` actually mints."
  [record]
  (or (marcxml/uniform-work-title record) (first-literal record :canon/uniform-title) (title-of record)))

(defn- with-evidence-of
  "`prov` with the evidence (ADR 0031) of `record`'s `:canon/title` or
   `:canon/uniform-title` assertions whose value is `v`: a WEMI string is
   attested where the title it copies is."
  [prov record v]
  (let [ev (into [] (comp (filter #(and (#{:canon/title :canon/uniform-title} (:predicate %)) (= v (:value %))))
                          (mapcat model/evidence-of)
                          (distinct))
                 (:assertions record))]
    (cond-> prov (seq ev) (assoc :evidence ev))))

(defn- entity-prod [id kind key prov]
  {:kind :entity :value (model/entity {:id id :kind kind :key key :provenance prov})})

(defn- assert-prod
  "An `:assertion` production. `status` is the commit decision: `:asserted`
   for transcription (the record's own title), `:proposed` for the string-key
   WEMI inference. Defaults to `:proposed` — the floor has no determinate id."
  ([subject predicate value prov] (assert-prod subject predicate value prov :proposed))
  ([subject predicate value prov status]
   {:kind  :assertion
    :value (model/assertion {:subject subject :predicate predicate :value value
                             :status status :provenance prov})}))

(defn- distinct-langs
  "Distinct languages of the record's titles: the `:canon/lang` of its
   `:canon/title` and `:canon/uniform-title` fragments, lower-cased (one per
   parallel-language title). A note's language says nothing about the
   Expression's, so it is not read."
  [record]
  (->> [:canon/title :canon/uniform-title]
       (mapcat #(qualified/values record % :canon/lang))
       (keep :coord)
       (filter string?)
       (map text/lower)
       distinct))

(defn- unimarc? [record] (= "unimarc" (some-> (:kind record) namespace)))

(defn- linked-work
  "The title authority a BnF UNIMARC `record` links its uniform title to, as the
   Work of an INTERMARC 145 or 144 `$3` is read (ADR 0171, 0226): `{:id :title}`
   of the first 500 that has a `$3` and does not say that the resource holds but
   a part of the work (`$w Extraits`). Nil for another agency's record, whose
   numbers name its own authorities."
  [record]
  (when (unimarc? record)
    (some (fn [{{:keys [tag subfields]} :locator}]
            (when (= "500" tag)
              (let [of (fn [c] (some (fn [[k v]] (when (= c k) (some-> v str/trim not-empty))) subfields))]
                (when (and (of "3") (not (re-find #"(?iu)^(?:choix|extraits?)$" (str (of "w"))))
                           (mentions/authority-record record :unimarc subfields "3"))
                  {:id (of "3") :title (of "a")}))))
          (:fragments record))))

(defn- unmarked
  "Title `t` of `record` without the ISBD mark that ends a MARC 21 subfield and
   introduces the next one (`Ala itke, aitini =`): it is no part of the title. A
   title that is a mark alone is kept."
  [record t]
  (let [v (when (and t (= :marc21 (mentions/source-format record))) (str/trim (statement-export/unmarked t)))]
    (if (str/blank? v) t v)))

(defn- wemi-productions
  "WEMI productions from the canonical floor: Manifestation and the Expression
   it embodies always, a record with no title too; Work when it has a title and
   a creator.

   Uniform-title bridging (the WEMI-derivation recall step, ADR 0003 growth): the
   Manifestation keeps the *transcribed* `:canon/title`, but the Work/Expression
   identity key — and their R33 string — use the *uniform* title
   (`:canon/uniform-title`, e.g. MARC 240) when the record carries one. So two
   editions whose transcribed titles differ but whose uniform title agrees mint the
   *same* Work id and cluster (measured: `docs/eval/bibr-work-clustering.md`). Records
   with no uniform title fall back to the transcribed title.

   A BnF UNIMARC record that links its uniform title to an authority realises
   that Work, stated (`linked-work`); and a UNIMARC record's Expression is keyed
   by the transcribed title, as the INTERMARC record of the same resource keys
   it: one record in two formats embodies one Expression (ADR 0226)."
  [record]
  (let [rid        (:id record)
        prov       (model/provenance {:pass :infer :rule :rule.lrmoo/project :derivation [rid]})
        mkey       [(str rid)]
        manif      (model/mint-entity-id :lrmoo/F3_Manifestation mkey)
        title      (title-of record)
        work-title (work-title-of record)
        ;; the Expression's string is the whole uniform title, which names
        ;; what of the work it is (a translation, a selection, ADR 0155)
        uniform    (first-literal record :canon/uniform-title)
        expr-title (or uniform work-title)
        ;; a WEMI string is attested where the uniform title is
        ev-title   (or uniform work-title)
        ;; only a creator keys the Work: an edition credited only to its
        ;; publisher or a contributor has no derivable Work
        agent      (agents/work-key record)
        link       (linked-work record)
        expr-key   (if (unimarc? record) (or title work-title) work-title)]
    (cond-> [(entity-prod manif :lrmoo/F3_Manifestation mkey prov)]
      ;; the Manifestation's own *transcribed* title is transcription -> certified
      ;; the Expression it embodies is its own (ADR 0070): keyed by the record,
      ;; R4 stated; the Work below is string-key inference -> :proposed, and
      ;; keys on the uniform title when present.
      title      (conj (assert-prod manif :lrmoo/R33_has_string (unmarked record title) (with-evidence-of prov record title) :asserted))
      ;; the Expression is the record's own (ADR 0041, 0070): which other
      ;; record carries the same one, the floor cannot say; the Work, keyed by
      ;; creator and title, is what clusters editions, proposed
      :always (into (let [wkey (cond link                   (:id link)
                                     (and agent work-title) [agent (text/norm work-title)])
                          wst  (if link :asserted :proposed)
                          wttl (if link (:title link) work-title)
                          ;; a single stated language belongs to the Expression,
                          ;; not the Work: an original and its translation are
                          ;; one Work, two Expressions
                          lang (when work-title (let [ls (distinct-langs record)] (when (= 1 (count ls)) (first ls))))
                          ekey (cond-> [:record rid] expr-key (conj (text/norm expr-key)) lang (conj lang))
                          expr (model/mint-entity-id :lrmoo/F2_Expression ekey)
                          work (when wkey (model/mint-entity-id :lrmoo/F1_Work wkey))]
                      ;; F1 and F2 minted from the same key are distinct ids: the
                      ;; kind is part of the content hash (`mint-entity-id`).
                      (cond-> [(entity-prod expr :lrmoo/F2_Expression ekey prov)
                               (assert-prod manif :lrmoo/R4_embodies (model/reference expr) prov :asserted)]
                        work-title (conj (assert-prod expr :lrmoo/R33_has_string (unmarked record expr-title) (with-evidence-of prov record ev-title)))
                        work (into [(entity-prod work :lrmoo/F1_Work wkey prov)
                                    (assert-prod work :lrmoo/R3_is_realised_in (model/reference expr) prov wst)])
                        (and work wttl) (conj (assert-prod work :lrmoo/R33_has_string (unmarked record wttl) (with-evidence-of prov record ev-title) wst))))))))

(def mapped-source-fields
  "Canonical predicates the WEMI projection represents. Every other `:canon/*`
   assertion a record carries is reported as loss (ADR 0015)."
  #{:canon/title          ; -> R33 strings (Manifestation / Expression / Work)
    :canon/uniform-title  ; -> Work/Expression key + R33 (uniform-title bridging)
    :canon/agent})        ; -> F1_Work key (creator); its :canon/role only selects
                          ;    which agent, and is not itself represented

(defn- source-fields
  "Distinct `:canon/*` predicates the record carries, excluding the in-graph
   loss marker (which is machinery, not source content)."
  [record]
  (->> (:assertions record)
       (map :predicate)
       (filter #(= "canon" (namespace %)))
       (remove #{:canon/loss-marker})
       distinct))

(defn- language-keyed?
  "True when the record's title languages key an Expression, which
   `language-losses` then accounts for."
  [record]
  (boolean (and (work-title-of record) (seq (distinct-langs record)))))

(defn- dropped-losses
  "A `:dropped` / `:projection` loss for each canonical field the projection does not
   represent. A `:canon/lang` that keys an Expression is handled by
   `language-losses`, since with several languages it is an
   *under-specification*, not a plain drop; any other (a note's) is dropped."
  [record]
  (for [p (source-fields record)
        :when (and (not (contains? mapped-source-fields p))
                   (not (and (= :canon/lang p) (language-keyed? record))))]
    {:kind  :diagnostic
     :value (dx/loss {:category     :dropped
                      :subject      (:id record)
                      :edge         :projection
                      :source-field p
                      :message      (str (name p) " not represented in the LRMoo view")})}))

(defn- language-losses
  "Language-driven loss (ADR 0015). When a title produced an Expression and the
   canonical layer carries >=2 languages, the floor mints *one* Expression where
   the source implies several → `:under-specified`. With exactly one language, the
   language is simply not carried onto the Expression → `:dropped`."
  [record]
  (let [n (count (distinct-langs record))]
    (cond
      (not (work-title-of record)) []   ; no title -> no title's language to report
      (>= n 2) [{:kind  :diagnostic
                 :value (dx/loss {:category     :under-specified
                                  :subject      (:id record)
                                  :edge         :projection
                                  :source-field :canon/lang
                                  :aspect       :granularity
                                  :message      (str n " language expressions collapsed to one"
                                                     " — Expression level under-specified")})}]
      (= n 1) [{:kind  :diagnostic
                :value (dx/loss {:category     :dropped
                                 :subject      (:id record)
                                 :edge         :projection
                                 :source-field :canon/lang
                                 :message      ":canon/lang keys the Expression but is not carried onto it as a value"})}]
      :else [])))

(defn coverage
  "How much of a record's canonical fields the WEMI projection represents:
   `{:mapped M :total T :pct P}`."
  [record]
  (let [fs (source-fields record)
        m  (count (filter mapped-source-fields fs))
        t  (count fs)]
    {:mapped m :total t :pct (if (pos? t) (quot (* 100 m) t) 0)}))

(defn- ambiguity-losses
  "Ambiguity loss (ADR 0015): when the Work/Expression title was taken from an
   `uncertain` `:canon/title` (no literal won, and no uniform title pre-empted it),
   the projection forced one of N candidates → `:ambiguity-collapsed`, tied to the
   assertion IR's multiplicity (ADR 0001). A uniform title, when present, becomes the
   chain's title instead — so the uncertain transcribed title is not collapsed and
   no ambiguity loss is reported."
  [record]
  (if (and (nil? (first-literal record :canon/uniform-title))
           (nil? (first-literal record :canon/title))
           (some string? (:value/alternatives (uncertain-title record))))
    [{:kind  :diagnostic
      :value (dx/loss {:category     :ambiguity-collapsed
                       :subject      (:id record)
                       :edge         :projection
                       :source-field :canon/title
                       :message      "uncertain :canon/title collapsed to one alternative"})}]
    []))

(defn- runner
  "Projection productions for one record: the WEMI graph plus loss diagnostics —
   dropped canonical fields, the language under-specification, and an uncertain-
   title ambiguity collapse (ADR 0015 / 0013)."
  [record]
  (-> (vec (or (described/productions record :rule.lrmoo/project) (wemi-productions record)))
      (into (dropped-losses record))
      (into (language-losses record))
      (into (ambiguity-losses record))))

(def rule
  "Compiled `:infer` canonical→WEMI projection rule (ADR 0013)."
  (rules/compiled-rule {:id :rule.lrmoo/project :phase :infer :runner runner}))

(defn project
  "Run the canonical→WEMI projection over `record` (the `:infer` phase). Returns
   the enriched record — WEMI entities and the R3/R4 links, derived from the
   canonical floor alone."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
