(ns palomar.plugins.subjects-test
  "A subject is an indexing assertion on the canonical floor (ADR 0075): its
   heading on `:canon/subject`, qualified by kind, relation, scheme, authority
   id, ordered subdivisions and indexing source, read from the MARC21,
   UNIMARC and INTERMARC subject fields."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]
            [palomar.mentions :as mentions]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.model :as model]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">s1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- unimarc [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbs1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFs1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str (for [[tag ind1 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- pivot [from src] (first (:records (convert/to-wemi from {} src))))

(defn- subjects
  "The record's subjects: heading -> its coords (a subdivision as
   `[order kind text]`, in order; a relator-like coord as its value)."
  [r]
  (let [live (remove model/out-of-force? (:assertions r))
        frag (into {} (keep #(when (and (= :canon/subject (:predicate %)) (string? (:value %))) [(:subject %) (:value %)])) live)]
    (reduce (fn [m a]
              (if-let [h (and (not= :canon/subject (:predicate a)) (frag (:subject a)))]
                (if (= :canon/subject-subdivision (:predicate a))
                  (update-in m [h :subdivisions] (fnil conj []) (let [f (:value/fields (:value a))] [(:order f) (:kind f) (:text f)]))
                  (assoc-in m [h (:predicate a)] (:value a)))
                m))
            (into {} (map (fn [h] [h {}])) (vals frag))
            live)))

(deftest a-marc21-subject-is-a-qualified-heading-on-the-floor
  (let [r  (pivot :marc21 (marcxml (field "650" " " "0" "a" "France" "x" "History" "y" "1789-1799."
                                          "0" "http://id.loc.gov/authorities/subjects/sh85051403")))
        s  (get (subjects r) "France -- History -- 1789-1799.")]
    (testing "the heading is one string, its subdivisions after its main part"
      (is (some? s) (pr-str (subjects r))))
    (testing "its kind, relation, scheme (second indicator) and authority id"
      (is (= :topic (:canon/subject-kind s)))
      (is (= :about (:canon/subject-relation s)))
      (is (= "lcsh" (:canon/subject-scheme s)))
      (is (= "http://id.loc.gov/authorities/subjects/sh85051403" (:canon/subject-id s))))
    (testing "its subdivisions, ordered, each with its kind"
      (is (= [[1 :topic "History"] [2 :period "1789-1799."]] (sort (:subdivisions s)))))
    (testing "asserted, evidenced by its field"
      (let [as (filter #(= :canon/subject (:predicate %)) (:assertions r))]
        (is (every? #(= :asserted (:status %)) as))
        (is (some #(seq (model/evidence-of %)) as))))))

(deftest each-marc21-subject-field-gives-its-kind-and-scheme
  (let [r (pivot :marc21 (marcxml (field "600" "1" "7" "a" "Hugo, Victor," "d" "1802-1885" "v" "Correspondence." "2" "gnd" "0" "(DE-588)118554727")
                                  (field "600" "3" "0" "a" "Bourbon, House of.")
                                  (field "610" "2" "0" "a" "Bibliothèque nationale (France)")
                                  (field "611" "2" "0" "a" "Congrès de Vienne" "d" "(1814-1815)")
                                  (field "630" "0" "0" "a" "Bible." "p" "Genesis")
                                  (field "648" " " "7" "a" "1900-1999" "2" "fast")
                                  (field "651" " " "0" "a" "Paris (France)")
                                  (field "653" " " "1" "a" "Dupont, Jean")
                                  (field "653" " " " " "a" "Kupferstich")
                                  (field "655" " " "7" "a" "Detective and mystery fiction." "2" "lcgft")
                                  (field "650" " " "4" "a" "Engraving" "5" "DLC")))
        s (subjects r)]
    (is (= {"Hugo, Victor, 1802-1885 -- Correspondence."           [:person :about "gnd" "(DE-588)118554727"]
            "Bourbon, House of."                                     [:family :about "lcsh" nil]
            "Bibliothèque nationale (France)"                        [:corporate :about "lcsh" nil]
            "Congrès de Vienne (1814-1815)"                          [:meeting :about "lcsh" nil]
            "Bible. Genesis"                                         [:work :about "lcsh" nil]
            "1900-1999"                                              [:period :about "fast" nil]
            "Paris (France)"                                         [:place :about "lcsh" nil]
            "Dupont, Jean"                                           [:person :index-term nil nil]
            "Kupferstich"                                            [:term :index-term nil nil]
            "Detective and mystery fiction."                         [:genre :form "lcgft" nil]
            "Engraving"                                              [:topic :about nil nil]}
           (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id) c)]))))
    (testing "the indexing agency ($5) when the source states it"
      (is (= "DLC" (get-in s ["Engraving" :canon/subject-source]))))))

(deftest a-unimarc-subject-is-a-qualified-heading-on-the-floor
  (let [r (pivot :unimarc (unimarc ["606" " " "3" "11933281" "a" "Gravure" "y" "France" "z" "17e siècle" "2" "rameau"]
                                   ["600" "|" "3" "11907966" "a" "Hugo" "b" "Victor" "f" "1802-1885" "2" "rameau"]
                                   ["601" "1" "a" "Congrès de Vienne" "2" "rameau"]
                                   ["607" " " "a" "Paris (France)" "x" "Histoire" "2" "rameau"]
                                   ["608" " " "a" "Estampes" "z" "17e siècle" "2" "rameau"]
                                   ["610" "0" "a" "gravure sur cuivre"]))
        s (subjects r)]
    (is (= {"Gravure -- France -- 17e siècle"  [:topic :about "rameau" "11933281"]
            "Hugo, Victor, 1802-1885"          [:person :about "rameau" "11907966"]
            "Congrès de Vienne"                [:meeting :about "rameau" nil]
            "Paris (France) -- Histoire"       [:place :about "rameau" nil]
            "Estampes -- 17e siècle"           [:genre :form "rameau" nil]
            "gravure sur cuivre"               [:term :index-term nil nil]}
           (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id) c)]))))
    (testing "UNIMARC's $y is a place and its $z a period (not MARC21's)"
      (is (= [[1 :place "France"] [2 :period "17e siècle"]] (sort (get-in s ["Gravure -- France -- 17e siècle" :subdivisions])))))))

(deftest a-subject-is-not-an-agent-of-the-record
  ;; ADR 0075, decision 8: a person or a body named as a subject never
  ;; becomes an agent occurrence
  (let [r (pivot :marc21 (marcxml (field "100" "1" " " "a" "Dupont, Jean")
                                  (field "600" "1" "0" "a" "Hugo, Victor")
                                  (field "610" "2" "0" "a" "Bibliothèque nationale (France)")))]
    (is (= ["Dupont, Jean"] (map :name (filter #(= :agent (:type %)) (mentions/mentions r)))))
    (is (= #{"Dupont, Jean"} (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))))))

(deftest a-record-with-no-subject-field-has-no-subject
  (let [r (pivot :marc21 (marcxml (field "500" " " " " "a" "A note.")))]
    (is (empty? (subjects r)))
    (is (not-any? #(str/starts-with? (str (:predicate %)) ":canon/subject") (:assertions r)))))

(def ^:private mods-subjects
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">"
       "<titleInfo><title>Le livre</title></titleInfo>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo>"
       "<subject authority=\"lcsh\" valueURI=\"http://id.loc.gov/authorities/subjects/sh85051403\">"
       "<geographic>France</geographic><topic>History</topic><temporal>1789-1799</temporal></subject>"
       "<subject authority=\"lcsh\"><name type=\"personal\"><namePart>Hugo, Victor</namePart><namePart type=\"date\">1802-1885</namePart></name><genre>Correspondence</genre></subject>"
       "<subject><topic>gravure sur cuivre</topic><cartographics><scale>1:25000</scale></cartographics></subject>"
       "<genre authority=\"lcgft\" valueURI=\"http://id.loc.gov/authorities/genreForms/gf2014026045\">Detective and mystery fiction</genre>"
       "</mods>"))

(deftest a-mods-subject-or-genre-is-a-qualified-heading-on-the-floor
  (let [r (pivot :mods mods-subjects)
        s (subjects r)]
    (is (= {"France -- History -- 1789-1799"   [:place :about "lcsh" "http://id.loc.gov/authorities/subjects/sh85051403"]
            "Hugo, Victor 1802-1885 -- Correspondence" [:person :about "lcsh" nil]
            "gravure sur cuivre"               [:topic :about nil nil]
            "Detective and mystery fiction"    [:genre :form "lcgft" "http://id.loc.gov/authorities/genreForms/gf2014026045"]}
           (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id) c)]))))
    (testing "the children after the first are its subdivisions, in order"
      (is (= [[1 :topic "History"] [2 :period "1789-1799"]] (sort (get-in s ["France -- History -- 1789-1799" :subdivisions]))))
      (is (= [[1 :form "Correspondence"]] (get-in s ["Hugo, Victor 1802-1885 -- Correspondence" :subdivisions]))))
    (testing "a child of a subject the floor does not read is reported, not dropped"
      (let [losses (:ingest (convert/to-wemi :mods {} mods-subjects))]
        (is (some #(str/includes? (str (:message %)) "cartographics") losses))
        (is (not-any? #(= :mods/subject (get-in % [:detail :loss/source-field])) losses))
        (is (not-any? #(= :mods/genre (get-in % [:detail :loss/source-field])) losses))))))

;; --- export (S4) --------------------------------------------------------------

(defn- coords-of [s]
  (into {} (for [[h c] s] [h (assoc (select-keys c [:canon/subject-kind :canon/subject-relation :canon/subject-scheme
                                                    :canon/subject-id :canon/subject-source])
                                    :subdivisions (sort (:subdivisions c)))])))

(defn- export [to r] (convert/export-records to [r] {}))

(def ^:private marc21-subjects
  (marcxml (field "600" "1" "7" "a" "Hugo, Victor," "d" "1802-1885" "v" "Correspondence." "2" "gnd" "0" "(DE-588)118554727")
           (field "600" "3" "0" "a" "Bourbon, House of.")
           (field "650" " " "0" "a" "France" "x" "History" "y" "1789-1799." "0" "http://id.loc.gov/authorities/subjects/sh85051403")
           (field "651" " " "4" "a" "Paris (France)" "5" "DLC")
           (field "655" " " "7" "a" "Detective and mystery fiction." "2" "lcgft")))

(deftest marc21-writes-each-subject-in-its-field-and-reads-it-back
  (let [r   (pivot :marc21 marc21-subjects)
        {out :output loss :loss} (export :marc21 r)]
    (testing "the field by kind, the scheme by the second indicator or $2, the subdivisions by kind"
      (is (str/includes? out "<datafield tag=\"650\" ind1=\" \" ind2=\"0\"><subfield code=\"a\">France</subfield><subfield code=\"x\">History</subfield><subfield code=\"y\">1789-1799.</subfield><subfield code=\"0\">http://id.loc.gov/authorities/subjects/sh85051403</subfield></datafield>") out)
      (is (str/includes? out "<datafield tag=\"600\" ind1=\"3\" ind2=\"0\"><subfield code=\"a\">Bourbon, House of.</subfield></datafield>"))
      (is (str/includes? out "<datafield tag=\"655\" ind1=\" \" ind2=\"7\"><subfield code=\"a\">Detective and mystery fiction.</subfield><subfield code=\"2\">lcgft</subfield></datafield>")))
    (testing "the round-trip keeps every subject and its coords"
      (is (= (coords-of (subjects r)) (coords-of (subjects (pivot :marc21 out))))))
    (testing "no subject field is reported dropped, no subject coord unwritten"
      (is (not-any? #(re-find #"^:?(marc21/f6|canon/subject)" (str (subs (str (get-in % [:detail :loss/source-field])) 1))) loss)
          (pr-str (map #(get-in % [:detail :loss/source-field]) loss))))))

(deftest a-unimarc-subject-is-written-to-marc21-with-its-scheme-in-2
  (let [r   (pivot :unimarc (unimarc ["606" " " "3" "11933281" "a" "Gravure" "y" "France" "z" "17e siècle" "2" "rameau"]
                                     ["608" " " "a" "Estampes" "2" "rameau"]))
        out (:output (export :marc21 r))]
    (is (str/includes? out "<datafield tag=\"650\" ind1=\" \" ind2=\"7\"><subfield code=\"a\">Gravure</subfield><subfield code=\"z\">France</subfield><subfield code=\"y\">17e siècle</subfield><subfield code=\"2\">ram</subfield><subfield code=\"0\">(FrPBN)11933281</subfield></datafield>") out)
    ;; RAMEAU's code in the LoC's list of subject term sources is ram, and a
    ;; number is after the code of its organization
    (is (= (update-vals (coords-of (subjects r)) #(cond-> (assoc % :canon/subject-scheme "ram")
                                                    (:canon/subject-id %) (update :canon/subject-id (partial str "(FrPBN)"))))
           (coords-of (subjects (pivot :marc21 out)))))))

(deftest mods-writes-each-subject-and-reads-it-back
  (let [r   (pivot :marc21 marc21-subjects)
        {out :output loss :loss} (export :mods r)
        back (pivot :mods out)]
    (testing "a subject's parts and attributes, a genre a top-level genre"
      (is (str/includes? out "<subject authority=\"lcsh\" valueURI=\"http://id.loc.gov/authorities/subjects/sh85051403\"><topic>France</topic><topic>History</topic><temporal>1789-1799.</temporal></subject>") out)
      (is (str/includes? out "<genre authority=\"lcgft\">Detective and mystery fiction.</genre>")))
    (testing "the round-trip keeps every subject and its coords but the indexing source and an id that is no URI"
      (is (= (update-vals (coords-of (subjects r))
                          #(cond-> (dissoc % :canon/subject-source)
                             (not (str/starts-with? (str (:canon/subject-id %)) "http")) (dissoc :canon/subject-id)))
             (coords-of (subjects back)))))
    (testing "the indexing source, which MODS has no place for, and an id that is no URI are reported"
      (is (some #(and (= :canon/subject-source (get-in % [:detail :loss/source-field]))
                      (= "DLC" (get-in % [:detail :loss/value]))) loss))
      (is (some #(and (= :canon/subject-id (get-in % [:detail :loss/source-field]))
                      (= "(DE-588)118554727" (get-in % [:detail :loss/value]))) loss)))
    (testing "no subject is reported unwritten"
      (is (not-any? #(#{:canon/subject :mods/subject :mods/genre} (get-in % [:detail :loss/source-field])) loss)))))

(deftest a-subject-a-target-cannot-place-is-reported
  (testing "a genre named as a subject (relation about), written as a 655, is read back as a form: its relation is reported"
    ;; MODS's type of resource is not read yet, so MARC 21 writes no record
    ;; from MODS (ADR 0081): the record's leader stands in for it here
    (let [r (pivot :mods (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>T</title></titleInfo>"
                              "<recordInfo><recordIdentifier>m2</recordIdentifier></recordInfo>"
                              "<subject><genre>Estampes</genre></subject></mods>"))
          r (update r :assertions conj {:subject (:id r) :predicate :marc21/leader :value "00000nam a2200000 i 4500"})
          {out :output loss :loss} (export :marc21 r)]
      (is (str/includes? out "tag=\"655\""))
      (is (some #(= :canon/subject-relation (get-in % [:detail :loss/source-field])) loss)))))

;; --- the re-import audit (S5) -------------------------------------------------

(defn- audit-of
  ([to src] (audit-of :marc21 to src))
  ([from to src]
   (fidelity/verdict (fidelity/audit {:from from :to to :source src :export {:with-proposals? false}
                                      :opts (if (= :dc from) {:record-id :rec/x} {})}))))

(defn- tampered [to f]
  (let [real (var-get #'convert/exporters)]
    (update-in real [to :render] (fn [render] (comp f render)))))

(deftest the-audit-finds-the-subjects-round-trip-faithful
  (testing "MARC21 and MODS write each subject in its field, or report what they do not"
    (is (= :faithful (audit-of :marc21 marc21-subjects)))
    (is (= :faithful (audit-of :mods marc21-subjects))))
  (testing "a UNIMARC record's subjects, written to MARC21"
    (is (= :faithful (audit-of :unimarc :marc21 (unimarc ["606" " " "3" "11933281" "a" "Gravure" "y" "France" "z" "17e siècle" "2" "rameau"]
                                                         ["608" " " "a" "Estampes" "z" "17e siècle" "2" "rameau"]))))))

(deftest the-audit-sees-a-subject-written-as-another-kind
  ;; a place written as a topic: the heading is in the output, under the
  ;; wrong kind
  (with-redefs [convert/exporters (tampered :marc21 #(str/replace % "tag=\"651\"" "tag=\"650\""))]
    (is (= :flagged (audit-of :marc21 marc21-subjects)))))

(deftest the-audit-sees-a-scheme-moved-to-another-subject
  (with-redefs [convert/exporters (tampered :marc21 #(-> % (str/replace ">gnd<" ">@@<") (str/replace ">lcgft<" ">gnd<") (str/replace ">@@<" ">lcgft<")))]
    (is (= :flagged (audit-of :marc21 marc21-subjects)))))

(deftest the-audit-sees-a-subdivision-of-another-kind
  ;; a period subdivision written as a place
  (with-redefs [convert/exporters (tampered :marc21 #(str/replace % "<subfield code=\"y\">1789-1799.</subfield>" "<subfield code=\"z\">1789-1799.</subfield>"))]
    (is (= :flagged (audit-of :marc21 marc21-subjects)))))

;; --- the RDF view (S6) --------------------------------------------------------

(def ^:private crm "http://www.cidoc-crm.org/cidoc-crm/")

(defn- triples-of [r]
  (set (map (fn [[s p o]] [(or (:iri s) s) (or (:iri p) p) (or (:iri o) (:lit o))]) (nt/parse (:output (export :ntriples r))))))

(deftest a-subject-is-what-the-record-s-expression-is-about
  (let [r   (pivot :marc21 marc21-subjects)
        ts  (triples-of r)
        sh  "http://id.loc.gov/authorities/subjects/sh85051403"
        about (fn [o] (some (fn [[_ p x]] (and (= (str crm "P129_is_about") p) (= o x))) ts))
        ;; a node's string hangs on the appellation it is identified by (ADR 0022)
        node  (fn [label] (let [a (some (fn [[s p o]] (when (and (= (str crm "P190_has_symbolic_content") p) (= label o)) s)) ts)]
                            (some (fn [[s p o]] (when (and (= (str crm "P1_is_identified_by") p) (= a o)) s)) ts)))]
    (testing "a subject with an authority IRI is that IRI's node, labelled with its heading"
      (is (about sh))
      (is (= sh (node "France -- History -- 1789-1799.")))
      (is (contains? ts [sh "http://www.w3.org/1999/02/22-rdf-syntax-ns#type" (str crm "E55_Type")])))
    (testing "one without is a node of the record, labelled with its heading"
      (let [n (node "Paris (France)")]
        (is (some? n))
        (is (about n))
        (is (contains? ts [n "http://www.w3.org/1999/02/22-rdf-syntax-ns#type" (str crm "E53_Place")]))))
    (testing "a form is the expression's type (P2)"
      (let [n (node "Detective and mystery fiction.")]
        (is (some (fn [[_ p o]] (and (= (str crm "P2_has_type") p) (= n o))) ts))))
    (testing "the subject is about the expression, the one the manifestation embodies"
      (let [expr (some (fn [[s p o]] (when (and (= (str crm "P129_is_about") p) (= sh o)) s)) ts)]
        (is (some (fn [[_ p o]] (and (str/ends-with? p "R4_embodies") (= expr o))) ts))))))

(deftest a-subject-in-rdf-is-no-agent
  ;; decision 8: a person named as a subject, even with an authority IRI,
  ;; is no identified agent and no Person node
  (let [r (pivot :marc21 (marcxml (field "600" "1" "0" "a" "Hugo, Victor" "0" "http://id.loc.gov/authorities/names/n79091479")))]
    (is (empty? (agents/identified r)))
    (is (not (contains? (triples-of r) ["http://id.loc.gov/authorities/names/n79091479" "http://www.w3.org/1999/02/22-rdf-syntax-ns#type" (str crm "E21_Person")])))))

(deftest the-rdf-view-reports-what-it-does-not-say-of-a-subject
  (let [r    (pivot :marc21 marc21-subjects)
        loss (:loss (export :ntriples r))
        lost (set (keep #(when (str/starts-with? (str (get-in % [:detail :loss/source-field])) ":canon/subject")
                           [(get-in % [:detail :loss/source-field]) (get-in % [:detail :loss/value])])
                        loss))]
    (is (not (contains? lost [:canon/subject-scheme "lcsh"])) "its scheme's authority document lists its node (ADR 0107)")
    (is (contains? lost [:canon/subject-subdivision "History"]))
    (is (not (contains? lost [:canon/subject-id "(DE-588)118554727"])) "an id that is no IRI identifies the node (ADR 0108)")
    (is (contains? lost [:canon/subject-kind "Hugo, Victor, 1802-1885 -- Correspondence."]) "a person is no class of the view")
    (is (not (contains? lost [:canon/subject-id "http://id.loc.gov/authorities/subjects/sh85051403"])))
    (is (not-any? #(= :canon/subject (get-in % [:detail :loss/source-field])) loss))
    (testing "and the audit finds the view faithful"
      (is (= :faithful (audit-of :ntriples marc21-subjects))))))

;; --- Linked Art (S6) ----------------------------------------------------------

(deftest linked-art-says-what-the-text-is-about-and-its-genre
  (let [r    (pivot :marc21 marc21-subjects)
        {out :output loss :loss} (export :linked-art r)
        doc  (some #(when (= "LinguisticObject" (get % "type")) %) (map json/read-str (str/split-lines out)))
        abt  (into {} (map (juxt #(get % "_label") identity)) (get doc "about"))
        cls  (into {} (map (juxt #(get % "_label") identity)) (get doc "classified_as"))]
    (testing "a subject the text is about is a reference of its kind, its IRI's or the record's node"
      (is (= {"id" "http://id.loc.gov/authorities/subjects/sh85051403" "type" "Type" "_label" "France -- History -- 1789-1799."}
             (abt "France -- History -- 1789-1799.")))
      (is (= "Place" (get-in abt ["Paris (France)" "type"])))
      ;; a heading with subdivisions is a concept, not its entry element's person (ADR 0123)
      (is (= "Type" (get-in abt ["Hugo, Victor, 1802-1885 -- Correspondence." "type"])))
      (is (= "Group" (get-in abt ["Bourbon, House of." "type"])))
      (is (every? #(get % "id") (vals abt))))
    (testing "a form classifies the text as a genre"
      (is (= [{"id" "http://vocab.getty.edu/aat/300435443" "type" "Type" "_label" "Genre"}]
             (get-in cls ["Detective and mystery fiction." "classified_as"]))))
    (testing "what a reference does not say is reported"
      (let [lost (set (keep #(when (str/starts-with? (str (get-in % [:detail :loss/source-field])) ":canon/subject")
                               [(get-in % [:detail :loss/source-field]) (get-in % [:detail :loss/value])])
                            loss))]
        (is (contains? lost [:canon/subject-scheme "lcsh"]))
        (is (contains? lost [:canon/subject-kind "Bourbon, House of."]) "a Group is a family, a body or a meeting")
        (is (not-any? #(#{:canon/subject :crm/P129_is_about :crm/P2_has_type} (get-in % [:detail :loss/source-field])) loss))))))

(deftest dublin-core-writes-each-subject-and-reports-what-it-cannot-say
  ;; campaign S5 (LoC): a subdivision written by DC for another field
  ;; ("Mississippi." as a place) was taken for the subject's, unreported
  (let [src  (marcxml (field "650" " " "0" "a" "Folk music" "z" "Mississippi.")
                      (field "655" " " "7" "a" "Fiddle tunes." "2" "lcgft")
                      (field "500" " " " " "a" "Mississippi."))
        {out :output loss :loss} (export :dc (pivot :marc21 src))
        lost (set (keep #(when (str/starts-with? (str (get-in % [:detail :loss/source-field])) ":canon/subject")
                           [(get-in % [:detail :loss/source-field]) (get-in % [:detail :loss/value])])
                        loss))]
    (testing "each subject is a dc:subject (ADR 0077), a form a dc:type (ADR 0087)"
      (is (str/includes? out "<dc:subject>Folk music -- Mississippi.</dc:subject>") out)
      (is (str/includes? out "<dc:type>Fiddle tunes.</dc:type>") out))
    (testing "what DC cannot say is reported per subject"
      (is (contains? lost [:canon/subject-subdivision "Mississippi."]))
      (is (contains? lost [:canon/subject-scheme "lcsh"]))
      (is (contains? lost [:canon/subject "Fiddle tunes."]))
      (is (not (contains? lost [:canon/subject-kind "Fiddle tunes."])))
      (is (not (contains? lost [:canon/subject "Folk music -- Mississippi."]))))
    (is (= :faithful (audit-of :dc src)))))

;; --- language and Dublin Core (ADR 0077) ---------------------------------------

(def ^:private dc-subjects
  (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\">"
       "<dc:title>Le climat</dc:title>"
       "<dc:subject xml:lang=\"en\">Climate change</dc:subject>"
       "<dc:subject xml:lang=\"fr\">Changement climatique</dc:subject>"
       "<dc:subject>[SDE.MCG]Environmental Sciences/Global Changes</dc:subject>"
       "<dcterms:subject>Glaciology</dcterms:subject>"
       "<dc:type>Journal articles</dc:type>"
       "</metadata>"))

(defn- dc-pivot [src] (first (:records (convert/to-wemi :dc {:record-id :rec/x} src))))

(defn- langs-of [s] (into {} (for [[h c] s] [h (:canon/lang c)])))

(deftest a-dublin-core-subject-is-a-term-with-its-language
  (let [r (dc-pivot dc-subjects)
        s (subjects r)]
    (is (= {"Climate change" [:term :about nil] "Changement climatique" [:term :about nil]
            "[SDE.MCG]Environmental Sciences/Global Changes" [:term :about nil] "Glaciology" [:term :about nil]}
           (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme) c)]))))
    (is (= {"Climate change" "en" "Changement climatique" "fr"
            "[SDE.MCG]Environmental Sciences/Global Changes" nil "Glaciology" nil}
           (langs-of s)))
    (testing "dc:subject is no longer reported unmodelled; dc:type, no form, still is"
      (let [losses (:ingest (convert/to-wemi :dc {:record-id :rec/x} dc-subjects))
            fields (set (map #(get-in % [:detail :loss/source-field]) losses))]
        (is (not (contains? fields :dc/subject)))
        (is (not (contains? fields :dcterms/subject)))
        (is (contains? fields :dc/type))))))

(deftest dublin-core-round-trips-a-subject-and-its-language
  (let [{out :output} (export :dc (dc-pivot dc-subjects))]
    (is (str/includes? out "<dc:subject xml:lang=\"en\">Climate change</dc:subject>") out)
    (is (= (langs-of (subjects (dc-pivot dc-subjects))) (langs-of (subjects (dc-pivot out)))))
    (is (= :faithful (audit-of :dc :dc dc-subjects)))))

(def ^:private mods-lang
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>T</title></titleInfo>"
       "<recordInfo><recordIdentifier>m3</recordIdentifier></recordInfo>"
       "<subject lang=\"ger\" authority=\"gnd\"><topic>Klimaänderung</topic></subject>"
       "<genre lang=\"eng\">Essays</genre></mods>"))

(deftest mods-reads-and-writes-a-subject-s-language
  (let [r (pivot :mods mods-lang)
        {out :output} (export :mods r)]
    (is (= {"Klimaänderung" "ger" "Essays" "eng"} (langs-of (subjects r))))
    (is (str/includes? out "lang=\"ger\"") out)
    (is (= (langs-of (subjects r)) (langs-of (subjects (pivot :mods out)))))
    (is (= :faithful (audit-of :mods :mods mods-lang)))))

(deftest a-target-that-cannot-say-a-subject-s-language-reports-it
  ;; (MARC 21 writes no record from Dublin Core, ADR 0081, and reports every
  ;; value lost: the subject's heading, its language with it)
  (let [r (dc-pivot dc-subjects)]
    (doseq [to [:linked-art]]
      (testing (name to)
        (is (some #(and (= :canon/lang (get-in % [:detail :loss/source-field]))
                        (= "en" (get-in % [:detail :loss/value])))
                  (:loss (export to r))))))
    (testing "the RDF view tags the subject's heading with its language"
      (is (str/includes? (:output (export :ntriples r)) "\"Climate change\"@en")))
    (doseq [to [:marc21 :mods :ntriples :linked-art]]
      (is (= :faithful (audit-of :dc to dc-subjects)) (name to)))))

(deftest a-subdivision-before-the-main-part-does-not-hide-the-subject
  ;; campaign S5 (BnF, FRBNF476473290000004): a 608 whose $z comes first
  ;; gave no subject, and its $a and $z were lost unreported
  (let [s (subjects (pivot :unimarc (unimarc ["608" " " "z" "18e siècle" "a" "Vues perspectives" "2" "frTICO"])))]
    (is (= {"Vues perspectives -- 18e siècle" [:genre :form "frTICO" [[1 :period "18e siècle"]]]}
           (into {} (for [[h c] s] [h [(:canon/subject-kind c) (:canon/subject-relation c) (:canon/subject-scheme c) (sort (:subdivisions c))]]))))))

(deftest mods-writes-only-a-uri-as-a-subject-s-value-uri
  ;; campaign S7 (BnF): a RAMEAU record number ($3) is no URI; of a
  ;; record of the BnF, the ARK it gives is (ADR 0274)
  (let [src (unimarc ["606" " " "3" "13557958" "a" "Messes (musique)" "2" "rameau"])
        {out :output loss :loss} (export :mods (pivot :unimarc src))]
    (is (str/includes? out "<subject authority=\"rameau\" valueURI=\"http://catalogue.bnf.fr/ark:/12148/cb13557958z\"><topic>Messes (musique)</topic></subject>") out)
    (is (not (str/includes? out "valueURI=\"13557958")))
    (is (not-any? #(= :canon/subject-id (get-in % [:detail :loss/source-field])) loss))
    (is (= :faithful (audit-of :unimarc :mods src)))))

;; --- INTERMARC (S8, ADR 0078) -------------------------------------------------

(defn- intermarc
  "An INTERMARC record, each field `[tag ind1 ind2 code value …]`."
  [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cbi1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFi1</mxc:controlfield>"
       "<mxc:datafield tag=\"245\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str (for [[tag ind1 ind2 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private coded-17th "+* 1601......- 1700......+:XVIIe siècle:")

(def ^:private intermarc-subjects
  (intermarc ["606" " " " " "3" "11933281" "a" "Gravure" "3" "11931476" "y" "France" "3" "11975998" "z" coded-17th "zz" "1601 1700"]
             ["600" " " " " "3" "11907966" "a" "Louis" "u" "16" "h" "XVI" "d" "1754-1793" "e" "roi de France"]
             ["608" " " " " "3" "11933071" "a" "Clarinette" "o" "Musique de" "g" "clarinettes (2)" "z" coded-17th "x" "Parties" "g" "musique"]
             ["606" "1" " " "3" "11931234" "a" "Bustes" "g" "sculpture" "s" "antiques" "n" "f. 3"]
             ["610" " " " " "3" "12045373" "a" "Church of England" "3" "11934689" "x" "Liturgie"]
             ["607" " " " " "3" "11938110" "a" "France" "z" "+* 1643......- 1715......+:1643-1715:" "g" "Louis XIV"]
             ["607" " " " " "3" "11964673" "a" "Tibre" "g" "Italie" "g" "cours d'eau" "x" "Dans l'art"]
             ["605" " " " " "3" "12030343" "a" "Le Tasse" "d" "1544-1595" "t" "Gerusalemme liberata"]
             ["641" " " " " "z" "18e siècle" "a" "Paysages"]
             ["646" " " " " "a" "Illustration"]
             ["647" " " " " "a" "Carte"]
             ["617" " " " " "3" "15213245" "a" "Seine" "c" "France" "g" "cours d'eau"]
             ["616" " " " " "3" "15224031" "a" "Cartouches" "g" "ornement"]
             ["619" " " "6" "a" "Décapitation" "x" "Aspect symbolique" "z" "HL"]
             ["619" " " "7" "a" "Strasbourg" "g" "France" "z" "HL"]
             ["619" " " "0" "a" "Du Four" "z" "17e siècle"]
             ["619" " " " " "a" "Aides" "2" "GMB_BNU"]
             ["690" " " " " "a" "Histoire"]
             ["691" " " " " "w" "....b.fre." "h" "1020105" "a" "Les événements de la Révolution"]
             ["676" " " " " "3" "14629829" "i" "610.5" "v" "23"]
             ["680" "6" " " "a" "700"]
             ["621" " " " " "u" "1680"]))

(deftest an-intermarc-subject-is-read-as-the-bnf-documents-it
  (let [s (subjects (pivot :intermarc intermarc-subjects))
        coords (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id :canon/subject-source) c)]))]
    (testing "each subject field, its kind, relation, scheme (the BnF's own UNIMARC's) and authority number"
      (is (= {"Gravure -- France -- XVIIe siècle"                          [:topic :about "rameau" nil nil]
              "Louis, XVI, 1754-1793, roi de France"                       [:person :about "rameau" "11907966" nil]
              "Clarinette, Musique de (clarinettes (2)) -- XVIIe siècle -- Parties (musique)" [:genre :form "rameau" "11933071" nil]
              "Bustes (sculpture) antiques"                                [:topic :about "rameau" "11931234" nil]
              "Church of England -- Liturgie"                              [:corporate :about "rameau" nil nil]
              "France -- 1643-1715 (Louis XIV)"                            [:place :about "rameau" "11938110" nil]
              "Le Tasse, 1544-1595, Gerusalemme liberata"                  [:work :about "rameau" "12030343" nil]
              "Tibre (Italie ; cours d'eau) -- Dans l'art"                 [:place :about "rameau" "11964673" nil]
              "Paysages -- 18e siècle"                                     [:genre :form "frTICO" nil nil]
              "Illustration"                                               [:genre :form "frTICO" nil nil]
              "Carte"                                                      [:genre :form "frTCP" nil nil]
              "Seine, France (cours d'eau)"                                [:place :about nil "15213245" nil]
              "Cartouches (ornement)"                                      [:topic :about nil "15224031" nil]
              "Décapitation -- Aspect symbolique (HL)"                     [:topic :index-term nil nil nil]
              "Strasbourg (France) (HL)"                                   [:place :index-term nil nil nil]
              "Du Four -- 17e siècle"                                      [:person :index-term nil nil nil]
              "Aides"                                                      [:term :index-term nil nil "GMB_BNU"]}
             coords)))
    (testing "a subdivision is an element of its own, its kind by its code; a coded date gives its label"
      (is (= [[1 :place "France"] [2 :period "XVIIe siècle"]] (sort (get-in s ["Gravure -- France -- XVIIe siècle" :subdivisions]))))
      (is (= [[1 :period "XVIIe siècle"] [2 :topic "Parties (musique)"]]
             (sort (get-in s ["Clarinette, Musique de (clarinettes (2)) -- XVIIe siècle -- Parties (musique)" :subdivisions])))))
    (testing "an uncontrolled term's $z is a period when it is a date"
      (is (= [[1 :period "17e siècle"]] (get-in s ["Du Four -- 17e siècle" :subdivisions]))))))

(deftest an-undated-619-z-follows-its-heading
  ;; the BnF says a 619 $z is the term's source or a chronological subdivision;
  ;; undated, it is the mark of the former catalogue, which its own UNIMARC 610 of
  ;; the same records has after the term
  (let [src (intermarc ["619" " " " " "a" "Pierres gravées" "z" "Antiquité"]
                       ["619" " " "6" "a" "Décapitation" "z" "HL"]
                       ;; a mark alone is no term
                       ["619" " " " " "z" "GMB"])
        r   (pivot :intermarc src)
        s   (subjects r)]
    (is (= {"Pierres gravées (Antiquité)" nil "Décapitation (HL)" nil} (update-vals s :canon/subject-source)))
    (is (not-any? #(and (= :import (dx/loss-edge %)) (= :intermarc/f619_z (dx/loss-source-field %))) (dx/losses (:diagnostics r))))
    (is (= :faithful (audit-of :intermarc :marc21 src)))
    (is (= :faithful (audit-of :intermarc :mods src)))))

(deftest an-intermarc-subject-is-what-the-record-s-expression-is-about
  (let [r  (pivot :intermarc intermarc-subjects)
        ts (triples-of r)
        about (set (keep (fn [[_ p o]] (when (= (str crm "P129_is_about") p) o)) ts))
        typed (set (keep (fn [[_ p o]] (when (= (str crm "P2_has_type") p) o)) ts))
        names (into {} (for [[s p o] ts :when (= (str crm "P1_is_identified_by") p) [s2 p2 o2] ts :when (and (= s2 o) (= (str crm "P190_has_symbolic_content") p2))] [s o2]))
        named? (fn [n labels] (contains? labels (names n)))]
    (testing "about nine headings, with the four elements of a heading that have a number of their own"
      (is (= 9 (count about))))
    (testing "the four forms, of vocabularies of no stated level, and the four terms of a 619: applied to the resource, no type of its text"
      (is (= 8 (count (filter (fn [[_ p]] (= (str crm "P67i_is_referred_to_by") p))
                              (filter (fn [[_ _ o]] (and (string? o) (some (fn [[s p t]] (and (= s o) (= (str crm "P2_has_type") p) (named? t #{"Index Term" "Genre or Form Term"}))) ts))) ts)))))
      (is (= 2 (count (filter #(named? % #{"Index Term" "Genre or Form Term"}) typed)))))))

(deftest the-audit-finds-an-intermarc-record-s-subjects-carried-or-reported
  (is (= :faithful (audit-of :intermarc :marc21 intermarc-subjects)))
  (is (= :faithful (audit-of :intermarc :mods intermarc-subjects))))

(deftest a-heading-whose-main-part-is-already-joined-is-seen-written
  ;; a 619 whose $a is a whole chain, then a period: the export writes the
  ;; chain as its main part and the period as a subdivision
  (let [src (intermarc ["619" " " " " "a" "Eglises protestantes -- Cantiques" "z" "17e siècle"])]
    (is (= :faithful (audit-of :intermarc :marc21 src)))
    (is (= :faithful (audit-of :intermarc :mods src)))))
