(ns palomar.odd-field-test
  "Fields of a shape a cataloguer may give them and few records have: what each
   target says of them, and that the audit agrees."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(def ^:private title ["24510" "a" "A title"])
(defn- m21 [& fs] (s/record :marc21 (apply s/marc21 title fs)))
(defn- faithful [r] (doseq [to s/targets] (is (= :faithful (s/verdict to r)) (str to " " (pr-str (select-keys (s/audit to r) [:unaccounted :invented :misattributed]))))))
(defn- starts [r tag] (map #(subs % 0 (min 40 (count %))) (re-seq (re-pattern (str "(?:tag=\"" tag "\" )[^>]*>")) (s/output :marc21 r))))

(deftest a-note-keeps-the-indicator-its-source-gives
  (doseq [[tag i] [["521" " "] ["521" "1"] ["521" "2"] ["521" "8"] ["505" "0"] ["505" "2"] ["511" "0"] ["511" "1"] ["520" " "] ["520" "3"]]
          :let [r (m21 [(str tag i " ") "a" "Some words."])]]
    (testing (str tag " " i)
      (is (= [(str "tag=\"" tag "\" ind1=\"" i "\" ind2=\" \">")] (starts r tag)))
      (is (= :faithful (s/verdict :marc21 r)))))
  (testing "one of another format takes the constant of no display"
    (let [r (s/record :unimarc (s/unimarc ["200  " "a" "T"] ["333  " "a" "Pour enfants"]))]
      (is (= ["tag=\"521\" ind1=\"8\" ind2=\" \">"] (starts r "521")))
      (is (= :faithful (s/verdict :marc21 r))))))

(deftest a-260-with-a-publisher-and-a-printer
  (faithful (m21 ["260  " "a" "New York :" "b" "Knopf ;" "b" "Distributed by Random House," "c" "1998" "e" "(Boston :" "f" "Printer)"]))
  (faithful (m21 ["260  " "a" "Paris :" "b" "X," "c" "1998" "f" "Impr. Dupont"])))

(deftest a-title-field-without-a-title-proper
  (doseq [lead [["245  " "e" "a complement"] ["245  " "f" "Someone"]]
          :let [r (s/record :intermarc (s/intermarc lead ["245  " "a" "Real title" "f" "Resp"]))
                o (s/output :marc21 r)]]
    (testing (pr-str lead)
      (is (= 1 (count (re-seq #"tag=\"245\"" o))))
      (is (re-find #"(?s)tag=\"245\"[^>]*><subfield code=\"a\">Real title" o))
      (faithful r))))

(deftest punctuation-alone-is-no-value
  (testing "the closing mark of a medium or of a title is no part of it"
    (let [r (s/record :marc21 (s/marc21 ["24510" "a" "Ala itke, aitini =" "h" "[sound recording] :" "b" "Weep not, mother"]))]
      (is (not (re-find #"\] :" (s/output :dc r))))
      (is (not (re-find #"aitini =\"" (s/output :linked-art r))))
      (faithful r)))
  (testing "a subfield of marks alone names nothing, and is declared"
    (let [r (m21 ["260  " "a" "Paris" "b" ":" "c" "1998"])]
      (is (not (re-find #"<dc:publisher>\s*:" (s/output :dc r))))
      (is (contains? (set (map #(get-in % [:detail :loss/value]) (:diagnostics r))) ":") "by the reading")
      (faithful r)))
  (testing "a title may be one"
    (is (str/includes? (s/output :dc (s/record :marc21 (s/marc21 ["24510" "a" "?"]))) "<dc:title>?</dc:title>"))))

(deftest a-second-title-statement-is-written-once-and-not-declared-lost
  (let [r (m21 ["24510" "a" "Another title" "c" "by someone"]) o (s/output :marc21 r)]
    (is (= 1 (count (re-seq #"tag=\"245\"" o))))
    (is (= 1 (count (re-seq #"Another title" o))))
    (is (not (contains? (s/lost :marc21 r) "Another title")))
    (is (contains? (s/lost :marc21 r) "by someone"))
    (faithful r)))

(deftest a-film-is-no-text-of-its-director
  (let [film (fn [ldr form] (s/record :marc21 (s/marc21-of ldr ["008" (str "980101s1998    fr 090            " form "v fre d")] title ["1001 " "a" "Varda, Agnès"])))
        class #(re-find #"LinguisticObject|VisualItem" (s/output :linked-art %))]
    (is (= "VisualItem" (class (film "00000cgm a2200000 a 4500" " "))))
    (is (= "VisualItem" (class (film "00000cgm a2200000 a 4500" "s"))) "a slide")
    (is (= "LinguisticObject" (class (film "00000cam a2200000 a 4500" " "))) "the same of a book")
    (faithful (film "00000cgm a2200000 a 4500" " "))))
