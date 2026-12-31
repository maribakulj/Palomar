;; The same outputs as convert.py, through the same command line core
;; (`palomar.cli/run`), in one JVM: every page of <workdir>/in to every target,
;; or to those named.
;;   clojure -J-Xmx6g -M:sandbox:dev dev/acceptance/convert.clj <workdir> [<page-regex> [<target>,...]]
(require '[clojure.java.io :as io] '[clojure.string :as str] '[palomar.cli :as cli])
(let [[wd re tos] *command-line-args*
      fmt     {"im" "intermarc" "um" "unimarc"}
      targets (if tos (str/split tos #",") ["dc" "mods" "marc21" "ntriples" "turtle" "linked-art"])
      pages   (->> (.listFiles (io/file wd "in")) (map #(.getPath ^java.io.File %))
                   (filter #(re-find (re-pattern (or re "xml$")) %)) sort)
      jobs    (for [p pages to targets] [p to])
      pool    (java.util.concurrent.Executors/newFixedThreadPool 3)
      run     (fn [[p to]]
                (let [base (str/replace (.getName (io/file p)) ".xml" "")
                      out  (str wd "/out/" base "." to)
                      from (fmt (subs base 0 2))
                      r    (cli/run ["convert" p "--from" from "--to" to "--out" out])
                      j    (cli/run ["report" p "--from" from "--to" to "--format" "json"])]
                  (spit (str out ".loss") (:err r))
                  (spit (str out ".report.json") (:out j))
                  (println (str base "." to) "exit" (:exit r))))]
  (.mkdirs (io/file wd "out"))
  (run! deref (mapv #(.submit pool ^Callable (fn [] (try (run %) (catch Throwable t (println % "THROWN" (str t)))))) jobs))
  (.shutdown pool) (shutdown-agents))
