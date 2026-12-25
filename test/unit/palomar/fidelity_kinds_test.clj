(ns palomar.fidelity-kinds-test
  "The audit flags an output that writes an agent of a kind its record does
   not state (ADR 0117): a corporate body written as a personal name in
   MARC21, a Group written as a Person in Linked Art, or the reverse. An
   honest output stays faithful."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc-field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private record
  (delay
    (first (:records (convert/to-wemi
                      :marc21 {}
                      (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                           "<leader>00000cam a2200000 a 4500</leader>"
                           "<controlfield tag=\"001\">kind2</controlfield>"
                           (marc-field "100" "1" " " "a" "Smith, John," "e" "author.")
                           (marc-field "245" "1" "0" "a" "Annual report")
                           (marc-field "710" "2" " " "a" "Indiana University Library," "e" "author.")
                           "</record></collection>"))))))

(def ^:private exporters (var-get #'palomar.convert/exporters))

(defn- verdict-with
  "The audit's verdict on `to`'s output of the record rewritten by `f`."
  [to f]
  (with-redefs [palomar.convert/exporters (update-in exporters [to :render] (fn [r] (comp f r)))]
    (fid/verdict (fid/audit-record to @record [] {:with-proposals? false}))))

(deftest an-honest-output-is-faithful
  (doseq [to [:marc21 :linked-art :mods :ntriples]]
    (is (= :faithful (verdict-with to identity)) (name to))))

(deftest a-body-written-as-a-person-is-flagged
  (testing "MARC21: the 710 written as a 700"
    (is (= :flagged (verdict-with :marc21 #(str/replace % "tag=\"710\"" "tag=\"700\"")))))
  (testing "MARC21: the person written as a 110"
    (is (= :flagged (verdict-with :marc21 #(str/replace % "tag=\"100\"" "tag=\"110\""))))))

(deftest a-linked-art-actor-of-the-wrong-type-is-flagged
  (let [out (:output (convert/export-records :linked-art [@record] {}))]
    (is (str/includes? out "\"type\":\"Group\"") out)
    (testing "a Group written as a Person"
      (is (= :flagged (verdict-with :linked-art #(str/replace % "\"type\":\"Group\"" "\"type\":\"Person\"")))))
    (testing "a Person written as a Group"
      (is (= :flagged (verdict-with :linked-art #(str/replace % "\"type\":\"Person\"" "\"type\":\"Group\"")))))))
