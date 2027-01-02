(ns palomar.written-role-test
  "A coded function that does not assert creation wins over the field (ADR
   0119): a 100 whose every function says it made none of the content (an
   editor, a translator) or that its part is presumed or alleged (a BnF
   presumed author) is written a contributor by Dublin Core and MODS, and
   the change is reported; the floor and MARC21 keep the field's role. A BnF
   record's main entry is the creator there whatever its function, as the
   BnF's own Dublin Core writes it (ADR 0191)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.marc-source :as s]
            [palomar.plugins.agents :as agents]))

(defn- marc [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">w1</controlfield>"
       (apply str fields) "</record></collection>"))

(defn- df [tag i1 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" i1 "\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- rec [src] (first (:records (convert/to-wemi :marc21 {} src))))

(def ^:private editor (marc (df "100" "1" "a" "Bacilly, Bertrand de" "4" "edt") (df "245" "1" "a" "Airs")))

(deftest the-rule
  (is (agents/creation-unasserted? :creator ["edt"]))
  (is (agents/creation-unasserted? :creator ["edt" "trl"]))
  (is (not (agents/creation-unasserted? :creator ["edt" "aut"])) "an author too")
  (is (agents/creation-unasserted? :creator ["egr"]) "an engraver is no author (ADR 0153)")
  (is (agents/creation-unasserted? :creator ["ill"]) "nor an illustrator")
  (is (not (agents/creation-unasserted? :creator ["cmp"])) "a composer is one")
  (is (agents/creation-unasserted? :creator ["unimarc:999"]) "a code Palomar cannot read states a function, which may be no author's (ADR 0180)")
  (is (not (agents/creation-unasserted? :creator [])) "no function coded: the field says")
  (is (not (agents/creation-unasserted? :contributor ["edt"])))
  (is (agents/creation-unasserted? :creator ["intermarc:0071"]) "a presumed author of the text")
  (is (agents/creation-unasserted? :creator ["unimarc:330" "edt"]))
  (is (agents/creation-unasserted? :creator ["intermarc:0071" "intermarc:0550"]) "a presumed author is stated a creator nowhere")
  (is (agents/presumed-author? :creator ["intermarc:0071" "intermarc:0550"]))
  (is (not (agents/presumed-author? :creator ["intermarc:0550"])) "a function not read presumes nothing")
  (is (not (agents/presumed-author? :creator ["intermarc:0411"])) "nor does a presumed engraver presume an author")
  (is (not (agents/presumed-author? :contributor ["intermarc:0071"]))))

(deftest a-main-entry-of-an-editor-is-written-a-contributor
  (let [r (rec editor)]
    (testing "the floor keeps the field's role (ADR 0071)"
      (is (= [:creator] (map :role (agents/occurrences r)))))
    (testing "Dublin Core: dc:contributor, the change reported"
      (let [{:keys [output loss]} (convert/export-records :dc [r] {})]
        (is (str/includes? output "<dc:contributor>Bacilly, Bertrand de</dc:contributor>") output)
        (is (not (str/includes? output "<dc:creator>")) output)
        (is (some #(str/includes? (str (:message %)) "writes it as a contributor") loss))))
    (testing "MODS: no creator role term next to the editor's code"
      (let [out (:output (convert/export-records :mods [r] {}))]
        (is (not (str/includes? out ">creator</roleTerm>")) out)
        (is (str/includes? out "<roleTerm type=\"code\" authority=\"marcrelator\">edt</roleTerm>") out)))
    (testing "MARC21 keeps the 100"
      (is (re-find #"tag=\"100\"[^\n]*Bacilly" (:output (convert/export-records :marc21 [r] {})))))
    (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
      (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to)))))

(deftest an-author-stays-a-creator
  (doseq [rels [["aut"] ["edt" "aut"] ["cmp"] []]]
    (let [r (rec (marc (apply df "100" "1" "a" "Hugo, Victor" (mapcat (fn [c] ["4" c]) rels)) (df "245" "1" "a" "Odes")))]
      (is (str/includes? (:output (convert/export-records :dc [r] {})) "<dc:creator>Hugo, Victor</dc:creator>") (pr-str rels)))))

(defn- as-creator
  "The audit's verdict of a `to` output of `r` that writes every name a creator."
  [to r]
  (let [f (case to
            :dc   #(str/replace % "dc:contributor" "dc:creator")
            :mods #(str/replace % #"<name([^>]*)>(.*?)</name>" "<name$1>$2<role><roleTerm type=\"text\">creator</roleTerm></role></name>"))]
    (with-redefs [palomar.convert/exporters
                  (update-in (var-get #'palomar.convert/exporters) [to :render] (fn [g] (comp f g)))]
      (fid/audit-record to r [] {:with-proposals? false}))))

(deftest an-output-that-writes-a-main-entry-of-no-author-a-creator-is-flagged
  (testing "the record codes no authorship of the name: written a creator, the output asserts a creation the record does not (ADR 0163)"
    (doseq [[rels nm] [[["edt"] "Bacilly, Bertrand de"] [["pbl"] "J.F. Jarvis"] [["egr"] "Michelin, Jules"]]
            to [:dc :mods]]
      (let [r (rec (marc (apply df "100" "1" "a" nm (mapcat (fn [c] ["4" c]) rels)) (df "245" "1" "a" "Airs")))
            a (as-creator to r)]
        (is (= :flagged (fid/verdict a)) (str (name to) " " rels))
        (is (some #(= :creator (:role %)) (get-in a [:roles :unaccounted])) (pr-str (:roles a))))))
  (testing "an author written a creator stays faithful"
    (doseq [to [:dc :mods]]
      (is (= :faithful (fid/verdict (as-creator to (rec (marc (df "100" "1" "a" "Hugo, Victor" "4" "aut") (df "245" "1" "a" "Odes"))))))))))

(defn- intermarc-of [function]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"InterMARC\" id=\"ark:/12148/cb30000001x\" type=\"Bibliographic\">"
       "<mxc:leader>00374n6 m 22000271h 45a </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF300000010000003</mxc:controlfield>"
       "<mxc:datafield tag=\"100\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"a\">Maréchal</mxc:subfield>"
       "<mxc:subfield code=\"m\">Sylvain</mxc:subfield><mxc:subfield code=\"4\">" function "</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"245\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"a\">Almanach</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(deftest a-bnf-main-entry-of-a-presumed-author-is-a-contributor
  (testing "INTERMARC 0071, Auteur présumé du texte: the BnF's own Dublin Core writes a contributor (ADR 0119, 0224)"
    (let [r   (first (:records (convert/to-wemi :intermarc {} (intermarc-of "0071"))))
          out (:output (convert/export-records :dc [r] {}))]
      (is (str/includes? out "<dc:contributor>Maréchal, Sylvain</dc:contributor>") out)
      (is (not (str/includes? out "<dc:creator>")) out)
      (doseq [to [:dc :mods :linked-art]]
        (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to)))))
  (testing "INTERMARC 0070, Auteur du texte, stays a creator"
    (let [r (first (:records (convert/to-wemi :intermarc {} (intermarc-of "0070"))))]
      (is (str/includes? (:output (convert/export-records :dc [r] {})) "<dc:creator>Maréchal, Sylvain</dc:creator>")))))

(deftest a-bnf-main-entry-of-a-function-palomar-cannot-read-is-the-creator-and-makes-no-work
  (testing "INTERMARC 0550, a preface writer (ADR 0180): the function may be no author's, so the graph names no creator; Dublin Core and MODS name the main entry (ADR 0191)"
    (let [r (first (:records (convert/to-wemi :intermarc {} (intermarc-of "0550"))))]
      (is (= [:creator] (map :role (agents/occurrences r))) "the floor keeps the field's role")
      (is (= ["intermarc:0550"] (:relators (first (agents/occurrences r)))) "and the function")
      (doseq [to [:dc :mods] :let [{:keys [output loss]} (convert/export-records to [r] {})]]
        (is (re-find (if (= :dc to) #"<dc:creator>Maréchal" #"Maréchal, Sylvain</namePart><role><roleTerm[^>]*>creator<") output) (str (name to) output))
        (is (not-any? #(str/includes? (str (:message %)) "writes it as a contributor") loss) (name to))
        (if (= :dc to)
          (is (some #(re-find #"0550|:canon/relator" (str (:message %))) loss) "the function is reported")
          (is (str/includes? output "<roleTerm type=\"text\">Préfacier</roleTerm>") "the function is said by its name (ADR 0270)")))
      (doseq [p? [false true]
              :let [nt (:output (convert/export-records :ntriples [r] {:with-proposals? p?}))]]
        (is (not (re-find #"F2[78]_[A-Za-z_]+\.[0-9a-f]+> <[^>]*P14_carried_out_by" nt))
            "no creation, not even proposed")
        (is (str/includes? nt "P14_carried_out_by") "a part of it, in the function (ADR 0199)"))
      (let [created (get (json/read-str (:output (convert/export-records :linked-art [r] {}))) "created_by")]
        (is (nil? (get created "carried_out_by")))
        (is (= ["Préfacier"] (for [p (get created "part") t (get p "classified_as")] (get t "_label")))))
      (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
        (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to))))))

(def ^:private illustrator
  (marc (df "100" "1" "a" "Roe, Richard," "4" "ill") (df "245" "1" "a" "Pictures /")
        (df "700" "1" "a" "Poe, Edgar Allan," "d" "1809-1849," "e" "author.")))

(deftest a-main-entry-that-is-no-author-is-a-creator-in-no-target
  (testing "ADR 0153: Dublin Core, MODS, Linked Art and the graph agree that an illustrator's 100 is no creator"
    (let [r (rec illustrator)]
      (let [{:keys [output loss]} (convert/export-records :dc [r] {})]
        (is (str/includes? output "<dc:contributor>Roe, Richard,</dc:contributor>") output)
        (is (not (str/includes? output "<dc:creator>Roe")) output)
        (is (some #(str/includes? (str (:message %)) "writes it as a contributor") loss)))
      (let [out (:output (convert/export-records :mods [r] {}))]
        (is (not (re-find #"Roe[\s\S]*?>creator</roleTerm>[\s\S]*?</name>" (first (str/split out #"Poe")))) out))
      (let [docs    (map json/read-str (str/split-lines (:output (convert/export-records :linked-art [r] {}))))
            creates (for [d docs e (cons d (get d "used_for")) a (get-in e ["created_by" "carried_out_by"])] (get a "_label"))]
        (is (not-any? #{"Roe, Richard"} creates) "its illustrator has a part in the creation, and carries it not out"))
      (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
        (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to))))))

(deftest a-bnf-main-entry-written-a-contributor-is-flagged
  (testing "ADR 0191: the audit holds Dublin Core and MODS to the creator, whatever its function"
    (let [r (first (:records (convert/to-wemi :intermarc {} (intermarc-of "0550"))))
          mutate {:dc   #(str/replace % "dc:creator" "dc:contributor")
                  :mods #(str/replace % #"<role><roleTerm[^>]*>creator</roleTerm></role>" "")}]
      (doseq [[to f] mutate]
        (with-redefs [palomar.convert/exporters
                      (update-in (var-get #'palomar.convert/exporters) [to :render] (fn [g] (comp f g)))]
          (is (= :flagged (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to)))))))

(deftest a-function-with-no-relator-code-is-named-in-the-bnfs-words
  (doseq [[from r label] [[:intermarc (s/intermarc ["245 1" "a" "T"] ["701  " "a" "Davis" "m" "Miles" "4" "1470"]) "Trompette"]
                          [:intermarc (s/intermarc ["245 1" "a" "T"] ["701  " "a" "Davis" "m" "Miles" "4" "1420"]) "Clarinette"]
                          [:intermarc (s/intermarc ["245 1" "a" "T"] ["700  " "a" "Davis" "m" "Miles" "4" "0730"]) "Transcripteur"]
                          [:unimarc (s/unimarc ["200 1" "a" "T"] ["702 1" "a" "Davis" "b" "Miles" "4" "545" "4" "btr"]) "Trompette"]
                          [:unimarc (s/unimarc ["200 1" "a" "T"] ["702 1" "a" "Davis" "b" "Miles" "4" "wcl"]) "Clarinette"]]
          :let [r (s/record from r)]]
    (is (re-find (re-pattern (str "<subfield code=\"e\">" label "<")) (s/output :marc21 r)) label)
    (is (re-find (re-pattern (str ">" label "</roleTerm>")) (s/output :mods r)) label)
    (doseq [to [:marc21 :mods :dc :linked-art :ntriples]] (is (= :faithful (s/verdict to r)) [label to]))))
