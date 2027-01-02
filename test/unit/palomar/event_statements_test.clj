(ns palomar.event-statements-test
  "A name or a date is the agent or the date of the event its statement
   says (ADR 0167): a MODS `originInfo/publisher` is a publisher only in an
   originInfo of a publication (or of no stated event), never a
   digitizer's or a manufacturer's; an INTERMARC 260 says its event by its
   second indicator, 1 a publication, 2 a distribution, 3 and 4 a
   production, and a 260 of a distribution is no publication: its date is
   a distribution's."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- mods [& origin-infos]
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.8\">"
       "<titleInfo><title>Die Urkunden</title></titleInfo>"
       (apply str origin-infos)
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(def ^:private digitized
  (mods "<originInfo><place><placeTerm type=\"text\">Leipzig</placeTerm></place><publisher>Teubner</publisher><dateIssued>1890</dateIssued></originInfo>"
        "<originInfo eventType=\"digitization\"><publisher>Digitizing Library</publisher><dateCaptured>2010</dateCaptured></originInfo>"
        "<originInfo eventType=\"manufacture\"><publisher>Printer Ltd</publisher></originInfo>"))

(defn- mxc [ind2]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cb1\" type=\"Bibliographic\">"
       "<mxc:leader>00531cam  22000272  45  </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF1</mxc:controlfield>"
       "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Les registres</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"260\" ind1=\" \" ind2=\"" ind2 "\"><mxc:subfield code=\"a\">Paris</mxc:subfield>"
       "<mxc:subfield code=\"c\">Delsol diffusion</mxc:subfield><mxc:subfield code=\"d\">2020</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- out [from to src] (:output (convert/convert {:from from :to to :source src})))

(deftest a-mods-publisher-is-of-a-publication
  (let [dc (out :mods :dc digitized)]
    (is (str/includes? dc "<dc:publisher>Teubner</dc:publisher>") dc)
    (is (not (str/includes? dc "Digitizing Library")) dc)
    (is (not (str/includes? dc "Printer Ltd")) dc))
  (let [nt (out :mods :ntriples digitized)]
    (is (not (str/includes? nt "Digitizing Library")) nt))
  (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
    (testing to
      (is (= :faithful (fid/verdict (fid/audit {:from :mods :to to :source digitized})))))))

(deftest an-intermarc-260-states-its-event
  (testing "a distribution is no publication: no publication event, no date of publication"
    (let [nt (out :intermarc :ntriples (mxc "2"))]
      (is (not (str/includes? nt "F30_Manifestation_Creation")) nt))
    (let [m (out :intermarc :mods (mxc "2"))]
      (is (str/includes? m (str "<originInfo eventType=\"distribution\"><place><placeTerm type=\"text\">Paris</placeTerm></place>"
                                "<publisher>Delsol diffusion</publisher><dateOther type=\"distribution\">2020</dateOther></originInfo>")) m)
      (is (not (str/includes? m "dateIssued")) m)))
  (testing "a publication, and a 260 of no stated event, are publications"
    (doseq [ind2 ["1" " "]]
      (is (str/includes? (out :intermarc :ntriples (mxc ind2)) "F30_Manifestation_Creation"))
      (is (str/includes? (out :intermarc :mods (mxc ind2)) "<dateIssued>2020</dateIssued>"))))
  (doseq [ind2 ["1" "2" "3" " "]
          to [:dc :mods :marc21 :linked-art :ntriples]]
    (testing [ind2 to]
      (is (= :faithful (fid/verdict (fid/audit {:from :intermarc :to to :source (mxc ind2)})))))))

(defn- imprint
  "The places of the publication of a record whose imprint field `tag` has `subfields`, in N-Triples."
  [from tag subfields]
  (let [src (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" id=\"ark:/12148/cb1\" type=\"Bibliographic\">"
                 "<mxc:leader>00531cam  22000272  45  </mxc:leader><mxc:controlfield tag=\"001\">FRBNF1</mxc:controlfield>"
                 "<mxc:datafield tag=\"" (if (= :unimarc from) "200" "245") "\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Blue sky</mxc:subfield></mxc:datafield>"
                 "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
                 (str/join (for [[c v] subfields] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                 "</mxc:datafield></mxc:record>")
        triples (map #(rest (re-matches #"(\S+) (\S+) (.*) \." %)) (str/split-lines (out from :ntriples src)))
        objects (fn [s p] (for [[s' p' o] triples :when (and (= s s') (str/includes? p' p))] o))]
    (set (for [[e p o] triples :when (and (str/includes? p "rdf-syntax-ns#type") (str/includes? o "F30_"))
               place (objects e "P7_took_place_at") name (objects place "P1_is_identified_by") text (objects name "P190")]
           text))))

(deftest the-town-of-a-publisher-is-his-though-his-distributor-has-it-too
  (testing "BnF cb38564274n: the two places are one text, and two places of the field"
    (doseq [[from tag] [[:intermarc "260"] [:unimarc "210"]]]
      (is (= #{"\"Boulogne-Billancourt\""}
             (imprint from tag [["a" "Boulogne-Billancourt"] ["c" "Gaumont [éd.]"] ["a" "Boulogne-Billancourt"] ["c" "Gaumont [distrib.]"] ["d" "2001"]])))))
  (testing "another town of the distributor is still his alone"
    (is (= #{"\"Paris\""} (imprint :intermarc "260" [["a" "Paris"] ["c" "Gaumont [éd.]"] ["a" "Lyon"] ["c" "Pathé [distrib.]"] ["d" "2001"]]))))
  (testing "a subfield that is not read takes no rank"
    (is (= #{"\"Paris\""} (imprint :intermarc "260" [["a" " : "] ["a" "Paris"] ["c" "Gaumont [éd.]"] ["a" "Lyon"] ["c" "Pathé [distrib.]"] ["d" "2001"]])))))
