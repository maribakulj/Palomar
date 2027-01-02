(ns palomar.declared-kinds-test
  "What an indicator or a property says of a value is what its source says: the kind of a
   publisher's number and the added entry of a series (ADR 0312), the function of an agent
   assigned to a resource (ADR 0311)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as x]
            [palomar.plugins.content :as content]
            [palomar.plugins.lrmoo.linked-art :as linked-art]))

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

(deftest a-uniform-title-with-no-name-is-the-main-entry
  (let [title ["145" "  " "a" "Turrican" "m" "anglais"]
        alone (x/record :intermarc title ["245" "1 " "a" "Le titre"])
        named (x/record :intermarc ["100" "  " "a" "Petit" "m" "Jean" "4" "0070"] title ["245" "1 " "a" "Le titre"])
        of    (fn [r] (mapv #(vec (x/marc (x/out :marc21 r) %)) ["130" "240" "245"]))]
    (is (= [["0_ $aTurrican.$langlais"] [] ["10 $aLe titre"]] (of alone)))
    (is (= [[] ["10 $aTurrican.$langlais"] ["10 $aLe titre"]] (of named)))
    (doseq [r [alone named]] (is (= {} (x/faults r))))
    (testing "the audit refuses a 240 without a name, and a title that says there is no main entry"
      (is (= :flagged (x/verdict :marc21 alone #(str/replace % "tag=\"130\" ind1=\"0\" ind2=\" \"" "tag=\"240\" ind1=\"1\" ind2=\"0\""))))
      (is (= :flagged (x/verdict :marc21 alone #(str/replace % "tag=\"245\" ind1=\"1\"" "tag=\"245\" ind1=\"0\"")))))))

(deftest an-arrangement-has-its-own-subfield
  (let [r (x/record :intermarc ["144" "  " "a" "Concertos" "b" "Piano" "l" "Arr. pour deux pianos"] ["245" "1 " "a" "Le titre"])]
    (is (= ["0_ $aConcertos.$mPiano.$oArr. pour deux pianos"] (x/marc (x/out :marc21 r) "130")))
    (is (= {} (x/faults r)))
    (is (= :flagged (x/verdict :marc21 r #(str/replace % "code=\"o\">Arr" "code=\"k\">Arr"))))))

(deftest a-number-of-a-book-is-of-no-recording
  (let [r (x/record-of :intermarc "01295n0 m 2200027 h 45r "
                       ["028" "  " "e" "Nathan" "a" "12345" "b" "livre" "a" "678" "b" "disque compact"] ["051" "  " "a" "prm"] ["245" "1 " "a" "Jeu"])]
    (is (= ["5" "0"] (map #(subs % 0 1) (sort-by #(str/includes? % "678") (x/marc (x/out :marc21 r) "028")))))
    (is (= {} (x/faults r)))))

(def address
  (x/record :unimarc ["200" "1 " "a" "Le titre"] ["856" "4 " "u" "162522"] ["856" "4 " "u" "ftp.example.org/a"] ["856" "4 " "u" "http://example.org/b"]))

(deftest an-access-point-is-a-uri
  (let [points (for [d (str/split-lines (x/plain :linked-art address)) m (tree-seq coll? seq (json/read-str d)) :when (map? m) p (get m "access_point")] (get p "id"))]
    (is (= ["http://example.org/b"] (distinct points)))
    (is (contains? (x/lost :linked-art address) [:canon/digital-object "162522"]))
    (is (= {} (x/faults address)))
    (is (= :flagged (x/verdict :linked-art address #(str/replace % #"http:(?:\\?/){2}example.org\\?/b" "162522"))))))

(deftest the-access-method-is-the-one-of-the-source
  (is (every? #(str/starts-with? % "4") (x/marc (x/out :marc21 address) "856")))
  (is (= :flagged (x/verdict :marc21 address #(str/replace-first % "tag=\"856\" ind1=\"4\"" "tag=\"856\" ind1=\"1\"")))))

(deftest a-thing-called-an-object-is-a-made-thing
  (let [thing (fn [d & more] (apply x/record-of :intermarc "01099c0 m 2200027   45p " ["051" "  " "a" "tdf" "a" "sti" "b" "n"] ["051" "  " "a" "txt" "b" "n"]
                                    ["243" "1 " "a" "Publicité pour un café" "d" d "e" "éventail"] more))
        types (fn [r] (into #{} (map #(get (json/read-str %) "type")) (str/split-lines (x/out :linked-art r))))]
    (is (contains? (types (thing "Objet")) "HumanMadeObject"))
    (is (= {} (x/faults (thing "Objet"))))
    (is (not (contains? (types (thing "Image fixe")) "HumanMadeObject")))
    (testing "one with a publisher's number is of an edition"
      (is (not (contains? (types (thing "Objet" ["028" "  " "a" "12345"])) "HumanMadeObject"))))
    (is (= :flagged (x/verdict :linked-art (thing "Objet") #(str/replace % "\"type\":\"HumanMadeObject\"" "\"type\":\"PropositionalObject\""))))
    (testing "the audit does not take the converter's word for it"
      (with-redefs [content/object? (constantly false)]
        (is (= :flagged (x/verdict :linked-art (thing "Objet"))))))))

(deftest what-an-imprint-says-and-linked-art-has-no-place-for-is-declared
  (testing "a distribution, of a resource of a class with no activities"
    (let [r (x/record-of :intermarc "00964n3 m 22000271e 45g " ["051" "  " "a" "prm" "b" "s"] ["245" "1 " "a" "Un disque"]
                         ["260" " 2" "a" "[France]" "c" "Idol" "d" "2019"])]
      (is (contains? (into #{} (map first) (x/lost :linked-art r)) :crm/P16_used_specific_object))
      (is (= {} (x/faults r)))
      (is (= :flagged (x/verdict :linked-art r #(str/replace % "Distribution Statement" "Publication Statement"))))))
  (testing "another name of a place"
    (let [r (x/record :intermarc ["245" "1 " "a" "Un livre"] ["260" "  " "a" "Thessaloníkī" "c" "Panepistimio" "d" "2019"] ["260" "  " "a" "Thessaloniki" "c" "University studio press" "d" "2019"])]
      (is (contains? (x/lost :linked-art r) [:intermarc/f260_a "Thessaloniki"]))
      (is (= {} (x/faults r)))
      (with-redefs-fn {#'linked-art/other-name-losses (constantly nil)}
        #(is (= :flagged (x/verdict :linked-art r)))))))
