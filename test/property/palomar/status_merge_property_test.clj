(ns palomar.status-merge-property-test
  "The status a merged fact keeps does not depend on the order its claims
   arrive in (remediation 2026-12, A2; ADR 0064): merging statuses is a
   join — commutative, associative, idempotent — and two decisions that
   disagree make a conflict, never a winner by arrival."
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [palomar.model :as model]
            [palomar.runtime :as rt]))

(def ^:private status-gen
  "Every status, and none (a hand-built assertion may carry no status)."
  (gen/elements (conj (vec (sort model/statuses)) nil)))

(defn- claim [status]
  (cond-> {:subject :doc/r :predicate :canon/title :value "X"}
    status (assoc :status status)))

(defn- merged-status
  "The status of the one fact `statuses`' claims merge into, in that order."
  [statuses]
  (let [r (rt/merge-productions (model/record {:id :doc/r :kind :doc})
                                (mapv (fn [s] {:kind :assertion :value (claim s)}) statuses))]
    (assert (= 1 (count (:assertions r))))
    ;; an absent status is `:asserted` (ADR 0064): compared as such
    (or (:status (first (:assertions r))) :asserted)))

(defspec merging-statuses-is-commutative 300
  (prop/for-all [a status-gen b status-gen]
                (= (merged-status [a b]) (merged-status [b a]))))

(defspec merging-statuses-is-associative 300
  (prop/for-all [a status-gen b status-gen c status-gen]
                (= (merged-status [a b c]) (merged-status [c b a]) (merged-status [b c a]))))

(defspec merging-statuses-is-idempotent 100
  (prop/for-all [a status-gen]
                (= (merged-status [a]) (merged-status [a a]))))

(defspec the-order-of-many-claims-does-not-matter 200
  (prop/for-all [ss (gen/not-empty (gen/vector status-gen 1 8))]
                (= (merged-status ss) (merged-status (reverse ss)) (merged-status (shuffle ss)))))

(deftest two-decisions-that-disagree-are-a-conflict
  (testing "an acceptance and a rejection, in either order"
    (is (= :conflicted (merged-status [:accepted :rejected])))
    (is (= :conflicted (merged-status [:rejected :accepted]))))
  (testing "an acceptance against a supersession or a retraction"
    (is (= :conflicted (merged-status [:accepted :superseded])))
    (is (= :conflicted (merged-status [:retracted :accepted]))))
  (testing "decisions that agree the claim does not hold are no conflict: the curator's rejection wins"
    (is (= :rejected (merged-status [:superseded :rejected :retracted])))
    (is (= :retracted (merged-status [:superseded :retracted]))))
  (testing "a conflict absorbs every later claim"
    (is (= :conflicted (merged-status [:accepted :rejected :accepted])))
    (is (= :conflicted (merged-status [:proposed :accepted :rejected :needs-review]))))
  (testing "a conflict is pending: out of force, withheld from a fact export, open to curation"
    (is (model/pending? {:status :conflicted}))
    (is (not (model/in-force? {:status :conflicted})))))

(deftest a-claim-without-status-is-asserted
  (testing "a proposal does not demote a status-less fact"
    (is (= :asserted (merged-status [nil :proposed])))
    (is (= :asserted (merged-status [:proposed nil]))))
  (testing "a status-less claim is in force, as an export reads it"
    (is (model/in-force? {}))
    (is (model/in-force? {:status nil}))))
