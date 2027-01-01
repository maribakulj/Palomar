(ns palomar.plugins.ead-test
  "EAD finding aids (ADR 0039): one record per unit, read in either EAD
   namespace, with what is not read reported, and an archival view that keeps
   the hierarchy and mints no Work."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]
            [palomar.plugins.ead :as ead]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.marc21.archival :as archival]))

(def ^:private ead3 "test/fixtures/documentary/ead/ead3/ead3_multi_level_optimum.xml")
(def ^:private ead2002 "test/fixtures/documentary/ead/ead2002/tnah_ead_devoir_genero.xml")

(defn- canon [r p] (keep #(when (and (= p (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))

(deftest every-unit-is-a-record
  (let [{:keys [records diagnostics]} (ead/importer {} (slurp ead3))
        fonds (first records)]
    (is (= 6 (count records)) "the archdesc and its five components")
    (is (= "Lowell Thomas Papers" (some #(when (= :ead/unittitle (:predicate %)) (:value %)) (:assertions fonds))))
    (is (every? #(= (:id fonds) (some (fn [a] (when (= :ead/parent (:predicate a)) (:value a))) (:assertions %)))
                (filter #(re-matches #"d[0-9a-f]+-0-\d+" (name (:id %))) records))
        "a series names the fonds as its parent")
    (testing "what the importer does not read is reported"
      (is (contains? (set (map #(get-in % [:detail :loss/source-field]) diagnostics)) :ead/controlaccess)))
    (testing "each value says where it was read"
      (is (re-find #"archdesc'\]\[1\]/\*\[local-name\(\)='did'\]\[1\]/\*\[local-name\(\)='unittitle'\]"
                   (get-in (first (filter #(= :ead/unittitle (:predicate %)) (:assertions fonds)))
                           [:provenance :evidence 0 :selector :value]))))))

(deftest ead-2002-reads-too
  (let [{:keys [records]} (convert/to-wemi :ead {} (slurp ead2002))]
    (is (= 32 (count records)))
    (is (= ["Cité internationale universitaire de Paris (CIUP)"] (canon (first records) :canon/agent)))
    (is (= ["20090013"] (canon (first records) :canon/identifier)))))

(deftest a-unit-is-named-by-the-source-s-own-identifiers
  (let [ids (fn [x] (mapv :id (:records (ead/importer {} x))))
        xml (slurp ead3)]
    (testing "editing a note changes no unit id (post-audit test 10)"
      (is (= (ids xml) (ids (str/replace xml "Lowell Thomas Papers" "Lowell Thomas Papers (revised)")))))
    (testing "the same fonds, by agency, recordid and unitid, has one id in two descriptions of it"
      (is (contains? (set (ids (slurp "test/fixtures/documentary/ead/ead3/ead3_single_level_optimum.xml")))
                     (first (ids xml)))))
    (testing "ids read back as EDN"
      (is (every? #(= % (edn/read-string (str %))) (ids xml)))))
  (testing "a finding aid with no identifier is named by its digest, and says so"
    (let [{:keys [records diagnostics]} (ead/importer {} (slurp ead2002))]
      (is (some #(= :ead/recordid (get-in % [:detail :loss/source-field])) diagnostics))
      (is (= 32 (count (distinct (map :id records))))))))

(defn- of-kind [r k] (filter #(= k (:kind %)) (:entities r)))

(defn- value [r s p] (some #(when (and (= s (:subject %)) (= p (:predicate %))) (:value %)) (:assertions r)))

(deftest the-archival-view-is-ric-o
  (let [{:keys [records]} (convert/to-wemi :ead {} (slurp ead3))
        [fonds series]    records
        set-of            (comp :id first #(of-kind % :rico/RecordSet))]
    (testing "a unit is no edition: no Work, Expression or Manifestation (ADR 0045)"
      (is (every? #(and (empty? (view/works %)) (empty? (view/expressions %)) (empty? (view/manifestations %))) records)))
    (testing "the collection (archdesc level=collection) is a RecordSet of type Collection, with its title, identifier and creator"
      (let [u (set-of fonds)]
        (is (= "Lowell Thomas Papers" (value fonds u :rico/title)))
        (is (= "MA-1" (value fonds u :rico/identifier)))
        (is (= "https://www.ica.org/standards/RiC/vocabularies/recordSetTypes#Collection"
               (:iri (first (of-kind fonds :rico/RecordSetType)))))
        (is (= 1 (count (of-kind fonds :rico/Person))) "persname origination is a Person")
        (is (some #(and (= u (:subject %)) (= :rico/hasCreator (:predicate %))) (:assertions fonds)))))
    (testing "a series is included in the fonds, asserted"
      (is (some #(and (= (set-of series) (:subject %)) (= :rico/isOrWasIncludedIn (:predicate %))
                      (= (set-of fonds) (get-in % [:value :value/target])) (= :asserted (:status %)))
                (:assertions series))))
    (testing "the RDF says it in RiC-O"
      (let [nt (:output (convert/convert {:from :ead :to :ntriples :source (slurp ead3)}))]
        (is (str/includes? nt "RiC/ontology#RecordSet"))
        (is (str/includes? nt "RiC/ontology#isOrWasIncludedIn"))
        (is (not (str/includes? nt "lrmoo/F3_Manifestation")))))
    (testing "pure CRM has no archival view, and says so"
      (let [{:keys [loss]} (convert/convert {:from :ead :to :crm-only :source (slurp ead3)})]
        (is (some #{:rico/isOrWasIncludedIn} (:source-fields loss)))))))

(deftest a-finding-aid-converts-to-every-format-that-describes-it
  (doseq [to [:ntriples :crm-only :dc :trig]]
    (is (string? (:output (convert/convert {:from :ead :to to :source (slurp ead3)}))) (str to)))
  (testing "a bibliographic format refuses it, saying why and which targets can (post-audit 3, E2)"
    (doseq [to [:marc21 :mods :linked-art]]
      (let [e (try (convert/convert {:from :ead :to to :source (slurp ead3)}) nil
                   (catch clojure.lang.ExceptionInfo e e))]
        (is (some? e) (str to))
        (is (= #{:archival-unit} (:resource-types (ex-data e))))
        (is (str/includes? (ex-message e) "archival units"))
        (is (contains? (:supported (ex-data e)) :dc))))))

(defn- mini-ead
  "A small EAD3 finding aid with a fonds `F` and one `c01` per unitid of `uids`
   (nil: a component with no unitid)."
  [& uids]
  (str "<ead xmlns=\"http://ead3.archivists.org/schema/\"><control><recordid>FA1</recordid>"
       "<maintenanceagency><agencycode>FR-X</agencycode></maintenanceagency></control>"
       "<archdesc level=\"fonds\"><did><unitid>F</unitid><unittitle>Fonds</unittitle></did><dsc>"
       (apply str (map-indexed (fn [i u] (str "<c01><did>" (when u (str "<unitid>" u "</unitid>"))
                                              "<unittitle>c" i "</unittitle></did></c01>"))
                               uids))
       "</dsc></archdesc></ead>"))

(deftest a-duplicated-unitid-moves-only-its-duplicate
  (testing "a revision adding a second unit with unitid A leaves every existing id alone (post-audit 2, D4)"
    (let [before (mapv :id (:records (ead/importer {} (mini-ead "A" "B"))))
          {:keys [records diagnostics]} (ead/importer {} (mini-ead "A" "B" "A"))
          after  (mapv :id records)]
      (is (= before (take 3 after)) "the fonds, the first A and B keep their ids")
      (is (= 4 (count (distinct after))) "the new A has an id of its own")
      (testing "and the importer says which id is not durable, and why"
        (is (some #(and (= :ead/unitid (get-in % [:detail :loss/source-field]))
                        (= (nth after 3) (:subject %))
                        (str/includes? (:message %) "\"A\""))
                  diagnostics)))))
  (testing "a unit with no unitid is named by its position, and the importer says so"
    (let [{:keys [records diagnostics]} (ead/importer {} (mini-ead "A" nil))
          unnamed (:id (last records))]
      (is (some #(and (= :ead/unitid (get-in % [:detail :loss/source-field])) (= unnamed (:subject %))) diagnostics))
      (is (not-any? #(= (:id (second records)) (:subject %)) diagnostics) "a unit named by its unitid is durable"))))

(deftest the-first-of-duplicates-is-not-said-durable
  (testing "the first unit of a duplicated unitid keeps its id only while none is inserted before it, and the importer says so (post-audit 4, F6)"
    (let [{:keys [records diagnostics]} (ead/importer {} (mini-ead "A" "B" "A"))
          first-a (:id (second records))]
      (is (some #(and (= first-a (:subject %)) (= :ead/unitid (get-in % [:detail :loss/source-field]))) diagnostics)))))

(defn- did-of
  "An EAD3 finding aid of one unit whose `did` holds `xml`."
  [xml]
  (str "<ead xmlns=\"http://ead3.archivists.org/schema/\"><control><recordid>FA2</recordid></control>"
       "<archdesc level=\"fonds\"><did>" xml "</did></archdesc></ead>"))

(deftest every-occurrence-of-a-repeated-element-is-read
  (testing "titles, identifiers, dates and abstracts may each be repeated: none is dropped (ADR 0175)"
    (let [{:keys [records]} (convert/to-wemi :ead {} (did-of (str "<unitid>A1</unitid><unitid>old 7</unitid><unittitle>Papiers</unittitle><unittitle>Papers</unittitle>"
                                                                  "<unitdate>1900</unitdate><unitdate>1950</unitdate><abstract>Un</abstract><abstract>Deux</abstract>")))
          r (first records)]
      (is (= ["Papiers" "Papers"] (canon r :canon/title)))
      (is (= ["1900" "1950"] (canon r :canon/date)))
      (is (= #{"A1" "old 7"} (set (canon r :canon/identifier))))
      (is (= #{"Un" "Deux"} (set (canon r :canon/note)))))))

(deftest a-unit-s-bulk-dates-are-read
  (testing "the official EAD3 example: inclusive and bulk dates, each where it is, the bulk one said to be (ADR 0175)"
    (let [{:keys [records diagnostics]} (ead/importer {} (slurp "test/fixtures/documentary/ead/ead3/ead3_single_level_optimum.xml"))
          ds (filter #(= :ead/unitdate (:predicate %)) (:assertions (first records)))]
      (is (= ["1789/1996" "1900/1981"] (map :value ds)))
      (is (str/ends-with? (get-in (second ds) [:provenance :evidence 0 :selector :value])
                          "/*[local-name()='unitdatestructured'][2]/*[local-name()='daterange'][1]"))
      (is (some #(= "1900/1981" (get-in % [:detail :loss/value])) diagnostics))))
  (testing "a dateset's dates are each read"
    (let [{:keys [records]} (ead/importer {} (did-of (str "<unitdatestructured><dateset><datesingle>1901</datesingle><daterange><fromdate>1910</fromdate>"
                                                          "<todate>1912</todate></daterange></dateset></unitdatestructured>")))]
      (is (= #{"1901" "1910/1912"} (set (keep #(when (= :ead/unitdate (:predicate %)) (:value %)) (:assertions (first records))))))))
  (testing "dates given in words and in structure are read in words, and the structure is reported"
    (let [{:keys [records diagnostics]} (ead/importer {} (did-of (str "<unitdate>1901-1905</unitdate><unitdatestructured><daterange><fromdate>1901</fromdate>"
                                                                      "<todate>1905</todate></daterange></unitdatestructured>")))]
      (is (= ["1901-1905"] (keep #(when (= :ead/unitdate (:predicate %)) (:value %)) (:assertions (first records)))))
      (is (some #(= :ead/unitdatestructured (get-in % [:detail :loss/source-field])) diagnostics)))))

(deftest marc21-says-which-title-and-date-its-245-leaves-out
  (let [src (did-of "<unitid>A</unitid><unittitle>Un</unittitle><unittitle>Deux</unittitle><unitdate>1900</unitdate><unitdate>1950</unitdate>")
        {:keys [output]} (convert/convert {:from :ead :to :marc21-archival :source src})
        losses (archival/export-losses (first (:records (convert/to-wemi :ead {} src))))]
    (is (str/includes? output "<subfield code=\"a\">Un</subfield>"))
    (is (= [[:canon/title "Deux"] [:canon/date "1950"]]
           (for [{{:loss/keys [value]} :detail :as l} losses :when value] [(dx/loss-source-field l) value])))
    (testing "and every target that takes an archival unit writes or reports each"
      (doseq [to (sort (fidelity/decodable-targets)) :when (convert/accepts? to :archival-unit)]
        (is (empty? (:unaccounted (fidelity/audit {:from :ead :to to :source src}))) to)))))

(defn- lost
  "`[source-field value]` of each import loss of the finding aid `xml`."
  [xml]
  (set (map (juxt dx/loss-source-field #(get-in % [:detail :loss/value])) (:diagnostics (ead/importer {} xml)))))

(deftest a-collector-is-not-a-creator
  (testing "a name its relator, or the origination's label, says is a collector's is one on every target (ADR 0207)"
    (doseq [x ["<origination><persname relator=\"collector\"><part>Durand, Paul</part></persname></origination>"
               "<origination label=\"Collectionneur\"><persname><part>Durand, Paul</part></persname></origination>"
               "<origination><persname relator=\"http://id.loc.gov/vocabulary/relators/col\"><part>Durand, Paul</part></persname></origination>"]
            :let [src (did-of (str "<unitid>A</unitid><unittitle>T</unittitle>" x))
                  out #(:output (convert/convert {:from :ead :to % :source src}))]]
      (is (str/includes? (out :dc) "<dc:contributor>Durand, Paul") x)
      (is (not (str/includes? (out :dc) "<dc:creator>")) x)
      (is (str/includes? (out :ntriples) "RiC/ontology#hasCollector") x)
      (is (not (str/includes? (out :ntriples) "RiC/ontology#hasCreator")) x)
      (is (re-find #"<subfield code=\"a\">Durand, Paul</subfield><subfield code=\"e\">collector<" (out :marc21-archival)) x)
      (doseq [to (sort (fidelity/decodable-targets)) :when (convert/accepts? to :archival-unit)]
        (is (empty? (:unaccounted (fidelity/audit {:from :ead :to to :source src}))) to))))
  (testing "a name said a creator's, or of no stated role, is the creator"
    (doseq [x ["<origination label=\"Origine :\"><persname>X</persname></origination>"
               "<origination><persname role=\"auteur\">X</persname></origination>"
               "<origination>X</origination>"]]
      (is (str/includes? (:output (convert/convert {:from :ead :to :dc :source (did-of (str "<unittitle>T</unittitle>" x))})) "<dc:creator>X") x))))

(deftest what-an-item-holds-is-part-of-a-record
  (testing "a child of an item is a constituent of its Record, which is no RecordSet (ADR 0207)"
    (let [xml (str "<ead><eadheader><eadid>F</eadid></eadheader><archdesc level=\"fonds\"><did><unitid>F</unitid></did><dsc>"
                   "<c level=\"item\"><did><unitid>I</unitid></did><c level=\"otherlevel\" otherlevel=\"piece\"><did><unitid>P</unitid></did></c></c></dsc></archdesc></ead>")
          [_ item piece] (:records (convert/to-wemi :ead {} xml))
          up  (fn [p r] (some #(when (= p (:predicate %)) (get-in % [:value :value/target])) (:assertions r)))]
      (is (= #{:rico/Record} (set (map :kind (:entities piece)))) "the piece and the item it is in")
      (is (contains? (set (map :id (of-kind item :rico/Record))) (up :rico/isOrWasConstituentOf piece)) "the item's own node")
      (is (some? (up :rico/isOrWasIncludedIn item)))
      (is (contains? (lost xml) [:ead/c.otherlevel "piece"])))))

(deftest a-heading-is-not-glued-to-its-note
  (testing "a head is no part of the note, and is reported; the items of a list stay apart (ADR 0207)"
    (let [xml (str/replace (did-of "<unittitle>T</unittitle>") "</did>"
                           "</did><scopecontent><head>Contenu</head><p>Des lettres.</p><list><item>un</item><item>deux</item></list></scopecontent>")]
      (is (= ["Des lettres. un deux"] (canon (first (:records (convert/to-wemi :ead {} xml))) :canon/note)))
      (is (contains? (lost xml) [:ead/scopecontent "Contenu"])))))

(deftest a-date-within-the-title-is-the-unit-s
  (testing "EAD 2002 lets a unittitle hold the unitdate: it is the unit's date when the did has no other (ADR 0207)"
    (let [dates #(canon (first (:records (convert/to-wemi :ead {} (did-of %)))) :canon/date)]
      (is (= ["1900-1950"] (dates "<unittitle>Fonds X, <unitdate>1900-1950</unitdate></unittitle>")))
      (is (= ["1900"] (dates "<unittitle>X <unitdate>1900-1950</unitdate></unittitle><unitdate>1900</unitdate>"))))))

(deftest every-value-of-a-finding-aid-is-read-or-reported
  (testing "normalized dates, a name's identifier, a dao outside the did, the header, each by value (ADR 0205)"
    (let [xml (-> (did-of (str "<unittitle>T</unittitle><unitdate normal=\"1912\" certainty=\"incertain\">vers 1912</unitdate>"
                               "<origination><persname identifier=\"http://viaf.org/viaf/1\">X</persname></origination>"))
                  (str/replace "</did>" "</did><dao href=\"http://example.org/d\"/>")
                  (str/replace "<control>" "<control><filedesc><titlestmt><titleproper>Inventaire</titleproper></titlestmt></filedesc>"))]
      (is (every? (lost xml) [[:ead/unitdate.normal "1912"] [:ead/unitdate.certainty "incertain"]
                              [:ead/origination.identifier "http://viaf.org/viaf/1"] [:ead/dao.href "http://example.org/d"]
                              [:ead/control "Inventaire"]]))
      (is (not-any? #{"T" "vers 1912" "X" "FA2"} (map second (lost xml))))))
  (testing "a real finding aid: each normalized date, on its own unit"
    (let [dated (filter #(= :ead/unitdate.normal (dx/loss-source-field %)) (:diagnostics (ead/importer {} (slurp ead2002))))]
      (is (< 20 (count (distinct (map :subject dated))))))))
