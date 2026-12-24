(ns palomar.plugins.marc21.uncontrolled-name-test
  "A MARC21 720, an uncontrolled name added entry, names a contributor to
   the resource, as a 700 does, unless it names a work (`$t`) (ADR 0106)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private record
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cjm a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">1315082411</controlfield>"
       (field "245" "1" "0" "a" "Die drei ??? Kids.")
       (field "720" " " " " "a" "Johannes Steck" "e" "Erzähler" "4" "nrt")
       (field "720" "1" " " "a" "Rollinson, T. H." "e" "Composer.")
       (field "720" "2" " " "a" "Malergruppe A, active 1425-1450" "e" "Artist.")
       (field "720" "1" " " "a" "Hugo, Victor" "t" "Hernani")
       "</record></collection>"))

(defn- agents [source]
  (let [r  (first (:records (convert/to-wemi :marc21 {} source)))
        as (:assertions r)
        role (into {} (keep #(when (= :canon/role (:predicate %)) [(:subject %) (:value %)])) as)]
    (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) [(:value %) (role (:subject %))]) as))))

(deftest an-uncontrolled-name-is-a-contributor
  (is (= #{["Johannes Steck" :contributor] ["Rollinson, T. H." :contributor]
           ["Malergruppe A, active 1425-1450" :contributor]}
         (agents record))))

(deftest every-target-writes-it-faithfully
  (doseq [to [:dc :mods :marc21]]
    (testing (str "marc21 → " (name to))
      (let [out (:output (convert/convert {:from :marc21 :to to :source record}))]
        (is (str/includes? out "Johannes Steck"))
        (is (not (str/includes? out "Hugo"))))))
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (testing (str "marc21 → " (name to) " is faithful")
      (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source record})))))))
