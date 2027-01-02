(ns palomar.printer-options-test
  "What Palomar digests it prints first, and the printer's options are the
   caller's: a REPL sets a `*print-length*`, a tool namespace maps or metadata."
  (:require [clojure.test :refer [deftest is]]
            [palomar.ir :as ir]
            [palomar.marc-source :as s]
            [palomar.model :as model]))

(defn- hostile [f]
  (binding [*print-length* 1 *print-level* 1 *print-namespace-maps* true *print-meta* true *print-readably* false *print-dup* true] (f)))

(deftest an-id-is-of-its-key-whatever-the-printer
  (doseq [k [["a" "b"] ["a" ^{:m 1} ["b" "c"]] "ark:/12148/cb1"]
          f [#(model/mint-entity-id :lrmoo/F1_Work k) #(model/mint-entity-id-v1 :lrmoo/F1_Work k) #(model/content-digest {:a/b k :a/c #{1 2}} 16)]]
    (is (= (f) (hostile f)) (pr-str k)))
  (is (not= (hostile #(model/mint-entity-id :lrmoo/F1_Work ["a" "b"])) (hostile #(model/mint-entity-id :lrmoo/F1_Work ["a" "c"])))))

(deftest a-record-is-converted-and-audited-alike-whatever-the-printer
  (let [src  (s/intermarc ["245  " "a" "Les Misérables"] ["100  " "3" "11907966" "a" "Hugo" "m" "Victor" "d" "1802-1885" "4" "0070"] ["606  " "3" "1" "a" "Misère" "x" "Histoire"]
                          ["260  " "a" "Paris" "c" "Hetzel" "d" "1862"])
        made (fn [] (let [r (s/record :intermarc src)]
                      {:ids (map :id (concat (:assertions r) (:entities r))) :line (ir/->edn-line r)
                       :outs (mapv #(s/output % r) s/targets) :verdicts (mapv #(s/verdict % r) s/targets)}))
        a    (made)
        b    (hostile made)]
    (is (= (:ids a) (:ids b)))
    (is (= (:line a) (:line b)))
    (is (= (:outs a) (:outs b)))
    (is (= (repeat 5 :faithful) (:verdicts a) (:verdicts b)))))
