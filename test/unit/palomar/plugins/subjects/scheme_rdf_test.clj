(ns palomar.plugins.subjects.scheme-rdf-test
  "The RDF view writes a linked subject's scheme as the authority document
   that lists its node: E32_Authority_Document —P71_lists→ node, the E32
   identified by an appellation of the scheme's code (ADR 0107)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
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
       (field "651" " " "0" "a" "Paris (France)")
       (field "650" " " "7" "a" "Climate change" "2" "fast" "0" "(OCoLC)fst01750190")
       (field "655" " " "7" "a" "Detective and mystery fiction." "2" "lcgft")
       "</record></collection>"))

(defn- out [to] (convert/convert {:from :marc21 :to to :source record}))

(defn- triples [doc]
  (set (map (fn [[s p o]] [(or (:iri s) s) (or (:iri p) p) (or (:iri o) (:lit o))]) (nt/parse doc))))

(defn- node-of
  "The node identified by the appellation whose string is `label`."
  [ts label]
  (let [as (set (keep (fn [[s p o]] (when (and (= (str crm "P190_has_symbolic_content") p) (= label o)) s)) ts))]
    (set (keep (fn [[s p o]] (when (and (= (str crm "P1_is_identified_by") p) (as o)) s)) ts))))

(defn- lists [ts scheme]
  (set (for [d (node-of ts scheme)
             :when (contains? ts [d T (str crm "E32_Authority_Document")])
             [s p o] ts :when (and (= d s) (= (str crm "P71_lists") p))]
         o)))

(deftest a-subject-s-scheme-lists-its-node
  (let [ts (triples (:output (out :ntriples)))]
    (testing "a scheme of the second indicator"
      (is (= #{"http://id.loc.gov/authorities/subjects/sh85051403" (first (node-of ts "Paris (France)"))}
             (lists ts "lcsh"))))
    (testing "a scheme of $2, a topic and a form"
      (is (= (node-of ts "Climate change") (lists ts "fast")))
      (is (= (node-of ts "Detective and mystery fiction.") (lists ts "lcgft"))))
    (testing "one authority document per scheme"
      (is (= 1 (count (node-of ts "lcsh")))))))

(deftest the-view-no-longer-reports-the-scheme-lost
  (let [lost (set (keep #(when (= :canon/subject-scheme (get-in % [:detail :loss/source-field])) (get-in % [:detail :loss/value]))
                        (:loss (convert/export-records :ntriples (:records (convert/to-wemi :marc21 {} record)) {}))))]
    (is (seq (:loss (convert/export-records :ntriples (:records (convert/to-wemi :marc21 {} record)) {}))) "the view still reports what it does not say")
    (is (empty? lost))))

(deftest the-audit-finds-it-faithful-and-the-vocabulary-holds
  (doseq [to [:ntriples :turtle :jsonld]]
    (testing (name to)
      (is (= :faithful (fidelity/verdict (fidelity/audit {:from :marc21 :to to :source record}))))))
  (let [sch (onto/with (onto/schema onto/vendored) onto/prov-o)]
    (doseq [to [:ntriples :crm :crm-only]]
      (testing (str (name to) " respects CRM's domains and ranges")
        (let [ts (for [[s p o] (nt/parse (:output (out to)))] [(nt/term-key s) (:iri p) o])]
          (is (some #(str/ends-with? (str (:iri (nth % 2))) "E32_Authority_Document") ts))
          (is (empty? (onto/violations sch ts))))))))
