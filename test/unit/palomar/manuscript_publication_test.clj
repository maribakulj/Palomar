(ns palomar.manuscript-publication-test
  "A manuscript is not published, and a publication stays one through MARC
   21 (ADR 0137): a UNIMARC manuscript's 210 states no publication, and a
   publication of a record written as unpublished is a 264 of second
   indicator 1, not the 260 that dates its creation."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.events :as events]))

(defn- unimarc [type]
  (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbm1\" type=\"Bibliographic\">"
       "<mxc:leader>     c" type "m  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFm1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Motet</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"210\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"d\">[Entre 1680 et 1700]</mxc:subfield></mxc:datafield></mxc:record>"))

(defn- marc [type]
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000c" type "m a2200000 i 4500</leader><controlfield tag=\"001\">p1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Letters</subfield></datafield>"
       "<datafield tag=\"264\" ind1=\" \" ind2=\"1\"><subfield code=\"b\">[publisher not identified],</subfield><subfield code=\"c\">[18--?]</subfield></datafield></record>"))

(defn- wemi [from src] (convert/to-wemi from {} src))

(defn- dates [r]
  (let [role (into {} (for [a (:assertions r) :when (= :canon/role (:predicate a))] [(:subject a) (:value a)]))]
    (set (for [a (:assertions r) :when (and (= :canon/date (:predicate a)) (string? (:value a)))] [(:value a) (role (:subject a))]))))

(defn- faithful? [from src to]
  (let [{:keys [records ingest]} (wemi from src)]
    (= :faithful (fid/verdict (fid/audit-record to (first records) ingest)))))

(defn- out [from to src] (:output (convert/convert {:from from :to to :source src})))

(deftest a-unimarc-manuscript-states-no-publication
  (testing "manuscript music: the 210 $d dates no stated event, and no publication is made"
    (let [r (first (:records (wemi :unimarc (unimarc "d"))))]
      (is (= #{["[Entre 1680 et 1700]" :unspecified]} (dates r)))
      (is (not-any? #{:publication} (vals (events/kinds r))))
      (is (not (str/includes? (out :unimarc :mods (unimarc "d")) "dateIssued")))))
  (testing "printed music: a publication, as before"
    (is (= #{["[Entre 1680 et 1700]" nil]} (dates (first (:records (wemi :unimarc (unimarc "c"))))))))
  (testing "every target's output of the manuscript is faithful"
    (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
      (is (faithful? :unimarc (unimarc "d") to) (str to)))))

(deftest a-publication-of-an-unpublished-type-stays-a-publication
  (testing "a 264 _1 states a publication, whatever Leader/06 says"
    (let [r (first (:records (wemi :marc21 (marc "t"))))]
      (is (= #{["[18--?]" nil]} (dates r)))
      (is (some #(= :publisher (:role %)) (agents/occurrences r)))))
  (testing "MARC 21 writes it in a 264 _1, not in the 260 that dates a creation"
    (let [x (out :marc21 :marc21 (marc "t"))]
      (is (re-find #"tag=\"264\" ind1=\" \" ind2=\"1\"" x) x)
      (is (not (str/includes? x "tag=\"260\"")) x)))
  (testing "every target's output is faithful"
    (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
      (is (faithful? :marc21 (marc "t") to) (str to)))))
