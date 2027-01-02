(ns palomar.plugins.marc21.description-test
  "The MARC 21 description of a record (ADR 0195 to 0197): its type, its 008,
   its descriptive fields from the statements of its source, its numbers in
   their fields, and an audit that finds each of them altered."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.eval.output-invariants :as inv]
            [palomar.fidelity :as fidelity]
            [palomar.ledger :as ledger]
            [palomar.plugins.marc21.coded :as coded]
            [palomar.plugins.marc21.export :as mex]))

(defn- control [tag v] (str "<mxc:controlfield tag=\"" tag "\">" v "</mxc:controlfield>"))

(defn- field [[tag inds & sfs]]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\"" (subs inds 0 1) "\" ind2=\"" (subs inds 1 2) "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- bnf [fmt leader controls fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbd1\" type=\"Bibliographic\">"
       "<mxc:leader>" leader "</mxc:leader>" (control "001" "FRBNFd1")
       (apply str (map (partial apply control) controls)) (apply str (map field fields))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private um-leader "     cam  22        450 ")
(def ^:private im-leader "     c0 m 22        45a ")

(defn- unimarc [& fields] (bnf "UNIMARC" um-leader [] fields))
(defn- intermarc [controls & fields] (bnf "INTERMARC" im-leader controls fields))

(defn- out [from source] (:output (convert/convert {:from from :to :marc21 :source source})))

(defn- fields-of
  "`[tag inds [code value] …]` of each data field of `xml` whose tag is in `tags`."
  [xml & tags]
  (for [[_ tag i1 i2 body] (re-seq #"<datafield tag=\"(\d{3})\" ind1=\"(.)\" ind2=\"(.)\">(.*?)</datafield>" xml)
        :when (contains? (set tags) tag)]
    (into [tag (str i1 i2)] (map (comp vec rest)) (re-seq #"<subfield code=\"(.)\">([^<]*)</subfield>" body))))

(defn- f008 [xml] (second (re-find #"<controlfield tag=\"008\">([^<]*)<" xml)))

(defn- verdict [from source] (fidelity/verdict (fidelity/audit {:from from :to :marc21 :source source})))

;; --- 008 ----------------------------------------------------------------------------

(deftest an-008-says-what-the-source-codes-and-no-more
  (testing "INTERMARC"
    (is (= "870901m17201893xxu|||||||||||||||||eng||"
           (f008 (out :intermarc (intermarc [["008" "870901m 1720 1893            useng     b  001 "]] ["245" "1 " "a" "Un titre"]))))))
  (testing "UNIMARC: dates, ISO 3166 country and language converted"
    (let [xml (out :unimarc (unimarc ["100" "  " "a" "19870901d1984    m  y0frey50      ba"] ["101" "0 " "a" "ita"] ["102" "  " "a" "DE"]
                                     ["200" "1 " "a" "Un titre"]))]
      (is (= "870901s1984    gw |||||||||||||||||ita||" (f008 xml)))
      (is (= [] (inv/errors :marc21 xml)))
      (is (empty? (fields-of xml "041" "044")) "one language, one country: the 008 says them")))
  (testing "nothing coded: the fill character, and blanks for the date entered on file, where MARC 21 allows no fill"
    (is (= (str "      " (apply str (repeat 34 "|"))) (f008 (out :unimarc (unimarc ["200" "1 " "a" "T"]))))))
  (testing "an unknown digit is u, never a digit; a country with no MARC code is not written"
    (let [xml (out :unimarc (unimarc ["100" "  " "a" "20040101f18..1910m  y0frey50      ba"] ["102" "  " "a" "SU"] ["200" "1 " "a" "T"]))]
      (is (= "040101q18uu1910|||" (subs (f008 xml) 0 18)))))
  (testing "a blank after a digit is an unknown digit, one before it none"
    (is (= ["19uu" "0950"] (for [d ["19  " " 950"]] (subs (f008 (out :unimarc (unimarc ["100" "  " "a" (str "20040101d" d "    m  y0frey50      ba")] ["200" "1 " "a" "T"]))) 7 11)))))
  (testing "several countries are the 008's first and a 044"
    (let [xml (out :unimarc (unimarc ["102" "  " "a" "FR" "a" "US"] ["200" "1 " "a" "T"]))]
      (is (= "fr " (subs (f008 xml) 15 18)))
      (is (= [["044" "  " ["a" "fr"] ["a" "xxu"]]] (fields-of xml "044"))))))

(deftest the-country-table-agrees-with-the-library-of-congress
  (testing "codes of the LoC's MARC Code List for Countries, chosen for how unlike ISO they are"
    (doseq [[iso marc] {"FR" "fr" "DE" "gw" "ES" "sp" "CH" "sz" "JP" "ja" "GB" "xxk" "US" "xxu" "CA" "xxc" "AU" "at" "AT" "au" "BR" "bl"
                        "CN" "cc" "RU" "ru" "PT" "po" "NL" "ne" "SE" "sw" "SG" "si" "SI" "xv" "SK" "xo" "GE" "gs" "BN" "bx" "SD" "sj"
                        "SS" "sd" "IR" "ir" "IE" "ie" "IS" "ic" "IL" "is" "CL" "cl" "KR" "ko" "KP" "kn" "TW" "ch" "ZA" "sa" "SA" "su" "MA" "mr"}]
      (is (= marc (str/trim (subs (f008 (out :unimarc (unimarc ["102" "  " "a" iso] ["200" "1 " "a" "T"]))) 15 18))) iso))))

(deftest languages-are-in-the-041-by-what-is-in-them
  (is (= [["041" "1 " ["a" "fre"] ["b" "eng"] ["h" "rus"] ["j" "ita"] ["k" "ger"]]]
         (fields-of (out :unimarc (unimarc ["101" "1 " "a" "fre" "b" "ger" "c" "rus" "d" "eng" "j" "ita"] ["200" "1 " "a" "T"])) "041")))
  (testing "a language MARC 21 has no subfield for is a declared loss"
    (let [src (unimarc ["101" "0 " "a" "fre" "a" "eng" "g" "lat"] ["200" "1 " "a" "T"])]
      (is (= [["041" "0 " ["a" "fre"] ["a" "eng"]]] (fields-of (out :unimarc src) "041")))
      (is (= :faithful (verdict :unimarc src))))))

;; --- the title ------------------------------------------------------------------------

(defn- title [& sfs] (fields-of (out :unimarc (unimarc (into ["200" "1 "] sfs))) "245" "246" "880"))

(deftest a-title-is-one-245
  (is (= [["245" "00" ["a" "Vie :"] ["b" "roman = Life /"] ["c" "Jean X ; trad. par Y"]]]
         (title "a" "Vie" "e" "roman" "d" "Life" "f" "Jean X" "g" "trad. par Y")))
  (testing "its parts have their subfields, its medium follows them"
    (is (= [["245" "00" ["a" "Histoire."] ["n" "Tome 2,"] ["p" "La suite"] ["h" "[Texte imprimé] :"] ["b" "essai"]]]
           (title "a" "Histoire" "b" "Texte imprimé" "h" "Tome 2" "i" "La suite" "e" "essai"))))
  (testing "a second title opens $b; after a responsibility, MARC 21 codes nothing apart"
    (is (= [["245" "00" ["a" "Hamlet ;"] ["b" "Othello /"] ["c" "Shakespeare. Phèdre / Racine"]]]
           (title "a" "Hamlet" "a" "Othello" "f" "Shakespeare" "c" "Phèdre" "f" "Racine"))))
  (testing "a mark the source gives is not doubled"
    (is (= [["245" "00" ["a" "La vie :"] ["b" "roman..."]]] (title "a" "La vie :" "e" "roman...")))))

(deftest the-nonfiling-characters-are-the-source-s-mark
  (is (= "04" (second (first (title "a" "The *Cambridge historical journal")))))
  (is (= "02" (second (first (title "a" "L'*été")))))
  (is (= "00" (second (first (title "a" "Le Corbusier")))) "an article or a name: none is skipped, and that is declared")
  (testing "in INTERMARC, whose title follows a $w"
    (is (= "04" (second (first (fields-of (out :intermarc (intermarc [] ["245" "1 " "w" "....b.eng." "a" "The *cat"])) "245")))))))

(deftest a-title-in-another-script-is-linked
  (let [src (unimarc ["200" "1 " "a" "Shūkan Asahi" "b" "Texte imprimé"] ["200" "1 " "a" "週刊朝日" "b" "Texte imprimé"])]
    (is (= [["245" "00" ["6" "880-01"] ["a" "Shūkan Asahi"] ["h" "[Texte imprimé]"]]
            ["880" "00" ["6" "245-01"] ["a" "週刊朝日"] ["h" "[Texte imprimé]"]]]
           (fields-of (out :unimarc src) "245" "880")))
    (is (= :faithful (verdict :unimarc src)))))

;; --- the other areas --------------------------------------------------------------------

(deftest each-area-has-its-field
  (let [src (unimarc ["200" "1 " "a" "T"] ["205" "  " "a" "2e éd." "f" "revue par X"] ["206" "  " "b" "1:50 000" "c" "Lambert" "d" "E 2°-E 3°"]
                     ["207" " 1" "a" "N° 1 (1990)-"] ["208" "  " "a" "Partition"] ["210" "0 " "a" "Paris" "b" "9 rue X" "c" "Seuil" "a" "Lyon" "c" "KLM" "d" "1984" "e" "Lille" "g" "Impr. Y" "h" "1985"]
                     ["214" " 2" "a" "Metz" "c" "Diffusion Z"] ["214" " 4" "d" "cop. 1983"] ["215" "  " "a" "271 p." "c" "ill." "d" "21 cm" "e" "1 carte" "e" "1 livret"]
                     ["225" "2 " "a" "Points" "e" "histoire" "x" "0768-0457" "v" "12"] ["230" "  " "a" "Données textuelles"])
        xml (out :unimarc src)]
    (is (= [["250" "  " ["a" "2e éd. /"] ["b" "revue par X"]]
            ["254" "  " ["a" "Partition"]]
            ["255" "  " ["a" "1:50 000 ;"] ["b" "Lambert"] ["c" "(E 2°-E 3°)"]]
            ["256" "  " ["a" "Données textuelles"]]
            ["260" "2 " ["a" "Paris (9 rue X) :"] ["b" "Seuil ;"] ["a" "Lyon :"] ["b" "KLM,"] ["c" "1984"] ["e" "(Lille :"] ["f" "Impr. Y,"] ["g" "1985)"]]
            ["264" " 2" ["a" "Metz :"] ["b" "Diffusion Z"]]
            ["264" " 4" ["c" "cop. 1983"]]
            ["300" "  " ["a" "271 p. :"] ["b" "ill. ;"] ["c" "21 cm +"] ["e" "1 carte + 1 livret"]]
            ["362" "1 " ["a" "N° 1 (1990)-"]]
            ["490" "0 " ["a" "Points : histoire,"] ["x" "0768-0457 ;"] ["v" "12"]]]
           (fields-of xml "250" "254" "255" "256" "260" "264" "300" "362" "490")))
    (is (= [] (inv/errors :marc21 xml)))
    (is (= :faithful (verdict :unimarc src)))))

(deftest a-publication-is-written-once
  (testing "its date, a canonical date too, is in its statement only"
    (let [xml (out :unimarc (unimarc ["200" "1 " "a" "T"] ["214" " 0" "a" "Paris" "c" "Seuil" "d" "1984"]))]
      (is (= [["264" " 1" ["a" "Paris :"] ["b" "Seuil,"] ["c" "1984"]]] (fields-of xml "260" "264")))
      (is (= 1 (count (re-seq #"T</subfield>" xml)))))))

(deftest a-number-is-in-the-field-of-its-kind
  (let [src (unimarc ["010" "  " "a" "2-02-012345-2"] ["011" "  " "a" "0768-0457"] ["013" "  " "a" "M-2306-7118-7"] ["071" "61" "a" "CD 12" "b" "Naxos"]
                     ["073" "  " "a" "9782020123456"] ["010" "  " "a" "ISBN2708004735"] ["010" "  " "a" "2-02-012345-6"] ["200" "1 " "a" "T"])]
    (is (= #{["020" "  " ["a" "2020123452"]] ["022" "  " ["a" "0768-0457"]] ["024" "2 " ["a" "M230671187"]] ["024" "3 " ["a" "9782020123456"]]
             ["028" "50" ["a" "CD 12"] ["b" "Naxos"]] ["020" "  " ["a" "2708004735"]] ["020" "  " ["z" "2-02-012345-6"]] ["024" "7 " ["a" "ark:/12148/cbd1"] ["2" "ark"]]}
           (set (fields-of (out :unimarc src) "020" "022" "024" "028" "035"))))
    (is (= :faithful (verdict :unimarc src)))))

(deftest a-term-s-source-is-a-code-of-the-library-of-congress
  (let [src (unimarc ["200" "1 " "a" "T"] ["606" "  " "a" "Chats" "2" "rameau"] ["607" "  " "a" "Lyon" "2" "AFNOR NF Z 44-081"] ["608" "  " "a" "Tract" "2" "frTAV"] ["608" "  " "a" "Affiche" "2" "maison"])
        xml (out :unimarc src)]
    (is (= [["650" " 7" ["a" "Chats"] ["2" "ram"]] ["651" " 7" ["a" "Lyon"] ["2" "cdcng"]] ["655" " 7" ["a" "Tract"] ["2" "frtav"]] ["655" " 4" ["a" "Affiche"]]]
           (fields-of xml "650" "651" "655")))
    (testing "one it has no code for is a declared loss"
      (is (some #(= "maison" (get-in % [:detail :loss/value]))
                (mapcat mex/export-losses (:records (convert/to-wemi :unimarc {} src)))))
      (is (= :faithful (verdict :unimarc src))))))

;; --- a MARC 21 source is written as it is ---------------------------------------------------

(def ^:private marc21-source
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">m1</controlfield><controlfield tag=\"008\">850101s1984    nyua     b    001 0 eng  </controlfield>"
       (str/replace (apply str (map field [["015" "  " "a" "GB84" "2" "bnb"] ["020" "  " "a" "0123456789"] ["041" "1 " "a" "engfre" "h" "ger"]
                                           ["245" "14" "a" "The title :" "b" "a subtitle /" "c" "by X."] ["250" "  " "a" "2nd ed."]
                                           ["260" "  " "a" "New York :" "b" "Norton," "c" "c1984."] ["300" "  " "a" "xi, 20 p. :" "b" "ill. ;" "c" "22 cm."]
                                           ["490" "1 " "a" "Series ;" "v" "v. 3"]]))
                    "mxc:" "")
       "</record>"))

(deftest a-marc21-source-s-description-comes-back
  (let [xml (out :marc21 marc21-source)]
    (is (= [["015" "  " ["a" "GB84"] ["2" "bnb"]] ["020" "  " ["a" "0123456789"]] ["041" "1 " ["a" "engfre"] ["h" "ger"]]
            ["245" "14" ["a" "The title :"] ["b" "a subtitle /"] ["c" "by X."]] ["250" "  " ["a" "2nd ed."]]
            ["260" "  " ["a" "New York :"] ["b" "Norton,"] ["c" "c1984."]] ["300" "  " ["a" "xi, 20 p. :"] ["b" "ill. ;"] ["c" "22 cm."]]
            ["490" "1 " ["a" "Series ;"] ["v" "v. 3"]]]
           (fields-of xml "015" "020" "041" "245" "250" "260" "300" "490")))
    (is (= "850101s1984    nyua     b    001 0 eng  " (f008 xml)))
    (is (= xml (out :marc21 xml)) "and again")
    (is (= :faithful (verdict :marc21 marc21-source)))))

;; --- sabotage ----------------------------------------------------------------------------------

(def ^:private whole
  (unimarc ["100" "  " "a" "19870901d1984    m  y0frey50      ba"] ["101" "1 " "a" "fre" "c" "eng"] ["102" "  " "a" "FR" "a" "BE"]
           ["010" "  " "a" "2020123456"] ["071" "01" "a" "CD 12" "b" "Naxos"]
           ["200" "1 " "a" "The *vie" "b" "Texte imprimé" "e" "roman" "f" "Jean X" "g" "trad. par Y"]
           ["205" "  " "a" "2e éd."] ["206" "  " "b" "1:50 000"] ["207" " 0" "a" "N° 1 (1990)"] ["208" "  " "a" "Partition"] ["230" "  " "a" "Données"]
           ["210" "  " "a" "Paris" "c" "Seuil" "a" "Lyon" "c" "Aléas" "d" "1984"] ["214" " 1" "a" "Metz" "c" "Atelier Z" "d" "1983"]
           ["215" "  " "a" "271 p." "c" "ill." "d" "21 cm" "e" "1 carte"] ["225" "2 " "a" "Points" "v" "12"]))

(defn- judged
  "Whether the audit flags `whole`'s export, once `f` has changed its document."
  [f]
  (let [record (first (:records (convert/to-wemi :unimarc {} whole)))
        xml    (mex/->marcxml record)]
    (is (or (= identity f) (not= xml (f xml))) "the sabotage changes the document")
    (with-redefs [convert/exporters (update-in convert/exporters [:marc21 :render] #(comp f %))]
      (not= :faithful (fidelity/verdict (fidelity/audit-record :marc21 record))))))

(defn- drop-field [tag] (fn [xml] (str/replace xml (re-pattern (str "(?m)^  <datafield tag=\"" tag "\".*$\n")) "")))
(defn- sub [a b] (fn [xml] (str/replace-first xml a b)))

(deftest a-loss-is-of-what-is-not-written
  (testing "no fact the MARC 21 record writes is declared dropped"
    (let [r (first (:records (convert/to-wemi :marc21 {}
                                              (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record><leader>00000nam a2200000 i 4500</leader>"
                                                   "<controlfield tag=\"001\">d1</controlfield>"
                                                   "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">A book</subfield></datafield>"
                                                   "<datafield tag=\"264\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Paris :</subfield>"
                                                   "<subfield code=\"b\">X,</subfield><subfield code=\"c\">1999</subfield></datafield></record></collection>"))))
          written (into #{} (for [[f e] (mex/export-ledger r) :when (seq (:at e))] f))
          losses  (filter #(= :value (dx/loss-aspect %)) (mex/export-losses r))]
      (is (contains? written [(:id r) :marc21/f264_b "X,"]))
      (is (= [] (for [l losses f (ledger/facts-of l) :when (written f)] f))))))

(deftest the-audit-finds-each-new-field-altered
  (is (not (judged identity)) "as written, nothing is wrong")
  (doseq [tag ["020" "028" "041" "044" "245" "250" "254" "255" "256" "260" "264" "300" "362" "490"]]
    (testing (str tag " dropped") (is (judged (drop-field tag))))
    (testing (str tag " moved to a note") (is (judged (sub (str "tag=\"" tag "\"") "tag=\"500\"")))))
  (testing "a value altered"
    (doseq [[a b] (partition 2 ["[Texte imprimé]" "[Texte]" "roman" "romans" "Jean X" "Jean Z" "2e éd." "3e éd." "1:50 000" "1:5 000" "N° 1" "N° 2" "Partition" "Parties"
                                "Données" "Données x" "Seuil" "Senil" "271 p." "272 p." "21 cm" "12 cm" "1 carte" "2 cartes" "Points" "Point" ">12<" ">13<" "CD 12" "CD 21"
                                "Naxos" "Nexos" "Atelier Z" "Atelier"])]
      (is (judged (sub a b)) a)))
  (testing "place and name swapped"
    (is (judged (sub "<subfield code=\"a\">Paris :</subfield><subfield code=\"b\">Seuil ;</subfield>"
                     "<subfield code=\"a\">Seuil :</subfield><subfield code=\"b\">Paris ;</subfield>"))))
  (testing "two publishers swapped between their places"
    (is (judged (comp (sub "@@" "Aléas") (sub "Aléas" "Seuil") (sub "Seuil" "@@")))))
  (testing "a subfield of another code"
    (doseq [[a b] (partition 2 ["\"b\">roman" "\"c\">roman" "\"c\">21 cm" "\"b\">21 cm" "\"v\">12" "\"x\">12" "\"h\">eng" "\"b\">eng"])]
      (is (judged (sub a b)) a)))
  (testing "an indicator"
    (doseq [[a b] (partition 2 ["tag=\"264\" ind1=\" \" ind2=\"0\"" "tag=\"264\" ind1=\" \" ind2=\"1\"" "tag=\"245\" ind1=\"0\" ind2=\"4\"" "tag=\"245\" ind1=\"0\" ind2=\"0\""
                                "tag=\"041\" ind1=\"1\"" "tag=\"041\" ind1=\"0\"" "tag=\"490\" ind1=\"0\"" "tag=\"490\" ind1=\"1\""
                                "tag=\"362\" ind1=\"0\"" "tag=\"362\" ind1=\"1\"" "tag=\"028\" ind1=\"0\"" "tag=\"028\" ind1=\"2\""])]
      (is (judged (sub a b)) a)))
  (testing "a code of the 008"
    (doseq [[a b] (partition 2 ["870901s" "870902s" "s1984    " "m1984    " "s1984" "s1985" "1984    " "19841985" "1984    fr " "1984    be " "fre||<" "eng||<"
                                "fr ||" "fr a|" "|fre" "0fre" "fre||<" "fre|d<"])]
      (is (judged (sub a b)) a)))
  (testing "something added"
    (is (judged (sub "Seuil ;" "Seuil et Cie ;")))
    (is (judged (sub "</record>" "  <datafield tag=\"300\" ind1=\" \" ind2=\" \"><subfield code=\"a\">1 disque</subfield></datafield>\n</record>")))))

;; --- types ----------------------------------------------------------------------------------------

(defn- type-of [leader-22 f009 & contents]
  (let [src (bnf "INTERMARC" (str "     c0 m 22        45" leader-22 " ") (when f009 [["009" f009]])
                 (concat (for [c contents] ["051" "  " "a" c "b" "s"]) [["245" "1 " "a" "Un titre"]]))]
    (second (coded/record-type (first (:records (convert/to-wemi :intermarc {} src)))))))

(deftest an-intermarc-type-is-read-as-the-bnf-converts-it
  (is (= {"a" "a" "h" "g" "i" "k" "o" "r" "p" "r" "r" "o" "s" "m" "t" "t"}
         (into {} (for [c ["a" "h" "i" "o" "p" "r" "s" "t"]] [c (type-of c nil)]))))
  (testing "a manuscript, by its 009"
    (is (= ["c" "d" "e" "f"] [(type-of "c" "ca ") (type-of "c" "cd ") (type-of "e" "e  ") (type-of "e" "ed ")])))
  (testing "a sound recording, by its content"
    (is (= ["j" "i" "i" "j"] [(type-of "g" nil "prm") (type-of "g" nil "spw") (type-of "g" nil "snd") (type-of "g" nil "spw" "prm")])))
  (testing "one that no evidence types"
    (is (= [nil nil nil] [(type-of "g" nil) (type-of "b" nil) (type-of "v" nil)]))))
