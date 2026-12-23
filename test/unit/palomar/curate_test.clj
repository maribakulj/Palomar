(ns palomar.curate-test
  "Tests for the ADR 0005 curation engine (`palomar.curate`): pending proposals are
   resolved into the workflow family (accept/reject/review), in-force and
   already-resolved assertions are left untouched, the transition log is the audit
   record, and the policies compose. Grounded both on constructed records and on
   the real DC pipeline, whose string-key WEMI inference emits four `:proposed`
   claims per record."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.curate :as curate]
            [palomar.ir :as ir]
            [palomar.model :as model]))

(defn- prop
  "A :proposed assertion on :rec/a."
  ([predicate value] (prop predicate value 1.0))
  ([predicate value confidence]
   (model/assertion {:subject :rec/a :predicate predicate :value value
                     :confidence confidence :status :proposed})))

(defn- rec [assertions]
  (model/record {:id :rec/a :kind :test :assertions assertions}))

;; ---------------------------------------------------------------------------
;; The three transitions
;; ---------------------------------------------------------------------------

(deftest accept-promotes-proposed-leaves-in-force-untouched
  (let [asserted (model/assertion {:subject :rec/a :predicate :p/kept :value "keep"})
        {:keys [record transitions]}
        (curate/curate-record (rec [(prop :p/x "v") asserted]) curate/accept-all)
        [a0 a1] (:assertions record)]
    (testing "the :proposed assertion becomes :accepted"
      (is (model/accepted? a0))
      (is (= "v" (:value a0))))
    (testing "the in-force :asserted assertion is untouched"
      (is (= asserted a1)))
    (testing "one transition is logged, proposed -> accepted via :accept"
      (is (= [{:subject :rec/a :predicate :p/x :from :proposed :to :accepted :verdict :accept}]
             transitions)))))

(deftest reject-and-flag-transitions
  (testing "reject-all moves a proposal to :rejected"
    (let [{:keys [record]} (curate/curate-record (rec [(prop :p/x "v")]) curate/reject-all)]
      (is (model/rejected? (first (:assertions record))))))
  (testing "flag-all routes a proposal to :needs-review"
    (let [{:keys [record]} (curate/curate-record (rec [(prop :p/x "v")]) curate/flag-all)]
      (is (model/needs-review? (first (:assertions record)))))))

(deftest non-pending-assertions-are-never-touched
  (let [as [(model/assertion {:subject :rec/a :predicate :p/a :value "a" :status :asserted})
            (model/assertion {:subject :rec/a :predicate :p/b :value "b" :status :retracted})
            (model/assertion {:subject :rec/a :predicate :p/c :value "c" :status :superseded})
            (model/assertion {:subject :rec/a :predicate :p/d :value "d" :status :accepted})
            (model/assertion {:subject :rec/a :predicate :p/e :value "e" :status :rejected})]
        {:keys [record transitions]} (curate/curate-record (rec as) curate/accept-all)]
    (testing "nothing in force or already resolved is curated"
      (is (= as (:assertions record)))
      (is (empty? transitions)))))

(deftest needs-review-is-pending-and-re-curatable
  (testing "a :needs-review assertion is pending — a human accept resolves it"
    (let [a (model/assertion {:subject :rec/a :predicate :p/x :value "v" :status :needs-review})
          {:keys [record transitions]} (curate/curate-record (rec [a]) curate/accept-all)]
      (is (model/accepted? (first (:assertions record))))
      (is (= :needs-review (:from (first transitions)))))))

;; ---------------------------------------------------------------------------
;; Policies compose
;; ---------------------------------------------------------------------------

(deftest accept-when-promotes-only-the-guard-passers
  (testing "accept-when accepts proposals satisfying the predicate, flags the rest"
    (let [high (prop :p/hi "hi" 0.95)
          low  (prop :p/lo "lo" 0.40)
          decide (curate/accept-when (curate/confidence-at-least 0.9))
          {:keys [record]} (curate/curate-record (rec [high low]) decide)
          [a0 a1] (:assertions record)]
      (is (model/accepted? a0))
      (is (model/needs-review? a1)))))

;; ---------------------------------------------------------------------------
;; Shape, validity, edge cases
;; ---------------------------------------------------------------------------

(deftest curated-assertions-stay-valid
  (testing "an accepted / rejected / flagged assertion still validates against the schema"
    (doseq [policy [curate/accept-all curate/reject-all curate/flag-all]]
      (let [{:keys [record]} (curate/curate-record (rec [(prop :p/x "v")]) policy)]
        (is (model/valid-assertion? (first (:assertions record))))))))

(deftest a-record-with-no-assertions-passes-through
  (let [r (model/record {:id :rec/a :kind :test})
        {:keys [record transitions]} (curate/curate-record r curate/accept-all)]
    (is (= r record))
    (is (empty? transitions))))

(deftest an-invalid-verdict-is-rejected
  (testing "a decision that is not :accept/:reject/:review throws"
    (is (thrown-with-msg?
         clojure.lang.ExceptionInfo #"must be :accept"
         (curate/curate-record (rec [(prop :p/x "v")]) (constantly :nonsense))))))

;; ---------------------------------------------------------------------------
;; Batch + summary
;; ---------------------------------------------------------------------------

(deftest curate-batch-aggregates-transitions-and-summary
  (let [r1 (model/record {:id :rec/a :kind :test :assertions [(prop :p/x "x")]})
        r2 (model/record {:id :rec/b :kind :test
                          :assertions [(model/assertion {:subject :rec/b :predicate :p/y
                                                         :value "y" :status :proposed})
                                       (model/assertion {:subject :rec/b :predicate :p/z
                                                         :value "z" :status :asserted})]})
        {:keys [records transitions summary]} (curate/curate [r1 r2] curate/accept-all)]
    (testing "every record's proposals are curated"
      (is (= 2 (count records)))
      (is (= 2 (count transitions))))
    (testing "the summary counts by resulting status"
      (is (= {:accepted 2 :rejected 0 :needs-review 0 :superseded 0 :total 2} summary)))))

;; ---------------------------------------------------------------------------
;; Reporting
;; ---------------------------------------------------------------------------

(deftest format-curation-renders-summary-and-the-empty-case
  (testing "no proposals -> an honest one-liner"
    (is (= "apply-repairs: no pending proposals to curate."
           (curate/format-curation (curate/curate [] curate/accept-all) "accept"))))
  (testing "with proposals -> a summary line and per-transition lines"
    (let [result (curate/curate [(rec [(prop :p/x "v")])] curate/accept-all)
          out    (curate/format-curation result "accept")]
      (is (str/includes? out "1 proposal curated"))
      (is (str/includes? out "1 accepted"))
      (is (str/includes? out "proposed → accepted"))))
  (testing "tolerates a single-record (curate-record) result, which carries :transitions but no :summary"
    (let [single (curate/curate-record (rec [(prop :p/x "v")]) curate/accept-all)]
      (is (not (contains? single :summary)))                ; the sharp edge: no :summary
      (is (str/includes? (curate/format-curation single "accept") "1 accepted")))))

;; ---------------------------------------------------------------------------
;; On the real pipeline (DC string-key WEMI inference emits three :proposed claims)
;; ---------------------------------------------------------------------------

(def ^:private dc-fixture "test/fixtures/documentary/dublin-core/w3c_dc_example1.xml")

(deftest curates-the-proposed-claims-a-real-conversion-emits
  (let [{:keys [records]} (convert/to-wemi :dc {:record-id :doc/ex1} (slurp dc-fixture))
        before (mapcat :assertions records)
        n-prop (count (filter model/proposed? before))
        n-asrt (count (filter model/asserted? before))
        {:keys [records summary]} (curate/curate records curate/accept-all)
        after  (mapcat :assertions records)]
    (testing "the DC string-key WEMI inference produced three :proposed claims (the
              Work's R3 and the names; the record's own R4 is stated, ADR 0070)"
      (is (= 3 n-prop)))
    (testing "accept-all promotes exactly those three; the asserted floor is untouched"
      (is (= 3 (:accepted summary)))
      (is (= 3 (count (filter model/accepted? after))))
      (is (zero? (count (filter model/proposed? after))))
      (is (= n-asrt (count (filter model/asserted? after)))))))

;; --- reasons and explicit supersession (audit S28) ---------------------------

(deftest a-decision-can-carry-its-reason
  (let [r (model/record {:id :r/x :kind :t
                         :assertions [(model/assertion {:subject :r/x :predicate :p/a :value 1
                                                        :status :proposed})]})
        {:keys [transitions]} (curate/curate-record r (constantly [:reject "duplicate of :r/y"]))]
    (is (= [{:subject :r/x :predicate :p/a :from :proposed :to :rejected
             :verdict :reject :reason "duplicate of :r/y"}]
           transitions))))

(deftest supersede-replaces-an-assertion-and-logs-why
  (let [old (model/assertion {:subject :r/x :predicate :canon/date :value "1826" :status :asserted})
        new (model/assertion {:subject :r/x :predicate :canon/date :value "1862"})
        r   (model/record {:id :r/x :kind :t :assertions [old]})
        {:keys [record transitions]} (curate/supersede r old new "typo in the source: 1826 for 1862")]
    (is (= [:superseded :accepted] (map :status (:assertions record))))
    (is (= :curate/supersede (get-in (second (:assertions record)) [:provenance :rule])))
    (is (model/valid-record? record))
    (is (= :superseded (:to (first transitions))))
    (is (= "1862" (get-in (first transitions) [:replaced-by :value])))
    (is (= "typo in the source: 1826 for 1862" (:reason (first transitions))))
    (testing "only an in-force assertion can be superseded"
      (is (thrown? clojure.lang.ExceptionInfo (curate/supersede record old new "again"))))))

(deftest a-supersession-is-reported-with-its-reason
  (let [old {:subject :r/x :predicate :canon/date :value "1826"}          ; caller passes no status
        r   (model/record {:id :r/x :kind :t
                           :assertions [(model/assertion (assoc old :status :asserted))]})
        res (curate/supersede r old {:subject :r/x :predicate :canon/date :value "1862"} "typo")
        out (curate/format-curation res "manual")]
    (is (= :asserted (:from (first (:transitions res)))))                 ; taken from the record
    (is (str/includes? out "1 superseded"))
    (is (str/includes? out "(typo)"))))

(deftest supersede-refuses-the-same-fact
  (testing "replacing an assertion by one with the same subject, predicate and value is no supersession (ADR 0027)"
    (let [a   (model/assertion {:subject :r/s :predicate :canon/title :value "T"})
          rec (model/record {:id :r/s :kind :doc :assertions [a]})]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"same fact"
                            (curate/supersede rec a (assoc a :confidence 0.5) "no-op"))))))

(deftest decisions-travel-with-the-record
  (testing "each decision is an annotation about the assertion it decided, with who, when and why (ADR 0028)"
    (let [a       (model/assertion {:subject :r/s :predicate :lrmoo/R4_embodies :value "x" :status :proposed})
          rec     (model/record {:id :r/s :kind :doc :assertions [a]})
          at      #inst "2026-10-25T12:00:00Z"
          {:keys [record]} (curate/curate-record rec (constantly [:reject "wrong edition"]) {:by "curator-1" :at at})
          [h]     (curate/history record a)]
      (is (= :rejected (:status (first (:assertions record)))))
      (is (= {:verdict :reject :from :proposed :to :rejected :reason "wrong edition" :by "curator-1" :at at} h))
      (is (model/valid-record? record))))
  (testing "a supersession records the replacement's id"
    (let [old (model/assertion {:subject :r/s :predicate :canon/title :value "Old"})
          new (model/assertion {:subject :r/s :predicate :canon/title :value "New"})
          {:keys [record]} (curate/supersede (model/record {:id :r/s :kind :doc :assertions [old]}) old new "typo")
          [h] (curate/history record old)]
      (is (= :supersede (:verdict h)))
      (is (= (model/assertion-id new) (:replaced-by h))))))

(deftest a-threshold-never-accepts-an-assertion-of-no-score
  (testing "a proposal of no confidence, as the rules make them, is routed to review by a threshold, never accepted (L2)"
    (let [unscored (model/assertion {:subject :rec/a :predicate :p/u :value "u" :status :proposed})
          scored   (prop :p/s "s" 0.95)
          {:keys [record]} (curate/curate-record (rec [unscored scored]) (curate/accept-when (curate/confidence-at-least 0.9)))
          [a0 a1] (:assertions record)]
      (is (model/needs-review? a0))
      (is (model/accepted? a1))
      (is (not (contains? a0 :confidence)) "curation adds no score")
      (is (= [record] (ir/read-records (ir/->edn [record]))) "and the EDN pivot reads it back unscored"))))
