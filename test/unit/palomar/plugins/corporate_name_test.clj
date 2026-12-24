(ns palomar.plugins.corporate-name-test
  "A corporate body's name is its entry element and its subordinate units,
   read within one field, MARC21 110/710 and UNIMARC 710-712 `$a $b`, joined
   by \". \" without doubling the period a punctuated source gives.
   The entry element alone names another body: \"Indiana.\" for the
   Department of public instruction of Indiana, \"France\" for the
   Parlement de Paris, written as the creator in every target (ADR 0101)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc21
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">9205184</controlfield>"
       (field "110" "1" " " "a" "Indiana." "b" "Department of public instruction.")
       (field "245" "1" "0" "a" "History manual.")
       (field "710" "1" " " "a" "United States." "b" "Congress." "b" "House.")
       (field "710" "2" " " "a" "Metropolitan Museum of Art (New York, N.Y.)")
       (field "710" "2" " " "a" "Klett-Cotta Verlag" "b" "Tropen-Verlag" "4" "pbl")
       "</record></collection>"))

(def ^:private unimarc
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cb33721835x\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF337218350000009</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Arrest</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"710\" ind1=\"0\" ind2=\"2\"><mxc:subfield code=\"a\">France</mxc:subfield><mxc:subfield code=\"b\">Parlement de Paris</mxc:subfield><mxc:subfield code=\"4\">070</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"712\" ind1=\"0\" ind2=\"2\"><mxc:subfield code=\"a\">Eglise catholique</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- agents [from source]
  (let [r (first (:records (convert/to-wemi from {} source)))]
    (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))))

(deftest a-corporate-name-is-read-with-its-subordinate-units
  (is (= #{"Indiana. Department of public instruction." "United States. Congress. House."
           "Metropolitan Museum of Art (New York, N.Y.)" "Klett-Cotta Verlag. Tropen-Verlag"}
         (agents :marc21 marc21)))
  (is (= #{"France. Parlement de Paris" "Eglise catholique"} (agents :unimarc unimarc))))

(deftest every-target-writes-the-whole-name
  (doseq [[from source whole] [[:marc21 marc21 "Department of public instruction"] [:unimarc unimarc "Parlement de Paris"]]
          to [:dc :mods]]
    (testing (str (name from) " → " (name to))
      (is (str/includes? (:output (convert/convert {:from from :to to :source source})) whole))))
  (doseq [[from source] [[:marc21 marc21] [:unimarc unimarc]]
          to [:dc :mods :ntriples :linked-art]]
    (testing (str (name from) " → " (name to) " is faithful")
      (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source source})))))))
