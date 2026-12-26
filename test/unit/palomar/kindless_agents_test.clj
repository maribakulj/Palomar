(ns palomar.kindless-agents-test
  "A name whose source states no kind is no person (ADR 0118): its local
   agent is an E39 Actor, Linked Art writes it as a statement of its
   Creation, not a Person. The MODS reader reads `name/@type` as the
   mention's kind and the MODS export writes it back; a meeting is a
   MARC21 111 or 711."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.mentions :as mentions]
            [palomar.plugins.agents :as agents]
            [palomar.reconcile :as reconcile]))

(def ^:private dc
  (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>Search for new particles</dc:title>"
       "<dc:creator>ATLAS Collaboration</dc:creator></metadata>"))

(def ^:private mods
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>T</title></titleInfo>"
       "<name type=\"personal\"><namePart>Garland, Judy.</namePart>"
       "<role><roleTerm type=\"text\" authority=\"marcrelator\">creator</roleTerm></role></name>"
       "<name type=\"corporate\"><namePart>Metro-Goldwyn-Mayer</namePart></name>"
       "<name type=\"conference\"><namePart>Congress of Film</namePart></name>"
       "<name><namePart>Untyped</namePart></name>"
       "<typeOfResource>text</typeOfResource>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(defn- rec [from opts src] (first (:records (convert/to-wemi from opts src))))

(deftest a-local-agent-of-no-stated-kind-is-an-actor
  (is (= :crm/E39_Actor (mentions/node-class nil nil)))
  (is (= :crm/E21_Person (mentions/node-class nil "person")))
  (is (= :crm/E74_Group (mentions/node-class nil "corporateBody")))
  (is (= :crm/E21_Person (mentions/node-class :person nil))))

(deftest linked-art-writes-a-creator-of-no-kind-as-a-statement
  (let [r   (rec :dc {:record-id :dc/k} dc)
        doc (json/read-str (:output (convert/export-records :linked-art [r] {})))
        cr  (get doc "created_by")]
    (is (nil? (get cr "carried_out_by")) (pr-str cr))
    (is (= ["ATLAS Collaboration"] (map #(get % "content") (get cr "referred_to_by"))))
    (is (= :faithful (fid/verdict (fid/audit-record :linked-art r [] {:with-proposals? false}))))
    (testing "a Person written for it is flagged"
      (with-redefs [palomar.convert/exporters
                    (update-in (var-get #'palomar.convert/exporters) [:linked-art :render]
                               (fn [f] (comp #(str/replace % "\"created_by\":{\"type\":\"Creation\","
                                                           "\"created_by\":{\"type\":\"Creation\",\"carried_out_by\":[{\"type\":\"Person\",\"_label\":\"ATLAS Collaboration\"}],")
                                             f)))]
        (is (= :flagged (fid/verdict (fid/audit-record :linked-art r [] {:with-proposals? false}))))))))

(deftest mods-reads-and-writes-the-kind-of-a-name
  (let [r (rec :mods {} mods)]
    (is (= {"Garland, Judy." :person "Metro-Goldwyn-Mayer" :group "Congress of Film" :group "Untyped" nil}
           (into {} (map (juxt :name :kind)) (mentions/mentions r))))
    (let [out (:output (convert/export-records :mods [r] {}))]
      (is (str/includes? out "<name type=\"personal\"><namePart>Garland, Judy.</namePart>") out)
      (is (str/includes? out "<name type=\"corporate\"><namePart>Metro-Goldwyn-Mayer</namePart>") out)
      (is (str/includes? out "<name type=\"conference\"><namePart>Congress of Film</namePart>") out)
      (is (str/includes? out "<name><namePart>Untyped</namePart>") out))
    (doseq [to [:mods :linked-art :ntriples :dc]]
      (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to)))
    (testing "a MODS output that drops a kind is flagged"
      (with-redefs [palomar.convert/exporters
                    (update-in (var-get #'palomar.convert/exporters) [:mods :render]
                               (fn [f] (comp #(str/replace % " type=\"corporate\"" "") f)))]
        (is (= :flagged (fid/verdict (fid/audit-record :mods r [] {:with-proposals? false}))))))))

(def ^:private meetings
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">k1</controlfield>"
       "<datafield tag=\"111\" ind1=\"2\" ind2=\" \"><subfield code=\"a\">Congress of Film</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Proceedings</subfield></datafield>"
       "<datafield tag=\"711\" ind1=\"2\" ind2=\" \"><subfield code=\"a\">Symposium on Sound</subfield></datafield>"
       "<datafield tag=\"711\" ind1=\"2\" ind2=\"2\"><subfield code=\"a\">Congress of Film</subfield><subfield code=\"t\">Papers.</subfield></datafield>"
       "<datafield tag=\"720\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Untyped</subfield></datafield>"
       "</record></collection>"))

(deftest marc21-keeps-a-meeting-a-meeting
  (let [r (rec :marc21 {} meetings)
        x (:output (convert/export-records :marc21 [r] {}))]
    (testing "a 711 is read, as a 710 is: an added meeting contributed; an analytical one too (ADR 0086)"
      (is (some #(and (= :canon/agent (:predicate %)) (= "Symposium on Sound" (:value %))) (:assertions r)))
      (is (= #{:creator :contributor} (set (keep #(when (= "Congress of Film" (:name %)) (:role %)) (agents/occurrences r))))))
    (is (re-find #"tag=\"111\"[^\n]*Congress of Film" x) x)
    (is (re-find #"tag=\"711\"[^\n]*Symposium on Sound" x) x)
    (is (re-find #"tag=\"720\"[^\n]*Untyped" x) x)
    (doseq [to [:marc21 :mods :linked-art :ntriples :dc]]
      (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to)))))

(def ^:private subject-body
  ;; the publisher a 260 names, of no stated kind, is the body a 610 names as
  ;; the subject (LoC 7455606)
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader><controlfield tag=\"001\">s1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Poetry for holidays.</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Los Angeles,</subfield>"
       "<subfield code=\"b\">National Poetry Association</subfield><subfield code=\"c\">[1953]</subfield></datafield>"
       "<datafield tag=\"610\" ind1=\"2\" ind2=\"0\"><subfield code=\"a\">National Poetry Association.</subfield></datafield>"
       "</record></collection>"))

(deftest a-body-named-as-the-subject-is-a-group
  (let [r   (rec :marc21 {} subject-body)
        out (:output (convert/export-records :linked-art [r] {}))]
    (is (= ["Group"] (map #(get % "type") (get (json/read-str out) "about"))))
    (is (= :faithful (fid/verdict (fid/audit-record :linked-art r [] {:with-proposals? false}))))))

(deftest a-subject-of-the-wrong-kind-is-flagged
  ;; no publisher of that name: the subject's own kind is what is checked
  (let [r (rec :marc21 {} (str/replace subject-body #"<subfield code=\"b\">[^<]*</subfield>" ""))]
    (is (= :faithful (fid/verdict (fid/audit-record :linked-art r [] {:with-proposals? false}))))
    (with-redefs [palomar.convert/exporters
                  (update-in (var-get #'palomar.convert/exporters) [:linked-art :render]
                             (fn [f] (comp #(str/replace % #"\"type\":\"Group\"" "\"type\":\"Person\"") f)))]
      (is (= :flagged (fid/verdict (fid/audit-record :linked-art r [] {:with-proposals? false})))))))

(deftest an-authority-of-no-stated-type-is-no-person
  ;; an authority's type unknown or absent says no kind (ADR 0126)
  (is (= :crm/E39_Actor (reconcile/agent-kind nil)))
  (is (= :crm/E39_Actor (reconcile/agent-kind "undifferentiated")))
  (is (= :crm/E21_Person (reconcile/agent-kind "person")))
  (is (= :crm/E74_Group (reconcile/agent-kind "corporateBody")))
  (is (= :crm/E74_Group (reconcile/agent-kind "family"))))
