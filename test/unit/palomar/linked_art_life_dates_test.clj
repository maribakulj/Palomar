(ns palomar.linked-art-life-dates-test
  "The life dates of a person in Linked Art: its reference to a person has no place
   for them, so the activity that names it is described by a text that gives them
   (ADR 0292)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.marc-source :as s]))

(defn- texts
  "`[key content]` for each activity of the document of `r` described by a text of life dates."
  [r]
  (let [d (json/read-str (first (str/split-lines (s/output :linked-art r))))]
    (for [[k v] d, x (tree-seq coll? seq v)
          :when (and (map? x) (or (get x "carried_out_by") (get x "assigned")))
          t (get x "referred_to_by") :when (some #(= "Life Dates Statement" (get % "_label")) (get t "classified_as"))]
      [k (get t "content")])))

(def ^:private records
  {:intermarc (s/intermarc ["245  " "a" "T"] ["100  " "a" "Hugo" "m" "Victor" "d" "1802-1885" "4" "0070"] ["700  " "a" "Doré" "m" "Gustave" "d" "1832-1883" "4" "0440"]
                           ["710  " "a" "Ballets" "d" "1909-1929" "4" "0160"])
   :unimarc   (s/unimarc ["200  " "a" "T"] ["700  " "a" "Hugo" "b" "Victor" "f" "1802-1885" "4" "070"] ["702  " "a" "Doré" "b" "Gustave" "f" "1832-1883" "4" "440"])
   :marc21    (s/marc21 ["24510" "a" "T"] ["1001 " "a" "Hugo, Victor," "d" "1802-1885" "4" "aut"] ["7001 " "a" "Doré, Gustave," "d" "1832-1883" "4" "ill"])})

(deftest a-person-s-dates-are-said-once-where-he-is-named
  (doseq [[fmt src] records :let [r (s/record fmt src)]]
    (testing (name fmt)
      (is (= ["Doré, Gustave (1832-1883)" "Hugo, Victor (1802-1885)"] (sort (map second (texts r)))))
      (is (not-any? #{"1802-1885" "1832-1883"} (s/lost :linked-art r)))
      (is (= :faithful (s/verdict :linked-art r))))))

(deftest the-audit-sees-the-dates-of-another
  (let [r     (s/record :intermarc (records :intermarc))
        other #(str/replace % "1832-1883" "1802-1885")
        gone  #(str/replace % " (1832-1883)" "")]
    (doseq [f [other gone]
            :let [exports (update-in @#'convert/exporters [:linked-art :render] #(comp f %))]]
      (is (not= :faithful (with-redefs [convert/exporters exports] (s/verdict :linked-art r)))))))
