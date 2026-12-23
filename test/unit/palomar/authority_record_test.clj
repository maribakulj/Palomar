(ns palomar.authority-record-test
  "A MARC authority record is not a bibliographic description (ADR 0088): an
   INTERMARC authority's 600 is a biographical note, its 605 an address, its
   100 the heading of the agent it describes. Read with the bibliographic
   meaning of its fields, a person's record became a resource created by that
   person and about its own note. Its floor is not projected; no bibliographic
   target writes it."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- mxc [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbA9\" type=\"Authority\">"
       "<mxc:leader>00531n1 ap22000272  45  </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFA9</mxc:controlfield>"
       (apply str (for [[tag & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private intermarc
  (mxc "INTERMARC"
       ["100" "a" "Martín Martín" "m" "Víctor"]
       ["600" "a" "Docteur en géographie"]
       ["605" "b" "510 Sycamore Street" "d" "Nazareth"]
       ["610" "a" "La semifeudalidad y el atraso de España / Víctor O. Martín Martín, 2007"]))

(def ^:private unimarc (mxc "UNIMARC" ["200" "a" "Martín Martín" "b" "Víctor"] ["300" "a" "Docteur en géographie"]))

(defn- record [from src] (first (:records (convert/to-wemi from {} src))))

(deftest its-fields-are-not-read-as-a-description-s
  (let [r (record :intermarc intermarc)]
    (is (= :marc-authority (convert/resource-type r)))
    (is (not-any? #(= :canon/subject (:predicate %)) (:assertions r)) "a note, an address, a source are no subjects")
    (is (not-any? #(= "lrmoo" (namespace (:predicate %))) (:assertions r)) "no edition is projected")
    (is (= :marc-authority (convert/resource-type (record :unimarc unimarc))))))

(deftest no-bibliographic-target-writes-it
  (doseq [to [:marc21 :mods :dc :linked-art :iiif :marc21-authority]
          [from src] [[:intermarc intermarc] [:unimarc unimarc]]]
    (testing (str (name from) " -> " (name to))
      (is (thrown? clojure.lang.ExceptionInfo (convert/convert {:from from :to to :source src}))))))

(deftest a-graph-target-states-no-edition-of-it
  (let [out (:output (convert/convert {:from :intermarc :to :ntriples :source intermarc}))]
    (is (not (str/includes? out "F3_Manifestation")) out)
    (is (not (str/includes? out "géographie"))))
  (is (= :faithful (fid/verdict (fid/audit {:from :intermarc :to :ntriples :source intermarc})))))
