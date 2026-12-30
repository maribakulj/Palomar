(ns palomar.constructed-values-test
  "A value Palomar builds is not written as one the source states, and a
   node is not typed by what only part of its label names.

   - A data.bnf.fr IRI built from a record's ARK names the Manifestation's
     node, but is no identifier the record states: Linked Art does not
     write it as an `Identifier`. The ARK the record states is written as
     it states it.
   - A subject heading with subdivisions (\"Scotland -- History\") is a
     concept, not the place, person or period its entry element names: its
     node is an `E55_Type`, a Linked Art `Type`, and the entry element's
     kind is reported lost."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private intermarc
  (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">"
       "<mxc:record format=\"Intermarc\" type=\"Bibliographic\" id=\"ark:/12148/cb33721835h\">"
       "<mxc:leader>00000cam  2200000   450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF33721835000000X</mxc:controlfield>"
       "<mxc:controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cb33721835h</mxc:controlfield>"
       "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le titre</mxc:subfield></mxc:datafield>"
       "</mxc:record></mxc:collection>"))

(defn- la-doc [from source]
  (json/read-str (first (str/split-lines (:output (convert/convert {:from from :to :linked-art :source source}))))))

(deftest a-built-iri-is-no-stated-identifier
  (let [doc    (la-doc :intermarc intermarc)
        idents (keep #(when (= "Identifier" (get % "type")) (get % "content")) (get doc "identified_by"))]
    (testing "the node is Palomar's, not named by an IRI built from the ARK (ADR 0158)"
      (is (not (str/starts-with? (get doc "id") "http://data.bnf.fr/"))))
    (testing "but it is not written as an identifier; the ARK the record states is"
      (is (not-any? #(str/starts-with? % "http://data.bnf.fr/") idents))
      (is (some #{"http://catalogue.bnf.fr/ark:/12148/cb33721835h"} idents)))
    (testing "faithful"
      (let [r (first (:records (convert/to-wemi :intermarc {} intermarc)))]
        (is (= :faithful (fid/verdict (fid/audit-record :linked-art r [] {:with-proposals? false}))))))))

(defn- df [tag ind1 ind2 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private subjects
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">s1</controlfield>"
       (df "245" "1" "0" "a" "A history")
       (df "651" " " "0" "a" "Scotland" "x" "History" "v" "Sources")
       (df "651" " " "0" "a" "France")
       (df "600" "1" "0" "a" "Hussein, Saddam," "d" "1937-2006" "v" "Songs and music")
       "</record></collection>"))

(defn- rec [] (first (:records (convert/to-wemi :marc21 {} subjects))))

(deftest a-subdivided-heading-is-a-concept
  (testing "N-Triples: the chain is an E55_Type, the bare place an E53_Place"
    (let [nt    (:output (convert/convert {:from :marc21 :to :ntriples :source subjects}))
          lines (str/split-lines nt)
          ;; the node identified by the appellation whose content starts with `label`
          appel (fn [label] (some #(when (str/includes? % (str "P190_has_symbolic_content> \"" label)) (first (str/split % #" "))) lines))
          node  (fn [label] (let [a (appel label)]
                              (some #(let [[s p o] (str/split % #" ")] (when (and (= o a) (str/includes? p "P1_is_identified_by")) s)) lines)))
          typed (fn [n] (set (keep #(when (and (str/starts-with? % (str n " ")) (str/includes? % "22-rdf-syntax-ns#type"))
                                      (nth (str/split % #" ") 2))
                                   lines)))]
      (is (= #{"<http://www.cidoc-crm.org/cidoc-crm/E55_Type>"} (typed (node "Scotland -- History"))))
      (is (= #{"<http://www.cidoc-crm.org/cidoc-crm/E53_Place>"} (typed (node "France"))))
      (is (= #{"<http://www.cidoc-crm.org/cidoc-crm/E55_Type>"} (typed (node "Hussein, Saddam"))))))
  (testing "Linked Art: a Type, the bare place a Place"
    (let [about (into {} (map (juxt #(get % "_label") #(get % "type"))) (get (la-doc :marc21 subjects) "about"))]
      (is (= "Type" (some (fn [[l t]] (when (str/starts-with? l "Scotland") t)) about)))
      (is (= "Place" (get about "France")))
      (is (= "Type" (some (fn [[l t]] (when (str/starts-with? l "Hussein") t)) about)))))
  (testing "the entry element's kind is reported lost, and each target is faithful"
    (doseq [to [:ntriples :linked-art]]
      (let [a (fid/audit-record to (rec) [] {:with-proposals? false})]
        (is (= :faithful (fid/verdict a)) (str to))))
    (let [losses (:loss (convert/convert {:from :marc21 :to :ntriples :source subjects}))]
      (is (some #{:canon/subject-kind} (:source-fields losses))))))
