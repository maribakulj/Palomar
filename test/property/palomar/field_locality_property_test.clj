(ns palomar.field-locality-property-test
  "What an INTERMARC field says does not depend on the fields beside it, nor on
   what attests its values (ADR 0320). The fields generated are short of texts on
   purpose: the faults of a reading that groups values again are those of a value
   said twice."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [clojure.test.check :as tc]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [palomar.plugins :as plugins]
            [palomar.plugins.intermarc :as intermarc]
            [palomar.plugins.mapping :as mapping]
            [palomar.runtime :as runtime]))

(def ^:private reading
  (delay (let [reg (plugins/register plugins/empty-registry intermarc/plugin)]
           (mapping/compile-mappings (plugins/all-mappings reg) (plugins/effective-transforms reg)))))

(defn- field-xml [[tag sfs]]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\"1\" ind2=\" \">"
       (str/join (for [[c v] sfs] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- record
  "The record of `fields` after a main entry and a title, which say nothing of them."
  [fields]
  (first (intermarc/ingest (str "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" id=\"ark:/12148/cb000000001\" type=\"Bibliographic\">"
                                (str/join (map field-xml (list* ["100" [["a" "Entry"]]] ["245" [["a" "Title"]]] fields)))
                                "</mxc:record>")
                           {})))

(defn- floor
  "What the mappings read of `r`, each string with the coords of its node."
  [r]
  (let [as   (filter #(= "canon" (namespace (:predicate %))) (:assertions (:record (runtime/run-phase r @reading :normalize))))
        node (group-by :subject as)]
    (into #{} (for [{s :subject p :predicate v :value} as :when (string? v)]
                [p v (when (not= s (:id r)) (into #{} (keep (fn [a] (when (keyword? (:value a)) [(:predicate a) (:value a)]))) (node s)))]))))

(def ^:private field
  (gen/let [tag (gen/elements ["700" "710" "331" "337" "309"])
            sfs (gen/vector (gen/tuple (gen/elements ({"700" ["a" "m" "e"] "710" ["a" "b" "c"] "331" ["a" "e" "f"] "337" ["k" "a"] "309" ["a" "v"]} tag))
                                       (gen/elements ["Direction" "Bureau" "France"]))
                            1 5)]
    [tag sfs]))

(deftest a-field-is-read-alone
  (let [r (tc/quick-check 300 (prop/for-all [fields (gen/vector field 1 4)]
                                            (= (floor (record fields)) (into (floor (record [])) (mapcat #(floor (record [%]))) fields)))
                          :seed 310)]
    (is (:pass? r) (pr-str (get-in r [:shrunk :smallest])))))

(deftest a-reading-does-not-depend-on-its-evidence
  (let [r (tc/quick-check 200 (prop/for-all [fields (gen/vector field 1 4)]
                                            (let [r (record fields)]
                                              (= (floor r) (floor (update r :assertions (partial mapv #(update % :provenance dissoc :evidence)))))))
                          :seed 310)]
    (is (:pass? r) (pr-str (get-in r [:shrunk :smallest])))))
