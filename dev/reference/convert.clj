;; Every reference record, alone, to every target, through the command line core, in one JVM:
;;   clojure -M dev/reference/convert.clj <outdir>
;; <outdir>/<ark>.<im|um>.<target> is the output, and beside it <…>.lost the source fields its loss report names.
(require '[clojure.java.io :as io] '[clojure.string :as str] '[clojure.data.json :as json] '[palomar.cli :as cli])

(def targets ["dc" "mods" "marc21" "ntriples" "linked-art"])

(defn convert! [out file to]
  (let [[ark fmt] (str/split (.getName ^java.io.File file) #"\.")
        args [(.getPath ^java.io.File file) "--from" ({"im" "intermarc" "um" "unimarc"} fmt) "--to" to "--transaction-time" "2027-01-01T12:00:00"]
        path (str out "/" ark "." fmt "." to)
        done (cli/run (into ["convert"] (conj args "--out" path)))
        lost (get-in (json/read-str (:out (cli/run (into ["report"] (conj args "--format" "json"))))) ["by-edge" "export" "by-source-field"] {})]
    (spit (str path ".lost") (str/join "\n" (sort (keys lost))))
    (when-not (.exists (io/file path)) (println "no output:" path "exit" (:exit done) (:err done)))))

(let [[out] *command-line-args*
      files (sort (filter #(str/ends-with? (.getName ^java.io.File %) ".xml") (.listFiles (io/file (.getParentFile (io/file *file*)) "raw"))))]
  (.mkdirs (io/file out))
  (run! deref (doall (for [f files] (future (doseq [t targets] (convert! out f t))))))
  (shutdown-agents))
