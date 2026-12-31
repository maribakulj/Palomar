(ns palomar.meeting-name-test
  "A MARC 21 meeting's name is its entry element, the name of the meeting
   that follows a jurisdiction (`$q`) and its subordinate units (`$e`), in
   the field's order: \"Paris.\" alone names the city (ADR 0164). Its number,
   date and place stay native and reported (ADR 0101)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">m1</controlfield>"
       (apply str fields) "</record></collection>"))

(defn- df [tag i1 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" i1 "\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private peace
  (marc (df "111" "1" "a" "Paris." "q" "Peace Conference," "d" "1919." "e" "American Commission to Negotiate Peace.")
        (df "245" "1" "a" "Report.")))

(defn- agents [src]
  (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %))
             (:assertions (first (:records (convert/to-wemi :marc21 {} src)))))))

(deftest a-meeting-is-named-whole
  (is (= #{"Paris. Peace Conference. American Commission to Negotiate Peace."} (agents peace)))
  (is (= #{"Kongress der jungen Aktivisten"}
         (agents (marc (df "711" "2" "a" "Kongress der jungen Aktivisten" "n" "2" "d" "1949" "c" "Erfurt")
                       (df "245" "1" "a" "Bericht"))))
      "a number, date and place are no part of the name"))

(deftest every-target-is-faithful
  (doseq [to [:dc :mods :marc21 :linked-art]]
    (testing (name to)
      (let [res (convert/convert {:from :marc21 :to to :source peace})]
        (is (str/includes? (:output res) "Peace Conference") (:output res))
        (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source peace}))))))))
