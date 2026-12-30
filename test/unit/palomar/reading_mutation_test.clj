(ns palomar.reading-mutation-test
  "An error of reading, not of writing (ADR 0157). The audit compares an
   output with Palomar's reading: a reading that loses what the source's
   own fields still hold is seen, by those fields. A name read as its entry
   element alone (\"Louis\" for 100 `$a Louis $b XIV, $c King of France`)
   leaves the numeration and the title unaccounted for in every target.
   The mutations the audit cannot see by construction (a subject of
   another kind, a qualified date read as firm, a host's title read as the
   resource's) are the oracle's (`dev/oracle/test_compare.py`,
   `ReadingMutations`)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private marc21
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader><controlfield tag=\"001\">m1</controlfield>"
       "<datafield tag=\"100\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">Louis</subfield>"
       "<subfield code=\"b\">XIV,</subfield><subfield code=\"c\">King of France,</subfield><subfield code=\"d\">1638-1715.</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Mémoires</subfield></datafield>"
       "</record></collection>"))

(defn- read-as-entry-element
  "`record` as a reader that keeps a heading's entry element alone would
   give it: every agent named \"Louis\"."
  [record]
  (update record :assertions
          (partial mapv #(cond-> % (and (= :canon/agent (:predicate %)) (string? (:value %))) (assoc :value "Louis")))))

(deftest a-name-read-as-its-entry-element-is-seen
  (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} marc21)
        r (first records)]
    (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
      (testing to
        (is (= :faithful (fid/verdict (fid/audit-record to r ingest))) "the reading as it is")
        (is (= :flagged (fid/verdict (fid/audit-record to (read-as-entry-element r) ingest))) "the mutated reading")))))
