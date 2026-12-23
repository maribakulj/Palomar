(ns palomar.plugins.dc.form-type-test
  "Dublin Core writes a form as `dc:type`, a subject as `dc:subject` (ADR
   0087): DCMI defines `dc:subject` as the topic of the resource, `dc:type` as
   its nature or genre. A form written as a subject would say what the resource
   is about."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private source
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cjm a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">f1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">The sound of the movies</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"0\"><subfield code=\"a\">Motion picture music</subfield></datafield>"
       "<datafield tag=\"655\" ind1=\" \" ind2=\"7\"><subfield code=\"a\">Excerpts.</subfield><subfield code=\"2\">lcgft</subfield></datafield>"
       "</record></collection>"))

(def ^:private dc (delay (:output (convert/convert {:from :marc21 :to :dc :source source}))))

(deftest a-form-is-a-dc-type
  (is (str/includes? @dc "<dc:type>Excerpts.</dc:type>") @dc)
  (is (not (str/includes? @dc "<dc:subject>Excerpts.</dc:subject>")))
  (is (str/includes? @dc "<dc:subject>Motion picture music</dc:subject>")))

(deftest the-form-is-reported-and-the-record-faithful
  (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to :dc :source source})))))

(deftest a-form-written-as-a-subject-is-flagged
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [:dc :render]
                                               (fn [render] (comp #(str/replace % #"<dc:type>([^<]*)</dc:type>" "<dc:subject>$1</dc:subject>") render)))]
      (is (= :flagged (fid/verdict (fid/audit {:from :marc21 :to :dc :source source})))))))
