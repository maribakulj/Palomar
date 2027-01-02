(ns palomar.plugins.marc21.export-test
  "Round-trip tests (WP-4): MARC21 → canonical floor → MARC21. The real LoC Ray
   Charles record imports, normalises to the floor, and exports back to MARCXML;
   the test pins down what the *pivot* preserves (the bibliographic subset) and
   what it costs (19 native fields the floor never carried, the indicators, and 3
   many-to-one collapses, ADR 0015) — then proves the trip is id-stable and
   idempotent."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.loss-report :as lr]
            [palomar.plugins :as plug]
            [palomar.plugins.mapping :as mapping]
            [palomar.plugins.marc21 :as marc21]
            [palomar.plugins.lrmoo.project :as project]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.marc21.export :as mex]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.runtime :as runtime]))

(def ^:private fixture
  (slurp "test/fixtures/documentary/marc21/marcxml/loc_collection.xml"))

(defn- compiled []
  (let [reg (plug/register plug/empty-registry marc21/plugin)]
    (mapping/compile-mappings (plug/all-mappings reg) (plug/effective-transforms reg))))

(defn- ->canonical
  "Import MARCXML `xml`, return the normalised floor record whose id matches `id`
   (or the first record when `id` is nil), with its statements and its subjects."
  [xml id]
  (let [recs (marc21/ingest xml {})
        rec  (if id (first (filter #(= id (:id %)) recs)) (first recs))]
    (subjects/add-subjects :marc21 (statements/add-statements :marc21 (:record (runtime/run-phase rec (compiled) :normalize))))))

(defn- floor-literals [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value)
       set))

(deftest reconstructs-the-floor-subset-as-marcxml
  (testing "the pivot rebuilds 001 + the mapped bibliographic fields"
    (let [out (mex/->marcxml (->canonical fixture :marc/oDLC-5637241-h2ba4a58a4b))]
      (is (str/includes? out "xmlns=\"http://www.loc.gov/MARC21/slim\""))
      (is (str/includes? out "<controlfield tag=\"001\">5637241</controlfield>"))  ; from :source
      (is (str/includes? out "tag=\"245\""))
      (is (str/includes? out "The Great Ray Charles"))
      (is (str/includes? out "tag=\"700\""))
      (is (str/includes? out "Charles, Ray,"))
      (is (str/includes? out "tag=\"260\""))
      (is (str/includes? out "[1957?]"))
      ;; each number in its own field
      (is (str/includes? out "<datafield tag=\"010\" ind1=\" \" ind2=\" \"><subfield code=\"a\">91758335</subfield>"))
      (is (not (str/includes? out "tag=\"024\"")))
      (testing "the 3 notes come back to their own fields (500/505/511), by :canon/note-kind"
        (is (= 1 (count (re-seq #"tag=\"500\"" out))))
        (is (= 1 (count (re-seq #"tag=\"505\"" out))))
        (is (= 1 (count (re-seq #"tag=\"511\"" out)))))
      (testing "& is XML-escaped"
        (is (str/includes? out "piano &amp; celeste"))))))

(deftest fields-off-the-floor-do-not-survive-the-trip
  (testing "a call number (050) is gone — the floor never carried it; the description (300) and who catalogued the record (040) are not"
    (let [out (mex/->marcxml (->canonical fixture :marc/oDLC-5637241-h2ba4a58a4b))]
      (is (str/includes? out "tag=\"300\""))
      (is (str/includes? out "tag=\"040\""))
      (is (not (str/includes? out "tag=\"050\""))))))

(deftest the-round-trip-is-id-stable-and-idempotent
  (testing "MARC21 -> floor -> MARC21 -> floor -> MARC21: 001 stable, output fixes"
    (let [c1   (->canonical fixture :marc/oDLC-5637241-h2ba4a58a4b)
          out1 (mex/->marcxml c1)
          c2   (->canonical out1 nil)
          out2 (mex/->marcxml c2)]
      (is (= :marc/oDLC-5637241-h2ba4a58a4b (:id c2)))                ; 001 and 003 round-trip the id
      (is (= out1 out2))                              ; stable after the first pass
      (testing "the surviving floor values are unchanged"
        (is (= #{"The Great Ray Charles"} (floor-literals c2 :canon/title)))
        (is (= #{"Charles, Ray," "Atlantic,"} (floor-literals c2 :canon/agent)))
        (is (= #{"91758335" "1259"} (floor-literals c2 :canon/identifier)))))))

(deftest pivot-dropped-fields-excludes-the-reconstructed-001
  (testing "001 round-trips via :source, so it is not a floor-coverage drop"
    (let [canon (->canonical fixture :marc/oDLC-5637241-h2ba4a58a4b)]
      (is (not (contains? (set (mex/pivot-dropped-fields canon)) :marc21/f001)))
      (is (not (contains? (set (mex/pivot-dropped-fields canon)) :marc21/f650_a)))   ; a subject, carried (ADR 0075)
      (is (not (contains? (set (mex/pivot-dropped-fields canon)) :marc21/f300_a)))  ; physical, a statement (ADR 0190)
      (is (contains? (set (mex/pivot-dropped-fields canon)) :marc21/f050_a)))))     ; call number

(deftest the-round-trip-loss-report-quantifies-the-whole-gap
  (testing "5 floor-coverage drops (import) + the agent fields' collapse and the blanked indicators (export) = the trip's loss"
    (let [canon  (->canonical fixture :marc/oDLC-5637241-h2ba4a58a4b)
          report (lr/conversion-report (mex/export-losses canon) {:records 1})]
      (is (= 5 (get-in report [:by-edge :import :total])))   ; the leader, 007, 050, 700 $d $4; the 005, 008, 040, the description and the numbers written back
      (is (= 2 (get-in report [:by-edge :export :total])))
      (is (= 6 (get-in report [:by-category :dropped])))
      (is (some #(= :marc21/indicators (get-in % [:detail :loss/source-field])) (mex/export-losses canon)))
      (is (contains? (set (mex/pivot-dropped-fields canon)) :marc21/leader))
      (is (= 1 (get-in report [:by-category :under-specified])))
      (testing "the collapses name the multi-source canonical predicates"
        (is (= #{:canon/agent} mex/collapsed-predicates)))
      (testing "renders for an institutional audit"
        (let [text (lr/format-conversion-report report)]
          (is (str/includes? text "import edge"))
          (is (str/includes? text "export edge")))))))

(def ^:private main-and-added-entry
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">42</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Hugo, Victor</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Notre-Dame de Paris</subfield></datafield>"
       "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Doré, Gustave</subfield></datafield>"
       "</record></collection>"))

(deftest agent-roles-survive-the-marc-round-trip
  (testing "the creator comes back as the 100 main entry, the contributor as a 700"
    (let [c1  (->canonical main-and-added-entry nil)
          out (mex/->marcxml c1)
          c2  (->canonical out nil)]
      (is (re-find #"tag=\"100\"[^>]*><subfield code=\"a\">Hugo, Victor<" out))
      (is (re-find #"tag=\"700\"[^>]*><subfield code=\"a\">Doré, Gustave<" out))
      (testing "so the Work keyed on the creator is the same after the trip"
        (let [w1 (view/works (project/project c1))
              w2 (view/works (project/project c2))]
          (is (= 1 (count w1)))
          (is (= (map :id w1) (map :id w2)))))))
  (testing "a publisher (from another spoke) is written as 260 $b, not as an added entry"
    (let [rid :marc/p
          fid (keyword "frag" "marc.p.dc-publisher.0")
          rec {:id rid :kind :document
               :fragments  [{:id fid :source [:test]}]
               :assertions [{:subject rid :predicate :canon/title :value "X"}
                            {:subject rid :predicate :marc21/leader :value "00000nam a2200000 i 4500"}
                            {:subject rid :predicate :canon/agent :value {:value/kind :reference :value/target fid}}
                            {:subject fid :predicate :canon/agent :value "Gallimard"}
                            {:subject fid :predicate :canon/role :value :publisher}]}
          out (mex/->marcxml rec)]
      (is (re-find #"tag=\"260\"[^>]*><subfield code=\"b\">Gallimard<" out))
      (is (not (str/includes? out "tag=\"100\"")))
      (is (not (str/includes? out "tag=\"700\""))))))

(deftest the-imprint-is-one-260-and-fields-are-in-tag-order
  (testing "a creator who is also the publisher keeps both 100 and 260 $b; $b and $c share one 260 (audit S4/S8)"
    (let [xml (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                   "<leader>00000nam a2200000 i 4500</leader>"
                   "<controlfield tag=\"001\">9</controlfield>"
                   "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"b\">Hugo, Victor</subfield>"
                   "<subfield code=\"c\">1862</subfield></datafield>"
                   "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Hugo, Victor</subfield></datafield>"
                   "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Les Misérables</subfield></datafield>"
                   "</record></collection>")
          out (mex/->marcxml (->canonical xml nil))]
      (is (re-find #"tag=\"100\"[^>]*><subfield code=\"a\">Hugo, Victor<" out))
      (is (re-find #"tag=\"260\"[^>]*><subfield code=\"b\">Hugo, Victor</subfield><subfield code=\"c\">1862</subfield></datafield>" out))
      (is (= 1 (count (re-seq #"tag=\"260\"" out))))
      (is (= ["100" "245" "260"] (map second (re-seq #"datafield tag=\"(\d+)\"" out)))))))

(deftest rights-come-back-as-a-540
  (testing "a rights URI is 540 $u, a rights text 540 $a, and both read back as :canon/rights (M1)"
    (let [xml (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                   "<leader>00000nam a2200000 i 4500</leader>"
                   "<controlfield tag=\"001\">7</controlfield>"
                   "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield>"
                   "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Free to use.</subfield></datafield>"
                   "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"u\">http://creativecommons.org/licenses/by/4.0/</subfield></datafield>"
                   "</record></collection>")
          c1  (->canonical xml nil)
          out (mex/->marcxml c1)]
      (is (= #{"Free to use." "http://creativecommons.org/licenses/by/4.0/"} (floor-literals c1 :canon/rights)))
      (is (str/includes? out "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Free to use.</subfield></datafield>"))
      (is (str/includes? out "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"u\">http://creativecommons.org/licenses/by/4.0/</subfield></datafield>"))
      (is (= #{"Free to use." "http://creativecommons.org/licenses/by/4.0/"} (floor-literals (->canonical out nil) :canon/rights))))))

(deftest digital-reproduction-rights-keep-their-scope
  (testing "a 540 with $3 digital reproduction reads back as rights of the digital surrogate (M1 review 2)"
    (let [xml (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                   "<leader>00000nam a2200000 i 4500</leader>"
                   "<controlfield tag=\"001\">8</controlfield>"
                   "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield>"
                   "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"3\">digital reproduction</subfield>"
                   "<subfield code=\"u\">http://creativecommons.org/licenses/by/4.0/</subfield></datafield>"
                   "<datafield tag=\"540\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Free to use.</subfield></datafield>"
                   "</record></collection>")
          c   (->canonical xml nil)
          scope-of (fn [v] (let [s (some #(when (and (= :canon/rights (:predicate %)) (= v (:value %))) (:subject %)) (:assertions c))]
                             (some #(when (and (= s (:subject %)) (= :canon/rights-scope (:predicate %))) (:value %)) (:assertions c))))
          out (mex/->marcxml c)]
      (is (= #{"Free to use." "http://creativecommons.org/licenses/by/4.0/"} (floor-literals c :canon/rights)))
      (is (= :digital-surrogate (scope-of "http://creativecommons.org/licenses/by/4.0/")))
      (is (nil? (scope-of "Free to use.")))
      (is (str/includes? out "<subfield code=\"3\">digital reproduction</subfield><subfield code=\"u\">http://creativecommons.org/licenses/by/4.0/</subfield>"))
      (is (= out (mex/->marcxml (->canonical out nil))) "idempotent"))))

(deftest an-identifier-is-written-with-no-type-it-may-not-have
  (testing "a DOI is written in the 024 and with the source its MARC 21 record
            gives it, not in 010 as an LCCN, and reads back as an identifier"
    (let [xml  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
                    "<controlfield tag=\"001\">x1</controlfield>"
                    "<datafield tag=\"024\" ind1=\"7\" ind2=\" \"><subfield code=\"a\">10.1016/j.example.2020.01.001</subfield><subfield code=\"2\">doi</subfield></datafield>"
                    "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Un titre</subfield></datafield>"
                    "</record>")
          c1   (->canonical xml nil)
          out  (mex/->marcxml c1)]
      (is (= #{"10.1016/j.example.2020.01.001"} (floor-literals c1 :canon/identifier)))
      (is (str/includes? out "<datafield tag=\"024\" ind1=\"7\" ind2=\" \"><subfield code=\"a\">10.1016/j.example.2020.01.001</subfield><subfield code=\"2\">doi</subfield>"))
      (is (not (str/includes? out "tag=\"010\"")))
      (is (= #{"10.1016/j.example.2020.01.001"} (floor-literals (->canonical out nil) :canon/identifier))))))
