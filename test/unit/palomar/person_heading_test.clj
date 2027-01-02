(ns palomar.person-heading-test
  "A person is named by the whole heading its source gives: its name, its
   numeration and its titles, never its entry element alone (ADR 0147).
   `Louis $b XIV, $c King of France` is not `Louis`; `Le Blond, Jean $d II`
   is not his father. MARC 21 writes the numeration in `$b` and the titles
   in `$c`, and the audit no longer takes an entry element for the name."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- mxc [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       (if (= "UNIMARC" fmt) "<mxc:leader>     cam  22        450 </mxc:leader>" "<mxc:leader>00527c0 m 2200027 a 45a </mxc:leader>")
       "<mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       (if (= "UNIMARC" fmt)
         "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
         "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>")
       (apply str (for [[tag ind1 ind2 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private sources
  "The same three people in each format, with the name each must keep."
  {:marc21    [(marcxml (field "100" "0" " " "a" "Louis" "b" "XIV," "c" "King of France," "d" "1638-1715.")
                        (field "700" "0" " " "a" "John" "b" "XXIII," "c" "Pope," "d" "1881-1963.")
                        (field "700" "1" " " "a" "Caretaker" "c" "(Musician)"))
               ["Louis XIV, King of France" "John XXIII, Pope" "Caretaker (Musician)"]]
   :intermarc [(mxc "INTERMARC" ["100" " " " " "a" "Louis" "h" "XIV" "d" "1638-1715" "e" "roi de France" "4" "0070"]
                    ["700" " " " " "a" "Le Blond" "m" "Jean" "h" "II" "d" "1635?-1709" "4" "0410"]
                    ["700" " " " " "a" "Serre" "m" "Antoine" "e" "abbé" "4" "0070"])
               ["Louis XIV, roi de France" "Le Blond, Jean II" "Serre, Antoine, abbé"]]
   :unimarc   [(mxc "UNIMARC" ["700" " " "0" "a" "Louis" "d" "XIV" "f" "1638-1715" "c" "roi de France" "4" "070"]
                    ["702" " " "1" "a" "Le Blond" "b" "Jean" "d" "II" "f" "1635?-1709" "4" "610"]
                    ["702" " " "1" "a" "Sicard" "b" "Jean" "c" "compositeur" "4" "230"])
               ["Louis XIV, roi de France" "Le Blond, Jean II" "Sicard, Jean, compositeur"]]})

(defn- agents [from]
  (let [as (:assertions (first (:records (convert/to-wemi from {} (first (sources from))))))]
    (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (str/replace (:value %) #"[,.;: ]+$" "")) as))))

(deftest a-person-is-named-by-the-whole-heading
  (doseq [from [:marc21 :intermarc :unimarc]]
    (is (= (set (second (sources from))) (agents from)) (name from))))

(deftest every-target-writes-the-whole-name
  (testing "every agent, in the record targets"
    (doseq [from [:marc21 :intermarc :unimarc] to [:dc :mods]]
      (let [out (:output (convert/convert {:from from :to to :source (first (sources from))}))]
        (doseq [nm (second (sources from))]
          (is (str/includes? out nm) [from to nm])))))
  (testing "the author, as the actor of the creation in the graph targets"
    (doseq [from [:marc21 :intermarc :unimarc] to [:linked-art :ntriples]]
      (let [out (:output (convert/convert {:from from :to to :source (first (sources from))}))]
        (is (str/includes? out (first (second (sources from)))) [from to])
        (is (not (re-find #"\"Louis[\",]" out)) [from to])))))

(deftest marc21-writes-numeration-and-titles-in-their-subfields
  (testing "from MARC 21, as the source subfields them"
    (let [out (:output (convert/convert {:from :marc21 :to :marc21 :source (first (sources :marc21))}))]
      (is (str/includes? out "<datafield tag=\"100\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">Louis</subfield><subfield code=\"b\">XIV,</subfield><subfield code=\"c\">King of France,</subfield></datafield>") out)))
  (testing "from INTERMARC, numeration in $b and the qualifier in $c"
    (let [out (:output (convert/convert {:from :intermarc :to :marc21 :source (first (sources :intermarc))}))]
      (is (str/includes? out "ind1=\"0\" ind2=\" \"><subfield code=\"a\">Louis</subfield><subfield code=\"b\">XIV,</subfield><subfield code=\"c\">roi de France,</subfield><subfield code=\"d\">") out)
      (testing "a numeration, written only in a forename heading, entered under a forename (ADR 0159)"
        (is (re-find #"tag=\"[17]00\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">Louis</subfield>" out)))
      (testing "a surname and its forenames: entered under the surname, the numeral an addition"
        (is (re-find #"tag=\"[17]00\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Le Blond, Jean</subfield><subfield code=\"c\">II,</subfield><subfield code=\"d\">" out) out)))))

(defn- audited
  "The verdict of the audit of `src` (MARC 21) to Dublin Core, its output
   passed through `f`."
  [src f]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [:dc :render] (fn [render] (comp f render)))]
      (fid/verdict (fid/audit {:from :marc21 :to :dc :source src})))))

(deftest an-entry-element-alone-is-flagged
  (let [src (first (sources :marc21))]
    (is (= :faithful (audited src identity)))
    (is (= :flagged (audited src #(str/replace % "Louis XIV, King of France" "Louis"))))))

(deftest titles-repeated-are-joined-a-name-repeated-names-no-one
  (let [names (fn [from src] (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %))
                                        (:assertions (first (:records (convert/to-wemi from {} src)))))))]
    (testing "MARC 21 `$c` repeats: each is a title of the one person"
      (is (contains? (names :marc21 (marcxml (field "100" "0" " " "a" "Thomas," "c" "Aquinas," "c" "Saint,")))
                     "Thomas, Aquinas, Saint,")))
    (testing "a repeated `$a` does not say which is the name"
      (is (empty? (names :marc21 (marcxml (field "100" "1" " " "a" "Martin," "a" "Buschjan," "c" "Dr."))))))
    (testing "a numeral after a surname, which MARC 21 writes in `$c`, reads as its own subfield does elsewhere"
      (is (contains? (names :marc21 (marcxml (field "700" "1" " " "a" "Le Blond, Jean" "c" "II"))) "Le Blond, Jean II"))
      (is (contains? (names :marc21 (marcxml (field "700" "1" " " "a" "Wainwright, Loudon," "c" "III,"))) "Wainwright, Loudon, III,"))
      (is (contains? (names :marc21 (marcxml (field "700" "1" " " "a" "Martin, Jean" "c" "Dr."))) "Martin, Jean, Dr."))
      (doseq [from [:intermarc :unimarc]
              :let [out (:output (convert/convert {:from from :to :marc21 :source (first (sources from))}))]]
        ;; before the comma that stands before its dates
        (is (contains? (names :marc21 out) "Le Blond, Jean II,") (name from))))
    (testing "an initial is no numeral"
      (doseq [i ["I." "V." "X."]]
        (is (contains? (names :unimarc (mxc "UNIMARC" ["702" " " "1" "a" "Linck" "b" i "4" "700"])) (str "Linck, " i)))
        (is (contains? (names :intermarc (mxc "INTERMARC" ["700" " " " " "a" "Linck" "m" i "4" "0070"])) (str "Linck, " i)))))
    (testing "a part's own spaces are no part of the name"
      (is (contains? (names :unimarc (mxc "UNIMARC" ["702" " " "1" "a" "Cuinet" "b" "J.-N. " "c" "copiste" "4" "700"]))
                     "Cuinet, J.-N., copiste")))))
