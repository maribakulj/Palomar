(ns palomar.spoken-names-test
  "Names as each target gives them: a formula that names nobody is no name, a
   family is one, and the marks before a date or a qualifier are its own."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(deftest a-formula-that-names-nobody-is-no-agent
  (doseq [[from src] {:unimarc   (s/unimarc ["2001 " "a" "T"] ["700 0" "a" "s.n." "4" "070"])
                      :intermarc (s/intermarc ["245  " "a" "T"] ["100  " "a" "s.n." "4" "0070"])
                      :marc21    (s/marc21 ["24510" "a" "T"] ["1000 " "a" "s.n."])}
          :let [r (s/record from src)]]
    (testing from
      (is (= [] (s/flagged r)))
      (doseq [to [:dc :mods :marc21]]
        (is (not (str/includes? (s/output to r) "s.n.")) (str to))
        (is (contains? (s/lost to r) "s.n.") (str to))))))

(deftest a-family-is-no-person
  (doseq [[from src] {:unimarc   (s/unimarc ["2001 " "a" "T"] ["702 1" "a" "Felsecker" "c" "famille" "4" "610"])
                      :intermarc (s/intermarc ["245  " "a" "T"] ["700  " "a" "Felsecker" "e" "famille" "4" "3600"])}
          :let [r (s/record from src)]]
    (testing from
      (is (= "3" (subs (first (s/written r "700")) 4 5)))
      (is (str/includes? (s/output :mods r) "<name type=\"family\">"))
      (is (not (str/includes? (s/output :ntriples r) "E21_Person")))
      (is (= [] (s/flagged r))))))

(deftest no-mark-before-a-parenthesis
  (testing "the comma before a date in Dublin Core"
    (let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["1001 " "a" "King, Stephen," "d" "1947-"]))]
      (is (str/includes? (s/output :dc r) "<dc:creator>King, Stephen (1947-)</dc:creator>"))
      (is (= [] (s/flagged r)))))
  (testing "the comma before a qualifier of a name in MARC 21"
    (let [r (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["700 1" "a" "Schmuck" "b" "Friedrich" "c" "(graveur)"] ["701 1" "a" "Roi" "b" "Jean" "c" "comte"]))]
      (is (= ["$a Schmuck, Friedrich $c (graveur)"] (map #(subs % 7) (s/written r "100"))))
      (is (= ["$a Roi, Jean, $c comte"] (map #(subs % 7) (s/written r "700"))))
      (is (= [] (s/flagged r))))))

(deftest the-level-of-an-index-term-stays
  (let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["65310" "a" "Water"] ["6532 " "a" "Fire"] ["653 0" "a" "Air"]))]
    (is (= ["1" "2" "_"] (map #(subs % 4 5) (s/written r "653"))))
    (is (= [] (s/flagged r)))))

(deftest a-second-year-may-be-short
  (doseq [d ["[c1932, 29]" "c1932, 1929"] :let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "P :" "b" "A," "c" d]))]]
    (is (= [] (s/flagged r)) d)))

(deftest a-resource-that-ceased-says-so
  (doseq [level ["s" "i"] :let [src (str/replace (s/unimarc ["100  " "a" "19990101b19801985m  y0frey50      ba"] ["2001 " "a" "T"]) "     cam " (str "     ca" level " "))
                                r   (s/record :unimarc src)]]
    (testing level
      (is (= "d" (subs (second (re-find #"<controlfield tag=\"008\">(.*?)</controlfield>" (s/output :marc21 r))) 6 7)))
      (is (= [] (s/flagged r))))))
