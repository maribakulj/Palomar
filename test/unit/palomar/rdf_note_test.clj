(ns palomar.rdf-note-test
  "The RDF view writes a record's notes on its Manifestation, F3
   —P3_has_note→ the text (ADR 0095): a MARC 21 500, a MODS abstract or
   note, a DC description. The note's kind is not written and stays
   reported; a note dropped or written on another node is flagged."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(def ^:private marc
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">n1</controlfield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Titel</subfield></datafield>"
       "<datafield tag=\"500\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Includes index.</subfield></datafield>"
       "</record></collection>"))

(def ^:private mods
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.7\">"
       "<titleInfo><title>Titel</title></titleInfo>"
       "<abstract>A study of coffee.</abstract><recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo>"
       "</mods>"))

(defn- one [from src] (let [{:keys [records ingest]} (convert/to-wemi from {} src)] [(first records) ingest]))

(defn- export-lost [to r]
  (into #{} (keep #(when (= :export (dx/loss-edge %)) (dx/loss-source-field %))) (:loss (convert/export-records to [r] {}))))

(defn- audit [to r ingest] (fid/audit-record to r ingest {:with-proposals? false}))

(deftest a-note-is-written-on-the-manifestation
  (doseq [[from src text] [[:marc21 marc "Includes index."] [:mods mods "A study of coffee."]]
          to [:ntriples :turtle :trig :crm]]
    (testing (str (name from) " -> " (name to))
      (let [[r ingest] (one from src)
            out (:output (convert/export-records to [r] {}))
            a   (audit to r ingest)]
        (is (str/includes? out "P3_has_note"))
        (is (str/includes? out text))
        (is (not (contains? (export-lost to r) :canon/note)))
        (is (= :faithful (fid/verdict a)))
        (is (not-any? #{:canon/note :marc21/f500_a} (map ffirst (:lost-fields a))))))))

(deftest a-note-s-kind-stays-reported
  (let [[r _] (one :mods mods)]
    (is (contains? (export-lost :ntriples r) :canon/note-kind))))

(defn- tampered [f]
  (let [real (var-get #'convert/exporters)]
    (update-in real [:ntriples :render] (fn [render] (comp f render)))))

(deftest a-note-dropped-or-misplaced-is-flagged
  (let [[r ingest] (one :marc21 marc)
        drop-it #(str/join "\n" (remove (fn [l] (str/includes? l "P3_has_note")) (str/split-lines %)))
        move-it #(str/join "\n" (for [l (str/split-lines %)]
                                  (if (str/includes? l "P3_has_note") (str/replace l "F3_Manifestation" "F1_Work") l)))]
    (with-redefs [convert/exporters (tampered drop-it)]
      (is (= :flagged (fid/verdict (audit :ntriples r ingest))) "dropped"))
    (with-redefs [convert/exporters (tampered move-it)]
      (is (= :flagged (fid/verdict (audit :ntriples r ingest))) "on the Work"))))

(deftest a-re-import-reads-no-note-as-a-title
  (let [nt (:output (convert/convert {:from :marc21 :to :ntriples :source marc}))
        {r :record ds :diagnostics} ((requiring-resolve 'palomar.plugins.lrmoo.crm-import/->record) nt :t/n1)]
    (is (not-any? #(= "Includes index." (:value %)) (:assertions r)))
    (is (some #(re-find #"P3_has_note" (str (:message %))) ds) "its triple is reported, not read")))
