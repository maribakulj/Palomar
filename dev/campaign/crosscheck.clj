;; Cross-check of two readings of one catalogue (V4 of the V1 plan).
;;
;;   clojure -J-Xmx3g -M:sandbox:dev dev/campaign/crosscheck.clj <corpus-a> <corpus-b> [<out-dir>]
;;
;; The BnF publishes each bibliographic record in INTERMARC and in UNIMARC.
;; Two corpora harvested from it hold, for the records they share (one ARK,
;; the `id` of the marcxchange record), two encodings of one description:
;; Palomar must read the same facts from both. For each shared record, the
;; canonical facts each reading states (`[field role value]`, as the fidelity
;; audit compares them: an agent's name with its role, a title, a date, a
;; subject heading with its kind…) are compared; a fact one reading states
;; and the other does not is a disagreement, counted per field and side, with
;; examples. A disagreement is either a difference of the two formats (one
;; says what the other cannot), or a misreading of one of them: each is to be
;; explained.
;;
;; <out-dir>/crosscheck-<a>-<b>.edn holds the tally and up to 30 examples per
;; field and side; the summary goes to stdout.

(require '[clojure.set]
         '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid])

(def ^:private format->spoke
  {"intermarc" :intermarc "unimarc" :unimarc "marc21" :marc21})

(defn- ark-of
  "The ARK of each marcxchange record of `xml`, in document order."
  [xml]
  (map second (re-seq #"<mxc:record\b[^>]*\bid=\"(ark:[^\"]+)\"" xml)))

(defn- records
  "ARK -> the record Palomar reads from it, for corpus `dir`."
  [dir]
  (let [man  (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
        from (format->spoke (:format man))]
    [(:source man)
     (into {} (for [{:keys [file]} (:pages man)
                    :let [xml  (slurp (io/file dir file))
                          arks (ark-of xml)
                          recs (:records (convert/to-wemi from {} xml))]
                    :when (= (count arks) (count recs))
                    [ark r] (map vector arks recs)]
                [ark r]))]))

(def ^:private facts
  (let [cf (var-get #'fid/canonical-facts)]
    (fn [r] (cf (remove #(= :retracted (:status %)) (:assertions r))))))

(let [[da db out] *command-line-args*
      out    (or out "target/campaign")
      [na ra] (records da)
      [nb rb] (records db)
      shared (sort (filter ra (keys rb)))
      tally  (atom {})
      ex     (atom {})
      agree  (atom 0)]
  (doseq [ark shared
          :let [fa (facts (ra ark)) fb (facts (rb ark))]]
    (when (= fa fb) (swap! agree inc))
    ;; a value both state in one field under another role (a subject's
    ;; kind, an agent's role) is one difference, tallied by its two roles
    (let [fv-b (group-by (fn [[f _ v]] [f v]) (remove fa fb))]
      (doseq [[field role value] (remove fb fa)
              :let [others (map second (get fv-b [field value]))]
              :when (seq others)]
        (doseq [k [[field :role (str role " / " (first others))]]]
          (swap! tally update k (fnil inc 0))
          (swap! ex update k (fn [xs] (if (< (count xs) 30) (conj (or xs []) [ark role value]) xs))))))
    (let [fv (fn [xs] (set (map (fn [[f _ v]] [f v]) xs)))
          shared-fv (clojure.set/intersection (fv (remove fb fa)) (fv (remove fa fb)))]
      (doseq [[side only] [[na (remove fb fa)] [nb (remove fa fb)]]
              [field role value] only
              :when (not (contains? shared-fv [field value]))]
        (swap! tally update [field side] (fnil inc 0))
        (swap! ex update [field side] (fn [xs] (if (< (count xs) 30) (conj (or xs []) [ark role value]) xs))))))
  (println (format "%s x %s: %d records shared, %d with the same facts" na nb (count shared) @agree))
  (doseq [[[field side pair :as k] n] (sort-by (comp - val) @tally)]
    (println (format "  %-28s %-34s %6d   e.g. %s" (str field) (if (= :role side) (str "role " pair) (str "only in " side)) n
                     (pr-str (vec (take 2 (map rest (get @ex k))))))))
  (.mkdirs (io/file out))
  (spit (io/file out (str "crosscheck-" na "-" nb ".edn"))
        (pr-str {:shared (count shared) :agree @agree :tally @tally :examples @ex}))
  (shutdown-agents))
