(ns palomar.plugins.export-coverage-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]
            [palomar.model :as model]
            [palomar.plugins.export-coverage :as cov]))

(defn- rec [& triples]
  (model/record {:id :doc/r :kind :test
                 :assertions (vec (for [[s p v pass] triples]
                                    (model/assertion (cond-> {:subject s :predicate p :value v}
                                                       pass (assoc :provenance {:pass pass})))))}))

(defn- dropped [record written]
  (set (map dx/loss-source-field (cov/unexpressed record written "T"))))

(deftest a-native-written-through-its-canonical-field-is-not-lost
  (let [r (rec [:doc/r :dc/title "T"] [:doc/r :canon/title "T"] [:doc/r :dc/subject "S"])]
    (testing ":dc/title reaches the target as :canon/title"
      (is (= #{:dc/subject} (dropped r #{:canon/title}))))
    (testing "with no canonical target written, the native is reported"
      (is (= #{:dc/title :dc/subject :canon/title} (dropped r #{}))))))

(deftest a-coord-is-reported-only-when-its-field-is-written
  (let [r (rec [:frag/f :canon/title "T"] [:frag/f :canon/lang "en"])]
    (is (= #{:canon/lang} (dropped r #{:canon/title})))
    (is (= #{:canon/title} (dropped r #{})) "the title's own loss covers its language")))

(deftest derived-assertions-are-not-source-content
  (let [r (rec [:ent/w :lrmoo/R33_has_string "T" :infer])]
    (is (empty? (dropped r #{})))))

(deftest the-targets-own-namespace-is-left-to-the-exporter
  (let [r (rec [:doc/r :marc21/f650 "x"])]
    (is (empty? (cov/unexpressed r #{} "marc21" "MARC21")))))

(deftest combined-natives-are-indexed
  (is (contains? cov/combined-natives :intermarc/f100_a)))

(deftest a-native-a-mapping-lifts-only-under-a-condition-is-written-or-reported
  ;; a 264 $b is a publisher only with second indicator 1; a distributor's (2)
  ;; is not lifted to one: each target gives it as its statement has it, and
  ;; none then reports it lost
  (let [src (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                 "<leader>00000cam a2200000 i 4500</leader><controlfield tag=\"001\">x1</controlfield>"
                 "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le film</subfield></datafield>"
                 "<datafield tag=\"264\" ind1=\" \" ind2=\"1\"><subfield code=\"b\">Studio</subfield></datafield>"
                 "<datafield tag=\"264\" ind1=\" \" ind2=\"2\"><subfield code=\"b\">New Video</subfield></datafield>"
                 "</record></collection>")]
    (doseq [to [:dc :marc21 :mods]]
      (testing (name to)
        (let [r (first (:records (convert/to-wemi :marc21 {} src)))
              ls (:loss (convert/export-records to [r] {}))]
          (is (str/includes? (:output (convert/export-records to [r] {})) "New Video"))
          (is (not-any? #(and (= :marc21/f264_b (dx/loss-source-field %)) (= "New Video" (get-in % [:detail :loss/value]))) ls))
          (is (not-any? #(and (= :marc21/f264_b (dx/loss-source-field %)) (= "Studio" (get-in % [:detail :loss/value]))) ls))
          (is (= :faithful (fidelity/verdict (fidelity/audit {:from :marc21 :to to :source src :export {:with-proposals? false}})))))))))
