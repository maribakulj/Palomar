(ns palomar.plugins.mods.relator-test
  "A MODS name's MARC relator code (`roleTerm type=\"code\"
   authority=\"marcrelator\"`) is a relator of its agent, as a MARC21 `$4`
   is; the MODS export writes each MARC relator of an agent's name as such a
   role term (ADR 0109). A relator MODS cannot place (one of another
   scheme) stays reported."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private mods-source
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>T</title></titleInfo>"
       "<name type=\"personal\"><namePart>Garland, Judy.</namePart>"
       "<role><roleTerm authority=\"marcrelator\" type=\"code\">prf</roleTerm></role>"
       "<role><roleTerm type=\"text\">performer</roleTerm></role></name>"
       "<name type=\"personal\"><namePart>Writer, Wes</namePart>"
       "<role><roleTerm type=\"code\" authority=\"marcrelator\">cre</roleTerm></role></name>"
       "<name type=\"personal\"><namePart>Other, Oz</namePart>"
       "<role><roleTerm type=\"code\" authority=\"unimarc\">090</roleTerm></role></name>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(defn- relators [r]
  (let [as   (:assertions r)
        name (into {} (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) [(:subject %) (:value %)]) as))]
    (set (keep #(when (= :canon/relator (:predicate %)) [(name (:subject %)) (:value %)]) as))))

(deftest a-mods-relator-code-is-its-agent-s-relator
  (let [{:keys [records ingest]} (convert/to-wemi :mods {} mods-source)
        losses (filter #(= :import (get-in % [:detail :loss/edge])) (concat ingest (mapcat :diagnostics records)))
        about  (fn [nm] (set (keep #(when (= nm (get-in % [:detail :loss/value :name])) (get-in % [:detail :loss/value :role])) losses)))]
    (is (= #{["Garland, Judy." "prf"] ["Writer, Wes" "cre"]} (relators (first records))))
    (testing "a code read is not reported; a text term, or a code of another scheme, is"
      (is (= #{"performer"} (about "Garland, Judy.")))
      (is (= #{"090"} (about "Other, Oz"))))))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">s1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc-source
  (marcxml (field "100" "1" " " "a" "Hugo, Victor," "4" "aut")
           (field "700" "1" " " "a" "Dupont, Jean," "e" "editor." "4" "edt")
           (field "710" "2" " " "a" "Orchestre national." "4" "prf")))

(deftest the-mods-export-writes-each-marc-relator
  (let [{out :output} (convert/convert {:from :marc21 :to :mods :source marc-source})]
    (doseq [c ["aut" "edt" "prf"]]
      (is (str/includes? out (str "<roleTerm type=\"code\" authority=\"marcrelator\">" c "</roleTerm>")) c))
    (testing "and reports none of them lost"
      (let [loss (:loss (convert/export-records :mods (:records (convert/to-wemi :marc21 {} marc-source)) {}))]
        (is (not-any? #(= :canon/relator (get-in % [:detail :loss/source-field])) loss))))))

(def ^:private unimarc-source
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbn1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFn1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"700\" ind1=\" \" ind2=\"1\"><mxc:subfield code=\"a\">Dupont</mxc:subfield><mxc:subfield code=\"b\">Jean</mxc:subfield><mxc:subfield code=\"4\">070</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"702\" ind1=\" \" ind2=\"1\"><mxc:subfield code=\"a\">Martin</mxc:subfield><mxc:subfield code=\"b\">Paule</mxc:subfield><mxc:subfield code=\"4\">090</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(deftest a-function-of-another-list-names-its-list
  (let [{out :output} (convert/convert {:from :unimarc :to :mods :source unimarc-source})
        loss (:loss (convert/export-records :mods (:records (convert/to-wemi :unimarc {} unimarc-source)) {}))
        lost (set (keep #(when (= :canon/relator (get-in % [:detail :loss/source-field])) (get-in % [:detail :loss/value])) loss))]
    (is (str/includes? out "<roleTerm type=\"code\" authority=\"marcrelator\">aut</roleTerm>"))
    (is (str/includes? out "<roleTerm type=\"code\" authority=\"unimarc\">090</roleTerm>"))
    (is (empty? lost))))

(deftest every-round-trip-is-faithful
  (doseq [[from src] [[:mods mods-source] [:marc21 marc-source] [:unimarc unimarc-source]]
          to [:mods :dc :marc21]]
    (testing (str (name from) " → " (name to))
      (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src})))))))
