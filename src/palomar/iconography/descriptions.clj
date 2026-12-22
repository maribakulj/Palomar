(ns palomar.iconography.descriptions
  "The iconographic description of a record, translated into another
   vocabulary (ADR 0092).

   `descriptions` finds what a projected record says its object shows or its
   text is about: the subject concepts, persons and places of a museum
   object (`:lido/subject-*`), the subjects of a bibliographic record
   (`:canon/subject`). `translate-record` puts beside each what a mapping
   set lets one say in the target vocabulary (`palomar.iconography.transfer`):

   - the source's own subject stays as it is. A translation is a claim of
     Palomar's, under the rule `:rule.iconography/translate`, derived from the
     source's claim and evidenced by the row of the mapping set it applies;
   - it is written as the record writes its subjects, and linked as the
     source's subject is (`P62_depicts` stays `P62_depicts`): so every
     exporter that writes a subject writes it, and none needs to know;
   - it is `:asserted` when the source's link and the mapping both are, else
     `:proposed`: withheld from a plain export, for `palomar apply-repairs`;
   - what does not carry over is a loss, on the `:translation` edge: a
     concept with no answer is dropped, a broader answer is less precise, a
     compound loses that its parts were one subject."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.iconography.iconclass :as iconclass]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.transfer :as transfer]
            [palomar.model :as model]
            [palomar.plugins.lido-rules :as lido-rules]
            [palomar.plugins.subjects :as subjects]))

(def rule-id "The rule a translated subject is stated by." :rule.iconography/translate)

(def ^:private lido-subjects [:lido/subject-concept :lido/subject-person :lido/subject-place])

(defn translated?
  "True when a translation states assertion `a`."
  [a]
  (= rule-id (get-in a [:provenance :rule])))

;; ---------------------------------------------------------------------------
;; What a record describes
;; ---------------------------------------------------------------------------

(defn- link-to
  "The assertion that the object depicts, or the text is about, `node`, read
   from what `claim` is: a record may show a concept and also mean it."
  [assertions node claim]
  (let [links (filter #(and (#{:crm/P62_depicts :crm/P129_is_about :crm/P2_has_type} (:predicate %))
                            (= node (get-in % [:value :value/target])))
                      assertions)
        read? (set (model/evidence-of claim))]
    (or (first (filter #(some read? (model/evidence-of %)) links)) (first links))))

(defn- lido-descriptions [record live]
  (for [a live
        :when (and (some #{(:predicate a)} lido-subjects) (= (:id record) (:subject a)) (model/structured-value? (:value a)))
        :let [f    (:value/fields (:value a))
              node (lido-rules/subject-node (:id record) (:predicate a) f)
              link (link-to live node a)]]
    {:claim a :label (or (:label f) (:name f)) :link link
     :iris  (distinct (remove str/blank? (cons (:uri f) (some-> (:other-ids f) (str/split #"; ")))))
     :shows (if (= :crm/P62_depicts (:predicate link)) :depicts :about)}))

(defn- floor-descriptions [record live]
  (let [node-of (into {} (for [a live :when (subjects/subject-link? a) f (keep :fragment (model/evidence-of a))] [f a]))]
    (for [s (subjects/occurrences record)
          :let [claim (first (filter #(and (= (:fragment s) (:subject %)) (= :canon/subject (:predicate %))) live))
                coded (when-let [[scheme] (seq (filter #(and (:scheme s) (= (:scheme s) (schemes/marc-code %))) (schemes/scheme-ids)))]
                        (:iri (schemes/coin scheme (or (:id s) (:heading s)))))]]
      {:claim claim :label (:heading s) :link (node-of (:fragment s)) :subject s
       :iris  (filterv some? [(subjects/iri-id s) coded])
       :shows (if (= :depicts (:relation s)) :depicts :about)})))

(defn descriptions
  "What projected `record` says its object shows, or its text is about, its
   translations left out: `{:claim assertion :label :iris [iri…] :shows
   :depicts|:about :link assertion}`, the `:link` the claim of the CRM view
   that says so, when it has one."
  [record]
  (let [live (remove model/out-of-force? (:assertions record))]
    (vec (remove (comp translated? :claim) (concat (lido-descriptions record live) (floor-descriptions record live))))))

;; ---------------------------------------------------------------------------
;; Its translation
;; ---------------------------------------------------------------------------

(defn- by-concept
  "Description `d` once for each concept of the source vocabulary its ids
   name, which `said` then tells apart: a source may give one subject two."
  [{:keys [from-id]} {:keys [iris] :as d}]
  (let [own?  #(= from-id (:scheme (schemes/identify %)))
        owned (distinct (map schemes/canonical (filter own? iris)))]
    (if (< (count owned) 2)
      [d]
      (for [o owned] (assoc d :iris (into [o] (remove own?) iris) :one-of-several? true)))))

(defn- source-concept
  "The concept of the vocabulary translated from that description `d` names:
   `[iri]` by one of its ids, or, when it has none and `:labels?` says its
   words are that vocabulary's terms, by its label; else `[nil why]`:
   `:other-vocabulary`, `:unknown-label`, `:ambiguous-label`."
  [{:keys [from from-id labels?]} {:keys [iris label]}]
  (if-let [own (first (filter #(= from-id (:scheme (schemes/identify %))) iris))]
    [(schemes/canonical own)]
    (if (or (not labels?) (nil? from) (seq iris))
      [nil :other-vocabulary]
      (let [cs (schemes/by-label from label)]
        (case (count cs) 0 [nil :unknown-label] 1 [(first cs)] [nil :ambiguous-label])))))

(defn- target-label
  "What names an answer's object: its label, else its notation, else nil (a
   number is no name)."
  [{:keys [to lang]} {:keys [object mapping]}]
  (or (some-> to (schemes/concept object) (schemes/label lang))
      (when (= object (:object mapping)) (:object-label mapping))
      (iconclass/iri->notation object)))

(defn- shown-as
  "Answer `a` as a reader is shown it: its label, else its id, else its IRI."
  [{:keys [label object]}]
  (or label (:local (schemes/identify object)) object))

(defn say
  "What a description `{:iris [iri…] :label}` is in the target vocabulary of
   `ctx` (`context`): `{:concept :outcome :answers}`, the outcomes those of
   `transfer/outcomes`, and
   - `:already`: it is said in the target vocabulary itself;
   - `:other-vocabulary`: it is in neither;
   - `:unknown-label`, `:ambiguous-label`: its words are no term of the source
     vocabulary, or are the label of several of its concepts."
  [{:keys [index to-id] :as ctx} {:keys [iris] :as d}]
  (let [[concept why] (source-concept ctx d)]
    (cond
      (some #(= to-id (:scheme (schemes/identify %))) iris) {:outcome :already :answers []}
      concept (let [{:keys [outcome answers]} (transfer/translate index concept)]
                {:concept concept :outcome outcome
                 :answers (vec (for [a answers] (assoc a :label (target-label ctx a))))})
      :else   {:outcome why :answers []})))

(defn report-entry
  "What `said` (`say`) of a description, as reports give it: each answer with
   the row of the mapping set it applies, in place of the mapping."
  [{:keys [concept outcome answers]}]
  (cond-> {:outcome outcome
           :answers (vec (for [{:keys [mapping through] :as a} answers]
                           (cond-> (assoc (select-keys a [:object :relation :status :steps]) :label (shown-as a) :set (:set mapping) :row (:row mapping))
                             through (assoc :through through))))}
    concept (assoc :concept concept)))

(defn- provenance [d {:keys [mapping]}]
  (model/provenance {:pass :infer :rule rule-id :derivation [(model/assertion-id (:claim d))]
                     :evidence (concat (model/evidence-of (:claim d))
                                       [{:source   {:uri (:set mapping)}
                                         :selector {:type :row :value (str (:row mapping))}}])}))

(defn- said-before
  "The label and the status-free fields by which `record` already says `iri`
   as translation of a subject of description `d`, or nil. Said again, it
   takes them: another label would be another claim, which no decision taken
   on the first would reach."
  [record subject-type iri]
  (some (fn [a] (let [f (:value/fields (:value a))]
                  (when (and (translated? a) (= :lido/subject-concept (:predicate a)) (= iri (:uri f)) (= subject-type (:subject-type f))) f)))
        (:assertions record)))

(defn- lido-claims
  "As the importer reads a subject concept: its label, the concept, and the
   link of the CRM view."
  [record d answer label status prov]
  (let [iri   (:object answer)
        rid   (:id record)
        node  (lido-rules/concept-node rid {:uri iri})
        type  (if (= :depicts (:shows d)) "description" "interpretation")
        old   (said-before record type iri)
        label (if old (:label old) label)
        claim (fn [subj p v] (model/assertion {:subject subj :predicate p :value v :status status :provenance prov
                                               :confidence (:confidence (:mapping answer))}))]
    (concat
     (when label [(claim rid :lido/subject label)])
     [(claim rid :lido/subject-concept (model/structured (cond-> {:uri iri :subject-type type} label (assoc :label label))))]
     (when-let [l (:link d)]
       (concat [(model/entity {:id node :kind :crm/E55_Type :iri iri :key [iri] :provenance prov})]
               (when label [(claim node :crm/P190_has_symbolic_content label)])
               [(claim (:subject l) (:predicate l) (model/reference node))])))))

(defn- translation-fragment
  "The fragment of `record` that says subject `fragment` as `iri`: the one it
   has, else a new one. Its id comes from the two, not from its rank: a
   decision taken on it is carried to a new import by that id (ADR 0067), and
   must not reach another concept when the table has changed."
  [record fragment iri]
  (let [source [rule-id fragment iri]
        n      (Long/parseLong (model/sha256-hex (pr-str source) 12) 16)]
    (model/fragment {:id (model/mint-fragment-id (:id record) [:canon/subject-translation n]) :source source})))

(defn- floor-claims [record {s :subject :as d} answer label status prov]
  (let [iri   (:object answer)
        rid   (:id record)
        frag  (translation-fragment record (:fragment s) iri)
        sid   (:id frag)
        ;; said before, it keeps its heading and kind, as `said-before`
        old   (fn [p] (some #(when (and (= sid (:subject %)) (= p (:predicate %))) (:value %)) (:assertions record)))
        label (or (old :canon/subject) label iri)
        kind  (or (old :canon/subject-kind) (if (= :exact (:relation answer)) (:kind s) :topic))
        claim (fn [subj p v] (model/assertion {:subject subj :predicate p :value v :status status :provenance prov
                                               :confidence (:confidence (:mapping answer))}))
        code  (schemes/marc-code (:scheme (schemes/identify iri)))]
    (concat
     [frag
      (claim rid :canon/subject (model/reference sid))
      (claim sid :canon/subject label)
      (claim sid :canon/subject-kind (or kind :topic))
      (claim sid :canon/subject-relation (:relation s))
      (claim sid :canon/subject-id iri)]
     (when code [(claim sid :canon/subject-scheme code)])
     (when-let [l (:link d)]
       (let [class (subjects/node-class (or kind :topic) (:relation s))
             node  (model/mint-entity-id class iri)
             prov  (update prov :evidence #(into [{:fragment sid}] (remove :fragment) %))]
         [(model/entity {:id node :kind class :iri iri :key iri :provenance prov})
          (model/assertion {:subject node :predicate :crm/P190_has_symbolic_content :value label :status status :provenance prov})
          (model/assertion {:subject (:subject l) :predicate (:predicate l) :value (model/reference node) :status status
                            :confidence (:confidence (:mapping answer)) :provenance prov})])))))

(defn- held-otherwise
  "The entity of `record`, not a translation's, that has the IRI of answer
   `a` as something else than a concept: a person, a place. One IRI is one
   class, and a subject is no identity claim on a person (ADR 0061)."
  [record a]
  (some #(when (and (= (:object a) (:iri %)) (not= :crm/E55_Type (:kind %)) (not= rule-id (get-in % [:provenance :rule]))) %)
        (:entities record)))

(defn loss-towards?
  "True when diagnostic `x` is a loss of a translation into vocabulary
   `scheme`."
  [scheme x]
  (and (= :translation (dx/loss-edge x))
       (some #(= (schemes/base scheme) (get-in % [:source :uri])) (model/evidence-of x))))

(defn- losses
  "What the translation of description `d` into vocabulary `to-id` loses, by
   its `outcome`, its sure `answers`, and those of its answers `barred`
   (`held-otherwise`)."
  [record to-id d outcome answers barred]
  (let [p    (:predicate (:claim d))
        loss (fn [category aspect msg & [cause]]
               (dx/loss (cond-> {:category category :subject (:id record) :edge :translation :source-field p :aspect aspect
                                 :value (or (:label d) (first (:iris d))) :message msg
                                 :provenance (model/provenance {:pass :infer :rule rule-id :derivation [(model/assertion-id (:claim d))]
                                                                :evidence [{:source {:uri (schemes/base to-id)}}]})}
                          cause (assoc :cause cause))))
        said (str (pr-str (or (:label d) (first (:iris d)))) (when (:one-of-several? d) (str " (" (first (:iris d)) ")")))
        out  (or (some #(when (= :part (:relation %)) (:outside (:mapping %))) answers) 0)]
    (concat
     (for [a barred]
       (loss :dropped :value (str said " is " (pr-str (shown-as a)) ", which the record holds as " (name (:kind (held-otherwise record a)))
                                  ": it is not said as a concept") :unimplemented))
     (case outcome
       (:exact :already :other-vocabulary) []
       :parts    [(loss :coerced :relation (str said " is said by its parts, " (count (filter #(= :part (:relation %)) answers))
                                                " of them: that they are one subject is not said"
                                                (when (pos? out) (str ", nor " out (if (= 1 out) " part" " parts") " outside the target vocabulary")))
                        :inexpressible)]
       :broader  (for [a answers :when (= :broad (:relation a))]
                   (loss :under-specified :granularity
                         (str said " becomes the broader " (pr-str (shown-as a))
                              (when (pos? (:steps a)) (str ", by its ancestor " (:steps a) " up")))))
       :proposed [(loss :dropped :value (str said " has only proposed equivalents: none is stated until a curator accepts it"))]
       :no-equivalent [(loss :dropped :value (str said " has no equivalent, by a curator's search") :inexpressible)]
       :related-only  [(loss :dropped :value (str said " is only related to concepts of the target vocabulary"))]
       :unknown-label [(loss :dropped :value (str said " is no term of the source vocabulary"))]
       :ambiguous-label [(loss :ambiguity-collapsed :value (str said " names several concepts of the source vocabulary: none is taken"))]
       :unknown-concept [(loss :dropped :value (str said " is no concept of the source vocabulary: nothing is stated of it"))]
       :denied [(loss :dropped :value (str said " is not what its mappings, or those above it, say, by a person's word"))]
       [(loss :dropped :value (str said " is mapped to nothing of the target vocabulary, nor is any concept above it"))]))))

(defn- add-claim
  "`record` with translated claim `x`, once: one two subjects give is as sure
   as the surer; one a curator has decided stays as decided."
  [record x]
  (let [id (model/assertion-id x)]
    (if-let [old (model/assertion-by-id record id)]
      (cond-> record
        (and (= :proposed (:status old)) (= :asserted (:status x)))
        (update :assertions (partial mapv #(if (= id (model/assertion-id %)) x %))))
      (update record :assertions conj x))))

(defn- add-node [record k x]
  (cond-> record
    (not-any? #(= (:id x) (:id %)) (get record k)) (update k (fnil conj []) x)))

(defn- add-to
  "`record` with `items` (fragments, entities, assertions), each once."
  [record items]
  (reduce (fn [r x] (cond (:predicate x) (add-claim r x) (:kind x) (add-node r :entities x) :else (add-node r :fragments x)))
          record items))

(defn context
  "What `translate-record` translates with: `mappings`
   (`alignment/read-sssom`), the vocabularies `:from-id` and `:to-id`
   (`schemes/scheme-ids`), their schemes `:from` and `:to` when read, and

   - `:max-steps`, how far up an ancestor is taken (`transfer/index`);
   - `:labels?`, true when the subjects that carry no id are terms of the
     source vocabulary, to be found by their label;
   - `:lang`, the language of the target's labels."
  [mappings {:keys [from to from-id to-id] :as opts}]
  (let [ours?  #(= to-id (:scheme (schemes/identify %)))
        ;; of a compound, the members of the target vocabulary, and how many are not
        ours   (keep (fn [{:keys [object] :as m}]
                       (if (map? object)
                         (let [[k members] (first object) in (filterv ours? members)]
                           (when (seq in) (assoc m :object {k in} :outside (- (count members) (count in)))))
                         (when (or (= :none object) (ours? object)) m)))
                     mappings)]
    (when (or (nil? from-id) (nil? to-id) (= from-id to-id))
      (throw (ex-info "a translation is from one vocabulary to another" {:from from-id :to to-id})))
    (assoc opts :index (transfer/index ours {:from from :to to :max-steps (:max-steps opts)}))))

(defn translate-record
  "Projected `record` with its subjects said in the target vocabulary (see
   the ns doc): `{:record :report}`, the report one entry per subject,
   `{:record :label :concept :shows :outcome :answers [{:object :label
   :relation :status :steps :through :set :row}…]}` (`say`); an answer the
   record states itself is `:stated? true`, and not said again. Translated
   again, a record gains nothing, and its losses are those of the last
   time."
  [ctx record]
  (let [ds      (mapcat #(by-concept ctx %) (descriptions record))
        stated  (into #{} (mapcat (fn [d] (map #(vector (schemes/canonical %) (:shows d)) (:iris d)))) ds)
        holds?  (fn [d] (and (model/in-force? (:claim d)) (or (nil? (:link d)) (model/in-force? (:link d)))))]
    (reduce
     (fn [{:keys [record report]} d]
       (let [states? (fn [a] (stated [(:object a) (:shows d)]))
             said    (cond-> (say ctx d)
                       (not (holds? d)) (-> (update :answers (partial mapv #(assoc % :status :proposed)))
                                            (update :outcome #(if (#{:exact :parts :broader} %) :proposed %))))
             barred  (filter #(and (not (states? %)) (held-otherwise record %)) (:answers said))
             others  (remove (set barred) (:answers said))
             claims  (if (:subject d) floor-claims lido-claims)
             new     (reduce (fn [r a] (add-to r (claims r d a (:label a) (:status a) (provenance d a))))
                             record (remove states? others))
             lost    (losses record (:to-id ctx) d (:outcome said) (filter #(= :asserted (:status %)) others) barred)]
         {:record (update new :diagnostics (fnil into []) (remove (set (:diagnostics new))) lost)
          :report (conj report (merge {:record (:id record) :label (:label d) :shows (:shows d)}
                                      (update (report-entry said) :answers
                                              (partial mapv #(cond-> % (states? %) (assoc :stated? true))))))}))
     {:record (cond-> record
                (:diagnostics record) (update :diagnostics (partial into [] (remove #(loss-towards? (:to-id ctx) %)))))
      :report []}
     ds)))

(defn summary
  "`report`, counted: `{:descriptions n :by-outcome {outcome n} :concepts n
   :records {:all n :sure n}}`, its distinct source concepts, and how many of
   its records got at least one sure answer."
  [report]
  (let [sure? (fn [e] (some #(= :asserted (:status %)) (:answers e)))]
    {:descriptions (count report)
     :by-outcome   (frequencies (map :outcome report))
     :concepts     (count (into #{} (keep :concept) report))
     :records      {:all  (count (into #{} (map :record) report))
                    :sure (count (into #{} (comp (filter sure?) (map :record)) report))}}))

(defn translate-records
  "`records` translated (`translate-record`): `{:records :report :summary}`."
  [ctx records]
  (let [done   (mapv #(translate-record ctx %) records)
        report (vec (mapcat :report done))]
    {:records (mapv :record done) :report report :summary (summary report)}))

(defn format-summary
  "`summary` as text: how many descriptions had each outcome."
  [{:keys [descriptions by-outcome concepts records]}]
  (str descriptions " descriptions, " concepts " distinct concepts, in " (:all records) " records; "
       (:sure records) " records with a sure answer"
       (str/join (for [[o n] (sort-by (juxt (comp - val) key) by-outcome)] (str "\n  " (name o) ": " n)))))
