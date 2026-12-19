;; Mutation score of the fidelity audit on real records (A4).
;;
;;   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/mutate.clj <corpus-dir> [<max-records>]
;;
;; For each record of the corpus and each target that accepts it, every
;; mutation operator of that target rewrites the exporter's output in a
;; semantically wrong way (a role changed or duplicated, a field moved, dates
;; swapped, one occurrence dropped). An operator that leaves the output
;; unchanged does not apply to the record. Of those that apply, the audit
;; must flag every one: the score is flagged / applied, per target and
;; operator. A missed mutation is printed with its record.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid])

(defn- swap [s a b] (-> s (str/replace a "\u0000") (str/replace b a) (str/replace "\u0000" b)))
(defn- grab [re s] (second (re-find re s)))
(defn- insert-before [s close x] (let [i (str/last-index-of s close)] (if i (str (subs s 0 i) x (subs s i)) s)))

(defn- on-json-lines
  "`f` on each JSON document of `s`; a document `f` leaves as it is keeps its
   text, so an operator that does not apply leaves the output unchanged."
  [f s]
  (str/join "\n" (for [l (str/split-lines s)]
                   (if (str/blank? l) l (let [d (json/read-str l) d' (f d)] (if (= d d') l (json/write-str d')))))))

(def operators
  {:dc
   {:creator-also-subject #(if-let [c (grab #"<dc:creator>([^<]+)</dc:creator>" %)]
                             (insert-before % "</metadata>" (str "<dc:subject>" c "</dc:subject>")) %)
    :creator-to-contributor #(str/replace-first % #"<dc:creator>([^<]*)</dc:creator>" "<dc:contributor>$1</dc:contributor>")
    :contributor-to-creator #(str/replace % "dc:contributor>" "dc:creator>")
    :title-to-description #(str/replace % "dc:title" "dc:description")
    :date-to-coverage #(str/replace % "dc:date" "dc:coverage")
    :drop-one-creator #(str/replace-first % #"<dc:creator>[^<]*</dc:creator>" "")}
   :marc21
   {:main-entry-to-added #(str/replace % "tag=\"100\"" "tag=\"700\"")
    :added-entry-to-main #(swap % "tag=\"100\"" "tag=\"700\"")
    :author-also-subject #(if-let [f (grab #"(<datafield tag=\"100\".*?</datafield>)" %)]
                            (insert-before % "</record>" (str/replace f "tag=\"100\"" "tag=\"600\"")) %)
    :title-to-variant #(str/replace % "tag=\"245\"" "tag=\"246\"")
    :date-to-note #(str/replace % #"<subfield code=\"c\">([^<]*)</subfield>" "<subfield code=\"z\">$1</subfield>")
    :drop-one-added-entry #(str/replace-first % #"<datafield tag=\"700\"[^\n]*?</datafield>" "")}
   :mods
   {:author-also-subject #(if-let [n (grab #"<namePart>([^<]+)</namePart>" %)]
                            (insert-before % "</mods>" (str "<subject><name><namePart>" n "</namePart></name></subject>")) %)
    :title-to-alternative #(str/replace-first % "<titleInfo>" "<titleInfo type=\"alternative\">")
    :name-to-subject #(str/replace-first % #"<name>(.*?)</name>" "<subject><name>$1</name></subject>")
    :date-issued-to-captured #(str/replace % "dateIssued>" "dateCaptured>")
    :drop-one-name #(str/replace-first % #"<name>.*?</name>" "")}
   :ntriples
   {:p14-targets-swapped #(let [ps (distinct (re-seq #"P14_carried_out_by> <[^>]+>" %))]
                            (if (<= 2 (count ps)) (swap % (first ps) (second ps)) %))
    :appellations-swapped #(let [ps (distinct (re-seq #"P1_is_identified_by> <[^>]+>" %))]
                             (if (<= 2 (count ps)) (swap % (first ps) (second ps)) %))
    :realisation-reversed #(str/replace % #"(<[^>]+>) <http://iflastandards.info/ns/lrm/lrmoo/R3_is_realised_in> (<[^>]+>)"
                                        "$2 <http://iflastandards.info/ns/lrm/lrmoo/R3_is_realised_in> $1")
    :drop-one-relation #(str/replace-first % #"(?m)^<[^>]+> <http://iflastandards.info/ns/lrm/lrmoo/R4_embodies> <[^>]+> \.\n?" "")}
   :linked-art
   {:maker-also-about (partial on-json-lines
                               (fn [d] (if-let [a (first (get-in d ["produced_by" "carried_out_by"]))]
                                         (update d "about" (fnil conj []) a) d)))
    :dates-swapped #(swap % "begin_of_the_begin" "end_of_the_end")
    :name-to-statement (partial on-json-lines
                                (fn [d] (let [names (filter (fn [n] (= "Name" (get n "type"))) (get d "identified_by"))]
                                          (if (and (= "HumanMadeObject" (get d "type")) (seq names))
                                            (-> d (update "referred_to_by" (fnil into []) names)
                                                (update "identified_by" (fn [ns] (vec (remove (set names) ns)))))
                                            d))))
    :maker-to-influence (partial on-json-lines
                                 (fn [d] (if-let [p (get d "produced_by")]
                                           (assoc d "produced_by" (-> p (assoc "influenced_by" (get p "carried_out_by")) (dissoc "carried_out_by"))) d)))
    :drop-one-type (partial on-json-lines (fn [d] (if (seq (get d "classified_as")) (update d "classified_as" rest) d)))}
   :iiif
   {:label-summary-swapped #(swap % "\"label\"" "\"summary\"")
    :metadata-values-crossed #(let [vs (distinct (re-seq #"\"value\":\{[^}]*\}" %))]
                                (if (<= 2 (count vs)) (swap % (first vs) (second vs)) %))
    :rights-dropped #(str/replace % #"\"rights\":\"[^\"]*\"," "")}})

(def format->spoke
  {"intermarc" [:intermarc {}] "unimarc" [:unimarc {}] "marc21" [:marc21 {}] "mods" [:mods {}]
   "oai" [:oai {:metadata-prefix "oai_dc"}] "oai-lido" [:oai {:metadata-prefix "lido"}] "iiif" [:iiif {}]})

(def real (var-get #'palomar.convert/exporters))

(defn verdict [to rec ingest]
  (try (fid/verdict (fid/audit-record to rec ingest)) (catch Throwable _ :audit-error)))

(let [[dir mx] *command-line-args*
      mx   (if mx (parse-long mx) 100)
      man  (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (format->spoke (:format man))
      recs (->> (:pages man)
                (mapcat (fn [{:keys [file]}]
                          (let [{:keys [records ingest]} (try (convert/to-wemi from opts (slurp (io/file dir file)))
                                                              (catch Throwable _ nil))]
                            (map #(vector % ingest) records))))
                (take mx) vec)
      tally (atom {})
      missed (atom [])]
  (doseq [[rec ingest] recs
          [to ops] operators
          :when (convert/accepts? to (convert/resource-type rec))
          :let [honest (verdict to rec ingest)
                out0 (try (:output (convert/export-records to [rec] {:with-proposals? true})) (catch Throwable _ nil))]
          :when (and out0 (= :faithful honest))
          [op f] ops]
    (let [f'   (fn [s] (try (f s) (catch Throwable _ s)))
          out1 (f' out0)]
      (when (not= out0 out1)
        (let [v (with-redefs [palomar.convert/exporters (update-in real [to :render] (fn [r] (comp f' r)))]
                  (verdict to rec ingest))]
          (swap! tally update [to op] (fnil (fn [[n k]] [(inc n) (if (= :flagged v) (inc k) k)]) [0 0]))
          (when (not= :flagged v) (swap! missed conj [to op (:id rec) v]))))))
  (println (format "%s: %d records" (:source man) (count recs)))
  (doseq [[to rows] (group-by (comp first key) (sort-by key @tally))]
    (let [n (reduce + (map (comp first val) rows)) k (reduce + (map (comp second val) rows))]
      (println (format "  %-11s score %d/%d" (name to) k n))
      (doseq [[[_ op] [n k]] rows]
        (println (format "    %-26s %4d/%-4d %s" (name op) k n (if (= k n) "" "MISSED"))))))
  (spit (str "target/campaign/" (:source man) ".mutations.edn")
        (pr-str {:tally @tally :missed (vec (take 200 @missed))}))
  (shutdown-agents))
