(ns palomar.declared-kinds-test
  "What an indicator or a property says of a value is what its source says: the kind of a
   publisher's number and the added entry of a series (ADR 0312), the function of an agent
   assigned to a resource (ADR 0311)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as x]))

(defn- kit
  "A multimedia item of the contents `codes` with a publisher's number."
  [& codes]
  (apply x/record-of :intermarc "01295n0 m 2200027 h 45o " 
         (concat (for [c codes] ["051" "  " "a" c]) [["028" "  " "a" "12345" "b" "Nathan"] ["245" "1 " "a" "Jeu"]])))

(deftest a-number-is-of-a-sound-recording-only-where-there-is-sound
  (let [r (kit "txt" "sti")]
    (is (= ["50 $a12345$qNathan"] (x/marc (x/out :marc21 r) "028")))
    (is (= {} (x/faults r)))))

(def series
  (x/record :intermarc ["245" "1 " "a" "Étude"]
            ["295" "1 " "a" "Posebna izdanja" "v" "4"] ["295" "1 " "a" "Biblioteka" "v" "12"]
            ["410" "  " "t" "Posebna izdanja (Akademija nauka)" "v" "4"] ["410" "  " "t" "Biblioteka (Beograd)" "v" "12"]))

(deftest a-series-with-an-added-entry-says-so
  (is (= ["1" "1"] (map #(subs % 0 1) (x/marc (x/out :marc21 series) "490"))))
  (is (= {} (x/faults series)))
  (testing "the audit refuses the contrary"
    (is (= :flagged (x/verdict :marc21 series #(str/replace % "tag=\"490\" ind1=\"1\"" "tag=\"490\" ind1=\"0\""))))))

(def preface
  (x/record :intermarc ["245" "1 " "a" "Le titre"] ["700" "  " "a" "Petit" "m" "Jean" "4" "0080"]))

(deftest an-assignment-is-classified-by-the-function
  (let [nodes (filter map? (tree-seq coll? seq (json/read-str (first (str/split-lines (x/plain :linked-art preface))))))
        as    (filter #(= "AttributeAssignment" (get % "type")) nodes)]
    (is (= [["Auteur de l'argument" nil]] (for [a as] [(get-in a ["classified_as" 0 "_label"]) (get a "assigned_property")])))
    (is (= {} (x/faults preface))))
  (is (= :flagged (x/verdict :linked-art preface #(str/replace % "\"type\":\"AttributeAssignment\"" "\"type\":\"AttributeAssignment\",\"assigned_property\":\"urn:x:preface\"")))))

(def repeated
  (x/record :intermarc ["245" "1 " "a" "Le titre" "d" "Texte imprimé"] ["245" "1 " "a" "Le titre" "d" "Texte imprimé"]
            ["260" "  " "a" "Paris" "c" "Seuil" "d" "1990"] ["300" "  " "a" "Une note"] ["300" "  " "a" "Une note"]))

(deftest an-element-is-written-once
  (is (= {} (x/faults repeated)))
  (is (= 1 (count (re-seq #"Une note" (x/out :dc repeated)))))
  (is (= 1 (count (re-seq #"Une note" (x/out :mods repeated)))))
  (is (= 1 (count (x/marc (x/out :marc21 repeated) "500"))))
  (is (= 1 (count (re-seq #"Une note" (x/out :linked-art repeated)))))
  (doseq [[to re] [[:dc #"<dc:description>Une note</dc:description>"] [:mods #"<note[^>]*>Une note</note>"]
                   [:marc21 #"(?s)<datafield tag=\"500\".*?</datafield>"]]]
    (is (= :flagged (x/verdict to repeated #(str/replace % re "$0$0"))) (str to))))
