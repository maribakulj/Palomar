(ns palomar.iconography.candidates-test
  "Candidates are found by words, ordered, and never more than candidates."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.iconography.alignment :as al]
            [palomar.iconography.candidates :as candidates]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.transfer :as transfer]))

(def ^:private iconclass (delay (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en" "fr"]})))

(defn- thesaurus [& labels]
  (let [t "http://www.w3.org/1999/02/22-rdf-syntax-ns#type" s "http://www.w3.org/2004/02/skos/core#"]
    (schemes/from-triples (mapcat (fn [i l] (let [c {:iri (str "https://example.org/c" i)}]
                                              [[c {:iri t} {:iri (str s "Concept")}] [c {:iri (str s "prefLabel")} {:lit l :lang "en"}]]))
                                  (range) labels)
                          {:id nil})))

(deftest a-text-is-found-by-its-last-segment-before-a-keyword
  (let [ms (candidates/candidates (thesaurus "The lions") @iconclass {:lang "en"})]
    (is (= [["https://iconclass.org/25F23%28LION%29" 0.95] ["https://iconclass.org/11H%28JEROME%29" 0.8]]
           (map (juxt :object :similarity) (take 2 ms))))))

(deftest a-label-finds-the-text-that-is-it
  (let [ms (candidates/candidates (thesaurus "beast of prey" "bony fish (animal)" "zzz") @iconclass {:lang "en"})]
    (is (some #(= "https://iconclass.org/25F62" (:object %)) (filter #(= "bony fish (animal)" (:subject-label %)) ms))
        "a qualifier apart")
    (is (not-any? #(= "zzz" (:subject-label %)) ms) "none is better than a wrong one")
    (is (= (range 1 (inc (count ms))) (map :row ms)))))

(deftest a-candidate-is-never-an-answer
  (let [ms (candidates/candidates (thesaurus "lions") @iconclass {:lang "en"})]
    (is (seq ms))
    (is (every? #(and (= :unspecified (:relation %)) (:similarity %) (nil? (:confidence %))) ms))
    (is (not-any? al/curated? ms))
    (is (= :proposed (:outcome (transfer/translate (transfer/index ms {}) "https://example.org/c0"))))
    (testing "it is written and read as SSSOM"
      (is (= ms (map #(dissoc % :set) (:mappings (al/read-sssom (al/->sssom {:set {:mapping_set_id "https://example.org/set"} :mappings (map #(assoc % :set "x") ms)})))))))))

(deftest candidates-are-bounded-and-can-be-asked-for-some-concepts
  (let [from (thesaurus "zzz" "lions")]
    (is (>= 1 (count (candidates/candidates from @iconclass {:lang "en" :limit 1 :ids ["https://example.org/c1"]}))))
    (is (= #{"https://example.org/c1"} (set (map :subject (candidates/candidates from @iconclass {:ids ["https://example.org/c1"]})))))))
