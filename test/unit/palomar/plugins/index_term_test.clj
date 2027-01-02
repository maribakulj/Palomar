(ns palomar.plugins.index-term-test
  "An index term whose source states no type (a MARC 21 653 of blank second
   indicator, a UNIMARC 610, an INTERMARC 619 of blank second indicator) is
   a `:term`, never a guessed topic (ADR 0084): MARC 21 writes it as a 653,
   not as a 650 topical term; MODS as a `<topic>`, the element LoC's own
   stylesheet gives a 653; the RDF view gives its node no kind."
  (:require [clojure.string :as str]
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

(defn- mxc [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       (if (= "UNIMARC" fmt) "<mxc:leader>     cam  22        450 </mxc:leader>" "<mxc:leader>00527c0 m 2200027 a 45a </mxc:leader>")
       "<mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       (if (= "UNIMARC" fmt)
         "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
         "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>")
       (apply str (for [[tag ind1 ind2 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private sources
  {:marc21    (marcxml (field "653" " " " " "a" "Champs-Elysées (Paris)"))
   :unimarc   (mxc "UNIMARC" ["610" "0" " " "a" "Champs-Elysées (Paris)"])
   :intermarc (mxc "INTERMARC" ["619" " " " " "a" "Champs-Elysées (Paris)" "z" "Actes royaux"])})

(defn- kinds [from]
  (let [as (:assertions (first (:records (convert/to-wemi from {} (sources from)))))]
    (set (keep #(when (= :canon/subject-kind (:predicate %)) (:value %)) as))))

(deftest a-term-of-no-stated-type-is-no-topic
  (doseq [from [:marc21 :unimarc :intermarc]]
    (is (= #{:term} (kinds from)) (name from))))

(deftest marc21-writes-it-as-an-uncontrolled-term
  (doseq [from [:marc21 :unimarc :intermarc]]
    (testing (name from)
      (let [out  (:output (convert/convert {:from from :to :marc21 :source (sources from)}))
            ;; an INTERMARC 619 $z that is no date is the term's mark, after it
            term (str "Champs-Elysées (Paris)" (when (= :intermarc from) " (Actes royaux)"))]
        (is (str/includes? out (str "<datafield tag=\"653\" ind1=\" \" ind2=\" \"><subfield code=\"a\">" term "</subfield></datafield>")) out)
        (is (not (str/includes? out "tag=\"650\"")))))))

(deftest mods-writes-it-as-the-loc-stylesheet-writes-a-653
  (is (str/includes? (:output (convert/convert {:from :marc21 :to :mods :source (sources :marc21)}))
                     "<subject><topic>Champs-Elysées (Paris)</topic></subject>")))

(deftest it-is-audited-faithful-on-every-target
  (doseq [from [:marc21 :unimarc :intermarc]
          to   [:dc :mods :marc21 :ntriples :linked-art]]
    (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source (sources from)}))) (str (name from) " -> " (name to)))))

(deftest a-term-written-as-a-topical-heading-is-flagged
  ;; the exporter wrapped to write the 653 as a 650 (ind2 4): the re-import
  ;; reads a topic the record never stated
  (let [real (var-get #'convert/exporters)
        f    #(str/replace % "<datafield tag=\"653\" ind1=\" \" ind2=\" \">" "<datafield tag=\"650\" ind1=\" \" ind2=\"4\">")]
    (doseq [from [:marc21 :unimarc :intermarc]]
      (with-redefs [convert/exporters (update-in real [:marc21 :render] (fn [render] (comp f render)))]
        (is (= :flagged (fid/verdict (fid/audit {:from from :to :marc21 :source (sources from)}))) (name from))))))

(deftest a-subject-s-kind-lost-excuses-no-absent-heading
  ;; a genre's kind is not carried by Linked Art, and the loss names its
  ;; heading: the genre itself dropped from the output is flagged all the same
  (let [src  (mxc "UNIMARC" ["608" " " " " "a" "Portraits" "2" "frTICO"])
        real (var-get #'convert/exporters)
        drop (fn [doc] (str/join "\n" (for [l (str/split-lines doc)]
                                        (str/replace l #",?\"classified_as\":\[\{\"id\":\"urn:palomar:ent:E55_Type[^\]]*\]\}\]" ""))))]
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to :linked-art :source src}))))
    (with-redefs [convert/exporters (update-in real [:linked-art :render] (fn [render] (comp drop render)))]
      (let [out (:output (convert/convert {:from :unimarc :to :linked-art :source src}))]
        (is (not (str/includes? out "Portraits")) out))
      (is (= :flagged (fid/verdict (fid/audit {:from :unimarc :to :linked-art :source src})))))))

(def ^:private subdivided
  "An INTERMARC 619 with a subdivision, as the BnF writes its royal acts:
   the term is the heading whole, \"Gand (Belgique) -- prise (1745)\", and its mark."
  (mxc "INTERMARC" ["619" " " " " "a" "Gand (Belgique)" "x" "prise (1745)" "z" "Actes royaux"]))

(deftest a-subdivided-term-is-written-whole
  (testing "MARC 21 writes the heading whole in the 653 $a, never its main part alone (ADR 0145)"
    (let [{:keys [output loss]} (convert/export-records :marc21 (:records (convert/to-wemi :intermarc {} subdivided)) {})]
      (is (str/includes? output "<datafield tag=\"653\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Gand (Belgique) -- prise (1745) (Actes royaux)</subfield></datafield>") output)
      (is (not (str/includes? output "<subfield code=\"a\">Gand (Belgique)</subfield>")))
      (is (some #(re-find #"subject-subdivision of subject \"Gand \(Belgique\) -- prise \(1745\) \(Actes royaux\)\"" (str (:message %))) loss))))
  (testing "the audit finds it faithful, and flags its main part written alone"
    (let [{:keys [records ingest]} (convert/to-wemi :intermarc {} subdivided)
          r    (first records)
          real @#'convert/exporters
          main-only #(str/replace % "Gand (Belgique) -- prise (1745)" "Gand (Belgique)")]
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r ingest))))
      (with-redefs [convert/exporters (update-in real [:marc21 :render] (fn [f] (comp main-only f)))]
        (is (= :flagged (fid/verdict (fid/audit-record :marc21 r ingest))))))))
