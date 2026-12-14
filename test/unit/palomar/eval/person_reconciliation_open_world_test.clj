(ns palomar.eval.person-reconciliation-open-world-test
  "The open-world harness on synthetic distractors: an authority extract
   written as lobid GND lines and indexed, holding a record of a test
   person under another identifier, namesakes of two no-match mentions (one
   linked to another person's BnF record, one to none) and noise that
   shares no blocking key with any mention. No figure of the real replay is
   asserted: it has not been run."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [palomar.authority-index :as index]
            [palomar.eval.person-reconciliation-external :as ext]
            [palomar.eval.person-reconciliation-hard :as hard]
            [palomar.eval.person-reconciliation-open-world :as ow]
            [palomar.reconcile :as reconcile]
            [palomar.reconciliation :as rc]))

(def ^:private christine ["cb348787923" "f" 0 0])
(def ^:private anslay ["cb44350467z" "g" 0 0])
(def ^:private gerson ["cb34600394z" "f" 0 1])

(def ^:private dup "https://d-nb.info/gnd/TEST-DUP")
(def ^:private other "https://d-nb.info/gnd/TEST-OTHER")
(def ^:private open "https://d-nb.info/gnd/TEST-OPEN")

(defn- record [id label same]
  (json/write-str (cond-> {"id" id "type" ["Person" "DifferentiatedPerson"] "preferredName" label}
                    same (assoc "sameAs" [{"id" same}]))))

(defn- noise-name [^java.util.Random rnd]
  (apply str "Qx" (repeatedly 7 #(char (+ 97 (.nextInt rnd 26))))))

(defn- extract!
  "Writes the synthetic dump and indexes it: the index's path."
  []
  (let [dir  (doto (io/file (System/getProperty "java.io.tmpdir") (str "palomar-ow-" (System/nanoTime))) .mkdirs)
        dump (io/file dir "gnd.jsonl")
        idx  (io/file dir "gnd.idx")
        rnd  (java.util.Random. 20261214)]
    (spit dump (str (record dup "Pizan, Christine de" "https://data.bnf.fr/ark:/12148/cb11896834x") "\n"
                    (record other "Anslay, Brian" "http://catalogue.bnf.fr/ark:/12148/cb11907488q") "\n"
                    (record open "Gerson, Jean" nil) "\n"
                    (apply str (for [i (range 300)]
                                 (str (record (str "https://d-nb.info/gnd/TEST-N" i)
                                              (str (noise-name rnd) ", " (noise-name rnd)) nil) "\n")))))
    (index/build! (str dump) (str idx) {:built "2026-12-14"})
    (str idx)))

(def ^:private idx (delay (extract!)))

(defn- bench
  "O5's benchmark, its scored mentions cut to the three planted ones and
   the first 30 others."
  []
  (let [b    (ext/load-benchmark)
        ms   (filterv :split (:mentions b))
        keep (into #{christine anslay gerson} (map :id (take 30 ms)))]
    (assoc b :mentions (filterv #(or (not (:split %)) (keep (:id %))) (:mentions b)))))

(deftest a-bnf-number-is-read-from-either-host
  (is (= #{"11896834" "11907488"}
         (ow/bnf-numbers ["https://data.bnf.fr/ark:/12148/cb11896834x" "http://catalogue.bnf.fr/ark:/12148/cb11907488q"
                          "http://viaf.org/viaf/123"]))))

(deftest the-open-pool-is-o5-s-then-the-extract-s
  (let [b    (ext/load-benchmark)
        open (ow/open-pool (:pool b) (index/read-index @idx))
        ms   (filterv :split (:mentions b))]
    (testing "O5's entries first, in their order, then the 303 extract entries"
      (is (= (count (:entries open)) (+ (count (:pool b)) 303)))
      (is (= (map :id (:pool b)) (map :id (take (count (:pool b)) (:entries open)))))
      (is (= {dup #{"11896834"} other #{"11907488"}} (:same-as open))))
    (testing "noise that shares no blocking key with a mention is never compared"
      (is (not-any? #(re-find #"TEST-N" (:id %)) (mapcat #((:block open) (:text %)) ms))))
    (testing "the blocking lookup loses nothing: each model's proposals are those of the full scan"
      (doseq [file ["palomar/models/agent-match.edn" "palomar/models/agent-match-n3.edn"]
              :let [model (:model (rc/read-model file))]
              m (take 40 ms)
              :let [mention [{:name (hard/inverted (:text m)) :dates nil}]
                    full    (reconcile/agent-candidates mention (:entries open) {:model model})
                    blocked (reconcile/agent-candidates mention (:entries open) {:model model :block (:block open)})]]
        (is (= (select-keys full [:proposals :abstained]) (select-keys blocked [:proposals :abstained]))
            (str file " " (:text m)))))))

(deftest a-link-to-an-extract-entry-is-adjudicated
  (let [b    (bench)
        out  (ow/run (ow/protocol) b @idx)
        rows (:rows out)
        jac  (into {} (map (juxt :id identity)) (:a-jaccard rows))]
    (testing "every link to an extract entry is settled or listed, none twice"
      (is (every? #{:pool :equivalent :false-merge :unsettled} (keep :adjudication (mapcat val rows)))))
    (testing "a namesake whose BnF record is another person's is a false merge"
      (is (= other (:link (jac anslay))))
      (is (= :false-merge (:adjudication (jac anslay)))))
    (testing "a namesake with no BnF record is left to a hand, with no engine named"
      (is (= open (:link (jac gerson))))
      (is (= :unsettled (:adjudication (jac gerson))))
      (is (some #{[gerson open]} (:to-adjudicate out))))
    (testing "a link to a test person's other record is correct"
      (is (every? #(= :equivalent (:adjudication %)) (filter #(= dup (:link %)) (mapcat val rows)))))
    (testing "the settled reading moves the hand's answers, nothing else"
      (let [open-p    (ow/open-pool (:pool b) (index/read-index @idx))
            answers   (into {} (for [p (:to-adjudicate out)] [p (if (= p [gerson open]) :same :different)]))
            pess      (get-in (ow/figures open-p b rows nil :pessimistic) [:results :a-jaccard :all])
            settled   (get-in (ow/figures open-p b rows answers :settled) [:results :a-jaccard :all])]
        (is (= (inc (:correct pess)) (:correct settled)))
        (is (= (dec (:false-merges pess)) (:false-merges settled)))
        (is (= (inc (:linked pess)) (:linked settled)) "the no-match mention settled :same is relabelled linked")
        (is (thrown? clojure.lang.ExceptionInfo (ow/figures open-p b rows {} :settled))
            "a settled reading with an unanswered pair is refused")))
    (testing "the test person's other record is one of its accepted ids"
      (let [open-p (ow/open-pool (:pool b) (index/read-index @idx))
            ms     (filterv :split (:mentions b))]
        (is (contains? (get (ow/accepted open-p ms {}) christine) dup))))))

(deftest the-engines-are-o5-s
  (let [k [:id :model :file-sha256 :sha256 :weights :thresholds]]
    (is (= (map #(select-keys % k) (:engines (ext/protocol)))
           (map #(select-keys % k) (:engines (ow/protocol)))))))

(deftest the-freeze-holds
  (let [f (hard/read-edn (:freeze ow/files))
        s (ow/freeze-state)]
    (doseq [k [:protocol :code :doc]]
      (is (= (get-in f [k :sha256]) (get-in s [k :sha256])) (str "the frozen " (name k) " has changed")))))

(deftest the-run-refuses-another-index-and-a-second-run
  (let [dir   (doto (io/file (System/getProperty "java.io.tmpdir") (str "palomar-ow-guard-" (System/nanoTime))) .mkdirs)
        files (assoc ow/files
                     :fetch-log (str (io/file dir "fetch-log.edn"))
                     :run (str (io/file dir "run.edn")))]
    (with-redefs [ow/files files]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"states why" (ow/record-fetch! {:extract :fallback :dump @idx :idx @idx :url "x"})))
      (spit (:fetch-log files) (pr-str {:index {:sha256 "not-this-index"}}))
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"not the one fetch-log.edn recorded" (ow/check-frozen! @idx)))
      (spit (:run files) "{}")
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"run once" (ow/run-once! @idx))))))
