(ns palomar.honest-run-test
  "A conversion that did not convert everything says so, in words, in its exit
   code and in its manifest (ADR 0213, 0214): an institution runs it unattended.
   A document that is not what `--from` says is refused; every record that is
   read has a fate, and the fates add up."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [are deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]))

(defn- temp ^String [s]
  (str (doto (java.io.File/createTempFile "palomar-honest-" ".in") .deleteOnExit (spit s))))

(defn- cli [source & args] (cli/run (into ["convert" (temp source)] args)))

(defn- marc [id title]
  (str "<record><leader>00000nam a2200000 a 4500</leader>"
       (when id (str "<controlfield tag=\"001\">" id "</controlfield>"))
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">" title "</subfield></datafield></record>"))

(defn- collection [& rs] (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" (str/join rs) "</collection>"))

(defn- dc [title]
  (str "<oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>" title "</dc:title></oai_dc:dc>"))

(defn- mxc [format id title]
  (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\"" (when format (str " format=\"" format "\"")) " type=\"Bibliographic\""
       (when id (str " id=\"ark:/12148/" id "\"")) "><mxc:leader>00000cam  2200000   450 </mxc:leader>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">" title "</mxc:subfield></mxc:datafield></mxc:record>"))

(defn- mxcs [& rs] (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">" (str/join rs) "</mxc:collection>"))

(deftest a-document-that-is-not-what-from-says-is-refused
  (are [from source says] (let [{:keys [exit out err]} (cli source "--from" from "--to" "mods")]
                            (and (= 2 exit) (= "" out) (str/includes? err says)))
    "dc"        "<html><body><h1>503</h1></body></html>"                   "not a Dublin Core document"
    "dc"        (collection (marc "1" "T"))                                "not a Dublin Core document"
    "dc"        (str "<collection>" (dc "A") (dc "B") "</collection>")     "holds 2 Dublin Core descriptions"
    "dc"        (str (dc "A") "\n" (dc "B"))                               "not one well-formed XML document"
    "marc21"    (str (collection (marc "1" "A")) (collection (marc "2" "B"))) "not one well-formed XML document"
    "intermarc" (mxcs (mxc "UNIMARC" "cb1" "T"))                           "read it with --from unimarc"
    "unimarc"   (mxcs (mxc "Intermarc" "cb1" "T"))                         "read it with --from intermarc"))

(deftest a-marcxchange-stream-refuses-another-family-too
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"--from unimarc"
                        (doall (convert/stream-source :intermarc {} (java.io.StringReader. (mxcs (mxc "UNIMARC" "cb1" "T"))))))))

(deftest what-a-dublin-core-file-holds-beside-dublin-core-is-reported
  (let [src (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:x=\"urn:x\"><dc:title>T</dc:title><x:shelf>A 12</x:shelf></metadata>")]
    (is (some #(= "A 12" (:loss/value (:detail %)))
              (:ingest (convert/to-wemi :dc {:record-id :doc/x} src))))))

(deftest a-stream-reads-the-records-a-batch-reads
  (testing "a MARCXChange record with no id attribute, in a file where others have one, and in an SRU wrapper"
    (let [src   (str "<srw:r xmlns:srw=\"urn:srw\"><srw:record><srw:recordSchema>x</srw:recordSchema><srw:recordData>"
                     (mxc nil "cb1" "A") "</srw:recordData></srw:record><srw:record><srw:recordData>"
                     (mxc nil nil "B") "</srw:recordData></srw:record>" (mxc nil nil "C") "</srw:r>")
          titles (fn [rs] (mapv (fn [r] (some #(when (= :unimarc/f200_a (:predicate %)) (:value %)) (:assertions r))) rs))]
      (is (= ["A" "B" "C"] (titles (convert/stream-source :unimarc {} (java.io.StringReader. src))))))))

(def ^:private three (collection (marc "1" "One") (marc nil "No number") (marc "3" "Three")))

(deftest every-record-read-has-a-fate-and-a-withheld-one-an-exit-code
  (doseq [stream? [false true]]
    (testing (if stream? "stream" "batch")
      (let [out (temp "") m (temp "")
            run #(apply cli % "--from" "marc21" "--to" "dc" "--out" out "--manifest" m (when stream? ["--stream"]))
            {:keys [exit err]} (run three)]
        (is (= 4 exit))
        (is (str/includes? err "incomplete: 2 of 3 records written; unidentified 1"))
        (is (str/includes? (slurp out) "Three") "what could be converted is published")
        (is (= {:read 3 :written 2 :unidentified 1} (:account (edn/read-string {:default (fn [_ v] v)} (slurp m)))))
        (testing "a record repeated is in the output: nothing is withheld"
          (is (= 0 (:exit (run (collection (marc "1" "One") (marc "1" "One")))))))))))

(defn- oai [& body]
  (str "<OAI-PMH xmlns=\"http://www.openarchives.org/OAI/2.0/\"><request verb=\"ListRecords\">u</request><ListRecords>"
       (str/join body) "</ListRecords></OAI-PMH>"))

(defn- oai-record [id metadata]
  (str "<record><header><identifier>" id "</identifier></header>" (when metadata (str "<metadata>" metadata "</metadata>")) "</record>"))

(deftest an-oai-page-says-what-it-does-not-hold
  (let [{:keys [exit err]} (cli (oai (oai-record "oai:x:1" (dc "T")) (oai-record "oai:x:2" nil)
                                     "<resumptionToken>next-7</resumptionToken>")
                                "--from" "oai" "--to" "mods")]
    (is (= 4 exit))
    (is (str/includes? err "oai:x:2"))
    (is (str/includes? err "next-7"))))

(deftest the-other-verbs-do-not-pass-what-convert-withholds
  (let [f     (temp three)
        twins (temp (collection (marc "1" "One") (marc "1" "Other")))]
    (is (= 4 (:exit (cli/run ["report" f "--from" "marc21" "--to" "dc"]))))
    (is (= 1 (:exit (cli/run ["conformance" f "--from" "marc21" "--profile" "linked-art"]))))
    (is (= 1 (:exit (cli/run ["validate" twins "--from" "marc21"]))))
    (is (= 1 (:exit (cli/run ["validate" f "--from" "marc21"]))))))

(deftest a-failed-write-to-stdout-is-no-success
  (let [full (java.io.PrintStream. (proxy [java.io.OutputStream] []
                                     (write ([_] (throw (java.io.IOException. "No space left on device")))
                                       ([_ _ _] (throw (java.io.IOException. "No space left on device"))))))
        was  System/out]
    (try (System/setOut full)
         (is (= 2 (cli/emit! {:out "a document" :err "" :exit 0})))
         (finally (System/setOut was)))))

(deftest an-input-nested-without-end-is-an-error-not-a-crash
  (let [{:keys [exit err]} (cli (str (str/join (repeat 20000 "<a>")) (str/join (repeat 20000 "</a>"))) "--from" "marc21" "--to" "dc")]
    (is (= 2 exit))
    (is (not (str/blank? err)))))

(deftest the-library-refuses-an-option-it-does-not-know
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #":guard "
                        (convert/convert {:from :marc21 :to :dc :source three :guard true}))))
