(ns palomar.identifier-kind-test
  "A Linked Art identifier is classified by the kind its source states, else
   not at all (ADR 0152): an ISBN is an ISBN, not a record identifier, and a
   number of no stated kind is no kind of number."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]))

(def ^:private isbn "http://vocab.getty.edu/aat/300417443")
(def ^:private issn "http://vocab.getty.edu/aat/300417430")
(def ^:private record-id "http://vocab.getty.edu/aat/300435704")

(defn- kinds
  "identifier content -> the set of its classification ids, in the Linked
   Art output of `src` read as `from`."
  [from src]
  (let [doc (json/read-str (first (str/split-lines (:output (convert/convert {:from from :to :linked-art :source src :opts {:record-id :dc/k1}})))))]
    (into {} (for [i (get doc "identified_by") :when (= "Identifier" (get i "type"))]
               [(get i "content") (set (map #(get % "id") (get i "classified_as")))]))))

(defn- field [tag ind1 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc21
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader><controlfield tag=\"001\">k1</controlfield>"
       (field "010" " " "a" "  2001012345") (field "020" " " "a" "9780123456786")
       (field "022" "0" "a" "1234-5679") (field "024" "8" "a" "XYZ-1")
       (field "035" " " "a" "(OCoLC)12345")
       (field "245" "0" "a" "A title")
       "</record></collection>"))

(defn- mxc [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbk1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFk1</mxc:controlfield>"
       "<mxc:controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cbk1</mxc:controlfield>"
       (apply str (for [[tag & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private mods
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>A title</title></titleInfo>"
       "<identifier type=\"isbn\">9780123456786</identifier><identifier type=\"issn\">1234-5679</identifier>"
       "<identifier type=\"lccn\">2001012345</identifier><identifier>plain-1</identifier>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(def ^:private dc
  (str "<oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>A title</dc:title><dc:identifier>9780123456786</dc:identifier></oai_dc:dc>"))

(deftest marc21-identifiers-are-classified-by-their-field
  (let [k (kinds :marc21 marc21)]
    (is (= #{isbn} (k "9780123456786")))
    (is (= #{issn} (k "1234-5679")))
    (is (= #{record-id} (k "(OCoLC)12345")) "a system control number is a record's")
    (is (= #{} (k "2001012345")) "an LCCN: no AAT kind here")
    (is (= #{} (k "XYZ-1")) "a 024 of unspecified type")))

(deftest unimarc-identifiers-are-classified-by-their-field
  (let [k (kinds :unimarc (mxc "UNIMARC" ["010" "a" "9780123456786"] ["011" "a" "1234-5679"] ["200" "a" "Un titre"]))]
    (is (= #{isbn} (k "9780123456786")) "UNIMARC 010 is an ISBN, MARC 21 010 is not")
    (is (= #{issn} (k "1234-5679")))
    (is (every? #{#{record-id}} (map k (filter #(re-find #"FRBNF|ark:" %) (keys k)))))))

(deftest mods-identifiers-are-classified-by-their-type
  (let [k (kinds :mods mods)]
    (is (= #{isbn} (k "9780123456786")))
    (is (= #{issn} (k "1234-5679")))
    (is (= #{} (k "2001012345")))
    (is (= #{} (k "plain-1")))))

(deftest a-dc-identifier-states-no-kind
  (is (= #{} ((kinds :dc dc) "9780123456786"))))
