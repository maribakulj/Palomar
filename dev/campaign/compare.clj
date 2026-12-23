;; Before/after comparison of two campaign runs, on paired populations only
;; (review of 2026-12-20, decision 8).
;;
;;   clojure -M:sandbox:dev dev/campaign/compare.clj <before-dir> <after-dir> [<corpus> …]
;;
;; Each side is a directory run.clj, oracle.py and mutate.clj wrote. A value
;; is compared only where both sides measured the same thing with the same
;; instrument:
;;
;; - audit: the rows of one record (its source key, the occurrence of that key
;;   in its page) and one target present on both sides; the retention of each
;;   side is its present values over its checked ones plus its import losses,
;;   on those rows;
;; - oracle: one core value of one source record and one target, aligned on
;;   both sides (a value a side could not align is counted apart);
;; - mutations: one operator on one record and one target applied on both
;;   sides (the honest output faithful, the operator changing it).
;;
;; What exists on one side only is counted apart, never mixed into a score.
;; Writes an EDN map to <after-dir>/compare.edn and a Markdown summary to
;; stdout.

(require '[clojure.data.json :as json]
         '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[clojure.string :as str])

(defn- lines [f] (when (.exists (io/file f)) (with-open [r (io/reader f)] (doall (remove str/blank? (line-seq r))))))

(defn- edn-rows [f] (map #(edn/read-string {:readers {}} %) (lines f)))

(defn- keyed
  "Rows keyed by `(k row)` plus the occurrence of that key among the rows
   that share `(group row)`: a page may hold one key twice (the same 001 of
   two organisations)."
  [rows group k]
  (let [seen (atom {})]
    (into {} (for [r rows
                   :let [g (group r) kk (k r) i (get @seen [g kk] 0)]]
               (do (swap! seen assoc [g kk] (inc i))
                   [[g kk i] r])))))

(defn- pct [a b] (if (pos? b) (format "%.1f %%" (* 100.0 (/ a b))) "—"))

(defn- retention [rs]
  (let [s #(reduce + (keep % rs)) den (+ (s :checked) (s :ingest-lost))]
    (when (pos? den) (/ (s :present) (double den)))))

(defn- audit-cmp [before after]
  (let [kb (keyed (edn-rows before) (juxt :page :to) :key)
        ka (keyed (edn-rows after) (juxt :page :to) :key)
        both (filter #(contains? kb %) (keys ka))]
    (into (sorted-map)
          (for [[to ks] (group-by (fn [[[_ to]]] to) both)]
            (let [bs (map kb ks) as (map ka ks)]
              [to {:paired (count ks)
                   :before-only (count (filter (fn [[[_ t]]] (= t to)) (remove #(contains? ka %) (keys kb))))
                   :after-only (count (filter (fn [[[_ t]]] (= t to)) (remove #(contains? kb %) (keys ka))))
                   :verdicts-before (frequencies (map :verdict bs))
                   :verdicts-after (frequencies (map :verdict as))
                   :transitions (frequencies (filter (fn [[x y]] (not= x y)) (map vector (map :verdict bs) (map :verdict as))))
                   :retention-before (retention bs)
                   :retention-after (retention as)}])))))

(defn- oracle-rows [f]
  (keyed (map #(json/read-str % :key-fn keyword) (lines f)) (juxt :page :to :element) (juxt :key :occurrence :value)))

(defn- oracle-cmp [before after]
  (let [b (oracle-rows before) a (oracle-rows after)
        aligned? (fn [r] (and r (not (:unaligned r))))
        both (filter #(and (aligned? (b %)) (aligned? (a %))) (keys a))]
    (into (sorted-map)
          (for [[[to el] ks] (group-by (fn [[[_ to el]]] [to el]) both)]
            (let [n (count ks) c (fn [m k] (count (filter #(get (m %) k) ks)))]
              [[to el] {:paired n
                        :found-before (c b :found) :found-after (c a :found)
                        :in-role-before (c b :in_role) :in-role-after (c a :in_role)
                        :unpaired-before (count (filter (fn [[[_ t e]]] (= [t e] [to el])) (remove #(aligned? (a %)) (filter #(aligned? (b %)) (keys b)))))
                        :unpaired-after (count (filter (fn [[[_ t e]]] (= [t e] [to el])) (remove #(aligned? (b %)) (filter #(aligned? (a %)) (keys a)))))}])))))

(defn- mutation-cmp [before after]
  (let [ok  #(not= :skipped (:outcome %))
        idx (fn [f] (keyed (filter ok (edn-rows f)) (juxt :to :op) :key))
        b (idx before) a (idx after)
        both (filter #(contains? b %) (keys a))]
    (into (sorted-map)
          (for [[to ks] (group-by (fn [[[to]]] to) both)]
            [to {:paired (count ks)
                 :caught-before (count (filter #(= :caught (:outcome (b %))) ks))
                 :caught-after (count (filter #(= :caught (:outcome (a %))) ks))
                 :before-only (count (filter (fn [[[t]]] (= t to)) (remove #(contains? a %) (keys b))))
                 :after-only (count (filter (fn [[[t]]] (= t to)) (remove #(contains? b %) (keys a))))}]))))

(let [[bdir adir & cs] *command-line-args*
      cs  (or (seq cs)
              (sort (keep #(second (re-matches #"(.+)\.summary\.edn" (.getName %))) (.listFiles (io/file adir)))))
      res (into (sorted-map)
                (for [c cs]
                  [c {:audit     (audit-cmp (str bdir "/" c ".edn") (str adir "/" c ".edn"))
                      :oracle    (oracle-cmp (str bdir "/" c ".oracle-rows.jsonl") (str adir "/" c ".oracle-rows.jsonl"))
                      :mutations (mutation-cmp (str bdir "/" c ".mutation-rows.edn") (str adir "/" c ".mutation-rows.edn"))}]))]
  (spit (io/file adir "compare.edn") (pr-str res))
  (doseq [[c {:keys [audit oracle mutations]}] res]
    (println (str "\n## " c "\n"))
    (when (seq audit)
      (println "| target | paired | faithful before -> after | flagged before -> after | retention before -> after | one side only |")
      (println "|---|---:|---|---|---|---|")
      (doseq [[to m] audit]
        (println (format "| %s | %d | %d -> %d | %d -> %d | %s -> %s | %d / %d |" (name to) (:paired m)
                         (get-in m [:verdicts-before :faithful] 0) (get-in m [:verdicts-after :faithful] 0)
                         (get-in m [:verdicts-before :flagged] 0) (get-in m [:verdicts-after :flagged] 0)
                         (some->> (:retention-before m) (format "%.3f")) (some->> (:retention-after m) (format "%.3f"))
                         (:before-only m) (:after-only m)))))
    (when (seq oracle)
      (println "\n| oracle | paired | found before -> after | in role before -> after | aligned on one side only |")
      (println "|---|---:|---|---|---|")
      (doseq [[[to el] m] oracle]
        (println (format "| %s %s | %d | %s -> %s | %s -> %s | %d / %d |" to el (:paired m)
                         (pct (:found-before m) (:paired m)) (pct (:found-after m) (:paired m))
                         (if (= [to el] ["ntriples" "subject"]) "—" (pct (:in-role-before m) (:paired m)))
                         (if (= [to el] ["ntriples" "subject"]) "—" (pct (:in-role-after m) (:paired m)))
                         (:unpaired-before m) (:unpaired-after m)))))
    (when (seq mutations)
      (println "\n| mutations | paired | caught before -> after | one side only |")
      (println "|---|---:|---|---|")
      (doseq [[to m] mutations]
        (println (format "| %s | %d | %d -> %d | %d / %d |" (name to) (:paired m) (:caught-before m) (:caught-after m)
                         (:before-only m) (:after-only m)))))))
