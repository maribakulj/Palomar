(ns palomar.whole-name-test
  "Reconciliation compares whole headings (ADR 0211): a numeration, a
   generation or a subordinate unit tells two agents apart."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.agent-dates :as dates]
            [palomar.agent-match :as fs]
            [palomar.api :as api]
            [palomar.plugins.authorities :as authorities]))

(defn- marc21 [& fields]
  (:records
   (api/pivot :marc21 {}
              (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\">"
                   (apply str (map-indexed
                               (fn [i [tag & sfs]]
                                 (str "<record><leader>01142cam a2200301 a 4500</leader><controlfield tag=\"001\">r" i "</controlfield>"
                                      "<datafield tag=\"" tag "\" ind1=\"1\" ind2=\" \">"
                                      (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
                                      "</datafield><datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">T" i "</subfield></datafield></record>"))
                               fields))
                   "</collection>"))))

(defn- entry [label kind & [dts]]
  (cond-> {:id (str "http://example.org/" (str/replace label #"\W" "_")) :label label :variants [] :entity-type kind}
    dts (assoc :dates (dates/parse-life-dates dts))))

(def ^:private louis ["100" "a" "Louis" "b" "XIV," "c" "King of France"])
(def ^:private king ["100" "a" "King, Martin Luther," "c" "Sr."])
(def ^:private tribunat ["110" "a" "France." "b" "Tribunat"])

(defn- proposed
  "The labels each engine proposes for `field` against `pool`, outright or not."
  [engine field pool]
  (let [r (api/reconcile (marc21 field) pool {:engine engine})]
    (set (map :authority-label (case engine :historical (:proposals r) (mapcat :proposals (:decisions r)))))))

(deftest a-namesake-of-another-designation-is-never-proposed
  (doseq [engine [:historical :probabilistic]]
    (testing (name engine)
      (is (= #{"Louis XIV"} (proposed engine louis [(entry "Louis XV" "person") (entry "Louis XIV" "person")])))
      (is (= #{"King, Martin Luther, Sr."}
             (proposed engine king [(entry "King, Martin Luther, Jr." "person") (entry "King, Martin Luther, Sr." "person")])))
      (is (= #{"France. Tribunat"}
             (proposed engine tribunat [(entry "France" "corporateBody") (entry "France. Assemblée nationale" "corporateBody")
                                        (entry "France. Tribunat" "corporateBody")])))
      (testing "a king is not the one person the pool knows by his first name alone"
        (is (empty? (filter #(= :propose (:decision %))
                            (:decisions (api/reconcile (marc21 louis) [(entry "Louis" "person" "1710-1774")] {:engine engine}))))))))
  (testing "two units of one body are two clusters"
    (is (= 2 (count (:clusters (api/reconcile-clusters (marc21 tribunat ["110" "a" "France." "b" "Assemblée nationale"])
                                                       [(entry "France" "corporateBody")])))))))

(def ^:private authorities-xml
  (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">"
       (apply str (for [[n sfs] [["10000001" "<mxc:subfield code=\"a\">Louis</mxc:subfield><mxc:subfield code=\"h\">XIV</mxc:subfield><mxc:subfield code=\"e\">roi de France</mxc:subfield>"]
                                 ["10000002" "<mxc:subfield code=\"a\">Louis</mxc:subfield><mxc:subfield code=\"h\">XV</mxc:subfield><mxc:subfield code=\"e\">roi de France</mxc:subfield>"]
                                 ["10000003" "<mxc:subfield code=\"a\">Martin</mxc:subfield><mxc:subfield code=\"m\">Pierre</mxc:subfield><mxc:subfield code=\"e\">graveur</mxc:subfield>"]]]
                    (str "<mxc:record format=\"INTERMARC\" type=\"Authority\" id=\"ark:/12148/cb" n "x\"><mxc:leader>     c0 ap22     n  450 </mxc:leader>"
                         "<mxc:controlfield tag=\"001\">FRBNF" n "0000000</mxc:controlfield>"
                         "<mxc:controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cb" n "x</mxc:controlfield>"
                         "<mxc:datafield tag=\"100\" ind1=\" \" ind2=\" \">" sfs "</mxc:datafield></mxc:record>")))
       "</mxc:collection>"))

(deftest an-intermarc-pool-holds-whole-headings
  (let [es (:entries (authorities/read-pool :intermarc authorities-xml))]
    (is (= ["Louis XIV" "Louis XV" "Martin, Pierre"] (map :label es)) "the numeration in the name, the titles beside it")
    (is (= [["Louis XIV, roi de France"] ["Louis XV, roi de France"] ["Martin, Pierre, graveur"]] (map :headings es)))
    (doseq [engine [:historical :probabilistic]]
      (is (= #{"Louis XIV"} (proposed engine louis es)) (name engine)))
    (testing "two namesakes of other titles are for review, unless their dates agree"
      (let [d (fn [& sfs] (first (:decisions (api/reconcile (marc21 (into ["100" "a" "Martin, Pierre,"] sfs)) es {:engine :probabilistic}))))]
        (is (= [:review :other-titles] ((juxt :decision (comp :review-reason first :proposals)) (d "c" "photographe"))))
        (is (= :propose (:decision (d "c" "graveur"))))
        (is (= :propose (:decision (d))))))))

(defn- are-designations [m]
  (doseq [[whole [entry d]] m] (is (= d (fs/designation whole entry)) whole)))

(deftest a-heading-says-what-it-adds-to-a-name
  (testing "its name apart"
    (are-designations
     {"Louis XIV, King of France"      ["Louis" {:ordinal 14 :titles #{"king" "france"}}]
      "Humbelot, Jean-Baptiste I"      ["Humbelot, Jean-Baptiste" {:ordinal 1}]
      "King, Martin Luther, Sr."       ["King, Martin Luther," {:generation :elder}]
      "Dumas, Alexandre, fils"         ["Dumas, Alexandre" {:generation :younger}]
      "Verne, Jules"                   ["Verne, Jules" {}]}))
  (testing "as one string"
    (are-designations
     {"Louis XIV, King of France"      [nil {:ordinal 14}]
      "Davis, John III"                [nil {:ordinal 3}]
      "King, Martin Luther, Jr., 1929" [nil {:generation :younger}]
      "Smith, John V"                  [nil {}] ; an initial
      "Li, Xi"                         [nil {}]
      "Marx, Karl"                     [nil {}]})))
