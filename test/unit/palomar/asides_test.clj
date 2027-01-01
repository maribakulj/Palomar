(ns palomar.asides-test
  "What a record says of its resource that a target can only repeat in words
   (`palomar.plugins.asides`): the agents of one copy, the numbers of a part,
   the labels of its numbers, its uniform titles; in every target and its audit."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as x]
            [palomar.plugins.asides :as asides]))

(def ^:private title ["245" "  " "a" "Un titre" "d" "Texte imprimé"])

(defn- notes [r target] (map :note (asides/occurrences r target)))

(deftest the-agent-of-a-copy-is-said-as-one
  (let [im (x/record :intermarc title
                     ["100" "  " "3" "11907966" "a" "Hugo" "m" "Victor" "d" "1802-1885" "4" "0070"]
                     ["700" "  " "3" "14954084" "a" "Côte" "m" "Claudius" "d" "1881-1956" "4" "4010"]
                     ["700" "  " "3" "12763418" "a" "Lieure" "m" "Jules" "4" "4030" "4" "4040"]
                     ["700" "  " "a" "Nul" "m" "Jean" "4" "4990"])]
    (is (= ["Ancien possesseur : Côte, Claudius (1881-1956)" "Ancien possesseur, Donateur : Lieure, Jules"
            "Intervenant sur l'exemplaire : Nul, Jean"]
           (notes im :dc)))
    (testing "Dublin Core describes it, as the BnF does, and names no contributor"
      (is (str/includes? (x/out :dc im) "<dc:description>Ancien possesseur : Côte, Claudius (1881-1956)</dc:description>"))
      (is (not (re-find #"(?:creator|contributor)>(?:Côte|Lieure|Nul)" (x/out :dc im)))))
    (testing "MODS has a note of the copy"
      (is (str/includes? (x/out :mods im) "<copyInformation><note type=\"ownership\">Ancien possesseur : Côte, Claudius (1881-1956)</note></copyInformation>"))
      (is (not (str/includes? (x/out :mods im) "<namePart>Côte"))))
    (testing "MARC 21, an added entry of the copy of the library its $5 names"
      (let [m (x/out :marc21 im)]
        (is (re-find #"(?s)tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Côte, Claudius,</subfield><subfield code=\"d\">1881-1956</subfield><subfield code=\"4\">fmo</subfield><subfield code=\"0\">\(FrPBN\)14954084</subfield><subfield code=\"5\">FrPBN</subfield>" m) m)
        (is (re-find #"(?s)Lieure, Jules</subfield><subfield code=\"4\">fmo</subfield><subfield code=\"4\">dnr</subfield>" m) m)
        (is (not (re-find #"Hugo[^/]*</subfield>(?:(?!</datafield>).)*code=\"5\"" m)))))
    (testing "a graph, a text about the resource, and no agent of it"
      (is (str/includes? (x/out :ntriples im) "\"Ancien possesseur : Côte, Claudius (1881-1956)\""))
      (is (str/includes? (x/out :linked-art im) "300435438")))
    (is (empty? (x/faults im)))
    (testing "the audits see what is not so"
      (is (not= :faithful (x/verdict :dc im #(str/replace % "Ancien possesseur : Côte" "Donateur : Côte"))))
      (is (not= :faithful (x/verdict :mods im #(str/replace % "Ancien possesseur : Côte" "Ancien possesseur : Cote"))))
      (is (not= :faithful (x/verdict :marc21 im #(str/replace-first % "code=\"4\">fmo" "code=\"4\">aut"))))
      (is (not= :faithful (x/verdict :marc21 im #(str/replace % "<subfield code=\"5\">FrPBN</subfield>" ""))))
      (is (not= :faithful (x/verdict :ntriples im #(str/replace % "\"Ancien possesseur : Côte" "\"Donateur : Côte"))))))
  (testing "one whose field is an agent's of the resource is a copy's all the same"
    (let [um (x/record :unimarc ["200" "1 " "a" "Un titre"] ["700" "  " "3" "17807898" "a" "Bannel" "b" "Clément" "f" "1856-19.." "4" "390"])]
      (is (re-find #"tag=\"700\"[^\n]*Bannel, Clément,[^\n]*code=\"5\">FrPBN" (x/out :marc21 um)))
      (is (not (str/includes? (x/out :marc21 um) "tag=\"100\"")))
      (is (empty? (x/faults um)))))
  (testing "what one record says of a copy is no fact of another agent"
    (let [im (x/record :intermarc title ["100" "  " "a" "Hugo" "m" "Victor" "4" "0070"])]
      (is (empty? (notes im :dc))))))

(deftest the-number-of-a-part-says-of-which
  (let [im (x/record :intermarc title ["020" "  " "a" "8431305614" "b" "v. 1" "a" "8431311339" "b" "v. 2"]
                     ["028" "  " "e" "Pathé-Baby" "b" "chapitre 1" "a" "4008" "b" "chapitre 2" "a" "4009"])]
    (is (= ["ISBN 8431305614 (v. 1)" "ISBN 8431311339 (v. 2)" "Référence commerciale 4008 (chapitre 1)" "Référence commerciale 4009 (chapitre 2)"]
           (filter #(re-find #"ISBN|Réf" %) (notes im :dc))))
    (is (not (str/includes? (x/out :dc im) "<dc:identifier>8431305614")))
    (is (str/includes? (x/out :ntriples im) "\"ISBN 8431305614 (v. 1)\""))
    (is (str/includes? (x/out :linked-art im) "\"Number of a Part\""))
    (is (not (contains? (x/lost :dc im) [:canon/identifier "8431305614"])))
    (is (empty? (x/faults im)))
    (is (not= :faithful (x/verdict :dc im #(str/replace % "8431305614 (v. 1)" "8431305614 (v. 2)"))))))

(deftest the-label-of-a-number-is-a-mark
  (let [of (fn [e] (x/record :intermarc title ["028" "  " "e" e "a" "AV 9901"]))]
    (is (= ["Marque : Alia vox"] (notes (of "Alia vox") :dc)))
    (is (str/includes? (x/out :mods (of "Alia vox")) "<note type=\"trade mark\">Alia vox</note>"))
    (is (empty? (x/faults (of "Alia vox"))))
    (testing "a formula names none"
      (doseq [v ["Sans marque" "[sans marque]" "Marque indéterminée" "référence éditoriale" "[sans réf.]"]]
        (is (empty? (notes (of v) :dc)) v)
        (is (empty? (x/faults (of v))) v)))
    (testing "MARC 21 has it in 028 $b"
      (is (not (str/includes? (x/out :marc21 (of "Alia vox")) "Marque"))))
    (testing "nor is one the record names a mark said twice"
      (is (= ["Marque : Thomson TO7"] (notes (x/record :intermarc title ["028" "  " "e" "Thomson" "a" "1"] ["723" "  " "a" "Thomson TO7"]) :dc)))))
  (testing "under a plate number, a UNIMARC 071 gives the publisher"
    (is (empty? (notes (x/record :unimarc ["200" "1 " "a" "Un titre"] ["071" "20" "a" "B.S.S. 1" "b" "Schott"]) :dc)))))

(deftest a-uniform-title-is-described-in-dublin-core
  (let [im (x/record :intermarc title ["145" "  " "3" "1" "a" "G.I. Blues"])]
    (is (str/includes? (x/out :dc im) "<dc:description>Titre uniforme : G.I. Blues</dc:description>"))
    (is (empty? (filter #(= :canon/uniform-title (first %)) (x/lost :dc im))))
    (is (empty? (x/faults im)))
    (is (not= :faithful (x/verdict :dc im #(str/replace % "Titre uniforme : G.I. Blues" "G.I. Blues"))))))

(deftest a-uniform-title-of-no-work-is-said-in-the-graph
  (let [im (x/record :intermarc title ["145" "  " "3" "1" "a" "G.I. Blues"])]
    (is (str/includes? (x/out :ntriples im) "\"G.I. Blues\""))
    (is (not (contains? (x/lost :ntriples im) [:canon/uniform-title "G.I. Blues"])))
    (is (empty? (x/faults im))))
  (testing "a work it names has it once"
    (let [im (x/record :intermarc ["100" "  " "a" "Hugo" "m" "Victor" "4" "0070"] title ["145" "  " "3" "1" "a" "Hernani"])]
      (is (= 1 (count (re-seq #"\"Hernani\" \." (x/out :ntriples im)))))
      (is (not (str/includes? (x/out :linked-art im) "\"Uniform Title\"")))
      (is (empty? (x/faults im))))))

(deftest a-uniform-title-of-a-proposed-text-is-said-in-the-graph
  (let [um (x/record :unimarc ["200" "1 " "a" "The mazurkas"] ["500" "  " "3" "1" "a" "Mazurkas" "r" "Piano"])]
    (is (str/includes? (x/out :ntriples um) "\"Mazurkas. Piano\""))
    (is (empty? (x/faults um)))
    (is (not= :faithful (x/verdict :ntriples um #(str/replace % "\"Mazurkas. Piano\"" "\"Mazurkas. Orgue\""))))))

(deftest what-a-variant-title-is-is-described-in-dublin-core
  (let [im (x/record :intermarc title ["751" " 9" "k" "Titre selon Bartsch" "a" "Le ravissement des Sabines"])]
    (is (= ["Titre selon Bartsch : Le ravissement des Sabines"] (notes im :dc)))
    (is (str/includes? (x/out :dc im) "<dc:title>Le ravissement des Sabines</dc:title>"))
    (is (empty? (x/faults im)))
    (is (not= :faithful (x/verdict :dc im #(str/replace % "Titre selon Bartsch" "Titre selon Courboin"))))))

(deftest a-link-has-the-title-without-its-filing-mark
  (doseq [[fmt tag own] [[:intermarc "790" title] [:unimarc "488" ["200" "1 " "a" "Un titre"]]]
          :let [r (x/record fmt own [tag "  " "3" "46904376" "t" "Le *Commissionnaire"])]]
    (doseq [to [:marc21 :mods :dc :ntriples]]
      (is (re-find #"Le Commissionnaire" (x/out to r)) [fmt to]))
    (is (empty? (x/faults r)) fmt)))

(deftest the-language-of-a-collective-title-is-its-own-subfield
  (doseq [[fmt tag date own] [[:intermarc "140" "j" title] [:unimarc "501" "k" ["200" "1 " "a" "Un titre"]]]
          :let [r (x/record fmt own [tag "1 " "a" "Oeuvres choisies" "m" "français" date "1985"])]]
    (is (re-find #"tag=\"243\"[^\n]*code=\"a\">Oeuvres choisies\.?</subfield><subfield code=\"l\">français,?</subfield><subfield code=\"f\">1985" (x/out :marc21 r)) fmt)
    (is (empty? (x/faults r)) fmt)))
