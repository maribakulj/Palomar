(ns palomar.marc21-name-form-test
  "The first indicator of a MARC 21 name says its form: entered under a
   forename (0), a surname (1), a family name (3). A source states it, or its
   heading establishes it (ADR 0159, 0248): the forenames apart from the entry
   element (UNIMARC `$b`, INTERMARC `$m`) are a surname's; of a name without
   them, MARC 21 writes 0. A body's name of no established form is a 720 of its
   kind, and declared: a blank 100 or 700 is no MARC 21."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- unimarc [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader><mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str fields)
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- df [tag & kvs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"|\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(def ^:private src
  (unimarc (df "700" "a" "Flaubert" "b" "Gustave" "f" "1821-1880" "4" "070")
           (df "702" "a" "Molière" "4" "340")
           (df "702" "a" "Louis" "d" "XIV" "c" "roi de France" "4" "340")))

(defn- out [] (:output (convert/convert {:from :unimarc :to :marc21 :source src})))

(deftest the-form-is-what-the-structure-establishes
  (let [m (out)]
    (testing "the forenames apart: entered under the surname"
      (is (re-find #"tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Flaubert, Gustave,</subfield><subfield code=\"d\">1821-1880<" m) m))
    (testing "a numeration: entered under the forename"
      (is (re-find #"tag=\"700\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">Louis</subfield><subfield code=\"b\">XIV,<" m) m))
    (testing "one name, not known for a surname: 0"
      (is (re-find #"tag=\"700\" ind1=\"0\" ind2=\" \"><subfield code=\"a\">Molière<" m) m))
    (testing "no 1XX or 7XX is written of a blank first indicator"
      (is (not (re-find #"tag=\"[17][01]0\" ind1=\" \"" m))))))

(deftest the-uncontrolled-name-is-declared
  (let [src    (unimarc (df "712" "a" "Paris" "b" "Direction du logement" "4" "340"))
        {:keys [records]} (convert/to-wemi :unimarc {} src)
        losses (:loss (convert/export-records :marc21 records))]
    (is (some #(str/includes? (str (:message %)) "Paris. Direction du logement is written as a 720") losses))
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to :marc21 :source src}))))))

(deftest one-name-in-two-720s-is-each-of-its-occurrences
  ;; a creator (710) and a publisher (712) of one name, neither of a stated
  ;; form: two 720s, which the re-import reads as one occurrence of that name
  ;; with both relators; the creator's own relator read back shows it is
  ;; written, and its role is a declared loss
  (let [two (unimarc (df "710" "a" "Lanoux, Claude" "4" "350") (df "712" "a" "Lanoux, Claude" "4" "650"))]
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to :marc21 :source two}))))
    (testing "the creator's 720 dropped is still seen, though the publisher's remains"
      (let [real   @#'convert/exporters
            broken (update real :marc21 assoc :render
                           (fn [r] (str/replace ((get-in real [:marc21 :render]) r)
                                                #"<datafield tag=\"720\"[^\n]*<subfield code=\"4\">egr</subfield></datafield>" "")))
            a      (with-redefs-fn {#'convert/exporters broken} #(fid/audit {:from :unimarc :to :marc21 :source two}))]
        (is (= :flagged (fid/verdict a)))
        (is (some #(= :creator (:role %)) (get-in a [:roles :unaccounted])) (pr-str (:roles a)))))))

(deftest the-bnf-fixtures-write-no-blank-name-indicator
  (doseq [[from path] [[:unimarc "test/fixtures/documentary/unimarc/sru/bnf-sru-flaubert-unimarc.xml"]
                       [:intermarc "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"]]]
    (testing from
      (let [src (slurp path) m (:output (convert/convert {:from from :to :marc21 :source src}))]
        (is (not (re-find #"tag=\"[17][01][01]\" ind1=\" \"" m)))
        (is (= :faithful (fid/verdict (fid/audit {:from from :to :marc21 :source src}))))))))

(deftest an-authority-heading-is-declared-blank
  (let [eac (slurp "test/fixtures/documentary/eac-cpf/example_eac_cpf.xml")
        p   (str/replace eac "value=\"corporateBody\"" "value=\"person\"")
        {:keys [records]} (convert/to-wemi :eac-cpf {} p)
        {:keys [loss]} (convert/export-records :marc21-authority records)]
    (is (some #(str/includes? (str (:message %)) "does not state the form of the name") loss))))
