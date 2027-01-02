(ns palomar.plugins.relators-test
  "The responsibility a MARC-family source attests for each agent occurrence
   (`$4` relator codes, MARC21 `$e` terms) is kept on the canonical floor as
   `:canon/relator`, whatever the creation interpretation makes of it (review
   of 2026-12-20, ADR 0071)."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.mentions :as mentions]
            [palomar.model :as model]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"1\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- pivot [from src] (first (:records (convert/to-wemi from {} src))))

(defn- relators
  "Agent name -> the `:canon/relator` codes its fragment states, in force."
  [r]
  (let [live  (filter model/in-force? (:assertions r))
        names (into {} (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) [(:subject %) (:value %)])) live)]
    (reduce (fn [m a]
              (if-let [n (and (= :canon/relator (:predicate a)) (names (:subject a)))]
                (update m n (fnil conj []) (:value a))
                m))
            {} live)))

(defn- audit-of [src]
  (fidelity/verdict (fidelity/audit {:from :marc21 :to :marc21 :source src :export {:with-proposals? false}})))

(def ^:private edited-and-translated
  (marcxml (field "100" "a" "Dupont, Jean" "4" "edt")
           (field "700" "a" "Martin, Paul" "e" "translator")))

(deftest a-marc21-relator-is-attested-on-the-floor
  (let [r (pivot :marc21 edited-and-translated)]
    (testing "a $4 code and a $e term each give the agent's relator, asserted"
      (is (= {"Dupont, Jean" ["edt"] "Martin, Paul" ["trl"]} (relators r)))
      (is (every? #(= :asserted (:status %)) (filter #(= :canon/relator (:predicate %)) (:assertions r)))))
    (testing "the relator says where the source attests it"
      (is (every? #(seq (model/evidence-of %)) (filter #(= :canon/relator (:predicate %)) (:assertions r)))))))

(deftest unimarc-and-intermarc-relators-are-attested-on-the-floor
  (testing "UNIMARC: an author (070) is aut; a code with no MARC21 equivalent here stays in its scheme"
    (let [rs (:records (convert/to-wemi :unimarc {} (slurp "test/fixtures/documentary/unimarc/sru/bnf-sru-verne-unimarc.xml")))
          codes (set (mapcat (comp (partial apply concat) vals relators) rs))]
      (is (contains? codes "aut"))
      (is (not (contains? codes "070")))
      (is (some #(str/starts-with? % "unimarc:") codes))))
  (testing "INTERMARC: an author (0070) is aut"
    (let [rs (:records (convert/to-wemi :intermarc {} (slurp "test/fixtures/documentary/intermarc/sru/intermarcXchange/bnf-sru-victor-hugo-50.xml")))
          codes (set (mapcat (comp (partial apply concat) vals relators) rs))]
      (is (contains? codes "aut")))))

(deftest marc21-writes-the-relator-and-the-audit-reads-it-back
  (let [r   (pivot :marc21 edited-and-translated)
        out (:output (convert/export-records :marc21 [r] {}))]
    (testing "each agent's relator is written as its $4"
      (is (str/includes? out "<subfield code=\"a\">Dupont, Jean</subfield><subfield code=\"4\">edt</subfield>"))
      (is (str/includes? out "<subfield code=\"a\">Martin, Paul</subfield><subfield code=\"4\">trl</subfield>")))
    (testing "the round-trip keeps every relator on its agent"
      (is (= {"Dupont, Jean" ["edt"] "Martin, Paul" ["trl"]} (relators (pivot :marc21 out)))))
    (testing "the audit finds the round-trip faithful"
      (is (= :faithful (audit-of edited-and-translated))))))

(deftest the-audit-sees-a-relator-moved-to-another-agent
  (let [swap #(-> % (str/replace ">edt<" ">@@<") (str/replace ">trl<" ">edt<") (str/replace ">@@<" ">trl<"))
        real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [:marc21 :render] (fn [render] (comp swap render)))]
      (is (= :flagged (audit-of edited-and-translated))))))

(deftest a-target-that-cannot-write-the-relator-declares-it-lost
  ;; MODS writes a MARC relator as a role term (ADR 0109)
  (let [r    (pivot :marc21 edited-and-translated)
        lost (fn [to] (some #(= :canon/relator (get-in % [:detail :loss/source-field]))
                            (:loss (convert/export-records to [r] {}))))]
    (is (lost :dc))
    (is (not (lost :ntriples)) "the graph states each agent's function (ADR 0199)")))

(deftest marc21-writes-no-relator-the-source-does-not-attest
  ;; campaign E1 (review of 2026-12-20): a 7XX that repeats the main entry's
  ;; name without a relator was written with `$e contributor`, which the
  ;; re-import reads as an attested `ctb` (96 BnF UNIMARC and 9 LoC records)
  (testing "MARC21: the 700 repeating the 100 keeps no relator, and the round-trip is faithful"
    (let [src (marcxml (field "100" "a" "Kinsella, John," "e" "author.")
                       (field "700" "a" "Kinsella, John," "t" "Works."))
          out (:output (convert/export-records :marc21 [(pivot :marc21 src)] {}))]
      (is (not (str/includes? out "contributor")))
      (is (= :faithful (audit-of src)))))
  (testing "UNIMARC: a name given as 700 and 702 comes back with no relator UNIMARC did not attest"
    (let [src (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
                   "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbu1\" type=\"Bibliographic\">"
                   "<mxc:leader>     cam  22        450 </mxc:leader>"
                   "<mxc:controlfield tag=\"001\">FRBNFu1</mxc:controlfield>"
                   "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Estampe</mxc:subfield></mxc:datafield>"
                   "<mxc:datafield tag=\"700\" ind1=\" \" ind2=\"|\"><mxc:subfield code=\"a\">Bonnart</mxc:subfield><mxc:subfield code=\"4\">350</mxc:subfield></mxc:datafield>"
                   "<mxc:datafield tag=\"702\" ind1=\" \" ind2=\"|\"><mxc:subfield code=\"a\">Bonnart</mxc:subfield><mxc:subfield code=\"4\">650</mxc:subfield></mxc:datafield>"
                   "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>")
          v   (fidelity/verdict (fidelity/audit {:from :unimarc :to :marc21 :source src :export {:with-proposals? false}}))
          out (:output (convert/export-records :marc21 [(pivot :unimarc src)] {}))]
      (is (not (str/includes? out "contributor")))
      (is (= :faithful v)))))

;; --- the BnF's function codes (ADR 0073) -------------------------------------

(defn- read-as [fmt & codes]
  (mentions/attested-relators {:source {:format fmt} :relators (vec codes)}))

(deftest bnf-function-codes-are-read-through-the-published-lists
  (testing "UNIMARC, by the Library of Congress's conversion table"
    (is (= ["aut" "cmp" "egr" "ill" "art" "trl" "pbl"] (read-as :unimarc "070" "230" "350" "440" "040" "730" "650"))))
  (testing "INTERMARC, by the BnF's label of the same UNIMARC code"
    (is (= ["aut" "cmp" "egr" "ctg" "ill" "lbt" "trl"] (read-as :intermarc "0070" "0220" "0410" "0150" "0440" "0470" "0680")))
    (is (= ["egr"] (read-as :intermarc "3310")) "by the UNIMARC code the BnF converts it to"))
  (testing "a code whose equivalence the lists do not establish stays in its scheme"
    ;; 090: the LoC's aus is not the code's present meaning; 330: presumed
    ;; author; 0040: the BnF converts it to 212, not to the 020 of its label
    (is (= ["unimarc:090" "unimarc:330" "unimarc:570"] (read-as :unimarc "090" "330" "570")))
    (is (= ["intermarc:0040" "intermarc:0071" "intermarc:0312" "intermarc:0BE0" "intermarc:9990"]
           (read-as :intermarc "0040" "0071" "0312" "0BE0" "9990"))))
  (testing "the table is well formed: a code of its format's shape, a MARC21 code, no excluded code"
    (let [t (edn/read-string (slurp (io/resource "palomar/vocab/bnf/function-codes.edn")))]
      (doseq [[fmt shape] [[:unimarc #"\d{3}"] [:intermarc #"[0-9][0-9A-Z]{3}"]]]
        (is (seq (get t fmt)))
        (is (every? #(re-matches shape %) (keys (get t fmt))) (str fmt))
        (is (every? #(re-matches #"[a-z]{3}" %) (vals (get t fmt))) (str fmt))
        (is (not-any? (set (keys (get-in t [:excluded fmt]))) (keys (get t fmt))) (str fmt)))
      (is (not-any? #{"clb" "grt"} (vals (:unimarc t))) "codes no longer in the MARC21 relator list"))))
