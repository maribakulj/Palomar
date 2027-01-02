(ns palomar.plugins.marc21.record-type-test
  "The type and the level of a MARC 21 record whose source leaves them blank in its
   leader and says them elsewhere (ADR 0290)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.marc-source :as s]
            [palomar.plugins.marc21.coded]))

(defn- of
  "Leader/06 and 07 of the MARC 21 record of source `src`, nil when none is written."
  [fmt src]
  (let [r (s/record fmt src)]
    (is (= :faithful (s/verdict :marc21 r)))
    (some-> (re-find #"<leader>.{6}(..)" (s/output :marc21 r)) second)))

(defn- unimarc [label & fs] (str/replace (apply s/unimarc ["200 1" "a" "T"] fs) "     cam  22     1  450 " label))
(defn- intermarc [leader & fs] (str/replace (apply s/intermarc ["245 1" "a" "T"] fs) "00456c0 m 2200027   45a " leader))

(def ^:private blank "          22        450 ")
(defn- content [& cs] (into ["181  " "2" "rdacontent"] (mapcat #(vector "c" %)) cs))
(def ^:private one-year ["100  " "a" "20240517d1810    u  y0frey50      ba"])

(deftest a-blank-label-is-read-from-the-coded-fields
  (testing "its content type says its type, its type of date that it is a monograph"
    (is (= "am" (of :unimarc (unimarc blank one-year (content "txt")))))
    (is (= "em" (of :unimarc (unimarc blank one-year (content "cri")))))
    (is (= "gm" (of :unimarc (unimarc "     a    22        450 " one-year (content "tdi"))))))
  (testing "nothing is guessed: two contents, a continuing resource, a manuscript"
    (is (nil? (of :unimarc (unimarc blank one-year (content "txt" "sti")))))
    (is (nil? (of :unimarc (unimarc blank one-year))))
    (is (nil? (of :unimarc (unimarc blank ["100  " "a" "20240517a18109999u  y0frey50      ba"] (content "txt")))))
    (is (nil? (of :unimarc (unimarc blank one-year (content "txt") ["200 1" "a" "U" "b" "Texte manuscrit"]))))))

(deftest a-recording-with-no-content-type-has-that-of-its-genre
  (let [g "00456c0 m 2200027   45g "]
    (is (= "im" (of :intermarc (intermarc g ["640 1" "b" "10300"]))))
    (is (= "jm" (of :intermarc (intermarc g ["640 1" "b" "11300"]))))
    (is (= "jm" (of :intermarc (intermarc g ["640 1" "b" "10300"] ["051  " "a" "prm"]))) "the content type it codes comes first")
    (is (nil? (of :intermarc (intermarc g))))))

(deftest a-site-that-is-updated-is-an-integrating-resource
  (let [src (intermarc "01571c01s 2200027 i245as" ["008" "151217c 2015                 frfre wd 7b      "] ["051  " "a" "txt"])
        r   (s/record :intermarc src)]
    (is (= "ai" (of :intermarc (str/replace src "i245as" "a245as"))))
    (is (= "as" (of :intermarc (str/replace (str/replace src "i245as" "a245as") " wd 7b" " md 7b"))))
    (testing "and the audit refuses it written as a serial"
      (let [r       (s/record :intermarc (str/replace src "i245as" "a245as"))
            serial  #(str/replace % #"(<leader>.{7})i" "$1s")
            exports (update-in @#'convert/exporters [:marc21 :render] #(comp serial %))]
        (is (not= :faithful (with-redefs [convert/exporters exports
                                          palomar.plugins.marc21.coded/record-type (fn [_] ["c" "a" "s"])]
                              (fidelity/verdict (fidelity/audit-record :marc21 r)))))))
    (is (some? r))))

(deftest cartographic-data-is-cartographic-material
  (let [src (unimarc blank one-year (content "crd"))]
    (is (= "em" (of :unimarc src)) "bdleader 06: e, not m for being data")
    (is (= "em" (of :unimarc (unimarc blank one-year (content "crd" "cri")))) "all its contents are cartographic")
    (testing "and the audit refuses it written as a computer file"
      (is (s/refused? :marc21 (s/record :unimarc src) #(str/replace % #"(<leader>.{6})e" "$1m"))))))

(deftest dates-are-unknown-only-when-no-year-is-known
  (let [dated  (fn [fmt src] (let [r (s/record fmt src)]
                               (is (= :faithful (s/verdict :marc21 r)))
                               (subs (second (re-find #"tag=\"008\">([^<]*)" (s/output :marc21 r))) 6 15)))
        um     (fn [level dates] (unimarc (str "     ca" level "  22     1  450 ") ["100  " "a" (str "20240517" dates "u  y0frey50      ba")]))
        im     (fn [level type y1] (intermarc (str "00456c0 " level " 2200027   45a ") ["008" (str "090101" type " " y1 "         frfre" (apply str (repeat 14 " ")))]))]
    (is (= ["u1879uuuu" "u19uuuuuu" "nuuuuuuuu"] (map #(dated :unimarc (um "s" %)) ["u1879    " "u19??    " "u????    "])) "a serial of a known year")
    (is (= ["s1879    " "nuuuuuuuu"] (map #(dated :unimarc (um "m" %)) ["u1879    " "u????    "])))
    (is (= ["u1879uuuu" "nuuuuuuuu"] (map #(dated :intermarc (im "s" "n" %)) ["1879" "????"])))
    (testing "and the audit refuses dates unknown beside a year"
      (is (s/refused? :marc21 (s/record :unimarc (um "s" "u1879    ")) #(str/replace % "u1879uuuu" "n1879uuuu"))))))
