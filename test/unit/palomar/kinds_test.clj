(ns palomar.kinds-test
  "The audit refuses a true text said to be of another kind: what a note, a name or a
   title is, by its own reading of the source (ADR 0299)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.marc-source :as s]))

(def ^:private book
  (s/record :unimarc
            (s/unimarc ["101 1" "a" "fre" "c" "ger"]
                       ["200 1" "a" "Kleine Suite" "e" "opus 13 bis" "a" "Improvisation" "e" "opus 29 ter"]
                       ["327 1" "a" "La source"] ["330  " "a" "Un résumé du livre"] ["333  " "a" "À partir de 9 ans"]
                       ["328  " "a" "Thèse : Médecine : Paris : 1837"]
                       ["500 1" "a" "Petite suite"]
                       ["7101 " "a" "Congrès de chimie" "d" "13" "f" "2008" "e" "Marseille"]
                       ["71202" "a" "Geological survey"])))

(defn- swapped [a b] #(-> % (str/replace a "@@") (str/replace b a) (str/replace "@@" b)))

(deftest a-true-text-of-another-kind-is-refused
  (is (= [] (s/flagged book)))
  (doseq [[a b] [["type=\"conference\"" "type=\"corporate\""] ["type=\"corporate\"" "type=\"conference\""]
                 ["<note type=\"thesis\">" "<note>"] ["abstract" "note"] ["tableOfContents" "note"] ["targetAudience" "note"]]]
    (is (s/refused? :mods book #(str/replace % a b)) a))
  (doseq [to [:marc21 :mods :dc :linked-art :ntriples]]
    (is (s/refused? to book (swapped "opus 13 bis" "opus 29 ter")) to)))

(deftest a-title-in-another-script-is-no-translation
  (let [r (s/record :unimarc (s/unimarc ["200 1" "6" "a01" "7" "ba" "a" "Vojna i mir"] ["200 1" "6" "a01" "7" "ca" "a" "Война и мир"]))]
    (is (= [] (s/flagged r)))
    (is (s/refused? :marc21 r #(str/replace % "245-01" "246-01")))
    (is (s/refused? :mods r #(str/replace % "<titleInfo>" "<titleInfo type=\"translated\">")))))

(deftest what-an-object-was-made-by-is-its-production
  (let [r (s/record :intermarc (s/intermarc ["245 1" "a" "Un vase"] ["260  " "a" "Paris" "c" "Cartier" "d" "1953"]))]
    (is (= [] (s/flagged r)))
    (is (s/refused? :linked-art r #(str/replace % #"\"(used_for|produced_by)\":(\[?)\{\"type\":\"\w+\"" "\"$1\":$2{\"type\":\"Destruction\"")))))

(deftest who-a-title-names-is-no-note
  (is (= [] (s/flagged (s/record :marc21 (s/marc21 ["24510" "a" "Garage hymns" "c" "Empires."] ["5110 " "a" "Empires."]))))))

(deftest a-body-of-a-first-indicator-1-is-no-meeting
  (is (= [] (s/flagged (s/record :unimarc (s/unimarc ["200 1" "a" "Missel"] ["71211" "a" "Église catholique" "4" "070"]))))))

(deftest an-ean-of-the-digits-of-a-wrong-isbn-is-an-ean
  (is (= [] (s/flagged (s/record :unimarc (s/unimarc ["200 1" "a" "Un coffret"] ["010  " "a" "313-3-0933-7222-2"] ["073 0" "a" "3133093372222"]))))))

(deftest a-body-that-performs-is-no-meeting
  (is (= [] (s/flagged (s/record :intermarc (s/intermarc ["245 1" "a" "Un disque"] ["711  " "a" "Orchestre de Paris-Sorbonne" "4" "1780"]))))))

(deftest what-a-person-is-called-is-in-the-heading
  (is (= [] (s/flagged (s/record :intermarc (s/intermarc ["245 1" "a" "Décrétales"] ["100  " "a" "Boniface" "u" "8" "h" "VIII" "d" "1235?-1303" "e" "pape" "4" "0070"]))))))
