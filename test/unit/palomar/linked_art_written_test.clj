(ns palomar.linked-art-written-test
  "The Linked Art view reports no loss of what its document writes (ADR
   0094): a title written as a Name, a date on a time-span, an agent as a
   Person or Group, an identifier as an Identifier, and a native field
   written through the canonical fact read from the same source field. What
   the document does not write stays reported."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [clojure.walk :as walk]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.lrmoo.linked-art :as la]))

(def ^:private marc
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">w1</controlfield>"
       "<datafield tag=\"020\" ind1=\" \" ind2=\" \"><subfield code=\"a\">9783819277269</subfield></datafield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Muster, Anna</subfield><subfield code=\"4\">aut</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Kaffee</subfield></datafield>"
       "<datafield tag=\"264\" ind1=\" \" ind2=\"1\"><subfield code=\"a\">Köln</subfield><subfield code=\"b\">Lübbe</subfield><subfield code=\"c\">2021</subfield></datafield>"
       "<datafield tag=\"300\" ind1=\" \" ind2=\" \"><subfield code=\"a\">200 Seiten</subfield></datafield>"
       "<datafield tag=\"653\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Bohne</subfield></datafield>"
       "</record></collection>"))

(defn- record [] (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} marc)] [(first records) ingest]))

(defn- reported [r]
  (into #{} (keep #(when (= :export (dx/loss-edge %)) (dx/loss-source-field %))) (la/export-losses r)))

(deftest the-view-reports-no-loss-of-what-it-writes
  (let [[r ingest] (record)
        lost (reported r)]
    (doseq [p [:canon/title :canon/date :marc21/f245_a :marc21/f100_a :marc21/f020_a :marc21/f264_b :marc21/f264_c :marc21/f653_a]]
      (testing (str p) (is (not (contains? lost p)))))
    (is (not (contains? lost :marc21/f300_a)) "the extent is a statement (ADR 0198)")
    (is (contains? lost :marc21/leader) "a field the view does not write stays reported")
    (is (= :faithful (fid/verdict (fid/audit-record :linked-art r ingest {:with-proposals? false}))))))

(deftest a-value-the-document-does-not-write-stays-reported
  (let [[r _] (record)
        real la/documents
        ;; the document no longer writes the title: no Name holds "Kaffee"
        strip (fn [docs] (walk/postwalk #(if (and (string? %) (str/includes? % "Kaffee")) "x" %) docs))]
    (with-redefs [la/documents (fn [rec] (strip (real rec)))]
      (let [lost (reported r)]
        (is (contains? lost :canon/title))
        (is (contains? lost :marc21/f245_a))
        (is (not (contains? lost :marc21/f020_a)) "what is still written stays unreported")))))

(def ^:private dc
  (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:identifier>hal-00999999</dc:identifier><dc:title>Kaffee</dc:title>"
       "<dc:creator>Muster, Anna</dc:creator><dc:description>200 Seiten</dc:description></metadata>"))

(deftest a-dc-element-is-the-source-field-of-its-twin
  ;; a DC fact carries no fragment, only its element's selector: the
  ;; canonical fact read from the same element is its twin
  (let [{:keys [records ingest]} (convert/to-wemi :dc {:record-id :dc/w1} dc)
        r (first records)]
    (doseq [to [:ntriples :linked-art]]
      (testing (name to)
        (let [{:keys [loss]} (convert/export-records to [r] {})
              lost (into #{} (keep #(when (= :export (dx/loss-edge %)) (dx/loss-source-field %))) loss)
              a    (fid/audit-record to r ingest {:with-proposals? false})]
          (is (not (contains? lost :dc/identifier)))
          (is (not (contains? lost :dc/title)))
          (is (= :faithful (fid/verdict a))))))
    (is (not (contains? (set (map ffirst (:lost-fields (fid/audit-record :ntriples r ingest {:with-proposals? false}))))
                        :dc/identifier))
        "the RDF audit counts the element present through its twin")))

(def ^:private dc-lang
  (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>Le climat</dc:title><dc:subject xml:lang=\"en\">Climate change</dc:subject></metadata>"))

(deftest a-subject-s-language-is-read-from-its-heading-s-tag
  ;; its `xml:lang` is written through the subject's language, which the
  ;; view writes as the heading's tag: no loss is reported, so the audit
  ;; must find the tag, and flag a heading written without it
  (let [{:keys [records ingest]} (convert/to-wemi :dc {:record-id :dc/l1} dc-lang)
        r    (first records)
        real (var-get #'convert/exporters)]
    (is (str/includes? (:output (convert/export-records :ntriples [r] {})) "\"Climate change\"@en"))
    (is (= :faithful (fid/verdict (fid/audit-record :ntriples r ingest {:with-proposals? false}))))
    (with-redefs [convert/exporters (update-in real [:ntriples :render]
                                               (fn [render] (comp #(str/replace % "\"Climate change\"@en" "\"Climate change\"") render)))]
      (is (= :flagged (fid/verdict (fid/audit-record :ntriples r ingest {:with-proposals? false})))))))
