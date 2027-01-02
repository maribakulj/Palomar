(ns palomar.plugins.marc21.leader-test
  "The MARC 21 export's leader (ADR 0081): MARCXML requires one, and its
   type of record (Leader/06) has no value for \"unknown\". The type and the
   bibliographic level are written as the source states them; a record whose
   source states no type the export can read is not written, and the export
   says so and reports every value lost."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.eval.output-invariants :as inv]
            [palomar.fidelity :as fidelity]))

(defn- marc21 [leader]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>" leader "</leader>"
       "<controlfield tag=\"001\">l1</controlfield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Sound of the movies</subfield></datafield>"
       "</record></collection>"))

(def ^:private dc
  (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>Un titre</dc:title><dc:creator>Martin, Jean</dc:creator></metadata>"))

(defn- leader-of [out] (second (re-find #"<leader>([^<]*)</leader>" out)))

(deftest the-leader-says-what-the-source-says
  (let [out (:output (convert/convert {:from :marc21 :to :marc21 :source (marc21 "03096cjm a2200445 a 4500")}))]
    (is (= [] (inv/errors :marc21 out)))
    (is (= "cjm" (subs (leader-of out) 5 8)) "status, type of record, bibliographic level")
    (is (= " a22" (subs (leader-of out) 8 12)) "Unicode, as the output is")
    (is (= "ua " (subs (leader-of out) 17 20)) "encoding level unknown, the cataloguing form the source's: its description is written as it is")))

(deftest a-record-of-no-known-type-is-not-written
  (let [{:keys [output loss]} (convert/convert {:from :dc :to :marc21 :source dc :opts {:record-id :dc/x}})]
    (is (not (str/includes? (str output) "<record")))
    (is (= 1 (get-in loss [:by-edge :export :by-source-field :marc21/leader])))
    (is (= [] (inv/errors :marc21 (str output))))
    (is (= :faithful (fidelity/verdict (fidelity/audit {:from :dc :to :marc21 :source dc :opts {:record-id :dc/x}}))))))

(defn- bnf [fmt leader]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbl1\" type=\"Bibliographic\">"
       "<mxc:leader>" leader "</mxc:leader><mxc:controlfield tag=\"001\">FRBNFl1</mxc:controlfield>"
       "<mxc:datafield tag=\"" (if (= fmt "UNIMARC") "200" "245") "\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Un titre</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- written [from src]
  (some-> (:output (convert/convert {:from from :to :marc21 :source src})) leader-of (subs 6 8)))

(deftest the-bnf-leaders-are-read-through-their-tables
  (testing "UNIMARC record label 6 and 7"
    (is (= "km" (written :unimarc (bnf "UNIMARC" "     nkm  22        450 "))) "two-dimensional graphics")
    (is (= "tm" (written :unimarc (bnf "UNIMARC" "     nbm  22        450 "))) "a manuscript is MARC 21's t")
    (is (= "mm" (written :unimarc (bnf "UNIMARC" "     nlm  22        450 "))) "an electronic resource, a computer file")
    (is (= "om" (written :unimarc (bnf "UNIMARC" "     nmm  22        450 "))) "multimedia is MARC 21's o, as the LoC converts it")
    (is (nil? (written :unimarc (bnf "UNIMARC" "     naa  22        450 "))) "an analytic: of a monograph or of a serial?"))
  (testing "INTERMARC (B) guide 22 and 08"
    (is (= "am" (written :intermarc (bnf "INTERMARC" "     c0 m 22        45a "))) "a printed text, a monograph")
    (is (= "as" (written :intermarc (bnf "INTERMARC" "     c0 s 22        45a "))) "a serial")
    (is (= "rm" (written :intermarc (bnf "INTERMARC" "     c0 m 22        45p "))) "an object")
    (is (= "cm" (written :intermarc (bnf "INTERMARC" "     c0 m 22        45c "))) "music, no manuscript by its 009")
    (is (= "km" (written :intermarc (bnf "INTERMARC" "     c0 m 22        45i "))) "a fixed image, as the BnF converts it")
    (is (nil? (written :intermarc (bnf "INTERMARC" "     c0 m 22        45g "))) "a recording whose content is not stated")
    (is (nil? (written :intermarc (bnf "INTERMARC" "     c0 d 22        45a "))) "an analytic")))
