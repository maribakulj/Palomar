(ns palomar.plugins.marc21-subject-control-test
  "Every numeric subfield of a MARC21 subject field is a control subfield,
   not part of the heading: the DNB's `$9 rswk-swf` (a local marker of its
   subject chains) was read into the heading, \"Symboldidaktik rswk-swf\",
   beside the \"Symboldidaktik\" of the same concept (ADR 0100)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private source
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 c 4500</leader>"
       "<controlfield tag=\"001\">1420560026</controlfield>"
       (field "245" "0" "a" "Symbol und Subjekt")
       (field "600" "7" "0" "(DE-588)118568507" "a" "Lacan, Jacques" "d" "1901-1981" "9" "rswk-swf" "2" "gnd")
       (field "650" "7" "0" "(DE-588)4305881-4" "a" "Symboldidaktik" "9" "rswk-swf" "2" "gnd")
       (field "650" "7" "a" "Psychoanalyse" "7" "(dpeaa)DE-101" "2" "gnd")
       "</record></collection>"))

(deftest a-numeric-subfield-is-no-part-of-the-heading
  (let [r  (first (:records (convert/to-wemi :marc21 {} source)))
        hs (set (keep #(when (and (= :canon/subject (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))]
    (is (= #{"Lacan, Jacques 1901-1981" "Symboldidaktik" "Psychoanalyse"} hs))
    (is (not-any? #(str/includes? % "rswk") hs))))

(deftest the-heading-is-written-without-them
  (doseq [to [:mods :dc :ntriples :linked-art]]
    (testing (name to)
      (let [{:keys [output]} (convert/convert {:from :marc21 :to to :source source})]
        (is (not (str/includes? output "rswk-swf")) output))
      (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source source})))))))
