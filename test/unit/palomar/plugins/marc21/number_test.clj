(ns palomar.plugins.marc21.number-test
  "A MARC21 number field's `$a` is an identifier of the resource (ADR 0105):
   015 national bibliography number, 016 national agency control number,
   017 copyright or legal deposit number, 025 overseas acquisition number,
   028 publisher or distributor number, 030 CODEN, 032 postal
   registration number, 037 stock number. Its source (`$2`, `$b`) is no
   identifier."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private record
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cjm a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">1208023829</controlfield>"
       (field "015" " " " " "a" "25,N03" "2" "dnb")
       (field "016" "7" " " "2" "DE-101" "a" "1208023829")
       (field "016" "7" " " "a" "016545965" "2" "Uk")
       (field "017" " " " " "a" "PA0002080494" "b" "U.S. Copyright Office")
       (field "025" " " " " "a" "I-E-2024356103")
       (field "028" "0" "2" "a" "HSS-1032" "b" "History")
       (field "030" " " " " "a" "URHIFV")
       (field "032" " " " " "a" "986080" "b" "USPS")
       (field "037" " " " " "a" "B0010965-09" "b" "Midwest Tape")
       (field "037" " " " " "b" "Library of Congress -- New Delhi Overseas Office")
       (field "245" "1" "0" "a" "History.")
       "</record></collection>"))

(defn- identifiers [source]
  (let [r (first (:records (convert/to-wemi :marc21 {} source)))]
    (set (keep #(when (and (= :canon/identifier (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))))

(deftest a-number-field-s-a-is-an-identifier
  (is (= #{"1208023829" "25,N03" "016545965" "PA0002080494" "I-E-2024356103" "HSS-1032" "URHIFV" "986080" "B0010965-09"}
         (identifiers record))))

(deftest every-target-writes-them-faithfully
  (doseq [to [:dc :mods]]
    (testing (str "marc21 → " (name to))
      (let [out (:output (convert/convert {:from :marc21 :to to :source record}))]
        (is (str/includes? out "HSS-1032"))
        (is (not (str/includes? out ">History<")))
        (is (not (str/includes? out "USPS"))))))
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (testing (str "marc21 → " (name to) " is faithful")
      (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source record})))))))
