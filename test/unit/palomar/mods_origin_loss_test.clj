(ns palomar.mods-origin-loss-test
  "What an `originInfo` holds and the MODS reader does not read is reported
   lost at import, with its value (ADR 0139): no silent drop."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]))

(def ^:private src
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><recordInfo><recordIdentifier>o1</recordIdentifier></recordInfo>"
       "<titleInfo><title>History</title></titleInfo>"
       "<originInfo><place><placeTerm type=\"text\">London</placeTerm></place>"
       "<agent><namePart>Heinemann Educational Books</namePart></agent>"
       "<edition>2nd ed.</edition>"
       "<dateIssued>1977</dateIssued><dateIssued encoding=\"marc\">1977</dateIssued>"
       "<copyrightDate encoding=\"marc\">1976</copyrightDate></originInfo></mods>"))

(defn- lost-values []
  (set (keep #(get-in % [:detail :loss/value]) (:ingest (convert/to-wemi :mods {} src)))))

(deftest what-an-origin-info-holds-unread-is-reported
  (testing "a MODS 3.8 agent, a place, an edition, a copyright date are reported lost with their value"
    (is (every? (lost-values) ["Heinemann Educational Books" "London" "2nd ed." "1976"]) (pr-str (lost-values))))
  (testing "a machine form beside its transcription is reported too"
    (is (some #(= :mods/originInfo-dateIssued (get-in % [:detail :loss/source-field]))
              (:ingest (convert/to-wemi :mods {} src)))))
  (testing "the date read is not reported lost"
    (let [r (first (:records (convert/to-wemi :mods {} src)))]
      (is (some #(and (= :canon/date (:predicate %)) (= "1977" (:value %))) (:assertions r))))))
