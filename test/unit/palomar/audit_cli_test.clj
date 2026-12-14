(ns palomar.audit-cli-test
  "The `audit` verb (remediation B6): the fidelity audit of a conversion, both
   ways (what the output lost, what it invented), as text, EDN or JSON, with
   an exit code a CI can act on: 0 faithful, 1 flagged, 3 not checkable."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.api :as api]
            [palomar.cli :as cli]
            [palomar.convert :as convert]))

(def ^:private marc21 "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")

(defn- with-invention
  "Run `thunk` with the DC exporter adding an author no record states."
  [thunk]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters
                  (update-in real [:dc :render]
                             (fn [render]
                               (comp #(str/replace % "</metadata>" "<dc:creator>Invented, Person</dc:creator></metadata>")
                                     render)))]
      (thunk))))

(deftest an-honest-conversion-is-faithful
  (testing "audit MARC21 -> Turtle and -> DC: exit 0, the account in text"
    (doseq [to ["turtle" "dc"]]
      (let [{:keys [exit out]} (cli/run ["audit" marc21 "--from" "marc21" "--to" to])]
        (is (= 0 exit) to)
        (is (str/includes? out (str "Fidelity audit — marc21 → " to)) to)
        (is (str/includes? out "invented: 0") to)
        (is (str/includes? out "faithful") to)))))

(deftest an-invention-is-flagged
  (testing "an exporter that invents an author: exit 1, the invented value named"
    (let [{:keys [exit out]} (with-invention #(cli/run ["audit" marc21 "--from" "marc21" "--to" "dc"]))]
      (is (= 1 exit))
      (is (str/includes? out "Invented, Person"))
      (is (str/includes? out "not faithful")))))

(deftest the-machine-forms-carry-the-whole-account
  (testing "--format edn and json: the audit map, :invented and :roles included"
    (let [{e-exit :exit e-out :out} (with-invention #(cli/run ["audit" marc21 "--from" "marc21" "--to" "dc" "--format" "edn"]))
          {j-exit :exit j-out :out} (with-invention #(cli/run ["audit" marc21 "--from" "marc21" "--to" "dc" "--format" "json"]))
          e (edn/read-string e-out)
          j (json/read-str j-out)]
      (is (= 1 e-exit j-exit))
      (is (seq (:invented e)))
      (is (contains? e :roles))
      (is (= (count (:invented e)) (count (get j "invented"))))
      (is (contains? j "roles")))))

(deftest a-target-the-audit-cannot-read-is-not-passed
  (testing "a target with no decoder: exit 3, said to be unchecked"
    (let [{:keys [exit out]} (cli/run ["audit" marc21 "--from" "marc21" "--to" "edn"])]
      (is (= 3 exit))
      (is (str/includes? out "unchecked")))))

(deftest the-verb-refuses-bad-usage
  (is (= 2 (:exit (cli/run ["audit" marc21 "--from" "marc21"]))))
  (is (= 2 (:exit (cli/run ["audit" marc21 "--from" "marc21" "--to" "dc" "--format" "xml"])))))

(deftest the-api-formats-the-audit
  (let [a (api/audit {:from :marc21 :to :dc :source (slurp marc21)})]
    (is (= :faithful (api/audit-verdict a)))
    (is (str/includes? (api/format-audit a) "faithful"))))
