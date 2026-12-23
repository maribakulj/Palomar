(ns palomar.normal-form-test
  "Text is read in Unicode NFC (ADR 0081): a source in NFD (a letter, then
   its combining accent, as MARC-8 conversions write it) and the same text in
   NFC are one text, and every output writes it in NFC."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.perimeter :as perimeter])
  (:import [java.text Normalizer Normalizer$Form]))

(defn- marc21 [name title]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">n1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">" name "</subfield><subfield code=\"4\">aut</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">" title "</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"7\"><subfield code=\"a\">Geschenkbu\u0308cher</subfield><subfield code=\"2\">gnd</subfield></datafield>"
       "</record></collection>"))

(def ^:private nfd (marc21 "Hu\u0308lsmann, Jo\u0308rg" "Komo\u0308die der Irrungen"))
(def ^:private nfc (marc21 "H\u00fclsmann, J\u00f6rg" "Kom\u00f6die der Irrungen"))

(defn- nfc? [s] (Normalizer/isNormalized s Normalizer$Form/NFC))

(deftest every-output-is-in-nfc
  (doseq [to (sort perimeter/targets)
          :let [out (:output (convert/convert {:from :marc21 :to to :source nfd}))]]
    (testing (name to)
      (is (nfc? out))
      ;; JSON targets escape it
      ;; (IIIF writes nothing for a record with no digital object)
      (is (or (str/blank? out) (str/includes? out "Kom\u00f6die") (str/includes? out "Kom\\u00f6die"))))))

(deftest nfd-and-nfc-are-one-text
  ;; the provenance targets name the source document by its digest, which
  ;; differs: the documents are two
  (doseq [to (sort (remove #{:prov :nquads :trig} perimeter/targets))]
    (is (= (:output (convert/convert {:from :marc21 :to to :source nfc}))
           (:output (convert/convert {:from :marc21 :to to :source nfd})))
        (name to))))

(deftest an-nfd-source-is-audited-faithful
  (doseq [to [:marc21 :mods :dc :ntriples :linked-art]]
    (is (= :faithful (fidelity/verdict (fidelity/audit {:from :marc21 :to to :source nfd}))) (name to))))
