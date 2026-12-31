(ns palomar.eval.showcase-boundary-test
  "Step-zero of the audit (ADR 0016): outside the Madame Bovary showcase, the BnF
   bibliographic records in our fixtures carry no `f145 $3` Work-authority link, so
   no Work is stated. Each titled
   record still embodies an Expression of its own, stated, and proposes a Work
   from its author (ADR 0070). This demonstrates, on real BnF data across genres,
   that the *identified* WEMI (a stated Work) is concentrated
   in the showcase rather than general (the audit's C1 point). The companion
   bovary-c2 eval measures fidelity where the link *is* present; this one
   establishes how rarely that is."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.plugins.intermarc :as intermarc]
            [palomar.plugins.intermarc.wemi :as wemi]
            [palomar.plugins.lrmoo.view :as view]))

(def base "test/fixtures/documentary/intermarc/sru/")

(def showcase "intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml")

(def off-showcase
  ["intermarcXchange/bib-victor-hugo-start1-max30.xml"
   "intermarcXchange/bib-julien-gracq-start1-max30.xml"
   "intermarcXchange/bib-monographies-start1-max30.xml"
   "intermarcXchange/bib-periodiques-start1-max30.xml"
   "intermarcXchange/bib-youth-start1-max30.xml"
   "intermarcXchange/bib-music-recordings-start1-max30.xml"
   "intermarcXchange-anl/bib-gracq-analytiques-start1-max20.xml"
   "intermarcXchange-anl/bib-youth-analytiques-start1-max20.xml"])

(defn- derive-all [file]
  (mapv wemi/derive-wemi (intermarc/ingest (slurp (str base file)) {})))

(defn- statuses [r p] (set (keep #(when (= p (:predicate %)) (:status %)) (:assertions r))))

(defn- linked-works
  "The Works record `r` states it realises: those a `145 $3` link names
   (ADR 0171), not one proposed from its author and title."
  [r]
  (distinct (keep #(when (and (= :lrmoo/R3_is_realised_in (:predicate %)) (= :asserted (:status %))) (:subject %)) (:assertions r))))

(deftest off-showcase-yields-no-identified-wemi
  (doseq [file off-showcase]
    (testing file
      (let [rs (derive-all file)]
        (is (seq rs))
        (is (every? #(= 1 (count (view/manifestations %))) rs))       ; one Manifestation each
        (is (every? #(empty? (linked-works %)) rs))                   ; ...no stated Work
        (is (every? #(<= (count (view/expressions %)) 1) rs))         ; ...at most its own
        (is (every? #(every? #{:asserted} (statuses % :lrmoo/R4_embodies)) rs))
        (is (every? #(every? #{:proposed} (statuses % :lrmoo/R3_is_realised_in)) rs))))))  ; ...its Work only proposed

(deftest wemi-projection-is-concentrated-in-the-showcase
  (let [off       (mapcat derive-all off-showcase)
        n-off     (count off)
        works-off (reduce + (map #(count (linked-works %)) off))
        own-off   (count (filter #(seq (view/expressions %)) off))
        bovary    (derive-all showcase)
        n-bov     (count bovary)
        work-bov  (count (filter #(seq (linked-works %)) bovary))
        total     (+ n-off n-bov)]
    (testing "the off-showcase genres state no Work"
      (is (<= 200 n-off))      ; 8 genres, ~220 records
      (is (zero? works-off)))
    (testing "the showcase is the only place a 145-linked Work appears"
      (is (= 28 work-bov)))
    (testing "the identified WEMI reaches a small minority overall"
      (is (< (/ work-bov total) 1/8)))   ; 28 / ~250 ≈ 11%
    (testing "every off-showcase record with a title embodies its own Expression"
      (is (< (* 9 n-off) (* 10 own-off))))
    (println (format "Showcase boundary: off-showcase recs=%d linked-works=%d own-expr=%d | showcase linked=%d/%d | identified=%d/%d (%.1f%%)"
                     n-off works-off own-off work-bov n-bov
                     work-bov total (* 100.0 (/ work-bov total))))))
