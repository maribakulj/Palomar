;; The same outputs as convert.py, through the same command line core
;; (`palomar.cli/run`), in one JVM: every page of <workdir>/in to every target.
;;   clojure -J-Xmx6g -M:sandbox:dev dev/acceptance/convert.clj <workdir> [<page-regex> [<target>,…]]
;; The loss report of a page gives totals and names no record. When <workdir>/one/<page>/<ark>.xml
;; holds each record alone (lot.py writes them), the report of each is asked for too:
;; <output>.records.jsonl, one line {"ark", "fields": {source field: number}} for each record. The report of the page is then not
;; asked for: nobody reads it. Turtle has no report: its graph is that of the N-Triples.
;; As many conversions at once as the JVM has processors, or as LOT_JOBS says.
(require '[clojure.java.io :as io] '[clojure.string :as str] '[clojure.data.json :as json] '[palomar.cli :as cli])

;; the time the lot is loaded, as production gives it: that of <workdir>/loaded.txt, or a fixed one, which is then written there, so
;; that two runs write the same and that the checker knows what MARC 21 005 must say
(def loaded
  (let [f (io/file (first *command-line-args*) "loaded.txt")]
    (when-not (.exists f) (spit f "2027-01-01T12:00:00"))
    (str/trim (slurp f))))

(defn lost-fields
  "The losses of the export, by source field, in the loss report (JSON text) of one file."
  [text]
  (get-in (json/read-str text) ["by-edge" "export" "by-source-field"] {}))

(defn report-records!
  "The loss report of each record of a page, written beside the output."
  [dir from to out]
  (with-open [w (io/writer (str out ".records.jsonl"))]
    (doseq [f (sort (.listFiles dir))]
      (let [r (cli/run ["report" (.getPath f) "--from" from "--to" to "--format" "json" "--transaction-time" loaded])]
        (.write w (str (json/write-str {"ark" (str/replace (.getName f) ".xml" "") "fields" (lost-fields (:out r))}) "\n"))))))

(defn convert!
  [wd [page to]]
  (let [base (str/replace (.getName (io/file page)) ".xml" "")
        out  (str wd "/out/" base "." to)
        from ({"im" "intermarc" "um" "unimarc"} (subs base 0 2))
        one  (io/file wd "one" base)
        r    (cli/run ["convert" page "--from" from "--to" to "--out" out "--transaction-time" loaded])]
    (spit (str out ".loss") (:err r))
    (cond
      (= to "turtle")     nil
      (.isDirectory one)  (report-records! one from to out)
      :else               (spit (str out ".report.json")
                                (:out (cli/run ["report" page "--from" from "--to" to "--format" "json" "--transaction-time" loaded]))))
    (println (str base "." to) "exit" (:exit r))))

(let [[wd re targets] *command-line-args*
      pages  (->> (.listFiles (io/file wd "in")) (map #(.getPath ^java.io.File %))
                  (filter #(re-find (re-pattern (or re "xml$")) %)) sort)
      jobs   (for [p pages to (if targets (str/split targets #",") ["dc" "mods" "marc21" "ntriples" "turtle" "linked-art"])] [p to])
      pool   (java.util.concurrent.Executors/newFixedThreadPool
               (or (some-> (System/getenv "LOT_JOBS") parse-long) (.availableProcessors (Runtime/getRuntime))))
      failed (atom 0)
      safely (fn [job] (try (convert! wd job) (catch Throwable t (swap! failed inc) (println job "THROWN" (str t)))))]
  (.mkdirs (io/file wd "out"))
  (run! deref (mapv #(.submit pool ^Callable (fn [] (safely %))) jobs))
  (.shutdown pool) (shutdown-agents)
  (when (pos? @failed) (System/exit 1)))
