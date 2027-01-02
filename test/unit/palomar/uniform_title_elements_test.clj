(ns palomar.uniform-title-elements-test
  "Each element of a BnF uniform title is where MARC 21 and MODS have it (ADR 0256)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as mxc]))

(def ^:private title-of {:intermarc "245" :unimarc "200"})

(defn- of [fmt field] (mxc/record fmt field [(title-of fmt) "1 " "a" "Titre"]))

(deftest each-element-has-its-subfield
  (doseq [[fmt field want]
          [[:intermarc ["145" "  " "3" "17153343" "w" ".0..b.eng." "a" "Turrican" "u" "02" "h" "II" "i" "The final fight" "m" "anglais" "q" "Amiga"]
            "0_ $aTurrican.$nII.$pThe final fight.$langlais.$sAmiga"]
           [:intermarc ["145" "  " "a" "G.I. Blues" "f" "film" "d" "1960" "m" "anglais"] "0_ $aG.I. Blues.$gfilm.$f1960.$langlais"]
           [:intermarc ["145" "  " "a" "Atlas" "e" "CM" "f" "logiciel"] "0_ $aAtlas.$gCM.$glogiciel"]
           [:intermarc ["145" "  " "a" "Home" "f" "jeu vidéo" "d" "2019" "e" "Lille"] "0_ $aHome.$gjeu vidéo.$f2019.$gLille"]
           [:intermarc ["144" "  " "a" "Klavierstücke" "b" "Piano" "p" "Op. 72" "n" "No 4" "l" "Choix"] "0_ $aKlavierstücke.$mPiano.$nOp. 72.$nNo 4.$kChoix"]
           [:unimarc ["500" "1 " "a" "Messa" "h" "II" "i" "Kyrie" "l" "Extension" "m" "latin" "n" "film" "q" "Amiga" "r" "Piano" "s" "Op. 5" "u" "Ré majeur" "w" "Extrait"]
            "0_ $aMessa.$nII.$pKyrie.$kExtension.$llatin.$gfilm.$sAmiga.$mPiano.$nOp. 5.$rRé majeur.$kExtrait"]]]
    (testing (pr-str field)
      (let [r (of fmt field)]
        (is (= [want] (mxc/marc (mxc/out :marc21 r) "130")))
        (is (= {} (mxc/faults r)))
        (is (not-any? #(= :canon/uniform-title (first %)) (mxc/lost :marc21 r)))
        (is (= :flagged (mxc/verdict :marc21 r #(str/replace-first % #"(?s)(tag=\"130\".*?code=\")[nlgm]" "$1h"))))))))

(deftest mods-tells-a-part-of-a-uniform-title
  (let [r (of :intermarc ["145" "  " "a" "Turrican" "h" "II" "i" "The final fight" "m" "anglais"])]
    (is (str/includes? (mxc/out :mods r) "<titleInfo type=\"uniform\"><title>Turrican. anglais</title><partNumber>II</partNumber><partName>The final fight</partName></titleInfo>"))
    (is (= {} (mxc/faults r)))
    (is (= :flagged (mxc/verdict :mods r #(str/replace % "<partNumber>II</partNumber>" ""))))))

(deftest the-work-has-its-whole-title
  (let [r (of :intermarc ["145" "  " "3" "17153343" "a" "Turrican" "h" "II" "i" "The final fight" "m" "anglais"])]
    (doseq [to [:linked-art :ntriples]] (is (str/includes? (mxc/out to r) "\"Turrican. II. The final fight\"") to)
           (is (= {} (mxc/faults r [to]))))))
