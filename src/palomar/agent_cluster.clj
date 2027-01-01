(ns palomar.agent-cluster
  "Constrained, revisable clustering of agents into persons (ADR 0057).

   **What it replaces.** Before it, Palomar grouped agents across records
   in one way only: through an authority. `reconcile-agents` groups identified
   agents by their authority IRI, a former step gave every record whose
   accepted link names an authority that authority's node, and the eval's
   `:top-1` rules group mentions by their top proposal. Each is a closure
   through the authority with no check: two mentions linked to one authority
   are one person, whatever else is known of them. And the alignments were
   first `skos:exactMatch`, which SKOS makes transitive (SKOS
   Reference S45; symmetric, S44; a sub-property of `closeMatch`, S42), so a
   consumer closing them got the same closure. They are now Palomar's own
   relations (`palomar.identity`, ADR 0061), declared nothing a reasoner
   closes; the guarantees below are kept by this code. A chain A~X, X~C where A and C cannot be one person
   (their dates) ends with A and C merged.

   **Inputs** (`cluster`), plain data:
   - `:items`, `{id {:authority? bool :dates profile :events [..]}}`: the agents
     (mentions) and the authorities;
   - `:links`, `[{:a :b :basis :weight}]`: the pairwise decisions. `:basis`
     is `:accepted` (a curator accepted the alignment, or the membership),
     `:stated` (the record states the authority's number, ADR 0210),
     `:propose` (the matcher proposed it outright, `:decision :propose`)
     or `:review` (for review, a close match, a name-only proposal);
     `:weight` is the match weight of a proposal;
   - `:cannot-link`, `[{:a :b :reason}]`: pairs that are never one person.
     Besides those given (an M3 date rejection, a rejected alignment), two
     are derived, item by item, when two clusters would merge:
     `:distinct-authorities` (two different authority records, unless
     their records state one entity: ADR 0059) and
     `:incompatible-dates` (both dated, `agent-dates/compatibility`
     `:incompatible`), and `:incompatible-events` (an item's typed
     events, `palomar.agent-events`, that the other's life dates cannot
     hold — a creation it carried out before their birth or after their
     death), and `:distinct-authority-numbers` (one source gives the two
     items, by their `:numbers`, two different numbers, ADR 0210). Two items' events alone are no constraint: no life is known.
     A mention accepted for one authority therefore never
     joins another's: the two authorities cannot be one cluster.
   Two mentions in one record are two local agents (ADR 0063): a
   local agent is minted per occurrence. They are joined only by an
   accepted `palomar:sameAgentAs`, or through the person they are each
   linked to; a rejected one is a cannot-link (`:rejected-same-agent`).
   Different roles alone are **not** a cannot-link: a person may be a
   record's author and its illustrator.

   **Policy.** A curator's decision outranks the machine: `:accepted` links
   are hard must-links. Besides them, only `:propose` links join (`:join`,
   the default); a `:review` link is listed under `:candidates`, a merge for
   a curator to decide, never applied.

   **Algorithm**, in two phases.
   1. *Must-links.* The accepted links are closed into components. A
      component holding two cannot-linked items is a **conflict**: the
      curator's decisions contradict each other or a hard constraint, and
      the clustering does not choose between them — none of the component's
      accepted links is applied, all are reported under `:conflicts` with
      the pairs and reasons, and its items enter phase 2 apart. Every other
      component is merged.
   2. *Greedy constrained agglomeration* of the other joining links, in
      decreasing strength (a proposal's weight), each merging the two
      clusters it joins (union-find) unless some member of one cannot be
      linked with some member of the other: the link is then refused and
      reported, with the pair and the reason. So in a chain A~B~C with
      A ⊥ C, B goes with the side whose link is stronger. **On a tie the
      lower ids win, and it is reported**: a refused link carries `:tie?
      true` when a link of the same strength was joined before it touching
      the conflicting pair or the refused link's ends, and that joined link
      carries `:tie? true` too.
   No cluster ever holds two cannot-linked items, and the result does not
   depend on the order the links come in.

   It reads and writes no record: `palomar.reconciliation/clusters` gives it
   a batch's mentions and shows the result (ADR 0209).

   Constraints are enforced **within a batch only**: there is no store
   across batches (ADR 0018 §5)."
  (:require [palomar.agent-dates :as dates]
            [palomar.agent-equivalence :as eq]
            [palomar.agent-events :as events]))


;; ---------------------------------------------------------------------------
;; The clustering, on plain data
;; ---------------------------------------------------------------------------

(def default-join
  "The link bases that may join clusters: a curator's acceptance (a hard
   must-link), a number the record states (ADR 0210), an equivalence the
   authority records state (ADR 0059) and an outright proposal. A link for
   review never does."
  #{:accepted :stated :equivalence :propose})

(def ^:private basis-rank {:accepted 0 :stated 1 :equivalence 2 :propose 3 :review 4})

(defn- link-order
  "Accepted first, then stated numbers, then stated equivalences, then by decreasing weight (none
   last), ties by the ids."
  [l]
  [(basis-rank (:basis l) 5) (- (or (:weight l) ##-Inf)) (str (:a l)) (str (:b l))])

(defn- strength [l] (vec (take 2 (link-order l))))

(defn- constraint-index
  "The given cannot-links as `{#{a b} reason}`."
  [cannot-link]
  (into {} (for [{:keys [a b reason]} cannot-link :when (not= a b)] [#{a b} (or reason :given)])))

(defn- events-against?
  "Whether item `i`'s typed events, those consistent with its own dates,
   cannot be the life of item `j` (its dates)."
  [i j]
  (let [es (events/consistent-events (:events i) (:dates i))]
    (boolean (and (seq es) (:dates j)
                  (= :incompatible (:verdict (events/compatibility es (:dates j))))))))

(defn- one-entity?
  "Whether items `ix` and `iy` are records their statements make one entity
   (`with-equivalences`)."
  [ix iy]
  (let [e (::entity ix)] (and (some? e) (= e (::entity iy)))))

(defn cannot-link-reason
  "The reason `x` and `y` cannot be one person, or nil: a given constraint
   (`index`, `constraint-index`), two different authorities — unless the
   records state they are one entity (ADR 0059) —, two different numbers
   of one source (the same exception), dates that
   cannot be one person's, or one's typed events the other's dates cannot
   hold."
  [items index x y]
  (when (not= x y)
    (let [ix (items x) iy (items y)]
      (or (index #{x y})
          (when (and (:authority? ix) (:authority? iy) (not (one-entity? ix iy))) :distinct-authorities)
          (when (and (seq (:different (eq/compare-numbers (:numbers ix) (:numbers iy)))) (not (one-entity? ix iy)))
            :distinct-authority-numbers)
          (when (and (:dates ix) (:dates iy)
                     (= :incompatible (:verdict (dates/compatibility (:dates ix) (:dates iy)))))
            :incompatible-dates)
          (when (or (events-against? ix iy) (events-against? iy ix))
            :incompatible-events)))))

(defn- first-violation
  "The first `{:a :b :reason}` across clusters `xs` and `ys`, or nil."
  [items index xs ys]
  (first (for [x (sort-by str xs) y (sort-by str ys)
               :let [r (cannot-link-reason items index x y)]
               :when r]
           {:a x :b y :reason r})))

(defn- inner-violations
  "Every cannot-linked pair among `ms`."
  [items index ms]
  (let [v (vec (sort-by str ms))]
    (vec (for [i (range (count v)) j (range (inc i) (count v))
               :let [r (cannot-link-reason items index (v i) (v j))]
               :when r]
           {:a (v i) :b (v j) :reason r}))))

(defn- with-equivalences
  "`items` with each authority the records state one entity with another
   marked so (`::entity`), and the equivalences (`eq/equivalences`) —
   only when `join` lets equivalences join: otherwise none is read, and
   two authorities are always two."
  [items join]
  (if (join :equivalence)
    (let [e (eq/equivalences items)]
      [(reduce-kv (fn [m id k] (assoc-in m [id ::entity] k)) items (:entity e)) e])
    [items {:links [] :conflicts [] :warnings []}]))

(defn- cluster-key
  "A cluster's key: its first authority when it holds one (several only
   when the records state they are one entity), else its first member."
  [items members]
  (or (first (sort-by str (filter (comp :authority? items) members)))
      (first (sort-by str members))))

(defn- components
  "The connected components of `links` over `ids`: `[[members links] ..]`,
   no constraint read."
  [ids links]
  (let [find   (fn [p x] (loop [x x] (let [y (p x)] (if (= x y) x (recur y)))))
        parent (reduce (fn [p {:keys [a b]}]
                         (let [ra (find p a) rb (find p b)]
                           (if (= ra rb) p (assoc p ra rb))))
                       (zipmap ids ids) links)
        root   (partial find parent)]
    (for [[r ms] (sort-by (comp str key) (group-by root ids))]
      [(set ms) (vec (sort-by link-order (filter #(= r (root (:a %))) links)))])))

(defn cluster
  "Cluster `:items` by `:links` under `:cannot-link` (see the ns doc). `:join`
   (default `default-join`) is the set of link bases that may join. Returns

     {:clusters   [{:key :members #{..} :authority id-or-nil}]  ; by key
      :cluster-of {item key}
      :joined     [link ..]   ; the links applied, in order (`:tie? true` when won on a tie)
      :refused    [{:link :violation {:a :b :reason} :tie?} ..]
      :conflicts  [{:links [accepted ..] :violations [{:a :b :reason} ..]} ..]
      :event-conflicts [{:links :violations} ..] ; accepted links kept despite an events constraint
      :candidates [links that may not join] ; for a curator, never applied
      :equivalence-conflicts [{:reason :members ..} ..]  ; refused, `eq/equivalences`
      :equivalence-warnings  [{:kind :members ..} ..]}   ; reported, not refused

   Every item of `:items` or of a link is in exactly one cluster.

   **Stated equivalences** (ADR 0059): an authority item may carry
   what its record states of its entity — `:iri`, `:isni`, `:same-as`
   (`palomar.agent-equivalence`). Two authorities the records state one
   entity are not cannot-linked as two authorities, and a link `{:basis
   :equivalence :evidence}` joins them (after the accepted links, before
   the proposals; other constraints still hold). A cluster that holds such
   a link names it under `:equivalence`. The equivalence links are tried in
   id order, so when dates refuse one, the records of lower ids stay
   together; an equivalence link is never part of a tie, and one refused by
   life dates or events is listed under `:equivalence-warnings`
   (`:dates-refuse-equivalence`): the records contradict each other. A
   component `eq/equivalences` refuses is used for nothing and listed under
   `:equivalence-conflicts`; its other findings are `:equivalence-warnings`.
   None of this is read unless `join` holds `:equivalence`."
  [{:keys [items links cannot-link join] :or {join default-join}}]
  (let [ids      (distinct (concat (keys items) (mapcat (juxt :a :b) links)))
        [items equiv] (with-equivalences (merge (zipmap ids (repeat {})) items) join)
        index    (constraint-index cannot-link)
        must     (filter #(and (= :accepted (:basis %)) (join :accepted)) links)
        soft     (sort-by link-order (filter #(and (not= :accepted (:basis %)) (join (:basis %)))
                                             (concat links (:links equiv))))
        comps    (for [[ms ls] (components ids must)
                       :let [vs (inner-violations items index ms)]
                       :when (seq vs)]
                   [ls (group-by #(= :incompatible-events (:reason %)) vs)])
        ;; an events constraint never overrides a curator:
        ;; the accepted links are applied, the constraint reported
        conflict (vec (for [[ls by] comps :when (seq (by false))] {:links ls :violations (by false)}))
        ev-confl (vec (for [[ls by] comps :when (and (empty? (by false)) (seq (by true)))]
                        {:links ls :violations (by true)}))
        held     (set (mapcat :links conflict))
        merge-in (fn [{:keys [root members] :as st} ra rb]
                   (let [[keep gone] (sort-by str [ra rb])
                         moved (members gone)]
                     (assoc st
                            :root (reduce #(assoc %1 %2 keep) root moved)
                            :members (-> members (update keep into moved) (dissoc gone)))))
        init     {:root (zipmap ids ids) :members (into {} (for [i ids] [i #{i}])) :joined [] :refused [] :tied #{}}
        phase-1  (reduce (fn [st l]
                           (let [ra ((:root st) (:a l)) rb ((:root st) (:b l))]
                             (update (if (= ra rb) st (merge-in st ra rb)) :joined conj l)))
                         init (sort-by link-order (remove held must)))
        n-must   (count (:joined phase-1))
        step     (fn [{:keys [root members joined] :as st} l]
                   (let [ra (root (:a l)) rb (root (:b l))]
                     (if (= ra rb)
                       (update st :joined conj l)
                       (if-let [v (first-violation items index (members ra) (members rb))]
                         (let [ends  (set [(:a v) (:b v) (:a l) (:b l)])
                               ;; an equivalence is no matter of strength: never a tie
                               rival (when-not (= :equivalence (:basis l))
                                       (first (for [[i j] (map-indexed vector joined)
                                                    :when (and (<= n-must i) (not= :equivalence (:basis j))
                                                               (= (strength j) (strength l))
                                                               (or (ends (:a j)) (ends (:b j))))]
                                                i)))]
                           (cond-> (update st :refused conj {:link l :violation v :tie? (some? rival)})
                             rival (update :tied conj rival)))
                         (update (merge-in st ra rb) :joined conj l)))))
        {:keys [members joined refused tied]} (reduce step phase-1 soft)
        eq-links (filter #(= :equivalence (:basis %)) joined)
        clusters (sort-by (comp str :key)
                          (for [ms (vals members)
                                :let [k  (cluster-key items ms)
                                      es (vec (filter #(ms (:a %)) eq-links))]]
                            (cond-> {:key k :members ms :authority (when (:authority? (items k)) k)}
                              (seq es) (assoc :equivalence es))))]
    {:clusters   (vec clusters)
     :cluster-of (into {} (for [{:keys [key members]} clusters, m members] [m key]))
     :joined     (vec (map-indexed (fn [i l] (if (contains? tied i) (assoc l :tie? true) l)) joined))
     :refused    refused
     :conflicts  conflict
     :event-conflicts ev-confl
     :candidates (vec (sort-by link-order (remove #(join (:basis %)) links)))
     :equivalence-conflicts (:conflicts equiv)
     :equivalence-warnings  (into (vec (:warnings equiv))
                                  (for [{:keys [link violation]} refused
                                        :when (and (= :equivalence (:basis link))
                                                   (#{:incompatible-dates :incompatible-events} (:reason violation)))]
                                    {:kind :dates-refuse-equivalence :members [(:a link) (:b link)] :violation violation}))}))
