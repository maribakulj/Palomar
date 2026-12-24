(ns palomar.plugins.marc21-analytic-names-test
  "Two rules read MARC21 700 $a: the added entry, and the analytical
   name/title entry (second indicator 2, with a $t, ADR 0086). Each placed
   its names by their rank among its own matches, both from 0: the first
   analytical entry's name was minted the fragment of the first added
   entry's, and took its relators. Library of Congress record 18924851
   made George Herbert, its author, the editor of his own poems (ADR 0099)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"1\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private source
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">18924851</controlfield>"
       (field "100" " " "a" "Herbert, George," "d" "1593-1633," "e" "author.")
       (field "245" "0" "a" "The complete poetry /")
       (field "700" " " "a" "Drury, John," "d" "1936-" "e" "editor.")
       (field "700" " " "a" "Moul, Victoria," "d" "1980-" "e" "editor," "e" "translator.")
       (field "700" "2" "a" "Herbert, George," "d" "1593-1633." "t" "Poems.")
       (field "700" "2" "a" "Herbert, George," "d" "1593-1633." "t" "Poems." "l" "Latin.")
       "</record></collection>"))

(defn- occurrences
  "Each canonical agent fragment of `r`: its names, and its relators."
  [r]
  (let [as (:assertions r)]
    (set (for [[_ fas] (group-by :subject (filter #(and (not= (:id r) (:subject %))
                                                        (#{:canon/agent :canon/relator} (:predicate %)))
                                                  as))
               :when (some #(= :canon/agent (:predicate %)) fas)]
           [(set (keep #(when (= :canon/agent (:predicate %)) (:value %)) fas))
            (set (keep #(when (= :canon/relator (:predicate %)) (:value %)) fas))]))))

(deftest each-field-is-its-own-agent
  (let [r (first (:records (convert/to-wemi :marc21 {} source)))]
    (is (= #{[#{"Herbert, George,"} #{"aut"}]
             [#{"Drury, John,"} #{"edt"}]
             [#{"Moul, Victoria,"} #{"edt" "trl"}]
             [#{"Herbert, George,"} #{}]}
           (occurrences r)))
    (testing "no fragment holds two names"
      (is (every? #(= 1 (count (first %))) (occurrences r))))))

(deftest the-author-of-the-contained-work-is-no-editor
  (doseq [to [:mods :dc :ntriples :linked-art :marc21]]
    (testing (name to)
      (let [a (fid/audit {:from :marc21 :to to :source source})]
        (is (= :faithful (fid/verdict a)) (pr-str (select-keys a [:unaccounted :invented :misattributed :roles])))))))
