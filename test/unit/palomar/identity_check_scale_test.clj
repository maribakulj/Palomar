(ns palomar.identity-check-scale-test
  "The identity check an RDF export runs over the records it writes is
   linear in their number (remediation 2026-12, A1): a batch of curated
   claims, none in conflict, is checked in a time that grows with the
   batch, not with its square."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.agent-dates :as dates]
            [palomar.curate :as curate]
            [palomar.identity :as identity]
            [palomar.identity-check :as ic]
            [palomar.model :as model]
            [palomar.reconcile :as rec]))

(def ^:private curator {:by "curator@example.org"})

(defn- batch
  "`n` records, each naming one agent, each agent accepted by a curator for
   its own ISNI, with life dates: no conflict to find."
  [n]
  (let [rid   #(keyword "doc" (str "r" %))
        nm    #(str "Nom" % ", Prenom")
        recs  (mapv #(model/record {:id (rid %) :kind :doc
                                    :assertions [(model/assertion {:subject (rid %) :predicate :canon/agent :value (nm %)})]})
                    (range n))
        props (mapv (fn [i]
                      {:name (nm i) :authority-id (format "https://isni.org/isni/%016d" i) :authority-label (nm i)
                       :certifiable? true :status :proposed :score 0.97 :match-weight 9.0 :decision :propose
                       :mention {:name (nm i) :record (rid i) :dates (dates/parse-life-dates "1800-1870")}
                       :evidence {:name-score 1.0 :dates {:verdict :unknown :mention (dates/parse-life-dates "1800-1870")}}})
                    (range n))]
    (mapv (fn [r] (reduce (fn [r a] (if (and (identity/relation? (:predicate a)) (model/pending? a))
                                      (:record (curate/decide-one r a :accept "a curator's decision" curator))
                                      r))
                          r (:assertions r)))
          (rec/align-agents recs props))))

(defn- ms [f]
  (let [t0 (System/nanoTime)] (f) (/ (- (System/nanoTime) t0) 1e6)))

(deftest the-export-identity-check-is-linear-in-the-batch
  (let [small (batch 5000)
        large (batch 20000)]
    (testing "the setting: every record has one accepted claim, and none conflicts"
      (is (= 20000 (count (filter #(and (= identity/authority-match (:predicate %)) (model/in-force? %))
                                  (mapcat :assertions large)))))
      (is (empty? (ic/conflicts large))))
    ;; warm the JIT on both sizes, then measure
    (ic/with-conflicts small) (ic/with-conflicts large)
    (let [t-small (ms #(ic/with-conflicts small))
          t-large (ms #(ic/with-conflicts large))]
      (testing "20 000 records in a few seconds (about 10 minutes when quadratic)"
        (is (< t-large 15000.0) (str "20 000 records took " (long t-large) " ms")))
      (testing "four times the records, well under sixteen times the time"
        (is (< t-large (* 8 (max t-small 50.0)))
            (str "5 000: " (long t-small) " ms, 20 000: " (long t-large) " ms"))))))
