(ns palomar.iconography.commands
  "The `align` and `translate` commands of the CLI (ADR 0091, 0092): what
   files they read (`align-roles`, `translate-roles`), what they do. Each
   returns `{:exit :out :err}` and throws what it refuses."
  (:require [clojure.string :as str]
            [palomar.convert :as convert]
            [palomar.iconography.alignment :as al]
            [palomar.iconography.candidates :as candidates]
            [palomar.iconography.descriptions :as descriptions]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.tables :as tables]
            [palomar.iconography.transfer :as transfer]
            [palomar.ir :as ir]
            [palomar.loss-report :as lr]))

(def usage
  "How the two commands are called."
  ["  palomar align check      <set.sssom.tsv> [--source-scheme <file|dir>] [--target-scheme <file|dir>]"
   "  palomar align import     <skos.rdf|skos.nt> --to-vocabulary <v> --set <iri> [--license <iri>] [--by <iri> --justification <curie>]"
   "  palomar align invert     <set.sssom.tsv> --set <iri>"
   "  palomar align compose    <a-to-hub.sssom.tsv> <hub-to-b.sssom.tsv> --set <iri>"
   "  palomar align candidates --source-scheme <file|dir> --target-scheme <file|dir> --set <iri> [--lang <l>] [--limit <n>]"
   "                           [--table <file> --id-column <c> --subject-column <c> [--grammar list|joconde]]"
   "  palomar translate        <input-file> --from <fmt> --mappings <set.sssom.tsv>[,<set>…] --from-vocabulary <v> --to-vocabulary <v>"
   "                           [--source-scheme <file|dir>] [--target-scheme <file|dir>] [--labels] [--max-steps <n>] [--lang <l>] [--to <fmt> | --format tsv|edn]"
   "  palomar translate        <table.tsv> --from table --id-column <c> --subject-column <c> [--grammar list|joconde] --mappings …"])

(defn- refuse [msg] (throw (ex-info msg {})))

(defn- needs [flags verb & ks]
  (doseq [k ks] (when (str/blank? (get flags k)) (refuse (str verb " needs --" k)))))

(defn- slurp-utf8 [path]
  (when (str/blank? path) (refuse "no input file"))
  (when-not (.isFile (java.io.File. ^String path)) (refuse (str "input file not found: " path)))
  (slurp path :encoding "UTF-8"))

(defn- vocabulary [flags k]
  (let [v (keyword (get flags k))]
    (or (some #{v} (schemes/scheme-ids))
        (refuse (str "--" k " " (get flags k) " is none of " (str/join " " (map name (schemes/scheme-ids))))))))

(defn- whole [flags k]
  (when-let [v (get flags k)]
    (or (when (re-matches #"\d{1,9}" v) (Long/parseLong v)) (refuse (str "--" k " takes a whole number, got " (pr-str v))))))

(defn- read-scheme [flags k]
  (when-let [path (get flags k)]
    (when-not (.exists (java.io.File. ^String path)) (refuse (str "--" k ": no such file or directory: " path)))
    ;; every language a vocabulary has costs memory: Iconclass's texts are
    ;; read in the one asked for, and in English
    (schemes/read-scheme path {:langs (vec (distinct [(get flags "lang" "en") "en"]))})))

(defn- read-set [path]
  (try (al/read-sssom (slurp-utf8 path))
       (catch clojure.lang.ExceptionInfo e (throw (ex-info (str path ": " (ex-message e)) (or (ex-data e) {}))))))

(defn- sssom [flags mappings]
  (needs flags "align" "set")
  (al/->sssom {:set      (cond-> {:mapping_set_id (get flags "set")} (get flags "license") (assoc :license (get flags "license")))
               :mappings mappings}))

(defn- rows-of [flags text]
  (needs flags "a table" "id-column" "subject-column")
  (tables/read-table text {:id (get flags "id-column") :subject (get flags "subject-column") :grammar (keyword (get flags "grammar" "list"))}))

(defn- paths [flags & ks] (for [k ks] [(str "--" k) (get flags k)]))

(defn align-roles
  "The files an `align` reads; it writes none."
  [flags [sub & files]]
  {:label (str "align" (when sub (str " " sub))) :writes []
   :reads (concat (for [f files] ["the input file" f]) (paths flags "source-scheme" "target-scheme" "table"))})

(defn- count-of [n thing] (str n " " thing (when (not= 1 n) "s")))

(defn align
  "Check, make or change a mapping set; a set is written as SSSOM/TSV."
  [flags [sub a b]]
  (case sub
    "check"
    (let [{:keys [mappings]} (read-set a)
          found (al/problems mappings {:from (read-scheme flags "source-scheme") :to (read-scheme flags "target-scheme")})
          sure  (count (filter al/curated? mappings))]
      {:exit (if (seq found) 1 0)
       :out  (str/join (for [{:keys [problem rows message]} found]
                         (str (name problem) "\trow " (str/join "," rows) "\t" message "\n")))
       :err  (str (count-of (count mappings) "mapping") ", " sure " decided by a person, "
                  (- (count mappings) sure) " that are only proposed\n"
                  (str/join (for [[r n] (sort-by (comp str key) (frequencies (map #(if (= :none (:object %)) :no-equivalent (:relation % :unread)) mappings)))]
                              (str "  " (name r) ": " n "\n")))
                  (count-of (count found) "problem"))})

    "import"
    (do (needs flags "align import" "to-vocabulary" "set")
        (when (not= (nil? (get flags "by")) (nil? (get flags "justification")))
          (refuse "a mapping's --justification is somebody's word: give --by and --justification together, or neither"))
        (slurp-utf8 a)
        (let [ms (al/from-skos (schemes/triples-of a)
                               (cond-> {:set (get flags "set") :to (vocabulary flags "to-vocabulary")}
                                 (get flags "by") (assoc :authors [(get flags "by")] :justification (get flags "justification"))))]
          {:exit 0 :out (sssom flags ms) :err (str (count-of (count ms) "mapping") " read")}))

    "invert"
    (let [ms (:mappings (read-set a)) inv (keep al/invert ms)]
      {:exit 0 :out (sssom flags inv)
       :err (str (count-of (count inv) "mapping") " inverted; " (- (count ms) (count inv)) " have no inverse (a compound, no equivalent)")})

    "compose"
    (let [ms (transfer/compose (:mappings (read-set a)) (:mappings (read-set b)))]
      {:exit 0 :out (sssom flags ms) :err (str (count-of (count ms) "mapping") " by a chain, all to review")})

    "candidates"
    (do (needs flags "align candidates" "source-scheme" "target-scheme" "set")
        (let [from (read-scheme flags "source-scheme")
              used (when-let [t (get flags "table")] (map first (tables/usage from (:id from) (rows-of flags (slurp-utf8 t)))))
              ms   (candidates/candidates from (read-scheme flags "target-scheme")
                                          (cond-> {:lang (get flags "lang")}
                                            used (assoc :ids used)
                                            (get flags "limit") (assoc :limit (whole flags "limit"))))]
          {:exit 0 :out (sssom flags ms)
           :err (str (count-of (count ms) "candidate") " for " (count-of (count (distinct (map :subject ms))) "concept")
                     ", to review: none is a mapping until someone decides it")}))

    (refuse (str "align " sub ": one of check, import, invert, compose, candidates"))))

(defn- set-paths [flags] (some-> (get flags "mappings") (str/split #",")))

(defn translate-roles
  "The files a `translate` reads; it writes none."
  [flags [input]]
  {:writes []
   :reads (concat [["the input file" input]] (for [p (set-paths flags)] ["--mappings" p]) (paths flags "source-scheme" "target-scheme"))})

(defn- context [flags]
  (needs flags "translate" "from" "mappings" "from-vocabulary" "to-vocabulary")
  (descriptions/context (mapcat (comp :mappings read-set) (set-paths flags))
    {:from-id   (vocabulary flags "from-vocabulary") :to-id (vocabulary flags "to-vocabulary")
     :from      (read-scheme flags "source-scheme")  :to    (read-scheme flags "target-scheme")
     :max-steps (whole flags "max-steps") :labels? (boolean (get flags "labels")) :lang (get flags "lang")}))

(defn- report-out [fmt report]
  (case fmt
    "tsv" (tables/report->tsv report)
    "edn" (str (pr-str (vec report)) "\n")
    (refuse (str "--format " fmt ": tsv or edn"))))

(def ^:private experimental
  (str "\nwarning: a translation of subjects is outside the V1 perimeter (ADR 0079): "
       "experimental, no guarantee beyond the tests"))

(defn translate
  "Say the subjects of a document, or of a table, in another vocabulary. The
   records are written in the `--to` format (`edn`), or, with `--format`,
   the report of each subject; the counts and the losses go to stderr."
  [flags [input]]
  (let [{:strs [from to format]} flags
        ctx (context flags)]
    (cond
      (= "table" from)
      (let [rows   (rows-of flags (slurp-utf8 input))
            report (vec (tables/translate-table ctx rows))
            odd    (count (remove :balanced? rows))]
        (when to (refuse "a table is translated as a table: --to has no meaning for it"))
        {:exit 0 :out (report-out (or format "tsv") report)
         :err  (str (descriptions/format-summary (descriptions/summary report))
                    (when (pos? odd) (str "\n" (count-of odd "cell") " with unbalanced parentheses, read as far as they go"))
                    experimental)})

      (and to format) (refuse "--to writes the records, --format the report: give one")

      (not (contains? (convert/source-formats) (keyword from)))
      (refuse (str "unknown format: --from " from "; table, or one of " (str/join " " (sort (map name (convert/source-formats))))))

      (and to (not (contains? (convert/target-formats) (keyword to))))
      (refuse (str "unknown format: --to " to "; one of " (str/join " " (sort (map name (convert/target-formats))))))

      :else
      (let [{:keys [records]} (convert/to-wemi (keyword from) {} (slurp-utf8 input))
            ;; the losses of this translation are reported, those of what was done before are not
            before (into #{} (comp (mapcat :diagnostics) (remove #(descriptions/loss-towards? (:to-id ctx) %))) records)
            {done :records :keys [report summary]} (descriptions/translate-records ctx records)
            sent   (when to (convert/export-records (keyword to) done))]
        {:exit 0
         :out  (cond format (report-out format report) to (:output sent) :else (ir/->edn done))
         :err  (str (descriptions/format-summary summary) "\n"
                    (lr/format-conversion-report (cond-> (lr/conversion-report (concat (remove before (mapcat :diagnostics done)) (:loss sent)))
                                                   to (assoc :withheld-proposals (:withheld sent))))
                    experimental)}))))
