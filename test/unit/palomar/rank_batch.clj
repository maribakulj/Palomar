(ns palomar.rank-batch
  "`candidates/rank-each` over a batch, in the shape `reconcile/agent-candidates`
   gives: what the tests compare the two by."
  (:require [palomar.candidates :as candidates]))

(defn rank
  "The items of `rank-each` of `mentions`, best first, each mention read
   alike by the matcher (with a model) counted once."
  ([mentions authority] (rank mentions authority {}))
  ([mentions authority opts]
   (let [model? (some? (:model opts))
         per    (map #(dissoc % :mention) (candidates/rank-each mentions authority opts))
         alike  #(update % :generation dissoc :mention)
         per    (if model? (:out (reduce (fn [{:keys [seen out] :as acc} x]
                                           (if (seen (alike x)) acc {:seen (conj seen (alike x)) :out (conj out x)}))
                                         {:seen #{} :out []} per))
                    per)
         all    (fn [k] (vec (mapcat k per)))
         best   (fn [k] (vec (sort-by (if model? (comp - :match-weight) (comp - :score)) (all k))))]
     (cond-> {:proposals  (best :proposals)
              :rejected   (if model? (all :rejected) (best :rejected))
              :generation (mapv :generation per)}
       model? (assoc :abstained (best :abstained))))))
