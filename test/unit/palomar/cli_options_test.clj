(ns palomar.cli-options-test
  "A command refuses an option it does not take (ADR 0174): one ignored in
   silence is one the user believes in."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]))

(def ^:private dc "test/fixtures/documentary/dublin-core/w3c_dc_example1.xml")

(defn- refused [msg args]
  (let [{:keys [exit out err]} (cli/run args)]
    (is (= 2 exit) (str args))
    (is (= "" out) (str args))
    (is (str/includes? (str err) msg) (str args " " err))))

(deftest an-unknown-option-is-refused
  (refused "convert: unknown option --gaurd" ["convert" dc "--from" "dc" "--to" "ntriples" "--gaurd"])
  (refused "convert: unknown option --form" ["convert" dc "--form" "dc" "--to" "ntriples"])
  (testing "so is an option of another command"
    (refused "validate: unknown option --guard" ["validate" dc "--from" "dc" "--guard"])
    (refused "formats: unknown option --from" ["formats" "--from" "dc"])))

(deftest an-option-without-its-value-is-refused
  (refused "convert: --out needs a value" ["convert" dc "--from" "dc" "--to" "ntriples" "--out"])
  (refused "convert: --to needs a value" ["convert" dc "--from" "dc" "--to" "--guard"]))

(deftest an-argument-too-many-is-refused
  (refused "convert: unexpected argument \"other.xml\"" ["convert" dc "other.xml" "--from" "dc" "--to" "ntriples"])
  (refused "reconcile: unexpected argument \"other.xml\"" ["reconcile" dc "other.xml" "--from" "dc"]))

(deftest every-option-the-help-names-is-taken-by-its-command
  (testing "the help and the commands name the same options"
    (let [usage (str/replace (:err (cli/run ["--help"])) "(the EDN IR, --from/--to edn)" "")
          ;; ^ what ir-schema is the schema of, no option of it
          named (fn [c] (->> (str/split-lines usage)
                             (drop-while #(not (str/starts-with? % "Usage:")))
                             (take-while (complement str/blank?))
                             (reduce (fn [[in? acc] l]
                                       (let [in? (if (re-find #"^  palomar " l) (boolean (re-find (re-pattern (str "^  palomar " c "( |$)")) l)) in?)]
                                         [in? (if in? (into acc (map second (re-seq #"--([a-z-]+)" l))) acc)]))
                                     [false #{}])
                             second))]
      (doseq [[c {:keys [options]}] cli/commands]
        (is (empty? (remove options (named c))) c)))))
