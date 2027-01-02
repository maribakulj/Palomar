(ns palomar.copy-agents-test
  "Who a UNIMARC provenance field (703, 713, 723) names: someone of one copy, unless
   its function makes the resource."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.marc-source :as s]
            [palomar.mentions :as mentions]))

(defn- record [tag & codes]
  (s/record :unimarc (s/unimarc ["200 1" "a" "T"] (into [(str tag " 1") "a" "Noailles" "b" "Anne"] (mapcat #(vector "4" %) codes)))))

(defn- agents [r] (into #{} (map :name) (mentions/mentions r)))

(deftest a-provenance-field-names-someone-of-the-copy
  (doseq [codes [[] ["020"] ["390"] ["320"] ["160"] ["999"] ["390" "660"] ["390" "070"]]]
    (let [r (apply record "703" codes)]
      (is (= [] (s/flagged r)) (pr-str codes))
      (is (empty? (agents r)) (pr-str codes))
      (is (not (re-find #"<dc:(creator|contributor)>" (s/output :dc r))) (pr-str codes))))
  (doseq [codes [["690"] ["300" "090" "690"] ["690" "090" "100"] ["005"]]]
    (let [r (apply record "703" codes)]
      (is (= [] (s/flagged r)) (pr-str codes))
      (is (seq (agents r)) (pr-str codes)))))

(deftest the-audit-refuses-an-annotator-of-a-copy-among-the-agents-of-the-work
  (is (s/refused? :dc (record "703" "020") #(str/replace % #"<dc:description>[^<]*Noailles[^<]*</dc:description>" "<dc:contributor>Noailles, Anne</dc:contributor>")))
  (is (s/refused? :marc21 (record "703" "020") #(str/replace % #"<subfield code=\"5\">[^<]*</subfield>" ""))))
