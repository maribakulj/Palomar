(ns palomar.large-record-test
  "The time a record takes grows with its length, not with its square: many
   fields, and long runs of spaces and marks. The bounds are far above what a
   slow machine takes, and far below what a quadratic step would."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]))

(defn- seconds [f] (let [t (System/nanoTime)] (f) (/ (- (System/nanoTime) t) 1e9)))

(deftest many-publication-fields
  (let [r    (s/record :marc21 (apply s/marc21 ["24510" "a" "T"]
                                      (for [i (range 300)] ["264 1" "a" (str "Place" i " :") "b" (str "Pub " i ",") "c" (str (+ 1500 i) ".")])))]
    (is (> 15 (seconds #(s/output :linked-art r))))
    (is (> 20 (seconds #(s/audit :linked-art r))))))

;; agents that share a forename, each name joined of its own field's subfields
(deftest many-agents
  (let [src (apply s/unimarc ["2001 " "a" "T"]
                   (for [i (range 400)] ["702 1" "a" (str "Nom" i) "b" "Jean" "4" "730"]))
        r   (atom nil)]
    (is (> 15 (seconds #(reset! r (s/record :unimarc src)))))
    (is (> 15 (seconds #(s/output :marc21 @r))))
    (is (> 30 (seconds #(s/audit :marc21 @r))))))

(deftest long-runs
  (doseq [c [" " "," "." ":" "(" "[" "1" "a "]
          :let [run (str/join (repeat 20000 c))]]
    (testing (pr-str c)
      (is (> 60 (seconds (fn []
                           (let [r (s/record :marc21 (s/marc21 ["24510" "a" (str "T" run "x") "c" (str "b" run "x")]
                                                               ["1001 " "a" (str "N" run "x") "d" (str "1" run "x")]
                                                               ["020  " "a" (str "2" run "x")]
                                                               ["264 1" "a" (str "P" run "x") "b" (str "E" run "x") "c" (str "1998" run "x")]
                                                               ["500  " "a" (str "N" run "x")] ["650 0" "a" (str "S" run "x")]))]
                             (doseq [to s/targets] (s/output to r))))))))))
