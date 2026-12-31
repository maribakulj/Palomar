(ns palomar.many-names-test
  "The cost of a record grows with the number of names it gives, not with its
   square or cube: what is read of the whole record is read a number of times
   that its names do not change."
  (:require [clojure.test :refer [deftest is]]
            [palomar.agent-events :as ae]
            [palomar.convert :as convert]
            [palomar.mentions :as mentions]))

(defn- record
  "A MARC 21 record of `n` authors in 700s."
  [n]
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"c\">1990</subfield></datafield>"
       (apply str (for [i (range n)]
                    (str "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Name" i ", F</subfield>"
                         "<subfield code=\"4\">aut</subfield></datafield>")))
       "</record>"))

(defn- reads
  "How many times the import of a record of `n` names reads its edition
   events, and all its occurrences."
  [n]
  (let [events (atom 0) occs (atom 0) ee ae/edition-events lk mentions/local-key]
    (with-redefs [ae/edition-events  (fn [& xs] (swap! events inc) (apply ee xs))
                  mentions/local-key (fn [ms] (swap! occs inc) (lk ms))]
      (is (= n (count (into #{} (comp (filter #(= :canon/agent (:predicate %))) (map :value) (filter string?))
                            (:assertions (first (:records (convert/to-wemi :marc21 {} (record n))))))))))
    {:edition-events @events :occurrences @occs}))

(deftest the-record-is-read-as-often-whatever-its-names
  (is (= (reads 3) (reads 30))))

(deftest each-mention-keeps-its-own-role-on-the-events-it-shares
  (let [ms (mentions/mentions (first (:records (convert/to-wemi :marc21 {} (record 2)))))]
    (is (= [["aut"] ["aut"]] (map #(map :role (:events %)) ms)))
    (is (= [["1990"] ["1990"]] (map #(map :text (:events %)) ms)))))
