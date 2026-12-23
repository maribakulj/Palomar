;; Batch / stream equivalence on a harvested corpus.
;;
;;   clojure -M:sandbox:dev dev/campaign/stream.clj <corpus-dir> <from> [max-pages]
;;
;; For each page and each target, converts the page in one call (`convert`)
;; and as a record stream (`convert-stream`), and compares the two outputs:
;; the stream's documents are joined (inside the target's collection element
;; for an XML target) and both sides are compared line by line, as sets,
;; since a batch may order records differently.
(require '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert])

(let [[dir from-s max-s] *command-line-args*
      from   (keyword from-s)
      pages  (cond->> (sort (filter #(re-matches #"page-\d+\.xml" (.getName ^java.io.File %))
                                    (.listFiles (io/file dir))))
               max-s (take (parse-long max-s)))
      ;; a streamed document restates its default namespace (`<record
      ;; xmlns=…>`) where a batch inherits it from the collection: the same
      ;; XML, so namespace declarations are not compared
      lines  (fn [s] (frequencies (remove str/blank? (map #(str/trim (str/replace % #"\s+xmlns(:\w+)?=\"[^\"]*\"" ""))
                                                          (str/split-lines (or s ""))))))
      result (atom {})]
  (doseq [^java.io.File page pages
          to [:ntriples :dc :marc21 :mods :linked-art]
          :when (convert/accepts? to (convert/source-resource-type from))]
    (let [src   (slurp page)
          batch (try (:output (convert/convert {:from from :to to :source src}))
                     (catch Exception e (str "BATCH-ERROR " (.getMessage e))))
          docs  (atom [])
          sres  (try (with-open [r (io/reader page)]
                       (convert/convert-stream {:from from :to to :records (convert/stream-source from {} r)}
                                               #(swap! docs conj %)))
                     (catch Exception e {:error (.getMessage e)}))
          [o c] (convert/collection to)
          strm  (str (when o (str o "\n")) (str/join "\n" @docs) (when c (str "\n" c)))
          same? (and (not (:error sres)) (= (lines batch) (lines strm)))]
      (swap! result update to (fnil conj []) {:page (.getName page) :same same? :error (:error sres)
                                              :batch-lines (count (lines batch)) :stream-lines (count (lines strm))})))
  (println "batch/stream:" dir (name from))
  (doseq [[to rows] (sort-by key @result)]
    (println (format "  %-10s %d/%d pages identical%s" (name to) (count (filter :same rows)) (count rows)
                     (if-let [bad (first (remove :same rows))] (str "  first difference: " (pr-str bad)) "")))))
