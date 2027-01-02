(ns palomar.coded-statements-test
  "What the codes of a record say, in the targets that can say it truly: the
   language of a performance and of another text, a country of no event, a
   period beside another date, a class mark, the code of a function, the number
   of an authority record."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as x]))

(def ^:private title ["245" "  " "a" "Un titre" "d" "Texte imprimé"])

(deftest the-language-of-another-text
  (let [r (x/record :intermarc title ["041" "1 " "a" "fre" "c" "eng"])]
    (is (str/includes? (x/out :dc r) "<dc:description>Langue de l'original : anglais</dc:description>"))
    (is (str/includes? (x/out :mods r) "<relatedItem type=\"original\"><language><languageTerm type=\"code\" authority=\"iso639-2b\">eng</languageTerm></language></relatedItem>"))
    (is (str/includes? (x/out :ntriples r) "\"Language of the Original\""))
    (is (str/includes? (x/out :linked-art r) "Language of the Original"))
    (is (empty? (x/faults r)))
    (testing "and the audits see it taken for the resource's own"
      (is (not= :faithful (x/verdict :dc r #(str/replace % "<dc:description>Langue de l'original : anglais</dc:description>" "<dc:language>eng</dc:language>"))))
      (is (not= :faithful (x/verdict :mods r #(str/replace % #"<relatedItem type=\"original\">(<language>.*?</language>)</relatedItem>" "$1"))))
      (is (not= :faithful (x/verdict :ntriples r #(str/replace % "Language of the Original" "Language of the Summary"))))))
  (testing "a MARC 21 record is described in English"
    (is (= "Language of the original" (get-in @(requiring-resolve 'palomar.plugins.dc.export/language-words) [:en :original])))))

(deftest a-class-mark-is-a-subject-under-its-scheme
  (let [r (x/record :intermarc title ["676" "  " "i" "813.54" "v" "23"])]
    (is (str/includes? (x/out :dc r) "<dc:subject>Dewey Decimal Classification : 813.54</dc:subject>"))
    (is (empty? (x/faults r)))
    (is (not= :faithful (x/verdict :dc r #(str/replace % "Dewey Decimal" "Universal Decimal")))))
  (testing "the BnF's own scheme, which no $2 names, is named in a note of a MARC 21 record"
    (let [r (x/record :intermarc title ["680" "  " "a" "801"]) m (x/out :marc21 r)]
      (is (re-find #"tag=\"500\"[^\n]*Cadre de classement de la Bibliographie nationale française : 801" m) m)
      (is (not (str/includes? m "tag=\"084\"")))
      (is (empty? (x/faults r)))
      (is (not= :faithful (x/verdict :marc21 r #(str/replace % "Cadre de classement de la Bibliographie nationale française : 801" "801")))))))

(deftest a-function-of-no-known-name-is-its-code
  (let [r (x/record :intermarc title ["700" "  " "a" "Hugo" "m" "Victor" "4" "3200"])]
    (is (str/includes? (x/out :mods r) "<roleTerm type=\"code\" authority=\"intermarc\" authorityURI=\"http://data.bnf.fr/vocabulary/roles/\">3200</roleTerm>"))
    (is (not (contains? (x/lost :mods r) [:canon/relator "intermarc:3200"])))
    (is (empty? (x/faults r)))
    (is (not= :faithful (x/verdict :mods r #(str/replace % ">3200</roleTerm>" ">3210</roleTerm>"))))))

(deftest the-number-of-an-authority-record-gives-its-ark
  (let [r (x/record :intermarc title
                    ["700" "  " "3" "14954084" "a" "Côte" "m" "Claudius" "4" "0070"]
                    ["606" "  " "3" "11931085" "a" "Chemins de fer"])
        m (x/out :mods r)]
    (is (str/includes? m "<name type=\"personal\" valueURI=\"http://catalogue.bnf.fr/ark:/12148/cb149540844\">"))
    (is (re-find #"<subject[^>]* valueURI=\"http://catalogue.bnf.fr/ark:/12148/cb11931085.\"" m) m)
    (is (empty? (filter #(= :canon/subject-id (first %)) (x/lost :mods r))))
    (is (empty? (x/faults r)))
    (testing "the audit sees another's"
      (is (not= :faithful (x/verdict :mods r #(str/replace % "cb149540844" "cb11907966z"))))
      (is (not= :faithful (x/verdict :mods r #(str/replace % #"cb11931085." "cb11907966z")))))))

(deftest what-a-library-holds-and-who-may-read-it
  (let [r (x/record :intermarc title ["393" "  " "a" "560 feuilles conservées dans la collection BnF"])]
    (is (re-find #"tag=\"500\"[^\n]*560 feuilles conservées dans la collection BnF</subfield><subfield code=\"5\">FrPBN" (x/out :marc21 r)))
    (is (str/includes? (x/out :mods r) "<copyInformation><note>560 feuilles"))
    (is (str/includes? (x/out :dc r) "<dc:description>560 feuilles"))
    (is (empty? (x/faults r))))
  (let [r (x/record :unimarc ["200" "1 " "a" "Un titre"] ["371" "  " "a" "payant"] ["321" "  " "a" "Mir@bel" "x" "2678-0038" "u" "https://reseau-mirabel.info"])]
    (is (re-find #"tag=\"506\"[^\n]*payant" (x/out :marc21 r)))
    (is (str/includes? (x/out :mods r) "<accessCondition type=\"restriction on access\">payant</accessCondition>"))
    (is (str/includes? (x/out :dc r) "Mir@bel, 2678-0038, https://reseau-mirabel.info"))
    (is (empty? (x/faults r)))))

(deftest a-town-s-mint-is-a-body-of-its-own-name
  (let [r (x/record :intermarc title ["710" "  " "3" "1" "a" "Chambéry" "c" "France" "q" "atelier monétaire" "4" "0160"])]
    (is (re-find #"tag=\"710\" ind1=\"2\"[^\n]*Chambéry" (x/out :marc21 r)))
    (is (empty? (x/faults r))))
  (testing "a town alone may be a jurisdiction"
    (is (str/includes? (x/out :marc21 (x/record :intermarc title ["710" "  " "a" "Chambéry" "c" "France" "4" "0160"])) "tag=\"720\""))))

(deftest a-copyright-says-so-in-a-date
  (let [r (x/record :intermarc title ["260" "  " "a" "Paris" "c" "A" "d" "cop. 2000"])]
    (is (str/includes? (x/out :dc r) "<dc:date>cop. 2000</dc:date>"))
    (is (empty? (x/faults r)))
    (is (not= :faithful (x/verdict :dc r #(str/replace % "cop. 2000" "2000"))))))

(deftest what-the-codes-say-it-is
  (let [r (x/record :intermarc ["245" "  " "a" "Un titre"])]
    (is (str/includes? (x/out :dc r) "<dc:type>text</dc:type>"))
    (is (empty? (x/faults r)))
    (is (not= :faithful (x/verdict :dc r #(str/replace % "<dc:type>text</dc:type>" "")))
        "the audit misses it")
    (is (not= :faithful (x/verdict :dc r #(str/replace % "<dc:type>text</dc:type>" "<dc:type>still image</dc:type>"))))))

(defn- performance [& fields]
  (apply x/record-of :intermarc "00842c0 m 22000272  45v " ["008" "850214s 1956                 frfre     b  001 "] ["041" "  " "a" "fre"] ["245" "1 " "a" "Coriolan"]
         fields))

(deftest what-the-codes-say-of-a-performance
  (let [r (performance ["265" "  " "a" "Anvers" "p" "be" "c" "Theatre" "d" "19560312"])]
    (testing "its language, which no Expression holds"
      (is (str/includes? (x/out :ntriples r) "300435433"))
      (is (str/includes? (x/out :linked-art r) "Language Statement")))
    (testing "the country its field defines as a publication's, which is not where it was given"
      (is (str/includes? (x/out :ntriples r) "\"Country of Publication or Production\""))
      (is (str/includes? (x/out :mods r) "<note displayLabel=\"Country of publication or production\">France</note>")))
    (testing "the year of its day, in machine form"
      (is (str/includes? (x/out :mods r) "<dateOther type=\"performance\" encoding=\"w3cdtf\">1956</dateOther>")))
    (is (= {} (x/faults r)))
    (is (not= :faithful (x/verdict :ntriples r #(str/replace % "Language Statement" "Statement of Responsibility"))))
    (is (not= :faithful (x/verdict :mods r #(str/replace % "<note displayLabel=\"Country of publication or production\">" "<note>"))))))

(deftest a-period-beside-another-date
  (let [r (x/record :intermarc ["008" "850214m 1875 1895            frfre     b  001 "] title ["260" "  " "a" "Paris" "c" "A" "d" "[1900]"])]
    (is (str/includes? (x/out :dc r) "<dc:date>1875-1895</dc:date>"))
    (is (re-find #"<dateOther[^>]*point=\"start\">1875" (x/out :mods r)))
    (is (str/includes? (x/out :ntriples r) "\"1875-1895\""))
    (is (str/includes? (x/out :linked-art r) "1875-1895"))
    (is (= {} (x/faults r))))
  (testing "one the date transcribed holds is said by it"
    (let [r (x/record :intermarc ["008" "850214s 1900                 frfre     b  001 "] title ["260" "  " "a" "Paris" "c" "A" "d" "[1900]"])]
      (is (not (str/includes? (x/out :dc r) "<dc:date>1900</dc:date>")))
      (is (= {} (x/faults r))))))
