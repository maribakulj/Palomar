(ns palomar.plugins.marc21.bnf-record-test
  "What a record of the BnF, UNIMARC or INTERMARC, says in MARC 21 of itself,
   of its names, its titles and its numbers (ADR 0245 to 0249), and that the
   audit sees each of them written wrong."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.fidelity.marc21-description :as md]
            [palomar.plugins.marc21.export :as mex]))

(defn- df [tag inds & kvs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- cf [tag v] (str "<mxc:controlfield tag=\"" tag "\">" v "</mxc:controlfield>"))

(def ^:private ark "http://catalogue.bnf.fr/ark:/12148/cb11111111x")

(defn- record [fmt leader id & fields]
  (-> (convert/to-wemi (keyword (str/lower-case fmt)) {}
                       (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\"><mxc:record format=\"" fmt "\" type=\"Bibliographic\" id=\"" id "\">"
                            "<mxc:leader>" leader "</mxc:leader>" (apply str fields) "</mxc:record></mxc:collection>"))
      :records first))

(defn- intermarc
  "An INTERMARC record of the BnF, a text or one of the 008 `f008`."
  [f008 & fields]
  (apply record "Intermarc" "00000c0 m 2200000   45a " "ark:/12148/cb11111111x"
         (cf "001" "FRBNF111111110000001") (cf "003" ark) (cf "008" f008) fields))

(def ^:private f008 "020213s 1900      fr frfre     b  001 ")

(defn- unimarc [id & fields] (apply record "Unimarc" "00000cam  2200000   450 " id fields))

(def ^:private title (df "200" "1 " "a" "Madame Bovary"))

(defn- xml [r] (mex/->marcxml r))

(defn- lines
  "The fields `tag` of MARCXML `x`, as `i1i2$a value$b value`."
  [x tag]
  (for [[_ inds body] (re-seq (re-pattern (str "<datafield tag=\"" tag "\" (ind1=\".\" ind2=\".\")>(.*?)</datafield>")) x)]
    (str (str/join (map second (re-seq #"\"(.)\"" inds)))
         (str/join (for [[_ c v] (re-seq #"<subfield code=\"(.)\">(.*?)</subfield>" body)] (str "$" c " " v))))))

(defn- control [x tag] (second (re-find (re-pattern (str "<controlfield tag=\"" tag "\">(.*?)</controlfield>")) x)))

(defn- audit [r] (fid/audit-record :marc21 r))

(defn- faithful? [r] (let [a (audit r)] (is (= :faithful (fid/verdict a)) (pr-str (select-keys a [:unaccounted :invented :misattributed])))))

(defn- flagged?
  "Whether the audit flags `r`'s export when `f` alters the document."
  [r f]
  (let [x (xml r)]
    (is (not= x (f x)) "the fault is in the document")
    (= :flagged (fid/verdict (with-redefs [convert/exporters (update-in convert/exporters [:marc21 :render] #(comp f %))] (audit r))))))

(defn- swap [a b] #(str/replace % a b))

(defn- losses [r] (map :message (mex/export-losses r)))

;; --- whose record ------------------------------------------------------------------

(def ^:private novel
  (delay (intermarc f008
                    (df "100" "  " "3" "11902966" "a" "Flaubert" "m" "Gustave" "d" "1821-1880" "4" "0070")
                    (df "245" "1 " "a" "Madame Bovary")
                    (df "600" "  " "3" "11907966" "a" "Hugo" "m" "Victor" "d" "1802-1885"))))

(deftest a-record-of-the-bnf-says-it-is-the-bnf-s
  (let [x (xml @novel)]
    (testing "its own number in 001, whose it is in 003, its ARK in an 024, and no 035"
      (is (= ["FRBNF111111110000001" "FrPBN"] [(control x "001") (control x "003")]))
      (is (= [(str "7 $a " ark "$2 ark")] (lines x "024")))
      (is (empty? (lines x "035"))))
    (testing "an authority number after the code of its organization"
      (is (= ["1 $a Flaubert, Gustave,$d 1821-1880$4 aut$0 (FrPBN)11902966"] (lines x "100")))
      (is (str/includes? (first (lines x "600")) "$0 (FrPBN)11907966")))
    (testing "the time of its latest transaction, which no field states, is not written"
      (is (nil? (control x "005"))))
    (faithful? @novel))
  (testing "the audit sees each written wrong"
    (doseq [[what f] {"another organization"        (swap ">FrPBN<" ">DLC<")
                      "a control number of nobody"  (swap #"<controlfield tag=\"003\">.*?</controlfield>" "")
                      "a number without its code"   (swap "(FrPBN)11902966" "11902966")
                      "a number of another code"    (swap "(FrPBN)11907966" "(DLC)11907966")
                      "an ARK said a URN"           (swap "<subfield code=\"2\">ark<" "<subfield code=\"2\">urn<")
                      "an ARK of no stated source"  (swap "<subfield code=\"2\">ark</subfield>" "")
                      "a time of conversion"        (swap "<controlfield tag=\"008\">" "<controlfield tag=\"005\">20261231120000.0</controlfield><controlfield tag=\"008\">")}]
      (is (flagged? @novel f) what))))

(deftest another-library-s-record-is-its-own
  (let [f100 (df "100" "  " "a" "19990101d1999    m  y0frey50      ba")
        of   (fn [& fs] (apply unimarc "u1" (cf "001" "u1") title f100 (df "700" " 1" "3" "0123" "a" "Hugo" "b" "Victor" "4" "070") fs))
        abes (of (cf "005" "20200102030405.000") (df "801" " 3" "a" "FR" "b" "Abes" "c" "20200102" "g" "AFNOR"))
        many (of (df "801" " 1" "a" "FR" "b" "X1") (df "801" " 2" "a" "FR" "b" "Y2"))]
    (testing "its issuing agency's code, as its 801 gives it; its 005"
      (let [x (xml abes)]
        (is (= ["u1" "Abes" "20200102030405.000"] (map (partial control x) ["001" "003" "005"])))
        (is (= ["  $b fre$e ncafnor$d Abes"] (lines x "040")))
        (is (str/includes? (first (lines x "100")) "$0 (Abes)0123"))
        (faithful? abes)))
    (testing "of several agencies none issued: nothing says whose, and the numbers are declared"
      (let [x (xml many)]
        (is (nil? (control x "003")))
        (is (= ["  $b fre$c X1$d Y2"] (lines x "040")))
        (is (not (str/includes? x "0123")))
        (is (some #(str/includes? % "no 003 says whose") (losses many)))
        (is (some #(str/includes? % "0123 of Hugo, Victor is the number of an authority record of no stated organization") (losses many)))
        (faithful? many)
        (is (flagged? many (swap "<controlfield tag=\"008\">" "<controlfield tag=\"003\">FrPBN</controlfield><controlfield tag=\"008\">")))))))

(deftest who-catalogued-the-record
  (let [own   (intermarc f008 (df "245" "1 " "a" "Un titre"))
        taken (intermarc f008 (df "017" "  " "o" "OCoLC" "a" "922332228" "k" "C3L" "l" "eng" "n" "rda") (df "245" "1 " "a" "Un titre"))]
    (is (= ["  $a FR-751131015$b fre"] (lines (xml own) "040")) "the BnF, in French: what its UNIMARC of such a record says")
    (is (= ["  $a C3L$b eng$e rda$d OCoLC"] (lines (xml taken) "040")) "an INTERMARC 017 names another agency")
    (faithful? own)
    (faithful? taken)
    (is (flagged? own (swap "FR-751131015" "DLC")))
    (is (flagged? taken (swap ">C3L<" ">OCoLC<")) "the agency it comes from is not the one that catalogued it")))

;; --- where filing starts -------------------------------------------------------------

(deftest a-title-says-where-its-filing-starts
  (let [ind2 (fn [t] (-> (intermarc f008 (df "245" "1 " "a" t)) xml (lines "245") first (subs 1 2)))]
    (testing "at the source's mark, unless what it skips is no word"
      (is (= "4" (ind2 "The *Cambridge journal")))
      (is (= "0" (ind2 "[*Neujahrsblatt"))))
    (testing "with no mark, 0; a title that may begin with an article is declared"
      (doseq [t ["Jean-Marie" "Sketch-map" "[Sans titre]" "Le rouge et le noir" "L'été"]] (is (= "0" (ind2 t)) t))
      (is (some #(str/includes? % "does not say whether filing skips it") (losses (intermarc f008 (df "245" "1 " "a" "Le rouge et le noir")))))
      (is (not-any? #(str/includes? % "filing") (losses (intermarc f008 (df "245" "1 " "a" "Jean-Marie"))))))
    (testing "the audit sees another digit, or none"
      (let [r (intermarc f008 (df "245" "1 " "a" "The *Cambridge journal"))]
        (faithful? r)
        (is (flagged? r (swap "ind2=\"4\"" "ind2=\"0\"")))
        (is (flagged? r (swap "ind2=\"4\"" "ind2=\" \"")))))))

;; --- the form of a name -----------------------------------------------------------------

(defn- heading
  "The 1XX or 7XX or 720 of an INTERMARC field."
  [tag & kvs]
  (let [r (intermarc f008 (df "245" "1 " "a" "Un titre") (apply df tag "  " "3" "123" (concat kvs ["4" "0070"])))]
    (faithful? r)
    (let [x (xml r)] (first (for [t ["100" "110" "111" "700" "710" "711" "720"] l (lines x t)] (str t " " l))))))

(deftest the-form-of-a-name-is-its-heading-s
  (testing "a person: forenames apart, a surname; none, entered as it stands; a family"
    (is (str/starts-with? (heading "100" "a" "Hugo" "m" "Victor") "100 1 $a Hugo, Victor"))
    (is (str/starts-with? (heading "100" "a" "Molière" "d" "1622-1673") "100 0 $a Molière,$d 1622-1673"))
    (is (str/starts-with? (heading "100" "a" "Louis" "h" "XIV" "e" "roi de France" "d" "1638-1715")
                          "100 0 $a Louis$b XIV,$c roi de France,$d 1638-1715"))
    (is (str/starts-with? (heading "100" "a" "Grimaldi" "e" "maison") "100 3 $a Grimaldi,$c maison")))
  (testing "a body: its own name, a jurisdiction's"
    (is (str/starts-with? (heading "110" "a" "The Beatles") "110 2 $a The Beatles"))
    (is (str/starts-with? (heading "110" "a" "France" "b" "Dépôt de la guerre") "110 1 $a France.$b Dépôt de la guerre"))
    (is (str/starts-with? (heading "110" "a" "Paris" "b" "Direction du logement") "110 1 $a Paris.$b Direction du logement"))
    (is (str/starts-with? (heading "110" "a" "Société de géographie" "b" "Bibliothèque") "110 2 $a Société de géographie.$b Bibliothèque")))
  (testing "a mint is no jurisdiction: its place is how it is called"
    (is (str/starts-with? (heading "110" "a" "Turin" "c" "Italie" "q" "atelier monétaire") "110 2 ")))
  (testing "a body whose heading does not say: uncontrolled, and declared"
    (doseq [kvs [["a" "Livourne" "c" "Italie"] ["a" "Lanoux, Claude"]]]
      (is (str/starts-with? (apply heading "110" kvs) "720 2 ") (pr-str kvs)))))

(deftest a-wrong-form-of-name-is-seen
  (let [r    (fn [& fs] (apply intermarc f008 (df "245" "1 " "a" "Un titre") fs))
        hugo (r (df "100" "  " "a" "Hugo" "m" "Victor" "d" "1802-1885" "4" "0070") (df "700" "  " "a" "Doré" "m" "Gustave" "d" "1832-1883" "4" "0440"))
        band (r (df "110" "  " "a" "The Beatles" "4" "0070"))
        town (r (df "110" "  " "a" "Livourne" "c" "Italie" "4" "0070"))]
    (is (flagged? hugo (swap "tag=\"100\" ind1=\"1\"" "tag=\"100\" ind1=\"0\"")))
    (is (flagged? band (swap "tag=\"110\" ind1=\"2\"" "tag=\"110\" ind1=\"1\"")) "the BnF's UNIMARC codes a group 1, which is no jurisdiction")
    (is (flagged? band (swap "tag=\"110\" ind1=\"2\"" "tag=\"720\" ind1=\"2\"")) "a controlled heading written as an uncontrolled name")
    (is (flagged? town (swap "tag=\"720\" ind1=\"2\"" "tag=\"710\" ind1=\"2\"")) "a form guessed")
    (testing "the dates of one person beside another's name"
      (is (flagged? hugo #(-> % (str/replace "1802-1885" "@") (str/replace "1832-1883" "1802-1885") (str/replace "@" "1832-1883")))))
    (testing "a title written as dates"
      (is (flagged? (r (df "100" "  " "a" "Louis" "h" "XIV" "e" "roi de France" "4" "0070")) (swap "<subfield code=\"c\">" "<subfield code=\"d\">"))))))

(deftest the-bnf-s-unimarc-indicator-of-a-body-is-no-form-of-name
  (let [f100 (df "100" "  " "a" "19990101d1999    m  y0frey50      ba")
        of   (fn [id & fs] (first (lines (xml (apply unimarc id (cf "001" "n1") title f100 (df "712" "11" "a" "The Beatles" "4" "340") fs)) "710")))]
    (is (str/starts-with? (of "ark:/12148/cb11111111x") "2 $a The Beatles"))
    (is (str/starts-with? (of "n1" (df "801" " 3" "a" "FR" "b" "Abes")) "1 $a The Beatles") "another library's is its own")))

(deftest a-subject-s-dates-are-in-their-subfield
  (let [r (intermarc f008 (df "245" "1 " "a" "Un titre")
                     (df "600" "  " "a" "Norodom Sihanouk" "d" "1922-2012" "e" "roi du Cambodge" "x" "Biographies"))]
    (is (= "04$a Norodom Sihanouk,$c roi du Cambodge,$d 1922-2012$x Biographies" (str/replace (first (lines (xml r) "600")) #"\$2.*|7\$a" #(if (str/starts-with? % "7") "4$a" ""))))
    (faithful? r)
    (is (flagged? r (swap "1922-2012" "1922-2013")))))

;; --- numbers and dates -------------------------------------------------------------------

(deftest a-standard-number-is-its-digits
  (let [r (intermarc f008 (df "020" "  " "a" "2-7186-0286-4") (df "020" "  " "a" "ISBN2708004735") (df "020" "  " "a" "2-7186-0286-5")
                     (df "038" "  " "a" "978233287708") (df "245" "1 " "a" "Un titre"))]
    (is (= ["  $a 2718602864" "  $a 2708004735" "  $z 2-7186-0286-5"] (lines (xml r) "020")) "no hyphen; an invalid one apart")
    (is (some #{"3 $z 978233287708"} (lines (xml r) "024")))
    (is (= 2 (count (filter #(str/includes? % "is no valid number") (losses r)))))
    (faithful? r)
    (is (flagged? r (swap ">2718602864<" ">2-7186-0286-4<")))
    (is (flagged? r (swap ">2718602864<" ">2718602865<")))
    (is (flagged? r (swap "<subfield code=\"z\">2-7186-0286-5" "<subfield code=\"a\">2718602865")))))

(deftest a-single-date-is-single
  (let [of   (fn [ty d1 d2] (intermarc (str "020213" ty " " d1 " " d2 " fr frfre     b  001 ") (df "245" "1 " "a" "Un titre")))
        code (fn [r] (subs (control (xml r) "008") 6 15))]
    (testing "a questionable date with no second is one probable date"
      (is (= "s1900    " (code (of "q" "1900" "    "))))
      (is (= "q19001905" (code (of "q" "1900" "1905")))))
    (testing "a single date has no second: the one its source codes is declared"
      (let [r (of "s" "1920" "1960")]
        (is (= "s1920    " (code r)))
        (is (some #(str/includes? % "\"1960\" is the second date of a resource its source types as of a single one") (losses r)))))
    (doseq [r [(of "q" "1900" "    ") (of "q" "1900" "1905") (of "s" "1920" "1960")]] (faithful? r))
    (is (flagged? (of "q" "1900" "    ") (swap "020213s" "020213q")))
    (is (flagged? (of "q" "1900" "1905") (swap "020213q" "020213s")))))

(deftest the-audit-reads-the-organization-by-itself
  (let [loc (fn [tag & kv] {:tag tag :ind1 " " :ind2 (or (:ind2 (apply hash-map kv)) " ") :subfields [["b" (:b (apply hash-map kv))]]})]
    (is (= "FrPBN" (md/organization :intermarc [] "x")))
    (is (= "FrPBN" (md/organization :unimarc [{:tag "003" :value ark}] "x")))
    (is (= "FrPBN" (md/organization :unimarc [(loc "801" :ind2 "3" :b "FR-751131015")] "x")))
    (is (= "Abes" (md/organization :unimarc [(loc "801" :ind2 "0" :b "X") (loc "801" :ind2 "3" :b "Abes")] "x")))
    (is (nil? (md/organization :unimarc [(loc "801" :ind2 "3" :b "Bibliothèques du Havre")] "x")))
    (is (nil? (md/organization :marc21 [] "x")))))
