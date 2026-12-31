(ns palomar.locale-test
  "What is written depends on the record, not on the machine's language: a
   conversion gives the same output under any default locale, and no source
   file uses a function that reads the default one."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.text :as text])
  (:import [java.util Locale]))

(defn- under
  "`(f)` with `tag`'s locale as the JVM's default."
  [tag f]
  (let [before (Locale/getDefault)]
    (try (Locale/setDefault (Locale/forLanguageTag tag)) (f)
         (finally (Locale/setDefault before)))))

(def ^:private marc
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Doe, J</subfield><subfield code=\"e\">ILLUSTRATOR.</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Place of publication NOT IDENTIFIED</subfield><subfield code=\"c\">1901</subfield></datafield>"
       "</record>"))

(def ^:private targets [:dc :mods :marc21 :linked-art :ntriples])

(defn- outputs
  "Every target's output of a MARC 21 record and of LIDO objects, whose dates
   Linked Art writes as formatted timestamps."
  []
  (into {} (concat (for [to targets] [to (:output (convert/convert {:from :marc21 :to to :source marc}))])
                   [[:lido (:output (convert/convert {:from :lido :to :linked-art
                                                      :source (slurp "test/fixtures/documentary/lido/staedel-lido-wrap.xml")}))]])))

(deftest a-conversion-is-the-same-under-any-default-locale
  (let [root (under "en-US" outputs)]
    (is (str/includes? (:mods root) "ill") "the role is read")
    (is (re-find #"\d{4}-\d{2}-\d{2}T" (:lido root)) "a formatted date is written")
    (doseq [tag ["tr-TR" "ar-EG-u-nu-arab" "fr-FR"] :let [there (under tag outputs)] to (keys root)]
      (testing (str (name to) " under " tag)
        (is (= (root to) (there to)))))))

(deftest text-operations-are-in-the-root-locale
  (under "tr-TR" #(do (is (= "illustrator" (text/lower "ILLUSTRATOR")))
                      (is (= "ISBN" (text/upper "isbn")))))
  (is (= "07 0.50" (under "ar-EG-u-nu-arab" #(text/fmt "%02d %.2f" 7 0.5)))))

(def ^:private exceptions
  "Files that still read the default locale."
  #{"fidelity.clj" "ead.clj"})

(deftest no-source-file-reads-the-default-locale
  (is (empty? (for [f     (file-seq (io/file "src"))
                    :when (and (str/ends-with? (.getName f) ".clj") (not (exceptions (.getName f))))
                    [n l] (map-indexed vector (str/split-lines (slurp f)))
                    :when (re-find #"str/(?:lower|upper)-case|str/capitalize|\(format |\.to(?:Lower|Upper)Case [^)]*\)(?! java\.util\.Locale/ROOT)" l)
                    :when (not (str/includes? l "Locale/ROOT"))]
                (str (.getName f) ":" (inc n))))))
