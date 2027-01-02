(ns palomar.marcxchange-identity-test
  "What identifies a MARCXChange record: its ARK, else its 001 in the
   agency that issued it (ADR 0182). Two different records share no id."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- cf [tag v] (str "<mxc:controlfield tag=\"" tag "\">" v "</mxc:controlfield>"))

(defn- df [tag ind2 code v]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\"><mxc:subfield code=\"" code "\">" v "</mxc:subfield></mxc:datafield>"))

(defn- rec [id & fields]
  (str "<mxc:record" (when id (str " id=\"" id "\"")) " type=\"Bibliographic\"><mxc:leader>     cam  22        450 </mxc:leader>"
       (apply str fields) (df "200" " " "a" "Titre") (df "245" " " "a" "Titre") "</mxc:record>"))

(defn- coll [& rs] (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">" (apply str rs) "</mxc:collection>"))

(defn- records [from & rs] (:records (convert/to-wemi from {} (apply coll rs))))

(defn- id-of [from r] (:id (first (records from r))))

(def ^:private bnf-003 "http://catalogue.bnf.fr/ark:/12148/cb304403926")

(deftest a-record-of-no-ark-is-converted-by-its-001
  (doseq [from [:unimarc :intermarc]
          :let [src (coll (rec nil (cf "001" "ABC123")))
                r   (convert/convert {:from from :to :dc :source src})]]
    (testing from
      (is (= 1 (:records r)))
      (is (empty? (:unidentified r)))
      (is (= (keyword (name from) "rABC123") (id-of from (rec nil (cf "001" "ABC123")))))
      (is (= "ABC123" (:source (first (records from (rec nil (cf "001" "ABC123")))))) "its source is said")
      (is (str/includes? (:output r) "<dc:identifier>ABC123</dc:identifier>"))
      (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
        (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src}))) (name to))))))

(deftest a-bnf-record-has-one-id-with-and-without-the-attribute
  (let [fields [(cf "001" "FRBNF304403920000003") (cf "003" bnf-003)]]
    (doseq [from [:unimarc :intermarc] id ["ark:/12148/cb304403926" nil "rec-1"]]
      (let [r (first (records from (apply rec id fields)))]
        (is (= :bnf/cb304403926 (:id r)) (pr-str from id))
        (is (= "ark:/12148/cb304403926" (:source r)) (pr-str from id))))))

(deftest two-records-share-no-id
  (testing "one 001 issued by two agencies"
    (is (= 2 (count (into #{} (map #(id-of :unimarc (rec nil (cf "001" "12") (df "801" "3" "b" %)))) ["Rouen, BM" "OCoLC"])))))
  (testing "the agency is that of the last function, whatever the order of the 801s"
    (is (= (id-of :unimarc (rec nil (cf "001" "12") (df "801" "3" "b" "Rouen, BM")))
           (id-of :unimarc (rec nil (cf "001" "12") (df "801" "3" "b" "Rouen, BM") (df "801" "0" "b" "FR-751131015"))))))
  (testing "a record copied from the BnF by another library, with its 003 kept"
    (is (not= :bnf/cb304403926 (id-of :unimarc (rec nil (cf "001" "12") (cf "003" bnf-003))))))
  (testing "an id attribute that is no ARK is local to its document"
    (is (= (id-of :unimarc (rec "rec1" (cf "001" "A1"))) (id-of :unimarc (rec "rec2" (cf "001" "A1")))))
    (is (not= (id-of :unimarc (rec "rec1" (cf "001" "A1"))) (id-of :unimarc (rec "rec1" (cf "001" "B2"))))))
  (testing "one ARK name under two naming authorities"
    (is (not= (id-of :unimarc (rec "ark:/67375/cb1")) (id-of :unimarc (rec "ark:/12148/cb1")))))
  (testing "control numbers that a slug would merge"
    (is (not= (id-of :unimarc (rec nil (cf "001" "a 1"))) (id-of :unimarc (rec nil (cf "001" "a-1"))))))
  (testing "two different records of one unqualified 001 in one conversion: neither is written (ADR 0127)"
    (is (= 0 (:records (convert/convert {:from :unimarc :to :dc
                                         :source (coll (rec nil (cf "001" "7")) (rec nil (cf "001" "7") (df "300" " " "a" "Autre")))}))))))

(deftest a-record-of-neither-is-not-converted
  (doseq [id [nil "rec1"]]
    (let [r (convert/convert {:from :unimarc :to :dc :source (coll (rec id) (rec nil (cf "001" "1")))})]
      (is (= 1 (:records r)))
      (is (= [1] (mapv :at (:unidentified r)))))))
