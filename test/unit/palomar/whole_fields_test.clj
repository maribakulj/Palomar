(ns palomar.whole-fields-test
  "What the fields of the BnF's records say, each subfield where it belongs (ADR 0285 to
   0289): uniform titles of a work, headings and their precisions, codes that stand for a
   term, titles in another script, links, and the audit that sees each fault."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as x]
            [palomar.plugins.coded-terms :as coded-terms]
            [palomar.plugins.marc21.coded :as coded]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]))

(defn- notes [r] (into #{} (map (juxt :value :coord)) (qualified/values r :canon/note :canon/note-kind)))

(defn- said? [r to s] (str/includes? (x/plain to r) s))

(defn- clean? [r] (is (= {} (x/faults r))))

(deftest a-binding-is-the-right-number-s
  (testing "said after the wrong number that follows a right one"
    (let [r (x/record :intermarc ["020" "  " "a" "978-2-7654-1028-7" "b" "rectifié" "z" "2-7654-1028-X" "b" "br."] ["245" "1 " "a" "T"])]
      (is (= ["__ $a9782765410287$qrectifié$qbr." "__ $z2-7654-1028-X"] (x/marc (x/out :marc21 r) "020")))
      (clean? r)
      (is (= :flagged (x/verdict :mods r #(str/replace % "br." "rel."))))))
  (testing "any other qualifier is that of the number before it"
    (let [r (x/record :intermarc ["020" "  " "a" "978-2-09-252-950-5" "z" "978-2-09-252-951-2" "b" "cartes LABO 2"] ["245" "1 " "a" "T"])]
      (is (not-any? #(str/includes? % "$qcartes LABO 2$z") (x/marc (x/out :marc21 r) "020")))
      (clean? r))))

(deftest a-heading-is-whole
  (let [r (x/record :intermarc ["245" "1 " "a" "T"] ["649" "  " "a" "Danses" "b" "Orchestre" "z" "PNAV MARQUES"])]
    (is (= ["Danses, Orchestre"] (map :heading (subjects/occurrences r))))
    (clean? r)
    (doseq [to [:mods :dc :marc21]]
      (is (= :flagged (x/verdict to r #(str/replace % "Danses, Orchestre" "Danses"))) (name to)))))

(deftest the-words-of-a-score-are-no-work-of-its
  (let [song (fn [code] (x/record-of :intermarc "00527c0 m 2200027   45c " ["051" "  " "a" "ntm" "b" "n"]
                                     ["100" "  " "a" "Hahn" "m" "Reynaldo" "4" "0220" "4" "0070"] ["245" "1 " "a" "Chanson"]
                                     ["700" "  " "a" "Hennevé" "m" "Louis" "4" code]))
        made (fn [r] (set (map (fn [[_ c a]] [c a]) (re-seq #"ent:(F2[78])_\w+_Creation\.\w+> <[^>]*P14_carried_out_by> <([^>]+)>" (x/out :ntriples r)))))
        r    (song "0070")]
    (clean? r)
    (is (= #{["F28" "urn:palomar:ent:E21_Person.30020773ef32e86fec0c281c1931ebaf"]} (made r))
        "the composer alone made it; who wrote its words has an activity of his own")
    (testing "the audit refuses a Work made by who wrote its words"
      (let [work "<urn:palomar:ent:F27_Work_Creation.1>" lrmoo "<http://iflastandards.info/ns/lrm/lrmoo/" poet (second (re-find #"(urn:palomar:ent:E21_Person\.(?!30020773)\w+)>" (x/out :ntriples r)))]
        (is (= :flagged (x/verdict :ntriples r #(str % "\n" work " " lrmoo "R16_created> <urn:palomar:ent:F1_Work.1> .\n" work " <http://www.cidoc-crm.org/cidoc-crm/P14_carried_out_by> <" poet "> .\n"))))))))

(deftest a-transcribed-title-beside-the-cataloguer-s-has-no-brackets
  (let [r (x/record :intermarc ["243" "1 " "a" "[Porte]"] ["245" "1 " "a" "Portail lateral de Monreale"])]
    (clean? r)
    (doseq [to [:ntriples :linked-art]]
      (is (not (said? r to "[Portail lateral")) (name to))
      (is (= :flagged (x/verdict to r #(str/replace % "\"Portail lateral de Monreale\"" "\"[Portail lateral de Monreale]\""))) (name to)))))

(deftest a-value-with-a-space-at-its-edge-is-said-once
  (let [r (x/record :intermarc ["245" "1 " "a" "T"] ["337" "  " "k" "PC" "a" "Windows 98 " "a" "lecteur de cédérom "])]
    (is (contains? (notes r) ["PC : Windows 98 ; lecteur de cédérom" :system-requirements]))
    (clean? r)
    (doseq [to [:marc21 :mods :dc]]
      (is (= :flagged (x/verdict to r #(str/replace % "lecteur de cédérom" "lecteur de cédérom ; lecteur de cédérom"))) (name to)))))

(deftest the-uniform-title-of-a-work-is-one-in-every-field-of-it
  (let [r (x/record :intermarc ["100" "  " "a" "Colombier" "m" "Michel" "4" "0070"] ["141" "  " "3" "11374310" "a" "Le messager d'amours" "m" "anglais"]
                    ["245" "1 " "a" "Love's messenger"] ["741" "  " "3" "11374311" "a" "Slovo o polku Igoreve"])]
    (is (= ["10 $aLe messager d'amours.$langlais"] (map #(str/replace % #"\$0.*" "") (x/marc (x/out :marc21 r) "240"))))
    (is (some #(str/includes? % "$aSlovo o polku Igoreve") (x/marc (x/out :marc21 r) "730")))
    (doseq [to x/targets] (is (said? r to "Slovo o polku Igoreve") (name to)))
    (clean? r)))

(deftest a-code-stands-for-its-term
  (let [r (x/record-of :intermarc "00527c0 m 2200027   45h " ["245" "1 " "a" "T"] ["640" "  " "a" "10200" "b" "10201" "a" "11702"] ["645" "  " "a" "1716"] ["640" "  " "a" "10200"]
                       ["833" "  " "l" "JnContes" "l" "JnBDessi" "m" "JAg0999" "n" "AviC4" "a" "Un bel album."])
        hs (map (juxt :heading :scheme :kind) (subjects/occurrences r))]
    (is (= [["chanson" "frTAV" :genre] ["chanson anglophone" "frTAV" :genre] ["Oeuvre d'origine : texte sacré" "frTAV" :genre]
            ["Contes, légendes et folklore" "CNLJ" :genre] ["Bandes dessinées" "CNLJ" :genre]]
           hs)
        "a code of no term is no heading, one said twice is one")
    (is (= #{["À partir de 9 ans" :audience] ["Avis critique : Intéressant" nil] ["Un bel album." :abstract]} (notes r)))
    (is (contains? (into #{} (map first) (x/lost :marc21 r)) :intermarc/f640_a) "what has no term is declared")
    (doseq [to [:mods :ntriples]] (is (not (contains? (into #{} (map first) (x/lost to r)) :intermarc/f645_a)) (name to)))
    (clean? r)
    (is (nil? (coded-terms/term "640" "11702")))
    (is (= "chanson" (coded-terms/native-term :intermarc/f640_a "10200 ")))
    (is (nil? (coded-terms/native-term :unimarc/f640_a "10200")))))

(deftest a-term-of-a-bookseller-is-an-index-term
  (let [r (x/record :intermarc ["245" "1 " "a" "T"] ["689" "  " "q" "Albums" "2" "Electre"] ["689" "  " "c" "3853" "2" "éditeur"])]
    (is (= [["Albums" :index-term "Electre"]] (map (juxt :heading :relation :source) (subjects/occurrences r))))
    (is (= ["__ $aAlbums"] (x/marc (x/out :marc21 r) "653")))
    (clean? r)
    (clean? (x/record :intermarc ["245" "1 " "a" "T"] ["689" "  " "q" "Bandes dessinées - Manga" "2" "Electre"] ["833" "  " "l" "JnBDessi"])))
  (testing "a keyword that is a heading and its subdivision"
    (clean? (x/record :intermarc ["245" "1 " "a" "T"] ["606" "  " "a" "Travailleurs" "x" "Conditions sociales"] ["619" "  " "a" "travailleurs conditions sociales"])))
  (testing "who gives the genre is no part of it"
    (let [r (x/record :unimarc ["200" "1 " "a" "T"] ["608" "  " "a" "Bandes dessinées" "2" "CNLJ" "k" "Avis critique donné par le Centre national"])]
      (is (= ["Bandes dessinées"] (map :heading (subjects/occurrences r))))
      (clean? r))))

(deftest a-title-and-its-responsibility-in-another-script-are-the-880
  (doseq [[fmt tag medium] [[:intermarc "245" "d"] [:unimarc "200" "b"]]]
    (let [r (x/record fmt [tag "1 " "a" "Istoriâ teatra" medium "Texte imprimé" "f" "[avtor toma V. N. Vsevolodskij]"]
                      [tag "1 " "a" "История театра до конца XVIII века" medium "Texte imprimé" "f" "[автор тома В. Н. Всеволодский] [and others]"])
          o (x/out :marc21 r)]
      (is (= ["10 $6880-01$aIstoriâ teatra"] (map #(subs % 0 (min 27 (count %))) (map #(str/replace % #"^0" "1") (x/marc o "245")))))
      (is (re-find #"\$6245-01\$aИстория театра до конца XVIII века.*\$c\[автор тома В. Н. Всеволодский\] \[and others\]" (first (x/marc o "880"))))
      (is (empty? (x/marc o "246")))
      (clean? r))))

(deftest a-link-names-what-the-other-resource-is
  (let [im (fn [& f] (apply x/record :intermarc ["245" "1 " "a" "T"] f))
        ev (fn [r] (map (juxt :event #(mapv (juxt :kind :text) (:parts %))) (statements/of-area r :related)))]
    (doseq [[field event parts] [[["775" "1 " "t" "Le Combat quotidien" "x" "2114-4710" "d" "1908"] :other-edition [[:title "Le Combat quotidien"] [:issn "2114-4710"] [:date "1908"]]]
                                 [["761" "2 " "t" "La Houille blanche" "x" "0018-6368"] :parent [[:title "La Houille blanche"] [:issn "0018-6368"]]]
                                 [["768" "2 " "t" "Catálogos"] :supplement [[:title "Catálogos"]]]
                                 [["480" "  " "t" "Rebels" "d" "Ressource électronique" "y" "2-7005-0224-8"] :other [[:title "Rebels"] [:other "Ressource électronique"] [:isbn "2-7005-0224-8"]]]
                                 [["432" "  " "k" "Autre format" "1" "9782322615582"] :other-medium [[:isbn "9782322615582"]]]
                                 [["142" "1 " "a" "Blue flame" "h" "Vol. 6" "m" "français"] :translation-of [[:title "Blue flame"] [:number "Vol. 6"]]]]]
      (let [r (im field)] (is (= [[event parts]] (ev r)) (first field)) (clean? r)))
    (let [r (x/record :unimarc ["200" "1 " "a" "T"] ["325" "  " "b" "Reproduction numérique" "t" "L'Égalité" "x" "2461-8438" "d" "Bibliothèque municipale" "u" "https://example.org/a"])]
      (is (= [[:reproduced-as [[:title "L'Égalité"] [:issn "2461-8438"] [:holder "Bibliothèque municipale"] [:url "https://example.org/a"]]]] (ev r)))
      (clean? r))))

(deftest the-instruments-of-a-piece-are-the-048
  (let [im (x/record-of :intermarc "00527c0 m 2200027   45c " ["048" "  " "a" "oa01" "b" "va02" "b" "vz01" "b" "qq01" "a" "ka"] ["245" "1 " "a" "T"])
        um (x/record-of :unimarc "     ccm  22        450 " ["128" "  " "a" "sg" "b" "oa01" "c" "va02"] ["200" "1 " "a" "T"])]
    (is (= ["__ $aoa01$bva02$bvu01$aka"] (x/marc (x/out :marc21 im) "048")) "another voice is unspecified, a code of the MARC list alone")
    (is (= :flagged (x/verdict :marc21 im #(str/replace % "vu01" "va01"))))
    (is (= ["__ $aoa01$bva02"] (x/marc (x/out :marc21 um) "048")))
    (is (contains? (into #{} (map first) (x/lost :marc21 im)) :intermarc/f048_b) "and the other declared")
    (clean? im) (clean? um)
    (is (= :flagged (x/verdict :marc21 um #(str/replace % "<subfield code=\"b\">va02" "<subfield code=\"a\">va02"))))
    (is (coded/instrument? "zu")) (is (not (coded/instrument? "va2"))) (is (not (coded/instrument? "vz01")))))

(deftest a-label-with-no-number-is-a-note
  (let [r (x/record-of :intermarc "00527c0 m 2200027   45g " ["051" "  " "a" "prm" "b" "s"] ["028" "  " "e" "RS UMG"] ["245" "1 " "a" "T"])]
    (is (= ["__ $aMarque : RS UMG"] (x/marc (x/out :marc21 r) "500")))
    (clean? r)
    (is (= :flagged (x/verdict :marc21 r #(str/replace % "Marque : RS UMG" "Marque : EMI"))))
    (is (empty? (x/marc (x/out :marc21 (x/record-of :intermarc "00527c0 m 2200027   45g " ["051" "  " "a" "prm" "b" "s"] ["028" "  " "a" "123" "e" "RS UMG"] ["245" "1 " "a" "T"])) "500")))))

(def ^:private words
  "Format and field -> what the notes have of it."
  {[:intermarc ["308" "  " "a" "R Montgolfier" "b" "Annonay"]]                 ["Filigranes : R Montgolfier, Annonay" nil]
   [:intermarc ["520" "  " "a" "Quieti un poco" "e" "rondeau"]]                ["Incipit : Quieti un poco (rondeau)" nil]
   [:intermarc ["524" "  " "a" "(xFC4/4)8-/20" "t" "Ré majeur"]]               ["Incipit musical : Ré majeur : (xFC4/4)8-/20" nil]
   [:intermarc ["545" " 1" "c" "Deux poinçons au droit"]]                      ["Contremarque : Deux poinçons au droit" nil]
   [:intermarc ["286" "  " "f" "Reliure" "h" "percaline noire"]]               ["Matière et technique : Reliure ; percaline noire" nil]
   [:unimarc ["036" "  " "a" "1" "t" "Quieti un poco" "q" "rondeau"]]          ["Incipit : Quieti un poco (rondeau)" nil]
   [:unimarc ["036" "  " "g" "Ré majeur" "n" "xFC" "o" "4/4" "p" "8-/20"]]     ["Incipit musical : Ré majeur : xFC 4/4 8-/20" nil]
   [:unimarc ["329" "  " "c" "Bravo !" "a" "Un bel album."]]                   ["Avis critique : Bravo !" nil]
   [:unimarc ["329" "  " "a" "Un bel album." "k" "Avis critique donné par le Centre national"]] ["Avis critique donné par le Centre national" nil]
   [:intermarc ["317" "  " "p" "Oscar du meilleur film d'animation, 2012"]]    ["Oscar du meilleur film d'animation, 2012" nil]
   [:unimarc ["334" "  " "a" "Oscar du meilleur film d'animation, 2012"]]      ["Oscar du meilleur film d'animation, 2012" nil]
   [:unimarc ["214" " 0" "r" "Florence, 1825"]]                                ["Mention transcrite : Florence, 1825" nil]
   [:unimarc ["214" " 0" "a" "Basel" "s" "Basileae. M. D. XLVI."]]             ["Adresse transcrite : Basileae. M. D. XLVI." nil]
   [:unimarc ["464" " 1" "t" "I, Âge de la pierre" "t" "II, L'âge du fer"]]    ["I, Âge de la pierre ; II, L'âge du fer" :contents]})

(deftest what-has-no-element-is-said-in-words
  (doseq [[[fmt field] note] words
          :let [r (x/record fmt [(if (= :unimarc fmt) "200" "245") "1 " "a" "Titre"] field)]]
    (is (contains? (notes r) note) (pr-str field))
    (doseq [to x/targets] (is (said? r to (if (#{:ntriples :turtle} to) (first (str/split (first note) #" : ")) (str/replace (first note) "\"" ""))) (str to (pr-str field))))
    (clean? r)))

(deftest the-place-of-a-print-is-no-part-of-its-title
  (let [r (x/record :intermarc ["245" "1 " "a" "Vue de Rome" "v" "T. II, p. 67"])]
    (is (contains? (notes r) ["Numéro ou place dans l'ensemble : T. II, p. 67" nil]))
    (clean? r)))

(deftest the-statements-of-the-other-subfields
  (let [r (x/record :intermarc ["041" "1 " "a" "est" "d" "ger" "e" "fre" "h" "eng"] ["245" "1 " "a" "T"] ["248" "  " "a" "Yale review" "e" "a quarterly" "d" "1911-"]
                    ["250" "  " "s" "[Eau-forte pure]"] ["675" "  " "a" "82.96"] ["753" "23" "a" "Après le CAP" "d" "1993-1996"] ["255" "1 " "e" "Vol. 1"])
        ps (fn [area] (map (fn [s] (into [(:event s)] (map (juxt :kind :text)) (:parts s))) (statements/of-area r area)))]
    (is (= ["1_ $aest$bger$gengg$jfre"] (map #(str/replace % "$geng" "$gengg") (x/marc (x/out :marc21 r) "041"))))
    (is (= [[nil [:edition "[Eau-forte pure]"]]] (ps :edition)))
    (is (= [[:udc [:number "82.96"]]] (ps :classification)))
    (is (= #{[:other [:proper "Yale review"] [:other "a quarterly"] [:date "1911-"]] [:former [:proper "Après le CAP"] [:date "1993-1996"]]} (set (ps :variant))))
    (is (= ["0_ $aVol. 1"] (x/marc (x/out :marc21 r) "362")))
    (clean? r)))

(deftest a-year-coded-in-part-is-said-as-coded
  (doseq [[v w] [["18??" "18??"] ["16.." "16.."] ["195?" "195?"]]
          :let [r (x/record :intermarc ["008" (str "970701n " v "                 frfre p ||b  00|||")] ["245" "1 " "a" "T"])]
          to [:mods :dc :ntriples :linked-art]]
    (is (said? r to w) (str v to))
    (is (not= :flagged (x/verdict to r)) (str v to))))
