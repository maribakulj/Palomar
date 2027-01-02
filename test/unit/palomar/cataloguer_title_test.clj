(ns palomar.cataloguer-title-test
  "A title the cataloguer made is not given as one the resource bears (ADR 0255)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as mxc]))

(def ^:private model
  (mxc/record-of :intermarc "00432n0 m 2200027   45p "
                 ["243" "1 " "a" "Portefeuille de Jules Massenet" "d" "Objet" "c" "accessoire de mode" "p" "eof"]
                 ["261" "  " "d" "[vers 1890-1910]"]))

(deftest a-title-the-cataloguer-made-says-so
  (is (= ["00 $a[Portefeuille de Jules Massenet]$h[Objet] :$b[accessoire de mode]"] (mxc/marc (mxc/out :marc21 model) "245")))
  (is (str/includes? (mxc/out :mods model) "<titleInfo supplied=\"yes\"><title>Portefeuille de Jules Massenet</title><subTitle>accessoire de mode</subTitle></titleInfo>"))
  (is (str/includes? (mxc/out :dc model) "<dc:title>[Portefeuille de Jules Massenet : accessoire de mode]</dc:title>"))
  (doseq [to [:ntriples :linked-art]]
    (is (str/includes? (mxc/out to model) "\"[Portefeuille de Jules Massenet : accessoire de mode]\"") to))
  (is (= {} (mxc/faults model)))
  (testing "its code of a kind of title is declared"
    (doseq [to mxc/targets] (is (some #(= :intermarc/f243_p (first %)) (mxc/lost to model)) to)))
  (testing "the audit sees a title given as transcribed"
    (doseq [[to f] {:mods #(str/replace % " supplied=\"yes\"" "") :marc21 #(str/replace % #"\[(Portefeuille[^\]]*)\]" "$1")
                    :dc #(str/replace % #"\[(Portefeuille[^\]]*)\]" "$1") :ntriples #(str/replace % #"\[(Portefeuille[^\]]*)\]" "$1")
                    :linked-art #(str/replace % #"\[(Portefeuille[^\]]*)\]" "$1")}]
      (is (= :flagged (mxc/verdict to model f)) to))))

(deftest a-made-title-of-one-subfield-is-found-in-its-brackets
  (is (= {} (mxc/faults (mxc/record-of :intermarc "00388c0 m 2200027   45p " ["243" "1 " "a" "Baton de chef" "d" "Objet"])))))

(deftest brackets-are-not-doubled
  (let [r (mxc/record :intermarc ["243" "1 " "a" "[Plume trouvée]"])]
    (is (= ["00 $a[Plume trouvée]"] (mxc/marc (mxc/out :marc21 r) "245")))
    (is (str/includes? (mxc/out :dc r) "<dc:title>[Plume trouvée]</dc:title>"))
    (is (= {} (mxc/faults r))))
  (let [r (mxc/record :unimarc ["200" "1 " "a" "[Coriolan]" "b" "Images animées"])]
    (is (= ["00 $a[Coriolan]$h[Images animées]"] (mxc/marc (mxc/out :marc21 r) "245")))
    (is (str/includes? (mxc/out :mods r) "<titleInfo supplied=\"yes\"><title>[Coriolan]</title>"))
    (is (= {} (mxc/faults r)))))

(deftest the-end-of-a-title-is-part-of-it
  (let [r (mxc/record :intermarc ["245" "1 " "a" "Il Soldato francese" "d" "Texte imprimé" "r" ". Di D. Gerolamo di Negro"])]
    (is (= ["00 $aIl Soldato francese$h[Texte imprimé]$b. Di D. Gerolamo di Negro"] (mxc/marc (mxc/out :marc21 r) "245")))
    (is (str/includes? (mxc/out :dc r) "<dc:title>Il Soldato francese . Di D. Gerolamo di Negro</dc:title>"))
    (is (= {} (mxc/faults r)))))

(deftest no-number-is-no-identifier
  (doseq [r [(mxc/record :intermarc ["028" "  " "a" "[sans réf.]" "b" "Chambre Syndicale"] ["245" "1 " "a" "Un disque"])
             (mxc/record :unimarc ["071" "01" "a" "[sans réf.]" "b" "Chambre Syndicale"] ["200" "1 " "a" "Un disque"])]]
    (is (str/includes? (mxc/out :marc21 r) "<subfield code=\"a\">[sans réf.]</subfield>") "MARC 21 transcribes it")
    (doseq [to [:dc :mods :ntriples :linked-art]]
      (is (not (str/includes? (mxc/out to r) "sans réf")) to)
      (is (contains? (mxc/lost to r) [:canon/identifier "[sans réf.]"]) to))
    (is (= {} (mxc/faults r)))
    (is (= :flagged (mxc/verdict :dc r #(str/replace % "</metadata>" "<dc:identifier>[sans réf.]</dc:identifier></metadata>"))))
    (is (= :flagged (mxc/verdict :mods r #(str/replace % "</mods>" "<identifier>[sans réf.]</identifier></mods>"))))))

(deftest a-first-performance-is-not-the-one-described
  (let [r (mxc/record-of :intermarc "00432n0 v 2200027   45p " ["245" "1 " "a" "La Tosca" "d" "Spectacle"]
                         ["265" "  " "a" "Paris" "p" "fr" "c" "Opéra" "d" "20090514"]
                         ["315" "1 " "a" "Rome" "p" "it" "c" "Teatro Costanzi" "d" "1900-01-14"])]
    (is (str/includes? (mxc/out :dc r) "<dc:description>Première représentation : Rome (it), Teatro Costanzi, 1900-01-14</dc:description>"))
    (is (str/includes? (mxc/out :mods r) "<note>Première représentation : Rome (it), Teatro Costanzi, 1900-01-14</note>"))
    (is (= {} (mxc/faults r)))))

(deftest a-monograph-of-several-years-has-not-ceased
  (let [r (mxc/record-of :intermarc "00878c03m02200027   45e " ["008" "170412d 1874 1968            frfre1    b      "] ["245" "1 " "a" "Carte géologique"])
        m (mxc/out :marc21 r)]
    (is (str/includes? m "<controlfield tag=\"008\">170412m18741968fr "))
    (is (= {} (mxc/faults r)))
    (is (= :flagged (mxc/verdict :marc21 r #(str/replace % "170412m" "170412d"))))))

(deftest a-code-of-no-list-is-not-written-as-one-of-it
  (let [r (mxc/record :intermarc ["008" "890714s 1984        .... ....frfrd     b  001 "] ["245" "1 " "a" "Notre patois"])]
    (is (not (str/includes? (mxc/out :mods r) "languageTerm")))
    (is (contains? (mxc/lost :mods r) [:intermarc/f008 "frd"]))
    (is (= {} (mxc/faults r)))
    (is (= :flagged (mxc/verdict :mods r #(str/replace % "</mods>" "<language><languageTerm type=\"code\" authority=\"iso639-2b\">frd</languageTerm></language></mods>"))))))

(deftest a-made-title-beside-the-one-borne-says-so-too
  (let [r (mxc/record :intermarc ["245" "1 " "a" "Coriolan"] ["243" "1 " "a" "Programme" "c" "affiche"])]
    (is (= ["3_ $a[Programme :$baffiche]"] (mxc/marc (mxc/out :marc21 r) "246")))
    (is (str/includes? (mxc/out :mods r) "<titleInfo type=\"alternative\" supplied=\"yes\"><title>Programme</title><subTitle>affiche</subTitle></titleInfo>"))
    (is (str/includes? (mxc/out :dc r) "<dc:title>[Programme : affiche]</dc:title>"))
    (is (= {} (mxc/faults r)))
    (is (= :flagged (mxc/verdict :marc21 r #(str/replace % "[Programme" "Programme"))))
    (is (= :flagged (mxc/verdict :mods r #(str/replace % " supplied=\"yes\"" ""))))))
