(ns palomar.corrected-part-test
  "A native value a curator replaces or rejects is out of every statement it is
   part of, in every target; and a value a statement gives is not declared lost."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.curate :as curate]
            [palomar.marc-source :as s]))

(def ^:private cases
  "Of each: the format, its record, the predicate and the value corrected, the
   text it is known by, the value that replaces it, the targets that write it."
  [[:marc21 (s/marc21 ["24510" "a" "Un titre :" "b" "Soustitre /" "c" "Respun"]) :marc21/f245_b "Soustitre /" "Soustitre" "Correct /" "Correct" s/targets]
   [:marc21 (s/marc21 ["24510" "a" "Un titre"] ["300  " "a" "311 p. :" "b" "ill."]) :marc21/f300_a "311 p. :" "311 p" "322 p. :" "322 p" s/targets]
   [:unimarc (s/unimarc ["2001 " "a" "Un titre"] ["215  " "a" "311 p."]) :unimarc/f215_a "311 p." "311 p" "322 p." "322 p" s/targets]
   [:unimarc (s/unimarc ["2001 " "a" "Un titre" "e" "Soustitre"]) :unimarc/f200_e "Soustitre" "Soustitre" "Correct" "Correct" s/targets]
   [:intermarc (s/intermarc ["245  " "a" "Un titre" "e" "Soustitre"]) :intermarc/f245_e "Soustitre" "Soustitre" "Correct" "Correct" s/targets]])

(defn- native [r p v] (first (filter #(and (= p (:predicate %)) (= v (:value %))) (:assertions r))))

(deftest a-corrected-value-is-corrected-everywhere
  (doseq [[from src p v old new-v new-text targets] cases
          :let [r   (s/record from src)
                a   (native r p v)
                fix (:record (curate/supersede r a (assoc (select-keys a [:subject :predicate]) :value new-v) "a misprint"))]
          to targets]
    (testing (str from " " p " " to)
      (is (str/includes? (s/output to r) old) "written before")
      (is (not (str/includes? (s/output to fix) old)))
      (is (str/includes? (s/output to fix) new-text))
      (is (= :faithful (s/verdict to fix))))))

(deftest a-rejected-value-is-written-nowhere
  (doseq [[from src p v old] cases
          :let [r   (s/record from src)
                out (update r :assertions (partial mapv #(cond-> % (and (= p (:predicate %)) (= v (:value %))) (assoc :status :rejected))))]
          to s/targets]
    (testing (str from " " p " " to)
      (is (not (str/includes? (s/output to out) old)))
      (is (= :faithful (s/verdict to out))))))

(deftest what-a-statement-gives-is-not-lost
  (let [r (s/record :unimarc (s/unimarc ["2001 " "a" "Un titre"] ["5401 " "a" "Ajouté" "e" "sous"]))]
    (doseq [to [:mods :dc :marc21]]
      (is (str/includes? (s/output to r) "Ajouté"))
      (is (not (contains? (s/lost to r) "Ajouté")) (str to)))))
