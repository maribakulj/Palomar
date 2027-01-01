(ns palomar.plugins.eac-test
  "EAC-CPF authority records as RiC-O agents (ADR 0045)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.plugins.eac :as eac]))

(def ^:private sample (slurp "test/fixtures/documentary/eac-cpf/example_eac_cpf.xml"))

(defn- of-kind [r k] (filter #(= k (:kind %)) (:entities r)))

(deftest an-authority-record-is-a-ric-o-agent
  (let [{:keys [records ingest]} (convert/to-wemi :eac-cpf {} sample)
        r  (first records)
        cb (first (of-kind r :rico/CorporateBody))
        names (keep #(when (and (= (:id cb) (:subject %)) (= :rico/name (:predicate %))) (:value %)) (:assertions r))]
    (testing "corporateBody is a rico:CorporateBody with its names, authorized first"
      (is (some? cb))
      (is (= ["Fictional Testing Center" "Det påhittade testcentret"] names)))
    (testing "a local recordId names the record, not the agent: no IRI"
      (is (nil? (:iri cb))))
    (testing "relations and unread elements are reported, not dropped"
      (is (some #(= :eac/relation (get-in % [:detail :loss/source-field])) ingest))
      (is (some #(= :eac/functions (get-in % [:detail :loss/source-field])) ingest)))
    (testing "its id comes from the agency and the record id"
      (is (= :eac/US-TSEAS_-_3001 (:id r))))))

(deftest an-entity-id-that-is-an-iri-identifies-the-agent
  (let [xml (str/replace sample "<entityType value=\"corporateBody\"/>"
                         "<entityId>http://id.loc.gov/authorities/names/n00000001</entityId><entityType value=\"corporateBody\"/>")
        r   (first (:records (convert/to-wemi :eac-cpf {} xml)))]
    (is (= "http://id.loc.gov/authorities/names/n00000001" (:iri (first (of-kind r :rico/CorporateBody)))))))

(deftest the-agent-is-written-in-ric-o
  (let [nt (:output (convert/convert {:from :eac-cpf :to :ntriples :source sample}))]
    (is (str/includes? nt "RiC/ontology#CorporateBody"))
    (is (str/includes? nt "Fictional Testing Center"))))

(deftest not-an-eac-document-is-refused
  (is (thrown? clojure.lang.ExceptionInfo (eac/importer {} "<ead/>"))))

(deftest a-record-without-a-record-id-says-its-id-is-not-durable
  (testing "with no recordId, the record is named by its digest, and the importer says so (post-audit 2, D4)"
    (let [xml (str/replace (slurp "test/fixtures/documentary/eac-cpf/example_eac_cpf.xml") #"<recordId>001</recordId>" "")
          {:keys [records diagnostics]} (eac/importer {} xml)]
      (is (= 1 (count records)))
      (is (some #(and (= :eac/recordId (get-in % [:detail :loss/source-field]))
                      (= (:id (first records)) (:subject %)))
                diagnostics)))))

(defn- cpf
  "An EAC-CPF 1.x person with the XML `identity` and `description`."
  [identity description]
  (str "<eac-cpf><control><recordId>P1</recordId></control><cpfDescription><identity><entityType>person</entityType>" identity
       "</identity><description>" description "</description></cpfDescription></eac-cpf>"))

(defn- lost [xml]
  (set (map (juxt dx/loss-source-field #(get-in % [:detail :loss/value])) (:ingest (convert/to-wemi :eac-cpf {} xml)))))

(deftest every-occurrence-of-an-authority-s-elements-is-read
  (testing "two entityIds and two biogHists are two (ADR 0207)"
    (let [xml  (cpf "<entityId>local-7</entityId><entityId>http://isni.org/isni/0000000121032683</entityId><nameEntry><part>Dupont, Jean</part></nameEntry>"
                    "<biogHist><p>Un.</p></biogHist><biogHist><p>Deux.</p></biogHist>")
          r    (first (:records (convert/to-wemi :eac-cpf {} xml)))
          vals (fn [p] (keep #(when (= p (:predicate %)) (:value %)) (:assertions r)))]
      (is (= ["Un." "Deux."] (vals :rico/history)))
      (is (= "http://isni.org/isni/0000000121032683" (:iri (first (of-kind r :rico/Person)))) "the id that is an IRI names the agent")
      (is (= ["P1" "local-7"] (vals :rico/identifier))))))

(deftest a-name-not-said-authorized-is-said-so
  (testing "the first name is taken for the heading, and the report says the record does not (ADR 0207)"
    (is (contains? (lost (cpf "<nameEntry><part>Bob</part></nameEntry><nameEntry><part>Dupont, Jean</part></nameEntry>" ""))
                   [:eac/authorized-name "Bob"]))
    (is (not-any? #(= :eac/authorized-name (first %)) (lost sample)))))

(deftest every-value-of-an-authority-is-read-or-reported
  (testing "a name's dates, form and type, a note, the sources (ADR 0205)"
    (let [xml (str/replace (cpf (str "<nameEntry localType=\"pseudonyme\"><part>Bob</part><useDates><date>1910-1920</date></useDates>"
                                     "<alternativeForm>AFNOR</alternativeForm></nameEntry><descriptiveNote><p>Note</p></descriptiveNote>") "")
                           "</control>" "<sources><source><sourceEntry>Dictionnaire X</sourceEntry></source></sources></control>")]
      (is (every? (lost xml) [[:eac/nameEntry.localType "pseudonyme"] [:eac/nameEntry "1910-1920"] [:eac/nameEntry "AFNOR"]
                              [:eac/descriptiveNote "Note"] [:eac/sources "Dictionnaire X"]]))))
  (testing "the official example: its functions and its maintenance history, by value"
    (doseq [p [:eac/functions :eac/maintenanceHistory]]
      (is (some #(and (= p (first %)) (string? (second %))) (lost sample)) p))))
