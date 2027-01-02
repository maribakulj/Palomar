(ns palomar.code-names-test
  "A code is never shown to a reader as a word (ADR 0310): the name of its language or its
   country, in the language of the catalogue, or nothing and a declared loss; and the audit
   that refuses a code in the place of a name."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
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

(deftest a-language-of-no-known-name-is-no-language-of-linked-art
  (let [r (x/record :unimarc ["101" "0 " "a" "xxx"] ["200" "1 " "a" "Vue"])]
    (is (nil? (get (json/read-str (x/out :linked-art r)) "language")))
    (is (contains? (into #{} (map first) (x/lost :linked-art r)) :unimarc/f101_a))
    (is (= {} (x/faults r)))))

(deftest a-function-of-no-known-name-has-its-relator-or-its-code
  (let [r    (fn [code] (x/record :intermarc ["245" "1 " "a" "Vue"] ["702" "  " "a" "Petit" "m" "Jean" "4" code]))
        type (fn [code] (let [a (first (get (json/read-str (x/out :linked-art (r code))) "attributed_by"))] [(get a "_label") (map #(dissoc % "id") (get a "classified_as"))]))]
    (is (= ["Producteur" [{"type" "Type" "_label" "Producteur"}]] (type "3150")))
    (testing "by a code no list names, which identifies its type and is no label"
      (is (= [nil [{"type" "Type" "identified_by" [{"type" "Identifier" "content" "3200"}]}]] (type "3200")))
      (is (not (contains? (into #{} (map first) (x/lost :linked-art (r "3200"))) :intermarc/f702_4)))
      (is (= {} (x/faults (r "3200"))))
      (is (= :flagged (x/verdict :linked-art (r "3200") #(str/replace % "\"content\":\"3200\"" "\"content\":\"2300\""))))
      (is (= :flagged (x/verdict :linked-art (r "3200") #(str/replace % #"\"identified_by\":\[\{[^}]*\"3200\"\}\]" "\"_label\":\"3200\"")))))
    (testing "by the MARC relator that says the same, with its term"
      (doseq [[code relator term] [["2080" "cst" "costume designer"] ["2090" "std" "set designer"] ["2140" "lgd" "lighting designer"] ["2280" "std" "set designer"]]
              :let [iri (str "http://id.loc.gov/vocabulary/relators/" relator) a (first (get (json/read-str (x/out :linked-art (r code))) "attributed_by"))]]
        (is (= [{"id" iri "type" "Type" "_label" term}] (get a "classified_as")))
        (is (= {} (x/faults (r code))))
        (is (= :flagged (x/verdict :linked-art (r code) #(str/replace % (str "relators" "/" relator) "relators/prf"))) "the address of another relator")
        (is (= :flagged (x/verdict :linked-art (r code) #(str/replace % term "stage director"))) "the term of another")
        (is (= :flagged (x/verdict :linked-art (r code) #(str/replace % (re-pattern (str "\"classified_as\":\\[\\{[^\\[\\]]*" term "[^\\[\\]]*\\],?")) ""))) "no function")))
    (testing "beside a named function, both are said"
      (let [two (x/record :intermarc ["245" "1 " "a" "Vue"] ["702" "  " "a" "Petit" "m" "Jean" "4" "3200" "4" "3150"])]
        (is (= #{nil "Producteur"} (set (map #(get % "_label") (get (json/read-str (x/out :linked-art two)) "attributed_by")))))
        (is (= {} (x/faults two)))))
    (testing "beside one of a copy, the agent is"
      (let [owner (x/record :unimarc ["200" "1 " "a" "Vue"] ["702" " |" "a" "Opperman" "b" "Karl Ivanovič" "4" "570" "4" "390"])]
        (is (str/includes? (x/plain :linked-art owner) "Opperman, Karl Ivanovič"))
        (is (= {} (x/faults owner)))))
    (is (= {} (x/faults (r "3150"))))
    (is (= :flagged (x/verdict :linked-art (r "3150") #(str/replace % "\"Producteur\"" "\"3150\""))))))

(deftest the-language-of-no-text-is-said-by-its-name-or-declared
  (doseq [r [(x/record :intermarc ["008" "191207q-0100-0050            aaibr     i  001 "] ["051" "  " "a" "tdf" "b" "n"] ["245" "1 " "a" "Monnaie"])
             (x/record :unimarc ["101" "0 " "a" "xxx"] ["181" "  " "6" "01" "c" "sti" "2" "rdacontent"] ["200" "1 " "a" "Vue"])]
          to [:ntriples :linked-art]]
    (is (= :faithful (x/verdict to r)) (str to (x/lost to r)))))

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
