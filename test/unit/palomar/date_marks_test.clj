(ns palomar.date-marks-test
  "What the year of a transcribed date is of, by the mark beside it
   (`events/date-marks`); only a mark says it, never any other word. And a name
   that says it distributes, beside one that only holds the word."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [clojure.test.check :as tc]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [palomar.fidelity.standard :as standard]
            [palomar.marc-source :as s]
            [palomar.plugins.events :as events]))

(def ^:private cases
  {:copyright    ["cop. 1998" "Cop. 1998." "copyright 1998" "c1998" "[c1998]" "©1998" "© 1998" "℗ 1998" "(c) 1998" "(p) 1998"
                  "P 1998" "p1998" "1998 (cop.)" "cop. 1998-1999" "cop. 1997, c1998"]
   :manufacture  ["impr. 1998" "imp. 1888" "imprimé en 1998" "impression 1998" "achevé d'imprimer 1998" "ach. d'impr. 1998"
                  "printed 1998" "1998 (impr.)" "1998 (imp.)" "1998 printing"]
   :distribution ["distrib. 1998"]
   :unspecified  ["DL 1998" "D.L. 1998" "D. L. 1998" "DLE 1998" "dépôt légal 1998" "Dépôt légal : 1998" "1998 (DL)" "D.L. 4e trim. 1998"
                  "enr. 1998" "enregistré en mai 1998" "prod. 1998" "DL 1998, cop. 1997"]
   nil           ["1998" "[1998]" "1998-" "198?" "19.." "1976 (printemps)" "1998 (Paris)" "1998 (première éd.)" "1998 [compact disc]"
                  "1850 (circa)" "1930 (ca)" "c. 1850" "ca. 1850" "ca 1850" "1998 (printed in France)" "1998 (Paris, impr. Dupont)"
                  "1998, cop. 1997" "1997, DL 1998" "1998 (c'est-à-dire 1997)" "1998 (prix)" "imprimerie 1998" "1998 (collection)"
                  "printemps 1998" "Paris 1998" "s.d." ""]})

(deftest only-a-mark-says-what-a-year-is-of
  (doseq [[nature dates] cases d dates]
    (is (= nature (events/date-nature d)) (pr-str d))))

(deftest the-audit-s-own-table-contradicts-none-of-them
  (doseq [[nature dates] cases d dates]
    (is (contains? (if (= :unspecified nature) #{:other :several} #{nature}) (standard/date-nature d)) (pr-str d))))

(def ^:private gen-year (gen/fmap str (gen/choose 1450 2030)))

(def ^:private marks
  {:copyright ["cop." "copyright" "©" "℗" "c"] :manufacture ["impr." "imp." "printed"] :unspecified ["DL" "D.L." "dépôt légal" "enr."] :distribution ["distrib."]})

(def ^:private gen-mark (gen/elements (for [[k ms] marks m ms] [k m])))

(def ^:private any-mark (into #{"p" "prod" "print" "printing" "dle"} (map #(str/replace (str/lower-case %) "." "")) (mapcat val marks)))

(def ^:private gen-word
  "A word that is no mark, of any letters."
  (gen/such-that #(not (any-mark (str/lower-case %)))
                 (gen/fmap str/join (gen/vector (gen/elements (seq "abcdeéilnoprstuCDLP")) 2 12)) 100))

(defn- holds [p] (let [r (tc/quick-check 400 p)] (is (:pass? r) (pr-str (:shrunk r)))))

(deftest a-mark-by-every-year-says-it-and-nothing-else-does
  (testing "a mark before its year, or after it in brackets of its own, case and brackets aside"
    (holds (prop/for-all [[k m] gen-mark y gen-year up? gen/boolean b? gen/boolean]
                         (let [m (if (and up? (not= "c" m)) (str/upper-case m) m) w (if b? #(str "[" % "]") identity)]
                           (and (= k (events/date-nature (w (str m " " y))))
                                (= k (events/date-nature (w (str y " (" m ")")))))))))
  (testing "a word that is no mark never does"
    (holds (prop/for-all [w gen-word y gen-year]
                         (every? #(nil? (events/date-nature %)) [(str w " " y) (str y " (" w ")") (str y " [" w "]") (str w ". " y)]))))
  (testing "nor a mark by one year of two"
    (holds (prop/for-all [[_ m] gen-mark y gen-year z gen-year]
                         (nil? (events/date-nature (str y ", " m " " z))))))
  (testing "two natures make a date of no one event"
    (holds (prop/for-all [[k m] gen-mark [l n] gen-mark y gen-year z gen-year]
                         (= (if (= k l) k :unspecified) (events/date-nature (str m " " y ", " n " " z)))))))

(deftest no-target-says-more-of-a-year-than-its-mark
  (doseq [d ["1976 (printemps)" "1998 (Paris)" "1998 [compact disc]" "1850 (circa)" "c. 1850"]
          :let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "Paris :" "b" "X," "c" d]))]]
    (testing d
      (is (str/includes? (s/output :mods r) "<dateIssued>"))
      (is (not (re-find #"copyrightDate" (s/output :mods r))))
      (is (not (str/includes? (s/output :linked-art r) "Copyright Statement")))))
  (doseq [d ["D.L. 1998" "imp. 1888"]
          :let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "Paris :" "b" "X," "c" d]))]]
    (testing d
      (is (not (re-find #"dateIssued|copyrightDate" (s/output :mods r))))
      (is (not (str/includes? (s/output :linked-art r) "Copyright Statement")))
      (doseq [to s/targets] (is (= :faithful (s/verdict to r)) (str to))))))

(deftest a-name-that-holds-the-word-is-a-name
  (is (not (events/distributor? "Hachette diffusion")))
  (is (= "Hachette diffusion" (events/agent-name "Hachette diffusion")))
  (testing "a statement of two agents names neither"
    (is (nil? (events/agent-name "Le Seuil, diff. Belin")))
    (is (nil? (events/agent-name "Le Seuil [distrib. Sodis]")))
    (is (= "Le Seuil" (events/agent-name "Le Seuil [distrib.]"))))
  (let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "Paris :" "b" "Le Seuil, diff. Belin," "c" "1998"]))]
    (testing "it stays transcribed"
      (is (str/includes? (s/output :mods r) "Le Seuil, diff. Belin"))
      (is (str/includes? (s/output :linked-art r) "Le Seuil, diff. Belin"))
      (is (not (re-find #"\"_label\":\"(Le Seuil|Belin|Le Seuil, diff. Belin)\"" (s/output :linked-art r)))))
    (doseq [to s/targets] (is (= :faithful (s/verdict to r)) (str to)))))
