(ns palomar.body-names-test
  "The name of a body with what its heading says to tell it from another (a
   place, years, the number, date and place of a meeting), the field and the
   form MARC 21 gives it, and the agents of one copy."
  (:require [clojure.string :as str]
            [clojure.test :refer [are deftest is testing]]
            [palomar.marc-source :as ms]
            [palomar.mxc :as mxc]))

(defn- im [& fs] (ms/record :intermarc (apply ms/intermarc ["245  " "a" "T"] fs)))
(defn- um [& fs] (ms/record :unimarc (apply ms/unimarc ["200 1" "a" "T"] ["801 0" "b" "FR-751131015"] fs)))

(deftest a-body-keeps-what-qualifies-its-name
  (doseq [[r nm line] [[(im ["710  " "3" "1" "a" "Geological survey" "c" "Etats-Unis" "4" "0070"]) "Geological survey (Etats-Unis)" "710 2_ $a Geological survey (Etats-Unis) $4 aut"]
                       [(um ["710 0" "3" "1" "a" "Geological survey" "c" "Etats-Unis" "4" "070"]) "Geological survey (Etats-Unis)" "110 2_ $a Geological survey (Etats-Unis) $4 aut"]
                       [(im ["710  " "3" "1" "a" "France" "b" "Conseil d'État" "q" "13..-1791" "4" "0070"]) "France. Conseil d'État (13..-1791)" "710 1_ $a France. $b Conseil d'État (13..-1791) $4 aut"]
                       [(im ["710  " "3" "1" "a" "France" "b" "Ministère du travail" "q" "1988-1995" "b" "Service des études" "4" "0070"])
                        "France. Ministère du travail (1988-1995). Service des études" "710 1_ $a France. $b Ministère du travail (1988-1995). $b Service des études $4 aut"]]]
    (testing nm
      (is (str/includes? (ms/output :dc r) nm))
      (is (str/includes? (ms/output :mods r) nm))
      (is (str/includes? (ms/output :ntriples r) nm))
      (is (= [line] (map #(str/replace % #" \$0 .*" "") (ms/written r "110" "710"))))
      (is (= [] (ms/flagged r))))))

(deftest a-meeting-keeps-its-number-date-and-place
  (doseq [r [(im ["710  " "3" "1" "a" "Colloque d'océanographie" "i" "13" "d" "2008" "l" "Marseille, France" "4" "0070"])
             (um ["712 1" "3" "1" "a" "Colloque d'océanographie" "d" "13" "f" "(2008" "e" "Marseille, France" "4" "070"])]]
    (is (str/includes? (ms/output :dc r) "Colloque d'océanographie (13 ; 2008 ; Marseille, France)"))
    (is (str/includes? (ms/output :mods r) "type=\"conference\""))
    (is (= ["711 2_ $a Colloque d'océanographie $n (13 : $d 2008 : $c Marseille, France) $4 aut"] (map #(str/replace % #" \$0 .*" "") (ms/written r "710" "711"))))
    (is (= [] (ms/flagged r)))))

(deftest a-meeting-entered-under-a-body-is-that-body-s
  (doseq [[r line] [[(im ["710  " "a" "France" "b" "Assemblée des notables" "d" "1788" "l" "Versailles" "4" "0070"]) "710 1_ $a France. $b Assemblée des notables $d (1788 : $c Versailles) $4 aut"]
                    [(im ["110  " "a" "Società italiana" "b" "Convegno" "i" "3" "d" "2006" "l" "Catane" "4" "0070"]) "110 2_ $a Società italiana. $b Convegno $n (3 : $d 2006 : $c Catane) $4 aut"]
                    [(um ["710 0" "a" "Groupe de Lyon" "b" "Congrès" "d" "3" "f" "2006" "4" "070"]) "110 2_ $a Groupe de Lyon. $b Congrès $n (3 : $d 2006) $4 aut"]]]
    (is (= [line] (ms/written r "110" "111" "710" "711" "720")))
    (is (str/includes? (ms/output :mods r) "type=\"corporate\""))
    (is (= [] (ms/flagged r)))
    (is (= :flagged (mxc/verdict :marc21 r #(str/replace % #"2006|1788" "1999"))))))

(deftest the-form-of-a-body-is-read-from-its-heading
  (are [tag+ind sfs] (= [tag+ind] (map #(subs % 0 6) (ms/written (im (into ["710  " "3" "11864278"] (concat sfs ["4" "0070"]))) "710" "720")))
    "710 1_" ["a" "Haute-Loire" "b" "Archives départementales"]
    "710 1_" ["a" "Villiers-sur-Marne" "b" "Service culturel"]
    "710 1_" ["a" "Cambrai" "b" "Atelier monétaire"]
    "710 1_" ["a" "Saxe" "b" "Geobasisinformation und Vermessung"]
    "710 2_" ["a" "Banque de France" "b" "Direction de la conjoncture"]
    "710 2_" ["a" "Groupe ouvrier internationaliste, Lyon"]
    "710 1_" ["a" "Indochine française" "b" "Service géographique"]
    "710 2_" ["a" "Confédération du travail" "b" "Fédération du livre"]
    "710 2_" ["a" "Régie autonome des transports parisiens" "b" "Agence cartographique"]
    "710 2_" ["a" "Rijksuniversiteit te leiden, Werkgroep voor de geschiedenis"]
    "710 2_" ["a" "ORSTOM" "c" "France"]
    "710 2_" ["a" "Institut de la statistique" "c" "France" "b" "Direction régionale" "c" "Grand Est"])
  (testing "a name of no established form is no access point, and keeps its number"
    (let [r (im ["710  " "3" "11868569" "a" "Livourne" "c" "Italie" "4" "0070"])]
      (is (= ["720 2_ $a Livourne (Italie) $4 aut $0 (FrPBN)11868569"] (ms/written r "710" "720")))
      (is (= [] (ms/flagged r))))))

(deftest a-provenance-field-of-a-maker-names-a-maker
  (let [r (um ["703 |" "3" "12004594" "a" "Benoit" "b" "Pierre" "4" "690" "4" "090"])]
    (is (= ["700 1_ $a Benoit, Pierre $e Dialoguiste $4 sce $0 (FrPBN)12004594"] (ms/written r "700")))
    (is (not (str/includes? (ms/output :mods r) "ownership")))
    (is (str/includes? (ms/output :dc r) "<dc:contributor>Benoit, Pierre"))
    (is (= [] (ms/flagged r))))
  (testing "an INTERMARC one too"
    (let [r (im ["703  " "3" "11890235" "a" "Barillé" "m" "Albert" "d" "1920-2009" "4" "0120"])]
      (is (str/includes? (ms/output :dc r) "<dc:contributor>Barillé, Albert"))
      (is (not (str/includes? (ms/output :mods r) "copyInformation")))
      (is (= ["Ancien possesseur : Barillé, Albert"] (re-seq #"Ancien possesseur : Barillé, Albert" (ms/output :dc (im ["703  " "a" "Barillé" "m" "Albert" "4" "4010"])))))
      (is (= [] (ms/flagged r)))))
  (testing "one of a copy's function, or of none, is the copy's"
    (doseq [[fs words] [[["4" "390"] "Ancien possesseur : Benoit, Pierre"] [[] "Intervenant sur l'exemplaire : Benoit, Pierre"]]
            :let [r (um (into ["703 |" "a" "Benoit" "b" "Pierre"] fs))]]
      (is (str/includes? (ms/output :dc r) words))
      (is (not (str/includes? (ms/output :dc r) "<dc:contributor>"))))))

(deftest a-king-of-a-copy-is-named-whole
  (let [r (im ["700  " "3" "11913463" "a" "Louis" "u" "14" "h" "XIV" "d" "1638-1715" "e" "roi de France" "4" "4010"])]
    (doseq [to [:mods :dc :linked-art :ntriples]]
      (is (str/includes? (ms/output to r) "Ancien possesseur : Louis XIV, roi de France (1638-1715)")))
    (is (= [] (ms/flagged r)))))

(deftest an-isni-is-the-address-of-its-agent
  (doseq [r [(im ["100  " "3" "12020584" "1" "ISNI0000000109102431" "a" "Hamelin" "m" "Louis-Edmond" "4" "0070"])
             (um ["700 1" "3" "12020584" "o" "ISNI0000000109102431" "a" "Hamelin" "b" "Louis-Edmond" "4" "070"])]]
    (is (= ["100 1_ $a Hamelin, Louis-Edmond $4 aut $0 (FrPBN)12020584 $1 https://isni.org/isni/0000000109102431"] (ms/written r "100")))
    (is (= [] (ms/flagged r))))
  (testing "a number that is no valid ISNI is none, and is declared"
    (let [r (im ["100  " "1" "ISNI0000000109102432" "a" "Hamelin" "m" "Louis-Edmond" "4" "0070"])]
      (is (= ["100 1_ $a Hamelin, Louis-Edmond $4 aut"] (ms/written r "100")))
      (is (contains? (ms/lost :marc21 r) "ISNI0000000109102432"))
      (is (= [] (ms/flagged r))))))

(deftest a-function-has-the-name-of-its-list
  (doseq [[r nm] [[(im ["700  " "3" "1" "a" "Hugo" "m" "Victor" "4" "0221"]) "Compositeur présumé"]
                  [(im ["700  " "3" "1" "a" "Hugo" "m" "Victor" "4" "1650"]) "Batterie"]
                  [(um ["702  " "3" "1" "a" "Hugo" "b" "Victor" "4" "svl"]) "Violon"]
                  [(im ["700  " "3" "1" "a" "Hugo" "m" "Victor" "4" "0073"]) "Auteur prétendu du texte"]
                  [(im ["700  " "3" "1" "a" "Hugo" "m" "Victor" "4" "0340"]) "Dialoguiste"]
                  [(um ["702  " "3" "1" "a" "Hugo" "b" "Victor" "4" "330"]) "Auteur présumé ou prétendu"]]]
    (testing nm
      (is (str/includes? (first (ms/written r "700")) (str "$e " nm)))
      (is (str/includes? (ms/output :mods r) nm))
      (is (= [] (ms/flagged r)))))
  (testing "a meeting's is its $j: its $e is a subordinate unit"
    (doseq [code ["0190" "4200"]
            :let [r (im ["710  " "a" "Festival d'Avignon" "i" "69" "d" "2015" "4" code])]] (is (= [] (ms/flagged r)) code))
    (let [r (im ["710  " "a" "Festival d'Avignon" "i" "69" "d" "2015" "4" "0190"])
          f (first (ms/written r "711"))]
      (is (re-find #" \$j \p{Lu}" (str f)) f)
      (is (not (str/includes? (str f) "$e")))
      (is (= [] (ms/flagged r)))
      (is (= :flagged (mxc/verdict :marc21 r #(str/replace % "code=\"j\"" "code=\"e\""))))))
  (testing "one that no list names is declared"
    (let [r (im ["700  " "a" "Hugo" "m" "Victor" "4" "3300"])]
      (is (contains? (ms/lost :marc21 r) "intermarc:3300"))
      (is (= [] (ms/flagged r))))))
