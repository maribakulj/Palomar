(ns palomar.rules-test
  "Tests for the rule DSL: schema validation, compilation, pattern
   matching, guards, production actions, and provenance tagging."
  (:require [clojure.set]
            [clojure.test :refer [deftest is testing]]
            [palomar.model :as model]
            [palomar.rules :as rules]))

;; ---------------------------------------------------------------------------
;; Helpers
;; ---------------------------------------------------------------------------

(defn- book-record [& {:keys [id title kind]
                       :or {id :r/book1 kind :book}}]
  (model/record
   {:id id
    :kind kind
    :assertions (cond-> []
                  title (conj (model/assertion {:subject id
                                                :predicate :canon/title
                                                :value title})))}))

(defn- run [rule record]
  (rules/apply-rule (rules/compile-rule rule) record))

;; ---------------------------------------------------------------------------
;; Variables and helpers
;; ---------------------------------------------------------------------------

(deftest variable-detection
  (is (rules/variable? '?r))
  (is (rules/variable? '?title))
  (is (not (rules/variable? 'r)))
  (is (not (rules/variable? :?r)))
  (is (not (rules/variable? "?r"))))

(deftest wildcard-detection
  (is (rules/wildcard? '_))
  (is (not (rules/wildcard? '?_)))
  (is (not (rules/wildcard? '-))))

;; ---------------------------------------------------------------------------
;; Triple view of a record
;; ---------------------------------------------------------------------------

(deftest record-triples-covers-struct-and-assertions
  (let [r (book-record :id :r/r1 :kind :book :title "Les Misérables")
        triples (rules/record-triples r)]
    (is (contains? (set triples) [:r/r1 :meta/id :r/r1]))
    (is (contains? (set triples) [:r/r1 :meta/kind :book]))
    (is (contains? (set triples) [:r/r1 :canon/title "Les Misérables"]))))

(deftest record-triples-leaves-out-assertions-no-longer-in-force
  (testing "rejected, superseded and retracted assertions do not feed the matcher; proposed ones do"
    (let [a  (fn [status v]
               (model/assertion {:subject :r/x :predicate :canon/title :value v :status status}))
          r  (model/record {:id :r/x :kind :book
                            :assertions [(a :asserted "Kept")
                                         (a :proposed "Proposed")
                                         (a :rejected "Rejected")
                                         (a :superseded "Superseded")
                                         (a :retracted "Retracted")]})
          titles (set (for [[_ p v] (rules/record-triples r)
                            :when (= :canon/title p)]
                        v))]
      (is (= #{"Kept" "Proposed"} titles)))))

(deftest record-triples-exposes-source-and-provenance
  (let [prov (model/provenance {:source :xml/sample :pass :ingest})
        r    (model/record {:id :r/s :kind :book
                            :source :xml/sample
                            :provenance prov})
        ts   (set (rules/record-triples r))]
    (is (contains? ts [:r/s :meta/source :xml/sample]))
    (is (contains? ts [:r/s :meta/provenance prov]))))

(deftest record-triples-emits-one-triple-per-fragment
  (let [r  (model/record {:id :r/f :kind :book
                          :fragments [(model/fragment {:id :frag/a :source :xml})
                                      (model/fragment {:id :frag/b :source :xml})]})
        ts (set (rules/record-triples r))]
    (is (contains? ts [:r/f :meta/fragment :frag/a]))
    (is (contains? ts [:r/f :meta/fragment :frag/b]))))

(deftest record-triples-emits-one-triple-per-diagnostic
  (let [r  (model/record {:id :r/d :kind :book
                          :diagnostics [(model/diagnostic {:severity :error
                                                           :code :missing-title
                                                           :subject :r/d})
                                        (model/diagnostic {:severity :warning
                                                           :code :weak-id
                                                           :subject :r/d})]})
        ts (set (rules/record-triples r))]
    (is (contains? ts [:r/d :meta/diagnostic :missing-title]))
    (is (contains? ts [:r/d :meta/diagnostic :weak-id]))))

(deftest record-triples-omits-nil-struct-fields
  (let [r  (model/record {:id :r/n :kind :book})
        ts (set (rules/record-triples r))]
    (is (contains? ts [:r/n :meta/id :r/n]))
    (is (contains? ts [:r/n :meta/kind :book]))
    (is (not (some (fn [[_ p _]] (= :meta/source p)) ts)))
    (is (not (some (fn [[_ p _]] (= :meta/provenance p)) ts)))
    (is (not (some (fn [[_ p _]] (= :meta/fragment p)) ts)))
    (is (not (some (fn [[_ p _]] (= :meta/diagnostic p)) ts)))))

;; ---------------------------------------------------------------------------
;; Schema validation
;; ---------------------------------------------------------------------------

(deftest rule-schema-accepts-valid-rule
  (is (rules/valid-rule?
       {:id :rule/t
        :phase :validate
        :match '[[?r :meta/kind :book]]
        :produce {:diagnostic {:severity :info :code :seen-book :subject '?r}}})))

(deftest rule-schema-rejects-unknown-phase
  (is (not (rules/valid-rule?
            {:id :rule/t
             :phase :gibberish
             :match '[[?r :meta/kind :book]]
             :produce {}}))))

(deftest rule-schema-rejects-bad-match-shape
  (is (not (rules/valid-rule?
            {:id :rule/t
             :phase :validate
             :match ['(bogus-predicate ?r)]
             :produce {}}))))

;; ---------------------------------------------------------------------------
;; Compile-time checks
;; ---------------------------------------------------------------------------

(deftest compile-rejects-unbound-variable-in-produce
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rule
                {:id :rule/t
                 :phase :validate
                 :match '[[?r :meta/kind :book]]
                 :produce {:diagnostic {:severity :warning
                                        :code :missing-thing
                                        :subject '?missing}}}))))

(deftest compile-rejects-unbound-variable-in-guard
  ;; Regression: guards consume bindings, they do not introduce them.
  ;; A variable referenced only by a guard must fail at compile-time.
  (is (thrown-with-msg?
       clojure.lang.ExceptionInfo
       #"unbound variables in a guard"
       (rules/compile-rule
        {:id :rule/g
         :phase :validate
         :match '[[?r :meta/kind :book]
                  (matches? ?unbound "^Le")]
         :produce {:diagnostic {:severity :info :code :x :subject '?r}}}))))

(deftest compile-rejects-a-guard-before-its-binding
  ;; it compiled, and threw on the first record that had the clause before it
  (let [rule (fn [match] {:id :rule/g :phase :validate :match match
                          :produce {:diagnostic {:severity :info :code :x :subject '?r}}})]
    (doseq [match '[[[?r :meta/kind :book] (string? ?t) [?r :canon/title ?t]]
                    [[?r :meta/kind :book] (field ?t :text ?x) [?r :canon/title ?t]]
                    [[?r :meta/kind :book] (not (= ?t "x") [?r :canon/title ?t])]
                    [[?r :meta/kind :book] (optional (string? ?t) [?r :canon/title ?t])]
                    [[?r :meta/kind :book] (any [[?r :canon/title ?t]] [(string? ?t)])]]]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"unbound variables in a guard" (rules/compile-rule (rule match)))
          (pr-str match)))
    (is (rules/compile-rule (rule '[[?r :canon/title ?t] (not [?r :canon/date ?d] (not= ?d ?t))]))
        "a guard inside a clause reads what the clauses before it, inside and out, bind")))

(deftest compile-rejects-guard-only-binding-leaking-to-produce
  ;; Even more subtle: a variable that appears *only* in a guard should
  ;; not be considered bound for the purpose of :produce either.
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rule
                {:id :rule/h
                 :phase :validate
                 :match '[[?r :canon/title ?t]
                          (= ?t ?ghost)]
                 :produce {:diagnostic {:severity :info
                                        :code :x
                                        :subject '?ghost}}}))))

(deftest compile-accepts-guard-using-pattern-bound-variable
  ;; Sanity: when the guard variable IS bound by a triple-pattern, the
  ;; rule must still compile without complaint.
  (is (some? (rules/compile-rule
              {:id :rule/ok
               :phase :validate
               :match '[[?r :canon/title ?t]
                        (matches? ?t "^Le")]
               :produce {:diagnostic {:severity :info
                                      :code :starts-with-le
                                      :subject '?r}}}))))

(deftest compile-rejects-malformed-rule
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rule {:id :rule/t
                                    :phase :validate}))))

(deftest compile-rejects-unknown-action
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rule
                {:id :rule/t
                 :phase :validate
                 :match '[[?r :meta/kind :book]]
                 :produce {:emit {:foo '?r}}}))))

;; ---------------------------------------------------------------------------
;; Basic pattern matching
;; ---------------------------------------------------------------------------

(deftest match-binds-variables-from-struct
  (let [rule {:id :rule/t1
              :phase :validate
              :match '[[?r :meta/kind :book]]
              :produce {:diagnostic {:severity :info
                                     :code :saw-book
                                     :subject '?r}}}
        r    (book-record :id :r/abc)
        outs (run rule r)]
    (is (= 1 (count outs)))
    (is (= :diagnostic (:kind (first outs))))
    (is (= :r/abc (get-in (first outs) [:value :subject])))))

(deftest match-returns-no-rows-when-pattern-fails
  (let [rule {:id :rule/t2
              :phase :validate
              :match '[[?r :meta/kind :journal]]
              :produce {:diagnostic {:severity :info
                                     :code :saw-journal
                                     :subject '?r}}}
        r    (book-record :kind :book)]
    (is (empty? (run rule r)))))

(deftest match-binds-value-from-assertion
  (let [rule {:id :rule/t3
              :phase :validate
              :match '[[?r :meta/kind :book]
                       [?r :canon/title ?title]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/normalized-title
                                 :value '?title}}}
        r    (book-record :id :r/x :title "Les Misérables")
        outs (run rule r)]
    (is (= 1 (count outs)))
    (is (= :assertion (:kind (first outs))))
    (is (= "Les Misérables" (get-in (first outs) [:value :value])))))

(deftest literal-position-matching
  (let [rule {:id :rule/t4
              :phase :validate
              :match '[[?r :canon/title "Les Misérables"]]
              :produce {:diagnostic {:severity :info :code :match :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :id :r/y :title "Les Misérables")))))
    (is (= 0 (count (run rule (book-record :id :r/z :title "Other")))))))

(deftest wildcard-matches-without-binding
  (let [rule {:id :rule/t5
              :phase :validate
              :match '[[?r :canon/title _]]
              :produce {:diagnostic {:severity :info :code :has-title :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :id :r/k :title "Any")))))))

;; ---------------------------------------------------------------------------
;; Guards (stdlib predicates)
;; ---------------------------------------------------------------------------

(deftest absent-guard-filters-rows
  (let [rule {:id :rule/title-required
              :phase :validate
              :match '[[?r :meta/kind :book]
                       (absent? ?r :canon/title)]
              :produce {:diagnostic {:severity :error
                                     :code :missing-title
                                     :subject '?r}}}]
    (testing "book without title triggers diagnostic"
      (let [outs (run rule (book-record :id :r/nt))]
        (is (= 1 (count outs)))
        (is (= :missing-title (get-in (first outs) [:value :code])))))
    (testing "book with title does not trigger"
      (is (empty? (run rule (book-record :id :r/wt :title "Something")))))))

(deftest present-guard
  (let [rule {:id :rule/t6
              :phase :validate
              :match '[[?r :meta/kind :book]
                       (present? ?r :canon/title)]
              :produce {:diagnostic {:severity :info :code :has-title :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :title "X")))))
    (is (empty? (run rule (book-record))))))

(deftest absent-and-present-see-struct-fields
  ;; Regression: absent?/present? used to query :assertions only, missing
  ;; struct fields like :meta/kind, :meta/source. They now query the
  ;; unified triple-view and observe the full structural vocabulary.
  (testing "present? on :meta/kind is true for any well-formed record"
    (let [rule {:id :rule/has-kind
                :phase :validate
                :match '[[?r :meta/id ?_id]
                         (present? ?r :meta/kind)]
                :produce {:diagnostic {:severity :info :code :has-kind
                                       :subject '?r}}}]
      (is (= 1 (count (run rule (book-record :id :r/k)))))))
  (testing "absent? on :meta/source distinguishes records with and without source"
    (let [rule {:id :rule/no-source
                :phase :validate
                :match '[[?r :meta/id ?_id]
                         (absent? ?r :meta/source)]
                :produce {:diagnostic {:severity :info :code :no-source
                                       :subject '?r}}}
          with    (model/record {:id :r/with :kind :book :source :xml/x})
          without (model/record {:id :r/wo   :kind :book})]
      (is (empty? (run rule with)))
      (is (= 1 (count (run rule without)))))))

(deftest absent-on-meta-fragment-distinguishes-fragmented-records
  (let [rule {:id :rule/no-fragments
              :phase :validate
              :match '[[?r :meta/id ?_id]
                       (absent? ?r :meta/fragment)]
              :produce {:diagnostic {:severity :info :code :no-fragments
                                     :subject '?r}}}
        with    (model/record {:id :r/wf :kind :book
                               :fragments [(model/fragment {:id :frag/x
                                                            :source :xml})]})
        without (model/record {:id :r/wof :kind :book})]
    (is (empty? (run rule with)))
    (is (= 1 (count (run rule without))))))

(deftest matches-guard
  (let [rule {:id :rule/t7
              :phase :validate
              :match '[[?r :canon/title ?t]
                       (matches? ?t "^Les")]
              :produce {:diagnostic {:severity :info :code :starts-with-les :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :id :r/a :title "Les Misérables")))))
    (is (empty? (run rule (book-record :id :r/b :title "Notre Dame"))))))

(deftest in-guard
  (let [rule {:id :rule/t8
              :phase :validate
              :match '[[?r :meta/kind ?k]
                       (in? ?k [:book :journal])]
              :produce {:diagnostic {:severity :info :code :known-kind :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :kind :book)))))
    (is (empty? (run rule (book-record :kind :sculpture))))))

(deftest equality-guard-filters
  (let [rule {:id :rule/t9
              :phase :validate
              :match '[[?r :meta/kind ?k]
                       (= ?k :book)]
              :produce {:diagnostic {:severity :info :code :is-book :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :kind :book)))))
    (is (empty? (run rule (book-record :kind :journal))))))

;; ---------------------------------------------------------------------------
;; Production actions
;; ---------------------------------------------------------------------------

(deftest assert-production-tags-provenance
  (let [rule {:id :rule/annotate
              :phase :normalize
              :match '[[?r :meta/kind :book]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/seen
                                 :value true}}}
        out  (first (run rule (book-record :id :r/p)))]
    (is (= :assertion (:kind out)))
    (is (= :asserted (get-in out [:value :status])))
    (is (= :rule/annotate (get-in out [:value :provenance :rule])))
    (is (= :normalize (get-in out [:value :provenance :pass])))))

(deftest diagnostic-production-tags-provenance
  (let [rule {:id :rule/dx
              :phase :validate
              :match '[[?r :meta/kind :book]
                       (absent? ?r :canon/title)]
              :produce {:diagnostic {:severity :error
                                     :code :missing-title
                                     :subject '?r
                                     :message "No title."}}}
        out  (first (run rule (book-record :id :r/x)))]
    (is (= :diagnostic (:kind out)))
    (is (= :rule/dx (get-in out [:value :provenance :rule])))
    (is (= :validate (get-in out [:value :provenance :pass])))
    (is (= "No title." (get-in out [:value :message])))))

(deftest assert-template-provenance-fields-are-preserved
  ;; Engine fields (:rule, :pass) win, but template-supplied fields like
  ;; :source and :derivation must survive.
  (let [rule {:id :rule/derive
              :phase :infer
              :match '[[?r :meta/kind :book]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/derived
                                 :value true
                                 :provenance {:source :compute/heuristic-x
                                              :derivation [:rule/upstream]}}}}
        out  (first (run rule (book-record :id :r/dp)))
        prov (get-in out [:value :provenance])]
    (is (= :rule/derive (:rule prov))             "engine-supplied :rule wins")
    (is (= :infer       (:pass prov))             "engine-supplied :pass wins")
    (is (= :compute/heuristic-x (:source prov))   "template :source preserved")
    (is (= [:rule/upstream] (:derivation prov))   "template :derivation preserved")))

(deftest assert-template-cannot-override-engine-rule-or-pass
  ;; Even if a malicious or buggy template tries to set :rule/:pass, the
  ;; engine's values must win — otherwise the trace is a lie.
  (let [rule {:id :rule/honest
              :phase :validate
              :match '[[?r :meta/kind :book]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/x
                                 :value 1
                                 :provenance {:rule :rule/imposter
                                              :pass :ingest}}}}
        out  (first (run rule (book-record :id :r/lie)))
        prov (get-in out [:value :provenance])]
    (is (= :rule/honest (:rule prov)))
    (is (= :validate    (:pass prov)))))

(deftest diagnostic-template-provenance-is-also-deep-merged
  (let [rule {:id :rule/d-prov
              :phase :validate
              :match '[[?r :meta/kind :book]]
              :produce {:diagnostic {:severity :info :code :note
                                     :subject '?r
                                     :provenance {:source :hand/curated}}}}
        out  (first (run rule (book-record :id :r/dp2)))
        prov (get-in out [:value :provenance])]
    (is (= :rule/d-prov (:rule prov)))
    (is (= :validate    (:pass prov)))
    (is (= :hand/curated (:source prov)))))

(deftest repair-production
  (let [rule {:id :rule/fix
              :phase :repair
              :match '[[?r :meta/kind :book]]
              :produce {:repair {:description "Attach canonical title."
                                 :operation :copy-from
                                 :basis :dc/alternative}}}
        out  (first (run rule (book-record)))]
    (is (= :repair (:kind out)))
    (is (= :copy-from (get-in out [:value :operation])))))

(deftest multiple-actions-per-rule
  (let [rule {:id :rule/multi
              :phase :validate
              :match '[[?r :meta/kind :book]]
              :produce {:assert {:subject '?r :predicate :canon/seen :value true}
                        :diagnostic {:severity :info
                                     :code :seen-book
                                     :subject '?r}}}
        outs (run rule (book-record))]
    (is (= 2 (count outs)))
    (is (= #{:assertion :diagnostic} (set (map :kind outs))))))

;; ---------------------------------------------------------------------------
;; Joins: multiple patterns contribute shared bindings
;; ---------------------------------------------------------------------------

(deftest multiple-patterns-cartesian-join
  (let [r (model/record
           {:id :r/m :kind :book
            :assertions [(model/assertion {:subject :r/m :predicate :canon/title :value "A"})
                         (model/assertion {:subject :r/m :predicate :canon/title :value "B"})]})
        rule {:id :rule/join
              :phase :validate
              :match '[[?r :meta/kind :book]
                       [?r :canon/title ?t]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/seen-title
                                 :value '?t}}}
        outs (run rule r)]
    (is (= 2 (count outs)))
    (is (= #{"A" "B"} (set (map #(get-in % [:value :value]) outs))))))

;; ---------------------------------------------------------------------------
;; The produced assertions validate against the model schema
;; ---------------------------------------------------------------------------

(deftest produced-assertions-are-schema-valid
  (let [rule {:id :rule/emit
              :phase :infer
              :match '[[?r :meta/kind :book]
                       [?r :canon/title ?t]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/normalized-title
                                 :value '?t}}}
        outs (run rule (book-record :id :r/v :title "Title"))]
    (is (every? #(model/valid-assertion? (:value %))
                (filter #(= :assertion (:kind %)) outs)))))

;; ---------------------------------------------------------------------------
;; compiled-rule constructor
;;
;; The escape hatch for external compilers (currently only the mapping
;; compiler). We test the contract directly here so the validation
;; branches are not solely exercised through downstream callers.
;; ---------------------------------------------------------------------------

(deftest compiled-rule-without-doc-omits-doc-key
  (let [cr (rules/compiled-rule {:id :rule/cr1
                                 :phase :normalize
                                 :runner (fn [_record] [])})]
    (is (= :rule/cr1 (:id cr)))
    (is (= :normalize (:phase cr)))
    (is (not (contains? cr :doc)))))

(deftest compiled-rule-with-doc-carries-it-through
  (let [cr (rules/compiled-rule {:id :rule/cr2
                                 :phase :infer
                                 :doc "Hand-rolled rule."
                                 :runner (fn [_record] [])})]
    (is (= "Hand-rolled rule." (:doc cr)))))

(deftest compiled-rule-output-is-runnable-via-apply-rule
  ;; The whole point of compiled-rule is that it produces something
  ;; apply-rule accepts. If this round-trip ever breaks, the mapping
  ;; compiler breaks with it.
  (let [productions [{:kind :diagnostic
                      :value (model/diagnostic {:severity :info
                                                :code :hand-rolled
                                                :subject :r/x})}]
        cr (rules/compiled-rule {:id :rule/cr3
                                 :phase :validate
                                 :runner (fn [_record] productions)})]
    (is (= productions (rules/apply-rule cr (model/record {:id :r/x :kind :book}))))))

(deftest compiled-rule-rejects-non-keyword-id
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #"keyword :id"
                        (rules/compiled-rule {:id "rule/oops"
                                              :phase :normalize
                                              :runner (fn [_] [])})))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #"keyword :id"
                        (rules/compiled-rule {:id nil
                                              :phase :normalize
                                              :runner (fn [_] [])}))))

(deftest compiled-rule-rejects-missing-phase
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #":phase"
                        (rules/compiled-rule {:id :rule/cr
                                              :phase nil
                                              :runner (fn [_] [])}))))

(deftest compiled-rule-rejects-non-callable-runner
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #"callable :runner"
                        (rules/compiled-rule {:id :rule/cr
                                              :phase :normalize
                                              :runner nil})))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #"callable :runner"
                        (rules/compiled-rule {:id :rule/cr
                                              :phase :normalize
                                              :runner :not-a-fn}))))

;; ---------------------------------------------------------------------------
;; compile-rules and apply-rule error paths
;; ---------------------------------------------------------------------------

(deftest compile-rules-returns-vector-of-runnable-rules
  (let [rs   [{:id :rule/a :phase :validate
               :match '[[?r :meta/kind :book]]
               :produce {:diagnostic {:severity :info :code :a :subject '?r}}}
              {:id :rule/b :phase :validate
               :match '[[?r :meta/kind :journal]]
               :produce {:diagnostic {:severity :info :code :b :subject '?r}}}]
        crs  (rules/compile-rules rs)
        outs (mapcat #(rules/apply-rule % (book-record :id :r/k :kind :book)) crs)]
    (is (vector? crs))
    (is (= 2 (count crs)))
    (is (= [:a] (map #(get-in % [:value :code]) outs)))))

(deftest compile-rules-fails-fast-on-first-invalid
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rules
                [{:id :rule/ok :phase :validate
                  :match '[[?r :meta/kind :book]]
                  :produce {:diagnostic {:severity :info :code :ok :subject '?r}}}
                 {:id :rule/bad :phase :gibberish
                  :match '[[?r :meta/kind :book]]
                  :produce {}}]))))

(deftest apply-rule-rejects-uncompiled-rule
  ;; Calling apply-rule on a raw rule (without ::runner) must fail with
  ;; a clear error rather than silently returning nothing.
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #"not compiled"
                        (rules/apply-rule {:id :rule/raw :phase :validate}
                                          (book-record)))))

;; ---------------------------------------------------------------------------
;; not= guard
;; ---------------------------------------------------------------------------

(deftest not-equal-guard-filters
  ;; The `not=` stdlib predicate is the natural pair of `=`; tested here
  ;; so the symmetry isn't latently broken by a refactor.
  (let [rule {:id :rule/ne
              :phase :validate
              :match '[[?r :meta/kind ?k]
                       (not= ?k :journal)]
              :produce {:diagnostic {:severity :info :code :not-journal :subject '?r}}}]
    (is (= 1 (count (run rule (book-record :kind :book)))))
    (is (empty? (run rule (book-record :kind :journal))))))

;; ---------------------------------------------------------------------------
;; supported-actions
;; ---------------------------------------------------------------------------

(deftest supported-actions-enumerates-the-stdlib
  (is (= #{:assert :diagnostic :repair :entity :construct} (rules/supported-actions))))

;; ---------------------------------------------------------------------------
;; Validate-rule explanation surface
;; ---------------------------------------------------------------------------

(deftest validate-rule-returns-nil-for-valid-and-explains-otherwise
  (let [ok {:id :rule/ok :phase :validate
            :match '[[?r :meta/kind :book]]
            :produce {:diagnostic {:severity :info :code :seen :subject '?r}}}
        ko {:id :rule/ko :phase :gibberish
            :match '[[?r :meta/kind :book]]
            :produce {}}]
    (is (nil? (rules/validate-rule ok)))
    (is (some? (rules/validate-rule ko)))))

;; ---------------------------------------------------------------------------
;; Phase-dependent default status (ADR 0005)
;; ---------------------------------------------------------------------------

(deftest infer-phase-defaults-to-proposed
  (let [rule {:id :rule/inf
              :phase :infer
              :match '[[?r :meta/kind :book]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/guess
                                 :value true}}}
        out  (first (run rule (book-record :id :r/i)))]
    (is (= :proposed (get-in out [:value :status])))))

(deftest repair-phase-defaults-to-proposed
  (let [rule {:id :rule/rp
              :phase :repair
              :match '[[?r :meta/kind :book]]
              :produce {:assert {:subject '?r
                                 :predicate :canon/guess
                                 :value true}}}
        out  (first (run rule (book-record :id :r/q)))]
    (is (= :proposed (get-in out [:value :status])))))

;; ---------------------------------------------------------------------------
;; Produce template substitution distinguishes presence from truth
;; ---------------------------------------------------------------------------

(deftest produce-preserves-false-and-nil-bound-values
  ;; A variable legitimately bound by normal matching to a *falsey* value (false
  ;; or nil) must reach the produced assertion as that value — `substitute` must
  ;; test a binding's *presence*, not its *truth*. Exercised through the public
  ;; compile-rule / apply-rule path (no access to the private `substitute`).
  (letfn [(copy-out [v]
            (let [rec  (model/record
                        {:id :rec/a :kind :test
                         :assertions [(model/assertion {:subject :rec/a
                                                        :predicate :flag/v
                                                        :value v})]})
                  rule {:id :rule/copy :phase :normalize
                        :match '[[?s :flag/v ?v]]
                        :produce {:assert {:subject '?s :predicate :out/copy :value '?v}}}]
              (->> (run rule rec)
                   (filter #(= :out/copy (get-in % [:value :predicate])))
                   first)))]
    (testing "a variable bound to false is substituted as false (not treated as unbound)"
      (let [out (copy-out false)]
        (is (= :assertion (:kind out)))
        (is (false? (get-in out [:value :value])))))
    (testing "a variable bound to nil is substituted as nil"
      (let [out (copy-out nil)]
        (is (= :assertion (:kind out)))
        (is (nil? (get-in out [:value :value])))))
    (testing "a genuinely unbound :produce variable is still rejected (at compile time)"
      ;; substitute's runtime "Unbound variable in produce template" guard is kept
      ;; unchanged; for data-form rules it is preempted by the compile-time
      ;; bound-variable check, so an unbound produce var never reaches production.
      (is (thrown-with-msg?
           clojure.lang.ExceptionInfo #"unbound"
           (rules/compile-rule
            {:id :rule/bad :phase :normalize
             :match '[[?s :flag/v ?v]]
             :produce {:assert {:subject '?s :predicate :out/x :value '?missing}}}))))))

;; ---------------------------------------------------------------------------
;; The match that fired a rule is kept in provenance (audit S27)
;; ---------------------------------------------------------------------------

(deftest a-production-records-the-bindings-that-fired-it
  (let [rule {:id      :rule/echo-title
              :phase   :infer
              :match   '[[?r :canon/title ?t]]
              :produce {:assert {:subject '?r :predicate :canon/note :value '?t}}}
        prods (run rule (book-record :id :r/b1 :title "Les Misérables"))
        prov  (get-in (first prods) [:value :provenance])]
    (is (= :rule/echo-title (:rule prov)))
    (is (= '{?r :r/b1 ?t "Les Misérables"} (:bindings prov)))))

;; ---------------------------------------------------------------------------
;; :construct, mint, optional, not, (ref ?x) — ADR 0035
;; ---------------------------------------------------------------------------

(def ^:private book
  (model/record
   {:id :rec/b :kind :test
    :assertions [(model/assertion {:subject :rec/b :predicate :canon/title :value "Nadja"})
                 (model/assertion {:subject :rec/b :predicate :canon/agent :value (model/reference :frag/a)})
                 (model/assertion {:subject :frag/a :predicate :canon/agent :value "Breton, André"})
                 (model/assertion {:subject :frag/a :predicate :canon/role :value :creator})]}))

(defn- produce [rule record] (rules/apply-rule (rules/compile-rule rule) record))

(deftest construct-writes-a-graph-and-declares-what-it-mints
  (let [ps (produce {:id :r/crm :phase :infer
                     :match '[[?r :canon/title ?t] [?r :canon/agent (ref ?f)] [?f :canon/agent ?n]]
                     :produce {:construct '[[(mint :crm/E12_Production (str ?r)) :crm/P14_carried_out_by (mint :crm/E21_Person ?n)]
                                            [(mint :crm/E21_Person ?n) :crm/P1_is_identified_by ?n {:status :asserted}]]}}
                    book)
        ents (filter #(= :entity (:kind %)) ps)
        as   (map :value (filter #(= :assertion (:kind %)) ps))
        prod (model/mint-entity-id :crm/E12_Production [":rec/b"])
        pers (model/mint-entity-id :crm/E21_Person ["Breton, André"])]
    (is (= #{[prod :crm/E12_Production] [pers :crm/E21_Person]} (set (map (juxt (comp :id :value) (comp :kind :value)) ents))))
    (is (= 2 (count ents)) "an entity minted twice is declared once")
    (is (some #(= [prod :crm/P14_carried_out_by (model/reference pers) :proposed]
                  ((juxt :subject :predicate :value :status) %)) as)
        "a minted object is a reference; the phase sets the status")
    (is (some #(= [pers "Breton, André" :asserted] ((juxt :subject :value :status) %)) as))
    (is (every? #(= :r/crm (get-in % [:provenance :rule])) as))))

(deftest an-optional-that-does-not-match-drops-its-triples-only
  (let [rule {:id :r/opt :phase :infer
              :match '[[?r :canon/title ?t] (optional [?r :canon/date ?d])]
              :produce {:construct '[[(mint :x/Thing ?t) :x/title ?t]
                                     [(mint :x/Thing ?t) :x/date ?d]]}}
        preds (fn [rec] (set (keep #(get-in % [:value :predicate]) (produce rule rec))))]
    (is (= #{:x/title} (preds book)))
    (is (= #{:x/title :x/date}
           (preds (update book :assertions conj (model/assertion {:subject :rec/b :predicate :canon/date :value "1928"})))))))

(deftest not-keeps-a-row-only-when-nothing-matches
  (let [rule {:id :r/not :phase :infer
              :match '[[?r :canon/title ?t] (not [?r :canon/agent (ref ?g)] [?g :canon/role :creator])]
              :produce {:construct '[[?r :x/anonymous ?t]]}}]
    (is (empty? (produce rule book)))
    (is (= 1 (count (produce rule (update book :assertions (partial remove #(= :canon/role (:predicate %))))))))))

(deftest ref-in-a-pattern-matches-only-a-reference
  (let [rule {:id :r/ref :phase :infer
              :match '[[?r :canon/title (ref ?x)]]
              :produce {:construct '[[?r :x/y ?x]]}}]
    (is (empty? (produce rule book)) "a literal is not a reference")))

(deftest construct-terms-are-checked
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rule {:id :r/x :phase :infer :match '[[?r :a/b ?v]]
                                    :produce {:construct '[[?r :a/c]]}}))
      "a construct triple has three terms")
  (is (thrown? clojure.lang.ExceptionInfo
               (rules/compile-rule {:id :r/x :phase :infer :match '[[?r :a/b ?v] (optional [?r :a/c ?w])]
                                    :produce {:assert '{:subject ?r :predicate :a/d :value ?w}}}))
      "only a construct template may use a variable an optional binds")
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Unknown construct term"
                        (produce {:id :r/x :phase :infer :match '[[?r :canon/title ?t]]
                                  :produce {:construct '[[?r :a/c (upper ?t)]]}}
                                 book))))

(deftest mint-keys-are-tuples-not-joined-strings
  (testing "[\"a|b\" \"c\"] and [\"a\" \"b|c\"] mint two entities (post-audit test 08)"
    (let [rule (fn [parts] {:id :r/k :phase :infer :match '[[?r :canon/title ?t]]
                            :produce {:construct [[(apply list 'mint :x/K parts) :x/p '?t]]}})
          id   #(get-in (first (filter (fn [p] (= :entity (:kind p))) (produce (rule %) book))) [:value :id])]
      (is (not= (id ["a|b" "c"]) (id ["a" "b|c"])))
      (is (not= (id ["1"]) (id [1])) "a string and a number are different parts"))))

(def ^:private with-actor
  {:id :rec/a :kind :test
   :assertions [{:subject :rec/a :predicate :x/actor :value (model/structured {:name "Rodin" :role "Auftraggeber; Mäzen"})}
                {:subject :rec/a :predicate :x/actor :value (model/structured {:name "Rudier"})}]})

(deftest a-field-of-a-structured-value-is-matched
  (testing "(field ?v :key x) binds or checks a field; a value without it does not match (post-audit 8)"
    (let [names (fn [match] (set (map #(get-in % [:value :value]) (filter #(= :assertion (:kind %))
                                                                          (produce {:id :r/f :phase :infer :match match
                                                                                    :produce {:assert '{:subject ?r :predicate :x/name :value ?n}}}
                                                                                   with-actor)))))]
      (is (= #{"Rodin" "Rudier"} (names '[[?r :x/actor ?a] (field ?a :name ?n)])))
      (is (= #{"Rodin"} (names '[[?r :x/actor ?a] (field ?a :name ?n) (field ?a :role ?role)])) "no role, no row")
      (is (= #{"Rudier"} (names '[[?r :x/actor ?a] (field ?a :name ?n) (not (field ?a :role _))])))
      (is (= #{"Rudier"} (names '[[?r :x/actor ?a] (field ?a :name "Rudier") (field ?a :name ?n)])) "a literal checks")))
  (testing "a field clause reads a bound value only"
    (is (thrown? clojure.lang.ExceptionInfo
                 (rules/compile-rule {:id :r/f :phase :infer :match '[(field ?a :name ?n)]
                                      :produce {:assert '{:subject :x/s :predicate :x/name :value ?n}}})))))

(deftest a-term-is-looked-up-in-a-vocabulary
  (testing "vocabularies are data: each `; `-joined part of a term, its concepts (post-audit 8)"
    (is (= [#{:role/passive} #{:role/passive}] (rules/vocab-concepts :lido/actor-roles "Auftraggeber; Mäzen")))
    (is (= [#{:role/gives-title} #{}] (rules/vocab-concepts :lido/actor-roles "Verkäufer; Auktionator")))
    (is (= [#{:subject/ofness}] (rules/vocab-concepts :lido/subject-types "Description"))))
  (testing "vocab-some? and vocab-all? guard a rule"
    (let [fired (fn [g] (seq (produce {:id :r/v :phase :infer :match ['[?r :x/actor ?a] '(field ?a :role ?role) g]
                                       :produce {:assert '{:subject ?r :predicate :x/p :value true}}}
                                      with-actor)))]
      (is (fired '(vocab-all? :lido/actor-roles ?role :role/passive)))
      (is (not (fired '(vocab-some? :lido/actor-roles ?role :role/gives-title))))))
  (testing "an unknown vocabulary is refused"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Unknown vocabulary"
                          (rules/vocab-concepts :lido/no-such "x")))))

(deftest any-is-a-disjunction
  (testing "(any [clauses…] …): a row each branch makes; a variable is bound when every branch binds it (post-audit 8, K4)"
    (let [names (fn [match] (set (map #(get-in % [:value :value]) (filter #(= :assertion (:kind %))
                                                                          (produce {:id :r/any :phase :infer :match match
                                                                                    :produce {:assert '{:subject ?r :predicate :x/name :value ?n}}}
                                                                                   with-actor)))))]
      (is (= #{"Rodin" "Rudier"} (names '[[?r :x/actor ?a] (field ?a :name ?n)
                                          (any [(field ?a :role ?role) (vocab-some? :lido/actor-roles ?role :role/passive)]
                                               [(not (field ?a :role _))])])))
      (is (= #{"Rudier"} (names '[[?r :x/actor ?a] (field ?a :name ?n) (not (any [(field ?a :role ?role)] [(field ?a :uri _)]))])))
      (is (thrown? clojure.lang.ExceptionInfo
                   (rules/compile-rule {:id :r/any :phase :infer
                                        :match '[[?r :x/actor ?a] (any [(field ?a :name ?n)] [(field ?a :role ?q)])]
                                        :produce {:assert '{:subject ?r :predicate :x/name :value ?n}}}))
          "a variable one branch does not bind is not bound"))))

(deftest a-lookup-term-maps-a-value
  (testing "(lookup :table key): the value a lookup table maps key to, else its default (post-audit 8, K4)"
    (let [out (fn [kind] (->> (produce {:id :r/l :phase :infer :match '[[?r :x/kind ?k]]
                                        :produce {:construct '[[?r :x/class (lookup :lido/event-classes ?k)]]}}
                                       {:id :rec/k :kind :test :assertions [{:subject :rec/k :predicate :x/kind :value kind}]})
                              (filter #(= :assertion (:kind %))) (map #(get-in % [:value :value]))))]
      (is (= [:crm/E12_Production] (out "production")))
      (is (= [] (out "no such kind")) "no value, no default: no triple"))))

(deftest guards-are-tested-as-soon-as-their-variables-are-bound
  (testing "the compiler moves a guard or a not up to where its variables are bound: the same rows, sooner (post-audit 8, K4)"
    (let [rule {:id :r/plan :phase :infer
                :match '[[?r :x/actor ?a] [?r :x/actor ?b] (field ?a :name ?n) (field ?b :name ?m) (= ?n "Rodin")]
                :produce {:assert '{:subject ?r :predicate :x/pair :value ?m}}}]
      (is (= ['[?r :x/actor ?a] '[?r :x/actor ?b] '(field ?a :name ?n) '(= ?n "Rodin") '(field ?b :name ?m)]
             (:match (rules/plan-rule (assoc rule :match '[[?r :x/actor ?a] [?r :x/actor ?b] (field ?a :name ?n) (field ?b :name ?m) (= ?n "Rodin")]))))
          "the clauses that bind keep their order")
      (is (= ['[?r :x/actor ?a] '(not [?r :x/z _]) '[?r :x/actor ?b]]
             (:match (rules/plan-rule {:id :r/p :phase :infer :match '[[?r :x/actor ?a] [?r :x/actor ?b] (not [?r :x/z _])] :produce {}})))
          "a not waits for the variables it shares, and no longer")
      (is (= #{"Rodin" "Rudier"} (set (map #(get-in % [:value :value]) (filter #(= :assertion (:kind %)) (produce rule with-actor)))))))))

(deftest planning-never-changes-the-rows
  (testing "a guard or not moves up, never past a clause that may bind one of its variables, never down (K4 review)"
    (let [rec  (update with-actor :assertions conj {:subject :rec/a :predicate :x/z :value "Something"})
          rows (fn [match] (try (set (map #(get-in % [:value :value]) (filter #(= :assertion (:kind %))
                                                                              (produce {:id :r/p :phase :infer :match match
                                                                                        :produce {:assert '{:subject ?r :predicate :x/v :value ?a}}}
                                                                                       rec))))
                                (catch clojure.lang.ExceptionInfo _ :throws)))
          src  (fn [match] (let [r (rules/compile-rule {:id :r/s :phase :infer :match match :produce {:assert '{:subject ?r :predicate :x/v :value ?a}}})]
                             (:match r)))]
      (doseq [m ['[[?r :x/actor ?a] (optional (field ?a :role ?n)) (field ?a :name ?n) (= ?n "Rudier")]
                 '[[?r :x/actor ?a] (optional (field ?a :role ?n)) (field ?a :name ?n) (not [?r :x/z ?n])]
                 '[[?r :x/actor ?a] (any [(field ?a :role ?n)] [(not (field ?a :role _))]) (field ?a :name ?n) (not= ?n "x")]
                 '[[?r :x/actor ?a] (not [?r :x/z ?n]) (field ?a :name ?n)]]]
        (is (= (rows m) (rows (src m))) (pr-str m)))))
  (testing "the compiled rule runs its planned match"
    (let [r (rules/compile-rule {:id :r/s :phase :infer
                                 :match '[[?r :x/actor ?a] [?r :x/actor ?b] (field ?a :name ?n) (= ?n "Rodin")]
                                 :produce {:assert '{:subject ?r :predicate :x/v :value ?b}}})]
      (is (= '[[?r :x/actor ?a] [?r :x/actor ?b] (field ?a :name ?n) (= ?n "Rodin")] (:match r)))
      (is (= #{:rec/a} (set (map #(get-in % [:value :subject]) (rules/apply-rule r with-actor))))))))

(deftest a-mint-is-the-same-whatever-else-the-record-holds
  (testing "two values equal but printed apart mint apart, as without the cache (K4 review)"
    (let [ids (fn [vals] (->> (produce {:id :r/m :phase :infer :match '[[?r :x/v ?v]]
                                        :produce {:construct '[[?r :x/e (mint :x/T ?v)]]}}
                                       {:id :rec/m :kind :test :assertions (for [v vals] {:subject :rec/m :predicate :x/v :value v})})
                              (filter #(= :entity (:kind %))) (map #(get-in % [:value :id])) set))
          m1  (array-map :a "1" :b "2")
          m2  (array-map :b "2" :a "1")]
      (is (= (ids [m2]) (clojure.set/difference (ids [m1 m2]) (ids [m1])))))))

(deftest a-rule-cites-what-it-read
  (testing "a production carries the evidence of every assertion its match read, and the record it derives from (post-audit 8, K5)"
    (let [ev  (fn [x] [{:selector {:type :xpath :value x}}])
          rec {:id :rec/e :kind :test
               :assertions [(model/assertion {:subject :rec/e :predicate :x/actor :value (model/structured {:name "Rodin"})
                                              :provenance (model/provenance {:pass :ingest :evidence (ev "/a[1]")})})
                            (model/assertion {:subject :rec/e :predicate :x/event :value "production"
                                              :provenance (model/provenance {:pass :ingest :evidence (ev "/e[1]")})})
                            (model/assertion {:subject :rec/e :predicate :x/other :value "unread"
                                              :provenance (model/provenance {:pass :ingest :evidence (ev "/o[1]")})})]}
          [p] (filter #(= :assertion (:kind %))
                      (produce {:id :r/e :phase :infer :match '[[?r :x/event ?k] [?r :x/actor ?a] (field ?a :name ?n)]
                                :produce {:construct '[[?r :x/maker ?n {:status :asserted}]]}}
                               rec))
          prov (get-in p [:value :provenance])]
      (is (= #{"/a[1]" "/e[1]"} (set (map #(get-in % [:selector :value]) (:evidence prov)))) "what it read, not what it did not")
      (is (= [:rec/e] (:derivation prov)))
      (is (not (contains? (:bindings prov) '?a)) "a structured value is cited by its evidence, not copied into the trace")
      (is (= "Rodin" (get (:bindings prov) '?n))))))

(deftest a-mint-of-an-iri-names-its-node
  (testing "(mint kind iri): the entity is the authority's, its :iri that IRI (post-audit 8, K5)"
    (let [ents (fn [v] (->> (produce {:id :r/i :phase :infer :match '[[?r :x/v ?v]]
                                      :produce {:construct '[[?r :x/e (mint :x/T ?v)]]}}
                                     {:id :rec/i :kind :test :assertions [{:subject :rec/i :predicate :x/v :value v}]})
                            (filter #(= :entity (:kind %))) (map :value)))]
      (is (= ["http://d-nb.info/gnd/118512374"] (map :iri (ents "http://d-nb.info/gnd/118512374"))))
      (is (= [nil] (map :iri (ents ":lido/x|1.1|1.1"))) "a local key names no IRI"))))

;; ---------------------------------------------------------------------------
;; Confidence: stated, never made up (review of 2026-11-09, L2)
;; ---------------------------------------------------------------------------

(deftest a-rule-states-no-confidence-it-was-not-given
  (testing "an :assert or a :construct carries no :confidence unless the rule states one; a proposal is not 1.0"
    (let [asserted (produce {:id :r/a :phase :infer
                             :match '[[?r :canon/title ?t]]
                             :produce {:assert {:subject '?r :predicate :x/seen :value '?t}}}
                            book)
          built    (produce {:id :r/c :phase :infer
                             :match '[[?r :canon/title ?t]]
                             :produce {:construct '[[?r :x/maybe ?t {:status :proposed}]
                                                    [?r :x/scored ?t {:status :proposed :confidence 0.6}]]}}
                            book)
          as       (map :value (filter #(= :assertion (:kind %)) (concat asserted built)))]
      (is (= 3 (count as)))
      (is (not-any? #(contains? % :confidence) (remove #(= :x/scored (:predicate %)) as)))
      (is (= [0.6] (keep #(when (= :x/scored (:predicate %)) (:confidence %)) as)) "a stated confidence is kept")
      (is (every? model/valid-assertion? as)))))

(deftest a-construct-confidence-is-a-stated-measure
  (testing "a :construct triple's :confidence is a number from 0 to 1, refused at compile time otherwise (L2 review)"
    (doseq [bad ['{:confidence ?t} '{:confidence 1.5} '{:confidence "high"} '{:certainty 0.5}]]
      (is (thrown? clojure.lang.ExceptionInfo
                   (rules/compile-rule {:id :r/bad :phase :infer :match '[[?r :canon/title ?t]]
                                        :produce {:construct [['?r :x/v '?t bad]]}}))
          (pr-str bad)))
    (let [[a] (map :value (filter #(= :assertion (:kind %))
                                  (produce {:id :r/one :phase :infer :match '[[?r :canon/title ?t]]
                                            :produce {:construct '[[?r :x/v ?t {:confidence 1}]]}}
                                           book)))]
      (is (= 1.0 (:confidence a)) "a whole number is read as the double it means")
      (is (model/valid-assertion? a)))))
