(ns palomar.qualifier-loss-audit-test
  "A loss of only a value's qualifier says the value is written (ADR 0135):
   it accounts for the value when the output reads back in its field,
   never for a value moved out of it. Dublin Core writes a publication date
   as a `dc:date` of no event, and says so; a date moved to `dc:coverage` is
   still caught."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private marc
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 a 4500</leader><controlfield tag=\"001\">q1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Titre</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Paris :</subfield><subfield code=\"b\">Gallimard,</subfield><subfield code=\"c\">1957.</subfield></datafield></record>"))

(defn- verdict [mutate]
  (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} marc)
        real @#'convert/exporters]
    (with-redefs [convert/exporters (update-in real [:dc :render] (fn [r] (comp mutate r)))]
      (fid/verdict (fid/audit-record :dc (first records) ingest)))))

(deftest a-qualifier-loss-accounts-only-for-a-value-written-in-its-field
  (testing "the publication date written as a dc:date of no event: faithful, its event declared lost"
    (is (= :faithful (verdict identity))))
  (testing "the same date moved to dc:coverage: flagged, though its event's loss names it"
    (is (= :flagged (verdict #(str/replace % "dc:date" "dc:coverage"))))))
