(ns palomar.bce-years-test
  "A year before the common era is no Linked Art bound (ADR 0156):
   museum-digital writes \"200 v. Chr.\" as `-0200`, historical numbering,
   where an `xsd:dateTime` of XSD 1.1 numbers astronomically (`-0200` is 201
   BCE) and one of XSD 1.0 historically. Its numbering is not established:
   it is declared lost, its display date kept. `-9999`, a placeholder for an
   open bound (\"Vor 1987\"), is no year either."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- record [display earliest latest]
  (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>D-1</lido:lidoRecID>"
       "<lido:descriptiveMetadata xml:lang=\"de\">"
       "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>Amphora</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Amphora</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:term>Herstellung</lido:term></lido:eventType>"
       "<lido:eventDate><lido:displayDate>" display "</lido:displayDate><lido:date>"
       "<lido:earliestDate>" earliest "</lido:earliestDate><lido:latestDate>" latest "</lido:latestDate>"
       "</lido:date></lido:eventDate></lido:event></lido:eventSet></lido:eventWrap>"
       "</lido:descriptiveMetadata></lido:lido>"))

(defn- span [xml]
  (some #(when (= "HumanMadeObject" (get % "type")) (get-in % ["produced_by" "timespan"]))
        (map json/read-str (remove str/blank? (str/split-lines (:output (convert/convert {:from :lido :to :linked-art :source xml})))))))

(defn- losses [xml]
  (:loss (convert/export-records :linked-art (:records (convert/to-wemi :lido {} xml)) {})))

(deftest a-year-before-the-era-is-no-bound
  (doseq [[display e l] [["200 v. Chr." "-0200-12-31" "-0200-01-01"]
                         ["560-540 v. Chr." "-0560-01-01" "-0540-12-31"]
                         ["6. Jahrhundert v. Chr." "-0600-01-01" "-0501-12-31"]
                         ["1 v. Chr." "0000" "0000"]]
          :let [xml (record display e l) s (span xml)]]
    (testing display
      (is (nil? (get s "begin_of_the_begin")))
      (is (nil? (get s "end_of_the_end")))
      (is (= [display] (map #(get % "content") (get s "identified_by"))) "its display date is kept")
      (is (= 2 (count (filter #(str/includes? (str (:message %)) "before the common era") (losses xml)))))
      (is (= :faithful (fid/verdict (fid/audit {:from :lido :to :linked-art :source xml})))))))

(deftest a-placeholder-for-an-open-bound-is-no-year
  (let [xml (record "Vor 1987" "-9999-12-31" "1987-01-01")
        s   (span xml)]
    (is (nil? (get s "begin_of_the_begin")))
    (is (= "1987-01-01T23:59:59Z" (get s "end_of_the_end")))
    (is (= :faithful (fid/verdict (fid/audit {:from :lido :to :linked-art :source xml}))))))

(deftest a-year-of-the-era-is-written-as-before
  (let [s (span (record "50-60 n. Chr." "0050" "0060"))]
    (is (= "0050-01-01T00:00:00Z" (get s "begin_of_the_begin")))
    (is (= "0060-12-31T23:59:59Z" (get s "end_of_the_end")))))
