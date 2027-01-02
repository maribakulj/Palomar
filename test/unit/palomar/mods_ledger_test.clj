(ns palomar.mods-ledger-test
  "ADR 0300: what an independent review of the MODS ledger found, each case
   a fault the audit did not see, or an honest document it flagged."
  (:require [clojure.string :as str]
            [clojure.test :refer [are deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.ledger :as ledger]
            [palomar.mxc :as mxc]
            [palomar.plugins.mods.export]))

(defn- df [tag ind & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" (first ind) "\" ind2=\"" (second ind) "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>"))

(defn- rec [from & fields]
  (-> (convert/to-wemi from {}
                       (str (case from
                              :marc21  "<record xmlns=\"http://www.loc.gov/MARC21/slim\">"
                              :intermarc "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"Intermarc\" type=\"Bibliographic\">"
                              :unimarc "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" type=\"Bibliographic\">")
                            (if (= :intermarc from) "<leader>     c0 m2200017   45   a  </leader>" "<leader>00000nam a2200000 i 4500</leader>") "<controlfield tag=\"001\">x1</controlfield>"
                            (apply str fields) "</record>"))
      :records first))

(defn- output [r] (:output (convert/export-records :mods [r] {})))
(defn- verdict [r] (fid/verdict (fid/audit-record :mods r)))

(defn- written-as
  "The verdict when the document of `r` passes through `f`."
  [r f]
  (with-redefs [convert/exporters (update-in (var-get #'convert/exporters) [:mods :render] #(comp f %))] (verdict r)))

(defn- broken
  "The verdict when the results of the exporter's private functions pass
   through the functions of `fs`, by name; its ledger follows."
  [r fs]
  (with-redefs-fn (into {} (for [[n f] fs :let [v (ns-resolve 'palomar.plugins.mods.export n) g @v]] [v (fn [& xs] (f (apply g xs)))]))
    #(verdict r)))

(defn- again
  "The elements `tag` written once more, as `f` changes them."
  [tag f]
  (fn [es] (concat es (map f (filter #(= tag (:tag %)) es)))))

(deftest an-honest-document-is-faithful
  (are [fields] (= :faithful (verdict (apply rec fields)))
    [:marc21 (df "020" "  " "a" "0877790019 (pbk.)")]
    [:marc21 (df "020" "  " "a" "0877790019 (v. 1)")]
    [:unimarc (df "010" "  " "a" "0877790019 (vol. 1)")]
    [:marc21 (df "500" "  " "a" "Note.\u00a0") (df "700" "1 " "a" "\u00a0Hugo") (df "650" " 0" "a" "Cats\u00a0")]
    [:marc21 (df "245" "00" "a" "...")]
    [:unimarc (df "200" "1 " "a" "Hetzel," "i" "Suite")]
    [:marc21 (df "653" "  " "a" "(BISAC Subject Heading)FIC027000")]
    [:marc21 (df "245" "00" "a" "Programming in C++")]))

(deftest an-identifier-is-of-the-kind-its-field-says
  (testing "the qualifier in the number's own subfield takes nothing from it"
    (is (str/includes? (output (rec :marc21 (df "020" "  " "a" "0877790019 (pbk.)"))) "<identifier type=\"isbn\">0877790019 (pbk.)</identifier>")))
  (testing "a number given by two fields is of the kind one of them says"
    (let [r (rec :marc21 (df "024" "  " "a" "K1") (df "028" "0 " "a" "K1"))]
      (is (str/includes? (output r) "<identifier type=\"issue number\">K1</identifier>"))
      (is (= :faithful (verdict r))))))

(deftest a-person-and-a-body-of-one-name-are-two-kinds
  (let [r (rec :marc21 (df "700" "1 " "a" "Chanel" "4" "ill") (df "710" "2 " "a" "Chanel" "4" "prt"))]
    (is (re-find #"<name type=\"personal\"><namePart>Chanel</namePart>.*ill<" (output r)))
    (is (re-find #"<name type=\"corporate\"><namePart>Chanel</namePart>.*prt<" (output r)))
    (is (= :faithful (verdict r)))
    (is (= :flagged (written-as r #(str/replace % "\"corporate\"" "\"personal\"")))))
  (is (= :flagged (written-as (rec :marc21 (df "711" "2 " "a" "Congress")) #(str/replace % "\"conference\"" "\"corporate\"")))))

(deftest a-loss-accounts-for-what-it-says
  (testing "a loss that names a note and says an address accounts for no note"
    (let [r    (rec :marc21 (df "500" "  " "a" "Note one") (df "856" "4 " "u" "no uri"))
          note (some #(when (= [:canon/note "Note one"] [(:predicate %) (:value %)]) (ledger/fact %)) (:assertions r))]
      (is (= :faithful (verdict r)))
      (is (= :flagged (broken r {'url-losses (constantly nil)})) "an address not written, and not said")
      (is (= :flagged (broken r {'note-elements (constantly nil) 'url-losses (partial map #(ledger/about % [note]))}))))))

(deftest each-place-is-judged-alone
  (testing "a fact rightly written once is not excused where it is wrongly written"
    (are [fields tag f] (= :flagged (broken (apply rec :marc21 fields) {'elements (again tag f)}))
      [(df "100" "1 " "a" "Hugo, V.")]  "name"            #(update % :content (partial take 1))
      [(df "520" "  " "a" "Abstract")]  "abstract"        #(assoc % :tag "note")
      [(df "540" "  " "a" "Free")]      "accessCondition" #(update % :attrs conj ["displayLabel" "digital reproduction"])
      [(df "245" "00" "a" "Title")]     "titleInfo"       identity)))

(deftest a-text-says-no-more-and-no-less
  (let [cpp (rec :marc21 (df "245" "00" "a" "Programming in C++"))
        the (rec :marc21 (df "020" "  " "a" "0877790019" "q" "pbk") (df "245" "04" "a" "The dog"))]
    (is (= :flagged (broken cpp {'part-text #(update % :text str/replace "C++" "C")})))
    (is (= :flagged (broken the {'identifier-elements (partial map (fn [e] (update e :attrs (partial mapv (fn [[k v fs]] [k (str v (when (= "displayLabel" k) " and a lie")) fs])))))})))
    (is (= :flagged (written-as the #(str/replace % "<nonSort>The </nonSort><title>" "<title>The "))))
    (is (= :flagged (written-as the #(str/replace % "</mods>" "Author: Shakespeare</mods>"))))
    (is (= :flagged (written-as the #(str/replace % "version=\"3.7\"" "version=\"3.7\" ID=\"z\""))))))

(deftest a-part-is-of-its-title
  (let [r (rec :unimarc (df "200" "1 " "a" "Title A" "e" "sub A" "d" "Title B" "e" "sub B"))]
    (is (= :faithful (verdict r)))
    (is (= :flagged (broken r {'elements (fn [[a b & more]] (list* (update a :content into (rest (:content b))) (update b :content (partial take 1)) more))})))))

(deftest what-a-name-says-of-its-agent-is-judged
  (let [r (rec :intermarc (df "245" "1 " "a" "Titre" "d" "Texte imprimé")
               (df "700" "  " "3" "11907966" "w" "0  b.....*" "a" "Hugo" "m" "Victor" "d" "1802-1885" "4" "3200" "4" "0570"))]
    (is (= :faithful (verdict r)))
    (are [from to] (let [o (output r)] (is (str/includes? o from)) (= :flagged (written-as r #(str/replace % from to))))
      "1802-1885"                       "1802-1886"
      "<namePart type=\"date\">"         "<namePart>"
      "(FrPBN)11907966"                 "(FrPBN)11907967"
      "authority=\"intermarc\""         "authority=\"unimarc\""
      "ark:/12148/cb11907966z"          "ark:/12148/cb11907966x"
      "<roleTerm type=\"text\">"         "<roleTerm type=\"text\" authority=\"marcrelator\">")))

(deftest what-the-dates-of-a-life-leave-open-is-judged
  (let [r (rec :unimarc (df "200" "1 " "a" "T") (df "700" " |" "a" "Matteis" "b" "Nicola" "f" "16..-17..?" "4" "070"))]
    (is (= :faithful (verdict r)))
    (are [to] (let [o (output r)] (is (str/includes? o "16..-17..?")) (= :flagged (written-as r #(str/replace % "16..-17..?" to))))
      "16..-17" "16..-17.." "16-17..?")))

(deftest what-is-said-in-words-is-judged
  (let [r (rec :intermarc (df "245" "1 " "a" "Titre" "d" "Texte imprimé") (df "723" "  " "3" "14042500" "w" "    b     " "a" "Webmusic")
               (df "700" "  " "3" "11914482" "w" ".0..b....." "a" "Mardrus" "m" "Joseph" "d" "1868-1949" "4" "4010"))]
    (is (= :faithful (verdict r)))
    (is (some #(= :intermarc/f723_w (get-in % [:detail :loss/source-field])) (:loss (convert/export-records :mods [r] {})))
        "the control subfield is in no word of the mark, and is declared")
    (are [from to] (let [o (output r)] (is (str/includes? o from)) (= :flagged (written-as r #(str/replace % from to))))
      "<note type=\"trade mark\">" "<note>"
      "Webmusic"                   "Webmusic France"
      "Ancien possesseur"          "Donateur"
      "type=\"ownership\""         "type=\"acquisition\""
      "(1868-1949)"                "(1868-1950)")))

(deftest a-title-is-of-its-type
  (let [r (rec :intermarc (df "245" "1 " "a" "Titre" "d" "Texte imprimé") (df "247" "  " "a" "Autre titre")
               (df "141" "  " "3" "1" "a" "Bible" "i" "N.T." "m" "français"))]
    (is (= :faithful (verdict r)))
    (are [from to] (let [o (output r)] (is (str/includes? o from)) (= :flagged (written-as r #(str/replace % from to))))
      "type=\"translated\"" "type=\"alternative\""
      "type=\"uniform\""     "type=\"uniformx\""
      "partName>"            "partNumber>")))

(deftest an-index-term-is-its-first-subfield
  (testing "what else its field has is declared, in every target"
    (let [r (rec :unimarc (df "200" "1 " "a" "T") (df "610" "0 " "a" "Chats" "b" "Chiens"))]
      (doseq [to [:mods :dc :marc21]]
        (is (some #(= :unimarc/f610_b (get-in % [:detail :loss/source-field])) (:loss (convert/export-records to [r] {}))) (name to))))))

;; --- a second review: what an element may not say, and what belongs together ------

(defn- moved
  "The verdict when the elements the exporter makes pass through `f`, as a
   vector; its ledger follows."
  [r f]
  (broken r {'elements (comp f vec)}))

(defn- nth-of [es tag n] (nth (keep-indexed (fn [i e] (when (= tag (:tag e)) i)) es) n))

(deftest an-attribute-nothing-states-is-seen
  (let [r (rec :marc21 (df "020" "  " "a" "9780877790013" "q" "hbk") (df "240" "10" "a" "Bible") (df "245" "00" "a" "T") (df "041" "1 " "a" "fre" "h" "eng")
               (df "264" " 1" "a" "Paris :" "b" "A," "c" "1999") (df "310" "  " "a" "Monthly") (df "490" "1 " "a" "Ser" "x" "1234-5679")
               (df "506" "  " "a" "Closed") (df "600" "10" "a" "Hugo" "t" "Hernani") (df "600" "10" "a" "Hugo") (df "650" " 0" "a" "Cats" "v" "Maps"))]
    (is (= :faithful (verdict r)))
    (are [from to] (let [o (output r)] (is (str/includes? o from)) (= :flagged (written-as r #(str/replace % from to))))
      "<titleInfo><title>T<"                            "<titleInfo type=\"translated\"><title>T<"
      "<titleInfo><title>T<"                            "<titleInfo valueURI=\"http://viaf.org/viaf/1\"><title>T<"
      "type=\"uniform\""                                "type=\"uniform\" otherType=\"Cover title\""
      "<relatedItem type=\"series\"><titleInfo>"        "<relatedItem type=\"series\"><titleInfo supplied=\"yes\">"
      "<identifier type=\"issn\">"                      "<identifier type=\"issn\" invalid=\"yes\">"
      "type=\"original\""                               "type=\"original\" otherType=\"intermediate translation\""
      "<relatedItem type=\"original\"><language>"       "<relatedItem type=\"original\"><language objectPart=\"summary\">"
      "<originInfo><frequency>"                         "<originInfo eventType=\"distribution\"><frequency>"
      "restriction on access\""                         "restriction on access\" displayLabel=\"digital reproduction\""
      "authority=\"lcsh\"><name type=\"personal\"><namePart>" "authority=\"lcsh\"><name type=\"personal\"><namePart type=\"date\">"
      "authority=\"lcsh\"><titleInfo><title>Hugo"       "authority=\"lcsh\"><titleInfo type=\"translated\"><title>Hugo"
      "<genre>Maps"                                     "<genre authority=\"rameau\">Maps"
      "www.loc.gov/mods/v3\" version"                   "www.loc.gov/mods/v4\" version"))
  (testing "a date of an imprint is no date of an unstated event"
    (is (= :flagged (written-as (rec :marc21 (df "260" "  " "a" "Paris :" "b" "A," "c" "1999")) #(str/replace % "dateIssued>" "dateOther>"))))))

(deftest what-belongs-together-is-in-one-element
  (let [two  (rec :marc21 (df "245" "00" "a" "T") (df "264" " 1" "a" "Paris :" "b" "A ;" "a" "Lyon :" "b" "B," "c" "1999"))
        host (rec :marc21 (df "245" "00" "a" "T :" "b" "sub") (df "773" "08" "t" "Host" "g" "p. 1"))
        part (fn [es tag n i] (get-in es [(nth-of es tag n) :content i]))
        cut  (fn [es tag n i] (update-in es [(nth-of es tag n) :content] #(into (subvec % 0 i) (subvec % (inc i)))))
        add  (fn [es tag n i x] (update-in es [(nth-of es tag n) :content] #(into (conj (subvec % 0 i) x) (subvec % i))))]
    (is (= [:faithful :faithful] [(verdict two) (verdict host)]))
    (testing "a publisher with the place of another"
      (is (= :flagged (moved two (fn [es] (-> es (add "originInfo" 0 2 (part es "originInfo" 1 1)) (cut "originInfo" 1 1)))))))
    (testing "the date that closes the field, in one of its two publishers' alone"
      (is (= :flagged (moved two #(cut % "originInfo" 0 2)))))
    (testing "an element written twice"
      (is (= :flagged (moved (rec :marc21 (df "245" "00" "a" "T") (df "260" "  " "c" "1999")) (fn [es] (conj es (es (nth-of es "originInfo" 0))))))))
    (testing "one thing said in two elements"
      (are [r tag] (= :flagged (moved r (fn [es] (conj (cut es tag 0 1) (assoc (es (nth-of es tag 0)) :content [(part es tag 0 1)])))))
        host "relatedItem"
        host "titleInfo"
        two  "originInfo"))))

(deftest the-qualifier-of-a-number-is-of-its-field
  (let [r     (rec :marc21 (df "020" "  " "a" "9780877790013" "q" "hbk") (df "020" "  " "z" "0877790018") (df "245" "00" "a" "T"))
        label (fn [e] (some #(when (= "displayLabel" (first %)) %) (:attrs e)))]
    (is (= :faithful (verdict r)))
    (is (= :flagged (moved r (fn [es] (let [[i j] [(nth-of es "identifier" 0) (nth-of es "identifier" 1)] l (label (es i))]
                                        (is l)
                                        (-> es (update-in [i :attrs] (partial filterv (complement #{l}))) (update-in [j :attrs] conj l)))))))))

(deftest the-note-of-a-copy-says-all-it-claims
  (let [r   (rec :intermarc (df "245" "1 " "a" "Titre" "d" "Texte imprimé")
                 (df "700" "  " "3" "11914482" "w" ".0..b....." "a" "Juin" "m" "Hubert" "d" "1926-1987" "4" "4010") (df "723" "  " "a" "Thomson TO7" "d" "1982-1984"))
        ;; the text and its ledger both changed
        say (fn [from to] (let [walk (fn walk [e] (if (:tag e) (update e :content (partial mapv walk)) (update e :text str/replace from to)))]
                            (is (str/includes? (output r) from))
                            (moved r (partial mapv walk))))]
    (is (= :faithful (verdict r)))
    (are [from to] (= :flagged (say from to))
      "Juin, Hubert" "Juin"
      "Juin, Hubert" "Hubert, Juin"
      " (1926-1987)" ""
      "(1926-1987)"  "(1987-1926)"
      "Thomson TO7"  "Thomson TO7 TO7"
      "1982-1984"    "1984-1982")
    (is (= :flagged (moved r (fn [es] (conj es (es (nth-of es "location" 0)))))) "a note written twice")))

(deftest the-dates-of-a-life-keep-their-direction
  (are [date wrong] (let [r (rec :unimarc (df "200" "1 " "a" "T") (df "700" " |" "a" "A" "f" date "4" "070"))]
                      (is (= :faithful (verdict r)))
                      (= :flagged (written-as r #(str/replace % (str ">" date "<") (str ">" wrong "<")))))
    "1868-"     "-1868"
    "1868-"     "1868"
    "?-1900"    "1900-"
    "....-1700" "1700")
  (testing "the full stop of an abbreviation is its own"
    (is (str/includes? (output (rec :unimarc (df "200" "1 " "a" "T") (df "700" " |" "a" "A" "f" "0044 av. J.-C." "4" "070"))) ">0044 av. J.-C.<"))))

(deftest a-value-two-fields-give-is-said-for-each
  (let [roe  (df "700" "1 " "a" "Roe" "d" "1900-1950" "4" "aut")
        lost (fn [r] (some #(= :marc21/f700_d (get-in % [:detail :loss/source-field])) (:loss (convert/export-records :mods [r] {}))))
        both (rec :marc21 (df "245" "00" "a" "T") roe (df "700" "1 " "a" "Doe" "d" "1900-1950" "4" "aut"))
        drop-date (fn [es] (update-in es [(nth-of es "name" 1) :content] (partial filterv #(not= "date" (get-in % [:attrs 0 1])))))]
    (is (= :faithful (verdict both)))
    (is (not (lost both)))
    (is (= :flagged (broken both {'elements   (comp drop-date vec)
                                  'still-lost (partial remove #(= :marc21/f700_d (get-in % [:detail :loss/source-field])))}))
        "the dates of one of two people, and no loss")
    (testing "one field's, not written, is declared though another's is"
      (let [r (rec :marc21 (df "245" "00" "a" "T") roe (df "700" "1 " "a" "Doe" "d" "1900-1950" "e" "former owner" "5" "DLC"))]
        (is (lost r))
        (is (= :faithful (verdict r)))))))

(deftest an-owner-who-is-an-author-is-both
  (let [r (rec :marc21 (df "100" "1 " "a" "Hugo" "4" "ill") (df "245" "00" "a" "T") (df "700" "1 " "a" "Hugo" "4" "fmo" "5" "DLC"))]
    (is (= :faithful (verdict r)))
    (is (= :flagged (moved r (partial filterv #(not= "name" (:tag %))))) "the loss of the one excuses no loss of the other")))

(deftest each-mark-has-its-own-edition
  (let [r (rec :unimarc (df "200" "1 " "a" "T") (df "676" "  " "a" "759" "v" "22" "a" "915" "v" "23"))]
    (is (str/includes? (output r) "edition=\"22\">759<"))
    (is (str/includes? (output r) "edition=\"23\">915<"))
    (is (= :faithful (verdict r)))
    (is (= :flagged (written-as r #(-> % (str/replace "\"22\"" "@@") (str/replace "\"23\"" "\"22\"") (str/replace "@@" "\"23\"")))))))

(deftest two-printers-are-told-apart
  (let [r (rec :unimarc (df "200" "1 " "a" "T") (df "210" "  " "a" "Paris" "c" "A" "d" "1978" "e" "Grosrouvre" "g" "impr. B" "e" "Lyon" "g" "impr. C"))]
    (is (= 2 (count (re-seq #"eventType=\"manufacture\"" (output r)))))
    (is (re-find #"Lyon</placeTerm></place><publisher>impr. C" (output r)))
    (is (= :faithful (verdict r)))))

(deftest a-barcode-given-as-a-publisher-s-number-too-is-one
  (let [r (rec :intermarc (df "245" "1 " "a" "T" "d" "Enregistrement sonore") (df "028" "  " "e" "Atlantic" "a" "075678598890" "c" "pochette") (df "038" "  " "a" "075678598890"))]
    (is (str/includes? (output r) "<identifier type=\"ean\" displayLabel=\"pochette\">075678598890<"))
    (is (= :faithful (verdict r)))
    (is (empty? (:misattributed (fid/audit-record :mods r))))))

(deftest a-review-is-labelled-one-and-no-other-abstract-is
  (let [review (rec :marc21 (df "245" "00" "a" "T") (df "520" "1 " "a" "A fine book"))
        plain  (rec :marc21 (df "245" "00" "a" "T") (df "520" "  " "a" "A book"))
        label  "<abstract displayLabel=\"Review\">"]
    (is (str/includes? (output review) label))
    (is (= [:faithful :faithful] [(verdict review) (verdict plain)]))
    (is (= :flagged (written-as review #(str/replace % label "<abstract>"))))
    (is (= :flagged (written-as plain #(str/replace % "<abstract>" label))))))

(deftest an-isbn-whose-check-digit-is-wrong-is-invalid
  (let [r (rec :marc21 (df "245" "00" "a" "T") (df "020" "  " "a" "9780877790014"))]
    (is (str/includes? (output r) "invalid=\"yes\">9780877790014<"))
    (is (= :faithful (verdict r)))
    (is (= :flagged (written-as r #(str/replace % " invalid=\"yes\"" ""))))))

(deftest an-element-two-fields-say-is-written-once-for-both
  (doseq [[named r element]
          [["two notes" (rec :unimarc (df "200" "1 " "a" "T") (df "300" "  " "a" "Une note") (df "300" "  " "a" "Une note")) #"<note>Une note</note>"]
           ["two editions" (rec :marc21 (df "245" "00" "a" "T") (df "250" "  " "a" "2e éd.") (df "250" "  " "a" "2e éd.")) #"<originInfo><edition>2e éd.</edition></originInfo>"]
           ["two classes of a scheme only the field says" (rec :intermarc (df "245" "1 " "a" "T") (df "680" "  " "a" "840") (df "680" "  " "a" "840")) #"<classification [^>]*>840</classification>"]
           ["two numbers" (rec :marc21 (df "245" "00" "a" "T") (df "020" "  " "a" "0877790019" "q" "pbk") (df "020" "  " "a" "0877790019" "q" "pbk")) #"<identifier type=\"isbn\"[^>]*>0877790019</identifier>"]
           ["two subjects" (rec :marc21 (df "245" "00" "a" "T") (df "650" " 0" "a" "Cats") (df "650" " 0" "a" "Cats")) #"<subject [^>]*><topic>Cats</topic></subject>"]
           ["two trade marks" (rec :intermarc (df "245" "1 " "a" "T") (df "723" "  " "a" "Alia vox") (df "723" "  " "a" "Alia vox")) #"<note type=\"trade mark\">Alia vox</note>"]]]
    (testing named
      (is (= 1 (count (re-seq element (output r)))))
      (is (= :faithful (verdict r)))
      (is (= :flagged (written-as r #(str/replace % element "$0$0"))) "said twice")
      (is (= :flagged (written-as r #(str/replace % element ""))) "not said")
      (is (= :flagged (broken r {'elements (partial remove (fn [e] (re-find element (#'palomar.plugins.mods.export/render e))))})) "nor by the exporter, whose ledger follows")
      (is (= :flagged (broken r {'elements (again (second (re-find #"^<(\w+)" (str element))) identity)})) "twice by the exporter"))))

(deftest a-field-that-says-it-twice-is-written-once
  (doseq [r [(rec :unimarc (df "101" "0 " "a" "fre" "a" "fre") (df "102" "  " "a" "FR" "a" "FR") (df "200" "1 " "a" "T" "f" "Hugo" "c" "T" "f" "Hugo"))
             (rec :unimarc (df "200" "1 " "a" "T") (df "210" "  " "a" "Paris" "c" "A" "a" "[Paris]" "c" "B" "d" "1998"))]]
    (is (= :faithful (verdict r)) (output r))
    (is (= :flagged (written-as r #(str/replace % #"<(titleInfo|originInfo)>.*?</\1>" "$0$0")))))
  (testing "two places are two publications"
    (let [r (rec :unimarc (df "200" "1 " "a" "T") (df "210" "  " "a" "Paris" "c" "A" "a" "Lyon" "c" "B"))]
      (is (= :faithful (verdict r)))
      (is (= :flagged (written-as r #(str/replace % #"</originInfo>\s*<originInfo[^>]*>" "")))))))

(deftest the-country-of-a-performance-is-said-by-its-name
  (let [r (mxc/record-of :intermarc "00842c0 m 22000272  45v " ["008" "850214s 1985                 itita"] ["245" "1 " "a" "Coriolan"] ["265" "  " "a" "Roma"])
        n "<note displayLabel=\"Country of publication or production\">Italie</note>"]
    (is (str/includes? (output r) n))
    (is (= :faithful (verdict r)))
    (are [to] (= :flagged (written-as r #(str/replace % n to)))
      (str/replace n "Italie" "it")
      (str/replace n "Italie" "IT")
      (str/replace n "Italie" "Irlande")
      (str/replace n "Country of publication or production" "Country")
      "<note>Italie</note>"
      (str n n)
      "")))

(deftest a-barcode-that-is-the-publisher-s-number-is-in-the-field-of-each
  (let [r   (mxc/record :intermarc ["245" "1 " "a" "Outside"] ["028" "  " "e" "Atlantic" "a" "075678598890" "c" "pochette"] ["038" "  " "a" "075678598890"])
        out (fn [f] (with-redefs [convert/exporters (update-in (var-get #'convert/exporters) [:marc21 :render] #(comp f %))] (fid/verdict (fid/audit-record :marc21 r))))
        doc (:output (convert/export-records :marc21 [r] {}))
        [ean own :as fs] (map #(re-find % doc) [#"(?s)<datafield tag=\"024\" ind1=\"3\".*?</datafield>" #"(?s)<datafield tag=\"028\".*?</datafield>"])]
    (is (every? #(str/includes? % "075678598890") fs))
    (is (str/includes? own "<subfield code=\"b\">Atlantic</subfield>"))
    (is (str/includes? (output r) "<identifier type=\"ean\" displayLabel=\"pochette\">075678598890</identifier>"))
    (is (= [:faithful :faithful] [(verdict r) (out identity)]))
    (is (= :flagged (out #(str/replace % own ""))))
    (is (= :flagged (out #(str/replace % ean (str ean ean)))))))

(deftest a-matrix-number-that-is-another-of-the-publisher-s-is-in-a-field-for-each
  (let [r (mxc/record :unimarc ["200" "1 " "a" "Disque"] ["071" "11" "a" "4953" "b" "Brunswick"] ["071" "01" "b" "Brunswick" "a" "4953" "c" "Pochette"])]
    (is (= ["1" "0"] (map second (re-seq #"tag=\"028\" ind1=\"(.)\"" (:output (convert/export-records :marc21 [r] {}))))))
    (is (= {} (mxc/faults r)))
    (testing "and in an identifier for each"
      (let [[matrix issue :as both] (for [t ["matrix number" "issue number"]] (str "<identifier type=\"" t "\" displayLabel=\"Pochette\">4953</identifier>"))]
        (is (every? #(str/includes? (output r) %) both))
        (are [from to] (= :flagged (written-as r #(str/replace % from to)))
          issue  ""
          matrix ""
          issue  (str issue issue)
          issue  (str/replace issue "issue number" "music plate"))))))
