(ns palomar.hal-structures-test
  "HAL's Dublin Core writes in `dc:contributor` its affiliation structures
   (\"Laboratoire X (LX) ; Université Y (UY)\"), its funders and its
   depositor. Dublin Core states no kind of agent: no target writes such a
   value as a person's name (a MODS `personal` name, a Linked Art
   `Person`; MARC 21 refuses a Dublin Core record)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]))

(def ^:private structure "MÉDIATIONS - Sciences des lieux, sciences des liens ; Sorbonne Université (SU)")

(def ^:private oai
  (str "<OAI-PMH xmlns=\"http://www.openarchives.org/OAI/2.0/\"><responseDate>2026-12-01T00:00:00Z</responseDate>"
       "<request verb=\"GetRecord\" metadataPrefix=\"oai_dc\" identifier=\"oai:HAL:hal-00000001v1\">http://api.archives-ouvertes.fr/oai/hal/</request>"
       "<GetRecord><record><header><identifier>oai:HAL:hal-00000001v1</identifier><datestamp>2026-01-01</datestamp></header>"
       "<metadata><oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title xml:lang=\"fr\">Un article</dc:title><dc:creator>Dupont, Jeanne</dc:creator>"
       "<dc:contributor>" structure "</dc:contributor><dc:date>2020</dc:date>"
       "</oai_dc:dc></metadata></record></GetRecord></OAI-PMH>"))

(defn- out [to] (:output (convert/convert {:from :oai :to to :source oai})))

(deftest a-structure-is-no-person
  (testing "MODS: a name of no type"
    (let [m (out :mods)]
      (is (str/includes? m "Sorbonne Université (SU)"))
      (is (not (re-find #"<name type=\"personal\">(?:(?!</name>).)*Sorbonne" m)))))
  (testing "MARC 21: a Dublin Core record is refused, so no personal entry"
    (is (= 1 (:refused (convert/convert {:from :oai :to :marc21 :source oai})))))
  (testing "Linked Art: no Person"
    (let [docs (map json/read-str (remove str/blank? (str/split-lines (out :linked-art))))
          persons (for [d docs n (tree-seq coll? seq d) :when (and (map? n) (= "Person" (get n "type")))] (get n "_label"))]
      (is (not-any? #(str/includes? (str %) "Sorbonne") persons)))))
