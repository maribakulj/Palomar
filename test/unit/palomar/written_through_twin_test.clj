(ns palomar.written-through-twin-test
  "The RDF view writes a source field through the canonical fact it is read
   into (ADR 0092): a 653 keyword is written as a subject, a 245 $a as the
   title on the WEMI entities. The view's loss report does not say such a
   field is lost, and the audit counts it present, not lost; a field the
   view does not write is still lost, and still counted lost."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       (field "100" "1" " " "a" "Doe, Jane," "e" "author.")
       (field "245" "1" "0" "a" "Der Duft des Kaffees")
       (field "264" " " "1" "a" "Berlin" "b" "Verlag" "c" "2020")
       (field "653" " " " " "a" "Kaffee")
       (field "300" " " " " "a" "200 Seiten")
       "</record></collection>"))

(defn- record [] (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} marc)] [(first records) ingest]))

(defn- lost-fields [to]
  (let [[r] (record)]
    (into #{} (keep #(when (= :export (dx/loss-edge %)) (dx/loss-source-field %)))
          (:loss (convert/export-records to [r] {})))))

(deftest the-view-reports-no-loss-of-what-it-writes
  (doseq [to [:ntriples :turtle]]
    (let [lost (lost-fields to)]
      (testing (str to ": a keyword written as a subject, a title on the WEMI entities, a date on a time-span")
        (is (not-any? lost [:marc21/f653_a :marc21/f245_a :marc21/f264_c :canon/title :canon/date])))
      (testing "a field the view does not write is still reported"
        (is (contains? lost :marc21/leader))
        (is (not (contains? lost :marc21/f300_a)) "the extent is a statement (ADR 0198)")))))

(deftest the-audit-counts-a-field-written-through-its-twin-present
  (let [[r ingest] (record)
        a (fid/audit-record :ntriples r ingest {:with-proposals? false})
        lost (into #{} (map first) (keys (:lost-fields a)))]
    (is (= :faithful (fid/verdict a)))
    (is (not-any? lost [:marc21/f653_a :marc21/f245_a :marc21/f264_c]))
    (is (not (contains? lost :marc21/f300_a)) "the extent is a statement (ADR 0198)")
    (is (contains? lost :marc21/leader) "the leader, not written, is still counted lost")))

(deftest a-twin-the-view-does-not-write-writes-nothing
  (let [[r ingest] (record)
        drop-keyword #(str/replace % #"(?m)^.*\"Kaffee\".*$\n?" "")
        real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [:ntriples :render] (fn [render] (comp drop-keyword render)))]
      (is (= :flagged (fid/verdict (fid/audit-record :ntriples r ingest {:with-proposals? false})))
          "the keyword dropped from the graph: neither it nor its twin is written, and no loss says so"))))
