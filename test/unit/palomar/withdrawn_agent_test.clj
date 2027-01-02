(ns palomar.withdrawn-agent-test
  "Nothing is said of an agent whose name a curator took out of force: no name,
   no function, no dates, in any target; and of one whose name is superseded,
   all of it by the name that replaces it."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.curate :as curate]
            [palomar.marc-source :as s]))

(def ^:private records
  (delay
    {:marc21    (s/record :marc21 (s/marc21 ["24510" "a" "Les misérables"] ["1001 " "a" "Hugo, Victor," "d" "1802-1885," "e" "author."]))
     :unimarc   (s/record :unimarc (s/unimarc ["2001 " "a" "Les misérables"] ["700 |" "a" "Hugo" "b" "Victor" "f" "1802-1885" "4" "070"]))
     :intermarc (s/record :intermarc (s/intermarc ["245  " "a" "Les misérables"] ["100  " "a" "Hugo" "m" "Victor" "d" "1802-1885" "4" "0070"]))}))

(def ^:private targets (into s/targets [:crm-only :turtle]))

(defn- name-claim [r]
  (first (filter #(and (= :canon/agent (:predicate %)) (string? (:value %)) (str/includes? (:value %) "Hugo")) (:assertions r))))

(defn- ruled [r status]
  (let [c (name-claim r)]
    (update r :assertions (partial mapv #(if (= c %) (assoc % :status status) %)))))

(deftest an-agent-whose-name-is-out-of-force-is-not-spoken-of
  (doseq [[from r] @records status [:rejected :superseded :retracted] to targets
          :let [out (s/output to (ruled r status))]
          ;; the record writes it before
          :when (is (re-find #"Hugo" (s/output to r)) (str from " " to))]
    (testing (str from " " status " " to)
      (is (str/includes? out "mis") "the title stays")
      (is (not (re-find #"Hugo|1802|1885" out)))
      (is (not (re-find #"(?i)P14_carried_out_by|<namePart>|dc:creator|tag=\"[17]00\"|carried_out_by" out))))))

(deftest a-superseded-name-gives-place-to-the-one-that-replaces-it
  (doseq [[from r] @records to targets
          :let [c   (name-claim r)
                out (s/output to (:record (curate/supersede r c (assoc (select-keys c [:subject :predicate]) :value "Hugo, Victor-Marie") "a fuller name")))]]
    (testing (str from " " to)
      (is (str/includes? out "Hugo, Victor-Marie"))
      (is (not (re-find #"Hugo, Victor[^-]" out))))))

(deftest a-group-s-corrected-name-is-the-whole-of-its-heading
  (let [r (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["71002" "a" "France" "b" "Ministère" "4" "070"]))
        c (first (filter #(and (= :canon/agent (:predicate %)) (string? (:value %))) (:assertions r)))]
    (doseq [v ["France" "France. Ministère de la culture"]
            :let [out (s/output :marc21 (:record (curate/supersede r c (assoc (select-keys c [:subject :predicate]) :value v) "the whole name")))]]
      (is (str/includes? out (str "<subfield code=\"a\">" v "</subfield>")))
      (is (not (str/includes? out "<subfield code=\"b\">Ministère"))))))

(deftest dates-out-of-force-are-written-nowhere
  (doseq [[from r] @records :when (not= :marc21 from) to targets
          :let [r (update r :assertions (partial mapv #(cond-> % (= "1802-1885" (:value %)) (assoc :status :rejected))))]]
    (testing (str from " " to)
      (is (str/includes? (s/output to r) "Hugo"))
      (is (not (re-find #"1802|1885" (s/output to r)))))))
