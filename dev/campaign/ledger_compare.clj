;; The audit by ledger against the audit by loss, on real records (ADR 0168).
;;
;;   clojure -J-Xmx6g -M:sandbox:dev dev/campaign/ledger_compare.clj <corpus-dir|fixtures> [<max-records>] [<out.edn>]
;;
;; For the MARC 21 export of each record of a corpus (a directory with its
;; manifest.json, or `fixtures`, the MARC records of test/fixtures):
;;
;; - the verdict of each audit on the honest output;
;; - `:output`, the operators of mutate.clj, which alter the document an
;;   honest exporter wrote: the ledger still says what was meant;
;; - `:bugs`, seeded faults of the exporter itself, which its document and
;;   its ledger both follow: what an output mutation does not show, since a
;;   ledger that merely agreed with its document would be fooled.
;;
;; Each is given as how many records it applies to (output, or declared
;; losses, changed), among those whose honest output both find faithful, and
;; how many of them each audit flags.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid]
         '[palomar.model :as model])

;; mutate.clj, but its last form, which runs it
(let [r (java.io.PushbackReader. (io/reader "dev/campaign/mutate.clj"))]
  (doseq [f (butlast (take-while #(not= ::eof %) (repeatedly #(read r false ::eof))))] (eval f)))

(def by-ledger convert/exporters)
(def by-loss (update convert/exporters :marc21 dissoc :ledger))

(defn- judge-all [exporters recs]
  (with-redefs [convert/exporters exporters]
    (vec (pmap #(try (fid/verdict (fid/audit-record :marc21 %)) (catch Throwable _ :audit-error)) recs))))

(defn- export [rec] (convert/export-records :marc21 [rec] {:with-proposals? true}))

(defn- score [recs ex-of]
  (let [flagged #(count (filter #{:flagged} %))
        l (judge-all (ex-of by-ledger) recs) o (judge-all (ex-of by-loss) recs)]
    {:applied (count recs) :ledger (flagged l) :loss (flagged o)
     :ledger-misses (vec (take 5 (keep (fn [[v r]] (when (not= :flagged v) (:id r))) (map vector l recs))))}))

(defn- output-scores [recs outs]
  (into (sorted-map)
        (for [[op f] (:marc21 operators)
              :let [f' (fn [s] (if s (try (f s) (catch Throwable _ s)) s))
                    applies (keep (fn [[r o]] (when-not (= o (f' o)) r)) (map vector recs outs))]]
          [op (score (vec applies) (fn [ex] (update-in ex [:marc21 :render] #(comp f' %))))])))

(defn- private [n] (find-var (symbol "palomar.plugins.marc21.export" n)))

(def ^:private bugs
  "Seeded faults of the exporter: the vars each replaces."
  (let [then  (fn [n g] (let [f @(private n)] {(private n) (fn [& a] (g (apply f a)))}))
        ;; the subfields `code` of the first two fields of `tag` exchanged,
        ;; each with the facts it writes
        swap  (fn [tag code]
                (fn [fs]
                  (let [at    (fn [f] (first (keep-indexed (fn [i p] (when (= code (:code p)) i)) (:subfields f))))
                        fs    (vec fs)
                        [i j] (keep-indexed (fn [i f] (when (and (= tag (:tag f)) (at f)) i)) fs)]
                    (if j
                      (let [p [i :subfields (at (fs i))] q [j :subfields (at (fs j))]]
                        (-> fs (assoc-in p (get-in fs q)) (assoc-in q (get-in fs p))))
                      fs))))
        recode (fn [tag m] (fn [fs] (map #(cond-> % (= tag (:tag %)) (update :subfields (partial mapv (fn [p] (update p :code (fn [c] (get m c c))))))) fs)))
        cut   (fn [s] (if (< 6 (count s)) (subs s 0 (- (count s) 3)) s))
        retag (fn [m] (fn [fs] (map #(update % :tag (fn [t] (get m t t))) fs)))
        ;; read now: with-redefs replaces it by a function that would call itself
        subjects @(find-var 'palomar.plugins.subjects/occurrences)]
    {:relators-dropped       {(private "relator-subfields") (constantly [])}
     :relator-loss-forgotten {(private "unwritten-relators") (constantly nil)}
     :notes-dropped          {(private "note-fields") (constantly nil)}
     :note-kind-lost         {(private "note-kind->tag") {}}
     :rights-dropped         {(private "rights-fields") (constantly nil)}
     :one-date-only          (then "date-fields" #(take 1 %))
     :date-loss-forgotten    {(private "unwritten-dates") (constantly nil)}
     :one-title-only         (then "title-fields" #(take 1 %))
     :title-truncated        (then "title-fields" (fn [fs] (map #(update-in % [:subfields 0 :value] cut) fs)))
     :uniform-title-dropped  {(private "uniform-title-fields") (constantly nil)}
     :last-agent-dropped     (then "agent-fields" butlast)
     :main-entry-as-added    (then "agent-fields" (retag {"100" "700" "110" "710"}))
     :contributor-as-main    (then "agent-fields" (retag {"700" "100" "710" "110"}))
     :last-subject-dropped   {(find-var 'palomar.plugins.subjects/occurrences) (fn [r] (butlast (subjects r)))}
     :topic-as-place         {(private "subject-kind->tag") (assoc @(private "subject-kind->tag") :topic "651")}
     :subdivisions-swapped   {(private "subdivision-code") {:form "v" :topic "z" :period "y" :place "x"}}
     :relators-swapped       (then "datafields" (swap "700" "4"))
     :agent-ids-swapped      (then "datafields" (swap "700" "0"))
     :subject-ids-swapped    (then "datafields" (swap "650" "0"))
     :title-parts-swapped    (then "datafields" (recode "245" {"n" "p" "p" "n"}))
     :topic-in-b             (then "datafields" (recode "650" {"a" "b"}))
     :heading-uncontrolled   (then "subject-field" (fn [[_ sfs _]] ["653" sfs [" " " "]]))}))

(defn- bug-scores [recs outs]
  (let [losses (fn [r] (into #{} (map :message) (:loss (export r))))
        ls     (vec (pmap losses recs))]
    (into (sorted-map)
          (for [[op vars] bugs]
            (with-redefs-fn vars
              #(let [applies (vec (keep identity (pmap (fn [r o l] (when (or (not= o (:output (export r))) (not= l (losses r))) r)) recs outs ls)))]
                 [op (score applies identity)]))))))

(defn- corpus-records [dir]
  (let [read-all (fn [from opts f] (try (:records (convert/to-wemi from opts (slurp f))) (catch Throwable _ nil)))]
    (if (= "fixtures" dir)
      (for [[from d] [[:marc21 "documentary/marc21"] [:marc21 "campaign"]
                      [:unimarc "documentary/unimarc"] [:intermarc "documentary/intermarc/sru"]]
            f (sort (file-seq (io/file "test/fixtures" d)))
            :when (str/ends-with? (.getName f) ".xml")
            r (read-all from {} f)]
        r)
      (let [man (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
            [from opts] (format->spoke (:format man))]
        (mapcat #(read-all from opts (io/file dir (:file %))) (:pages man))))))

(let [[dir mx out] *command-line-args*
      recs (->> (corpus-records dir)
                (filter #(convert/accepts? :marc21 (convert/resource-type %)))
                (reduce (fn [[seen acc] r] (if (seen (:id r)) [seen acc] [(conj seen (:id r)) (conj acc r)])) [#{} []])
                second
                (take (if mx (parse-long mx) 300))
                (mapv model/without-out-of-force))
      outs (vec (pmap #(let [o (:output (export %))] (when-not (str/blank? o) o)) recs))
      honest (mapv vector (judge-all by-ledger recs) (judge-all by-loss recs))
      ;; a fault is sought where both find the honest output faithful: one
      ;; already flagged would count as caught
      wrote (keep (fn [[r o v]] (when (and o (= [:faithful :faithful] v)) [r o])) (map vector recs outs honest))
      kept [(mapv first wrote) (mapv second wrote)]
      result {:corpus  dir
              :records (count recs)
              :honest  (frequencies (map (fn [[l o]] {:ledger l :loss o}) honest))
              :output  (apply output-scores kept)
              :bugs    (apply bug-scores kept)}]
  (println dir (:records result) "records;" (pr-str (:honest result)))
  (doseq [k [:output :bugs] [op {:keys [applied ledger loss]}] (k result) :when (pos? applied)]
    (println (format "  %-7s %-24s applied %4d   ledger %4d   loss %4d %s" (name k) (name op) applied ledger loss (if (= applied ledger) "" "MISSED"))))
  (when out (io/make-parents out) (spit out (pr-str result)))
  (shutdown-agents))
