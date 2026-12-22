(ns palomar.iconography.transfer
  "What a mapping set lets one say in another vocabulary of what a
   description says in its own (ADR 0091).

   A description says that an image shows, or is about, a concept. The
   question is not what concept of the other vocabulary resembles it, but
   which ones the image then shows too:

   | the mapping says the object is | the image shows it | the answer      |
   |--------------------------------|--------------------|-----------------|
   | exact                          | yes                | `:exact`        |
   | broader                        | yes                | `:broad`, less precise |
   | a compound of all its members  | each of them       | `:part`, their link lost |
   | a compound of any of them      | one or the other   | `:either`, proposed |
   | narrower, close, of no stated kind | perhaps        | proposed        |
   | related                        | nothing says so    | none, reported  |

   and what shows a concept shows those above it, so a concept without a
   sure mapping takes the exact or broader mappings of its nearest mapped
   ancestors, as `:broad` answers, `:steps` up.

   An answer is `:asserted` only when a person decided its mapping
   (`alignment/curated?`); any other is `:proposed`, for a curator. Every
   concept gets an `:outcome`, so that what finds no answer is counted
   (`outcomes`)."
  (:require [palomar.iconography.alignment :as al]
            [palomar.iconography.schemes :as schemes]))

(def outcomes
  "What came of a concept, best first:
   - `:exact`, `:parts`, `:broader`: a sure answer, the same concept, several
     that express it together, or a broader one;
   - `:proposed`: only answers a curator must decide;
   - `:related-only`: only related concepts, which say nothing of the image;
   - `:no-equivalent`: a curator looked, and found none;
   - `:unmapped`: no mapping of it or above it;
   - `:unknown-concept`: its vocabulary holds no such concept."
  [:exact :parts :broader :proposed :related-only :no-equivalent :unmapped :unknown-concept])

(defn index
  "Mapping rows ready to translate with. `:from` is the scheme of their
   subjects: it gives the ancestors, and says which concepts exist; without
   it a concept takes its own mappings only. `:to`, the scheme of their
   objects, leaves out an answer another one implies. `:max-steps` bounds how
   far up an ancestor is taken."
  [mappings {:keys [from to max-steps]}]
  (let [denied (into #{} (comp (filter :not?) (map (juxt :subject :relation :object))) mappings)]
    {:from from :to to :max-steps max-steps
     :by-subject (group-by :subject (remove #(or (:not? %) (nil? (:relation %)) (denied ((juxt :subject :relation :object) %))) mappings))}))

(defn- answers-of
  "The answers mapping `m` gives its own subject."
  [{:keys [object relation] :as m}]
  (let [status (if (al/curated? m) :asserted :proposed)
        answer (fn [o r s] {:object o :relation r :status s :steps 0 :mapping m})]
    (cond
      (or (= :none object) (= :related relation)) []
      (:any object)                               (for [o (:any object)] (answer o :either :proposed))
      (:all object)                               (for [o (:all object)] (if (#{:exact :broad} relation)
                                                                           (answer o :part status)
                                                                           (answer o relation :proposed)))
      (#{:exact :broad} relation)                 [(answer object relation status)]
      :else                                       [(answer object relation :proposed)])))

(defn- upward?
  "True when what shows the mapping's subject shows its object."
  [{:keys [relation object]}]
  (and (#{:exact :broad} relation) (or (string? object) (:all object))))

(defn- from-ancestors
  "The answers of the nearest ancestors of `id` with an upward mapping `ok?`
   takes: of the ancestors that have one, those not above another."
  [{:keys [from by-subject max-steps]} id ok?]
  (when from
    (let [mapped (for [[a steps] (schemes/ancestors from id)
                       :while (or (nil? max-steps) (<= steps max-steps))
                       :let  [ms (filter #(and (upward? %) (ok? %)) (by-subject a))]
                       :when (seq ms)]
                   [a steps ms])
          higher (into #{} (mapcat (fn [[a]] (map first (schemes/ancestors from a)))) mapped)]
      (for [[a steps ms] mapped :when (not (higher a)), m ms, ans (answers-of m)]
        (assoc ans :relation :broad :steps steps :through a)))))

(defn- sure? [a] (= :asserted (:status a)))

(defn- strongest-first [as]
  (let [rank (zipmap [:exact :part :broad :close :narrow :unspecified :either] (range))]
    (sort-by (juxt :steps (comp rank :relation)) as)))

(defn- distinct-by
  "`coll` less the elements whose `k` an earlier one has, in order."
  [k coll]
  (second (reduce (fn [[seen out] x] (let [v (k x)] (if (seen v) [seen out] [(conj seen v) (conj out x)]))) [#{} []] coll)))

(defn- without-implied
  "`answers` less those a no less sure one implies: the same object again, or
   one above another's in the target scheme."
  [to answers]
  (let [surest (into #{} (comp (filter sure?) (map :object)) answers)
        firsts (distinct-by :object (remove #(and (not (sure? %)) (surest (:object %))) answers))
        above  (fn [a] (if to (into #{} (map first) (schemes/ancestors to (:object a))) #{}))
        ups    (map (juxt sure? above) (filter #(#{:exact :part :broad} (:relation %)) firsts))]
    (vec (remove (fn [a] (some (fn [[s up]] (and (up (:object a)) (or s (not (sure? a))))) ups)) firsts))))

(defn translate
  "What concept `id` becomes: `{:id :outcome :answers [{:object :relation
   :status :steps :through :mapping}…]}`, the answers nearest and strongest
   first (see the ns doc)."
  [{:keys [from to by-subject] :as idx} id]
  (let [id     (schemes/canonical id)
        own    (by-subject id)
        direct (strongest-first (mapcat answers-of own))
        sure   (when-not (some sure? direct) (from-ancestors idx id al/curated?))
        weak   (when (and (empty? direct) (empty? sure)) (from-ancestors idx id (constantly true)))
        found  (without-implied to (concat direct sure weak))
        by-rel (group-by :relation (filter sure? found))]
    {:id      id
     :answers found
     :outcome (cond
                (by-rel :exact)                          :exact
                (by-rel :part)                           :parts
                (by-rel :broad)                          :broader
                (seq found)                              :proposed
                (some #(= :none (:object %)) own)        :no-equivalent
                (and from (nil? (schemes/concept from id))) :unknown-concept
                (seq own)                                :related-only
                :else                                    :unmapped)}))

(defn- composed
  "The relation of the ends of a chain `r1` then `r2`, or nil when it says
   nothing: an equivalence keeps the other step's relation, two broader steps
   are broader, two narrower ones narrower. A step of no stated kind leaves
   the chain with none, unless the other is only related. Closeness does not
   add up."
  [r1 r2]
  (cond (some #{:related} [r1 r2])             nil
        (some #{:unspecified} [r1 r2])         :unspecified
        (= :exact r1)                          r2
        (= :exact r2)                          r1
        (and (= r1 r2) (#{:broad :narrow} r1)) r1))

(defn compose
  "The mappings `ms1` (A to a hub) then `ms2` (the hub to B) give from A to
   B, one row a pair and relation. Each is a computed mapping
   (`semapv:MappingChaining`), its confidence the product of theirs when both
   state one: a chain of equivalences drifts, so none is taken for sure
   until someone reviews it."
  [ms1 ms2]
  (let [ok    #(and (string? (:object %)) (:relation %) (not (:not? %)))
        by-s  (group-by :subject (filter ok ms2))]
    (->> (for [a (filter ok ms1), b (by-s (:object a))
               :let [r (composed (:relation a) (:relation b))]
               :when (and r (not= (:subject a) (:object b)))]
           (cond-> {:subject (:subject a) :relation r :object (:object b)
                    :justification "semapv:MappingChaining" :comment (str "by " (:object a))}
             (:subject-label a)                    (assoc :subject-label (:subject-label a))
             (:object-label b)                     (assoc :object-label (:object-label b))
             (and (:confidence a) (:confidence b)) (assoc :confidence (* (:confidence a) (:confidence b)))))
         (distinct-by (juxt :subject :relation :object))
         (map-indexed (fn [i m] (assoc m :row (inc i))))
         vec)))
