(ns palomar.retention-test
  "The fields that describe the record or a copy, as each format's own
   documentation names them, and the retention that leaves them out (ADR
   0091)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.retention :as retention]))

(deftest the-record-s-own-fields-are-declared-per-format
  (testing "MARC 21: control number, cataloging source, local fields"
    (is (every? retention/record-field? [:marc21/leader :marc21/f001 :marc21/f005 :marc21/f035_a :marc21/f040_a :marc21/f883_a :marc21/f945_a]))
    (is (not-any? retention/record-field? [:marc21/f008 :marc21/f020_a :marc21/f245_a :marc21/f856_u])
        "008 is about the record and the resource, so descriptive"))
  (testing "UNIMARC: record identifiers, originating source; 100 is mixed"
    (is (every? retention/record-field? [:unimarc/f001 :unimarc/f003 :unimarc/f801_a :unimarc/f852_a]))
    (is (not-any? retention/record-field? [:unimarc/f010_a :unimarc/f100_a :unimarc/f200_a])))
  (testing "INTERMARC: the record numbers the BnF documents; an undocumented 9XX stays descriptive"
    (is (every? retention/record-field? [:intermarc/leader :intermarc/f001 :intermarc/f003 :intermarc/f917_a :intermarc/f998_a]))
    (is (not-any? retention/record-field? [:intermarc/f008 :intermarc/f009 :intermarc/f990_b :intermarc/f245_a])))
  (testing "LIDO: lidoRecID and the record wrap"
    (is (every? retention/record-field? [:lido/rec-id :lido/record-source :lido/record-rights]))
    (is (not-any? retention/record-field? [:lido/title :lido/inventory-number :lido/resource-rights])))
  (testing "a canonical field, or a format with none declared, never is"
    (is (not-any? retention/record-field? [:canon/identifier :canon/title :dc/identifier :mods/identifier]))))

(def ^:private intermarc
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cb1\" type=\"Bibliographic\">"
       "<mxc:leader>00745cam  2200229   45  </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF1</mxc:controlfield>"
       "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Un titre</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"917\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"a\">OPL12</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(deftest the-audit-counts-the-record-s-own-facts-apart
  (let [{:keys [records ingest]} (convert/to-wemi :intermarc {} intermarc)
        a (fid/audit-record :dc (first records) ingest {:with-proposals? false})]
    (is (pos? (:record-checked a)) "the leader, the record number and 917 are checked")
    (is (<= (:record-present a) (:record-checked a)))
    (is (= 1 (get (:lost-fields a) [:intermarc/f917_a :inexpressible])) "each reported value under its field and cause")
    (let [{:keys [raw descriptive]} (retention/retention a)]
      (is (= raw (double (/ (:present a) (:checked a)))))
      (is (= descriptive (double (/ (- (:present a) (:record-present a)) (- (:checked a) (:record-checked a)))))))))

(deftest dublin-core-has-no-element-for-the-record
  (let [{:keys [records]} (convert/to-wemi :intermarc {} intermarc)
        {:keys [loss]} (convert/export-records :dc records {})
        cause (fn [f] (some #(when (= f (dx/loss-source-field %)) (dx/loss-cause %)) loss))]
    (is (= :inexpressible (cause :intermarc/f917_a)) "a record number from a former system")
    (is (= :inexpressible (cause :intermarc/leader)))
    (testing "a descriptive field not read keeps its cause"
      (is (every? #(not= :inexpressible (dx/loss-cause %))
                  (filter #(some-> (dx/loss-source-field %) name (str/starts-with? "f245")) loss))))))
