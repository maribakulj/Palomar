(ns palomar.docstring-convention-test
  "The source's docstrings and comments say what the code does, in the
   present tense; why it changed, and in which audit or work item, is the
   ADRs' and the CHANGELOG's to say (CONTRIBUTING.md, \"Docstrings and
   comments\")."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]))

(def ^:private reference
  "A reference to an audit finding, a remediation item or a work lot."
  #"post-audit|remediation (?:20\d\d|[A-E]\d)|\baudit S\d|\blots? [A-Z]\d|\((?:[A-E]\d)[,)]")

(deftest no-source-file-cites-an-audit-or-a-lot
  (let [found (for [f     (file-seq (io/file "src"))
                    :when (str/ends-with? (.getName ^java.io.File f) ".clj")
                    [i l] (map-indexed vector (str/split-lines (slurp f)))
                    :when (re-find reference l)]
                (str (.getPath ^java.io.File f) ":" (inc i) ": " (str/trim l)))]
    (is (empty? found) (str/join "\n" found))))
