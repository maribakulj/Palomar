(require '[palomar.convert :as convert] '[palomar.model :as model] '[palomar.ir :as ir]
         '[palomar.identity-check :as ic] '[palomar.identity-test] '[palomar.reconcile :as rec])
(doseq [[from f] [[:intermarc "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"]
                  [:lido "test/fixtures/documentary/lido/staedel-lido-wrap.xml"]]]
  (let [rs (:records (convert/to-wemi from {:validate? false} (slurp f)))
        as (mapcat :assertions rs)
        np (count (remove :provenance as))]
    (println from (count rs) "records," (count as) "assertions;"
             np "without provenance (" (format "%.1f%%" (* 100.0 (/ np (max 1 (count as))))) ");"
             "status freq" (frequencies (map :status as))
             "; consistent?" (every? model/record-consistent? rs))
    (println "  sample without provenance:" (some->> (remove :provenance as) first (#(select-keys % [:predicate :status]))))))
(println "\nP1-04: ir/read-records accepts an inconsistent record (dangling subject):")
(let [r (model/record {:id :doc/x :kind :doc :assertions [(model/assertion {:subject :doc/nobody :predicate :canon/title :value "t"})]})]
  (println "  record-consistent?" (model/record-consistent? r)
           " read back ok?" (try (count (ir/read-records (str "{:palomar/ir " ir/version " :record " (pr-str r) "}\n"))) (catch Exception e (str "refused: " (.getMessage e))))))
(println "\nR3 bis: identity-check at larger n")
(def named (var-get #'palomar.identity-test/named))
(def prop  (var-get #'palomar.identity-test/prop))
(def curate-all (var-get #'palomar.identity-test/curate-all))
(defn batch [n]
  (curate-all (rec/align-agents (mapv #(named (keyword "doc" (str "r" %)) (str "Nom" % ", Prenom")) (range n))
                                (mapv #(prop (keyword "doc" (str "r" %)) (str "Nom" % ", Prenom") (str "https://isni.org/isni/" (format "%016d" %)) :propose "1800-1870") (range n)))))
(doseq [n [1000 2000 4000 8000]]
  (let [b (batch n) _ (ic/with-conflicts b) t0 (System/nanoTime) _ (ic/with-conflicts b) ms (/ (- (System/nanoTime) t0) 1e6)]
    (println (format "  n=%5d  %9.1f ms" n ms))))
(shutdown-agents)
