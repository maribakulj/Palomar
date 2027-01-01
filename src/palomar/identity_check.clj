(ns palomar.identity-check
  "The identity conflicts an export finds itself, over the records it
   writes together (ADR 0061 §3).

   The export rule writes `owl:sameAs` (or Linked Art's `equivalent`) only
   for an identity claim in no conflict. A conflict
   diagnostic a record already carries (an older IR's) still counts, and the export checks the in-force `palomar:matchesAuthority`
   claims of the records it writes:

   - **one authority, two agents who cannot be one person**: two claims to
     one authority IRI whose local agents' life dates are incompatible
     (`agent-dates/compatibility`), or one agent's typed events cannot be
     the other's life (`agent-events/compatibility`, the events consistent
     with the agent's own dates): `:incompatible-dates`,
     `:incompatible-events`. The authority's dates, as the claim compared
     them, count as one more agent's;
   - **two agents kept apart, one authority**: two local agents a
     curator kept apart (a rejected `palomar:sameAgentAs`), each with an in-force claim to one
     authority IRI (`:rejected-same-agent`);
   - **one agent, two authorities**: one local agent with in-force claims
     to two authority IRIs (`:two-authorities`). Whether two authority
     records are one entity (ADR 0059) is the clustering's to say; the
     export does not read it.

   A local agent's dates are those its claim's provenance states
   (`?mention-dates`), and its events those its record's mentions give it
   (`mentions/mentions`, by its `:local` node). Each claim found is one
   `:reconcile/export-identity-conflict` diagnostic on its record. A
   streamed conversion exports one record at a time, so it checks within
   each record only."
  (:require [palomar.agent-dates :as dates]
            [palomar.agent-events :as events]
            [palomar.identity :as identity]
            [palomar.mentions :as mentions]
            [palomar.model :as model]))

(def code
  "The diagnostic of a conflict the export finds."
  :reconcile/export-identity-conflict)

(defn- profile [d] (if (string? d) (dates/parse-life-dates d) d))

(defn- claims
  "The in-force `matchesAuthority` claims of `records`, each with its
   record, local agent, authority IRI, and the dates its provenance states."
  [records]
  (for [r records
        :let [ents (into {} (map (juxt :id clojure.core/identity)) (:entities r))]
        a (:assertions r)
        :when (and (= identity/authority-match (:predicate a)) (model/in-force? a) (model/reference-value? (:value a)))
        :let [iri (:iri (ents (:value/target (:value a))))]
        :when iri]
    {:id    (model/assertion-id a) :record (:id r) :agent (:subject a) :iri iri
     :dates (profile (get-in a [:provenance :bindings '?mention-dates]))
     :authority-dates (profile (get-in a [:provenance :bindings '?authority-dates]))}))

(defn- kept-apart
  "`#{#{a b} ..}`: the pairs of local agents a curator rejected as one (a
   rejected `palomar:sameAgentAs`)."
  [records]
  (let [ids (into #{} (comp (mapcat :entities) (map :id)) records)]
    (set (for [r records
               a (:assertions r)
               :when (and (= identity/same-agent (:predicate a)) (model/rejected? a) (model/reference-value? (:value a)))
               :let [x (:subject a) y (:value/target (:value a))]
               :when (and (not= x y) (ids x) (ids y))]
           #{x y}))))

(defn- events-of
  "`{local-agent [typed event ..]}` of `record`'s mentions."
  [record]
  (reduce (fn [m {:keys [local events]}] (if (and local (seq events)) (update m local (fnil into []) events) m))
          {} (mentions/mentions record)))

(defn- incompatible
  "Why two lives `x` and `y` (`{:dates :events}`) cannot be one, or nil."
  [x y]
  (let [against (fn [i j] (let [es (events/consistent-events (:events i) (:dates i))]
                            (and (seq es) (dates/dated? (:dates j))
                                 (= :incompatible (:verdict (events/compatibility es (:dates j)))))))]
    (cond
      (and (dates/dated? (:dates x)) (dates/dated? (:dates y))
           (= :incompatible (:verdict (dates/compatibility (:dates x) (:dates y)))))
      :incompatible-dates
      (or (against x y) (against y x))
      :incompatible-events)))

;; ---------------------------------------------------------------------------
;; One authority's group, by bounds
;; ---------------------------------------------------------------------------

(defn- first-below
  "Over `xs` (numbers, nil for none), `(f s thr)`: the first index from `s`
   whose number is below `thr`, or nil. A sparse table of minima answers
   each call in O(log n), after O(n log n) to build it."
  [xs]
  (let [n   (count xs)
        tbl (loop [tbl [(double-array (map #(if % (double %) Double/POSITIVE_INFINITY) xs))] w 1]
              (if (> (* 2 w) n)
                tbl
                (let [^doubles p (peek tbl)
                      a          (double-array (inc (- n (* 2 w))))]
                  (dotimes [i (alength a)] (aset a i (Math/min (aget p i) (aget p (+ i w)))))
                  (recur (conj tbl a) (* 2 w)))))
        lo  (fn [l r] (let [j          (- 31 (Integer/numberOfLeadingZeros (int (inc (- r l)))))
                            ^doubles a (tbl j)]
                        (Math/min (aget a l) (aget a (inc (- r (bit-shift-left 1 j)))))))]
    (fn [s thr]
      (when (and thr (< s n) (< (lo s (dec n)) thr))
        (loop [l s r (dec n)]
          (if (= l r)
            l
            (let [m (quot (+ l r) 2)]
              (if (< (lo s m) thr) (recur l m) (recur (inc m) r)))))))))

(defn- same-authority
  "`[claim-id {:reason :with}]` for each claim of one authority's group `xs`
   (in order) whose agent cannot be another claim's (`incompatible`),
   `:with` the first such claim in the group's order; `life` gives a
   claim's `{:dates :events}`.

   Each way two lives fail `agent-dates/compatibility` is one year above
   another plus `tolerance`: a birth's start above a birth's end, a death's
   end or an activity's end; a death's start above a death's end; an
   activity's start above a death's end. Their events fail when a birth
   starts after `agent-events/birth-bound` of the other's. So the first
   claim in conflict with `x` is the first whose end falls below `x`'s
   start, or whose start rises above `x`'s end, minus or plus the
   tolerance: a few searches of the group's minima, O(k log k) for `k`
   claims where comparing every two is O(k²)."
  [xs life]
  (let [t    dates/tolerance
        v    (mapv (fn [c]
                     (let [{ds :dates es :events} (life c)
                           year                   (fn [r k] (get-in ds [r k]))]
                       {:id (:id c) :key [(:record c) (:agent c)]
                        :bf (year :birth :from) :bt (year :birth :to) :df (year :death :from) :dt (year :death :to)
                        :af (year :active :from) :at (year :active :to)
                        :bound (events/birth-bound (events/consistent-events es ds))}))
                   xs)
        low  (fn [k] (first-below (map k v)))
        high (fn [k] (first-below (map #(some-> (k %) -) v)))
        [bt dt at bound] (map low [:bt :dt :at :bound])
        [bf df af]       (map high [:bf :df :af])
        least    (fn [& ns] (some->> (keep identity ns) seq (apply min)))
        most     (fn [& ns] (some->> (keep identity ns) seq (apply max)))
        above    (fn [n] (some-> n (+ t) -))]
    (keep (fn [x]
            (let [other (fn [[f thr]]
                          (loop [s 0]
                            (when-let [i (f s thr)]
                              (if (= (:key x) (:key (v i))) (recur (inc i)) i))))
                  d     (apply least (map other [[bt (some-> (:bf x) (- t))]
                                                 [dt (some-> (most (:df x) (:bf x) (:af x)) (- t))]
                                                 [at (some-> (:bf x) (- t))]
                                                 [bf (above (least (:bt x) (:dt x) (:at x)))]
                                                 [df (above (:dt x))]
                                                 [af (above (:dt x))]]))
                  e     (apply least (map other [[bf (some-> (:bound x) -)]
                                                 [bound (:bf x)]]))
                  i     (least d e)]
              (when i
                [(:id x) {:reason (if (= i d) :incompatible-dates :incompatible-events) :with (:id (v i))}])))
          v)))

(defn conflicts
  "`{claim-id {:reason :with}}`: the in-force identity claims of `records`
   in conflict (see the ns doc), `:with` the other claim's id or the
   authority's IRI."
  [records]
  (let [cs     (vec (claims records))
        by-id  (into {} (map (juxt :id clojure.core/identity)) records)
        evs    (memoize (fn [rid] (events-of (by-id rid))))
        life   (fn [c] {:dates (:dates c) :events (get (evs (:record c)) (:agent c))})
        same   (mapcat (fn [[_ xs]] (same-authority xs life)) (group-by :iri cs))
        auth   (for [c cs
                     :let [why (incompatible (life c) {:dates (:authority-dates c)})]
                     :when why]
                 [(:id c) {:reason why :with (:iri c)}])
        ;; two local agents a curator keeps apart (a rejected
        ;; `sameAgentAs`), each with an in-force claim to
        ;; one authority: both claims are in conflict
        apart  (kept-apart records)
        ;; each agent's partners kept apart from it; in a group, the first
        ;; claim of a partner is the first claim `x` is in conflict with
        partner (reduce (fn [m ab] (let [[a b] (seq ab)] (-> m (update a (fnil conj []) b) (update b (fnil conj []) a))))
                        {} apart)
        kept   (for [[_ xs] (group-by :iri cs)
                     :let [pos (reduce-kv (fn [m i c] (if (contains? m (:agent c)) m (assoc m (:agent c) i))) {} xs)]
                     x xs
                     :let [i (some->> (partner (:agent x)) (keep pos) seq (apply min))]
                     :when i
                     :let [y (xs i)]]
                 [(:id x) {:reason :rejected-same-agent :with (:id y)}])
        two    (for [[_ xs] (group-by (juxt :record :agent) cs)
                     :when (< 1 (count (distinct (map :iri xs))))
                     x xs]
                 [(:id x) {:reason :two-authorities :with (first (remove #{(:iri x)} (sort (distinct (map :iri xs)))))}])]
    (reduce (fn [m [id v]] (if (contains? m id) m (assoc m id v))) {} (concat kept same auth two))))

(defn with-conflicts
  "`records` with a `code` diagnostic for each claim of theirs in conflict
   (`conflicts`), and those diagnostics: `{:records :diagnostics}`. A
   record with none is returned as it is."
  [records]
  (let [found (conflicts records)]
    (if (empty? found)
      {:records records :diagnostics []}
      (let [ds (for [r records a (:assertions r)
                     :let [id (model/assertion-id a) c (found id)]
                     :when (and c (identity/relation? (:predicate a)))]
                 [(:id r) (model/diagnostic
                           {:severity :warning :code code :subject (:subject a)
                            :message  (str "accepted identity claims that cannot all hold ("
                                           (name (:reason c)) "): written as palomar:matchesAuthority, not owl:sameAs")
                            :detail   {:reason (:reason c) :claims [id] :with (:with c)}})])
            by (group-by first ds)]
        {:records     (mapv (fn [r] (if-let [xs (by (:id r))] (update r :diagnostics (fnil into []) (map second xs)) r)) records)
         :diagnostics (mapv second ds)}))))
