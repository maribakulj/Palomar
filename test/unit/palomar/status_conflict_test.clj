(ns palomar.status-conflict-test
  "A claim whose decisions disagree is `:conflicted` (ADR 0064): pending,
   so withheld from a fact export, quoted in the proposals graph of a
   dataset, and resolved by a curator like any pending claim."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.curate :as curate]
            [palomar.model :as model]
            [palomar.plugins.lrmoo.dataset :as dataset]
            [palomar.runtime :as rt]))

(def ^:private title "Un titre disputé")

(defn- conflicted-record
  "A Work whose title one source accepts and another rejects."
  []
  (rt/merge-productions
   (model/record {:id :doc/w :kind :doc})
   (for [s [:accepted :rejected]]
     {:kind :assertion :value (model/assertion {:subject :doc/w :predicate :lrmoo/title :value title :status s})})))

(deftest a-conflict-is-pending-and-curated-as-such
  (let [r (conflicted-record)
        a (first (:assertions r))]
    (testing "the two decisions make one conflicted claim"
      (is (= 1 (count (:assertions r))))
      (is (= :conflicted (:status a))))
    (testing "a fact export withholds it and counts it"
      (let [{:keys [output withheld]} (convert/export-records :ntriples [r] {})]
        (is (not (str/includes? output title)))
        (is (= 1 withheld))))
    (testing "a dataset quotes it in the proposals graph, never in the facts graph"
      (let [out (:output (convert/export-records :nquads [r] {}))
            ln  (first (filter #(str/includes? % title) (str/split-lines out)))]
        (is (some? ln))
        (is (str/includes? ln dataset/proposals-graph))
        (is (not (str/includes? ln dataset/facts-graph)))))
    (testing "a curator's decision resolves it, and it is then a fact"
      (let [r' (:record (curate/decide-one r a :accept "the source that accepts it is right" {:by "curator@example.org"}))]
        (is (= :accepted (:status (first (:assertions r')))))
        (is (str/includes? (:output (convert/export-records :ntriples [r'] {})) title))))))
