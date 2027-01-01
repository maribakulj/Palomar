(ns palomar.perimeter-test
  "The V1 perimeter (ADR 0079): which conversions are guaranteed, and that
   a conversion outside it says so."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]
            [palomar.perimeter :as perimeter]))

(def ^:private marc21 "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")

(deftest the-perimeter-is-what-the-campaign-measures
  (testing "every guaranteed format is one Palomar reads or writes"
    (is (every? (convert/source-formats) perimeter/sources))
    (is (every? (convert/target-formats) perimeter/targets)))
  (testing "a measured conversion is guaranteed"
    (is (= :guaranteed (perimeter/status :intermarc :ntriples)))
    (is (= :guaranteed (perimeter/status :marc21 :linked-art))))
  (testing "an OAI-PMH response is judged by the spoke of its metadata format"
    (is (= :guaranteed (perimeter/status :oai :dc)))
    (is (= :guaranteed (perimeter/status :oai :linked-art {:metadata-prefix "lido"}))))
  (testing "a manifest is written from a manifest: IIIF is a guaranteed target of no other source (ADR 0206)"
    (is (= :guaranteed (perimeter/status :iiif :iiif)))
    (is (= :experimental (perimeter/status :marc21 :iiif)))
    (is (= :experimental (perimeter/status :oai :iiif {:metadata-prefix "lido"}))))
  (testing "a source or target with no corpus is experimental"
    (is (= :experimental (perimeter/status :ead :ntriples)))
    (is (= :experimental (perimeter/status :eac-cpf :ntriples)))
    (is (= :experimental (perimeter/status :intermarc-ng :ntriples)))
    (is (= :experimental (perimeter/status :marc21 :marc21-archival)))
    (is (= :experimental (perimeter/status :marc21 :edn)))))

(deftest a-conversion-outside-the-perimeter-says-so
  (testing "convert warns on stderr outside the perimeter, not within it"
    (is (str/includes? (:err (cli/run ["convert" marc21 "--from" "marc21" "--to" "edn"]))
                       "outside the V1 perimeter"))
    (is (not (str/includes? (:err (cli/run ["convert" marc21 "--from" "marc21" "--to" "mods"]))
                            "outside the V1 perimeter"))))
  (testing "the manifest names the conversion's perimeter status"
    (let [path (str (java.io.File/createTempFile "perimeter" ".edn"))]
      (try
        (cli/run ["convert" marc21 "--from" "marc21" "--to" "edn" "--manifest" path])
        (is (= :experimental (:perimeter (edn/read-string (slurp path)))))
        (cli/run ["convert" marc21 "--from" "marc21" "--to" "mods" "--manifest" path])
        (is (= :guaranteed (:perimeter (edn/read-string (slurp path)))))
        (finally (.delete (java.io.File. path))))))
  (testing "formats lists the perimeter"
    (is (str/includes? (:err (cli/run ["formats"])) "guaranteed (ADR 0079)"))))
