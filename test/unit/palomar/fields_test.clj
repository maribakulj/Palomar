(ns palomar.fields-test
  "A field is read whole, in its order, and cited by its place (ADR 0320)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.model :as model]
            [palomar.plugins :as plugins]
            [palomar.plugins.fields :as fields]
            [palomar.plugins.intermarc :as intermarc]
            [palomar.plugins.mapping :as mapping]
            [palomar.runtime :as runtime]))

(defn- ingest [fields]
  (first (intermarc/ingest (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" id=\"ark:/12148/cb000000001\" type=\"Bibliographic\">" fields "</mxc:record>") {})))

(defn- datafield [tag & sfs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">" (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>"))) "</mxc:datafield>"))

(defn- read-floor [r]
  (let [reg (plugins/register plugins/empty-registry intermarc/plugin)]
    (:record (runtime/run-phase r (mapping/compile-mappings (plugins/all-mappings reg) (plugins/effective-transforms reg)) :normalize))))

(defn- texts [r p] (for [a (:assertions r) :when (and (= p (:predicate a)) (string? (:value a)))] (:value a)))

(deftest address-of-a-predicate
  (is (= ["245" "a"] (fields/address :intermarc/f245_a)))
  (is (= ["001" nil] (fields/address :intermarc/f001)))
  (is (nil? (fields/address :intermarc/leader))))

(deftest a-claim-cites-the-places-it-was-read-from
  (testing "a subfield that is not read keeps its place, for the native value and for the claim alike"
    (let [r      (ingest (datafield "300" "a" " / " "a" "Une note"))
          xpath  #(-> % model/evidence-of first :selector :value)
          native (first (filter #(= :intermarc/f300_a (:predicate %)) (:assertions r)))
          claim  (first (filter #(= :canon/note (:predicate %)) (:assertions (read-floor r))))]
      (is (= "Une note" (:value claim)))
      (is (= (xpath native) (xpath claim)))
      (is (re-find #"\[@code='a'\]\[2\]$" (xpath claim))))))

(deftest names-keep-the-order-of-their-fields
  (testing "two fields of one surname, another between them"
    (is (= ["Hay, Avraham" "Cohen, Ruth" "Hay, Daniel"]
           (texts (read-floor (ingest (str (datafield "700" "a" "Hay" "m" "Avraham") (datafield "700" "a" "Cohen" "m" "Ruth") (datafield "700" "a" "Hay" "m" "Daniel"))))
                  :canon/agent)))))

(deftest a-value-said-twice
  (testing "is there twice where the order makes the text"
    (is (= ["France. Direction. Bureau. Direction"]
           (texts (read-floor (ingest (datafield "710" "a" "France" "b" "Direction" "b" "Bureau" "b" "Direction"))) :canon/agent))))
  (testing "and once where its rule joins no two of it"
    (is (= ["Tome. 2"] (texts (read-floor (ingest (datafield "245" "a" "Tome" "a" "Tome" "h" "2"))) :canon/title))))
  (testing "and once where it does not"
    (is (= ["Technique et support : aquarelle, gouache"]
           (texts (read-floor (ingest (datafield "285" "j" "aqr" "j" "gou" "j" "aqr"))) :canon/note)))))
