(ns palomar.plugins.marc21.transaction-time-test
  "The 005 of a MARC 21 record whose source has none is the time whoever loads
   the records gives, and never the clock's (ADR 0246)."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.mxc :as mxc]))

(def ^:private at "2027-01-01T12:00:00")
(def ^:private model (mxc/record :intermarc ["245" "1 " "a" "Coriolan"]))
(defn- export [r opts] (convert/export-records :marc21 [r] opts))
(defn- time-of [r opts] (second (re-find #"<controlfield tag=\"005\">(.*?)</controlfield>" (:output (export r opts)))))
(defn- undated [r opts] (filter #(= :marc21/f005 (get-in % [:detail :loss/source-field])) (:loss (export r opts))))

(deftest the-time-given-is-the-005
  (is (= "20270101120000.0" (time-of model {:transaction-time at})))
  (is (= "20270101120000.5" (time-of model {:transaction-time "2027-01-01T12:00:00.57"})) "to the tenth of a second")
  (is (= [] (undated model {:transaction-time at})))
  (testing "a source's own is kept"
    (let [r (mxc/record :unimarc ["200" "1 " "a" "Coriolan"] ["005" "20200102030405.000"])]
      (is (= "20200102030405.000" (time-of r {:transaction-time at})))
      (is (= [] (undated r {}))))))

(deftest without-one-the-loss-says-how-it-is-supplied
  (is (nil? (time-of model {})))
  (is (= 1 (count (undated model {}))))
  (is (re-find #"mandatory.*--transaction-time" (:message (first (undated model {})))))
  (is (= :faithful (fid/verdict (fid/audit-record :marc21 model)))))

(deftest what-is-no-local-time-is-refused
  (doseq [bad ["2027-01-01" "20270101120000.0" "2027-01-01T12:00:00Z" "2027-01-01T12:00:00+01:00" "2027-02-30T12:00:00" "now" ""]]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"transaction-time" (export model {:transaction-time bad})) bad)))

(deftest the-audit-holds-the-005-against-the-time-given
  (let [audit (fn [opts f] (let [real (var-get #'convert/exporters)]
                             (with-redefs [convert/exporters (update-in real [:marc21 :render] (fn [g] (comp f g)))]
                               (fid/verdict (fid/audit-record :marc21 model [] opts)))))]
    (is (= :faithful (audit {:transaction-time at} identity)))
    (is (= :flagged (audit {:transaction-time at} #(str/replace % "20270101120000.0" "20270101130000.0"))))
    (is (= :flagged (audit {:transaction-time at} #(str/replace % #"  <controlfield tag=\"005\">.*?</controlfield>\n" ""))))
    (is (= :flagged (audit {} #(str/replace % "<controlfield tag=\"008\">" "<controlfield tag=\"005\">20270101120000.0</controlfield><controlfield tag=\"008\">"))))))

(deftest the-command-line-takes-it
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory "palomar-005" (make-array java.nio.file.attribute.FileAttribute 0)))
        in  (str (io/file dir "in.xml")) out (str (io/file dir "out.xml")) manifest (str (io/file dir "run.edn"))]
    (spit in (mxc/xml :intermarc "00527c0 m 2200027 a 45a " ["245" "1 " "a" "Coriolan"]))
    (let [run (fn [verb & more] (cli/run (into [verb in "--from" "intermarc" "--to" "marc21"] more)))]
      (is (str/includes? (:out (run "convert" "--transaction-time" at)) "<controlfield tag=\"005\">20270101120000.0<"))
      (is (= 0 (:exit (run "convert" "--transaction-time" at "--guard" "--out" out "--manifest" manifest))))
      (is (= at (get-in (edn/read-string (slurp manifest)) [:options :transaction-time])))
      (is (= 0 (:exit (run "convert" "--stream" "--transaction-time" at "--out" out))))
      (is (str/includes? (slurp out) "<controlfield tag=\"005\">20270101120000.0<"))
      (is (= 0 (:exit (run "audit" "--transaction-time" at))))
      (is (str/includes? (:out (run "report")) "marc21/f005"))
      (is (not (str/includes? (:out (run "report" "--transaction-time" at)) "marc21/f005")))
      (is (= 2 (:exit (run "convert" "--transaction-time" "now")))))))
