(ns palomar.field-order-test
  "What a field says by the order of its subfields and by its own words (ADR
   0275): a subtitle is that of the title before it, a qualifier of the number
   before it, a phrase names nobody."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.mxc :as x]))

(def suite
  (x/record :intermarc
            ["245" "1 " "a" "Malá suita" "e" "op. 13" "b" "Improvizace" "e" "op. 29b"]
            ["247" "1 " "w" "....b.ger." "a" "Kleine Suite" "e" "op. 13" "b" "Improvisation" "e" "op. 29b" "f" "Miloslav Kabelač"]))

(def suite-u
  (x/record :unimarc
            ["200" "1 " "a" "Malá suita" "e" "op. 13" "a" "Improvizace" "e" "op. 29b"]
            ["510" "1 " "z" "ger" "a" "Kleine Suite" "e" "op. 13" "a" "Improvisation" "e" "op. 29b"]))

(deftest each-title-of-a-field-keeps-what-follows-it
  (doseq [r [suite suite-u]]
    (testing "MARC 21 has a 246 for each"
      (is (= ["31 $aKleine Suite :$bop. 13" "31 $aImprovisation :$bop. 29b"] (x/marc (x/out :marc21 r) "246"))))
    (testing "MODS a titleInfo"
      (is (str/includes? (x/out :mods r) "<titleInfo type=\"translated\"><title>Kleine Suite</title><subTitle>op. 13</subTitle></titleInfo>"))
      (is (str/includes? (x/out :mods r) "<titleInfo type=\"translated\"><title>Improvisation</title><subTitle>op. 29b</subTitle></titleInfo>")))
    (testing "Dublin Core, the graph and Linked Art a string"
      (doseq [to [:dc :ntriples :linked-art] t ["Kleine Suite : op. 13" "Improvisation : op. 29b"]]
        (is (re-find (re-pattern (str "[>\"]" t "( / Miloslav Kabelač)?[<\"]")) (x/plain to r)) (str to t))))
    (is (= {} (x/faults r)))))

(deftest the-audit-reads-whose-subtitle-it-is
  (is (= :flagged (x/verdict :dc suite #(str/replace % "Kleine Suite : op. 13" "Kleine Suite : op. 13 : op. 29b"))))
  (is (= :flagged (x/verdict :mods suite #(str/replace-first % "<title>Kleine Suite</title>" "<title>Kleine Suite</title><subTitle>op. 29b</subTitle>"))))
  (is (= :flagged (x/verdict :ntriples suite #(str/replace % "Kleine Suite : op. 13" "Kleine Suite : op. 13 : op. 29b")))))

(def numbered
  (x/record :intermarc
            ["020" "  " "a" "8-8874-6654-8" "b" "rectifié" "z" "978-88-87466-54-7" "b" "br." "d" "18 EUR"]
            ["030" "  " "a" "FRIDO2612848"]
            ["245" "1 " "a" "Titre"]))

(deftest a-binding-after-a-wrong-number-is-the-right-one-s
  (let [m (x/out :marc21 numbered)]
    (is (= ["__ $a8887466548$qrectifié$qbr.$c18 EUR" "__ $z978-88-87466-54-7"] (x/marc m "020")))
    (is (some #{"0_ $aFRIDO2612848"} (x/marc m "024"))))
  (let [m (x/out :mods numbered)]
    (is (str/includes? m "<identifier type=\"isbn\" displayLabel=\"rectifié, br.\">8-8874-6654-8</identifier>"))
    (is (str/includes? m "<identifier type=\"isbn\" invalid=\"yes\">978-88-87466-54-7</identifier>"))
    (is (str/includes? m "<identifier type=\"isrc\">FRIDO2612848</identifier>")))
  (testing "a wrong number identifies nothing: a target with no place for it says so in words"
    (is (str/includes? (x/out :dc numbered) "<dc:description>ISBN erroné : 978-88-87466-54-7</dc:description>"))
    (is (not (str/includes? (x/out :dc numbered) "<dc:identifier>978-88")))
    (doseq [to [:ntriples :linked-art]] (is (str/includes? (x/plain to numbered) "\"ISBN erroné : 978-88-87466-54-7\"") to)))
  (is (= {} (x/faults numbered)))
  (testing "the audit reads the order of the field too"
    (is (= :flagged (x/verdict :marc21 numbered #(str/replace % "<subfield code=\"q\">br.</subfield>" ""))))
    (is (= :flagged (x/verdict :mods numbered #(str/replace % "displayLabel=\"rectifié, br.\"" "displayLabel=\"rectifié\""))))))

(deftest an-isbn-whose-check-digit-is-wrong-is-none
  (doseq [[fmt tag] {:intermarc "020" :unimarc "010"}
          :let [r (x/record fmt [tag "  " "a" "2-01-234567-9" "b" "(ebook)"] ["200" "1 " "a" "Titre"] ["245" "1 " "a" "Titre"])]]
    (is (= ["__ $z2-01-234567-9$q(ebook)"] (x/marc (x/out :marc21 r) "020")))
    (is (str/includes? (x/out :mods r) "<identifier type=\"isbn\" invalid=\"yes\" displayLabel=\"(ebook)\">2-01-234567-9</identifier>"))
    (is (str/includes? (x/out :dc r) "<dc:description>ISBN erroné : 2-01-234567-9 (ebook)</dc:description>") "in the parentheses it has")
    (doseq [to [:ntriples :linked-art]] (is (str/includes? (x/plain to r) "\"ISBN erroné : 2-01-234567-9 (ebook)\"") to))
    (is (not (str/includes? (x/out :dc r) "<dc:identifier>2-01")))
    (is (= {} (x/faults r)))
    (is (= :flagged (x/verdict :mods r #(str/replace % " invalid=\"yes\"" ""))))
    (is (= :flagged (x/verdict :dc r #(str/replace % #"<dc:description>ISBN.*?</dc:description>" "<dc:identifier>2-01-234567-9</dc:identifier>"))))))

(deftest a-number-with-no-form-of-an-isbn-is-none
  (let [r (x/record :intermarc ["020" "  " "a" "3133093372222"] ["245" "1 " "a" "Titre"])]
    (is (= ["__ $z3133093372222"] (x/marc (x/out :marc21 r) "020")))
    (is (str/includes? (x/out :mods r) "<identifier type=\"isbn\" invalid=\"yes\">3133093372222</identifier>"))
    (is (= {} (x/faults r)))
    (is (= :flagged (x/verdict :marc21 r #(str/replace % "code=\"z\"" "code=\"a\""))))))

(defn- imprint [& sfs] (x/record :intermarc ["245" "1 " "a" "Titre"] (into ["260" " 1"] sfs)))

(deftest a-distributor-has-its-own-264
  (let [r (imprint "a" "[Wien]" "c" "Freytag & Berndt" "a" "[Joué-lès-Tours]" "c" "[diff. Cartothèque EGG]" "d" "2018")]
    (is (= ["_1 $a[Wien] :$bFreytag &amp; Berndt,$c2018" "_2 $a[Joué-lès-Tours] :$b[diff. Cartothèque EGG]"] (x/marc (x/out :marc21 r) "264")))
    (is (= {} (x/faults r)))
    (is (= :flagged (x/verdict :marc21 r #(str/replace % "ind1=\" \" ind2=\"2\"" "ind1=\" \" ind2=\"1\""))))))

(deftest an-actor-has-a-name
  (testing "a phrase is transcribed, and names nobody"
    (doseq [t ["imp. de L. Parent" "Chez l'auteur" "typis Congregationis" "[éditeurs divers]"]
            to [:ntriples :linked-art]
            :let [r (imprint "a" "Paris" "c" t "d" "1863")]]
      (is (str/includes? (x/plain to r) (str "Paris : " t ", 1863")) t)
      (is (not (re-find #"P14_carried_out_by|carried_out_by" (x/out to r))) t)
      (is (= {} (x/faults r [to])) t)))
  (testing "a distributor's name is read after the words that say so"
    (doseq [[t n] {"distribué en France par Mindscape France" "Mindscape France"
                   "Distributed to the Book trade worldwide by Springer-Verlag New York" "Springer-Verlag New York"}
            :let [r (imprint "a" "Burbank" "c" "Apress" "a" "New York" "c" t "d" "2003")]]
      (is (str/includes? (x/plain :ntriples r) (str "\"" n "\"")))
      (is (str/includes? (x/out :mods r) "<originInfo eventType=\"distribution\"><place><placeTerm type=\"text\">New York"))
      (is (= {} (x/faults r)))))
  (testing "a firm's name may begin with such a word, which is not told from a phrase: it is transcribed, and its loss declared"
    (let [r (imprint "a" "Paris" "c" "Pour la science" "d" "1990")]
      (is (str/includes? (x/plain :ntriples r) "Paris : Pour la science, 1990"))
      (is (not (str/includes? (x/plain :ntriples r) "\"Pour la science\"")))
      (is (contains? (set (map first (x/lost :ntriples r))) :intermarc/f260_c))))
  (testing "the audit reads the words too"
    (let [r (imprint "a" "Paris" "c" "Hetzel" "d" "1863")]
      (is (= :flagged (x/verdict :ntriples r #(str/replace % "\"Hetzel\"" "\"imp. de Hetzel\"")))))))

(deftest an-address-is-that-of-the-name-after-it
  (let [r (x/record :intermarc ["245" "1 " "a" "Titre"]
                    ["260" "  " "a" "Paris" "b" "12 rue Brancion" "c" "Secrétariat" "b" "9 rue La Pérouse" "c" "Société" "d" "1968"])]
    (is (= ["__ $aParis (12 rue Brancion) :$bSecrétariat ;$a(9 rue La Pérouse) :$bSociété,$c1968"] (x/marc (x/out :marc21 r) "260")))
    (is (str/includes? (x/plain :ntriples r) "Paris, 12 rue Brancion : Secrétariat ; 9 rue La Pérouse : Société, 1968"))
    (is (= {} (x/faults r)))))

(deftest the-sign-a-title-ends-with-is-its-own
  (let [r (x/record :intermarc ["245" "1 " "a" "Titre"] ["295" "1 " "a" "Dokeo +"] ["280" "  " "a" "1 vol." "e" "1 disque"])]
    (doseq [to x/targets :when (not= :turtle to)]
      (is (str/includes? (x/plain to r) "Dokeo +") (str to)))
    (is (= {} (x/faults r)))
    (is (= :flagged (x/verdict :ntriples r #(str/replace % "Dokeo +" "Dokeo"))))))

(deftest a-place-has-a-name
  (let [r (x/record :intermarc ["245" "1 " "a" "Titre"] ["260" "  " "a" "Paris : Diapofilm, 1979"])]
    (is (not (str/includes? (x/out :ntriples r) "P7_took_place_at")))
    (is (str/includes? (x/plain :ntriples r) "\"Paris : Diapofilm, 1979\""))
    (is (= {} (x/faults r)))))

(defn- coded [d & fields]
  (apply x/record :intermarc ["008" (str "970701" d "frfre p  xb      ")] ["245" "1 " "a" "Titre"] fields))

(deftest a-year-is-kept-as-it-is-coded
  (testing "where the code gives no period, its years are said as they are"
    (doseq [[d t] {"n 1861                 " "1861" "n 18??                 " "18??" "d 1928 192?            " "1928-192?" "p 1730                 " "1730"}
            :let [r (coded d ["260" "  " "a" "London" "c" "[s.n.?]"])]]
      (is (str/includes? (x/out :ntriples r) (str "\"" t "\"")) t)
      (is (str/includes? (x/plain :linked-art r) (str "\"" t "\"")) t)
      (is (str/includes? (x/out :dc r) (str "<dc:date>" t "</dc:date>")) t)
      (is (= {} (x/faults r)) t)))
  (testing "MODS has the form of a whole year alone"
    (is (str/includes? (x/out :mods (coded "n 18??                 ")) "<dateOther>18??</dateOther>"))
    (is (str/includes? (x/out :mods (coded "d 1928 192?            ")) "<dateOther encoding=\"w3cdtf\" point=\"start\">1928</dateOther><dateOther point=\"end\">192?</dateOther>"))))

(deftest a-title-given-twice-is-one-title
  (let [r (x/record :intermarc ["245" "1 " "a" "Nodobotoke" "f" "CreepHyp"] ["245" "1 " "a" "Nodobotoke" "f" "Autre"])]
    (is (nil? (re-find #"tag=\"246\"" (x/out :marc21 r))))
    (is (= {} (x/faults r [:marc21])))))

(deftest the-year-of-a-copyright-is-a-statement-of-its-own
  (let [r (x/record :intermarc ["245" "1 " "a" "X"] ["260" " 1" "a" "Paris" "c" "Didier" "i" "2016"])]
    (is (= {} (x/faults r)))
    (is (re-find #"tag=\"264\" ind1=\" \" ind2=\"4\"><subfield code=\"c\">2016<" (x/out :marc21 r)))
    (is (re-find #"<copyrightDate>2016<" (x/out :mods r)))
    (is (nil? (re-find #"2016" (x/out :dc r))))))

(deftest two-fields-of-one-copyright-are-each-written
  (is (= {} (x/faults (x/record :intermarc ["245" "1 " "a" "X"] ["260" " 1" "a" "Tōkyō" "c" "Sukuwea" "i" "1991"]
                                ["260" " 1" "a" "[Tokyo]" "c" "Squaresoft" "i" "1991"])))))

(deftest the-wrong-number-of-a-marc-21-source-has-the-indicators-of-its-field
  (let [r (first (:records (convert/to-wemi :marc21 {} (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cas a2200000 a 4500</leader><controlfield tag=\"001\">1</controlfield>"
                                                            "<datafield tag=\"022\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">0730-1383</subfield><subfield code=\"y\">0040-0610</subfield></datafield>"
                                                            "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Teaching history.</subfield></datafield></record>"))))]
    (is (= {} (x/faults r [:marc21])))
    (is (re-find #"tag=\"022\" ind1=\"0\" ind2=\" \"><subfield code=\"y\">0040-0610<" (x/out :marc21 r)))))
