(ns palomar.plugins.non-sorting-test
  "The non-sorting marks of the MARC family (ADR 0079): MARC 21 marks the
   part of a value that is not sorted with U+0098 and U+009C, UNIMARC with
   U+0088 and U+0089. They are no text: a value is read without them, and
   the sorting instruction they carry is reported lost at import."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]
            [palomar.perimeter :as perimeter]))

(def ^:private marc21
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">d1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Volxem, Susanne \u0098van\u009c</subfield><subfield code=\"4\">aut</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">\u0098Der\u009c Duft des Kaffees</subfield></datafield>"
       "</record></collection>"))

(def ^:private unimarc
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbn1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFn1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">\u0088La \u0089devineresse</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private marks #"[\u0088\u0089\u0098\u009c]")

(deftest a-non-sorting-mark-is-never-written
  (doseq [[from src] [[:marc21 marc21] [:unimarc unimarc]]
          to (sort perimeter/targets)
          :let [out (:output (convert/convert {:from from :to to :source src}))]]
    (testing (str from " -> " to)
      (is (not (re-find marks out)))))
  (testing "the value is read without its marks"
    (is (str/includes? (:output (convert/convert {:from :marc21 :to :dc :source marc21})) "Der Duft des Kaffees"))
    (is (str/includes? (:output (convert/convert {:from :marc21 :to :dc :source marc21})) "Volxem, Susanne van"))
    (is (str/includes? (:output (convert/convert {:from :unimarc :to :dc :source unimarc})) "La devineresse"))))

(deftest the-sorting-instruction-is-reported-lost-at-import
  (let [rec    (first (:records (convert/to-wemi :marc21 {} marc21)))
        losses (filter #(= :import (dx/loss-edge %)) (dx/losses (:diagnostics rec)))]
    (is (= #{:marc21/f245_a :marc21/f100_a} (set (map dx/loss-source-field losses))))
    (is (every? #(= :qualifier (dx/loss-aspect %)) losses)))
  (testing "and the audit finds the record faithful"
    (doseq [[from src] [[:marc21 marc21] [:unimarc unimarc]]
            to [:marc21 :mods :dc :ntriples :linked-art]]
      (is (= :faithful (fidelity/verdict (fidelity/audit {:from from :to to :source src :export {:with-proposals? false}})))
          (str from " -> " to)))))

(def ^:private corrupt
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">c1</controlfield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Dienstschirmm\u0081tze</subfield></datafield>"
       "<datafield tag=\"500\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Inscription : \u00931685\u0094</subfield></datafield>"
       "</record></collection>"))

(def ^:private control #"[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F]")

(deftest a-value-with-a-control-character-is-withheld-not-stated
  ;; a control character with no meaning in the format is a corrupt source
  ;; value: written as is, or without the character, it would state a value
  ;; the source does not give
  (doseq [to (sort perimeter/targets)
          proposals? [false true]
          :let [out (:output (convert/convert {:from :marc21 :to to :source corrupt :with-proposals? proposals?}))]]
    (testing (str to (when proposals? " with proposals"))
      (is (not (re-find control out)))
      (is (not (str/includes? out "Dienstschirmmtze")))))
  (testing "no fact target states it"
    (is (not (str/includes? (:output (convert/convert {:from :marc21 :to :dc :source corrupt})) "Dienstschirm"))))
  (testing "it is reported lost at import, and the audit finds the record faithful"
    (let [rec    (first (:records (convert/to-wemi :marc21 {} corrupt)))
          losses (filter #(= :import (dx/loss-edge %)) (dx/losses (:diagnostics rec)))]
      (is (contains? (set (map dx/loss-source-field losses)) :marc21/f245_a))
      (is (contains? (set (map dx/loss-source-field losses)) :marc21/f500_a)))
    (doseq [to [:marc21 :mods :dc :ntriples :linked-art]]
      (is (= :faithful (fidelity/verdict (fidelity/audit {:from :marc21 :to to :source corrupt :export {:with-proposals? false}})))
          (str to)))))
