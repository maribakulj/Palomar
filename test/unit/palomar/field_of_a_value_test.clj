(ns palomar.field-of-a-value-test
  "A value two fields give is what each says of it: the name of a former owner
   and of a contributor who share a surname, the date of two imprints."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(deftest a-name-holds-the-subfields-of-its-own-field
  (let [r (s/record :intermarc (s/intermarc ["245  " "a" "T"] ["703  " "a" "Own" "m" "Er" "4" "0920"] ["703  " "a" "Own" "m" "Zz" "4" "4010"]))]
    (is (not (str/includes? (s/output :dc r) ">Own</dc:contributor>")))
    (is (str/includes? (s/output :dc r) "<dc:contributor>Own, Er</dc:contributor>"))
    (is (= [] (filterv #(re-find #"\$a Own(?! *,)" %) (s/written r "700" "720"))))
    (is (= [] (s/flagged r)))))

(deftest two-imprints-of-one-date
  (doseq [[from src] {:marc21  (s/marc21 ["24510" "a" "T"] ["264 1" "a" "Paris :" "b" "A," "c" "1990."] ["264 2" "a" "Lyon :" "b" "B," "c" "1990."])
                      :unimarc (s/unimarc ["2001 " "a" "T"] ["214 0" "a" "Paris" "c" "A" "d" "1990"] ["214 2" "a" "Lyon" "c" "B" "d" "1990"])}
          :let [r (s/record from src)]]
    (testing from
      (is (= 2 (count (s/written r "264"))))
      (is (= [] (s/flagged r))))))
