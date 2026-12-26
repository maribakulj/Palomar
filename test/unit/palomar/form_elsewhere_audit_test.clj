(ns palomar.form-elsewhere-audit-test
  "A value the export does not write in its field, whose string the output
   still carries because the record states it in another field too, is
   accounted for by the loss of its field even when the re-import cannot
   place that other field: a uniform title \"Songs.\" not written by Dublin
   Core, while the genre \"Songs.\" is written as `dc:type` (ADR 0143)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc [& fields]
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000ccm a2200000 i 4500</leader><controlfield tag=\"001\">r1</controlfield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Spovidʹ</subfield></datafield>"
       (apply str (for [[tag i1 i2 & sfs] fields]
                    (str "<datafield tag=\"" tag "\" ind1=\"" i1 "\" ind2=\"" i2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
                         "</datafield>")))
       "</record>"))

(defn- audit [xml to mutate]
  (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} xml)
        real @#'convert/exporters]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [r] (comp mutate r)))]
      (fid/audit-record to (first records) ingest))))

(defn- add-type [s]
  (str/replace s "</metadata>" "  <dc:type>Songs.</dc:type>\n</metadata>"))

(deftest a-uniform-title-not-written-beside-a-form-of-that-string
  (testing "the uniform title is not written; the genre of the same string is"
    (let [a (audit (marc ["240" "1" "0" "a" "Songs."]
                         ["655" " " "7" "a" "Songs." "2" "lcgft"])
                   :dc identity)]
      (is (= [] (:unaccounted (:roles a))))
      (is (= :faithful (fid/verdict a)))))
  (testing "the real record: LoC 21898349, 240 Songs. and 655 Songs."
    (let [a (audit (slurp "test/fixtures/campaign/loc-21898349.xml") :dc identity)]
      (is (= [] (:unaccounted (:roles a))))
      (is (= :faithful (fid/verdict a))))))

(deftest the-string-written-without-the-other-field-is-still-flagged
  (testing "no genre states \"Songs.\": a dc:type of it writes the uniform title in the wrong field"
    (let [a (audit (marc ["240" "1" "0" "a" "Songs."]
                         ["655" " " "7" "a" "Scores." "2" "lcgft"])
                   :dc add-type)]
      (is (= [{:predicate :canon/uniform-title :value "Songs."}] (:unaccounted (:roles a))))
      (is (not= :faithful (fid/verdict a))))))
