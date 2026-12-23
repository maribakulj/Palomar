(ns palomar.plugins.intermarc.repeated-heading-test
  "An INTERMARC heading whose name parts repeat (ADR 0080): the 100's name
   joins its `$a` and its `$m`, one each; when either holds two different
   values, which joins with which is not said, so no name is stated, and
   every value is reported lost."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]))

(defn- authority [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cbA1\" type=\"Authority\">"
       "<mxc:leader>     cx  a22     3  45  </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFA1</mxc:controlfield>"
       (apply str (for [sfs fields]
                    (str "<mxc:datafield tag=\"100\" ind1=\" \" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- names [src]
  (let [r (first (:records (convert/to-wemi :intermarc {} src)))]
    (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))))

(defn- lost [src]
  (let [{:keys [records ingest]} (convert/to-wemi :intermarc {} src)]
    (set (keep #(get-in % [:detail :loss/value])
               (filter #(= :import (dx/loss-edge %)) (concat (dx/losses ingest) (mapcat (comp dx/losses :diagnostics) records)))))))

(def ^:private one   (authority ["a" "Flaubert" "m" "Gustave"]))
(def ^:private three-a (authority ["a" "Martin" "a" "Martin" "a" "Buschjan"]))
(def ^:private three-100 (authority ["a" "Martin" "m" "Alexander M."] ["a" "Martin" "m" "A. M."] ["a" "Martin" "m" "Aleksandr M."]))

(deftest a-heading-is-joined-from-one-value-of-each-part
  (is (contains? (names one) "Flaubert, Gustave")))

(deftest a-heading-whose-parts-repeat-states-no-name
  (testing "three $a: \"Martin\" alone is no name the record gives"
    (is (not-any? #{"Martin" "Martin, Buschjan"} (names three-a)))
    (is (every? (lost three-a) ["Martin" "Buschjan"])))
  (testing "three 100s: which forename goes with the name is not said"
    (is (not-any? #(re-find #"^Martin" %) (names three-100)))
    (is (every? (lost three-100) ["Martin" "Alexander M." "A. M." "Aleksandr M."])))
  (testing "the audit finds them faithful (no bibliographic target writes an authority record, ADR 0088)"
    (doseq [src [three-a three-100] to [:ntriples :turtle]]
      (is (= :faithful (fidelity/verdict (fidelity/audit {:from :intermarc :to to :source src :export {:with-proposals? false}})))
          (str to)))))
