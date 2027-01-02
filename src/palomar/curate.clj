(ns palomar.curate
  "Repair-application / curation engine — the ADR 0005 `apply-repairs` workflow as
   a pure, auditable function over a record's *pending* assertions.

   A pipeline's `:infer`/`:repair` phases emit assertions as `:proposed` (the
   string-key WEMI inference in `palomar.plugins.lrmoo.project`, the creator-only
   Work in `intermarc.wemi`, the fuzzy reconciliation tier of ADR 0018): claims
   the machine generated but did not auto-confirm. Curation is the human (or
   policy) step that resolves each pending claim into the *workflow* family
   (ADR 0005):

     :accept → :accepted     :reject → :rejected     :review → :needs-review

   `decide` is the curator: `(fn [assertion] -> :accept | :reject | :review)`. The
   named `accept-all` / `reject-all` / `flag-all` / `accept-when` policies are
   ordinary decision functions, so an ADR 0018 promotion guard composes —
   `(accept-when certifiable?)` accepts only the proposals safe to commit and
   routes the rest (the Victor-Hugo-metro-station match) to review, never silently.

   It is a pure function of (record, decision): no clock, no I/O, deterministic, so
   it is re-runnable and testable. Curation acts only on *pending* assertions
   (`:proposed` or `:needs-review`); everything in force or already resolved is
   left untouched. The transition log it returns is the run's audit record, and
   each decision is also stamped on the record as an annotation about the
   assertion it decided (ADR 0028): the status says where a claim stands, the
   annotations (`history`) how it got there, who decided and why.

   Supersession of an in-force assertion (ADR 0005's conditional \"may cause the
   original to become :superseded\") is not inferred: the core models no
   predicate cardinality, so the engine cannot tell a correction from an
   addition. It is an explicit step instead, `supersede`, which marks the old
   assertion `:superseded`, adds its replacement and logs both with a reason.
   A decision function may likewise return `[verdict reason]` so the log keeps
   why each claim was accepted, rejected or flagged.

   A claim taken out of force takes with it what was derived from it (ADR
   0201): `dependants` finds the derived claims, a decision restates or
   withholds them and names them, and an export withholds any left
   (`withhold-dependants`)."
  (:require [clojure.string :as str]
            [palomar.model :as model]))

(def ^:private verdict->status
  "The ADR 0005 workflow transition: a curation verdict to its resulting status."
  {:accept :accepted
   :reject :rejected
   :review :needs-review})

(def verdicts
  "The decision values a curator may return."
  (set (keys verdict->status)))

;; ---------------------------------------------------------------------------
;; What a claim taken out of force leaves without support (ADR 0201)
;;
;; The IR does not record which assertion a derived one was read from. Both
;; cite the same place in the source, though, or, where a projection cites
;; none, state the same text. That is enough to find what may rest on a
;; withdrawn claim; where it finds too much, a claim is held for review, never
;; published.
;; ---------------------------------------------------------------------------

(defn- same-place?
  "Whether evidence `e` and `f` cite one place: one selector of one source or
   fragment, or one fragment when either names no selector in it."
  [e f]
  (and (= (:fragment e) (:fragment f))
       (if (and (:selector e) (:selector f))
         (= (select-keys e [:selector :source]) (select-keys f [:selector :source]))
         (some? (:fragment e)))))

(defn- nested?
  "Whether the XPath of one of the evidence `e` and `f` leads through the
   other's: a projection cites the field, or the event, whose subfield or
   element the floor cites."
  [e f]
  (let [[p q] (map #(get-in % [:selector :value]) [e f])]
    (boolean (and (= :xpath (get-in e [:selector :type]) (get-in f [:selector :type]))
                  (= (:fragment e) (:fragment f)) (= (:source e) (:source f))
                  (or (str/starts-with? p (str q "/")) (str/starts-with? q (str p "/")))))))

(defn- cites?
  "Whether `d` and `a` cite one place (`place?`, of two evidence), or `d`
   cites the fragment `a` is a claim about."
  [place? d a]
  (boolean (some (fn [e] (or (and (:fragment e) (= (:fragment e) (:subject a)))
                             (some #(place? e %) (model/evidence-of a))))
                 (model/evidence-of d))))

(defn- share-evidence? [d a] (cites? same-place? d a))

(defn- near? [d a] (cites? #(or (same-place? %1 %2) (nested? %1 %2)) d a))

(defn- unmarked [s] (str/replace s #"(?<![\s/:;,=])[\s/:;,=]+$" ""))

(defn- squashed [s] (str/trim (str/replace (str s) #"\s+" " ")))

(defn- restates?
  "Whether `d` states the very text of `a`, the ISBD mark that ends it aside (a
   projection names a person `Hugo, Victor` where the floor has the field's
   `Hugo, Victor,`), read in the same place or in one around or inside it, or in
   none it names."
  [d a]
  (and (string? (:value a)) (string? (:value d)) (= (unmarked (:value a)) (unmarked (:value d)))
       (or (empty? (model/evidence-of d)) (near? d a))))

(defn- states-text?
  "Whether the value of `d` is the text `s`, or a structured value with a
   field of it (LIDO's `:lido/actor`, its name one field)."
  [d s]
  (let [v (:value d)]
    (and (string? s)
         (or (= s v)
             ;; the floor trims what a source indents
             (and (string? v) (= s (str/trim v)))
             (boolean (and (model/structured-value? v) (some #{s} (tree-seq coll? seq (:value/fields v)))))))))

(defn- rests?
  "Whether `d` was derived from `a`, as far as the record tells: it restates
   it, cites its place, or, from a place around it, states part of its text (a
   date's bound, citing the event) or a text that holds its (a title with its
   parts)."
  [d a]
  (or (restates? d a) (share-evidence? d a)
      (and (string? (:value d)) (string? (:value a)) (near? d a)
           (or (str/includes? (:value a) (:value d)) (str/includes? (:value d) (:value a))))))

(defn- rests-on-part?
  "Whether `d`, a claim of a projection, rests on `a`, a part of a statement,
   which cites its whole field as what is made of every other part does: it says
   that part's text, or is about the node that does. `texts` gives the strings of
   each node."
  [texts d a]
  (let [t     (some-> (get-in a [:value :value/fields :text]) squashed unmarked)
        says? (fn [s] (str/includes? (squashed s) t))
        v     (:value d)]
    (boolean (and (near? d a)
                  (if (model/reference-value? v)
                    (or (some says? (texts (:value/target v))) (and (seq (texts (:subject d))) (every? says? (texts (:subject d)))))
                    (and (string? v) (says? v)))))))

(defn- of-agent?
  "Whether `d` was read from the whole of the field (a fragment) whose
   subfields give the agent's name that `a` states: the agent's part in the
   resource, its function, its birth and its death are said of the agent so
   named."
  [d a]
  (boolean (and (= :canon/agent (:predicate a)) (string? (:value a))
                (some (fn [e] (let [p (get-in e [:selector :value])]
                                (and (:fragment e) p
                                     (some #(and (= (:fragment e) (:fragment %)) (str/starts-with? (str (get-in % [:selector :value])) (str p "/")))
                                           (model/evidence-of a)))))
                      (model/evidence-of d)))))

(defn- part-of?
  "Whether `d` is a part of a statement of the description (ADR 0190) that
   says what `a`, a claim of the floor read from the same field, says or a
   part of it: both are readings of that field, and a title taken out of
   force is not its statement's either."
  [d a]
  (let [t (when (= :canon/statement-part (:predicate d)) (get-in d [:value :value/fields :text]))]
    (boolean (and (string? t) (string? (:value a)) (str/includes? (:value a) t) (near? d a)))))

(defn- part-read-of?
  "Whether `d` is the part of a statement of the description, or the subdivision
   of a subject, read from the native value `a`: its very text, in the same field."
  [d a]
  (let [t (when (#{:canon/statement-part :canon/subject-subdivision} (:predicate d)) (get-in d [:value :value/fields :text]))]
    (boolean (and (string? t) (string? (:value a)) (zero? (model/stage a)) (= (squashed t) (squashed (:value a))) (near? d a)))))

(defn- rewritten
  "The text of `d`, a reading joined from several values of its field (a name and
   its forename, a title and what follows it), with `text` in place of the native
   value `a` it holds once, as words of its own; nil when it holds none, or
   several."
  [d a text]
  (let [v (:value d) old (some-> (:value a) (as-> x (when (string? x) x)) squashed unmarked)]
    (when (and (string? v) (not (str/blank? old)) (zero? (model/stage a)) (near? d a))
      (let [re (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote old) "(?![\\p{L}\\p{N}])"))]
        (when (= 1 (count (re-seq re v)))
          (str/replace v re (java.util.regex.Matcher/quoteReplacement (unmarked (squashed text)))))))))

(defn- premises [as] (remove #(= 2 (model/stage %)) as))

(defn- withdrawn
  "The premises of `record` (its claims no projection derived) that are out of
   force, or that only a withdrawn link reached (`model/filter-assertions`)."
  [record]
  (if (some model/out-of-force? (premises (:assertions record)))
    (let [kept (set (:assertions (model/without-out-of-force record)))]
      (vec (premises (remove kept (:assertions record)))))
    []))

(defn- resting
  "The assertions of `record` that `live?` accepts and that rest on one of the
   premises `gone`: of a later stage (`model/stage`) and derived from it
   (`rests?`), or the native value one of them is the reading of, or a part of
   a statement that says it (`part-of?`). One stands
   when a claim in force it can be read from supports it: one of its very
   text, a native value for the floor, a claim of the floor for the rest (a
   native value does not support a projection's claim: it is what the
   curator, who took its reading out of force, had read); for a link to a
   node, or for what is said of an agent (`of-agent?`), another value in place
   of the withdrawn one on the same fragment."
  [record gone live?]
  (when (seq gone)
    (let [out       (into #{} gone)
          record-id (:id record)
          texts     (delay (reduce (fn [m a] (if (string? (:value a)) (update m (:subject a) (fnil conj []) (:value a)) m)) {} (:assertions record)))
          ;; a correction rests on the claim it was made from, not on the one it
          ;; replaces, whose place it cites
          made-of?  (fn [d a] (let [[_ id] (when (= :curate/supersede (get-in d [:provenance :rule])) (get-in d [:provenance :derivation]))]
                                (or (nil? id) (= id (model/assertion-id a)))))
          rests-on? (fn [d a] (if (= :canon/statement-part (:predicate a)) (rests-on-part? @texts d a) (rests? d a)))
          held      (group-by model/stage (filter #(and (model/in-force? %) (not (out %))) (:assertions record)))
          values    (into #{} (map (juxt :subject :predicate)) (held 1))
          replaced? #(and (not= record-id (:subject %)) (values [(:subject %) (:predicate %)]))
          rests     (filterv (fn [d]
                               (let [s (model/stage d)]
                                 (and (live? d) (not (out d))
                                      (some #(and (made-of? d %) (if (zero? s)
                                                                   (and (= 1 (model/stage %)) (states-text? d (:value %)) (near? d %))
                                                                   (or (and (= 1 (model/stage %)) (part-of? d %))
                                                                       (and (< (model/stage %) s)
                                                                            (or (part-read-of? d %)
                                                                                (and (rests-on? d %) (not (and (model/reference-value? (:value d)) (replaced? %))))
                                                                                (and (of-agent? d %) (not (replaced? %))))))))
                                            gone)
                                      (not-any? #(restates? d %) (held (if (= 1 s) 0 1))))))
                             (:assertions record))
          ;; a native fact the source states twice was read once: both go
          natives   (into #{} (comp (filter #(zero? (model/stage %))) (map model/assertion-id)) rests)]
      (if (empty? natives)
        rests
        (let [rest? (set rests)]
          (filterv #(or (rest? %) (and (zero? (model/stage %)) (live? %) (natives (model/assertion-id %)))) (:assertions record)))))))

(defn- dependants
  "The assertions of `record` that `live?` accepts and that rest on the premises
   `gone` (`resting`), or on a claim of the floor that rests on a native value
   among them: what a projection made of the reading goes with the reading."
  [record gone live?]
  (let [ds       (resting record gone live?)
        readings (when (some (comp zero? model/stage) gone) (seq (filter #(= 1 (model/stage %)) ds)))]
    (if readings
      (let [all (into #{} (concat ds (resting record (concat gone readings) live?)))] (filterv all (:assertions record)))
      ds)))

(defn- hold
  "`record` with its assertions `ds` sent to review."
  [record ds]
  (let [d? (set ds)]
    (cond-> record
      (seq ds) (update :assertions (partial mapv #(if (d? %) (assoc % :status :needs-review) %))))))

(defn withhold-dependants
  "`{:record :withheld}`: `record` with every claim that rests only on
   withdrawn ones (`dependants`) sent to review, and those claims as they
   were. One a curator accepted stands: that decision is its support. With
   `natives?`, so is the native value a withdrawn claim is the reading of,
   which some exporters state (LIDO's titles): for a target of facts, not
   for a record of what the source says."
  [record natives?]
  (let [ds (dependants record (withdrawn record) #(and (or (nil? (:status %)) (model/asserted? %))
                                                       (or natives? (pos? (model/stage %)))))]
    {:record (hold record ds) :withheld (vec ds)}))

;; ---------------------------------------------------------------------------
;; Engine
;; ---------------------------------------------------------------------------

(def decision-predicate
  "The annotation predicate a curation decision is recorded under (ADR 0028)."
  :palomar.curation/decision)

(defn- decision-annotation
  "The annotation recording `transition` about assertion `a`: a structured value
   with the verdict, the statuses, the reason and the curator context (`:by`,
   `:at`), each field present only when known. `curated?` marks an
   acceptance or a supersession made one claim at a time (`decide-one`,
   `supersede`), never one a policy applied to a batch (`curate-record`,
   `curate`): `:curated true`. The context never sets it (ADR 0061: an
   export writes `owl:sameAs` only for a curated, signed acceptance)."
  ([a transition context] (decision-annotation a transition context false))
  ([a transition context curated?]
   (let [fields (cond-> {:verdict (:verdict transition) :to (:to transition)}
                  (and curated? (contains? #{:accept :supersede} (:verdict transition))) (assoc :curated true)
                  (:from transition)        (assoc :from (:from transition))
                  (:reason transition)      (assoc :reason (:reason transition))
                  (:replaced-by transition) (assoc :replaced-by (model/assertion-id (:replaced-by transition)))
                  (:by context)             (assoc :by (:by context))
                  (:at context)             (assoc :at (:at context)))]
     (model/annotation {:about     a
                        :predicate decision-predicate
                        :value     (model/structured fields)
                        :provenance (model/provenance {:rule :curate/decision})}))))

(defn- curate-assertion
  "Resolve one assertion. If `a` is pending, apply `decide` and transition its
   status; otherwise leave it untouched. `decide` returns a verdict, or
   `[verdict reason]` to record why. Returns `[a' transition-or-nil]`."
  [decide a]
  (if (model/pending? a)
    (let [decision         (decide a)
          [verdict reason] (if (vector? decision) decision [decision nil])
          status           (verdict->status verdict)]
      (when-not status
        (throw (ex-info "Curation decision must be :accept, :reject or :review"
                        {:verdict verdict :assertion a})))
      [(assoc a :status status)
       (cond-> {:subject   (:subject a)
                :predicate (:predicate a)
                :from      (:status a)
                :to        status
                :verdict   verdict}
         reason (assoc :reason reason))])
    [a nil]))

(declare curate-record*)

(defn- follow
  "`result`, of decisions taken on record `before`, with the claims that
   rested on what they took out of force sent to review too, each logged and
   annotated as a decision (`:withhold`)."
  [before {:keys [record transitions]} context]
  (let [was (into #{} (map model/assertion-id) (withdrawn before))
        ds  (dependants record (remove (comp was model/assertion-id) (withdrawn record))
                        #(and (model/in-force? %) (pos? (model/stage %))))
        ts  (for [d ds] {:subject (:subject d) :predicate (:predicate d) :from (:status d) :to :needs-review
                         :verdict :withhold :reason "it rests on a claim taken out of force"})]
    {:record      (cond-> (hold record ds)
                    (seq ds) (update :annotations (fnil into []) (map #(decision-annotation %1 %2 context) ds ts)))
     :transitions (into (vec transitions) ts)}))

(defn curate-record
  "Apply curation `decide` to every *pending* assertion of `record` (ADR 0005).
   Returns `{:record record' :transitions [..]}` — `record'` with pending statuses
   resolved, and the ordered transition log (one entry per assertion decided).

   Each decision is also kept on `record'` itself, as an annotation about the
   assertion it decided (`decision-predicate`, ADR 0028), so the history travels
   with the record and is never lost when the status is overwritten. `context`
   (optional) names who decided and when — `{:by \"curator\" :at #inst …}`; the
   engine reads no clock, the caller supplies the time.

   Non-pending assertions (`:asserted`, already `:accepted`/`:rejected`,
   `:retracted`, `:superseded`) pass through unchanged; a record with no
   assertions is returned untouched."
  ([record decide] (curate-record record decide {}))
  ([record decide context] (follow record (curate-record* record decide context false) context)))

(defn- curate-record*
  "`curate-record`, its acceptances marked `:curated` when `curated?` (one
   claim at a time, `decide-one`)."
  [record decide context curated?]
  (if-let [assertions (seq (:assertions record))]
    (let [pairs (map #(curate-assertion decide %) assertions)
          notes (for [[a [_ t]] (map vector assertions pairs) :when t]
                  (decision-annotation a t context curated?))]
      {:record      (cond-> (assoc record :assertions (mapv first pairs))
                      (seq notes) (update :annotations (fnil into []) notes))
       :transitions (vec (keep second pairs))})
    {:record record :transitions []}))

(defn history
  "The curation decisions recorded about assertion `a` (an assertion or its id)
   on `record`, oldest first, as maps (`:verdict :from :to :reason :by :at
   :replaced-by`, as known)."
  [record a]
  (for [n (model/annotations-of record a)
        :when (= decision-predicate (:predicate n))]
    (:value/fields (:value n))))

(defn summarise
  "Counts of a transition log by resulting status, plus the total."
  [transitions]
  (let [by-to (frequencies (map :to transitions))]
    {:accepted     (get by-to :accepted 0)
     :rejected     (get by-to :rejected 0)
     :needs-review (get by-to :needs-review 0)
     :superseded   (get by-to :superseded 0)
     :total        (count transitions)}))

(defn replace-claim
  "`record` with its claim of the fact `old`, unless out of force already,
   `:superseded`, and `new` stated in its place, once: a claim of that fact
   the record already holds is not copied, it takes `new`'s status when that
   is an acceptance, else the join of the two (`model/status-join`)."
  [record old new]
  (let [old-id (model/assertion-id old)
        new-id (model/assertion-id new)
        as     (mapv #(if (and (= old-id (model/assertion-id %)) (not (model/out-of-force? %))) (assoc % :status :superseded) %)
                     (:assertions record))]
    (assoc record :assertions
           (if (some #(= new-id (model/assertion-id %)) as)
             (mapv #(if (= new-id (model/assertion-id %))
                      (assoc % :status (if (model/accepted? new) :accepted (model/status-join (:status %) (:status new))))
                      %)
                   as)
             (conj as new)))))

(defn supersede
  "Replace, in `record`, the in-force assertion `old` by `new` (ADR 0005's
   supersession, an explicit step since the core models no cardinality and so
   cannot tell a correction from an addition). The record's matching assertion
   becomes `:superseded`; `new` is added `:accepted`, with the provenance it
   gives (its evidence), this step as its `:rule` and, when it names none,
   `:repair` as its `:pass` — or, when the
   record already holds that fact (rejected or superseded
   earlier), that claim is put back `:accepted`, never copied: a record holds
   one claim per fact (`model/duplicate-assertion-ids`).

   What was derived from `old` follows it (ADR 0201): a derived claim that
   states its very text (the Manifestation's title, copied from the
   canonical one), or that joins the text of a native value to others of its
   field (a name and its forename), is superseded by the same claim of the new text; any other
   that rests on it alone goes to review. Returns `{:record record'
   :transitions [..]}`, the log naming each, and `:still-stated`, the in-force
   claims, if any, that state the old text and do not derive from `old` (the
   native value `old` is the reading of, another field of the same text): they are the curator's to correct. Superseding the native
   value itself corrects every reading of it. The decisions are also kept as annotations (ADR 0028), with the
   `reason` (ADR 0023) and the optional `context` (`:by`, `:at`). Throws
   when `old` is not an in-force assertion of `record`, or when `new` is the
   same fact."
  ([record old new reason] (supersede record old new reason {}))
  ([record old new reason context]
   (let [old-id (model/assertion-id old)
         found  (first (filter #(and (= old-id (model/assertion-id %)) (model/in-force? %)) (:assertions record)))
         new    (model/assertion (assoc (select-keys new [:subject :predicate :value :confidence])
                                        :status     :accepted
                                        :provenance (merge {:pass :repair} (:provenance new) {:rule :curate/supersede})))]
     (when-not found
       (throw (ex-info "supersede: no such in-force assertion" {:assertion old})))
     (when (= old-id (model/assertion-id new))
       (throw (ex-info "supersede: the replacement is the same fact (same subject, predicate and value)"
                       {:assertion old})))
     (let [step   (fn [{r :record ts :transitions} [a b why curated?]]
                    (let [t {:subject (:subject a) :predicate (:predicate a) :from (:status a) :to :superseded
                             :verdict :supersede :reason why}]
                      {:record      (-> (replace-claim r a b)
                                        (update :annotations (fnil conj []) (decision-annotation a (assoc t :replaced-by b) context curated?)))
                       :transitions (conj ts (assoc t :replaced-by (select-keys b [:subject :predicate :value])))}))
           copies (fn [record a b]
                    (when (string? (:value b))
                      (filter #(or (restates? % a) (part-read-of? % a) (rewritten % a (:value b)))
                              (dependants record [(assoc a :status :superseded)]
                                          #(and (pos? (model/stage %)) (not (model/out-of-force? %)))))))
           copy   (fn [d a b] (model/assertion (-> (select-keys d [:subject :predicate :confidence :status])
                                                   (update :status #(or % :asserted))
                                               ;; without the closing mark the copy had none of
                                                   (assoc :value (cond (model/structured-value? (:value d)) (assoc-in (:value d) [:value/fields :text] (squashed (:value b)))
                                                                       (not (restates? d a))                (rewritten d a (:value b))
                                                                       (= (:value d) (unmarked (:value d))) (unmarked (:value b))
                                                                       :else                                (:value b))
                                                          :provenance (let [ev (or (seq (model/evidence-of new)) (when-not (restates? d a) (seq (model/evidence-of d))))]
                                                                    ;; what is joined to the new text was read there
                                                                        (cond-> {:rule :curate/supersede :pass (get-in d [:provenance :pass])
                                                                                 :derivation [(:id record) (model/assertion-id new)]}
                                                                          ev (assoc :evidence (vec ev))))))))
           ;; the copies of a claim, then theirs: the reading of a native
           ;; value, then what a projection copied from that reading
           spread (fn spread [res [a b :as item]]
                    (let [res (step res item)]
                      (reduce spread res (for [d (copies (:record res) a b)] [d (copy d a b) "it restates the superseded claim" false]))))
           ;; the subdivisions of a heading that its correction does not have
           shed   (fn [{r :record ts :transitions}]
                    (let [ds (when (and (= :canon/subject (:predicate found)) (string? (:value found)))
                               (filter #(let [t (get-in % [:value :value/fields :text])]
                                          (and (= :canon/subject-subdivision (:predicate %)) (model/in-force? %) (= (:subject %) (:subject found))
                                               (str/includes? (:value found) (str t)) (not (str/includes? (str (:value new)) (str t)))))
                                       (:assertions r)))
                          tr (fn [d] {:subject (:subject d) :predicate (:predicate d) :from (:status d) :to :needs-review
                                      :verdict :withhold :reason "the corrected heading does not have it"})]
                      {:record      (cond-> (hold r ds) (seq ds) (update :annotations (fnil into []) (map #(decision-annotation % (tr %) context) ds)))
                       :transitions (into ts (map tr) ds)}))
           done   (follow record (shed (spread {:record record :transitions []} [found new reason true])) context)
           still  (filterv #(and (states-text? % (:value found)) (model/in-force? %))
                           (:assertions (:record done)))]
       (cond-> done (seq still) (assoc :still-stated still))))))

(defn as-decided
  "`record` with the fields of its source as its curator left them, for a target
   of facts, whose writer reads a subfield beside the claims made of it: a native
   value superseded gives its replacement, and one rejected or retracted nothing.
   The record keeps its source as it was read."
  [record]
  (let [out (filter #(and (zero? (model/stage %)) (string? (:value %)) (model/out-of-force? %)) (:assertions record))]
    (if (empty? out)
      record
      (let [by-id (into {} (map (juxt model/assertion-id identity)) (:assertions record))
            next-of (fn [a] (some->> (history record a) (keep :replaced-by) last by-id))
            live  (fn [a] (loop [a a seen #{}] (cond (or (nil? a) (seen a)) nil (model/out-of-force? a) (recur (next-of a) (conj seen a)) :else a)))
            edits (reduce (fn [m a]
                            (let [[_ code] (re-matches #"f\d{3}_(.)" (name (:predicate a)))]
                              (reduce #(assoc-in %1 [%2 [code (squashed (:value a))]] (:value (live a))) m
                                      (when code (distinct (keep :fragment (model/evidence-of a)))))))
                          {} out)]
        (update record :fragments
                (partial mapv (fn [f]
                                (if-let [e (edits (:id f))]
                                  (update-in f [:locator :subfields]
                                             (fn [sfs] (into [] (keep (fn [[c v :as s]] (let [k [c (squashed v)]] (if (contains? e k) (when-let [w (e k)] [c w]) s)))) sfs)))
                                  f))))))))

(defn decide-one
  "Apply `verdict` (`:accept`, `:reject` or `:review`), with `reason`, to the
   one pending assertion of `record` that is the fact `a` (`curate-record`'s
   transition, annotation and log), every other assertion left as it is.
   Returns `{:record :transitions}`; a fact that is not pending is left as
   it is, with no transition."
  ([record a verdict reason] (decide-one record a verdict reason {}))
  ([record a verdict reason context]
   (let [id     (model/assertion-id a)
         target (first (filter #(= id (model/assertion-id %)) (:assertions record)))]
     (if-not (and target (model/pending? target))
       {:record record :transitions []}
       (let [{cur :record ts :transitions}
             (curate-record* (assoc record :assertions [target] :annotations []) (constantly [verdict reason]) context true)]
         (follow record
                 {:record      (-> record
                                   (update :assertions (partial mapv #(if (= id (model/assertion-id %)) (first (:assertions cur)) %)))
                                   (update :annotations (fnil into []) (:annotations cur)))
                  :transitions ts}
                 context))))))

(defn reopen
  "Put the out-of-force assertion of `record` that is the fact `a` (rejected,
   superseded or retracted) back to `:proposed`, with `reason`: a claim
   proposed again is the same claim, never a copy, and its history says it
   was reopened (`:verdict :reopen`, an annotation like any decision, with
   the optional `context`). Returns `{:record :transitions}`; throws when
   the record holds no such out-of-force assertion."
  ([record a reason] (reopen record a reason {}))
  ([record a reason context]
   (let [id    (model/assertion-id a)
         found (first (filter #(and (= id (model/assertion-id %)) (model/out-of-force? %)) (:assertions record)))]
     (when-not found
       (throw (ex-info "reopen: no such out-of-force assertion" {:assertion a})))
     (let [t {:subject (:subject found) :predicate (:predicate found) :from (:status found) :to :proposed
              :verdict :reopen :reason reason}]
       {:record      (-> record
                         (update :assertions (partial mapv #(if (= id (model/assertion-id %)) (assoc % :status :proposed) %)))
                         (update :annotations (fnil conj []) (decision-annotation found t context)))
        :transitions [t]}))))

(defn curate
  "Curate a batch of `records` with one decision function `decide`, and the
   optional curator `context` (`curate-record`). Returns `{:records [..]
   :transitions [..] :summary {..}}` — the curated records (each carrying its
   decisions as annotations), the concatenated transition log, and `summarise`d
   counts."
  ([records decide] (curate records decide {}))
  ([records decide context]
   (let [results     (map #(curate-record % decide context) records)
         transitions (vec (mapcat :transitions results))]
     {:records     (mapv :record results)
      :transitions transitions
      :summary     (summarise transitions)})))

;; ---------------------------------------------------------------------------
;; Policies — ordinary decision functions
;; ---------------------------------------------------------------------------

(def accept-all
  "Policy: accept every pending proposal (`:proposed`/`:needs-review` → `:accepted`)."
  (constantly :accept))

(def reject-all
  "Policy: reject every pending proposal."
  (constantly :reject))

(def flag-all
  "Policy: route every pending proposal to human review (`→ :needs-review`). The
   conservative default — a machine pass hands off without auto-committing."
  (constantly :review))

(defn accept-when
  "Policy: accept proposals satisfying `pred`, route the rest to review. Composes
   a promotion guard (ADR 0018) — e.g. `(accept-when (confidence-at-least 0.9))`
   auto-accepts high-confidence claims and flags the rest, never auto-rejecting."
  [pred]
  (fn [a] (if (pred a) :accept :review)))

(defn confidence-at-least
  "A guard for `accept-when`: the assertion states a confidence of at least
   `x`. One that states none is not scored, so it never passes: a threshold
   accepts a measure, never its absence (review of 2026-11-09, L2)."
  [x]
  (fn [a] (boolean (some-> (:confidence a) (>= x)))))

;; ---------------------------------------------------------------------------
;; Reporting
;; ---------------------------------------------------------------------------

(defn format-curation
  "Human-readable rendering of a `curate` *or* `curate-record` result, for CLI /
   audit. `policy-label` names the policy applied (e.g. \"accept\"). Tolerates a
   single-record result (which carries `:transitions` but no `:summary`) by
   deriving the summary from the transitions, so the two public entry points are
   interchangeable here."
  [{:keys [transitions summary]} policy-label]
  (let [summary (or summary (summarise transitions))]
    (if (zero? (:total summary))
      "apply-repairs: no pending proposals to curate."
      (str/join
       "\n"
       (cons (str "apply-repairs (" policy-label "): " (:total summary) " proposal"
                  (when (not= 1 (:total summary)) "s") " curated — "
                  (:accepted summary) " accepted, "
                  (:rejected summary) " rejected, "
                  (:needs-review summary) " needs-review"
                  (when (pos? (:superseded summary 0))
                    (str ", " (:superseded summary) " superseded")))
             (for [{:keys [subject predicate from to reason]} transitions]
               (str "  " subject "  " predicate "  " (if from (name from) "-") " → " (name to)
                    (when reason (str "  (" reason ")")))))))))
