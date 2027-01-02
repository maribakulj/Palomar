(ns palomar.linking-entry-test
  "What a MARC 21 linking entry says of a related resource the BnF describes: its
   date, whether a note is made of it, and which way the link goes."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(defn- um [& fs] (s/record :unimarc (apply s/unimarc ["2001 " "a" "Base"] fs)))

(deftest the-date-of-a-related-resource-is-one
  (let [r (um ["430 1" "t" "Prec" "d" "1980-1985"])]
    (is (re-find #"\$d 1980-1985" (first (s/written r "780"))))
    (is (not-any? #(re-find #"\$g" %) (s/written r "780")))
    (is (re-find #"(?s)<relatedItem.*?<originInfo><dateIssued>1980-1985</dateIssued></originInfo>.*?</relatedItem>" (s/output :mods r)))
    (is (= [] (s/flagged r))))
  (testing "its number stays a number"
    (is (re-find #"\$g .*3" (first (s/written (um ["440 1" "t" "Suite" "v" "3"]) "785"))))))

(deftest whether-a-note-is-made
  (testing "a UNIMARC second indicator 1 makes a note, MARC 21's first 0; 0 makes none"
    (is (= ["0" "1"] (for [i ["1" "0"]] (subs (first (s/written (um [(str "430 " i) "t" "Prec"]) "780")) 4 5)))))
  (testing "INTERMARC, as the BnF's own conversion says"
    (let [r (s/record :intermarc (s/intermarc ["245  " "a" "Base"] ["460  " "t" "Un"] ["434  " "t" "Deux"]))]
      (is (= [] (s/flagged r)))
      (is (every? #{"0" "1"} (map #(subs % 4 5) (remove #(re-find #"^8" %) (filter #(re-find #"^7[6-8]" %) (s/lines r)))))))))

(deftest the-direction-of-a-piece-link-is-never-guessed
  (testing "two pieces, and no level: related, and no more"
    (let [r (um ["463 0" "t" "P1"] ["463 0" "t" "P2"])]
      (is (= ["787" "787"] (map #(subs % 0 3) (filter #(re-find #"^7[6-8]" %) (s/lines r)))))
      (is (= [] (s/flagged r))))))
