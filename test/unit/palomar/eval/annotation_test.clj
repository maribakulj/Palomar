(ns palomar.eval.annotation-test
  "The annotation template of the independently annotated corpus
   (docs/eval/annotation/): it is read, checked, and two annotators'
   files are compared before any adjudication."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.eval.annotation :as an]))

(def ^:private header (first (str/split-lines (slurp an/template-file))))

(defn- tsv [& rows] (str/join "\n" (cons header (map #(str/join "\t" %) rows))))

(defn- row [id annotator decision authority]
  [id "r1" "library-bnf" "intermarc" "700" "Martin, Jean" "Livre, 1890" annotator decision (or authority "") "certain" "R1" "why"])

(deftest the-template-is-read-and-checked
  (testing "the committed template, its two examples included"
    (let [rs (an/read-annotations (slurp an/template-file))]
      (is (= 2 (count rs)))
      (is (= #{:link :unsure} (set (map :decision rs))))
      (is (empty? (mapcat an/problems rs)))))
  (testing "a link needs an authority id, a decision is one of four, a confidence one of three"
    (let [[a b c] (an/read-annotations (tsv (row "m1" "A1" "link" nil) (row "m2" "A1" "maybe" nil)
                                            (assoc (row "m3" "A1" "none" nil) 10 "sure")))]
      (is (= [:link-without-authority] (an/problems a)))
      (is (= [:unknown-decision] (an/problems b)))
      (is (= [:unknown-confidence] (an/problems c)))))
  (testing "a header that is not the template's is refused"
    (is (thrown? clojure.lang.ExceptionInfo (an/read-annotations "id\tdecision\nm1\tlink")))))

(deftest two-annotators-are-compared-before-adjudication
  (let [a (an/read-annotations (tsv (row "m1" "A1" "link" "X") (row "m2" "A1" "link" "X") (row "m3" "A1" "none" nil)
                                    (row "m4" "A1" "link" "X") (row "m5" "A1" "not-an-agent" nil)))
        b (an/read-annotations (tsv (row "m1" "A2" "link" "X") (row "m2" "A2" "link" "Y") (row "m3" "A2" "none" nil)
                                    (row "m4" "A2" "unsure" nil) (row "m6" "A2" "none" nil)))
        r (an/agreement a b)]
    (is (= 4 (:both r)) "m5 and m6 are annotated by one only")
    (is (= 2 (:agreed r)))
    (is (= {:id-differs 1 :link-vs-unsure 1} (:disagreements r)))
    (is (= [["m2" :id-differs] ["m4" :link-vs-unsure]] (map (juxt :mention-id :kind) (:cases r))))
    (testing "Cohen's kappa on the decision, from the observed and the expected agreement"
      ;; decisions: m1 link/link, m2 link/link, m3 none/none, m4 link/unsure
      ;; po = 3/4; pe = (3/4 * 2/4) + (1/4 * 1/4) + (0 * 1/4) = 7/16
      (is (< (Math/abs (- (:kappa r) (/ (- 0.75 0.4375) (- 1 0.4375)))) 1e-9)))
    (is (= 0.5 (:same-authority r)) "of the two both linked to some authority, m1 and m2, one agrees")))
