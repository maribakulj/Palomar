(ns palomar.robust-batch-test
  "A conversion is a batch of records, and one record does not decide the
   fate of the others (ADR 0122). A record that states no identifier is
   not converted, but the others are: the result names it by its place
   in the document, in batch, in stream and under the guard. Two
   different records of one conversion with one identifier would merge
   into one resource: neither is written, guarded or not, in batch and in
   stream (ADR 0127); a record repeated identically is written once. A
   conversion that writes no record fails, and a document that is
   not of the format named is refused."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]))

(defn- df [tag ind1 ind2 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc [& {:keys [id org title]}]
  (str "<record><leader>00000nam a2200000 a 4500</leader>"
       (when id (str "<controlfield tag=\"001\">" id "</controlfield>"))
       (when org (str "<controlfield tag=\"003\">" org "</controlfield>"))
       (df "245" "1" "0" "a" title)
       "</record>"))

(defn- collection [& records]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" (apply str records) "</collection>"))

(def ^:private no-001
  (collection (marc :title "Without a number") (marc :id "77" :title "With a number")))

(defn- streamed [from to source & {:as opts}]
  (let [docs (atom []) held (atom [])]
    (with-open [rd (java.io.StringReader. source)]
      (let [res (convert/convert-stream (merge {:from from :to to :records (convert/stream-source from {} rd)
                                                :quarantine #(swap! held conj %)}
                                               opts)
                                        #(swap! docs conj %))]
        (assoc res :output (str/join "\n" @docs) :held @held)))))

(defn- temp [s]
  (str (doto (java.io.File/createTempFile "palomar-robust-" ".xml") .deleteOnExit (spit s))))

(deftest a-record-with-no-identifier-is-not-converted-the-others-are
  (testing "batch"
    (let [r (convert/convert {:from :marc21 :to :dc :source no-001})]
      (is (= 1 (:records r)))
      (is (str/includes? (:output r) "With a number"))
      (is (not (str/includes? (:output r) "Without a number")))
      (is (= [1] (mapv :at (:unidentified r))))))
  (testing "guarded"
    (let [r (convert/convert {:from :marc21 :to :dc :source no-001 :guard? true})]
      (is (= 1 (:records r)))
      (is (str/includes? (:output r) "With a number"))
      (is (= [1] (mapv :at (:unidentified r))))))
  (testing "stream"
    (let [r (streamed :marc21 :dc no-001)]
      (is (= 1 (:records r)))
      (is (str/includes? (:output r) "With a number"))
      (is (not (str/includes? (:output r) "Without a number")))
      (is (= [1] (mapv :at (:unidentified r))))))
  (testing "the CLI writes the others and names it, guarded or not, in batch and in stream"
    (let [f (temp no-001)]
      (doseq [args [[] ["--guard"]]]
        (let [{:keys [exit out err]} (cli/run (into ["convert" f "--from" "marc21" "--to" "dc"] args))]
          (is (= 0 exit))
          (is (str/includes? out "With a number"))
          (is (str/includes? err "record 1 of the document states no identifier"))))
      (let [o (str (java.io.File/createTempFile "palomar-robust-out-" ".xml"))
            {:keys [exit err]} (cli/run ["convert" f "--from" "marc21" "--to" "dc" "--stream" "--out" o])]
        (is (= 0 exit))
        (is (str/includes? (slurp o) "With a number"))
        (is (str/includes? err "record 1 of the document states no identifier"))))))

(deftest a-marcxchange-record-with-no-ark-is-not-converted
  (let [mxc (fn [id title]
              (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"Intermarc\" type=\"Bibliographic\""
                   (when id (str " id=\"" id "\"")) ">"
                   "<mxc:leader>00000cam  2200000   450 </mxc:leader>"
                   "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">" title "</mxc:subfield></mxc:datafield>"
                   "</mxc:record>"))
        src (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">"
                 (mxc nil "Sans ARK") (mxc "ark:/12148/cb12345678x" "Avec ARK") "</mxc:collection>")
        r   (convert/convert {:from :intermarc :to :dc :source src})]
    (is (= 1 (:records r)))
    (is (str/includes? (:output r) "Avec ARK"))
    (is (not (str/includes? (:output r) "Sans ARK")))
    (is (= [1] (mapv :at (:unidentified r))))))

(deftest a-mods-record-with-no-identifier-is-not-converted
  (let [src (str "<modsCollection xmlns=\"http://www.loc.gov/mods/v3\">"
                 "<mods><titleInfo><title>Unnamed</title></titleInfo></mods>"
                 "<mods><titleInfo><title>Named</title></titleInfo><recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"
                 "</modsCollection>")
        r   (convert/convert {:from :mods :to :dc :source src})]
    (is (= 1 (:records r)))
    (is (str/includes? (:output r) "Named"))
    (is (not (str/includes? (:output r) "Unnamed")))
    (is (= [1] (mapv :at (:unidentified r))))))

(def ^:private twins
  (collection (marc :id "42" :title "First") (marc :id "42" :title "Second") (marc :id "43" :title "Third")))

(def ^:private copies
  (collection (marc :id "42" :title "First") (marc :id "42" :title "First") (marc :id "43" :title "Third")))

(defn- streamed-file
  "The CLI's stream from a file: it reads the document twice (ADR 0127)."
  [source & args]
  (let [o (java.io.File/createTempFile "palomar-robust-stream-" ".xml")]
    (.delete o)
    (assoc (cli/run (into ["convert" (temp source) "--from" "marc21" "--to" "ntriples" "--stream" "--out" (str o)] args))
           :file (when (.exists o) (slurp o)))))

(deftest two-different-records-with-one-identifier-are-not-written
  (testing "batch, guarded or not: neither is written, the others are"
    (doseq [g [false true]]
      (let [r (convert/convert {:from :marc21 :to :ntriples :source twins :guard? g})]
        (is (= 1 (:records r)))
        (is (str/includes? (:output r) "Third"))
        (is (not (str/includes? (:output r) "First")))
        (is (not (str/includes? (:output r) "Second")))
        (is (= [[1 2]] (mapv :at (:collisions r)))))))
  (testing "the CLI names them, in batch and in stream from a file"
    (let [{:keys [exit out err]} (cli/run ["convert" (temp twins) "--from" "marc21" "--to" "ntriples"])]
      (is (= 4 exit) "the others are written, and the collision is an error a pipeline sees (ADR 0167)")
      (is (str/includes? out "Third"))
      (is (not (str/includes? out "First")))
      (is (str/includes? err "records 1 and 2 of the document have one identifier")))
    (let [{:keys [exit err file]} (streamed-file twins)]
      (is (= 4 exit))
      (is (str/includes? file "Third"))
      (is (not (str/includes? file "First")))
      (is (not (str/includes? file "Second")))
      (is (str/includes? err "records 1 and 2 of the document have one identifier"))))
  (testing "a stream read once cannot withhold the first: it is refused"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"same identifier"
                          (streamed :marc21 :ntriples twins))))
  (testing "two organisations' records with one number are two records"
    (let [r (convert/convert {:from :marc21 :to :ntriples
                              :source (collection (marc :id "42" :org "DLC" :title "A") (marc :id "42" :org "FrPBN" :title "B"))})]
      (is (= 2 (:records r)))
      (is (empty? (:collisions r))))))

(deftest a-record-repeated-identically-is-written-once
  (testing "batch"
    (let [r (convert/convert {:from :marc21 :to :ntriples :source copies})]
      (is (= 2 (:records r)))
      (is (= [{:at 2 :of 1}] (mapv #(select-keys % [:at :of]) (:repeats r))))
      (is (empty? (:collisions r)))))
  (testing "stream, from a file and read once"
    (let [{:keys [exit err file]} (streamed-file copies)]
      (is (= 0 exit))
      (is (str/includes? file "Third"))
      (is (str/includes? err "record 2 of the document repeats record 1")))
    (let [r (streamed :marc21 :ntriples copies)]
      (is (= 2 (:records r)))
      (is (= [2] (mapv :at (:repeats r)))))))

(deftest a-conversion-that-writes-no-record-fails
  (testing "an empty collection"
    (let [{:keys [exit out err]} (cli/run ["convert" (temp (collection)) "--from" "marc21" "--to" "dc"])]
      (is (= 3 exit))
      (is (= "" out))
      (is (str/includes? err "no record written"))))
  (testing "every record unidentified"
    (let [{:keys [exit out]} (cli/run ["convert" (temp (collection (marc :title "X"))) "--from" "marc21" "--to" "dc"])]
      (is (= 3 exit))
      (is (= "" out))))
  (testing "in stream, nothing is published"
    (let [o (java.io.File/createTempFile "palomar-robust-none-" ".xml")
          _ (.delete o)
          {:keys [exit]} (cli/run ["convert" (temp (collection)) "--from" "marc21" "--to" "dc" "--stream" "--out" (str o)])]
      (is (= 3 exit))
      (is (not (.exists o))))))

(deftest a-document-of-another-format-is-refused
  (let [{:keys [exit out err]} (cli/run ["convert" (temp no-001) "--from" "mods" "--to" "dc"])]
    (is (= 2 exit))
    (is (= "" out))
    (is (str/includes? err "not a MODS document"))))
