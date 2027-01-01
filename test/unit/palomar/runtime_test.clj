(ns palomar.runtime-test
  "Tests for the rule execution engine: phase filtering, production merging,
   single-pass phase execution, and pipeline runs."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.model :as model]
            [palomar.rules :as rules]
            [palomar.runtime :as rt]))

;; ---------------------------------------------------------------------------
;; Fixtures
;; ---------------------------------------------------------------------------

(defn- book [id & {:keys [title kind] :or {kind :book}}]
  (model/record
   {:id id
    :kind kind
    :assertions (cond-> []
                  title (conj (model/assertion {:subject id
                                                :predicate :canon/title
                                                :value title})))}))

(defn- compile-many [rules]
  (mapv rules/compile-rule rules))

(def ^:private tag-rule
  "Normalize rule: tag every book with :canon/seen true."
  {:id :rule/tag
   :phase :normalize
   :match '[[?r :meta/kind :book]]
   :produce {:assert {:subject '?r
                      :predicate :canon/seen
                      :value true}}})

(def ^:private title-required-rule
  "Validation rule: a book without a title produces an error diagnostic."
  {:id :rule/title-required
   :phase :validate
   :match '[[?r :meta/kind :book]
            (absent? ?r :canon/title)]
   :produce {:diagnostic {:severity :error
                          :code :missing-title
                          :subject '?r}}})

(def ^:private normalize-title-rule
  "Validate rule: for every title, emit a normalized copy under a new
   predicate. Intentionally in :validate so tests can control the phase."
  {:id :rule/normalize-title
   :phase :validate
   :match '[[?r :canon/title ?t]]
   :produce {:assert {:subject '?r
                      :predicate :canon/normalized-title
                      :value '?t}}})

;; ---------------------------------------------------------------------------
;; Rule filtering
;; ---------------------------------------------------------------------------

(deftest rules-for-phase-filters-correctly
  (let [rs (compile-many [tag-rule title-required-rule normalize-title-rule])]
    (is (= 1 (count (rt/rules-for-phase rs :normalize))))
    (is (= 2 (count (rt/rules-for-phase rs :validate))))
    (is (= 0 (count (rt/rules-for-phase rs :infer))))))

;; ---------------------------------------------------------------------------
;; Merging productions
;; ---------------------------------------------------------------------------

(deftest merge-assertion-appends-to-record
  (let [r    (book :r/m1)
        a    (model/assertion {:subject :r/m1 :predicate :canon/x :value 1})
        out  (rt/merge-productions r [{:kind :assertion :value a}])]
    (is (= 1 (count (:assertions out))))
    (is (= :canon/x (-> out :assertions first :predicate)))))

(deftest merge-diagnostic-appends-to-record
  (let [r    (book :r/m2)
        d    (model/diagnostic {:severity :error :code :x :subject :r/m2})
        out  (rt/merge-productions r [{:kind :diagnostic :value d}])]
    (is (= 1 (count (:diagnostics out))))
    (is (= :error (-> out :diagnostics first :severity)))))

(deftest merge-repair-is-a-noop
  (let [r   (book :r/m3)
        rep (model/repair {:description "x" :operation :y})
        out (rt/merge-productions r [{:kind :repair :value rep}])]
    (is (= r out))))

(deftest merge-preserves-existing-content
  (let [existing (model/assertion {:subject :r/e :predicate :canon/p :value 0})
        r        (assoc (book :r/e) :assertions [existing])
        new-a    (model/assertion {:subject :r/e :predicate :canon/p :value 1})
        out      (rt/merge-productions r [{:kind :assertion :value new-a}])]
    (is (= 2 (count (:assertions out))))
    (is (= [0 1] (mapv :value (:assertions out))))))

(deftest merge-deduplicates-identical-assertions
  ;; ADR 0008: assertions are deduplicated by [subject predicate value status].
  (let [a1  (model/assertion {:subject :r/d :predicate :canon/p :value 1
                              :provenance {:rule :rule/a}})
        a2  (model/assertion {:subject :r/d :predicate :canon/p :value 1
                              :provenance {:rule :rule/b}})
        out (rt/merge-productions (book :r/d)
                                  [{:kind :assertion :value a1}
                                   {:kind :assertion :value a2}])]
    (is (= 1 (count (:assertions out)))
        "second assertion with identical [subject predicate value status] is suppressed")
    (is (= :rule/a (get-in (first (:assertions out)) [:provenance :rule]))
        "the first occurrence wins; provenance is preserved")
    (is (= [{:rule :rule/b}] (get-in (first (:assertions out)) [:provenance :also]))
        "the second derivation is kept as an alternative justification")))

(deftest alternative-justifications-are-recorded-once
  (let [a  (fn [rule] (model/assertion {:subject :r/d :predicate :canon/p :value 1
                                        :provenance {:rule rule :pass :infer}}))
        out (rt/merge-productions (book :r/d)
                                  (for [r [:rule/a :rule/b :rule/a :rule/b :rule/c]]
                                    {:kind :assertion :value (a r)}))
        prov (:provenance (first (:assertions out)))]
    (is (= 1 (count (:assertions out))))
    (is (= :rule/a (:rule prov)))
    (is (= [{:rule :rule/b :pass :infer} {:rule :rule/c :pass :infer}] (:also prov)))
    (is (model/valid-record? out))))

(deftest the-same-fact-is-one-assertion-whatever-its-status
  ;; ADR 0027 (amending ADR 0008): identity is [subject predicate value]; the
  ;; merged fact keeps the stronger status.
  (let [fact     {:subject :r/s :predicate :canon/p :value 1}
        asserted (model/assertion (assoc fact :status :asserted))
        proposed (model/assertion (assoc fact :status :proposed))
        rejected (model/assertion (assoc fact :status :rejected))
        merged   (fn [& as] (:assertions (rt/merge-productions (book :r/s) (for [a as] {:kind :assertion :value a}))))]
    (testing "asserted outranks proposed, in either order"
      (is (= [:asserted] (map :status (merged asserted proposed))))
      (is (= [:asserted] (map :status (merged proposed asserted)))))
    (testing "a curator's rejection is not undone by re-deriving the claim"
      (is (= [:rejected] (map :status (merged rejected proposed))))
      (is (= [:rejected] (map :status (merged rejected asserted)))))
    (testing "one fact, one id, before and after its status changes"
      (is (= (model/assertion-id proposed) (model/assertion-id rejected))))))

(deftest merge-deduplicates-identical-diagnostics
  ;; ADR 0008: diagnostics are deduplicated by [subject code severity message].
  (let [d1  (model/diagnostic {:severity :error :code :missing-title
                               :subject :r/d :message "no title"})
        d2  (model/diagnostic {:severity :error :code :missing-title
                               :subject :r/d :message "no title"})
        out (rt/merge-productions (book :r/d)
                                  [{:kind :diagnostic :value d1}
                                   {:kind :diagnostic :value d2}])]
    (is (= 1 (count (:diagnostics out))))))

(deftest merge-distinguishes-diagnostics-by-message
  ;; Same code + severity + subject but different messages: distinct.
  (let [d1  (model/diagnostic {:severity :error :code :bad-date
                               :subject :r/x :message "year out of range"})
        d2  (model/diagnostic {:severity :error :code :bad-date
                               :subject :r/x :message "format unparseable"})
        out (rt/merge-productions (book :r/x)
                                  [{:kind :diagnostic :value d1}
                                   {:kind :diagnostic :value d2}])]
    (is (= 2 (count (:diagnostics out))))))

;; ---------------------------------------------------------------------------
;; run-phase — a single pass over one phase's rules (ADR 0004/0020)
;; ---------------------------------------------------------------------------

(deftest run-phase-no-rules-is-identity
  (let [r (book :r/a :title "T")
        {:keys [record productions]} (rt/run-phase r [] :validate)]
    (is (= r record))
    (is (empty? productions))))

(deftest run-phase-skips-wrong-phase
  (let [r   (book :r/b)
        rs  (compile-many [tag-rule])
        {:keys [record productions]} (rt/run-phase r rs :validate)]
    (is (= r record))
    (is (empty? productions))))

(deftest run-phase-merges-productions
  (let [r   (book :r/c)
        rs  (compile-many [tag-rule])
        {:keys [record productions]} (rt/run-phase r rs :normalize)]
    (is (= 1 (count productions)))
    (is (= 1 (count (:assertions record))))
    (is (= :canon/seen (-> record :assertions first :predicate)))
    (is (= :rule/tag  (-> record :assertions first :provenance :rule)))))

(deftest run-phase-multi-rule
  (let [r   (book :r/d)
        rs  (compile-many [tag-rule title-required-rule])
        {:keys [record productions]} (rt/run-phase r rs :validate)]
    ;; Only title-required applies in :validate; tag-rule is :normalize.
    (is (= 1 (count productions)))
    (is (= :diagnostic (:kind (first productions))))
    (is (= :missing-title (get-in (first productions) [:value :code])))
    (is (= :validate (get-in (first productions) [:value :provenance :pass])))
    (is (= 1 (count (:diagnostics record))))))

(deftest run-phase-is-a-single-pass
  ;; A phase fires every matching rule once against the record as it entered
  ;; the phase; a rule does not observe facts another rule produced in the
  ;; same pass (ADR 0020 — no multi-cycle iteration). Chaining is expressed
  ;; across phases, not within one.
  (let [produce-x {:id :rule/produce-x
                   :phase :normalize
                   :match '[[?r :meta/kind :book]
                            (absent? ?r :canon/x)]
                   :produce {:assert {:subject '?r :predicate :canon/x :value 1}}}
        consume-x {:id :rule/consume-x
                   :phase :normalize
                   :match '[[?r :canon/x ?v]]
                   :produce {:assert {:subject '?r :predicate :canon/x-seen :value true}}}
        r         (book :r/i)
        rs        (compile-many [produce-x consume-x])
        {:keys [record]} (rt/run-phase r rs :normalize)]
    (is (some #(= :canon/x (:predicate %)) (:assertions record))
        "produce-x fires")
    (is (not-any? #(= :canon/x-seen (:predicate %)) (:assertions record))
        "consume-x does not see produce-x's same-pass output")))

(deftest run-phase-dedups-same-fact-from-two-rules
  ;; ADR 0008 survives the single-pass move: two rules deriving the same
  ;; [subject predicate value status] in one pass leave two trace entries
  ;; but a single merged assertion.
  (let [tag-again (assoc tag-rule :id :rule/tag-again)
        rs        (compile-many [tag-rule tag-again])
        {:keys [record productions]} (rt/run-phase (book :r/g) rs :normalize)]
    (is (= 2 (count productions))
        "trace records both firings")
    (is (= 1 (count (:assertions record)))
        "merge dedups identical assertions (ADR 0008)")))

;; ---------------------------------------------------------------------------
;; run-pipeline
;; ---------------------------------------------------------------------------

(deftest run-pipeline-sequences-phases
  (let [r        (book :r/p :title "Les Misérables")
        rs       (compile-many [tag-rule normalize-title-rule])
        pipeline [{:phase :normalize}
                  {:phase :validate}]
        {:keys [record]} (rt/run-pipeline r rs pipeline)]
    (is (some #(= :canon/seen              (:predicate %)) (:assertions record)))
    (is (some #(= :canon/normalized-title  (:predicate %)) (:assertions record)))))

(deftest run-pipeline-validates-shape
  (is (thrown? clojure.lang.ExceptionInfo
               (rt/run-pipeline (book :r/r) []
                                [{:phase :unknown-phase}]))))

;; ---------------------------------------------------------------------------
;; Provenance attribution: every production names its rule and phase
;; ---------------------------------------------------------------------------

(deftest provenance-names-the-producing-rule-and-phase
  (let [r        (book :r/t :title "T")
        rs       (compile-many [tag-rule title-required-rule normalize-title-rule])
        pipeline [{:phase :normalize} {:phase :validate}]
        {:keys [record]} (rt/run-pipeline r rs pipeline)
        rule-of  (fn [items] (frequencies (map #(get-in % [:provenance :rule]) items)))
        a-by     (rule-of (:assertions record))]
    (testing "assertions carry the rule that produced them"
      (is (contains? a-by :rule/tag))
      (is (contains? a-by :rule/normalize-title))
      (is (= 1 (get a-by :rule/tag))))
    (testing "a single :normalize rule yields one assertion attributed to it"
      (let [{:keys [record]} (rt/run-phase (book :r/u) (compile-many [tag-rule]) :normalize)]
        (is (= 1 (count (filter #(= :rule/tag (get-in % [:provenance :rule]))
                                (:assertions record)))))))
    (testing "a :validate rule attributes its diagnostic by rule and phase"
      (let [{:keys [record]} (rt/run-phase (book :r/v) (compile-many [title-required-rule]) :validate)
            d (first (:diagnostics record))]
        (is (= 1 (count (:diagnostics record))))
        (is (= :rule/title-required (get-in d [:provenance :rule])))
        (is (= :validate (get-in d [:provenance :pass])))))))

;; ---------------------------------------------------------------------------
;; Exit-gate integration test: 20 rules, 50+ productions, every production
;; traceable to its source rule.
;; ---------------------------------------------------------------------------

(defn- synthetic-rule
  "Generate a rule that asserts :canon/tag-i under :normalize."
  [i]
  {:id (keyword (str "rule/tag-" i))
   :phase :normalize
   :match '[[?r :meta/kind :book]]
   :produce {:assert {:subject '?r
                      :predicate (keyword (str "canon/tag-" i))
                      :value i}}})

(defn- synthetic-validator
  "Generate a validator rule that warns when :canon/title is absent."
  [i]
  {:id (keyword (str "rule/v-" i))
   :phase :validate
   :match '[[?r :meta/kind :book]
            (absent? ?r :canon/title)]
   :produce {:diagnostic {:severity :warning
                          :code (keyword (str "check-" i))
                          :subject '?r}}})

(deftest exit-gate-fifty-plus-rules-all-traceable
  (let [rs       (compile-many (concat
                                (map synthetic-rule (range 50))
                                (map synthetic-validator (range 5))))
        _        (is (= 55 (count rs)) "55 compiled rules")
        r        (book :r/gate)
        pipeline [{:phase :normalize}
                  {:phase :validate}]
        {:keys [record productions]} (rt/run-pipeline r rs pipeline)]
    (testing "At least 50 productions in total (exit gate)"
      (is (>= (count productions) 50)))
    (testing "Every produced assertion names its rule in provenance"
      (is (every? #(some? (get-in % [:provenance :rule]))
                  (:assertions record))))
    (testing "Every produced diagnostic names its rule in provenance"
      (is (every? #(some? (get-in % [:provenance :rule]))
                  (:diagnostics record))))
    (testing "Every rule that fired is attributable in provenance"
      (let [fired-rules (set (map #(get-in % [:provenance :rule])
                                  (concat (:assertions record) (:diagnostics record))))]
        ;; 50 tag-rules each produce 1 assertion, 5 validators each produce
        ;; 1 diagnostic — a single pass. All 55 must appear.
        (is (= 55 (count fired-rules)))))))

(deftest one-entity-id-with-two-iris-is-a-collision-not-a-merge
  (testing "the first entity is kept and an :entity-id-collision error recorded"
    (let [e1  (model/entity {:id :ent/F1_Work.0000000000000000 :kind :lrmoo/F1_Work :iri "http://a/w"})
          e2  (model/entity {:id :ent/F1_Work.0000000000000000 :kind :lrmoo/F1_Work :iri "http://b/w"})
          out (rt/merge-productions (book :r/e) [{:kind :entity :value e1} {:kind :entity :value e2}])]
      (is (= [e1] (:entities out)))
      (is (= [:entity-id-collision] (map :code (:diagnostics out))))
      (is (= :error (:severity (first (:diagnostics out)))))))
  (testing "a plain re-mint (same id, same or no iri) is still a silent no-op"
    (let [e  (model/entity {:id :ent/F1_Work.1 :kind :lrmoo/F1_Work})
          out (rt/merge-productions (book :r/e) [{:kind :entity :value e} {:kind :entity :value e}])]
      (is (= [e] (:entities out)))
      (is (empty? (:diagnostics out)))))
  (testing "ADR 0066: one id minted from two keys is a collision too"
    (let [e1  (model/entity {:id :ent/F1_Work.0 :kind :lrmoo/F1_Work :key ["a"]})
          e2  (model/entity {:id :ent/F1_Work.0 :kind :lrmoo/F1_Work :key ["b"]})
          out (rt/merge-productions (book :r/e) [{:kind :entity :value e1} {:kind :entity :value e2}])]
      (is (= [e1] (:entities out)))
      (is (= [:entity-id-collision] (map :code (:diagnostics out))))))
  (testing "a re-mint that brings the key the first lacked keeps it"
    (let [e1  (model/entity {:id :ent/F1_Work.0 :kind :lrmoo/F1_Work})
          e2  (model/entity {:id :ent/F1_Work.0 :kind :lrmoo/F1_Work :key ["a"]})
          out (rt/merge-productions (book :r/e) [{:kind :entity :value e1} {:kind :entity :value e2}])]
      (is (= [e2] (:entities out)))
      (is (empty? (:diagnostics out))))))

(deftest a-merge-keeps-the-score-a-duplicate-brings
  (testing "one fact derived unscored, then scored: the merged fact keeps the score, in either order (L2 review)"
    (let [r   (model/record {:id :rec/a :kind :test})
          u   (model/assertion {:subject :rec/a :predicate :p/x :value "v" :status :proposed
                                :provenance (model/provenance {:rule :r/u :pass :infer})})
          s   (model/assertion {:subject :rec/a :predicate :p/x :value "v" :status :proposed :confidence 0.95
                                :provenance (model/provenance {:rule :r/s :pass :infer})})
          one (fn [xs] (:assertions (rt/merge-productions r (map #(hash-map :kind :assertion :value %) xs))))]
      (is (= [0.95] (map :confidence (one [u s]))))
      (is (= [0.95] (map :confidence (one [s u])))))))

(deftest every-merge-clash-is-reported
  (let [clashes (fn [& ps] (let [out (rt/merge-productions (book :r/e) ps)]
                             (is (model/record-consistent? out))
                             (map (juxt :code :message) (:diagnostics out))))
        ent     (fn [m] {:kind :entity :value (model/entity (merge {:id :ent/x.1 :kind :crm/E21_Person} m))})
        frag    (fn [m] {:kind :fragment :value (model/fragment (merge {:id :frag/a :source :s} m))})
        claim   (fn [c] {:kind :assertion :value (model/assertion {:subject :r/e :predicate :x/p :value "v" :confidence c})})]
    (doseq [[field a b] [["kind" (ent {}) (ent {:kind :crm/E74_Group})]
                         ["entity-type" (ent {:entity-type "person"}) (ent {:entity-type "family"})]
                         ["identifiers" (ent {:identifiers ["1"]}) (ent {:identifiers ["2"]})]
                         ["raw" (frag {:raw "a"}) (frag {:raw "b"})]
                         ["confidence" (claim 0.9) (claim 0.2)]]
            :let [[[code message] & more] (clashes a b)]]
      (testing field
        (is (= :merge-clash code))
        (is (re-find (re-pattern (str "two " field "s")) message))
        (is (empty? more))
        (is (empty? (clashes a a)) "the same said twice is none")))
    (testing "a kind refined under the same key is none"
      (is (empty? (clashes (ent {:key ["k"]}) (assoc-in (ent {:key ["k"]}) [:value :kind] :crm/E39_Actor)))))
    (testing "two losses that differ by what they lost are two"
      (let [d (fn [v] {:kind :diagnostic :value (model/diagnostic {:severity :info :code :x :subject :r/e :message "m" :detail {:value v}})})]
        (is (= 2 (count (clashes (d "a") (d "b")))))
        (is (= 1 (count (clashes (d "a") (d "a")))))))))
