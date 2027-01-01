(ns palomar.agent-cluster-test
  "Constrained, revisable clustering of agents into persons (ADR 0057):
   the constraints, the chain case, ties, the policy (only accepted links and
   outright proposals join; a curator's acceptance is a hard must-link),
   revision through curation in the IR, conflicts recorded in the IR, batches
   kept apart, and the identity relation each output writes."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.agent-cluster :as ac]
            [palomar.agent-dates :as dates]
            [palomar.model :as model]
            [palomar.identity-claims :as idc]))

(def ^:private d dates/parse-life-dates)

(defn- members-of [result]
  (set (map :members (:clusters result))))

;; ---------------------------------------------------------------------------
;; The clustering, on plain data
;; ---------------------------------------------------------------------------

(deftest a-chain-goes-with-its-stronger-side
  (let [input {:items {:a {} :b {} :c {}}
               :links [{:a :a :b :b :basis :propose :weight 10.0}
                       {:a :b :b :c :basis :propose :weight 6.0}]
               :cannot-link [{:a :a :b :c :reason :incompatible-dates}]}
        res   (ac/cluster input)]
    (testing "the constrained clustering keeps A and C apart; B goes with A, the stronger link"
      (is (= #{#{:a :b} #{:c}} (members-of res)))
      (is (= [{:link {:a :b :b :c :basis :propose :weight 6.0}
               :violation {:a :a :b :c :reason :incompatible-dates}
               :tie? false}]
             (:refused res)) "and the decision is reported, as no tie"))
    (testing "with the weights the other way round, B goes with C"
      (let [res (ac/cluster (assoc input :links [{:a :a :b :b :basis :propose :weight 6.0}
                                                 {:a :b :b :c :basis :propose :weight 10.0}]))]
        (is (= #{#{:a} #{:b :c}} (members-of res)))
        (is (= [false] (map :tie? (:refused res))))))
    (testing "an accepted link outweighs any proposal"
      (let [res (ac/cluster (assoc input :links [{:a :a :b :b :basis :propose :weight 10.0}
                                                 {:a :b :b :c :basis :accepted}]))]
        (is (= #{#{:a} #{:b :c}} (members-of res)))
        (is (empty? (:conflicts res)))))))

(deftest a-tie-is-won-by-the-lower-id-and-reported
  (let [input {:items {:a {} :b {} :c {}}
               :links [{:a :c :b :b :basis :propose :weight 8.0}
                       {:a :a :b :b :basis :propose :weight 8.0}]
               :cannot-link [{:a :a :b :c :reason :incompatible-dates}]}
        res   (ac/cluster input)]
    (is (= #{#{:a :b} #{:c}} (members-of res)) "equal weights: the link with the lower ids goes first")
    (is (= [true] (map :tie? (:refused res))) "the refused link says it lost a tie")
    (is (= [true] (map :tie? (filter #(= :a (:a %)) (:joined res)))) "the joined link says it won one")))

(deftest a-constraint-that-appears-only-after-two-merges
  (testing "A~B, C~D, then B~C: A and D meet only through two merged clusters; B~C is refused"
    (let [res (ac/cluster {:items {:a {} :b {} :c {} :d {}}
                           :links [{:a :a :b :b :basis :propose :weight 10.0}
                                   {:a :c :b :d :basis :propose :weight 9.0}
                                   {:a :b :b :c :basis :propose :weight 8.0}]
                           :cannot-link [{:a :a :b :d :reason :given}]})]
      (is (= #{#{:a :b} #{:c :d}} (members-of res)))
      (is (= [[{:a :b :b :c :basis :propose :weight 8.0} {:a :a :b :d :reason :given}]]
             (map (juxt :link :violation) (:refused res)))))))

(deftest only-accepted-links-and-outright-proposals-join
  (let [res (ac/cluster {:items {:m1 {} :m2 {} :x {:authority? true}}
                         :links [{:a :m1 :b :x :basis :propose :weight 9.0}
                                 {:a :m2 :b :x :basis :review :weight 12.0}]})]
    (is (= #{#{:m1 :x} #{:m2}} (members-of res)))
    (is (= [{:a :m2 :b :x :basis :review :weight 12.0}] (:candidates res))
        "a review link is a candidate merge for a curator, never applied, however strong")
    (is (= :x (get-in res [:cluster-of :m1])) "a cluster with an authority is keyed by it")))

(deftest two-authorities-are-never-one-person
  (testing "a mention accepted for X and proposed for Y stays with X"
    (let [res (ac/cluster {:items {:m {} :x {:authority? true} :y {:authority? true}}
                           :links [{:a :m :b :y :basis :propose :weight 30.0}
                                   {:a :m :b :x :basis :accepted}]})]
      (is (= #{#{:m :x} #{:y}} (members-of res)))
      (is (= [:distinct-authorities] (map (comp :reason :violation) (:refused res))))))
  (testing "two accepted links to two authorities: neither wins, both are held back and reported as one conflict"
    (let [res (ac/cluster {:items {:m {} :x {:authority? true} :y {:authority? true}}
                           :links [{:a :m :b :x :basis :accepted} {:a :m :b :y :basis :accepted}]})]
      (is (= #{#{:m} #{:x} #{:y}} (members-of res)))
      (is (= [{:links [{:a :m :b :x :basis :accepted} {:a :m :b :y :basis :accepted}]
               :violations [{:a :x :b :y :reason :distinct-authorities}]}]
             (:conflicts res))))))

(deftest dates-are-a-cannot-link
  (testing "père and fils both compatible with an undated authority: the stronger mention keeps it"
    (let [input {:items {:pere {:dates (d "1802-1870")} :fils {:dates (d "1824-1895")} :x {:authority? true}}
                 :links [{:a :fils :b :x :basis :propose :weight 7.0}
                         {:a :pere :b :x :basis :propose :weight 9.0}]}
          res   (ac/cluster input)]
      (is (= #{#{:pere :x} #{:fils}} (members-of res)))
      (is (= [{:a :fils :b :pere :reason :incompatible-dates}] (map :violation (:refused res))))))
  (testing "missing dates are no constraint"
    (is (= #{#{:m1 :m2 :x}}
           (members-of (ac/cluster {:items {:m1 {:dates (d "1802-1870")} :m2 {} :x {:authority? true}}
                                    :links [{:a :m1 :b :x :basis :propose :weight 9.0}
                                            {:a :m2 :b :x :basis :propose :weight 7.0}]}))))))

(defn- random-input
  "A small random graph from `seed`: 7 items (2 of them authorities, some
   dated, some stating an ISNI), random links of every basis, random
   cannot-links."
  [seed]
  (let [rnd   (java.util.Random. seed)
        n     7
        ids   (mapv #(keyword (str "i" %)) (range n))
        dts   [nil (d "1802-1870") (d "1824-1895") nil (d "1700-1750")]
        isnis [nil "0000000121012885" "0000000121012885" "0000000444583295"]
        items (into {} (for [[i id] (map-indexed vector ids)
                             :let [dt (nth dts (.nextInt rnd (count dts)))
                                   isni (nth isnis (.nextInt rnd (count isnis)))]]
                         [id (cond-> {}
                               (< i 2)            (assoc :authority? true)
                               (and (< i 2) isni) (assoc :isni isni)
                               dt                 (assoc :dates dt))]))
        pick  #(ids (.nextInt rnd n))]
    {:items       items
     :links       (vec (for [_ (range 12)
                             :let [a (pick) b (pick)]
                             :when (not= a b)]
                         {:a a :b b :basis ([:accepted :propose :propose :review] (.nextInt rnd 4))
                          :weight (double (.nextInt rnd 20))}))
     :cannot-link (vec (for [_ (range 3) :let [a (pick) b (pick)] :when (not= a b)] {:a a :b b :reason :given}))}))

(defn- oracle-violations
  "An independent oracle: the pairs of `cluster-of` in one cluster that the
   input forbids — a given pair, two authorities, or two dates that
   `agent-dates/compatibility` calls incompatible — computed here, not by the
   clustering's own check."
  [{:keys [items cannot-link]} cluster-of]
  (let [given (set (map (juxt :a :b) cannot-link))]
    (for [[x kx] cluster-of [y ky] cluster-of
          :when (and (= kx ky) (neg? (compare (str x) (str y))))
          :let [ix (get items x) iy (get items y)]
          :when (or (given [x y]) (given [y x])
                    ;; two authorities, unless both state one ISNI
                    (and (:authority? ix) (:authority? iy)
                         (not (and (:isni ix) (= (:isni ix) (:isni iy)))))
                    (and (:dates ix) (:dates iy)
                         (= :incompatible (:verdict (dates/compatibility (:dates ix) (:dates iy))))))]
      [x y])))

(deftest two-cannot-linked-items-are-never-in-one-cluster
  (doseq [seed (range 300)
          :let [input (random-input seed)
                res   (ac/cluster input)]]
    (is (empty? (oracle-violations input (:cluster-of res))) (str "seed " seed))
    (testing "every item is in exactly one cluster"
      (is (= (count (:cluster-of res)) (reduce + (map (comp count :members) (:clusters res))))))
    (testing "the result does not depend on the order the links come in"
      (is (= (:cluster-of res) (:cluster-of (ac/cluster (update input :links reverse)))) (str "seed " seed))))
  (testing "some graphs join the two authorities, by the ISNI they both state"
    (is (pos? (count (filter #(let [c (:cluster-of (ac/cluster (random-input %)))] (= (c :i0) (c :i1))) (range 300)))))))

;; ---------------------------------------------------------------------------
;; In the IR
;; ---------------------------------------------------------------------------

(def ^:private dumas-iri "http://example.org/authority/dumas")

(defn- named [rid nm]
  (model/record {:id rid :kind :doc
                 :assertions [(model/assertion {:subject rid :predicate :canon/agent :value nm})]}))

(defn- prop
  "An outright (or `decision`) proposal of the mention named `nm` in record
   `rid`, dated `dt` (or not), for the Dumas authority (undated, or dated
   `auth-dt`), of weight `w`."
  ([rid nm dt w] (prop rid nm dt w :propose))
  ([rid nm dt w decision] (prop rid nm dt w decision nil))
  ([rid nm dt w decision auth-dt]
   (let [m (cond-> {:name nm :record rid} dt (assoc :dates (d dt)))]
     {:name nm :authority-id dumas-iri :authority-label "Dumas, Alexandre" :certifiable? true :status :proposed
      :score 0.97 :match-weight w :decision decision :mention m
      :evidence (cond-> {:name-score 1.0 :comparison {:name :exact :form :heading :dates :unknown}}
                  dt (assoc :dates (cond-> {:verdict :unknown :mention (d dt)} auth-dt (assoc :candidate (d auth-dt)))))})))
