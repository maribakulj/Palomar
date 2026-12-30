(ns palomar.role-loss-audit-test
  "A loss of a value's role accounts for the value written with less, never
   with more, and only where the value is still written as itself (ADR 0142):
   a contributor written as a creator, a name dropped that is still the
   publisher's, a subdivision written as a heading of its own are flagged."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc [& fields]
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 a 4500</leader><controlfield tag=\"001\">r1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Titre</subfield></datafield>"
       (apply str (for [[tag & sfs] fields]
                    ;; a 720 as the DNB writes it: of blank first
                    ;; indicator, stating no kind (ADR 0106, 0159)
                    (str "<datafield tag=\"" tag "\" ind1=\"" (if (= "720" tag) " " "1") "\" ind2=\"0\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
                         "</datafield>")))
       "</record>"))

(defn- verdict [xml to mutate]
  (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} xml)
        real @#'convert/exporters]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [r] (comp mutate r)))]
      (fid/verdict (fid/audit-record to (first records) ingest)))))

(def ^:private performed
  "A recording a band, Dezember, performed and arranged and published: the
   DNB's way of saying so. MODS writes its name once, with no role, and says
   that the contributor's role is not carried."
  (marc ["245" "a" "Titre" "c" "Pattara Choomthong ; Dezember"]
        ["264" "a" "München" "b" "Dezember" "c" "2004"]
        ["720" "a" "Dezember" "e" "Ausführender" "4" "prf"]
        ["720" "a" "Dezember" "e" "Arrangeur" "4" "arr"]
        ["720" "a" "Dezember" "e" "Ausführender" "4" "prf"]
        ["720" "a" "Pattara Choomthong" "e" "Komponist" "4" "cmp"]
        ["720" "a" "Pattara Choomthong" "e" "Sonstige" "4" "oth"]))

(def ^:private band "<name><namePart>Dezember</namePart></name>")

(deftest a-role-lost-is-no-role-gained
  (is (= :faithful (verdict performed :mods identity)))
  (testing "the contributor written as a creator: the loss of its role does not account for it"
    (is (= :flagged (verdict performed :mods #(str/replace % band (str "<name><namePart>Dezember</namePart><role><roleTerm type=\"text\""
                                                                       " authority=\"marcrelator\">creator</roleTerm></role></name>")))))))

(deftest a-name-dropped-is-not-written-by-another-of-its-occurrences
  (testing "the band's name dropped: the publisher's name is not it"
    (is (= :flagged (verdict performed :mods #(str/replace % band "")))))
  (testing "the DNB's record of it, as harvested"
    (let [dnb (slurp "test/fixtures/campaign/dnb-1423985958.xml")]
      (is (= :faithful (verdict dnb :mods identity)))
      (is (= :flagged (verdict dnb :mods #(str/replace-first % #"(?s)<name>.*?</name>" "")))))))

(deftest a-subdivision-is-no-heading
  (let [xml (marc ["110" "a" "Switzerland."] ["650" "a" "Civil law" "z" "Switzerland."])]
    (is (= :faithful (verdict xml :dc identity)))
    (testing "the creator also written as a subject, the subject's place subdivision aside"
      (is (= :flagged (verdict xml :dc #(str/replace % "</metadata>" "<dc:subject>Switzerland.</dc:subject></metadata>")))))))

(deftest a-value-stated-twice-in-its-field-and-written-twice
  (let [xml (-> (marc ["650" "a" "Religionspädagogik" "2" "gnd"] ["653" "a" "Religionspädagogik"])
                (str/replace "<datafield tag=\"650\" ind1=\"1\" ind2=\"0\">" "<datafield tag=\"650\" ind1=\" \" ind2=\"7\">")
                (str/replace "<datafield tag=\"653\" ind1=\"1\" ind2=\"0\">" "<datafield tag=\"653\" ind1=\" \" ind2=\" \">"))
        drop-one #(str/replace-first % #"(?s)<(dc:subject|subject)>(?:(?!</\1>).)*Religionspädagogik.*?</\1>" "")]
    (testing "a heading and a keyword of one string: each is written, the heading's kind lost"
      (is (= :faithful (verdict xml :dc identity)))
      (is (= :faithful (verdict xml :mods identity))))
    (testing "one of the two dropped: the other does not write it"
      (is (= :flagged (verdict xml :dc drop-one)))
      (is (= :flagged (verdict xml :mods drop-one)))))
  (testing "the DNB's record 134440457X, as harvested"
    (let [dnb (slurp "test/fixtures/campaign/dnb-134440457X.xml")]
      (is (= :faithful (verdict dnb :dc identity)))
      (is (= :faithful (verdict dnb :mods identity))))))
