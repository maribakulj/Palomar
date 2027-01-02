(ns palomar.term-lists-test
  "The list a heading comes from: the code MARC 21 gives it, the node a graph
   makes of a concept, which is its list and its number and never its label
   alone, and a mark the source keeps after a term."
  (:require [clojure.string :as str]
            [clojure.test :refer [are deftest is testing]]
            [palomar.marc-source :as ms]
            [palomar.model :as model]
            [palomar.plugins.subjects :as subjects]))

(def ^:private title ["245  " "a" "T"])

(defn- im [& fs] (ms/record :intermarc (apply ms/intermarc title fs)))
(defn- um [& fs] (ms/record :unimarc (apply ms/unimarc ["200 1" "a" "T"] fs)))

(deftest a-list-takes-its-code-in-marc-21
  (are [line field] (= [line] (ms/written (im field) "650" "651"))
    "650 _7 $a Industries $2 fast"  ["615 6" "a" "Industries" "2" "Faceted application of subject terminology"]
    "651 _7 $a Europe $2 fast"      ["615 7" "a" "Europe" "2" "Faceted application of subject terminology"]
    "650 _7 $a Spiele $2 gnd"       ["615 6" "a" "Spiele" "2" "Gemeinsame Normdatei "]
    "650 _7 $a Spiele $2 swd"       ["615 6" "a" "Spiele" "2" "Schlagwortnormdatei"]
    "650 _7 $a Games $2 sears"      ["615 6" "a" "Games" "2" "Sears list of subject headings"]
    "650 _7 $a Spiele $2 idsbb"     ["615 6" "a" "Spiele" "2" "Thesaurus IDS Basel Bern"]
    "650 _2 $a Play"                ["615 6" "a" "Play" "2" "mesh"])
  (testing "a list of classification sources is none of genres: bd655 $2"
    (let [r (um ["608  " "a" "fiction" "2" "frTAV"])]
      (is (= ["655 _4 $a fiction"] (ms/written r "655")))
      (is (contains? (ms/lost :marc21 r) "frTAV"))
      (is (ms/refused? :marc21 r #(str/replace % "ind2=\"4\"><subfield code=\"a\">fiction</subfield>" "ind2=\"7\"><subfield code=\"a\">fiction</subfield><subfield code=\"2\">frtav</subfield>")))))
  (is (= ["655 _7 $a Factum $2 ram"] (ms/written (um ["608  " "a" "Factum" "2" "rameau"]) "655")) "one of subject headings serves for genres too")
  (is (= ["650 _7 $a Photographie $2 frtav"] (ms/written (um ["615  " "a" "Photographie" "2" "frTAV"]) "650")))
  (testing "the list a heading names itself is its own, whatever its field implies"
    (let [r (im ["606  " "a" "Europe" "2" "fast"] ["607  " "a" "Lyon" "2" "lcsh"] ["606  " "a" "Asie"])]
      (is (= ["650 _7 $a Europe $2 fast" "650 _7 $a Asie $2 ram" "651 _0 $a Lyon"] (sort-by #(subs % 0 3) (ms/written r "650" "651"))))
      (is (= [] (ms/flagged r)))
      (is (not (contains? (ms/lost :mods r) :intermarc/f606_2)))
      (is (ms/refused? :marc21 r #(str/replace % "code=\"2\">fast" "code=\"2\">ram")))))
  (testing "a list with no code is not named, and its loss says so"
    (let [r (um ["608  " "a" "fiction" "2" "frTCP"])]
      (is (= ["655 _4 $a fiction"] (ms/written r "655")))
      (is (contains? (ms/lost :marc21 r) "frTCP"))))
  (testing "another code is a fault the audit sees"
    (is (= [] (ms/flagged (um ["608  " "a" "fiction" "2" "frTAV"]))))))

(defn- concepts
  "The nodes of `r` labelled `label`, each `[lists numbers]`."
  [r label]
  (let [as   (:assertions r)
        of   (fn [p s] (for [a as :when (and (= p (:predicate a)) (= s (:subject a)))] (:value a)))
        text (fn [n] (first (of :crm/P190_has_symbolic_content n)))]
    (set (for [a as :when (and (= :crm/P190_has_symbolic_content (:predicate a)) (= label (:value a))
                               (some #(and (= (:subject a) (:id %)) (#{:crm/E55_Type :crm/E53_Place} (:kind %))) (:entities r)))
               :let [n (:subject a)]]
           (set (for [b as :when (and (= :crm/P71_lists (:predicate b)) (= n (get-in b [:value :value/target])))] (text (:subject b))))))))

(deftest a-concept-is-its-list-and-its-number
  (let [r (im ["606  " "3" "11950233" "a" "Industries" "3" "11931301" "y" "Europe"] ["615 7" "a" "Europe" "2" "Faceted application of subject terminology"])]
    (is (= #{#{"rameau"} #{"Faceted application of subject terminology"}} (concepts r "Europe")))
    (is (= [] (ms/flagged r))))
  (let [r (um ["606  " "3" "12647723" "a" "Camps" "3" "12010336" "x" "Photographie" "2" "rameau"] ["615  " "a" "Photographie" "2" "frTAV"])]
    (is (= #{#{"rameau"} #{"frTAV"}} (concepts r "Photographie")))
    (is (= [] (ms/flagged r))))
  (testing "two numbers of one label in one list are two concepts"
    (let [r (um ["606  " "3" "1" "a" "Mercure" "2" "rameau"] ["606  " "3" "2" "a" "Mercure" "2" "rameau"])
          nodes (set (vals (subjects/linked-nodes r)))]
      (is (= 2 (count nodes)))))
  (testing "one list and one number are one"
    (let [r (um ["606  " "3" "1" "a" "Mercure" "2" "rameau"] ["606  " "3" "1" "a" "Mercure" "2" "rameau"])]
      (is (= 1 (count (set (vals (subjects/linked-nodes r)))))))))

(deftest the-audit-sees-two-lists-merged
  (let [r     (um ["606  " "3" "12647723" "a" "Camps" "3" "12010336" "x" "Photographie" "2" "rameau"] ["615  " "a" "Photographie" "2" "frTAV"])
        nodes (distinct (for [a (:assertions r) :when (and (= :crm/P190_has_symbolic_content (:predicate a)) (= "Photographie" (:value a))
                                                           (some #(and (= (:subject a) (:id %)) (= :crm/E55_Type (:kind %))) (:entities r)))]
                          (:subject a)))
        [a b] nodes
        ;; the two nodes of the term made one, as a label alone would make them
        merged (update r :assertions
                       (partial mapv (fn [x] (cond-> x
                                               (= b (:subject x)) (assoc :subject a)
                                               (= b (get-in x [:value :value/target])) (assoc :value (model/reference a))))))]
    (is (= 2 (count nodes)))
    (is (not= :faithful (ms/verdict :ntriples merged)))))

(deftest a-compound-heading-is-built-of-what-its-list-lists
  (let [r (um ["606  " "3" "11933111" "a" "Photographes" "3" "11975995" "z" "XXe siècle" "2" "rameau"])]
    (testing "the list holds its terms, not the heading made of them, whose loss names the field"
      (is (= #{#{"rameau"}} (concepts r "Photographes")))
      (is (contains? (ms/lost :ntriples r) "rameau")))
    (is (= [] (ms/flagged r)))))

(deftest the-mark-of-a-former-file-stays-with-its-term
  (let [r (im ["619 6" "a" "Alluvions" "x" "Propriété" "z" "Factums FN"] ["619 7" "a" "Sandouville" "g" "Seine-Maritime" "z" "Factums FN"])]
    (is (= ["653 _0 $a Alluvions -- Propriété (Factums FN)" "653 _5 $a Sandouville (Seine-Maritime) (Factums FN)"] (ms/written r "653")))
    (is (str/includes? (ms/output :dc r) "Alluvions -- Propriété (Factums FN)"))
    (is (= [] (ms/flagged r)))))

(deftest where-a-place-is-stays-with-it
  (let [r (im ["606  " "3" "12002562" "z" "Histoire" "a" "Expositions" "3" "13509059" "y" "Fontfroide" "yy" "Aude, France"])]
    (is (= ["650 _7 $a Expositions $y Histoire $z Fontfroide (Aude, France) $2 ram"] (ms/written r "650")))
    (is (= [] (ms/flagged r))))
  (testing "the coded bounds of a period are not its words"
    (let [r (im ["606  " "3" "1" "a" "Dessin" "3" "2" "z" "XVIe siècle" "zz" "1501 1600"])]
      (is (= ["650 _7 $a Dessin $y XVIe siècle $2 ram"] (ms/written r "650")))
      (is (contains? (ms/lost :marc21 r) :intermarc/f606_zz))
      (is (= [] (ms/flagged r))))))

(deftest a-body-of-no-stated-form-is-an-index-term
  (testing "a 610 has no first indicator for a name whose form is not stated"
    (let [r (ms/record :intermarc (ms/intermarc ["245  " "a" "T"] ["615 1" "a" "Holocaust, Jewish (1939-1945)" "2" "Faceted application of subject terminology"]
                                                ["615 1" "a" "Société de géographie" "2" "lcsh"]))
          ls (filter #(str/starts-with? % "6") (ms/lines r))]
      (is (= ["610 20 $a Société de géographie" "653 _2 $a Holocaust, Jewish (1939-1945)"] (sort ls)))
      (is (contains? (ms/lost :marc21 r) "Faceted application of subject terminology") "its list is declared lost")
      (is (= :faithful (ms/verdict :marc21 r))))))
