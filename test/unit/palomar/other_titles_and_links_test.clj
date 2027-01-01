(ns palomar.other-titles-and-links-test
  "The other titles of a resource, its class marks and the resources it is
   related to: each written as what it is, in every target."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as mxc :refer [marc out]]))

(def ^:private title ["245" "1 " "a" "Le port de sel"])

(defn- im [& fields] (apply mxc/record :intermarc title fields))
(defn- um [& fields] (apply mxc/record :unimarc ["200" "1 " "a" "Le port de sel"] fields))

(defn- faithful [r] (is (= {} (mxc/faults r))))

(deftest a-parallel-title-is-one
  (doseq [r [(im ["247" "1 " "a" "The salt harbour" "e" "a tale"]) (um ["510" "1 " "a" "The salt harbour" "e" "a tale"])]]
    (is (= ["31 $aThe salt harbour :$ba tale"] (marc (out :marc21 r) "246")))
    (is (str/includes? (out :mods r) "<titleInfo type=\"translated\"><title>The salt harbour</title><subTitle>a tale</subTitle></titleInfo>"))
    (is (str/includes? (out :dc r) "<dc:title>The salt harbour : a tale</dc:title>"))
    (is (str/includes? (out :ntriples r) "\"Parallel title\""))
    (is (str/includes? (out :linked-art r) "\"The salt harbour : a tale\""))
    (faithful r)))

(deftest another-title-says-which-it-is
  (let [r (im ["750" "20" "a" "Deux ports" "b" "Lyon"] ["750" "23" "k" "Titre de la planche" "a" "Le sel"] ["753" "03" "a" "Le havre"]
              ["222" "0 " "a" "Le Port" "b" "Lyon"] ["210" "  " "a" "Port"] ["751" " 1" "a" "Port-Sel"])]
    (is (= ["1_ $iTitre développé :$aDeux ports (Lyon)" "1_ $iTitre de la planche :$aLe sel" "1_ $iTitre ajouté par le catalogueur :$aPort-Sel"]
           (sort-by #(.indexOf ["Deux" "sel" "Port"] %) (marc (out :marc21 r) "246"))))
    (is (= ["10 $aLe havre"] (marc (out :marc21 r) "247")))
    (is (= ["_0 $aLe Port$b(Lyon)"] (marc (out :marc21 r) "222")))
    (is (= ["0_ $aPort"] (marc (out :marc21 r) "210")))
    (is (str/includes? (out :mods r) "<titleInfo type=\"alternative\" otherType=\"Variant title\" displayLabel=\"Titre de la planche\"><title>Le sel</title></titleInfo>"))
    (is (str/includes? (out :mods r) "<titleInfo type=\"abbreviated\" otherType=\"Abbreviated key title\"><title>Port</title></titleInfo>"))
    (is (str/includes? (out :dc r) "<dc:title>Le Port (Lyon)</dc:title>"))
    (is (str/includes? (out :dc r) "<dc:description>Titre de la planche : Le sel</dc:description>"))
    (is (contains? (mxc/lost :dc r) [:canon/statement-event :former]))
    (faithful r)))

(deftest the-title-proper-comes-before-a-key-title-of-the-same-words
  (let [r (apply mxc/record :intermarc [["222" "0 " "a" "Argos" "b" "Caracas"] ["245" "1 " "a" "Argos"]])]
    (is (= ["Argos" "Argos (Caracas)"] (map second (re-seq #"<dc:title>([^<]*)" (out :dc r)))))
    (is (= "Argos" (second (re-find #"<titleInfo><title>([^<]*)" (out :mods r)))))
    (faithful r)))

(deftest a-heading-of-the-catalogue-is-no-title-of-the-resource
  (let [r (im ["143" "  " "a" "Méthode" "i" "Anglais" "j" "1650"] ["217" "  " "o" "Série cartographique" "a" "Paris" "b" "Cadastre" "e" "1:1 000" "d" "1937"])
        u (um ["503" "1 " "a" "Méthode (Anglais)" "j" "1650"] ["501" "1 " "a" "Correspondance" "m" "anglais" "k" "1980-"])]
    (is (str/includes? (out :dc r) "<dc:description>Titre de forme : Méthode (Anglais), 1650</dc:description>"))
    (is (not (str/includes? (out :dc r) "<dc:title>Méthode")))
    (is (str/includes? (out :mods r) "otherType=\"Form title\"><title>Méthode (Anglais), 1650</title>"))
    (is (some #{"1_ $iTitre de forme :$aMéthode (Anglais),$f1650"} (marc (out :marc21 r) "246")))
    (is (str/includes? (out :dc r) "<dc:description>Vedette de série : Série cartographique. Paris : Cadastre : 1:1 000, 1937</dc:description>"))
    (is (= ["10 $aCorrespondance.$langlais,$f1980-"] (marc (out :marc21 u) "243")))
    (faithful r) (faithful u)))

(deftest a-class-mark-has-its-scheme
  (let [r (im ["676" "  " "3" "13589843" "i" "782.421 66" "v" "23" "a" "Rock"] ["680" "7 " "a" "104" "g" "104"])
        u (um ["676" "  " "a" "782.421 66" "v" "23"] ["686" "  " "a" "104" "2" "Cadre de classement de la Bibliographie nationale française"])]
    (doseq [x [r u]]
      (is (= ["04 $a782.421 66$223"] (marc (out :marc21 x) "082")))
      (is (empty? (marc (out :marc21 x) "084")) "a scheme with no code of its own (ADR 0259)")
      (is (str/includes? (out :marc21 x) ">Cadre de classement de la Bibliographie nationale française : 104<"))
      (is (str/includes? (out :mods x) "<classification authority=\"ddc\" edition=\"23\">782.421 66</classification>"))
      (is (str/includes? (out :mods x) "<classification displayLabel=\"Cadre de classement de la Bibliographie nationale française\">104</classification>"))
      (is (str/includes? (out :ntriples x) "\"Dewey Decimal Classification\""))
      (is (str/includes? (out :linked-art x) "\"782.421 66\""))
      (is (contains? (mxc/lost :ntriples x) [(if (= x r) :intermarc/f676_v :unimarc/f676_v) nil]))
      (is (str/includes? (out :dc x) "<dc:subject>Dewey Decimal Classification : 782.421 66</dc:subject>"))
      (faithful x))))

(deftest a-related-resource-is-in-the-relation-its-field-states
  (let [r (im ["780" " 0" "3" "41111233" "t" "Le Commissionnaire" "x" "2017-9154"] ["785" " 2" "t" "La Feuille" "x" "2681-1170"]
              ["776" "2 " "t" "Studia" "x" "0585-5292" "d" "1994-2012"] ["430" "  " "t" "Pasillo" "s" "Loco 9101"] ["748" "  " "a" "Harlem" "e" "blues"]
              ["455" "2 " "t" "Vue du port"] ["455" "1 " "t" "Portefeuille" "v" "01"] ["763" "2 " "t" "Economy" "y" "0-87187-256-0"]
              ["376" "  " "t" "Copie" "x" "2705-9553" "u" "https://example.org/ark:/1/a" "a" "Bibliothèque (Besançon)"])
        m (out :marc21 r)]
    (is (= ["00 $tLe Commissionnaire$x2017-9154"] (marc m "780")))
    (is (= ["02 $tLa Feuille$x2681-1170"] (marc m "785")))
    (is (= ["0_ $tStudia$x0585-5292$d1994-2012"] (marc m "776")))
    (is (= ["0_ $tPasillo$oLoco 9101"] (marc m "775")))
    (is (= ["1_ $tHarlem : blues"] (marc m "777")))
    (is (= ["1_ $tVue du port"] (marc m "774")))
    (is (= ["1_ $tPortefeuille$g01"] (marc m "773")))
    (is (= ["0_ $tEconomy$z0-87187-256-0"] (marc m "772")))
    (is (= ["08 $iReproduit comme :$tCopie$x2705-9553$nBibliothèque (Besançon)"] (marc m "787")))
    (is (= ["41 $uhttps://example.org/ark:/1/a"] (marc m "856")))
    (let [x (out :mods r)]
      (is (str/includes? x "<relatedItem type=\"preceding\" displayLabel=\"Continues\"><titleInfo><title>Le Commissionnaire</title></titleInfo><identifier type=\"issn\">2017-9154</identifier></relatedItem>"))
      (is (str/includes? x "<relatedItem otherType=\"Issued with\" displayLabel=\"Issued with\"><titleInfo><title>Harlem</title><subTitle>blues</subTitle></titleInfo></relatedItem>"))
      (is (str/includes? x "<location><physicalLocation>Bibliothèque (Besançon)</physicalLocation><url>https://example.org/ark:/1/a</url></location>")))
    (is (str/includes? (out :dc r) "<dc:relation>https://example.org/ark:/1/a</dc:relation>"))
    (is (str/includes? (out :dc r) "<dc:relation>Harlem : blues</dc:relation>"))
    (is (str/includes? (out :ntriples r) "\"Superseded by\""))
    (is (str/includes? (out :linked-art r) "\"Le Commissionnaire. ISSN 2017-9154\""))
    (faithful r)))

(deftest a-document-about-a-show-names-it
  (let [r (im ["440" "  " "3" "43832849" "t" "Coriolan : drame" "l" "Lyon : Théâtre de Fourvière" "d" "19530704"])]
    (is (str/includes? (out :dc r) "<dc:description>Document relatif au spectacle : Coriolan : drame. - Lyon : Théâtre de Fourvière, 19530704</dc:description>"))
    (is (= ["08 $iDocument relatif au spectacle :$tCoriolan : drame$nLyon : Théâtre de Fourvière, 19530704"] (marc (out :marc21 r) "787")))
    (is (str/includes? (out :mods r) "<note type=\"venue\">Lyon : Théâtre de Fourvière, 19530704</note></relatedItem>"))
    (faithful r)))

(deftest a-unimarc-link-says-the-relation-of-its-tag
  (let [r (um ["432" " 1" "t" "Revue" "x" "0398-7620"] ["421" " 1" "t" "Plan"] ["461" " 0" "t" "Album" "v" "3"])]
    (is (= ["02 $tRevue$x0398-7620"] (marc (out :marc21 r) "780")))
    (is (= ["0_ $tPlan"] (marc (out :marc21 r) "770")))
    (faithful r))
  (testing "a 462 goes down from a collection, and a lone 463 up from a piece"
    (let [down (mxc/record-of :unimarc "     nkc  22        450 " ["200" "1 " "a" "Portefeuille"] ["462" " 0" "t" "Vue du port"])
          up   (mxc/record-of :unimarc "     nkm  22        450 " ["200" "1 " "a" "Portrait"] ["463" " 0" "t" "Album 62"])
          odd  (um ["463" " 0" "t" "Album 62"] ["463" " 0" "t" "Album 63"])]
      (is (= ["1_ $tVue du port"] (marc (out :marc21 down) "774")))
      (is (= ["1_ $tAlbum 62"] (marc (out :marc21 up) "773")))
      (testing "two of no stated level are related, and no more"
        (is (= ["1_ $tAlbum 62" "1_ $tAlbum 63"] (marc (out :marc21 odd) "787")))
        (is (not (re-find #"type=\"(host|constituent)\"" (out :mods odd)))))
      (run! faithful [down up odd]))))

(deftest the-audit-sees-a-relation-or-a-title-given-as-another
  (let [r (im ["780" " 0" "t" "Le Commissionnaire"] ["750" "21" "a" "The salt"] ["676" "  " "i" "782.4" "v" "23"])
        sees (fn [to from in] (is (not= :faithful (mxc/verdict to r #(str/replace % from in))) (str to " " from)))]
    (sees :marc21 "tag=\"780\" ind1=\"0\" ind2=\"0\"" "tag=\"780\" ind1=\"0\" ind2=\"2\"")
    (sees :marc21 "tag=\"780\" ind1=\"0\" ind2=\"0\"" "tag=\"770\" ind1=\"0\" ind2=\" \"")
    (sees :marc21 "tag=\"246\" ind1=\"3\" ind2=\"1\"" "tag=\"246\" ind1=\"1\" ind2=\"4\"")
    (sees :marc21 "tag=\"082\"" "tag=\"080\"")
    (sees :mods "type=\"preceding\"" "type=\"succeeding\"")
    (sees :mods "displayLabel=\"Continues\"" "displayLabel=\"Supersedes\"")
    (sees :mods "type=\"translated\"" "type=\"alternative\" otherType=\"Cover title\"")
    (sees :mods "authority=\"ddc\"" "authority=\"udc\"")
    (sees :ntriples "\"Continues\"" "\"Supersedes\"")
    (sees :linked-art "\"Continues\"" "\"Supersedes\"")))

(deftest the-address-of-a-copy-is-a-relation-and-a-text-about-the-resource
  (let [u "http://gallica.bnf.fr/ark:/12148/btv1b23007356"]
    (doseq [r [(im ["856" "4 " "u" u "d" "20050719"]) (um ["856" "4 " "u" u])]]
      (is (str/includes? (out :dc r) (str "<dc:relation>" u "</dc:relation>")))
      (is (str/includes? (out :ntriples r) "\"Electronic Location\""))
      (is (str/includes? (out :ntriples r) (str "\"" u "\"")))
      (faithful r)
      (is (not= :faithful (mxc/verdict :ntriples r #(str/replace % "btv1b23007356" "btv1b23007357"))))
      (is (not= :faithful (mxc/verdict :dc r #(str/replace % "btv1b23007356" "btv1b23007357")))))
    (let [r (um ["856" " 2" "u" "204105" "b" "Première de couverture"])]
      (is (not (str/includes? (out :dc r) "204105")) "a number is no address")
      (is (contains? (mxc/lost :dc r) [:canon/digital-object "204105"]))
      (faithful r))))

(deftest a-trade-mark-is-a-note-that-says-so
  (doseq [r [(im ["723" "  " "3" "17129853" "a" "Thomson TO7" "d" "1982-1984"]) (um ["716" "  " "3" "17129853" "a" "Thomson TO7" "f" "1982-1984"])]]
    (is (str/includes? (out :dc r) "<dc:description>Marque : Thomson TO7 (1982-1984)</dc:description>"))
    (is (= ["__ $aMarque : Thomson TO7 (1982-1984)"] (marc (out :marc21 r) "500")))
    (faithful r)
    (doseq [to [:dc :marc21]] (is (not= :faithful (mxc/verdict to r #(str/replace % "Thomson" "Thompson"))) (str to)))))

(deftest a-part-of-no-title-names-none
  (testing "the date of another title, or the edition of a class mark, alone in its field: no field, and a declared loss"
    (doseq [[fmt tag code out-tag] [[:intermarc "140" "j" "243"] [:unimarc "503" "i" "246"] [:unimarc "421" "o" "770"]
                                    [:unimarc "676" "v" "082"] [:intermarc "748" "e" "777"] [:unimarc "686" "2" "084"]]
            :let [r (mxc/record fmt [(if (= :unimarc fmt) "200" "245") "1 " "a" "Coriolan"] [tag "  " code "Zqx"])]]
      (is (empty? (mxc/marc (mxc/out :marc21 r) out-tag)) (str fmt tag code))
      (doseq [to mxc/targets]
        (is (some #(= (keyword (name fmt) (str "f" tag "_" code)) (first %)) (mxc/lost to r)) (str fmt tag code to)))
      (is (= {} (mxc/faults r)) (str fmt tag code))))
  (testing "a resource changed back to another is the 785 of second indicator 8"
    (let [r (mxc/record :unimarc ["200" "1 " "a" "Coriolan"] ["448" " 1" "t" "Le Journal"])]
      (is (= ["08 $tLe Journal"] (mxc/marc (mxc/out :marc21 r) "785")))
      (is (= {} (mxc/faults r))))))
