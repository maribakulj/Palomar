(require '[palomar.runtime :as rt]
         '[palomar.model :as model]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid]
         '[palomar.identity-check :as ic]
         '[palomar.identity-test]
         '[palomar.reconcile :as rec]
         '[clojure.string :as str])

(println "=== R1: merge-status is order-dependent ===")
(let [merge (var-get #'palomar.runtime/merge-assertion)
      base  {:id :r :kind :doc :assertions []}
      a     (model/assertion {:subject :r :predicate :canon/title :value "X" :status :accepted})
      b     (model/assertion {:subject :r :predicate :canon/title :value "X" :status :rejected})]
  (println "accepted then rejected ->" (-> base (merge a) (merge b) :assertions first :status))
  (println "rejected then accepted ->" (-> base (merge b) (merge a) :assertions first :status)))

(println "\n=== R2: fidelity audit vs a role-swapping exporter (DC) ===")
(def marc
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Hugo, Victor</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Un titre</subfield></datafield>"
       "<datafield tag=\"600\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Zola, Emile</subfield></datafield>"
       "</record>"))
(def wemi (first (:records (convert/to-wemi :marc21 {} marc))))
(def real (var-get #'palomar.convert/exporters))
(defn swap-dc [s]
  (-> s (str/replace "dc:creator" "TMPX") (str/replace "dc:subject" "dc:creator") (str/replace "TMPX" "dc:subject")))
(let [honest (fid/audit-record :dc wemi)
      out    (:output (convert/export-records :dc [wemi] {}))]
  (println "honest DC output:\n" out)
  (println "honest audit:" (select-keys honest [:checked :present :reported :unaccounted]))
  (with-redefs [palomar.convert/exporters (update-in real [:dc :render] (fn [f] (comp swap-dc f)))]
    (let [bad (:output (convert/export-records :dc [wemi] {}))
          aud (fid/audit-record :dc wemi)]
      (println "swapped DC output:\n" bad)
      (println "audit of swapped exporter:" (select-keys aud [:checked :present :reported :unaccounted])))))

(println "\n=== R2b: same on N-Triples, swapping two literal predicates on one node ===")
(let [out (:output (convert/export-records :ntriples [wemi] {}))]
  (println (count (str/split-lines out)) "triples; predicates:")
  (doseq [p (sort (distinct (map #(second (str/split % #" ")) (str/split-lines out))))] (println "  " p)))

(println "\n=== R3: identity-check cost vs batch size ===")
(def named (var-get #'palomar.identity-test/named))
(def prop  (var-get #'palomar.identity-test/prop))
(def curate-all (var-get #'palomar.identity-test/curate-all))
(defn batch [n]
  (let [rs (mapv #(named (keyword "doc" (str "r" %)) (str "Nom" % ", Prenom")) (range n))
        ps (mapv #(prop (keyword "doc" (str "r" %)) (str "Nom" % ", Prenom") (str "https://isni.org/isni/" (format "%016d" %)) :propose "1800-1870") (range n))]
    (curate-all (rec/align-agents rs ps))))
(doseq [n [250 500 1000 2000 4000]]
  (let [b  (batch n)
        _  (ic/with-conflicts b)
        t0 (System/nanoTime)
        _  (ic/with-conflicts b)
        ms (/ (- (System/nanoTime) t0) 1e6)]
    (println (format "n=%5d  with-conflicts %8.1f ms  (%.3f ms/record)" n ms (/ ms n)))))
(shutdown-agents)
