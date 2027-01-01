(ns palomar.mods-ledger-test
  "ADR 0240: what an independent review of the MODS ledger found, each case
   a fault the audit did not see, or an honest document it flagged."
  (:require [clojure.string :as str]
            [clojure.test :refer [are deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.ledger :as ledger]
            [palomar.plugins.mods.export]))

(defn- df [tag ind & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" (first ind) "\" ind2=\"" (second ind) "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>"))

(defn- rec [from & fields]
  (-> (convert/to-wemi from {}
                       (str (case from
                              :marc21  "<record xmlns=\"http://www.loc.gov/MARC21/slim\">"
                              :unimarc "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" type=\"Bibliographic\">")
                            "<leader>00000nam a2200000 i 4500</leader><controlfield tag=\"001\">x1</controlfield>"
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
