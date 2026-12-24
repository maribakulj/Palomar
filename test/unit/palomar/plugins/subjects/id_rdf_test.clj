(ns palomar.plugins.subjects.id-rdf-test
  "The RDF view writes a linked subject's id that is no IRI as an identifier
   of its node: node —P1_is_identified_by→ E42_Identifier
   —P190_has_symbolic_content→ \"id\" (ADR 0108). An IRI id is the node
   itself (ADR 0075)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.ontology :as onto]
            [palomar.plugins.lrmoo.ntriples :as nt]))

(def ^:private crm "http://www.cidoc-crm.org/cidoc-crm/")
(def ^:private T "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")

(defn- field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private record
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">s1</controlfield>"
       (field "245" "0" "0" "a" "Le livre")
       (field "650" " " "0" "a" "France" "x" "History" "0" "http://id.loc.gov/authorities/subjects/sh85051403")
       (field "650" " " "7" "a" "Climate change" "2" "fast" "0" "(OCoLC)fst01750190")
       "</record></collection>"))

(defn- out [to] (convert/convert {:from :marc21 :to to :source record}))

(defn- triples [doc]
  (set (map (fn [[s p o]] [(or (:iri s) s) (or (:iri p) p) (or (:iri o) (:lit o))]) (nt/parse doc))))

(defn- labelled [ts label]
  (let [as (set (keep (fn [[s p o]] (when (and (= (str crm "P190_has_symbolic_content") p) (= label o)) s)) ts))]
    (set (keep (fn [[s p o]] (when (and (= (str crm "P1_is_identified_by") p) (as o)) s)) ts))))

(defn- identifiers [ts node]
  (set (for [[s p o] ts
             :when (and (= node s) (= (str crm "P1_is_identified_by") p) (contains? ts [o T (str crm "E42_Identifier")]))
             [s2 p2 v] ts :when (and (= o s2) (= (str crm "P190_has_symbolic_content") p2))]
         v)))

(deftest a-subject-s-id-identifies-its-node
  (let [ts (triples (:output (out :ntriples)))
        n  (first (labelled ts "Climate change"))]
    (is (some? n))
    (is (= #{"(OCoLC)fst01750190"} (identifiers ts n)))
    (testing "an IRI id is the node, and no identifier of it"
      (is (empty? (identifiers ts "http://id.loc.gov/authorities/subjects/sh85051403"))))))

(deftest the-view-no-longer-reports-the-id-lost
  (let [loss (:loss (convert/export-records :ntriples (:records (convert/to-wemi :marc21 {} record)) {}))]
    (is (not-any? #(= :canon/subject-id (get-in % [:detail :loss/source-field])) loss))))

(deftest the-audit-finds-it-faithful-and-the-vocabulary-holds
  (doseq [to [:ntriples :turtle :jsonld]]
    (testing (name to)
      (is (= :faithful (fidelity/verdict (fidelity/audit {:from :marc21 :to to :source record}))))))
  (let [sch (onto/with (onto/schema onto/vendored) onto/prov-o)]
    (doseq [to [:ntriples :crm :crm-only]]
      (testing (str (name to) " respects CRM's domains and ranges")
        (let [ts (for [[s p o] (nt/parse (:output (out to)))] [(nt/term-key s) (:iri p) o])]
          (is (empty? (onto/violations sch ts))))))))
