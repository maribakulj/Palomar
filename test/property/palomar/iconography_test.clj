(ns palomar.iconography-test
  "What a mapping set lets one say, whatever the set: nothing no mapping
   gives, nothing sure that nobody decided."
  (:require [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [palomar.iconography.alignment :as al]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.transfer :as transfer]))

(defn- iri [prefix n] (str "https://example.org/" prefix "/" n))
(def ^:private size 8)

(def ^:private a-scheme
  "A hierarchy, cycles and several parents included."
  (gen/let [edges (gen/vector (gen/tuple (gen/choose 0 (dec size)) (gen/choose 0 (dec size))) 0 12)]
    (let [t {:iri "http://www.w3.org/1999/02/22-rdf-syntax-ns#type"} skos #(hash-map :iri (str "http://www.w3.org/2004/02/skos/core#" %))]
      (schemes/from-triples (concat (for [i (range size)] [{:iri (iri "a" i)} t (skos "Concept")])
                                    (for [[x y] edges] [{:iri (iri "a" x)} (skos "broader") {:iri (iri "a" y)}]))
                            {:id nil}))))

(def ^:private an-object
  (let [one (gen/fmap #(iri "b" %) (gen/choose 0 (dec size)))]
    (gen/frequency [[6 one] [1 (gen/fmap #(hash-map :all %) (gen/vector-distinct one {:num-elements 2}))]
                    [1 (gen/fmap #(hash-map :any %) (gen/vector-distinct one {:num-elements 2}))] [1 (gen/return :none)]])))

(def ^:private a-set
  (gen/fmap #(vec (map-indexed (fn [i m] (assoc m :row (inc i))) %))
            (gen/vector (gen/let [s (gen/choose 0 (dec size)) o an-object r (gen/elements (sort al/relations)) no? (gen/frequency [[8 (gen/return false)] [1 (gen/return true)]])
                                  j (gen/elements ["semapv:ManualMappingCuration" "semapv:LexicalMatching" "semapv:UnspecifiedMatching"])]
                          (cond-> {:subject (iri "a" s) :object o :relation r :justification j} no? (assoc :not? true)))
                        0 14)))

(defn- members [o] (cond (string? o) [o] (map? o) (or (:all o) (:any o)) :else []))

(defspec every-answer-is-a-mapping-s 300
  (prop/for-all [scheme a-scheme, ms a-set]
                (let [idx (transfer/index ms {:from scheme}) rows (into {} (map (juxt :row identity)) ms)]
                  (every? (fn [id]
                            (let [above (into {id 0} (schemes/ancestors scheme id))
                                  {:keys [outcome answers]} (transfer/translate idx id)]
                              (and (some #{outcome} transfer/outcomes)
                                   (every? (fn [{:keys [object relation status steps mapping]}]
                                             (let [m (rows (:row mapping))]
                                               (and (= m mapping) (not (:not? m))
                                                    (some #{object} (members (:object m)))
                                                    (= steps (above (:subject m)))
                                                    ;; sure: a person decided it, and what shows the subject shows the object
                                                    (or (= :proposed status) (and (al/curated? m) (#{:exact :broad} (:relation m)) (not (:any (:object m)))))
                                                    ;; exact: said of the concept itself
                                                    (or (not= :exact relation) (and (zero? steps) (= :exact (:relation m)))))))
                                           answers)
                                   (= (count answers) (count (distinct (map :object answers)))))))
                          (map #(iri "a" %) (range size))))))

;; cycles in the source's hierarchy and in the target's
(defspec what-a-person-mapped-is-answered-and-what-they-denied-is-not 300
  (prop/for-all [scheme a-scheme, target a-scheme, ms a-set]
                (let [here   (fn [o] (if (map? o) (update-vals o (partial mapv #(iri "a" (last (re-find #"(\d+)$" %))))) (if (string? o) (iri "a" (last (re-find #"(\d+)$" o))) o)))
                      ms     (mapv #(update % :object here) ms)
                      idx    (transfer/index ms {:from scheme :to target})
                      denied (filter #(and (:not? %) (al/curated? %)) ms)]
                  (every? (fn [id]
                            (let [ups  (into #{id} (map first) (schemes/ancestors scheme id))
                                  sure (filter #(= :asserted (:status %)) (:answers (transfer/translate idx id)))]
                              (and
                               ;; somebody mapped it, and nobody denied anything of it or above it: something is sure
                               (or (some (comp ups :subject) denied)
                                   (not-any? #(and (ups (:subject %)) (not (:not? %)) (al/curated? %) (#{:exact :broad} (:relation %))
                                                   (or (string? (:object %)) (:all (:object %)))) ms)
                                   (seq sure))
                               ;; an ancestor gives nothing a person denied of the concept itself
                               (not-any? (fn [a] (and (pos? (:steps a))
                                                      (some #(and (= id (:subject %)) (= (:object a) (:object %)) (#{:broad :unspecified} (:relation %))) denied)))
                                         sure))))
                          (map #(iri "a" %) (range size))))))

(defspec a-set-reads-as-it-was-written 200
  (prop/for-all [ms a-set]
                (let [ms (mapv #(assoc % :set "https://example.org/set") ms)]
                  (= ms (:mappings (al/read-sssom (al/->sssom {:set {:mapping_set_id "https://example.org/set"} :mappings ms})))))))
