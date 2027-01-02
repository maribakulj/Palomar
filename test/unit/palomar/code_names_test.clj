(ns palomar.code-names-test
  "A code is never shown to a reader as a word (ADR 0310): the name of its language or its
   country, in the language of the catalogue, or nothing and a declared loss; and the audit
   that refuses a code in the place of a name."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as source]
            [palomar.mxc :as x]
            [palomar.plugins.code-names :as code-names]))

(def hebrew
  (x/record :unimarc ["101" "1 " "a" "fre" "c" "heb"] ["102" "  " "a" "IT"] ["200" "1 " "a" "Proverbes"] ["210" "  " "a" "Napoli" "c" "Ashkenazi" "d" "1487"]))

(deftest the-lists-have-names
  (is (= "hébreu" (code-names/language "heb" :fr)))
  (is (= "Hebrew" (code-names/language "heb" :en)))
  (is (= "espagnol" (code-names/language "spa" :fr)) "the first of two names")
  (is (nil? (code-names/language "qaa" :fr)))
  (is (= ["Italie" "Italy" "Italy" nil nil] [(code-names/country "IT" :fr) (code-names/country "IT" :en) (code-names/country "it" :fr) (code-names/country "XX" :fr) (code-names/country "xx" :en)])))

(deftest a-language-and-a-country-have-their-names
  (is (= {} (x/faults hebrew)))
  (is (str/includes? (x/out :dc hebrew) "<dc:description>Langue de l'original : hébreu</dc:description>"))
  (is (str/includes? (x/out :dc hebrew) "<dc:language>fre</dc:language>") "an element of codes has the code")
  (is (str/includes? (x/plain :ntriples hebrew) "P190_has_symbolic_content> \"hébreu\""))
  (let [d (x/plain :linked-art hebrew)]
    (is (str/includes? d "\"content\":\"hébreu\""))
    (is (str/includes? d "\"id\":\"http://id.loc.gov/vocabulary/iso639-2/fre\",\"type\":\"Language\",\"_label\":\"français\""))
    (is (str/includes? d "\"_label\":\"Italie\""))
    (is (not (re-find #"\"(heb|fre|IT)\"" d))))
  (testing "a MARC 21 record has the English names"
    (let [r (source/record :marc21 (source/marc21 ["008" "980101s1998    it            000 0 eng d"] ["041 1" "a" "eng" "h" "heb"] ["245 10" "a" "Proverbs"]))]
      (is (str/includes? (x/out :dc r) "Language of the original : Hebrew"))
      (is (str/includes? (x/plain :linked-art r) "\"Italy\""))
      (is (= {} (x/faults r))))))

(deftest a-code-with-no-name-is-declared
  (let [r (x/record :unimarc ["101" "1 " "a" "fre" "c" "qaa"] ["200" "1 " "a" "Proverbes"])]
    (doseq [to [:dc :ntriples :linked-art]]
      (is (not (str/includes? (x/plain to r) "qaa")) (name to))
      (is (contains? (into #{} (map first) (x/lost to r)) :unimarc/f101_c) (name to)))
    (is (= {} (x/faults r)))))

(deftest a-code-of-no-known-term-is-no-genre
  (doseq [[fmt field p] [[:intermarc ["641" "  " "a" "payur"] :intermarc/f641_a] [:unimarc ["608" "  " "a" "payur" "2" "frTICO"] :unimarc/f608_a]]
          :let [r (x/record fmt [(if (= :unimarc fmt) "200" "245") "1 " "a" "Vue"] field)]
          to [:dc :mods :marc21 :ntriples :linked-art]]
    (is (not (str/includes? (x/plain to r) "payur")) (str to fmt))
    (is (contains? (into #{} (map first) (x/lost to r)) p) (str to fmt))
    (is (= :faithful (x/verdict to r)) (str to fmt)))
  (is (str/includes? (x/out :dc (x/record :unimarc ["200" "1 " "a" "Vue"] ["608" "  " "a" "Portraits" "2" "frTICO"])) "<dc:type>Portraits</dc:type>")))

(deftest the-audit-refuses-a-code-for-a-name
  (is (= :flagged (x/verdict :dc hebrew #(str/replace % "hébreu" "heb"))))
  (is (= :flagged (x/verdict :ntriples hebrew #(str/replace % #"h(é|\\u00E9)breu" "heb"))))
  (is (= :flagged (x/verdict :linked-art hebrew #(str/replace % #"h(é|\\u00e9)breu" "heb"))))
  (is (= :flagged (x/verdict :linked-art hebrew #(str/replace % "\"Italie\"" "\"IT\""))))
  (is (= :flagged (x/verdict :linked-art hebrew #(str/replace % #"fran(ç|\\u00e7)ais" "fre")))))
