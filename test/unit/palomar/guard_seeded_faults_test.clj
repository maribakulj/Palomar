(ns palomar.guard-seeded-faults-test
  "Faults put in an output that is otherwise right, each of which its audit finds."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.marc-source :as s]))

(defn- with-fault [f r to]
  (let [export convert/export-records]
    (with-redefs [convert/export-records (fn ([t rs] (update (export t rs) :output f)) ([t rs o] (update (export t rs o) :output f)))]
      (s/verdict to r))))

(defn- found? [r to from to-text]
  (is (= :faithful (s/verdict to r)))
  (is (not= (s/output to r) (str/replace (s/output to r) from to-text)) "the fault is put in")
  (is (not= :faithful (with-fault #(str/replace % from to-text) r to))))

(deftest a-transcribed-title-is-not-supplied
  (found? (s/record :unimarc (s/unimarc ["2001 " "a" "Un titre"])) :mods "<titleInfo>" "<titleInfo supplied=\"yes\">"))

(deftest a-class-number-is-not-the-library-of-congress-s
  (found? (s/record :unimarc (s/unimarc ["2001 " "a" "Un titre"] ["676  " "a" "840.9" "v" "22"])) :marc21
          "tag=\"082\" ind1=\"0\" ind2=\"4\"" "tag=\"082\" ind1=\"0\" ind2=\"0\""))

(def ^:private performance
  (delay (s/record :intermarc (str/replace (s/intermarc ["2451 " "a" "Coriolan"] ["265  " "p" "FR" "a" "Lyon" "c" "Théâtre romain" "d" "1953-07-04"]
                                                        ["100  " "3" "11907966" "a" "Shakespeare" "m" "William" "d" "1564-1616" "4" "0070"]
                                                        ["701  " "3" "13000000" "a" "Philipe" "m" "Gérard" "d" "1922-1959" "4" "1010"])
                                           "45a " "45v "))))

(deftest a-performance-is-its-performers-on-its-day
  (testing "the day"
    (found? @performance :linked-art #",\"timespan\":\{[^}]*\}\]\}" ""))
  (testing "who performed"
    (found? @performance :linked-art #"(\"carried_out_by\":\[\{\"type\":\"Person\",\"_label\":\")Philipe, G[^\"]*\"" "$1Shakespeare, William\"")))
