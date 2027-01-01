(ns palomar.plugins.agent-ids-rdf-test
  "The RDF view writes an agent's authority record and identifiers on the
   node of the actor it writes for that agent: actor —P1_is_identified_by→
   E42_Identifier —P190_has_symbolic_content→ \"id\" (ADR 0111)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc-field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc-source
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">idsrdf1</controlfield>"
       (marc-field "100" "1" " " "a" "Hugo, Victor" "e" "author." "0" "(DE-588)118554727"
                   "1" "http://id.loc.gov/rwo/agents/n79091479")
       (marc-field "245" "1" "0" "a" "Hernani")
       (marc-field "700" "1" " " "a" "Dupont, Jean" "4" "edt" "0" "(DE-588)2")
       (marc-field "700" "1" " " "a" "Martin, Paul" "4" "fmo" "0" "(DE-588)1")
       "</record></collection>"))

(def ^:private crm "http://www.cidoc-crm.org/cidoc-crm/")

(defn- identified
  "`#{[actor-name id]}`: each id an N-Triples `out` writes as an E42 of a
   node that has a name."
  [out]
  (let [ts    (for [l (str/split-lines out)
                    :let [[_ s p o] (re-matches #"(<[^>]+>|_:\S+) <([^>]+)> (.+) \.\s*" l)] :when s]
                [s p o])
        lit   (fn [o] (second (re-matches #"\"(.*)\"(?:@\S+|\^\^\S+)?" o)))
        by    (group-by first ts)
        appel (fn [o] (some (fn [[_ p2 o2]] (and (= p2 "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")
                                                 (= o2 (str "<" crm "E41_Appellation>"))))
                            (by o)))
        named (fn [n] (some (fn [[_ p o]] (when (and (= p (str crm "P1_is_identified_by")) (appel o))
                                            (some (fn [[_ p2 o2]] (when (= p2 (str crm "P190_has_symbolic_content")) (lit o2)))
                                                  (by o))))
                            (by n)))]
    (set (for [[s p o] ts
               :when (= p (str crm "P1_is_identified_by"))
               :when (some (fn [[_ p2 o2]] (and (= p2 "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")
                                                (= o2 (str "<" crm "E42_Identifier>"))))
                           (by o))
               :let [id (some (fn [[_ p2 o2]] (when (= p2 (str crm "P190_has_symbolic_content")) (lit o2))) (by o))
                     nm (some (fn [[_ p2 o2]] (when (= p2 (str crm "P190_has_symbolic_content")) (lit o2))) (by s))]
               :when id]
           [(or nm (named s)) id]))))

(deftest an-actor-s-node-is-identified-by-its-agent-s-ids
  (let [out (:output (convert/convert {:from :marc21 :to :ntriples :source marc-source}))]
    (is (= #{["Hugo, Victor" "(DE-588)118554727"] ["Hugo, Victor" "http://id.loc.gov/rwo/agents/n79091479"]}
           (set (filter #(= "Hugo, Victor" (first %)) (identified out)))))
    (is (= #{["Dupont, Jean" "(DE-588)2"]} (set (filter #(= "Dupont, Jean" (first %)) (identified out)))) "an added entry is an actor too (ADR 0199)")
    (testing "an agent the view writes no actor for (a former owner of a copy) keeps its ids reported"
      (is (not (str/includes? out "(DE-588)1\"")))
      (let [loss (:loss (convert/export-records :ntriples (:records (convert/to-wemi :marc21 {} marc-source)) {}))]
        (is (some #(= :canon/agent-authority (get-in % [:detail :loss/source-field])) loss))))))

(deftest every-round-trip-is-faithful
  (doseq [to [:ntriples :turtle :jsonld]]
    (testing (name to)
      (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source marc-source :export {:with-proposals? false}})))))))
