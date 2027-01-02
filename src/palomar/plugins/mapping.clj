(ns palomar.plugins.mapping
  "Mapping schema and compiler (ADR 0009).

   A `mapping` declares how one native predicate of a source format
   becomes one canonical predicate, optionally through a transform
   chain (ADR 0010) and with a policy for how to behave when the source
   is absent. Mappings are data — a vector of `MappingRule` maps in the
   plugin's `:mapping` slot (ADR 0007). The runtime expands them into
   `:normalize`-phase compiled rules at register time.

   The compiler is a pure function `MappingRule × stdlib → compiled
   rule`. Its output is runtime-shaped: `apply-rule` cannot tell a
   mapping-compiled rule from a data-form-compiled rule. This shape
   choice — compiled rules with bespoke runners, not data-form Rule
   templates — is the V1 reconciliation between two facts: (a) the
   rule DSL deliberately disallows applying a Clojure function to a
   bound value (ADR 0002), and (b) the mapping abstraction needs
   exactly that, because transforms are functions. ADR 0009 §Schema
   spells out the consequence: mappings remain data sugar, while
   compilation goes straight to a runner rather than to a data-form
   rule.

   Qualified mappings rename the same source predicate that appears on
   both the record (as a reference value) and on the fragment (as the
   primitive value coord), plus a second predicate carrying the
   qualifier (e.g. `:xml/lang`). All three renames happen inside a
   single compiled rule's runner — one mapping = one rule entry in the
   trace, regardless of qualifier presence. The shape adapter (M5) is
   the only V1 source of fragments (ADR 0011 §Limitation forbids the
   rule layer from minting them), so the qualified-mapping compiler
   assumes the fragments already exist on the record at `:normalize`
   time."
  (:require [clojure.string :as str]
            [malli.core :as m]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins.fields :as fields]
            [palomar.plugins.transforms :as tx]
            [palomar.rules :as rules]))

;; ---------------------------------------------------------------------------
;; Schema
;;
;; Closed shape: every key is named. Extensions go through the transform
;; stdlib (ADR 0010), not through new top-level mapping keys. The
;; cross-field invariant `:mapping/on-empty :default ⇔ :mapping/default
;; present` is enforced by an `:fn` predicate — biconditional, so a stray
;; `:mapping/default` with `:on-empty :skip` is caught as a likely typo.
;; ---------------------------------------------------------------------------

(def Qualifier
  "Shape of the `:mapping/qualifier` sub-map, in one of two forms:

   - `{:from :as}` — `:from` names the source attribute carrying the
     qualifier (e.g. `:xml/lang`); the shape adapter mints the fragments
     at ingest and normalize renames the coord to `:as` (e.g. `:canon/lang`).
   - `{:value :as}` — a *constant* qualifier the rule itself knows (e.g.
     `dc:publisher` is always `:canon/role :publisher`). Normalize mints one
     fragment per record-level occurrence, moves the value onto it, and adds
     the `:as` coord with `:value`.

   All are keywords; namespacing is conventional but not enforced here —
   the canonical vocabulary imposes its own discipline at its own layer."
  [:or
   [:map {:closed true}
    [:from :keyword]
    [:as   :keyword]]
   [:map {:closed true}
    [:value :keyword]
    [:as    :keyword]]])

(def MappingRule
  "Malli schema for one mapping rule, per ADR 0009 §Decision.

   `:mapping/from` is either a single source predicate (the flat rename) or a
   *vector* of predicates to **combine** — their values on a subject are joined, in
   order, by the required `:mapping/combine` separator, into one canonical value
   (e.g. INTERMARC `100 $a` + `$m` → \"Surname, Forename\"; a title + its GMD `$h`).
   This recombines subfields the parser split, without a bespoke pre-pass.
   A vector of separators gives each predicate after the first its own, the
   one before its value (a person's heading, `$a, $m $h, $e`, ADR 0147).
   With `:mapping/combine-within :field`, the values joined are those read in
   one field occurrence (the fragment their evidence names), one value per
   field holding the first predicate, or any of them with
   `:mapping/combine-anchor :any` (UNIMARC `7XX $a, $b`, a repeatable
   field: two authors keep each their own forename, ADR 0083); without it,
   one value per subject. Within one field, a predicate holding two values
   (a person heading's `$a` repeated) does not say which joins with which:
   none is read, as across a record (ADR 0080), unless
   `:mapping/combine-repeated :join` says the repeated values are parts of
   one name, joined in the field's order (a body's subordinate units, `$b
   $b`, ADR 0101, 0104); a set of predicates says it of those alone (a
   person's titles, `$c $c`, while a repeated `$a` still names no one,
   ADR 0147). `:mapping/combine-order :source` joins one field's values in
   the field's own order, not the predicates' (a uniform title's `$a $k $l`
   or `$a $m $n`, ADR 0155). A separator may be a pair, the marks before and
   after its part (a duration, ` (` and `)`), and then the mark that joins it to
   another such part it follows (` ; `: `(13 ; 2008 ; Marseille)`); a vector of as many separators
   as predicates gives the first predicate one too, for where it comes after
   another or again; and a map under `:mapping/combine-repeated` gives each
   predicate it names the separator between two of its values in a row (a
   configuration's `$k : $a ; $a. $k : $a`), or, as a map itself, after each of
   the predicates it lists (the second place of an imprint, after a publisher).
   `:mapping/combine-part` names a transform each value goes through before it is
   joined (a code beside words); one it has no value for is no part, and is
   declared lost. `:mapping/label` is a text set
   before the value, for a field whose tag or indicators say what its
   subfields do not (\"Enregistrement : \", ADR 0233). `:mapping/numerals`
   names the predicates that hold no forename, where a Roman numeral is a
   numeration and never an initial (MARC 21 `$c`): no comma opens one there.

   `:mapping/where` (ADR 0036) restricts the rule to source values read in a
   fragment whose locator has, at each key, one of the listed strings — e.g.
   `{:ind2 #{\"1\"}}`, MARC 264 second indicator 1, a publication statement. A
   value whose fragment is unknown does not satisfy it. `[:not #{…}]` in place
   of a set is satisfied by a locator whose value at that key is none of them,
   or which has none (`{:materials [:not #{\"digital reproduction\"}]}`);
   `:absent` by a locator which has none at that key (`{:materials :absent}`,
   a MARC field with no `$3`, ADR 0121).

   `:mapping/read :occurrence` reads the fields the record keeps whole
   (`palomar.plugins.fields`), each on its own, and not the flat values, which
   are grouped again by what attests them: two fields of one value are two, and
   a value a field says twice is there twice."
  [:and
   [:map {:closed true}
    [:mapping/id         :keyword]
    [:mapping/from       [:or :keyword [:vector {:min 1} :keyword]]]
    [:mapping/to         :keyword]
    [:mapping/combine    {:optional true} [:or :string [:vector {:min 1} [:or :string [:tuple :string :string] [:tuple :string :string :string]]]]]
    [:mapping/combine-within {:optional true} [:enum :subject :field]]
    [:mapping/combine-repeated {:optional true} [:or [:enum :join] [:set :keyword] [:map-of :keyword [:or :string [:map-of :keyword :string]]]]]
    [:mapping/combine-anchor {:optional true} [:enum :first :any]]
    [:mapping/label      {:optional true} :string]
    [:mapping/combine-order {:optional true} [:enum :source]]
    [:mapping/combine-part {:optional true} :keyword]
    [:mapping/numerals {:optional true} [:set :keyword]]
    [:mapping/read {:optional true} [:enum :occurrence]]
    [:mapping/transform  {:optional true} [:vector :keyword]]
    [:mapping/qualifier  {:optional true} Qualifier]
    [:mapping/on-empty   {:optional true} [:enum :skip :diagnostic :default]]
    [:mapping/default    {:optional true}
     [:fn {:error/message ":mapping/default cannot be nil — it would emit a shape-invalid assertion"}
      some?]]
    [:mapping/confidence {:optional true} model/Confidence]
    [:mapping/where      {:optional true} [:map-of :keyword [:or [:set :string] [:tuple [:= :not] [:set :string]] [:= :absent]]]]
    [:mapping/doc        {:optional true} :string]]
   [:fn {:error/message
         ":mapping/on-empty :default ⇔ :mapping/default (both or neither)"}
    (fn [m]
      (= (= :default (:mapping/on-empty m))
         (contains? m :mapping/default)))]
   [:fn {:error/message
         ":mapping/combine ⇔ :mapping/from is a vector (a combine needs a separator, and vice versa)"}
    (fn [m]
      (= (vector? (:mapping/from m))
         (contains? m :mapping/combine)))]
   [:fn {:error/message
         ":mapping/combine as a vector holds one separator per `:mapping/from` predicate, or per one after the first"}
    (fn [m]
      (or (not (vector? (:mapping/combine m)))
          (contains? #{(count (:mapping/from m)) (dec (count (:mapping/from m)))} (count (:mapping/combine m)))))]
   [:fn {:error/message
         ":mapping/read :occurrence joins within a field, and takes no qualifier :from"}
    (fn [m]
      (or (not (:mapping/read m))
          (and (not (contains? (:mapping/qualifier m) :from))
               (or (keyword? (:mapping/from m)) (= :field (:mapping/combine-within m)))
               (every? fields/address (if (keyword? (:mapping/from m)) [(:mapping/from m)] (:mapping/from m))))))]
   [:fn {:error/message
         ":mapping/qualifier :from requires a single-keyword :mapping/from (it cannot qualify a combine)"}
    (fn [m]
      (or (not (contains? (:mapping/qualifier m) :from))
          (keyword? (:mapping/from m))))]])

(defn valid-mapping?
  "True if `mapping-rule` conforms to the MappingRule schema."
  [mapping-rule]
  (m/validate MappingRule mapping-rule))

(defn explain-mapping
  "Return a Malli explanation map describing why `mapping-rule` is
   invalid, or nil if it is valid."
  [mapping-rule]
  (m/explain MappingRule mapping-rule))

(defn- validate-or-throw! [mapping-rule]
  (when-let [err (explain-mapping mapping-rule)]
    (throw (ex-info "Invalid mapping rule"
                    {:mapping-id  (:mapping/id mapping-rule)
                     :explanation err})))
  mapping-rule)

;; ---------------------------------------------------------------------------
;; Rule-id derivation
;;
;; The compiled rule's id is derived deterministically from the mapping
;; id so trace queries can route between the two. The convention:
;;
;;   :map/dc-title       → :rule.from-mapping/dc-title
;;   :anything/foo-bar   → :rule.from-mapping/foo-bar
;;
;; Only the `name` portion of the mapping id is kept; cross-plugin
;; uniqueness of compiled rule ids is the registry layer's concern
;; (plugins ship their own mapping namespaces and authors are expected
;; to use distinctive names). ADR 0009 §Consequences cites this exact
;; example.
;; ---------------------------------------------------------------------------

(defn mapping-rule-id
  "Derive the compiled-rule id from a `:mapping/id` keyword. See the
   namespace doc and ADR 0009 §Consequences for the convention.

   Cross-plugin collisions are not detected by *this* function: two
   mapping rules sharing the same `:mapping/id` name portion (across
   different plugins) produce identical compiled rule ids, which would
   conflate in provenance traces. `compile-mappings` rejects such a
   batch at compile time; plugin authors should still pick distinctive
   `:mapping/id` names. See ADR 0009 §Open V2 questions."
  [mapping-id]
  (when-not (keyword? mapping-id)
    (throw (ex-info "mapping-rule-id requires a keyword mapping id"
                    {:mapping-id mapping-id})))
  (keyword "rule.from-mapping" (name mapping-id)))

;; ---------------------------------------------------------------------------
;; Production helpers
;;
;; Productions are the contract between a rule's runner and the runtime:
;; `{:kind :assertion :value <Assertion>}` or
;; `{:kind :diagnostic :value <Diagnostic>}`. Mapping-compiled rules
;; produce the same shapes a data-form rule's `:assert` / `:diagnostic`
;; actions would.
;; ---------------------------------------------------------------------------

(defn- normalize-provenance [rule-id]
  {:rule rule-id :pass :normalize})

(defn- assertion-production
  "An assertion production; `evidence` (ADR 0031), the attestations of the
   native value it was mapped from, rides on its provenance."
  [{:keys [subject predicate value confidence rule-id evidence]}]
  {:kind :assertion
   :value (model/assertion
           {:subject    subject
            :predicate  predicate
            :value      value
            :confidence confidence
            :status     :asserted
            :provenance (cond-> (normalize-provenance rule-id)
                          (seq evidence) (assoc :evidence (vec (distinct evidence))))})})

(defn- diagnostic-production
  [{:keys [severity code subject message rule-id]}]
  {:kind :diagnostic
   :value (model/diagnostic
           {:severity   severity
            :code       code
            :subject    subject
            :message    message
            :provenance (normalize-provenance rule-id)})})

(defn- coerced-production
  "An import-edge `:coerced` loss (ADR 0015) for a value represented through a
   lossy transform chain. The native predicate `from` is the lost source field."
  [{:keys [subject from chain rule-id]}]
  {:kind :diagnostic
   :value (dx/loss {:category     :coerced
                    :subject      subject
                    :edge         :import
                    :source-field from
                    :message      (str "lossy transform chain " (pr-str chain)
                                       " discarded detail")
                    :provenance   (normalize-provenance rule-id)})})

(defn- truncate
  "Trim a stringified value to at most `n` chars with an ellipsis. Used
   only in diagnostic messages so a `:transform-failed` on a 10 kB blob
   doesn't dump the blob into the diagnostic vector."
  [s n]
  (if (<= (count s) n) s (str (subs s 0 n) "…")))

(defn- transform-failed-message [chain original-value]
  (str "Transform chain " (pr-str chain)
       " yielded nil for value " (truncate (pr-str original-value) 80)))

;; ---------------------------------------------------------------------------
;; Compilation
;;
;; The runner filters the record's triples by source predicate and emits
;; productions per match. The transform chain applies to primitive values
;; only; non-primitive values (reference, structured, uncertain — see
;; `palomar.model/primitive-value?`) pass through unchanged. This split
;; matters for qualified mappings: the same source predicate appears on
;; the record carrying a reference value (which must rename through
;; untouched) and on the fragment carrying the primitive value (which the
;; transform may target). A blanket "always apply the chain" policy would
;; mis-fire on the reference value, since string transforms short-circuit
;; on maps; the early-skip avoids spurious `:transform-failed` diagnostics
;; in that case.
;;
;; When the chain is non-empty and the value is primitive but the chain
;; yields nil, the rule emits a `:transform-failed` info diagnostic per
;; ADR 0009 §"Open V2 questions" §"Confidence inheritance" ("failure
;; surfaces as a diagnostic"). When no triple matches the source
;; predicate at all, `:on-empty` decides: skip, emit a
;; `:missing-source-predicate` info diagnostic, or emit the default-valued
;; canonical assertion on the record id.
;;
;; The default value bypasses the transform chain — `:mapping/default`
;; is the canonical-side fallback, not source-side. ADR 0009 doesn't
;; spell this out explicitly but it is the only coherent reading: the
;; mapping author wrote the default in the canonical vocabulary.
;;
;; The qualifier-rename block is independent of the on-empty branch: it
;; runs whenever any triple matches `:qualifier/from`, regardless of
;; whether the main predicate is present. In a well-formed record, the
;; qualifier triples live on fragments minted via the main predicate, so
;; the two presence sets agree — but the runner doesn't enforce that
;; correlation, and a stray qualifier triple still gets renamed.
;; Qualifier values are not transformed (transforms target the value
;; coord, not the qualifier).
;; ---------------------------------------------------------------------------

(def ^:private numeral
  "A part that is a Roman numeral, up to 39, and its closing mark."
  #"(?=[IVX])X{0,3}(?:IX|IV|V?I{0,3})[.,]?")

(defn- unopened
  "Part `v`, to stand between `open` and its close, without the mark it repeats
   of `open` and does not close: the BnF's UNIMARC 710 `$f (2008`."
  [v open]
  (let [m (str/trim open)]
    (if (and (str/starts-with? v m) (not (str/includes? v ")"))) (str/triml (subs v (count m))) v)))

(defn- join-parts
  "`parts` joined by `sep`, whose leading mark is not doubled: a part that
   already ends with it (\"Indiana.\", as a source that punctuates gives
   it) is followed by the rest of `sep` alone (ADR 0101), as is one that ends
   with `?`, `!` or `…` where the mark is a full stop. `parts` are
   strings, or `[sep part]` pairs where a part brings its own separator
   (ADR 0147). A comma does not open a part in parentheses: it follows a
   space (\"Caretaker (Musician)\"). Nor does it open a numeral in a part
   whose subfield may hold one and no forename (`[sep part true]`,
   `:mapping/numerals`): MARC 21 writes in `$c` the numeration of a name
   entered under a surname, and the name is \"Le Blond, Jean II\" as it is
   where the numeral has its own subfield (ADR 0159). Anywhere else \"I.\",
   \"V.\" or \"X.\" is an initial (\"Linck, I.\"). A part's closing comma gives way to a
   full stop (\"Peace Conference,\" before its subordinate unit, the date
   between them not part of the name, ADR 0164). A part that closes what it opens
   and says how it goes on (`[sep part numeral? close again]`) is joined to one of
   its kind before it, in the same parentheses."
  [sep parts]
  (let [mark-of (fn [^String s] (when (and (seq s) (not (Character/isLetterOrDigit (.charAt s 0))) (not= \space (.charAt s 0)))
                                  (subs s 0 1)))
        pair    (fn [p] (if (vector? p) p [sep p]))]
    (first
     (reduce (fn [[acc shut] p]
               (let [[s v numeral? close again] (pair p)
                     s     (if (and (= "," (mark-of s)) (or (str/starts-with? v "(") (and numeral? (re-matches numeral v)))) " " s)
                     mark  (mark-of s)]
                 [(if (and again shut)
                    (str (subs acc 0 (- (count acc) (count shut))) again v)
                    (str (if (and (= "." mark) (str/ends-with? acc ",")) (subs acc 0 (dec (count acc))) acc)
                         (if (and mark (or (str/ends-with? acc mark) (and (= "." mark) (re-find #"[?!…]$" acc)))) (subs s 1) s) v))
                  (when again close)]))
             [(second (pair (first parts))) (let [[_ _ _ close again] (pair (first parts))] (when again close))]
             (rest parts)))))

(defn- subfield-rank
  "The rank of triple `t`'s value within its field: the occurrence index an
   XPath selector of its evidence ends with (`…[@code='b'][2]`), else 0."
  [evidence-of t]
  (or (some #(some->> (get-in % [:selector :value]) str (re-find #"\[(\d+)\]$") second parse-long)
            (evidence-of t))
      0))

(defn- distinct-placements
  "`matches` (`[s p v]` triples) without the ones whose value, once transformed
   by `transform` (when `chain` is non-empty), equals an earlier one's on the
   same subject. Keeps first-occurrence order."
  [transform chain matches]
  (let [norm (fn [[s _ v]] [s (if (and (seq chain) (model/primitive-value? v)) (transform v) v)])]
    (first (reduce (fn [[acc seen] m]
                     (let [k (norm m)]
                       (if (contains? seen k) [acc seen] [(conj acc m) (conj seen k)])))
                   [[] #{}] matches))))

(defn- where-holds?
  "Whether the field at locator `loc` is one `where` (`:mapping/where`) takes."
  [where loc]
  (every? (fn [[k vs]] (cond (= :absent vs) (nil? (get loc k))
                             (vector? vs)   (not (contains? (second vs) (get loc k)))
                             :else          (contains? vs (get loc k))))
          where))

(defn- compile-mapping-rule
  "Compile one mapping rule into a single compiled rule whose runner
   handles both the flat-rename case and, when `:mapping/qualifier` is
   present, the additional qualifier rename on fragments. Assumes
   `mapping-rule` is already schema-validated."
  [mapping-rule transforms-stdlib]
  (let [from       (:mapping/from mapping-rule)
        multi?     (vector? from)
        from-preds (if multi? from [from])
        from-set   (set from-preds)
        sep        (:mapping/combine mapping-rule)
        per-field? (= :field (:mapping/combine-within mapping-rule))
        numerals   (:mapping/numerals mapping-rule #{})
        in-source-order? (= :source (:mapping/combine-order mapping-rule))
        ;; the predicates whose repetition within one field joins: every
        ;; one (`:join`) or those named
        join-repeated (let [c (:mapping/combine-repeated mapping-rule)] (if (= :join c) (constantly true) (when c #(contains? c %))))
        ;; the separator between two values of one predicate in a row
        again      (let [c (:mapping/combine-repeated mapping-rule)] (when (map? c) c))
        label      (:mapping/label mapping-rule)
        to         (:mapping/to mapping-rule)
        chain      (get mapping-rule :mapping/transform [])
        transform  (tx/compose transforms-stdlib chain)
        lossy?     (boolean (some tx/lossy? chain))
        part       (some->> (:mapping/combine-part mapping-rule) vector (tx/compose transforms-stdlib))
        on-empty   (get mapping-rule :mapping/on-empty :skip)
        ;; a score only when the mapping states one (L2)
        confidence (get mapping-rule :mapping/confidence)
        default    (:mapping/default mapping-rule)
        rule-id    (mapping-rule-id (:mapping/id mapping-rule))
        doc        (:mapping/doc mapping-rule)
        qualifier  (:mapping/qualifier mapping-rule)
        q-from     (:from qualifier)
        q-as       (:as qualifier)
        constant?  (contains? qualifier :value)
        q-value    (:value qualifier)
        anchor     (first from-preds)
        any-anchor? (= :any (:mapping/combine-anchor mapping-rule))
        where      (:mapping/where mapping-rule)
        by-field?  (= :occurrence (:mapping/read mapping-rule))

        assert-at  (fn assert-at
                     ([s p v] (assert-at s p v nil))
                     ([s p v ev] (assertion-production {:subject s :predicate p :value v :evidence ev
                                                        :confidence confidence :rule-id rule-id})))

        ;; Place one canonical value. Without a constant qualifier it is the plain
        ;; `[s to v]`. With one (ADR 0021), a record-level primitive moves onto a
        ;; fragment minted from the native predicate, the occurrence index and the
        ;; coord (`[anchor idx coord 0]`, ADR 0012 — the coord segment keeps these
        ;; ids apart from ingest fragments such as MARC's `[:ns/fTAG n]`), which
        ;; also carries the coord: the shape the shape adapter gives an
        ;; `{:from :as}` qualifier, so readers see one form. A value whose subject
        ;; is already a fragment gets the coord on that fragment.
        place
        (fn place
          ([rid s idx v] (place rid s idx v nil))
          ([rid s idx v ev]
           (cond
             (not (and constant? (model/primitive-value? v)))
             [(assert-at s to v ev)]

             (= s rid)
             ;; `idx`, a rank, or an occurrence and the rank of the value in it
             (let [[idx n] (if (vector? idx) idx [idx 0])
                   fid (model/mint-fragment-id s [anchor idx q-as n])]
               [{:kind :fragment :value (model/fragment {:id fid :source [:normalize anchor idx]})}
                (assert-at s to (model/reference fid))
                (assert-at fid to v ev)
                (assert-at fid q-as q-value)])

             :else
             [(assert-at s to v ev) (assert-at s q-as q-value)])))

        ;; A match yields a seq of productions: the rename assertion, plus a
        ;; `:coerced` loss only when a lossy transform *actually changed* the
        ;; value (ADR 0015; audit R4). A lossy transform that is a no-op on this
        ;; value — lowercasing already-lowercase text — discarded nothing, so it
        ;; is no loss; reporting one anyway over-counts coercion.
        emit-rename-match
        (fn [rid evidence-of idx [s _ v :as t]]
          (cond
            (nil? v)
            []

            (or (empty? chain) (not (model/primitive-value? v)))
            (place rid s idx v (evidence-of t))

            :else
            (let [v' (transform v)]
              (if (some? v')
                (cond-> (place rid s idx v' (evidence-of t))
                  (and lossy? (not= v' v))
                  (conj (coerced-production
                         {:subject s :from from :chain chain :rule-id rule-id})))
                [(diagnostic-production
                  {:severity :info :code :transform-failed
                   :subject s :rule-id rule-id
                   :message (transform-failed-message chain v)})]))))

        emit-qualifier-match
        (fn [[s _p v]]
          (when (some? v)
            (assertion-production
             {:subject s :predicate q-as :value v
              :confidence confidence :rule-id rule-id})))

        emit-on-empty
        (fn [record-id]
          (case on-empty
            :skip       []
            :diagnostic [(diagnostic-production
                          {:severity :info :code :missing-source-predicate
                           :subject record-id :rule-id rule-id
                           :message (str "Source predicate " from
                                         " not present on record")})]
            :default    (place record-id record-id 0 default)))

        ;; Combine: for a subject, gather each `from` predicate's (first primitive)
        ;; value in `from-preds` order, join the present ones with `sep`, then run
        ;; the transform chain on the joined string. Absent subfields are skipped
        ;; (no dangling separator); the join is the only place the chain sees a
        ;; multi-source value, so the `:coerced`/`:transform-failed` accounting
        ;; mirrors the single-source path.
        ;; a combine joins one value of each field; when a field holds two
        ;; different values on the subject (an INTERMARC 100 repeated, or its
        ;; `$a` repeated), which joins with which is not said: no value is
        ;; stated, and each is reported lost (ADR 0080)
        ambiguous
        (fn [s triples evidence-of]
          (let [;; the values of one field are its own: a repeated subfield
                ;; of it is joined in order, not ambiguous, where the rule says
                ;; they are parts of one name (ADR 0101, 0104)
                vals (for [fp from-preds]
                       [fp (distinct (keep (fn [[s2 p2 v2]] (when (and (= s2 s) (= p2 fp) (model/primitive-value? v2)) v2))
                                           triples))])
                one-field? (and per-field? join-repeated
                                (= 1 (count (into #{} (comp (mapcat evidence-of) (keep :fragment)) triples)))
                                (every? (fn [[fp vs]] (or (< (count vs) 2) (join-repeated fp))) vals))]
            (when (and (not one-field?) (some #(< 1 (count (second %))) vals))
              (for [[fp vs] vals v vs]
                {:kind :diagnostic
                 :value (dx/loss {:category     :dropped
                                  :subject      s
                                  :edge         :import
                                  :source-field fp
                                  :value        (str v)
                                  :message      (str (pr-str fp) " " (pr-str v) " is one of several values of a field "
                                                     rule-id " joins with others, one each: which joins with which is"
                                                     " not said, so none is read")
                                  :provenance   (normalize-provenance rule-id)})}))))

        ;; The value the triples `found` of subject `s` make, in order: `:joined`,
        ;; and `:read`, those it is made of, with a loss (`:unread`) for each of
        ;; a code that `:mapping/combine-part` has no term for.
        join-found
        (fn [s found]
          (let [read   (if part (map (fn [[s2 p v :as t]] (if-let [v' (part v)] [t [s2 p v']] [t nil])) found) (map #(vector % %) found))
                unread (for [[[_ p v] r] read :when (nil? r)]
                         {:kind :diagnostic
                          :value (dx/loss {:category :dropped :subject s :edge :import :source-field p :value (str v)
                                           :message (str (pr-str p) " " (pr-str v) " is a code of no known meaning: " rule-id " does not read it")
                                           :provenance (normalize-provenance rule-id)})})
                found  (keep first (filter second read))
                texts  (keep second read)
                ;; a separator per predicate, the one before its part
                ;; (ADR 0147), or one for all
                sep-of (cond (not (vector? sep))                       (constantly sep)
                             (= (count sep) (count from-preds)) (zipmap from-preds sep)
                             :else                              (zipmap from-preds (cons (first sep) sep)))
                ;; a part's own spaces are no part of the name
                ;; ("J.-N. " before ", copiste")
                parts  (map-indexed
                        (fn [i [prev [_ p v]]]
                          (let [[open close on] (let [a (get again p)
                                                      x (or (if (map? a) (a (second prev)) (when (= p (second prev)) a)) (sep-of p))] (if (vector? x) x [x ""]))]
                            [open (str (when (zero? i) (when (seq close) (str/triml open)))
                                       (cond-> (str v) (vector? sep) (-> tx/strip-space (or "")) on (unopened open))
                                       close)
                             (contains? numerals p) close on]))
                        (map vector (cons nil texts) texts))
                joined (when (seq parts) (str label (join-parts sep parts)))]
            {:unread unread :read found :joined joined}))

        ;; The claim of a joined value, its losses with it.
        state-joined
        (fn [rid s idx joined unread ev]
          (into
           (vec unread)
           (when joined
             (let [v' (if (empty? chain) joined (transform joined))]
               (if (some? v')
                 (cond-> (place rid s idx v' ev)
                   (and lossy? (not= v' joined))
                   (conj (coerced-production
                          {:subject s :from (first from-preds) :chain chain :rule-id rule-id})))
                 [(diagnostic-production
                   {:severity :info :code :transform-failed
                    :subject s :rule-id rule-id
                    :message (transform-failed-message chain joined)})])))))

        emit-combine
        (fn [rid evidence-of locs idx s triples]
          (if-let [lost (ambiguous s triples evidence-of)]
            (vec lost)
            (let [;; one value read in several fields is one triple per
                  ;; field read: a value once; a blank one is no part
                  of-pred (fn [fp] (distinct (filter (fn [[s2 p2 v2]] (and (= s2 s) (= p2 fp) (model/primitive-value? v2)
                                                                           (not (and (string? v2) (str/blank? v2)))))
                                                     triples)))
                  ;; within one field, every value of a repeated subfield, in
                  ;; the field's order (a body's subordinate units, `$b $b`,
                  ;; ADR 0101); across a record, the first
                  found  (if per-field?
                           (mapcat #(sort-by (partial subfield-rank evidence-of) (of-pred %)) from-preds)
                           (keep #(first (of-pred %)) from-preds))
                  ;; in the field's own order (ADR 0155): each value at the
                  ;; place of its subfield among the field's
                  ;; one it says twice, at both (a configuration's two screens)
                  found  (if (and per-field? in-source-order?)
                           (let [code  (fn [p] (second (re-find #"_([^_]+)$" (name p))))
                                 field (some #(:subfields (locs (:fragment %))) (mapcat evidence-of found))
                                 exact (into {} (map (fn [[_ p v :as t]] [[(code p) (str v)] t])) found)
                                 plain (fn [c v] [c (str/trim (str v))])
                                 by    (into {} (map (fn [[_ p v :as t]] [(plain (code p) v) t])) found)
                                 held  (keep (fn [[c v]] (or (exact [c (str v)]) (by (plain c v)))) field)
                                 ;; two that differ by a space at an edge are one value
                                 at    (into #{} (map (fn [[_ p v]] (plain (code p) v))) held)]
                             (concat held (remove (fn [[_ p v]] (at (plain (code p) v))) found)))
                           found)
                  {:keys [unread read joined]} (join-found s found)]
              (state-joined rid s idx joined unread (mapcat evidence-of read)))))

        ;; `:mapping/read :occurrence`: the rule reads each field as it stands, its
        ;; subfields in order, and never finds again which values stood together
        place-of
        (when by-field? (into {} (map (fn [p] [(fields/address p) p])) from-preds))

        ambiguous-in
        (fn [rid vs]
          (when (some (fn [[p ts]] (and (not (and join-repeated (join-repeated p))) (< 1 (count (into #{} (map #(nth % 2)) ts))))) (group-by second vs))
            (for [[_ p v] vs]
              {:kind  :diagnostic
               :value (dx/loss {:category     :dropped
                                :subject      rid
                                :edge         :import
                                :source-field p
                                :value        (str v)
                                :message      (str (pr-str p) " " (pr-str v) " is one of several values of a field "
                                                   rule-id " joins with others, one each: which joins with which is"
                                                   " not said, so none is read")
                                :provenance   (normalize-provenance rule-id)})})))

        read-field
        (fn [rid {:keys [occurrence subfields] :as field}]
          (let [cite (fn [[_ _ _ i]] [(fields/evidence field i)])
                vs   (for [{:keys [i code value]} subfields
                           :let [p (place-of [(:tag field) code])]
                           :when (and p (some? value))]
                       [rid p value i])]
            (if multi?
              (let [vs     (remove (fn [[_ _ v]] (str/blank? v)) vs)
                    ;; a value said twice is a part twice where the field's order
                    ;; makes the text (`Direction. Bureau. Direction`), and where
                    ;; it does not, once (a technique coded for each piece)
                    first-at (reduce (fn [m [_ p v i]] (update m [p v] #(or % i))) {} vs)
                    vs     (filter (fn [[_ p v i]] (or (= i (first-at [p v])) (and in-source-order? join-repeated (join-repeated p)))) vs)
                    named? (if any-anchor? (seq vs) (some #(= anchor (second %)) vs))]
                (when named?
                  (or (seq (ambiguous-in rid vs))
                      (let [{:keys [unread read joined]} (join-found rid (if in-source-order? vs (mapcat (fn [p] (filter #(= p (second %)) vs)) from-preds)))]
                        (state-joined rid rid occurrence joined unread (mapcat cite read))))))
              (apply concat (map-indexed (fn [n t] (emit-rename-match rid cite [occurrence n] t)) vs)))))

        occurrence-runner
        (fn [record]
          (let [tags (into #{} (map first) (keys place-of))
                ps   (into [] (mapcat #(read-field (:id record) %))
                           (filter #(and (tags (:tag %)) (where-holds? where (:locator %))) (fields/occurrences record)))]
            (if (seq ps) ps (emit-on-empty (:id record)))))

        runner
        (fn run [record]
          (let [triples (rules/record-triples record)
                rid     (:id record)
                ;; the attestations of each native value (ADR 0031), carried
                ;; onto what the mapping derives from it
                ;; built on the first match only: most rules match nothing on
                ;; a record, and each would index all its assertions
                ev-idx  (delay (reduce (fn [m a]
                                         (if-let [ev (seq (get-in a [:provenance :evidence]))]
                                           (update m [(:subject a) (:predicate a) (:value a)] (fnil into []) ev)
                                           m))
                                       {} (:assertions record)))
                ev-of   #(get @ev-idx (vec (take 3 %)))
                ;; `:mapping/where` (ADR 0036): a source value counts only when
                ;; the fragment it was read in has, at each named locator key, one
                ;; of the listed values (a MARC field's indicators)
                locs    (into {} (map (juxt :id :locator)) (:fragments record))
                ev-ok?  (fn [e] (where-holds? where (locs (:fragment e))))
                ;; what attests the value where this rule reads it: one value
                ;; stands in two fields, of which `where` may take one only
                taken   (if where (fn [t] (filter ev-ok? (ev-of t))) ev-of)
                where?  (fn [t] (seq (taken t)))
                ;; two rules may read one native predicate, each the field
                ;; occurrences its `where` takes (a 700 and an analytical
                ;; 700/$t): each places a value by the first occurrence it
                ;; takes, not by its rank among its own matches, which
                ;; restarts at 0 in each rule and minted one fragment for two
                ;; fields' names (ADR 0099)
                occ-of  (fn [i t] (or (some->> (taken t) (keep #(:occurrence (locs (:fragment %)))) seq (apply min))
                                      i))
                triples (if where
                          (filterv #(or (not (from-set (second %))) (where? %)) triples)
                          triples)]
            (if multi?
              (let [subjects (distinct (keep (fn [[s p _]] (when (from-set p) s)) triples))
                    ;; the field occurrences a value was read in: the fragments
                    ;; its evidence names. One value read in two fields (two
                    ;; 702 $a "Boydell") is one triple with two attestations,
                    ;; one per field (ADR 0097)
                    frags-of (fn [t] (distinct (keep :fragment (taken t))))
                    groups   (if per-field?
                               ;; a field without the first predicate gives no
                               ;; value (a forename alone is no name); one read
                               ;; without evidence joins on its subject
                               (for [[s ts] (let [by (group-by first (filter (comp from-set second) triples))] (map (juxt identity by) subjects))
                                     :let [by-field (reduce (fn [m t] (reduce (fn [m [f evs]] (-> m (update-in [f :triples] (fnil conj []) t) (assoc-in [f :evidence t] evs)))
                                                                              m (group-by :fragment (taken t))))
                                                            {} ts)
                                           ats (if any-anchor? ts (filter (fn [[_ p2 _]] (= p2 anchor)) ts))
                                           fs  (mapcat frags-of ats)]
                                     f  (if (some #(empty? (frags-of %)) ats) [nil] (distinct fs))]
                                 (if f
                                   ;; each value, and its attestation, of that field only
                                   [s (get-in by-field [f :triples]) #(get-in by-field [f :evidence %])]
                                   [s ts taken]))
                               (for [s subjects] [s triples taken]))
                    prods    (into [] (apply concat
                                             (map-indexed (fn [i [s ts ev]]
                                                            ;; by its field's occurrence, as a rename (ADR 0099)
                                                            (emit-combine rid ev locs (if where (or (some-> (some #(:occurrence (locs (:fragment %))) (mapcat ev ts))) i) i) s ts))
                                                          groups)))]
                (if (seq prods) prods (emit-on-empty rid)))
              (let [from-matches (cond->> (filterv (fn [[_ p _]] (= p from)) triples)
                                     ;; one fragment per distinct value, as an unqualified
                                     ;; value collapses at merge (ADR 0008)
                                   constant? (distinct-placements transform chain))
                    base-prods   (if (seq from-matches)
                                   (into [] (apply concat
                                                   (map-indexed #(emit-rename-match rid taken (if where (occ-of %1 %2) %1) %2) from-matches)))
                                   (emit-on-empty rid))]
                (if q-from
                  ;; only the coords of a subject that carries `from`: another
                  ;; field's fragment with the same coord is that field's rule's
                  (let [carriers     (into #{} (keep (fn [[s p _]] (when (= p from) s))) triples)
                        qual-matches (filterv (fn [[s p _]] (and (= p q-from) (carriers s))) triples)]
                    (into base-prods (keep emit-qualifier-match) qual-matches))
                  base-prods)))))]
    (rules/compiled-rule {:id rule-id :phase :normalize :doc doc :runner (if by-field? occurrence-runner runner)})))

;; ---------------------------------------------------------------------------
;; Public compiler
;; ---------------------------------------------------------------------------

(defn compile-mapping
  "Compile a single mapping rule into a runtime-shaped compiled rule.

   `transforms-stdlib` is the effective transform stdlib (typically
   `(:transforms (palomar.plugins/effective-stdlib registry))`).
   Transform-name resolution happens once at compile time; unknown
   names throw immediately rather than at first-record-time.

   Handles both flat and qualified mapping rules. A qualified mapping
   compiles to a single rule whose runner renames the source predicate
   (on every triple it appears in, primitive values transformed,
   non-primitive values passed through) and renames the qualifier
   predicate on every fragment that carries it. Throws ex-info on
   schema violations or unknown transform names.

   Non-primitive values (reference, structured, uncertain — per
   `palomar.model/primitive-value?`) bypass the transform chain
   entirely and pass through unchanged. This is essential for
   qualified mappings, where the source predicate carries both
   record-level reference values and fragment-level primitives;
   without the early skip, string transforms would short-circuit on
   the reference map and emit a spurious `:transform-failed`
   diagnostic."
  [mapping-rule transforms-stdlib]
  (validate-or-throw! mapping-rule)
  (compile-mapping-rule mapping-rule transforms-stdlib))

(defn- check-distinct-rule-ids!
  "Reject a batch in which two mapping rules derive the same compiled rule
   id. `mapping-rule-id` keeps only the *name* portion of `:mapping/id`, so
   `:plugin-a/dc-title` and `:plugin-b/dc-title` both derive
   `:rule.from-mapping/dc-title` and would conflate silently in the
   provenance trace. The ex-data maps each colliding rule id to the source
   `:mapping/id`s responsible. Non-keyword / absent ids are ignored here:
   per-rule schema validation in `compile-mapping` reports those with a full
   explanation."
  [mapping-rules]
  (let [ids        (filter keyword? (map :mapping/id mapping-rules))
        collisions (into {}
                         (keep (fn [[derived src-ids]]
                                 (when (> (count src-ids) 1)
                                   [derived (vec src-ids)])))
                         (group-by mapping-rule-id ids))]
    (when (seq collisions)
      (throw (ex-info (str "Mapping rules derive colliding compiled rule ids; "
                           "their provenance would conflate. Pick distinct "
                           ":mapping/id name portions.")
                      {:collisions collisions}))))
  mapping-rules)

(defn compile-mappings
  "Compile a vector of mapping rules, in order. Fails fast on the first
   invalid or unsupported mapping rule. Rejects the whole batch if two
   rules derive the same compiled rule id — their provenance would
   otherwise conflate silently in the trace (ADR 0009 §Open V2)."
  [mapping-rules transforms-stdlib]
  (check-distinct-rule-ids! mapping-rules)
  (mapv #(compile-mapping % transforms-stdlib) mapping-rules))
