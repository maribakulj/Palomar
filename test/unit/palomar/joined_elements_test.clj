(ns palomar.joined-elements-test
  "An element written in the subfield of another, or an agent written twice, is
   in its own place: the audit takes it there, and nowhere else."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.marc-source :as s]
            [palomar.mxc :as mxc]))

(defn- of [fmt & fields] (s/record fmt (apply (s/source fmt) [(if (= :unimarc fmt) "200  " "245  ") "a" "Base title"] fields)))

(defn- refused? [to r from into*]
  (let [o (s/output to r)]
    (is (str/includes? o from) from)
    (= :flagged (mxc/verdict to r #(str/replace-first % from into*)))))

(deftest a-qualifier-is-in-parentheses-after-what-it-qualifies
  (doseq [[fields want] [[["143  " "a" "Factum" "e" "Scarron" "f" "Jean" "i" "Succession"] "Jean (Succession)"]
                         [["143  " "a" "Traité" "j" "1648" "m" "Westphalie" "i" "allemand"] "Westphalie (allemand)"]]
          :let [r (of :intermarc fields)]]
    (is (str/includes? (s/output :marc21 r) want))
    (is (= :faithful (s/verdict :marc21 r)) want)
    (is (refused? :marc21 r want (str/replace want #"[()]" "")))))

(deftest a-collective-title-has-its-dates
  (let [r (of :intermarc ["140  " "a" "Oeuvres complètes" "m" "français" "j" "1966" "j" "1970"])]
    (is (= ["243 10 $a Oeuvres complètes. $l français, $f 1966, 1970"] (s/written r "243")))
    (is (= :faithful (s/verdict :marc21 r)))
    (is (refused? :marc21 r "1966, 1970" "1966, 1971"))))

(deftest a-printer-with-no-place-opens-its-parentheses
  (let [r (of :unimarc ["210  " "a" "Paris" "c" "Fleuve noir" "d" "1953" "g" "Impr. rapides"])]
    (is (= :faithful (s/verdict :marc21 r)))
    (is (refused? :marc21 r "(Impr. rapides)" "Impr. rapides"))))

(deftest one-person-of-a-copy-and-of-the-resource
  (let [p (fn [f] ["700  " "3" "11891268" "a" "Benoit" "m" "Pierre-André" "d" "1921-1993" "4" f "5" "RES 8-Z"])
        r (of :intermarc (p "4040") (p "0440"))]
    (is (= 2 (count (s/written r "700"))))
    (is (= :faithful (s/verdict :marc21 r)))
    (is (refused? :marc21 r "1921-1993" "1921-1994"))))

(deftest a-number-to-sort-by-is-not-in-a-date
  (let [r (of :intermarc ["100  " "a" "Napoléon" "u" "3" "h" "III" "d" "1808-1873" "4" "4010"])]
    (doseq [to [:marc21 :mods :dc :linked-art :ntriples]]
      (is (contains? (s/lost to r) :intermarc/f100_u) to)
      (is (= :faithful (s/verdict to r)) to))))

(deftest a-value-of-no-letter-is-looked-for-as-it-is
  (doseq [field [["260  " "a" " @ " "c" "[s.n.?]"] ["255 2" "a" "? " "b" "1997,oct."]]]
    (is (= :faithful (s/verdict :linked-art (of :intermarc field))) (pr-str field))))

(deftest dates-are-told-by-their-words
  (let [r (of :intermarc ["100  " "a" "Remi" "m" "Arsène" "d" "19600101             -       ...." "4" "0070"])]
    (doseq [to [:ntriples :linked-art]]
      (is (= :faithful (s/verdict to r)) to))
    (is (refused? :linked-art r "19600101" "19600102"))))

(deftest a-category-that-also-subdivides-a-place-is-a-subject
  (let [r (of :unimarc ["607  " "a" "Paris" "x" "Plans de situation" "2" "AFNOR NF Z 44-081"] ["615  " "a" "Plans de situation" "2" "BnF Cartes et plans"] ["608  " "a" "Plan" "2" "frTCP"])]
    (doseq [to [:dc :mods :linked-art :marc21]] (is (= :faithful (s/verdict to r)) to))
    (is (refused? :marc21 r "tag=\"650\"" "tag=\"655\""))))

(deftest the-pieces-of-one-field-are-its-contents
  (let [r (of :unimarc ["464  " "t" "Siebenter Halbband" "t" "Achter Halbband"])]
    (is (= ["505 8_ $a Siebenter Halbband ; Achter Halbband"] (s/written r "505")))
    (is (= [] (s/flagged r)))
    (is (not-any? #(= :unimarc/f464_t %) (mapcat #(s/lost % r) s/targets)))))

(deftest a-numbering-in-words-is-one
  (let [r (of :intermarc ["255 1" "e" "1re année, n° 1 (3 mai 1896) [?]"])]
    (is (= ["1re année, n° 1 (3 mai 1896) [?]"] (map #(subs % 10) (s/written r "362"))))
    (is (= [] (s/flagged r)))))

(deftest white-space-of-any-kind-at-the-edge-of-a-value-is-none-of-it
  (let [r (of :intermarc ["890  " "n" "Magnin" "a" " \u00a0Né en 1957 en Suisse.\u00a0 "])]
    (doseq [to s/targets] (is (= :faithful (s/verdict to r)) to))))
