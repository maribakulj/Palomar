(ns palomar.made-not-published-test
  "An INTERMARC resource that was made and not published, a made object or a
   manuscript, of a text, of music or of maps: its imprint is of its production,
   in every target."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(defn- of-type [c f009 & fs]
  (s/record :intermarc (str/replace (apply s/intermarc (cond->> fs f009 (cons ["009" f009]))) "45a " (str "45" c " "))))

(def ^:private imprint [["245  " "a" "Un titre"] ["260 1" "a" "Paris" "c" "Atelier X" "d" "1950"]])

(deftest what-is-made-is-not-said-published
  (doseq [[what c f009] [["a manuscript" "t" nil] ["a music manuscript" "c" "cd"] ["a manuscript map" "e" "cd"] ["an object" "o" nil]]
          :let [r (apply of-type c f009 imprint)]]
    (testing what
      (is (= ["264 _0 $a Paris : $b Atelier X, $c 1950"] (s/written r "260" "264")))
      (let [mods (s/output :mods r)]
        (is (str/includes? mods "<originInfo eventType=\"production\">"))
        (is (str/includes? mods "<dateCreated>1950</dateCreated>"))
        (is (not (re-find #"dateIssued" mods))))
      (is (not (str/includes? (s/output :dc r) "dc:publisher")))
      (is (= [] (s/flagged r))))))

(deftest what-is-printed-is-published
  (doseq [[what c f009] [["a book" "a" nil] ["printed music" "c" "cc"] ["a printed map" "e" "ci"] ["music whose form is not said" "c" nil]]
          :let [r (apply of-type c f009 imprint)]]
    (testing what
      (is (str/includes? (s/output :mods r) "<dateIssued>1950</dateIssued>"))
      (is (str/includes? (s/output :dc r) "<dc:publisher>Atelier X</dc:publisher>"))
      (is (= [] (s/flagged r))))))

(deftest a-manuscript-is-typed-as-one
  (doseq [[c f009 type-of] [["c" "cd" "d"] ["e" "cd" "f"] ["c" "cc" "c"] ["e" "ci" "e"]]
          :let [out (s/output :marc21 (apply of-type c f009 imprint))]]
    (is (= type-of (subs (second (re-find #"<leader>(.*?)</leader>" out)) 6 7)) (str c f009))))
