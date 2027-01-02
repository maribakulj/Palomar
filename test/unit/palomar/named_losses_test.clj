(ns palomar.named-losses-test
  "A loss report names the source's own field, whatever canonical field the
   value was lost from, and what a title beside the main one says of who made
   it is written in words; and the fields MARC 21 has once."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.loss-report :as loss-report]
            [palomar.marc-source :as ms]))

(defn- im [& fs] (ms/record :intermarc (apply ms/intermarc fs)))
(defn- um [& fs] (ms/record :unimarc (apply ms/unimarc fs)))

(defn- named
  "The fields the loss report of the export of `r` to `to` names."
  [to r]
  (set (keys (get-in (loss-report/conversion-report (:loss (convert/export-records to [r] {}))) [:by-edge :export :by-source-field]))))

(deftest a-loss-names-the-field-of-its-source
  (let [r (im ["041 0" "a" "fre" "a" "frd"] ["245  " "a" "T"] ["676  " "3" "1" "i" "248.5" "v" "23" "a" "Témoignage"])]
    (is (contains? (named :marc21 r) :intermarc/f041_a))
    (is (contains? (named :marc21 r) :intermarc/f676_a)))
  (is (contains? (named :marc21 (um ["101 0" "a" "mul" "g" "rus"] ["200 1" "a" "T"])) :unimarc/f101_g))
  (is (contains? (named :marc21 (um ["200 1" "a" "T"] ["608  " "a" "fiction" "2" "frTCP"])) :unimarc/f608_2))
  (is (contains? (named :mods (im ["245  " "a" "T"] ["619  " "a" "Mélanges Bl." "2" "SGE_OM"])) :intermarc/f619_2))
  (testing "the streamed report names it too"
    (let [r  (im ["041 0" "a" "fre" "a" "frd"] ["245  " "a" "T"])
          ls (:loss (convert/export-records :marc21 [r] {}))]
      (is (= (dissoc (loss-report/conversion-report ls) :distinct-losses) (loss-report/finalize (loss-report/accumulate loss-report/empty-acc ls)))))))

(deftest who-made-another-title-is-said-in-a-note
  (let [r (im ["245  " "a" "Bayangan" "j" "Emma"] ["245  " "a" "Bayangan 2020" "j" "Emma, Vocalist" "g" "Lan, Composer"])]
    (is (= ["246 3_ $a Bayangan 2020" "500 __ $a Autre titre et mention de responsabilité : Bayangan 2020 / Emma, Vocalist ; Lan, Composer"] (ms/written r "246" "500")))
    (is (= [] (ms/flagged r))))
  (let [r (im ["245  " "a" "Malá suita" "f" "M. Kabelač"] ["2471 " "w" "....b.ger." "a" "Kleine Suite" "f" "M. Kabelač" "g" "Herausgeber, Z. Nouza"])]
    (is (= ["500 __ $a Mention parallèle de titre ou de responsabilité : Kleine Suite / M. Kabelač ; Herausgeber, Z. Nouza"] (ms/written r "500")))
    (is (= [] (ms/flagged r)))))

(deftest a-second-uniform-title-is-an-added-entry
  (let [r (um ["200 1" "a" "Malá suita"] ["50011" "a" "Malá suita" "s" "Op. 13"] ["50010" "a" "Improvizace" "s" "Op. 29b"])]
    (is (= ["130 0_ $a Malá suita. $n Op. 13"] (ms/written r "130")))
    (is (= ["730 0_ $a Improvizace. $n Op. 29b"] (ms/written r "730")))
    (is (= [] (ms/flagged r))))
  (testing "of several none of which is the main one, all are"
    (let [r (um ["200 1" "a" "Quatuors"] ["50010" "a" "Quatuors" "s" "KV 589"] ["50010" "a" "Quatuors" "s" "KV 499"])]
      (is (= [0 2] [(count (ms/written r "130" "240")) (count (ms/written r "730"))]))
      (is (= [] (ms/flagged r))))))

(defn- date-code [r] (let [[_ v] (re-find #"(?s)<controlfield tag=\"008\">(.*?)</controlfield>" (ms/output :marc21 r))] (subs v 6 15)))

(deftest the-status-of-a-serial-is-no-monographs
  (let [dated (ms/record :intermarc (ms/intermarc ["008" "080911n 1725                 xxund     b  001 "] ["245  " "a" "Ruban"] ["260  " "d" "[Ca 1725]"]))
        none  (ms/record :intermarc (ms/intermarc ["008" "170801n uuuu                 deeng     b  001 "] ["245  " "a" "Optical networks"]))]
    (is (= "s1725    " (date-code dated)))
    (is (= "nuuuuuuuu" (date-code none)))
    (is (= [] (ms/flagged dated) (ms/flagged none))))
  (testing "of two years nothing says what they are: the type is not coded, and is declared"
    (let [r (ms/record :intermarc (ms/intermarc ["008" "080911n 1725 1730            xxund     b  001 "] ["245  " "a" "Ruban"]))]
      (is (= "|17251730" (date-code r)))
      (is (contains? (ms/lost :marc21 r) "n"))
      (is (= [] (ms/flagged r)))))
  (testing "a serial's is its own"
    (let [r (ms/record :intermarc (str/replace (ms/intermarc ["008" "080911n 1725                 xxund     b  001 "] ["245  " "a" "Ruban"]) "00456c0 m" "00456c0 s"))]
      (is (= "u1725uuuu" (date-code r))))))
