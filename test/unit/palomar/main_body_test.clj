(ns palomar.main-body-test
  "The body that drew a map is of its main responsibility when no heading is: the BnF's
   INTERMARC 710 `$4 0150` and its UNIMARC 710 and 711 `$4 180` say the same."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.marc-source :as s]))

(def ^:private kart ["a" "Kartförlaget" "c" "Gävle, Suède"])
(def ^:private lant ["a" "Lantmäteriet kartcentrum" "c" "Stockholm"])
(defn- field [tag & sfs] (into [tag] (apply concat sfs)))
(defn- im [& fs] (s/record :intermarc (apply s/intermarc ["245 1" "a" "Carte"] fs)))
(defn- um [& fs] (s/record :unimarc (apply s/unimarc ["200 1" "a" "Carte"] fs)))
(defn- said [r] (mapv (comp vec rest) (re-seq #"<dc:(creator|contributor)>([^<]*)" (s/output :dc r))))

(deftest the-bodies-that-drew-a-map-none-heads-are-its-creators
  (let [both [["creator" "Kartförlaget (Gävle, Suède)"] ["creator" "Lantmäteriet kartcentrum (Stockholm)"]]
        i    (im (field "710  " kart ["4" "0150"]) (field "710  " lant ["4" "0150"]))
        e    (im (field "710  " kart ["4" "0360" "4" "0150"]) (field "710  " lant ["4" "0150"]))
        u    (um (field "710  " kart ["4" "180"]) (field "711  " lant ["4" "180"]))]
    (doseq [r [i e u]]
      (is (= both (said r)))
      (is (= [] (s/flagged r)))
      (is (s/refused? :dc r #(str/replace % #"dc:creator>(Lantm[^<]*)</dc:creator" "dc:contributor>$1</dc:contributor")) "the audit reads it in the source"))
    (is (= (s/written i "110" "710") (s/written u "110" "710")))))

(deftest another-body-stays-a-contributor
  (is (= [["creator" "Hugo, Victor"] ["contributor" "Kartförlaget (Gävle, Suède)"]]
         (said (im ["100  " "a" "Hugo" "m" "Victor" "4" "0070"] (field "710  " kart ["4" "0150"])))) "a map that somebody heads")
  (is (= [["contributor" "Kartförlaget (Gävle, Suède)"]] (said (im (field "710  " kart ["4" "0360"])))) "one that edits")
  (is (= [["creator" "Lantmäteriet kartcentrum (Stockholm)"] ["contributor" "Kartförlaget (Gävle, Suède)"]]
         (said (um (field "710  " lant ["4" "070"]) (field "711  " kart ["4" "180"]))))))

(deftest a-meeting-s-number-date-and-place-are-written-and-not-lost
  (let [r    (s/record :marc21 (s/marc21 ["24500" "a" "T"] ["7112 " "a" "Colloque X" "n" "(2nd :" "d" "2009 :" "c" "Lyon)"] ["7102 " "a" "Body" "n" "(3rd)"]))
        lost (s/lost :marc21 r)]
    (is (= ["711 2_ $a Colloque X $n (2nd : $d 2009 : $c Lyon)"] (s/written r "711")))
    (is (not-any? lost [:marc21/f711_n :marc21/f711_d :marc21/f711_c]))
    (is (contains? lost :marc21/f710_n) "a body's is written nowhere")
    (is (= :faithful (s/verdict :marc21 r)))
    (is (s/refused? :marc21 r #(str/replace % "<subfield code=\"c\">Lyon)</subfield>" "")) "and its absence is a fault, no loss naming it")))

(deftest the-loss-of-a-part-names-the-subfield-it-was-read-from
  (let [r    (im ["245 1" "a" "Journal d'un fou" "f" "adaptation de Sylvie Luneau et Roger Coggio" "j" "Roger Coggio"] ["260 1" "a" "Barcelona" "c" "Difusión" "i" "2016"])
        lost (s/lost :dc r)]
    (is (every? lost [:intermarc/f245_f :intermarc/f245_j :intermarc/f260_a :intermarc/f260_i]))))
