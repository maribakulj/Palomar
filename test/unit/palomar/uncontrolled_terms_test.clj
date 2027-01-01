(ns palomar.uncontrolled-terms-test
  "Each term of an uncontrolled subject field is a subject of its own
   (ADR 0165): a MARC 21 653 `$a` and a UNIMARC 610 `$a` are repeatable, and
   each repetition is a distinct index term. Two terms of one field are
   never joined into one heading that neither the source nor any vocabulary
   states, in any target."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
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

(defn- unimarc [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str (for [[tag ind1 ind2 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private m21 (marcxml (field "653" " " " " "a" "Alpha" "a" "Beta")))
(def ^:private um (unimarc ["610" "0" " " "a" "Alpha" "a" "Beta"]))

(defn- out [from to src] (:output (convert/convert {:from from :to to :source src})))

(deftest each-term-is-a-subject
  (doseq [[label from src] [["MARC 21 653" :marc21 m21] ["UNIMARC 610" :unimarc um]]]
    (testing label
      (let [dc (out from :dc src)]
        (is (str/includes? dc ">Alpha</dc:subject>") dc)
        (is (str/includes? dc ">Beta</dc:subject>") dc)
        (is (not (str/includes? dc "Alpha Beta")) dc)
        (is (not (str/includes? dc "Alpha, Beta")) dc))
      (let [mods (out from :mods src)]
        (is (str/includes? mods "<topic>Alpha</topic>") mods)
        (is (str/includes? mods "<topic>Beta</topic>") mods))
      (testing "a statement about the text of type index term, and nothing it is about (ADR 0230)"
        (let [doc   (json/read-str (out from :linked-art src))
              terms (for [s (get doc "referred_to_by") :when (some #(= "Index Term" (get % "_label")) (get s "classified_as"))] (get s "content"))]
          (is (= ["Alpha" "Beta"] (sort terms)) (pr-str doc))
          (is (nil? (get doc "about")))))
      (let [marc (out from :marc21 src)]
        (is (not (re-find #"Alpha[ ,]+Beta" marc)) marc)
        (is (str/includes? marc ">Alpha<") marc)
        (is (str/includes? marc ">Beta<") marc)))))

(deftest every-target-is-faithful
  (doseq [[from src] [[:marc21 m21] [:unimarc um]]
          to [:dc :mods :marc21 :linked-art :ntriples]]
    (testing [from to]
      (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src})))))))
