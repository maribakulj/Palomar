(ns palomar.wrapped-name-audit-test
  "A name a source wraps in parentheses, as a 260 $b may transcribe its
   publisher, is written by an event as the events rule cleans it, without
   them (ADR 0114). The audit reads that as the name written, and still
   flags a name altered (ADR 0145)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private record
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">r1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Erzlagerstätten</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Clausthal-Zellerfeld</subfield>"
       "<subfield code=\"b\">(Gesellschaft Deutscher Metallhütten und Bergleute)</subfield><subfield code=\"c\">1972.</subfield></datafield>"
       "</record>"))

(defn- verdict [to mutate]
  (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} record)
        real @#'convert/exporters]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [r] (comp mutate r)))]
      (fid/verdict (fid/audit-record to (first records) ingest)))))

(deftest a-publisher-in-parentheses-is-written-without-them
  (testing "Linked Art names the publisher as the events rule cleans it"
    (let [out (:output (convert/convert {:from :marc21 :to :linked-art :source record}))]
      (is (re-find #"\"Gesellschaft Deutscher Metallh(ü|\\u00fc)tten und Bergleute\"" out) out)
      (is (not (str/includes? out "\"(Gesellschaft")) "its parentheses stand in the transcribed statement only"))
    (is (= :faithful (verdict :linked-art identity))))
  (testing "a name altered is still flagged"
    (is (= :flagged (verdict :linked-art #(str/replace % " und Bergleute\"" "\""))))))
