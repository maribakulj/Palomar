(ns palomar.date-nature-test
  "A date whose event the source does not state is no publication date
   (ADR 0128). A MARC21 264 of a blank or invalid second indicator, a
   Dublin Core `dc:date`, a UNIMARC 210 of an unpublished resource state a
   date of no stated event (`:unspecified`); `dcterms:created` and a MODS
   `dateCreated` the date of the content's creation (`:creation`). MODS
   writes such a date as a `dateOther` or a `dateCreated`, never a
   `dateIssued`; MARC21, which has no field for it, does not write it and
   reports it lost. A MODS `originInfo` that gives a date in a machine form
   beside its transcription states one date, not two; a range in machine
   form is one value; a date the institution qualifies as uncertain is not
   written as a firm one."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.qualified :as qualified]))

(defn- df [tag ind2 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 i 4500</leader><controlfield tag=\"001\">d1</controlfield>"
       (df "245" "0" "a" "A book")
       (apply str fields) "</record></collection>"))

(defn- mods [& origin-infos]
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>A book</title></titleInfo>"
       (apply str origin-infos)
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(defn- dc [& els]
  (str "<oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>A book</dc:title><dc:identifier>d1</dc:identifier>" (apply str els) "</oai_dc:dc>"))

(defn- rec [from src] (first (:records (convert/to-wemi from (if (= :dc from) {:record-id :dc/d1} {}) src))))

(defn- dates [r] (set (map (juxt :coord :value) (qualified/values r :canon/date :canon/role))))

(defn- out [to r] (convert/export-records to [r] {}))

(def ^:private blank-264 (marc (df "264" " " "a" "Paris :" "b" "X," "c" "1999")))

(deftest a-264-of-no-stated-event-dates-none
  (is (= #{[:unspecified "1999"]} (dates (rec :marc21 blank-264))))
  (is (= #{[:unspecified "1999"]} (dates (rec :marc21 (marc (df "264" "9" "c" "1999"))))) "an invalid indicator")
  (is (= #{[nil "2000"]} (dates (rec :marc21 (marc (df "264" "1" "c" "2000"))))) "a publication")
  (testing "MODS writes it as a date of no event"
    (let [o (:output (out :mods (rec :marc21 blank-264)))]
      (is (str/includes? o "<originInfo><place><placeTerm type=\"text\">Paris</placeTerm></place><dateOther>1999</dateOther></originInfo>") o)
      (is (not (str/includes? o "dateIssued")) o)))
  (testing "MARC21 writes the field back, of no stated event, and loses nothing of it"
    (let [{o :output loss :loss} (out :marc21 (rec :marc21 blank-264))]
      (is (str/includes? o "<datafield tag=\"264\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Paris :</subfield><subfield code=\"b\">X,</subfield><subfield code=\"c\">1999</subfield>") o)
      (is (not (str/includes? o "tag=\"260\"")) o)
      (is (not-any? #(contains? #{"Paris :" "X," "1999"} (get-in % [:detail :loss/value])) loss) (pr-str loss))))
  (testing "no target makes it a publication"
    (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
      (is (= :faithful (fid/verdict (fid/audit-record to (rec :marc21 blank-264) [] {:with-proposals? false}))) (name to)))))

(deftest a-dublin-core-date-is-of-no-stated-event
  (is (= #{[:unspecified "1999"]} (dates (rec :dc (dc "<dc:date>1999</dc:date>")))))
  (let [o (:output (out :mods (rec :dc (dc "<dc:date>1999</dc:date>"))))]
    (is (not (str/includes? o "dateIssued")) o))
  (is (not (str/includes? (:output (out :marc21 (rec :dc (dc "<dc:date>1999</dc:date>")))) ">1999<")))
  (is (str/includes? (:output (out :dc (rec :dc (dc "<dc:date>1999</dc:date>")))) "<dc:date>1999</dc:date>")))

(deftest a-creation-date-is-one
  (testing "a MODS dateCreated"
    (let [r (rec :mods (mods "<originInfo><dateCreated>1850</dateCreated></originInfo>"))]
      (is (= #{[:creation "1850"]} (dates r)))
      (is (str/includes? (:output (out :mods r)) "<originInfo><dateCreated>1850</dateCreated></originInfo>"))
      (is (= :faithful (fid/verdict (fid/audit-record :mods r [] {:with-proposals? false}))))
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r [] {:with-proposals? false}))))
      (testing "Dublin Core writes it a dc:date, and reports its event lost"
        (let [{o :output loss :loss} (out :dc r)]
          (is (str/includes? o "<dc:date>1850</dc:date>") o)
          (is (some #(= :qualifier (get-in % [:detail :loss/aspect])) loss) (pr-str loss)))))))

(deftest a-mods-date-is-of-its-origin-info-s-event
  (is (= #{[:production "2001"]}
         (dates (rec :mods (mods "<originInfo eventType=\"production\"><dateIssued>2001</dateIssued></originInfo>")))))
  (is (= #{[nil "2001"]}
         (dates (rec :mods (mods "<originInfo eventType=\"publication\"><dateIssued>2001</dateIssued></originInfo>"))))))

(deftest a-machine-form-is-no-second-date
  (testing "beside its transcription, the encoded date is its machine form"
    (is (= #{[nil "[1953]"]}
           (dates (rec :mods (mods "<originInfo><dateIssued>[1953]</dateIssued><dateIssued encoding=\"marc\">1953</dateIssued></originInfo>"))))))
  (testing "alone, it is the date; a range is one value"
    (is (= #{[nil "1953"]} (dates (rec :mods (mods "<originInfo><dateIssued encoding=\"marc\">1953</dateIssued></originInfo>")))))
    (is (= #{[nil "1950-1960"]}
           (dates (rec :mods (mods (str "<originInfo><dateIssued encoding=\"marc\" point=\"start\">1950</dateIssued>"
                                        "<dateIssued encoding=\"marc\" point=\"end\">1960</dateIssued></originInfo>"))))))
    (is (= #{[nil "1950-"]}
           (dates (rec :mods (mods (str "<originInfo><dateIssued encoding=\"marc\" point=\"start\">1950</dateIssued>"
                                        "<dateIssued encoding=\"marc\" point=\"end\">9999</dateIssued></originInfo>"))))))
    (is (= #{} (dates (rec :mods (mods "<originInfo><dateIssued encoding=\"marc\">9999</dateIssued></originInfo>")))) "9999 dates nothing"))
  (testing "a date the institution qualifies as uncertain, in machine form alone, is not read as a firm one"
    (let [res (convert/to-wemi :mods {} (mods "<originInfo><dateIssued encoding=\"marc\" qualifier=\"questionable\">1953</dateIssued></originInfo>"))]
      (is (= #{} (dates (first (:records res)))))
      (is (some #(= :mods/date-issued (get-in % [:detail :loss/source-field])) (:ingest res)) (pr-str (:ingest res))))))

(deftest an-unpublished-unimarc-resource-has-no-publication-date
  (let [src (fn [ind2] (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
                            "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbn2\" type=\"Bibliographic\">"
                            "<mxc:leader>     cam  22        450 </mxc:leader>"
                            "<mxc:controlfield tag=\"001\">FRBNFn2</mxc:controlfield>"
                            "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
                            "<mxc:datafield tag=\"210\" ind1=\" \" ind2=\"" ind2 "\"><mxc:subfield code=\"a\">Paris</mxc:subfield><mxc:subfield code=\"d\">1789</mxc:subfield></mxc:datafield>"
                            "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))]
    (is (= #{[nil "1789"]} (dates (rec :unimarc (src " ")))))
    (is (= #{[:unspecified "1789"]} (dates (rec :unimarc (src "1")))))
    (is (not (str/includes? (:output (out :mods (rec :unimarc (src "1")))) "dateIssued")))))
