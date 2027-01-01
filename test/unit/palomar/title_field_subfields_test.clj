(ns palomar.title-field-subfields-test
  "The MARC 21 subfield of each thing a title field of the BnF's says: an ISSN, a
   qualifier, a form, a language; and the brackets and marks around it."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(defn- um [& fs] (s/record :unimarc (apply s/unimarc ["2001 " "a" "Base"] fs)))
(defn- im [& fs] (s/record :intermarc (apply s/intermarc fs)))

(deftest a-former-title-gives-its-issn-as-one
  (let [r (um ["5201 " "a" "Ancien" "e" "sous" "x" "0035-2012"])]
    (is (= ["247 10 $a Ancien : $b sous $x 0035-2012"] (map #(str/replace % #"[,.]? \$x" " \\$x") (s/written r "247"))))
    (is (= [] (s/flagged r)))))

(deftest the-qualifier-of-a-key-title-is-in-parentheses
  (doseq [q ["Paris" "(Paris)"] :let [r (um ["5300 " "a" "Clef" "b" q] ["531  " "a" "Cl." "b" q])]]
    (testing q
      (is (= ["$a Cl. $b (Paris)" "$a Clef $b (Paris)"] (map #(subs % 7) (s/written r "210" "222"))))
      (is (not (str/includes? (s/output :mods r) "((")))
      (is (= [] (s/flagged r))))))

(deftest one-collective-title
  (let [r (um ["5011 " "a" "Poèmes" "e" "choix" "m" "français"] ["5011 " "a" "Oeuvres" "m" "anglais"])]
    (testing "MARC 21 does not repeat a 243: the next is another title, and said to be one"
      (is (= 1 (count (s/written r "243"))))
      (is (re-find #"\$a Poèmes.* \$k choix.* \$l français" (first (s/written r "243"))))
      (is (re-find #"\$i Titre de regroupement : \$a Oeuvres" (str (first (s/written r "246"))))))
    (is (= [] (s/flagged r)))))

(deftest the-form-title-is-named-as-one
  (is (re-find #"\$i Titre de forme : \$a Exposition" (str (first (s/written (um ["5031 " "a" "Exposition" "m" "Paris"]) "246"))))))

(deftest a-supplied-title-is-in-one-pair-of-brackets
  (testing "with the complement the cataloguer gave it"
    (let [r (im ["2431 " "a" "Couronne" "c" "accessoire de costume"])]
      (is (re-find #"\$a \[Couronne[^\]]*accessoire de costume\]$" (first (s/written r "245"))))
      (is (= [] (s/flagged r)))))
  (testing "its own brackets stay"
    (let [r (im ["2431 " "a" "Gala [suite]"])]
      (is (= ["$a [Gala [suite]]"] (map #(subs % 7) (s/written r "245"))))
      (is (str/includes? (s/output :dc r) "<dc:title>[Gala [suite]]</dc:title>"))
      (is (= [] (s/flagged r))))))

(deftest another-field-may-give-a-title-that-begins-as-the-supplied-one
  (let [r (im ["145  " "w" "  b.fre." "a" "Venite et audite" "n" "H 438"] ["2431 " "a" "Venite et audite"] ["245  " "a" "Mr. Charpentier"])]
    (is (= [] (s/flagged r)))))

(deftest a-title-beside-the-245-ends-as-a-title
  (doseq [[sfs line] [[["a" "Autre :" "b" "suite /" "c" "King."] "246 3_ $a Autre : $b suite"]
                      [["a" "Autre /" "c" "King."] "246 3_ $a Autre"]
                      [["a" "Autre :" "b" "suite /"] "246 3_ $a Autre : $b suite"]]
          :let [r (s/record :marc21 (s/marc21 ["24510" "a" "T /" "c" "K."] (into ["24510"] sfs)))]]
    (is (= [line] (s/written r "246")))
    (is (= [] (s/flagged r)))))
