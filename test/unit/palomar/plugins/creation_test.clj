(ns palomar.plugins.creation-test
  "The creation a record's agents carry out is interpreted from the
   responsibility the source attests (`:canon/relator`), not from the field
   alone (review of 2026-12-20, ADR 0071): an author creates the Work or
   the Expression (ADR 0069/0070), a translator the record's Expression,
   any other agent nothing."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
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

(defn- pivot [src] (first (:records (convert/to-wemi :marc21 {} src))))

(defn- creations
  "`#{[event-class actor-name status]}`: who carries out which creation."
  [r]
  (let [as    (remove model/out-of-force? (:assertions r))
        kinds (into {} (map (juxt :id :kind)) (:entities r))
        named (into {} (keep #(when (= :crm/P190_has_symbolic_content (:predicate %)) [(:subject %) (:value %)])) as)]
    (set (for [a as
               :when (= :crm/P14_carried_out_by (:predicate a))
               :let  [k (kinds (:subject a))]
               :when (#{:lrmoo/F27_Work_Creation :lrmoo/F28_Expression_Creation} k)]
           [(keyword (name k)) (named (get-in a [:value :value/target])) (:status a)]))))

(deftest a-main-entry-translator-creates-the-expression-not-the-work
  (is (= #{[:F28_Expression_Creation "Dupont, Jean" :asserted]}
         (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "trl")))))))

(deftest a-main-entry-editor-creates-nothing
  (is (= #{} (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "edt")))))))

(deftest an-added-entry-translator-creates-the-expression
  (is (= #{[:F28_Expression_Creation "Martin, Paul" :asserted]
           [:F27_Work_Creation "Hugo, Victor" :proposed]}
         (creations (pivot (marcxml (field "100" "a" "Hugo, Victor" "4" "aut")
                                    (field "700" "a" "Martin, Paul" "4" "trl")))))))

(deftest an-author-is-an-author-in-whichever-field
  (testing "a main entry with no relator is the author, as before"
    (is (= #{[:F28_Expression_Creation "Hugo, Victor" :asserted]}
           (creations (pivot (marcxml (field "100" "a" "Hugo, Victor")))))))
  (testing "an added entry the source calls an author is a co-author"
    (is (= #{[:F28_Expression_Creation "Hugo, Victor" :asserted]
             [:F28_Expression_Creation "Meurice, Paul" :asserted]}
           (creations (pivot (marcxml (field "100" "a" "Hugo, Victor")
                                      (field "700" "a" "Meurice, Paul" "e" "author."))))))))

(deftest linked-art-attributes-the-text-as-the-creation-does
  (let [created-by (fn [src]
                     (let [out (:output (convert/export-records :linked-art [(pivot src)] {}))
                           doc (first (filter #(= "LinguisticObject" (get % "type")) (map json/read-str (str/split-lines out))))]
                       (set (map #(get % "_label") (get-in doc ["created_by" "carried_out_by"])))))]
    (testing "an editor is no creator of the text"
      (is (= #{} (created-by (marcxml (field "100" "a" "Dupont, Jean" "4" "edt"))))))
    (testing "a translated text is the translator's"
      (is (= #{"Martin, Paul"} (created-by (marcxml (field "100" "a" "Hugo, Victor" "4" "aut")
                                                    (field "700" "a" "Martin, Paul" "4" "trl"))))))))

;; --- the audit checks the interpretation (decision 6) -------------------------

(defn- with-relator
  "`r` with agent `nm`'s attested relators replaced by `code`: a floor that
   says one thing while the creation says another."
  [r nm code]
  (let [frag (some #(when (and (= :canon/agent (:predicate %)) (= nm (:value %)) (not= (:id r) (:subject %))) (:subject %))
                   (:assertions r))]
    (update r :assertions
            (fn [as] (conj (vec (remove #(and (= frag (:subject %)) (= :canon/relator (:predicate %))) as))
                           (model/assertion {:subject frag :predicate :canon/relator :value code :status :asserted
                                             :provenance (model/provenance {:pass :normalize :rule :rule.relators/attested})}))))))

(defn- audit [to r] (fidelity/audit-record to r [] {:with-proposals? true}))

(def ^:private translated
  (marcxml (field "100" "a" "Hugo, Victor" "4" "aut") (field "700" "a" "Martin, Paul" "4" "trl")))

(deftest the-audit-flags-a-creation-the-relators-do-not-justify
  (testing "the honest creations are faithful"
    (doseq [src [translated
                 (marcxml (field "100" "a" "Dupont, Jean" "4" "trl"))
                 (marcxml (field "100" "a" "Dupont, Jean" "4" "edt"))]
            to  [:ntriples :crm :crm-only :nquads :linked-art]]
      (let [a (audit to (pivot src))]
        (is (empty? (:misattributed a)) (str to))
        (is (= :faithful (fidelity/verdict a)) (str to " " (pr-str (select-keys a [:unaccounted :invented :misattributed])))))))
  (testing "an editor carrying out the creation of the Expression is flagged"
    (doseq [to [:ntriples :crm :nquads]]
      (let [a (audit to (with-relator (pivot (marcxml (field "100" "a" "Dupont, Jean"))) "Dupont, Jean" "edt"))]
        (is (= ["Dupont, Jean"] (map :value (:misattributed a))) (str to))
        (is (= :flagged (fidelity/verdict a)) (str to)))))
  (testing "a translator carrying out the creation of the Work is flagged"
    (let [a (audit :ntriples (with-relator (pivot translated) "Hugo, Victor" "trl"))]
      (is (some #(= "Hugo, Victor" (:value %)) (:misattributed a))))))

(deftest the-audit-flags-a-linked-art-text-given-to-its-editor
  (let [credit (fn [out]
                 (str/join "\n" (for [l (str/split-lines out)
                                      :let [d (json/read-str l)]]
                                  (json/write-str (cond-> d
                                                    (= "LinguisticObject" (get d "type"))
                                                    (assoc "created_by" {"type" "Creation"
                                                                         "carried_out_by" [{"type" "Person" "_label" "Dupont, Jean"}]}))))))
        real   (var-get #'convert/exporters)
        r      (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "edt")))]
    (with-redefs [convert/exporters (update-in real [:linked-art :render] (fn [render] (comp credit render)))]
      (let [a (audit :linked-art r)]
        (is (= ["Dupont, Jean"] (map :value (:misattributed a))))
        (is (= :flagged (fidelity/verdict a)))))))

(def ^:private intermarc-translated
  "An INTERMARC record: an author in the 100 main entry, a translator in a 700
   added entry, which the INTERMARC floor does not lift."
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       "<mxc:datafield tag=\"100\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"a\">Lancillotti</mxc:subfield><mxc:subfield code=\"m\">Carlo</mxc:subfield><mxc:subfield code=\"4\">0070</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">De Brandende salamender</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"700\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"a\">Leeuw</mxc:subfield><mxc:subfield code=\"m\">Jacob</mxc:subfield><mxc:subfield code=\"4\">0680</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(deftest the-audit-reads-the-source-for-an-agent-the-floor-does-not-hold
  ;; campaign E1 (review of 2026-12-20): 203 BnF INTERMARC records flagged in
  ;; RDF, their 700 translator rightly creating the Expression
  (let [r (first (:records (convert/to-wemi :intermarc {} intermarc-translated)))]
    (testing "the translator of a 700 the floor does not lift creates the Expression"
      (is (contains? (creations r) [:F28_Expression_Creation "Leeuw, Jacob" :asserted])))
    (testing "and the audit finds that creation justified"
      (doseq [to [:ntriples :crm :linked-art]]
        (let [a (audit to r)]
          (is (empty? (:misattributed a)) (str to))
          (is (= :faithful (fidelity/verdict a)) (str to)))))))

;; --- a creator's relator Palomar reads, or cannot (ADR 0072) ------------------

(deftest a-main-entry-composer-or-artist-creates-as-an-author-does
  ;; campaign E1 (review of 2026-12-20): with `aut` and `cre` alone, a
  ;; composer or an artist in a main entry created nothing
  (doseq [code ["cmp" "art" "ctg" "pht"]]
    (testing code
      (is (= #{[:F28_Expression_Creation "Dupont, Jean" :asserted]}
             (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" code))))))))
  (testing "an illustrator in a main entry contributed to the Expression: no creation"
    (is (= #{} (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "ill")))))))
  (testing "nor does an engraver or a printmaker, who make a printing surface (RDA names neither a creator of the Work)"
    (doseq [code ["egr" "prm"]]
      (is (= #{} (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" code))))) code))))

(defn- bnf-record
  "A BnF record in `fmt` (\"UNIMARC\" or \"INTERMARC\"), as the SRU serves
   it, with `fields` (`mxc-field`)."
  [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbu2\" type=\"Bibliographic\">"
       "<mxc:leader>     ckm  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFu2</mxc:controlfield>"
       (apply str fields)
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- mxc-field [tag & subfields]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"|\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- unimarc-main-entry
  "A UNIMARC record: one person in the 700 main entry, with function `code`."
  [code]
  (bnf-record "UNIMARC"
              (mxc-field "200" "a" "La Crieuse de balets")
              (mxc-field "700" "a" "Bonnart" "b" "Jean-Baptiste" "4" code)))

(defn- intermarc-main-entry
  "An INTERMARC record: one person in the 100 main entry, with function `code`."
  [code]
  (bnf-record "INTERMARC"
              (mxc-field "100" "a" "Bonnart" "m" "Jean-Baptiste" "4" code)
              (mxc-field "245" "a" "La Crieuse de balets")))

(defn- bnf-pivot [from src] (first (:records (convert/to-wemi from {} src))))

(deftest a-main-entry-in-another-scheme-is-a-presumed-author
  ;; campaign E1 (review of 2026-12-20): a BnF main entry whose code Palomar
  ;; does not read created nothing (UNIMARC creators in role in N-Triples:
  ;; 98.7 % on 2026-12-17, 0.3 % after C2). 330, "Auteur présumé", is a
  ;; code the function-code table leaves unread (ADR 0073)
  (let [r  (bnf-pivot :unimarc (unimarc-main-entry "330"))
        nm (some #(when (= :canon/agent (:predicate %)) (when (string? (:value %)) (:value %))) (:assertions r))]
    (testing "its relator stays in its scheme"
      (is (some #(and (= :canon/relator (:predicate %)) (= "unimarc:330" (:value %))) (:assertions r))))
    (testing "it carries out the authors' creation, proposed"
      (is (= #{[:F28_Expression_Creation "Bonnart, Jean-Baptiste" :proposed]} (creations r))))
    (testing "the published RDF states no creation; the proposals hold it, and the audit admits it"
      (let [facts (:output (convert/export-records :ntriples [r] {:with-proposals? false}))
            props (:output (convert/export-records :ntriples [r] {:with-proposals? true}))]
        (is (not (str/includes? facts "P14_carried_out_by")))
        (is (str/includes? facts "P141_assigned") "the record assigns him the resource, as its presumed author (ADR 0199)")
        (is (str/includes? props "P14_carried_out_by")))
      (doseq [to [:ntriples :crm :linked-art]]
        (let [a (audit to r)]
          (is (empty? (:misattributed a)) (str to))
          (is (= :faithful (fidelity/verdict a)) (str to)))))
    (testing "Linked Art states no uncertain creation, and attributes the resource to him in that function"
      (let [doc (json/read-str (:output (convert/export-records :linked-art [r] {})))]
        (is (nil? (get doc "created_by")))
        (is (= [["330" [nm]]]
               (for [a (get doc "attributed_by")] [(get a "_label") (map #(get % "_label") (get a "assigned"))])))))))

;; --- the BnF's function codes, read through the published lists (ADR 0073) ---

(deftest a-bnf-function-code-is-read-as-its-marc21-relator
  ;; ADR 0072 left every BnF code but the author's and the translator's
  ;; unread: a score's composer and a map's cartographer were presumed
  ;; authors, their creation a proposal
  (testing "a UNIMARC composer (230) and an INTERMARC composer (0220) or cartographer (0150) create, stated"
    (is (= #{[:F28_Expression_Creation "Bonnart, Jean-Baptiste" :asserted]}
           (creations (bnf-pivot :unimarc (unimarc-main-entry "230")))))
    (doseq [code ["0220" "0150"]]
      (is (= #{[:F28_Expression_Creation "Bonnart, Jean-Baptiste" :asserted]}
             (creations (bnf-pivot :intermarc (intermarc-main-entry code)))) code)))
  (testing "an engraver (UNIMARC 350, INTERMARC 0410) is read as one, egr, and creates nothing"
    (doseq [[from src] [[:unimarc (unimarc-main-entry "350")] [:intermarc (intermarc-main-entry "0410")]]]
      (let [r (bnf-pivot from src)]
        (is (some #(and (= :canon/relator (:predicate %)) (= "egr" (:value %))) (:assertions r)) (str from))
        (is (= #{} (creations r)) (str from))
        (is (= :faithful (fidelity/verdict (audit :ntriples r))) (str from)))))
  (testing "a code the BnF qualifies as presumed (0071, Auteur présumé du texte) stays unread: a presumed author"
    (let [r (bnf-pivot :intermarc (intermarc-main-entry "0071"))]
      (is (some #(and (= :canon/relator (:predicate %)) (= "intermarc:0071" (:value %))) (:assertions r)))
      (is (= #{[:F28_Expression_Creation "Bonnart, Jean-Baptiste" :proposed]} (creations r)))))
  (testing "MARC21 writes the engraver's relator it now reads"
    (let [out (convert/export-records :marc21 [(bnf-pivot :unimarc (unimarc-main-entry "350"))] {})]
      (is (str/includes? (:output out) "<subfield code=\"4\">egr</subfield>"))
      (is (not-any? #(str/includes? (str (:message %)) "not a MARC21 relator code") (:loss out))))))
