(ns palomar.identity-check-group-test
  "Many local agents claimed for one authority: the export's identity check
   finds the same conflicts as comparing every two of them, in a time that
   grows with the group, not with its square."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.agent-dates :as dates]
            [palomar.curate :as curate]
            [palomar.identity :as identity]
            [palomar.identity-check :as ic]
            [palomar.model :as model]
            [palomar.reconcile :as rec]))

;; ---------------------------------------------------------------------------
;; The reference: every two claims of a group compared
;; ---------------------------------------------------------------------------

(defn- pairwise
  "The conflicts within one authority's group `xs`, every two claims
   compared, the first conflicting claim in the group's order kept."
  [xs life]
  (reduce (fn [m [id v]] (if (contains? m id) m (assoc m id v)))
          {}
          (for [x xs y xs
                :when (not= [(:record x) (:agent x)] [(:record y) (:agent y)])
                :let [why (#'ic/incompatible (life x) (life y))]
                :when why]
            [(:id x) {:reason why :with (:id y)}])))

(defn- bounded [xs life]
  (reduce (fn [m [id v]] (if (contains? m id) m (assoc m id v))) {} (#'ic/same-authority xs life)))

;; ---------------------------------------------------------------------------
;; Generated groups
;; ---------------------------------------------------------------------------

(defn- span [^java.util.Random rnd]
  (let [y (fn [] (when (pos? (.nextInt rnd 6)) (+ 1790 (.nextInt rnd 40))))
        a (y) b (y)]
    (when (pos? (.nextInt rnd 3))
      (cond (and a b) {:from (min a b) :to (max a b)}
            :else     {:from a :to b}))))

(defn- profile [^java.util.Random rnd]
  (let [p (into {} (keep (fn [r] (when-let [s (span rnd)] [r s]))) [:birth :death :active])]
    (when (seq p) p)))

(defn- event [^java.util.Random rnd]
  {:kind   (if (pos? (.nextInt rnd 4)) :creation :publication)
   :date   (span rnd)
   :group? (zero? (.nextInt rnd 8))})

(defn- group
  "`n` claims to one authority, with dates and events drawn by `seed`; some
   claims share a local agent, some an id."
  [seed n]
  (let [rnd (java.util.Random. seed)
        xs  (vec (for [i (range n)]
                   (let [k (.nextInt rnd (max 1 (- n 2)))]
                     {:id     (keyword "asr" (str "h" (if (zero? (.nextInt rnd 10)) (.nextInt rnd n) i)))
                      :record (keyword "doc" (str "r" k))
                      :agent  (keyword "ent" (str "a" k))
                      :life   {:dates  (profile rnd)
                               :events (vec (repeatedly (.nextInt rnd 3) #(event rnd)))}})))]
    xs))

(deftest the-bounds-find-what-comparing-every-two-finds
  (doseq [seed (range 400)
          :let [n  (+ 1 (mod seed 23))
                xs (group (+ 20261214 seed) n)]]
    (is (= (pairwise xs :life) (bounded xs :life)) (str "seed " seed ", " n " claims"))))

;; ---------------------------------------------------------------------------
;; One authority, thousands of agents
;; ---------------------------------------------------------------------------

(def ^:private curator {:by "curator@example.org"})

(defn- one-authority
  "`n` records, each naming one agent accepted by a curator for one ISNI;
   one agent in a hundred has dates no other can share."
  [n]
  (let [rid   #(keyword "doc" (str "r" %))
        nm    #(str "Hugo" % ", Victor")
        life  #(if (zero? (mod % 100)) "1600-1650" "1802-1885")
        recs  (mapv #(model/record {:id (rid %) :kind :doc
                                    :assertions [(model/assertion {:subject (rid %) :predicate :canon/agent :value (nm %)})]})
                    (range n))
        props (mapv (fn [i]
                      {:name (nm i) :authority-id "https://isni.org/isni/0000000121200982" :authority-label "Hugo, Victor"
                       :certifiable? true :status :proposed :score 0.97 :match-weight 9.0 :decision :propose
                       :mention {:name (nm i) :record (rid i) :dates (dates/parse-life-dates (life i))}
                       :evidence {:name-score 1.0 :dates {:verdict :unknown :mention (dates/parse-life-dates (life i))}}})
                    (range n))]
    (mapv (fn [r] (reduce (fn [r a] (if (and (identity/relation? (:predicate a)) (model/pending? a))
                                      (:record (curate/decide-one r a :accept "a curator's decision" curator))
                                      r))
                          r (:assertions r)))
          (rec/align-agents recs props))))

(defn- ms [f]
  (let [t0 (System/nanoTime)] (f) (/ (- (System/nanoTime) t0) 1e6)))

(deftest one-authority-claimed-for-thousands-of-agents
  (let [small (one-authority 300)
        large (one-authority 8000)
        mid   (one-authority 2000)
        found (ic/conflicts small)]
    (testing "every agent is in conflict, with the first agent whose dates it cannot share"
      (is (= 300 (count found)))
      (is (= #{:incompatible-dates} (set (map :reason (vals found)))))
      (let [claim (fn [r] (some #(when (and (= identity/authority-match (:predicate %)) (model/in-force? %))
                                   (model/assertion-id %))
                                (:assertions r)))]
        (is (= (claim (small 1)) (:with (found (claim (small 0))))))
        (is (= (claim (small 0)) (:with (found (claim (small 1))))))
        (is (= (claim (small 0)) (:with (found (claim (small 250))))))))
    ;; warm the JIT on both sizes, then measure. The cap leaves room for a
    ;; slower machine or an instrumented run (coverage); the ratio is what
    ;; tells bounds from pairs, whatever the machine.
    (ic/conflicts mid) (ic/conflicts large)
    (let [t-mid   (ms #(ic/conflicts mid))
          t-large (ms #(ic/conflicts large))]
      (testing "8 000 agents on one authority in seconds (about 90 s when every two are compared)"
        (is (< t-large 30000.0) (str "8 000 agents took " (long t-large) " ms")))
      (testing "four times the agents, well under sixteen times the time"
        (is (< t-large (* 8 (max t-mid 50.0)))
            (str "2 000: " (long t-mid) " ms, 8 000: " (long t-large) " ms"))))))
