(ns measure
  "The measures of docs/eval/iconography.md, each printed as EDN:

     clojure -M dev/iconography/measure.clj joconde <th285.rdf> <joconde.tsv> <iconclass-data>
     clojure -M dev/iconography/measure.clj candidates <th285.rdf> <iconclass-data>
     clojure -M dev/iconography/measure.clj coindexed <lido-dir> <iconclass-data> <to-gnd.sssom.tsv>[,…]
     clojure -M dev/iconography/measure.clj check <iconclass-data> <set.sssom.tsv>…

   `joconde.tsv` has the columns Reference and Sujet_Represente of the open
   export; `lido-dir` the pages dev/campaign/harvest.py writes."
  (:require [clojure.java.io :as io]
            [clojure.pprint :as pprint]
            [clojure.string :as str]
            [palomar.convert :as convert]
            [palomar.iconography.alignment :as al]
            [palomar.iconography.candidates :as candidates]
            [palomar.iconography.descriptions :as desc]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.tables :as tables]
            [palomar.iconography.transfer :as transfer]))

(defn- iconclass [dir langs] (schemes/read-scheme dir {:langs langs}))
(defn- read-set [f] (:mappings (al/read-sssom (slurp f))))
(defn- share [n d] (when (pos? d) (/ (Math/round (* 1000.0 (/ n (double d)))) 10.0)))

(defn joconde [th285 table ic-dir]
  (let [ic     (future (iconclass ic-dir ["fr"]))
        trs    (schemes/triples-of th285)
        th     (schemes/from-triples trs {:id :joconde})
        t0     (System/nanoTime)
        rows   (tables/read-table (slurp table) {:id "Reference" :subject "Sujet_Represente" :grammar :joconde})
        run    (fn [opts max-steps]
                 (let [ms (al/from-skos trs (merge {:set "urn:x:th285" :to :iconclass} opts))]
                   (tables/translate-table (desc/context ms {:from-id :joconde :to-id :iconclass :from th :to @ic :lang "fr" :max-steps max-steps}) rows)))
        word   {:authors ["urn:x:reader"] :justification al/by-hand}
        usage  (tables/usage th :joconde rows)
        uses   (reduce + (map second usage))
        read-as-sure (run word nil)
        broad  (for [{:keys [answers]} read-as-sure, a answers :when (and (= :broad (:relation a)) (= :asserted (:status a)))] a)]
    {:rows (count rows) :unbalanced (count (remove :balanced? rows)) :concepts-used (count usage)
     :percent-of-uses-by-the-most-used (into (sorted-map) (for [n [100 500 1000 2000]] [n (share (reduce + (map second (take n usage))) uses)]))
     :broader-by-steps (into (sorted-map) (frequencies (map :steps broad)))
     :broader-most-given (take 12 (sort-by (comp - val) (frequencies (map (juxt :object :label) broad))))
     :as-published (desc/summary (run {} nil)) :taken-as-reviewed (desc/summary read-as-sure) :reviewed-direct-only (desc/summary (run word 0))
     :seconds (/ (- (System/nanoTime) t0) 1e9)}))

(defn lexical [th285 ic-dir]
  (let [trs  (schemes/triples-of th285)
        gold (al/from-skos trs {:set "urn:x:th285" :to :iconclass})
        by   (update-vals (group-by :subject gold) #(set (map :object %)))
        ms   (candidates/candidates (schemes/from-triples trs {:id :joconde}) (iconclass ic-dir ["fr"]) {:ids (sort (keys by)) :lang "fr" :limit 50})
        cs   (group-by :subject ms)
        rank (for [[s os] by] (first (keep-indexed (fn [i m] (when (os (:object m)) (inc i))) (cs s))))]
    {:mappings (count gold) :concepts (count by) :with-candidates (count cs)
     :right-within (into (sorted-map) (for [k [1 3 5 10 50]] [k (count (filter #(and % (<= % k)) rank))]))
     :first-by-score (into (sorted-map) (for [[score firsts] (group-by :similarity (map first (vals cs)))]
                                          [score {:n (count firsts) :right (count (filter #((by (:subject %)) (:object %)) firsts))}]))}))

(defn coindexed
  "Objects a museum indexes both in Iconclass and in the GND: what the
   mappings propose for the first, looked for among what it says in the
   second; and among what it says of another object, taken at random, which is
   what chance gives."
  [lido-dir ic-dir sets]
  (let [ms      (reduce transfer/compose (map read-set (str/split sets #",")))
        ctx     (desc/context ms {:from-id :iconclass :to-id :gnd :from (iconclass ic-dir ["en"])})
        near    (assoc-in ctx [:index :max-steps] 0)
        records (for [f (sort (filter #(re-matches #"page-.*\.xml" (.getName ^java.io.File %)) (file-seq (io/file lido-dir))))
                      r (:records (convert/to-wemi :oai {:metadata-prefix "lido"} (slurp f)))] r)
        objects (vec (for [r records
                           :let [iris (into #{} (comp (mapcat :iris) (map schemes/canonical)) (desc/descriptions r))
                                 of   (fn [s] (filter #(= s (:scheme (schemes/identify %))) iris))
                                 ic   (of :iconclass) gnd (set (of :gnd))]
                           :when (and (seq ic) (seq gnd))]
                       {:ic ic :gnd gnd}))
        shuffled (let [l (java.util.ArrayList. ^java.util.Collection (mapv :gnd objects))] (java.util.Collections/shuffle l (java.util.Random. 7)) (vec l))
        said    (fn [ctx] (memoize (fn [iri] (desc/say ctx {:iris [iri]}))))
        score   (fn [ctx]
                  (let [say (said ctx)
                        out (map (fn [{:keys [ic gnd]} other]
                                   (let [prop (set (mapcat #(map :object (:answers (say %))) ic))]
                                     {:proposed (count prop) :found (count (filter gnd prop)) :chance (count (filter other prop)) :stated (count gnd)}))
                                 objects shuffled)
                        sum (fn [k] (reduce + (map k out)))]
                    {:concepts (frequencies (map (comp :outcome say) (distinct (mapcat :ic objects))))
                     :objects-with-a-proposal (count (filter (comp pos? :proposed) out))
                     :proposed (sum :proposed) :also-stated-by-the-museum (sum :found) :by-chance (sum :chance)
                     :percent-stated (share (sum :found) (sum :proposed)) :percent-by-chance (share (sum :chance) (sum :proposed))
                     :percent-of-the-museums-gnd-reached (share (sum :found) (sum :stated))}))]
    {:chain-rows (count ms) :records (count records) :objects-in-both (count objects)
     :own-mappings-only (score near)}))

(defn check [ic-dir files]
  (let [ic (iconclass ic-dir ["en"])]
    (into {} (for [f files :let [ms  (read-set f)
                                 ic? (fn [k] (= :iconclass (:scheme (schemes/identify (k (first ms))))))]]
               [(.getName (io/file f))
                {:mappings (count ms) :relations (frequencies (map :relation ms)) :decided (count (filter al/curated? ms))
                 :problems (frequencies (map :problem (al/problems ms (cond-> {} (ic? :subject) (assoc :from ic) (ic? :object) (assoc :to ic)))))
                 :subjects (count (distinct (map :subject ms)))
                 :subjects-with-several (count (filter next (vals (group-by :subject ms))))}]))))

(let [[what & args] *command-line-args*]
  (pprint/pprint (case what
                   "joconde"    (apply joconde args)
                   "candidates" (apply lexical args)
                   "coindexed"  (apply coindexed args)
                   "check"      (check (first args) (rest args))))
  (shutdown-agents))
