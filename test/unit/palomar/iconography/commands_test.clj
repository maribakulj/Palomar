(ns palomar.iconography.commands-test
  "`palomar align` and `palomar translate`, as they are typed."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.api :as api]
            [palomar.cli :as cli]))

(def ^:private set-file "test/fixtures/iconography/tables/iconclass-to-aat.sssom.tsv")
(def ^:private table "test/fixtures/iconography/tables/objects.tsv")
(def ^:private ic "test/fixtures/iconography/iconclass")
(def ^:private lido "test/fixtures/documentary/lido/staedel-lido-wrap.xml")

(defn- cli [& args] (cli/run (vec args)))
(defn- translate [& args]
  (apply cli "translate" (concat args ["--mappings" set-file "--from-vocabulary" "iconclass" "--to-vocabulary" "aat"])))
(defn- lines [r] (map #(str/split % #"\t" -1) (str/split-lines (:out r))))

(defn- with-file [text f]
  (let [t (java.io.File/createTempFile "palomar-test" ".tsv")]
    (try (spit t text) (f (str t)) (finally (.delete t)))))

(deftest a-table-is-translated-from-the-command-line
  (let [r (translate table "--from" "table" "--id-column" "REF" "--subject-column" "SUBJECT" "--source-scheme" ic)]
    (is (= 0 (:exit r)))
    (is (= [["001" "25F23(LION)" "exact" "asserted" "http://vocab.getty.edu/aat/4"]
            ["002" "11H(JEROME)" "proposed" "proposed" "http://vocab.getty.edu/aat/5"]
            ["002" "25F23(LION)" "exact" "asserted" "http://vocab.getty.edu/aat/4"]
            ["002" "49C" "unmapped" "" ""]]
           (map #(mapv % [0 1 2 4 5]) (rest (lines r)))))
    (is (str/includes? (:err r) "4 descriptions, 3 distinct concepts, in 2 records; 2 records with a sure answer"))))

(deftest a-document-is-translated-from-the-command-line
  (testing "its records, in the pivot, go on through the other commands"
    (let [r (translate lido "--from" "lido")]
      (is (= 0 (:exit r)))
      (is (= 2 (count (api/read-edn (:out r)))))
      (is (str/includes? (:err r) "translation edge") "what does not carry over is reported")
      (with-file (:out r)
        (fn [f] (is (str/includes? (:out (cli "convert" f "--from" "edn" "--to" "ntriples")) "P62_depicts> <http://vocab.getty.edu/aat/1>"))))))
  (testing "or in a target format, its proposals withheld"
    (let [out (:out (translate lido "--from" "lido" "--to" "ntriples"))]
      (is (str/includes? out "P62_depicts> <http://vocab.getty.edu/aat/1>"))
      (is (not (str/includes? out "> <http://vocab.getty.edu/aat/3>")))))
  (testing "and what the export itself left out or withheld is said"
    (let [err (:err (translate lido "--from" "lido" "--to" "dc"))]
      (is (str/includes? err "export edge"))
      (is (re-find #"withheld: \d+ proposed claim" err))))
  (testing "no translation is within what the V1 guarantees (ADR 0079)"
    (doseq [r [(translate lido "--from" "lido" "--to" "ntriples") (translate lido "--from" "lido")
               (translate table "--from" "table" "--id-column" "REF" "--subject-column" "SUBJECT")]]
      (is (str/includes? (:err r) "outside the V1 perimeter"))))
  (testing "or as the report of its subjects"
    (is (some #(= ["exact" "http://vocab.getty.edu/aat/1"] [(nth % 2) (nth % 5)]) (rest (lines (translate lido "--from" "lido" "--format" "tsv")))))))

(deftest what-translate-cannot-do-it-refuses
  (doseq [[args message] [[[lido "--from" "lido" "--to" "ntriples" "--format" "tsv"] #"give one"]
                          [[lido "--from" "nope"] #"unknown format"]
                          [["missing.xml" "--from" "lido"] #"not found"]
                          [[table "--from" "table"] #"needs --id-column"]
                          [[lido "--from" "lido" "--max-steps" "many"] #"whole number"]]]
    (let [r (apply translate args)]
      (is (= [2 ""] [(:exit r) (:out r)]))
      (is (re-find message (:err r)))))
  (is (re-find #"none of" (:err (cli "translate" lido "--from" "lido" "--mappings" set-file "--from-vocabulary" "iconclass" "--to-vocabulary" "garnier")))))

(deftest a-set-is-checked
  (let [r (cli "align" "check" set-file "--source-scheme" ic)]
    (is (= 1 (:exit r)))
    (is (str/includes? (:out r) "unknown-subject\trow 1\t") "the fixture schedule holds no jewels")
    (is (not (str/includes? (:out r) "row 4")))
    (is (str/includes? (:err r) "5 mappings, 3 decided by a person, 2 that are only proposed")))
  (is (= 0 (:exit (cli "align" "check" set-file))))
  (is (= 2 (:exit (cli "align" "check" table))) "a table that is no SSSOM set is refused"))

(deftest sets-are-made-from-others
  (let [r (cli "align" "invert" set-file "--set" "https://example.org/sets/aat-ic")]
    (is (= 0 (:exit r)))
    (with-file (:out r)
      (fn [f]
        (is (= {:narrow 1 :exact 3 :unspecified 1} (frequencies (map :relation (:mappings (api/read-mappings (slurp f)))))))
        (testing "a chain through the hub, back where it left, says nothing of one concept"
          (is (= [] (:mappings (api/read-mappings (:out (cli "align" "compose" set-file f "--set" "https://example.org/sets/loop"))))))))))
  (is (re-find #"needs --set" (:err (cli "align" "invert" set-file))))
  (is (= 2 (:exit (cli "align" "nope")))))

(deftest candidates-are-written-as-a-set-to-review
  (let [skos (str "<http://example.org/c1> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.w3.org/2004/02/skos/core#Concept> .\n"
                  "<http://example.org/c1> <http://www.w3.org/2004/02/skos/core#prefLabel> \"lion\"@en .\n")
        f    (java.io.File/createTempFile "palomar-test" ".nt")]
    (try
      (spit f skos)
      (let [r (cli "align" "candidates" "--source-scheme" (str f) "--target-scheme" ic "--set" "https://example.org/sets/cand" "--limit" "1")]
        (is (= 0 (:exit r)))
        (is (= ["https://iconclass.org/25F23%28LION%29" :unspecified "semapv:LexicalMatching"]
               ((juxt :object :relation :justification) (first (:mappings (api/read-mappings (:out r))))))))
      (finally (.delete f)))))

(deftest an-import-says-whose-word-its-mappings-are
  (let [f (java.io.File/createTempFile "palomar-test" ".nt")]
    (try
      (spit f "<http://example.org/c1> <http://www.w3.org/2004/02/skos/core#exactMatch> <https://iconclass.org/49C> .\n")
      (let [import (fn [& more] (apply cli "align" "import" (str f) "--to-vocabulary" "iconclass" "--set" "https://example.org/s" more))
            one    (fn [r] ((juxt :relation :justification :authors) (first (:mappings (api/read-mappings (:out r))))))]
        (is (= [:exact "semapv:UnspecifiedMatching" nil] (one (import))))
        (is (= [:exact "semapv:ManualMappingCuration" ["https://orcid.org/0000-0000-0000-0000"]]
               (one (import "--by" "https://orcid.org/0000-0000-0000-0000" "--justification" "semapv:ManualMappingCuration"))))
        (is (= 2 (:exit (import "--justification" "semapv:ManualMappingCuration"))) "nobody's word"))
      (finally (.delete f)))))
