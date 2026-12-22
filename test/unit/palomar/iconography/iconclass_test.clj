(ns palomar.iconography.iconclass-test
  "The grammar of an Iconclass notation, the hierarchy its syntax and the
   published files state, and the reading of those files (an extract of the
   CC0 data under test/fixtures/iconography/iconclass)."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.iconography.iconclass :as ic]))

(def ^:private dir "test/fixtures/iconography/iconclass")
(def ^:private scheme (delay (ic/read-scheme dir {:langs ["en" "fr"]})))

(deftest a-notation-is-read-by-its-parts
  (doseq [[n parts] {"2"                 {:base "2"}
                     "25"                {:base "25"}
                     "140"               {:base "140"}
                     "25F23"             {:base "25F23"}
                     "25F23(LION)"       {:base "25F23" :names [["LION" ""]]}
                     "25F23(LION)(+46)"  {:base "25F23" :names [["LION" ""]] :key "46"}
                     "11H(JOHN THE BAPTIST)6" {:base "11H" :names [["JOHN THE BAPTIST" "6"]]}
                     "31AA231"           {:base "31AA231" :doubled? true}
                     "61BB2(JANAUSCHEK, Fanny)1" {:base "61BB2" :names [["JANAUSCHEK, Fanny" "1"]] :doubled? true}
                     "83(OVID, Metamorphoses XV)" {:base "83" :names [["OVID, Metamorphoses XV" ""]]}
                     "49C(+53)"          {:base "49C" :key "53"}}]
    (is (= parts (ic/parse n)) n)
    (is (= n (ic/unparse (ic/parse n))) (str n " is written back as read"))))

(deftest what-is-no-notation-is-refused
  (doseq [n [nil "" "F25" "25f23" "25F23(" "25F23()" "2(LION)" "25F23(+)" "25F23(+4a)" "25F(+4)23" "25J1" "Löwe" "25F23 (LION)" "25FG1" "253" "1401" "25F23(LION" "25F23(A(B))"]]
    (is (nil? (ic/parse n)) (pr-str n))))

(deftest an-iri-names-its-notation
  (testing "every form of the IRI found in museum records and in the published files names one notation"
    (doseq [iri ["https://iconclass.org/25F23(LION)(%2B46)" "http://iconclass.org/25F23%28LION%29%28%2B46%29"
                 "http://www.iconclass.org/rkd/25F23(LION)(+46)/" "https://iconclass.org/rkd/25F23(LION)(+46)"
                 "https://iconclass.org/25F23(LION)(+46).json"]]
      (is (= "25F23(LION)(+46)" (ic/iri->notation iri)) iri))
    (is (= "61BB2(JANAUSCHEK, Fanny)1" (ic/iri->notation "https://iconclass.org/61BB2(JANAUSCHEK,%20Fanny)1"))))
  (testing "another IRI, or one that names no notation, names none"
    (is (nil? (ic/iri->notation "http://vocab.getty.edu/aat/300011851")))
    (is (nil? (ic/iri->notation "https://iconclass.org/help/about")))
    (is (nil? (ic/iri->notation nil)))
    (is (nil? (ic/iri->notation "https://iconclass.org/25F%ZZ"))))
  (testing "a notation has one IRI, and it is well formed"
    (is (= "https://iconclass.org/25F23%28LION%29%28%2B46%29" (ic/notation->iri "25F23(LION)(+46)")))
    (is (= "https://iconclass.org/25F62%28Peterm%C3%A4nnchen%29" (ic/notation->iri "25F62(Petermännchen)")))
    (doseq [n ["25F23(LION)(+46)" "61BB2(JANAUSCHEK, Fanny)1" "25F62(Petermännchen)" "2"]]
      (is (= n (ic/iri->notation (ic/notation->iri n)))))))

(deftest the-syntax-of-a-notation-states-its-parent
  (doseq [[n p] {"2" nil "25" "2" "25F" "25" "25F2" "25F" "25F23" "25F2"
                 "25F23(...)" "25F23" "25F23(LION)" "25F23(...)" "25F23(LION)(+4)" "25F23(LION)" "25F23(LION)(+46)" "25F23(LION)(+4)"
                 "11H(JEROME)36" "11H(JEROME)3" "11H(JEROME)3" "11H(JEROME)"
                 "31AA" "31" "31AA2" "31AA"}]
    (is (= p (ic/syntactic-parent n)) n)))

(deftest the-published-files-are-read-as-a-scheme
  (let [s @scheme]
    (testing "a concept has its notation, its labels by language and its keywords"
      (let [c (ic/concept s "25F23(LION)")]
        (is (= "beasts of prey, predatory animals: lion" (get-in c [:labels "en"])))
        (is (= "animaux prédateurs : lion" (get-in c [:labels "fr"])))
        (is (contains? (set (get-in c [:alts "en"])) "lion"))))
    (testing "a keyed notation is a concept when its base takes the key, labelled as Iconclass labels it"
      (is (= "beasts of prey, predatory animals: lion (+ sleeping animal(s))"
             (get-in (ic/concept s "25F23(LION)(+46)") [:labels "en"])))
      (is (nil? (ic/concept s "25F23(LION)(+999)")) "a key its base does not take names nothing"))
    (testing "a name of the cataloguer's own is a concept where the base takes one: Iconclass leaves it open"
      (let [c (ic/concept s "25F23(OCELOT)")]
        (is (some? c))
        (is (= :named (:known c)) "it is not in the published list, and that is said")
        (is (= "beasts of prey, predatory animals (with NAME): OCELOT" (get-in c [:labels "en"])))))
    (testing "what Iconclass does not hold is no concept"
      (is (nil? (ic/concept s "25F9999")))
      (is (nil? (ic/concept s "31A(LION)")) "31A takes no name")
      (is (nil? (ic/concept s "nonsense"))))))

(deftest what-is-broader-is-read-off-the-syntax-and-held-by-the-schedules
  (let [s @scheme]
    (is (= #{"25F2"} (ic/broader s "25F23")))
    (is (= #{"25F23(LION)(+4)"} (ic/broader s "25F23(LION)(+46)")))
    (is (= #{"25F23(...)"} (ic/broader s "25F23(OCELOT)")))
    (testing "a doubled letter's counterpart is related, not broader, though the files list it so"
      (is (= #{"31"} (ic/broader s "31AA")))
      (is (= "31A" (ic/counterpart "31AA")))
      (is (= "25F23(LION)" (ic/counterpart "25FF23(LION)")))
      (is (nil? (ic/counterpart "25F23(LION)"))))
    (testing "a parent the schedules do not hold is passed over"
      (is (= #{"11"} (ic/broader s "11DD3")) "11DD is in no schedule"))
    (testing "ancestors, nearest first, each once with its distance"
      (is (= [["25F23(LION)(+4)" 1] ["25F23(LION)" 2] ["25F23(...)" 3] ["25F23" 4] ["25F2" 5] ["25F" 6] ["25" 7] ["2" 8]]
             (ic/ancestors s "25F23(LION)(+46)"))))))

(deftest the-fixture-is-an-extract-with-its-source
  (is (str/includes? (slurp (io/file dir "SOURCE.md")) "CC0")))
