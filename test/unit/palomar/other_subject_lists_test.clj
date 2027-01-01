(ns palomar.other-subject-lists-test
  "A subject of another list than the BnF's own is read, with its list: INTERMARC
   615, 620 and 649, UNIMARC 615 (ADR 0257)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as mxc]
            [palomar.plugins.subjects :as subjects]))

(deftest a-subject-of-another-list-is-a-subject
  (doseq [[fmt title field want in-mods]
          [[:intermarc "245" ["615" " 6" "a" "Altars -- History."] [[:topic :about nil "Altars -- History."]] "<subject><topic>Altars -- History.</topic></subject>"]
           [:intermarc "245" ["615" " 7" "a" "Germany -- Antiquities" "2" "lcsh"] [[:place :about "lcsh" "Germany -- Antiquities"]]
            "<subject authority=\"lcsh\"><geographic>Germany -- Antiquities</geographic></subject>"]
           [:intermarc "245" ["620" "  " "a" "Tourisme"] [[:term :index-term nil "Tourisme"]] "<topic>Tourisme</topic>"]
           [:intermarc "245" ["649" "  " "a" "POEMES RELIGIEUX" "z" "PNAV MARQUES"] [[:term :index-term nil "POEMES RELIGIEUX"]] "<topic>POEMES RELIGIEUX</topic>"]
           [:unimarc "200" ["615" "  " "3" "15224596" "a" "Hydrographie" "2" "BnF Cartes et plans"] [[:topic :about "BnF Cartes et plans" "Hydrographie"]]
            "<topic>Hydrographie</topic>"]]]
    (testing (pr-str field)
      (let [r (mxc/record fmt field [title "1 " "a" "Titre"])]
        (is (= want (map (juxt :kind :relation :scheme :heading) (subjects/occurrences r))))
        (is (str/includes? (mxc/out :mods r) in-mods))
        (is (str/includes? (mxc/out :dc r) (str "<dc:subject>" (last (first want)) "</dc:subject>")))
        (doseq [to [:marc21 :ntriples :linked-art]] (is (str/includes? (mxc/out to r) (last (first want))) to))
        (is (= {} (mxc/faults r)))))))
