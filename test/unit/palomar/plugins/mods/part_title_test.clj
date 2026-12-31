(ns palomar.plugins.mods.part-title-test
  "The number and name of a part in a MODS `titleInfo` (\"Vol. 1\") are read
   as natives, so that a target that does not write them reports them, each
   by its value. They were neither read nor reported (ADR 0103)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.mods.export :as mex]))

(def ^:private source
  (str "<modsCollection xmlns=\"http://www.loc.gov/mods/v3\"><mods>"
       "<titleInfo><nonSort>The </nonSort><title>sound of the movies</title>"
       "<subTitle>movie box</subTitle><partNumber>Vol. 1</partNumber><partName>Overtures</partName></titleInfo>"
       "<recordInfo><recordIdentifier>19222340</recordIdentifier></recordInfo>"
       "</mods></modsCollection>"))

(deftest a-part-number-and-name-are-read
  (let [as (:assertions (first (:records (convert/to-wemi :mods {} source))))
        v  (fn [p] (set (keep #(when (= p (:predicate %)) (:value %)) as)))]
    (is (= #{"Vol. 1"} (v :mods/part-number)))
    (is (= #{"Overtures"} (v :mods/part-name)))))

(deftest a-title-with-a-part-is-the-part-s-title
  ;; the series' title alone names another resource (ADR 0151, 0162)
  (let [as (:assertions (first (:records (convert/to-wemi :mods {} source))))]
    (is (= #{"The sound of the movies. Vol. 1. Overtures"}
           (set (keep #(when (and (= :canon/title (:predicate %)) (string? (:value %))) (:value %)) as)))))
  (let [src (str "<modsCollection xmlns=\"http://www.loc.gov/mods/v3\"><mods>"
                 "<titleInfo><title>Abbott &amp; Costello cartoons</title><partName>Two on the isle</partName></titleInfo>"
                 "<titleInfo type=\"alternative\"><title>Two on the isle</title></titleInfo>"
                 "<recordInfo><recordIdentifier>11624669</recordIdentifier></recordInfo></mods></modsCollection>")
        as  (:assertions (first (:records (convert/to-wemi :mods {} src))))]
    (is (= #{"Abbott & Costello cartoons. Two on the isle"}
           (set (keep #(when (and (= :canon/title (:predicate %)) (string? (:value %))) (:value %)) as))))
    (doseq [to [:dc :mods :marc21 :linked-art]]
      (is (= :faithful (fid/verdict (fid/audit {:from :mods :to to :source src}))) (name to)))))

(deftest a-target-that-does-not-write-them-reports-them
  (testing "the MODS export reports each as a dropped native"
    (let [rec    (first (:records (convert/to-wemi :mods {} source)))
          fields (set (keep #(when (= :dropped (dx/loss-category %)) (dx/loss-source-field %)) (mex/export-losses rec)))]
      (is (contains? fields :mods/part-number))
      (is (contains? fields :mods/part-name))))
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (testing (str (name to) " is audited faithful")
      (is (= :faithful (fid/verdict (fid/audit {:from :mods :to to :source source})))))))

(def ^:private about-a-part
  (str "<modsCollection xmlns=\"http://www.loc.gov/mods/v3\"><mods>"
       "<titleInfo><title>Genesis and its readers</title></titleInfo>"
       "<subject authority=\"lcsh\"><titleInfo><title>Bible</title><partName>Genesis</partName></titleInfo>"
       "<topic>Criticism, interpretation, etc</topic></subject>"
       "<recordInfo><recordIdentifier>22736953</recordIdentifier></recordInfo>"
       "</mods></modsCollection>"))

(deftest a-subject-title-keeps-the-part-it-names
  (testing "a subject about a part of a work names the part: the work's title alone is another, broader subject"
    (let [as (:assertions (first (:records (convert/to-wemi :mods {} about-a-part))))]
      (is (= #{"Bible. Genesis -- Criticism, interpretation, etc"}
             (set (keep #(when (and (= :canon/subject (:predicate %)) (string? (:value %))) (:value %)) as)))))))
