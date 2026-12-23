(ns palomar.rdf-identifier-test
  "The RDF view writes a record's identifiers on its Manifestation, F3
   —P1_is_identified_by→ E42_Identifier —P190_has_symbolic_content→ the
   value (ADR 0093): an ISBN or an LCCN the floor holds is no longer lost in
   RDF, and an identifier dropped from the graph is flagged."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(def ^:private marc
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">i1</controlfield>"
       "<datafield tag=\"010\" ind1=\" \" ind2=\" \"><subfield code=\"a\">2020123456</subfield></datafield>"
       "<datafield tag=\"020\" ind1=\" \" ind2=\" \"><subfield code=\"a\">9783819277269</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Titel</subfield></datafield>"
       "</record></collection>"))

(defn- record [] (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} marc)] [(first records) ingest]))

(def ^:private targets [:ntriples :turtle :jsonld :trig :nquads :crm])

(deftest an-identifier-is-written-on-the-manifestation
  (let [[r ingest] (record)]
    (doseq [to targets]
      (testing (name to)
        (let [{:keys [output loss]} (convert/export-records to [r] {})
              lost (into #{} (keep #(when (= :export (dx/loss-edge %)) (dx/loss-source-field %))) loss)
              a    (fid/audit-record to r ingest {:with-proposals? false})]
          (is (str/includes? output "E42_Identifier"))
          (is (str/includes? output "9783819277269"))
          (is (not-any? lost [:canon/identifier :marc21/f020_a :marc21/f010_a]) "not reported lost")
          (is (= :faithful (fid/verdict a)))
          (is (not-any? #{:canon/identifier :marc21/f020_a :marc21/f010_a} (map ffirst (:lost-fields a)))))))))

(deftest an-identifier-dropped-from-the-graph-is-flagged
  (let [[r ingest] (record)
        real (var-get #'convert/exporters)
        drop-isbn #(str/join "\n" (remove (fn [l] (str/includes? l "9783819277269")) (str/split-lines %)))]
    (with-redefs [convert/exporters (update-in real [:ntriples :render] (fn [render] (comp drop-isbn render)))]
      (is (= :flagged (fid/verdict (fid/audit-record :ntriples r ingest {:with-proposals? false})))))))

(deftest an-identifier-on-the-wrong-node-is-an-invention
  (let [[r ingest] (record)
        real (var-get #'convert/exporters)
        ;; the ISBN's node said to identify the Work instead of the Manifestation
        move #(str/join "\n" (for [l (str/split-lines %)]
                               (if (and (str/includes? l "P1_is_identified_by") (str/includes? l "identifier:"))
                                 (str/replace l #"F3_Manifestation" "F1_Work")
                                 l)))]
    (with-redefs [convert/exporters (update-in real [:ntriples :render] (fn [render] (comp move render)))]
      (is (= :flagged (fid/verdict (fid/audit-record :ntriples r ingest {:with-proposals? false})))))))

(deftest a-re-import-reads-no-identifier-as-a-title
  (let [nt (:output (convert/convert {:from :marc21 :to :ntriples :source marc}))
        {r :record ds :diagnostics} ((requiring-resolve 'palomar.plugins.lrmoo.crm-import/->record) nt :t/r1)]
    (is (some #(= "Titel" (:value %)) (:assertions r)) "the title is read back")
    (is (not-any? #(= "9783819277269" (:value %)) (:assertions r)) "the ISBN is no title of the Manifestation")
    (is (some #(re-find #"P1_is_identified_by" (str (:message %))) ds) "its triples are reported, not read")))
