(ns palomar.plugins.statement-export-test
  "What Dublin Core and MODS write of a record's statements, and that each part
   they do not write is declared, by its value (ADR 0190, 0192)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.dc.export :as dc]
            [palomar.plugins.mods.export :as mods]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.statements :as statements]))

(defn- fields-xml [fields]
  (apply str (for [[tag inds & subs] fields]
               (if (nil? subs)
                 (str "<controlfield tag=\"" tag "\">" inds "</controlfield>")
                 (str "<datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
                      (apply str (for [[c v] (partition 2 subs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>")))))

(defn- record
  "The record of `fmt` with `fields`: `[tag value]`, or `[tag inds code text …]`."
  [fmt & fields]
  (first
   (:records
    (convert/to-wemi
     fmt {}
     (if (= :marc21 fmt)
       (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
            (fields-xml (cons ["001" "x1"] fields)) "</record>")
       (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"" (name fmt) "\" type=\"Bibliographic\" id=\"ark:/12148/cb1234\">"
            "<leader>00000c0 m 2200027   45p </leader><controlfield tag=\"001\">FRBNF1</controlfield>"
            (fields-xml fields) "</record>"))))))

(defn- elements
  "The texts of the elements of Dublin Core `out` named `n`."
  [out n]
  (map second (re-seq (re-pattern (str "<dc:" n "(?: [^>]*)?>([^<]*)</dc:" n ">")) out)))

(defn- lost
  "`[kind text]` of each statement part `export-losses` declares, whatever
   the field of the source it is declared under."
  [losses]
  (set (keep (fn [l] (let [v (get-in l [:detail :loss/value])] (when (and (map? v) (:kind v) (:text v)) [(:kind v) (:text v)])))
             losses)))

(defn- has? [out s] (str/includes? out s))

(deftest every-kind-of-part-is-in-both-tables
  (doseq [[target table] {:dc @#'dc/statement-table :mods @#'mods/statement-table}
          [area kinds] statements/part-kinds
          kind kinds]
    (let [entry (get-in table [area kind])]
      (is (or (string? entry) (and (keyword? (:cause entry)) (string? (:why entry))))
          (str target " says nothing of the " kind " of the " area)))))

(deftest each-part-is-written-or-declared
  (testing "no part of a statement is left out in silence, whatever the format"
    (doseq [r [(record :intermarc ["008" "150506s 1894                 frfre     b  001 "]
                       ["041" "  " "a" "fre" "c" "eng"]
                       ["245" "  " "a" "Pays" "d" "Texte imprimé" "e" "sous" "h" "2" "i" "Suite" "f" "par A"]
                       ["250" "  " "a" "2e éd."] ["256" "  " "a" "1:80 000" "c" "W 5"]
                       ["260" "  " "a" "Paris" "b" "3 rue X" "c" "A" "d" "1894"] ["270" "  " "a" "Tours" "c" "Mame"]
                       ["280" "  " "a" "1 vol." "d" "18 cm"] ["295" "  " "a" "Coll" "v" "3" "x" "1284-151X"])
               (record :marc21 ["245" "10" "a" "Title :" "b" "rest /" "c" "by A."] ["260" "  " "a" "Paris :" "b" "Hetzel," "c" "1862."])]
            [table losses] [[@#'dc/statement-table dc/export-losses] [@#'mods/statement-table mods/export-losses]]]
      (let [placed (se/placed table r)
            parts  (mapcat :parts placed)]
        (is (every? #(not= (some? (:at %)) (some? (:lost %))) parts))
        (is (= (set (for [p parts :when (:lost p)] [(:kind p) (:text p)])) (lost (losses r))))))))

(deftest a-title-is-written-in-its-parts
  (let [r (record :intermarc ["245" "  " "a" "Le *Pays" "d" "Texte imprimé" "e" "un essai" "h" "2" "i" "La suite" "f" "par A" "g" "ill. B"])
        d (dc/->dc-xml r) m (mods/->mods-xml r)]
    (is (= ["Le Pays : un essai. 2, La suite"] (elements d "title")))
    (is (= ["Texte imprimé"] (elements d "type")))
    (is (contains? (lost (dc/export-losses r)) [:responsibility "par A"]))
    (is (has? m "<titleInfo><nonSort>Le </nonSort><title>Pays</title><subTitle>un essai</subTitle><partNumber>2</partNumber><partName>La suite</partName></titleInfo>"))
    (is (has? m "<note type=\"statement of responsibility\">par A ; ill. B</note>"))
    (is (= 1 (count (re-seq #"<titleInfo" m))) "the title is not written again from :canon/title")))

(deftest a-marc21-title-is-without-its-punctuation
  (testing "the marks MARC 21 records at the end of a subfield are no part of a value"
    (let [m (mods/->mods-xml (record :marc21 ["245" "14" "a" "The land :" "b" "an essay /" "c" "by A."]))]
      (is (has? m "<titleInfo><nonSort>The </nonSort><title>land</title><subTitle>an essay</subTitle></titleInfo>"))))
  (testing "a $b after = is a parallel title, no subtitle"
    (let [r (record :marc21 ["245" "10" "a" "Le pays =" "b" "The land"])]
      (is (has? (mods/->mods-xml r) "<titleInfo type=\"translated\"><title>The land</title></titleInfo>"))
      (is (= ["Le pays" "The land"] (elements (dc/->dc-xml r) "title")))))
  (testing "a second indicator that cuts a word is not believed"
    (is (not (has? (mods/->mods-xml (record :marc21 ["245" "13" "a" "Lands of A"])) "nonSort")))))

(deftest further-titles-are-titles
  (let [r (record :intermarc ["245" "  " "a" "Loveless love" "d" "Enregistrement sonore" "b" "Papa's gone"])]
    (is (= ["Loveless love ; Papa's gone"] (elements (dc/->dc-xml r) "title")))
    (is (has? (mods/->mods-xml r) "<titleInfo><title>Papa's gone</title></titleInfo>"))))

(deftest a-place-goes-with-its-publisher
  (let [r (record :unimarc ["210" "  " "a" "Paris" "c" "A" "a" "Lyon" "c" "B" "d" "1894" "e" "Tours" "g" "Mame"]
                  ["210" "  " "a" "Lille" "c" "C" "d" "1901"])
        m (mods/->mods-xml r) d (dc/->dc-xml r)
        place #(str "<place><placeTerm type=\"text\">" % "</placeTerm></place>")]
    (is (has? m (str "<originInfo>" (place "Paris") "<publisher>A</publisher><dateIssued>1894</dateIssued></originInfo>")))
    (is (has? m (str "<originInfo>" (place "Lyon") "<publisher>B</publisher><dateIssued>1894</dateIssued></originInfo>")))
    (is (has? m (str "<originInfo eventType=\"manufacture\">" (place "Tours") "<publisher>Mame</publisher></originInfo>")))
    (is (has? m (str "<originInfo>" (place "Lille") "<publisher>C</publisher><dateIssued>1901</dateIssued></originInfo>")))
    (is (= ["A" "B" "C"] (elements d "publisher")) "once each, a printer is no publisher")
    (is (= ["1894" "1901"] (elements d "date")) "once each")
    (is (contains? (lost (dc/export-losses r)) [:manufacturer "Mame"]))
    (is (contains? (lost (dc/export-losses r)) [:place "Paris"]))))

(deftest the-event-of-a-statement-is-its-origininfo-s
  (let [out (fn [ind2] (mods/->mods-xml (record :marc21 ["245" "10" "a" "T"] ["264" (str " " ind2) "a" "Paris" "b" "A" "c" "1990"])))]
    (is (re-find #"eventType=\"publication\">.*<dateIssued>1990" (out "1")))
    (is (re-find #"eventType=\"production\">.*<dateOther type=\"production\">1990" (out "0")))
    (is (re-find #"eventType=\"distribution\">.*<publisher>A</publisher><dateOther type=\"distribution\">1990" (out "2")))
    (is (re-find #"eventType=\"manufacture\">.*<dateOther type=\"manufacture\">1990" (out "3")))
    (is (re-find #"eventType=\"copyright\">.*<copyrightDate>1990" (out "4")))
    (is (not (re-find #"<publisher>" (out "4"))) "the holder of a copyright is no publisher"))
  (testing "Dublin Core: a distributor makes the resource available, and that it distributes is declared"
    (let [r (record :marc21 ["245" "10" "a" "T"] ["264" " 2" "a" "Paris" "b" "A" "c" "1990"])]
      (is (= ["A"] (elements (dc/->dc-xml r) "publisher")))
      (is (some #(= :canon/statement-event (get-in % [:detail :loss/source-field])) (dc/export-losses r)))))
  (testing "a producer is no publisher"
    (is (empty? (elements (dc/->dc-xml (record :marc21 ["245" "10" "a" "T"] ["264" " 0" "b" "A"])) "publisher")))))

(deftest a-formula-is-no-name
  (let [r (record :intermarc ["008" "150506s 1894                 frfre     b  001 "] ["245" "  " "a" "T"]
                  ["260" "  " "a" "[S.l.]" "c" "[s.n.]" "d" "[s.d.]"])
        d (dc/->dc-xml r) m (mods/->mods-xml r)]
    (doseq [out [d m] f ["S.l." "s.n." "s.d."]] (is (not (has? out f)) f))
    (doseq [ls [(dc/export-losses r) (mods/export-losses r)]]
      (is (every? (lost ls) [[:place "[S.l.]"] [:agent "[s.n.]"] [:date "[s.d.]"]])))
    (testing "the coded date is then the date"
      (is (= ["1894"] (elements d "date")))
      (is (has? m "<dateOther encoding=\"w3cdtf\">1894</dateOther>")))))

(deftest a-coded-date-is-written-when-no-other-is
  (let [r #(record :intermarc ["008" (str "150506" %1 " " %2 " " %3 "            frfre     b  001 ")] ["245" "  " "a" "T"])]
    (testing "a period is its two years"
      (is (= ["1981-1985"] (elements (dc/->dc-xml (r "m" "1981" "1985")) "date")))
      (is (has? (mods/->mods-xml (r "m" "1981" "1985"))
                "<dateOther encoding=\"w3cdtf\" point=\"start\">1981</dateOther><dateOther encoding=\"w3cdtf\" point=\"end\">1985</dateOther>")))
    (testing "the second year of a reprint is no end of a period"
      (is (= ["1981"] (elements (dc/->dc-xml (r "r" "1981" "1885")) "date"))))
    (testing "a year partly unknown is said as it is coded, and is no W3CDTF date"
      (is (= ["19.."] (elements (dc/->dc-xml (r "s" "19.." "    ")) "date")))
      (is (has? (mods/->mods-xml (r "s" "19.." "    ")) "<dateOther>19..</dateOther>"))))
  (testing "a copyright date dates no publication: it leaves the coded one"
    (let [r (record :marc21 ["008" "150506s1968    fr            000 0 fre d"] ["245" "10" "a" "T"] ["264" " 4" "c" "P 1968"])]
      (is (= ["1968" "P 1968"] (elements (dc/->dc-xml r) "date")))
      (is (has? (mods/->mods-xml r) "<copyrightDate>P 1968</copyrightDate>"))
      (is (has? (mods/->mods-xml r) "<dateOther encoding=\"w3cdtf\">1968</dateOther>")))))

(deftest languages-are-the-resource-s
  (let [r (record :marc21 ["041" "1 " "a" "fre" "b" "eng" "h" "ger"] ["245" "10" "a" "T"])
        m (mods/->mods-xml r)]
    (is (= ["fre"] (elements (dc/->dc-xml r) "language")))
    (is (has? m "<language><languageTerm type=\"code\" authority=\"iso639-2b\">fre</languageTerm></language>"))
    (is (has? m "<language objectPart=\"summary\"><languageTerm type=\"code\" authority=\"iso639-2b\">eng</languageTerm></language>"))
    (is (= 1 (count (re-seq #"ger<" m))) "the original's is no language of the resource")
    (is (re-find #"<relatedItem type=\"original\"><language><languageTerm[^>]*>ger</languageTerm></language></relatedItem>" m))
    (is (every? (set (elements (dc/->dc-xml r) "description")) ["Language of the original : German" "Language of the summary : English"]))
    (is (not-any? #{:original :summary} (map first (concat (lost (mods/export-losses r)) (lost (dc/export-losses r)))))))
  (testing "codes of another list are not said to be ISO 639-2"
    (is (not (has? (mods/->mods-xml (record :marc21 ["041" "07" "a" "fra" "2" "iso639-3"] ["245" "10" "a" "T"])) "iso639-2b")))))

(deftest the-physical-description-is-one-extent
  (testing "MARC 21 records the mark that introduces the next subfield: it is not doubled"
    (let [r (record :marc21 ["245" "10" "a" "T"] ["300" "  " "a" "1 vol. :" "b" "ill. ;" "c" "23 cm +" "e" "1 CD"])]
      (is (= ["1 vol. : ill. ; 23 cm + 1 CD"] (elements (dc/->dc-xml r) "format")))
      (is (has? (mods/->mods-xml r) "<physicalDescription><extent>1 vol. : ill. ; 23 cm + 1 CD</extent></physicalDescription>")))))

(deftest a-series-is-a-related-item
  (let [r (record :intermarc ["245" "  " "a" "T"] ["295" "  " "a" "Folio" "v" "38" "x" "1284-151X"])]
    (is (has? (mods/->mods-xml r)
              "<relatedItem type=\"series\"><titleInfo><title>Folio</title><partNumber>38</partNumber></titleInfo><identifier type=\"issn\">1284-151X</identifier></relatedItem>"))
    (is (= ["Collection : Folio ; 38"] (elements (dc/->dc-xml r) "description")))
    (is (contains? (lost (dc/export-losses r)) [:issn "1284-151X"]) "a description would not say whose number it is"))
  (testing "a number without the title of its series is not written as its name"
    (let [r (record :unimarc ["200" "  " "a" "T"] ["225" "  " "v" "10"])]
      (is (empty? (elements (dc/->dc-xml r) "description")))
      (is (contains? (lost (dc/export-losses r)) [:number "10"]))
      (is (has? (mods/->mods-xml r) "<partNumber>10</partNumber>"))))
  (is (= ["Series: Folio ; 38"] (elements (dc/->dc-xml (record :marc21 ["245" "10" "a" "T"] ["490" "0 " "a" "Folio ;" "v" "38"])) "description"))))

(deftest edition-numbering-and-material-are-mods-only
  (let [r (record :unimarc ["200" "  " "a" "T"] ["205" "  " "a" "2e éd." "f" "revue par B"] ["206" "  " "a" "x" "b" "1:80 000" "d" "W 5" "c" "Bonne"]
                  ["207" "  " "a" "N° 1 (1900)-"] ["102" "  " "a" "FR"])
        m (mods/->mods-xml r)]
    (is (has? m "<edition>2e éd. / revue par B</edition>"))
    (is (has? m "<cartographics><scale>1:80 000</scale><projection>Bonne</projection><coordinates>W 5</coordinates></cartographics>"))
    (is (has? m "<note type=\"date/sequential designation\">N° 1 (1900)-</note>"))
    (is (has? m "<placeTerm type=\"code\" authority=\"iso3166\">FR</placeTerm>"))
    (is (every? (lost (dc/export-losses r)) [[:edition "2e éd."] [:scale "1:80 000"] [:numbering "N° 1 (1900)-"] [:iso-3166 "FR"]]))))

(deftest a-standard-number-has-its-type
  (let [m (mods/->mods-xml (record :unimarc ["010" "  " "a" "2-07-010001-4"] ["011" "  " "a" "1284-151X"] ["073" " 0" "a" "9782070100019"] ["200" "  " "a" "T"]))]
    (is (has? m "<identifier type=\"isbn\">2-07-010001-4</identifier>"))
    (is (has? m "<identifier type=\"issn\">1284-151X</identifier>"))
    (is (has? m "<identifier type=\"ean\">9782070100019</identifier>"))
    (is (has? m "<identifier>FRBNF1</identifier>") "a number of no list has none")))

(deftest only-a-uri-is-a-url
  (let [r (record :unimarc ["200" "  " "a" "T"] ["856" "0 " "u" "mél : jjbrun@ceis-strat.com"] ["856" "4 " "u" "http://example.org/a"])
        m (mods/->mods-xml r)]
    (is (has? m "<url>http://example.org/a</url>"))
    (is (not (has? m "jjbrun")))
    (is (some #(has? (str (get-in % [:detail :loss/value])) "jjbrun") (mods/export-losses r)))))

(deftest a-code-that-names-nothing-is-declared
  (testing "a country not known, a language that is no code: on no statement, so declared by its own field"
    (let [r (record :unimarc ["101" "0 " "a" "fre" "a" "x"] ["102" "  " "a" "XX"] ["200" "  " "a" "T"])
          gone (fn [ls] (set (map #(get-in % [:detail :loss/value]) ls)))]
      (is (every? (gone (dc/export-losses r)) ["XX" "x"]))
      (is (every? (gone (mods/export-losses r)) ["XX" "x"]))
      (is (not (has? (mods/->mods-xml r) "XX"))))))

(deftest a-record-without-statements-is-as-before
  (let [r (first (:records (convert/to-wemi :mods {} (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.7\"><titleInfo><title>T</title></titleInfo>"
                                                          "<originInfo><publisher>A</publisher><dateIssued>1990</dateIssued></originInfo>"
                                                          "<identifier type=\"isbn\">2070100011</identifier>"
                                                          "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))))]
    (is (empty? (se/placed {} r)))
    (is (= r (se/uncovered r)))
    (is (has? (mods/->mods-xml r) "<identifier>2070100011</identifier>"))
    (is (empty? (lost (mods/export-losses r))))))

(deftest the-honest-outputs-are-faithful
  (doseq [r [(record :intermarc ["008" "150506s 1894                 frfre     b  001 "] ["041" "  " "a" "fre" "c" "eng"]
                     ["245" "  " "a" "Le *Pays" "d" "Texte imprimé" "e" "sous" "h" "2" "i" "Suite" "f" "par A"]
                     ["260" "  " "a" "Paris" "c" "A" "a" "Lyon" "c" "[s.n.]" "d" "[1894?]"] ["270" "  " "a" "Tours" "c" "Mame"]
                     ["280" "  " "a" "1 vol." "c" "ill." "d" "18 cm"] ["295" "  " "a" "Coll" "v" "3" "x" "1284-151X"])
             (record :marc21 ["041" "1 " "a" "engfre" "h" "ger"] ["245" "14" "a" "The land :" "b" "an essay /" "c" "by A."] ["250" "  " "a" "2nd ed."]
                     ["264" " 1" "a" "Paris :" "b" "Hetzel," "c" "1862."] ["264" " 4" "c" "©1861"]
                     ["300" "  " "a" "1 vol. :" "b" "ill. ;" "c" "23 cm +" "e" "1 CD"] ["490" "0 " "a" "Folio ;" "v" "38"])
             ;; the coded year is the transcribed one, and is declared left out
             (record :intermarc ["008" "150506s 1900                 frfre     b  001 "] ["245" "  " "a" "T"] ["260" "  " "a" "Paris" "d" "1900"])
             (record :unimarc ["101" "0 " "a" "fre" "a" "x"] ["102" "  " "a" "XX"] ["200" "  " "a" "T"])
             (record :unimarc ["101" "1 " "a" "fre" "c" "eng"] ["200" "  " "a" "T" "d" "Other" "e" "sub"] ["210" "  " "a" "Paris" "c" "A" "d" "1894" "e" "Tours" "g" "Mame"]
                     ["215" "  " "a" "1 vol." "d" "18 cm"] ["225" "  " "a" "Coll" "x" "1284-151X" "f" "Institut" "v" "3"])]
          to [:dc :mods]]
    (let [a (fid/audit-record to r)]
      (is (= [[] []] [(vec (:unaccounted a)) (vec (:invented a))]) to))))
