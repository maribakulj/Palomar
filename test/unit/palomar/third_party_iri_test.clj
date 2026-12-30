(ns palomar.third-party-iri-test
  "No node of a record's own is named by an IRI built from its source
   record's ARK (ADR 0158). In data.bnf.fr, `http://data.bnf.fr/ark:/12148/cb…`
   is a `skos:Concept`, the BnF's description, whose `foaf:focus` is the
   thing (`#about`): naming the Manifestation, a Work, an Expression or a
   Place by it types the BnF's concept as what Palomar describes, and
   publishes Palomar's inferences under the BnF's IRI. The node is
   Palomar's own; the ARK the source states stays an identifier of it."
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

(def ^:private ng
  (slurp "test/fixtures/documentary/intermarc-ng/examples/fleurs-du-mal-oemi.xml"))

(defn- out [from to src] (:output (convert/convert {:from from :to to :source src})))

(deftest no-node-is-named-by-a-built-iri
  (doseq [[from src] [[:intermarc intermarc] [:intermarc-ng ng]]
          to [:ntriples :crm :crm-only :linked-art]]
    (testing [from to]
      (is (not (str/includes? (out from to src) "data.bnf.fr/ark:")) "no data.bnf.fr IRI is written"))))

(deftest the-stated-ark-stays-an-identifier
  (testing "INTERMARC: the 003 the record states"
    (let [doc    (json/read-str (first (str/split-lines (out :intermarc :linked-art intermarc))))
          idents (keep #(when (= "Identifier" (get % "type")) (get % "content")) (get doc "identified_by"))]
      (is (not (str/starts-with? (get doc "id") "http://data.bnf.fr/")))
      (is (some #{"http://catalogue.bnf.fr/ark:/12148/cb33721835h"} idents))))
  (testing "INTERMARC-NG: each entity record's ARK, on its node"
    (let [nt (out :intermarc-ng :ntriples ng)]
      (doseq [ark ["ark:/12148/cb11947964w" "ark:/12148/cb11947965v" "ark:/12148/cb44496975d" "ark:/12148/cb11933776c"]]
        (is (str/includes? nt (str "\"" ark "\"")) ark)))))

(deftest faithful
  (doseq [[from src] [[:intermarc intermarc] [:intermarc-ng ng]]
          to [:ntriples :linked-art]]
    (testing [from to]
      (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src})))))))
