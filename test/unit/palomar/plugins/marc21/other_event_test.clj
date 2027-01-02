(ns palomar.plugins.marc21.other-event-test
  "A MARC 21 value of another event, another resource or another work is not
   the record's (ADR 0086), as the LoC's MARC to MODS stylesheet reads it: a
   264 `$c` of second indicator 4 (a copyright notice) is no date of the
   resource, while one of a production, distribution or manufacture is; an 856 of second
   indicator 2 links a related resource, not the record's own digital
   object; a 700 or 710 with a `$t` whose second indicator is not 2 names
   the author of a related work, not an agent of the record. Each is reported."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private source
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">e1</controlfield>"
       (field "100" "1" " " "a" "Bloxham, Donald.")
       (field "245" "1" "0" "a" "Why history?")
       (field "264" " " "1" "a" "Oxford :" "b" "OUP," "c" "2022.")
       (field "264" " " "4" "c" "©2021")
       (field "264" " " "3" "c" "2023")
       (field "700" "1" " " "a" "Hughes, Sally.")
       (field "700" "1" "2" "a" "Dawes, Kwame," "t" "Works.")
       (field "700" "1" " " "a" "Mullins, E. L. C." "t" "Texts and calendars.")
       (field "710" "2" " " "a" "Perak." "t" "Council minutes.")
       (field "856" "4" "1" "u" "http://example.org/digitised")
       (field "856" "4" "2" "3" "Publisher description" "u" "http://example.org/description")
       "</record></collection>"))

(defn- canon [p]
  (set (keep #(when (and (= p (:predicate %)) (string? (:value %))) (:value %))
             (:assertions (first (:records (convert/to-wemi :marc21 {} source)))))))

(deftest a-copyright-notice-is-no-date
  (is (= #{"2022." "2023"} (canon :canon/date))))

(deftest a-related-resource-is-not-the-record-s-object
  (is (= #{"http://example.org/digitised"} (canon :canon/digital-object))))

(deftest the-author-of-a-related-work-is-no-agent-of-the-record
  (is (= #{"Bloxham, Donald." "Hughes, Sally." "Dawes, Kwame," "OUP,"} (canon :canon/agent))))

(deftest no-target-writes-them-as-the-record-s
  (doseq [to [:dc :mods :marc21]]
    (testing (name to)
      (let [out (:output (convert/convert {:from :marc21 :to to :source source}))]
        ;; a copyright date is written only as one: in its element, or by its own mark
        (is (not (str/includes? (str/replace out #"<copyrightDate>[^<]*</copyrightDate>|<dc:date>©2021</dc:date>|<datafield tag=\"264\" ind1=\" \" ind2=\"4\">.*" "") "2021")) out)
        (is (not (str/includes? out "example.org/description")))
        (is (not (str/includes? out "Mullins")))
        (is (not (str/includes? out "Perak")))))))

(deftest what-is-not-read-is-reported
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source source}))) (name to))))
