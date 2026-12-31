(ns palomar.plugins.unimarc-214-test
  "A UNIMARC 214 says its event by its second indicator, whose values are not
   a MARC 21 264's: 0 a publication, 1 a production, 2 a distribution, 3 a
   manufacture, 4 a copyright notice (ADR 0181). The event of the graph and
   the date of the floor are read from one table."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.events :as events]
            [palomar.plugins.qualified :as qualified]))

(def ^:private records
  "Per family with a dated field in `events/field-events`, a record whose
   field `tag` has second indicator `ind2` and dates 2020."
  {"unimarc"   (fn [tag ind2 date]
                 (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cb1\" type=\"Bibliographic\">"
                      "<mxc:leader>     cam  22        450 </mxc:leader><mxc:controlfield tag=\"001\">FRBNF1</mxc:controlfield>"
                      "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">T</mxc:subfield></mxc:datafield>"
                      "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\"><mxc:subfield code=\"a\">Paris</mxc:subfield>"
                      "<mxc:subfield code=\"c\">Minard</mxc:subfield><mxc:subfield code=\"" date "\">2020</mxc:subfield></mxc:datafield></mxc:record>"))
   "intermarc" (fn [tag ind2 date]
                 (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cb1\" type=\"Bibliographic\">"
                      "<mxc:leader>00531cam  22000272  45  </mxc:leader><mxc:controlfield tag=\"001\">FRBNF1</mxc:controlfield>"
                      "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">T</mxc:subfield></mxc:datafield>"
                      "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\"><mxc:subfield code=\"" date "\">2020</mxc:subfield></mxc:datafield></mxc:record>"))
   "marc21"    (fn [tag ind2 date]
                 (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">x1</controlfield>"
                      "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield>"
                      "<datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\"><subfield code=\"" date "\">2020</subfield></datafield></record>"))})

(defn- unimarc-214 [ind2] ((records "unimarc") "214" ind2 "d"))

(defn- pivot [from src] (first (:records (convert/to-wemi from {} src))))

(defn- date-events
  "The event of each date of the floor: `:publication` for one of no role."
  [r]
  (map #(or (:coord %) :publication) (distinct (qualified/values r :canon/date :canon/role))))

(deftest the-floor-and-the-graph-read-one-event
  (testing "whatever the family, the field and its indicator: an event the graph makes is the one the floor's date is of, and no other date is a publication's"
    (doseq [[family fields] events/field-events
            [tag spec]      fields
            ind2            ["0" "1" "2" "3" "4" " "]]
      (testing [family tag ind2]
        (let [r    (pivot (keyword family) ((records family) tag ind2 (:date spec)))
              made (set (vals (events/kinds r)))
              read (set (date-events r))]
          (is (= made (into #{} (filter events/event-kinds) read))))))))

(deftest a-214-states-its-event
  (doseq [[ind2 event] {"0" :publication "1" :production "2" :distribution "3" :manufacture " " :unspecified "4" nil}]
    (testing [ind2 event]
      (let [r (pivot :unimarc (unimarc-214 ind2))]
        (is (= (if event [event] []) (date-events r))))
      (is (= (= :publication event) (str/includes? (:output (convert/convert {:from :unimarc :to :mods :source (unimarc-214 ind2)})) "<dateIssued>2020<")))
      (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
        (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to to :source (unimarc-214 ind2)}))) (name to))))))

(deftest the-bnf-s-own-214s-are-read
  (testing "a publisher's 214 of a real record dates a publication in every target that has a date"
    (let [rs (:records (convert/to-wemi :unimarc {} (slurp "test/fixtures/documentary/unimarc/sru/bnf-sru-flaubert-unimarc.xml")))
          r  (first (filter #(= :bnf/cb46738195v (:id %)) rs))]
      (is (= #{:publication} (set (vals (events/kinds r)))) "the printer's 214 of indicator 3 makes no event")
      (is (= ["2021"] (map :value (qualified/values r :canon/date :canon/role))))
      (is (str/includes? (:output (convert/export-records :dc [r] {})) "<dc:date>2021</dc:date>"))
      (is (empty? (agents/with-role r :publisher)) "no UNIMARC imprint gives the floor a publisher"))))
