(ns palomar.blank-value-test
  "A source value made of white space only, of whatever kind, is no value:
   no canonical agent, note or subject is read from it, and no target
   writes one (ADR 0096). A value's white space at its edges is noise,
   the no-break and zero-width kinds included."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.transforms :as tx]))

(defn- dc [space]
  (str "<oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\""
       " xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:identifier>x1</dc:identifier><dc:title>T</dc:title>"
       "<dc:creator>" space "</dc:creator><dc:subject>" space "</dc:subject>"
       "<dc:description>" space "</dc:description><dc:subject>S</dc:subject></oai_dc:dc>"))

(def ^:private spaces
  {"ASCII spaces" "  " "an em space" "\u2003" "a no-break space" "\u00a0"
   "a zero-width space" "\u200b" "a zero-width joiner" "\u200d" "a direction mark" "\u200e"
   "a word joiner" "\u2060" "a byte-order mark" "\ufeff" "a soft hyphen and a space" "\u00ad " "a narrow no-break space and a tab" "\u202f\t"})

(defn- canonical [record p]
  (keep #(when (and (= p (:predicate %)) (string? (:value %))) (:value %)) (:assertions record)))

(deftest a-blank-value-is-read-as-no-value
  (doseq [[label space] spaces]
    (testing label
      (let [r (first (:records (convert/to-wemi :dc {:record-id :rec/x1} (dc space))))]
        (is (empty? (canonical r :canon/agent)))
        (is (empty? (canonical r :canon/note)))
        (is (= ["S"] (canonical r :canon/subject)))))))

(deftest a-blank-value-leaves-every-target-faithful
  (doseq [[label space] spaces
          to [:mods :dc :ntriples :linked-art]]
    (testing (str label " to " to)
      (is (= :faithful (fid/verdict (fid/audit {:from :dc :opts {:record-id :rec/x1} :to to
                                                :source (dc space) :export {:with-proposals? false}})))))))

(defn- marc [space]
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"0\"><subfield code=\"a\">" space "</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"0\"><subfield code=\"a\">Cats</subfield><subfield code=\"x\">" space "</subfield></datafield>"
       "<datafield tag=\"653\" ind1=\" \" ind2=\" \"><subfield code=\"a\">" space "</subfield></datafield></record>"))

(deftest a-blank-subject-field-is-no-subject
  (doseq [[label space] spaces]
    (testing label
      (is (= ["Cats"] (canonical (first (:records (convert/to-wemi :marc21 {} (marc space)))) :canon/subject)))
      (is (= 1 (count (re-seq #"<topic>" (:output (convert/convert {:from :marc21 :to :mods :source (marc space)}))))))
      (is (= 1 (count (re-seq #"tag=\"65[03]\"" (:output (convert/convert {:from :marc21 :to :marc21 :source (marc space)}))))))
      (doseq [to [:mods :dc :marc21 :ntriples :linked-art]]
        (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source (marc space) :export {:with-proposals? false}})))
            (name to))))))

(deftest trim-takes-every-kind-of-space-from-the-edges
  (let [trim (:trim tx/core-transforms)]
    (is (= "Marchand d'Amiens" (trim "\u200bMarchand d'Amiens\u200b")))
    (is (= "a\u00a0b" (trim "\u00a0a\u00a0b\u202f")))
    (is (nil? (trim "\u00a0")))
    (is (nil? (trim "   ")))
    (is (= "\u200eשלום\u200f" (trim "\u200eשלום\u200f ")) "a direction mark beside text is the text's")))

(deftest a-value-with-a-no-break-space-at-its-edge-stays-faithful
  (let [src (str "<oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\""
                 " xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                 "<dc:identifier>x1</dc:identifier><dc:title>La contradiction\u00a0</dc:title>"
                 "<dc:subject>obesity\u00a0</dc:subject><dc:subject>\u00a0Europe</dc:subject></oai_dc:dc>")]
    (doseq [to [:mods :dc :ntriples :linked-art]]
      (testing (str "to " to)
        (is (= :faithful (fid/verdict (fid/audit {:from :dc :opts {:record-id :rec/x1} :to to
                                                  :source src :export {:with-proposals? false}}))))))))
