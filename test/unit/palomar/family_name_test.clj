(ns palomar.family-name-test
  "A family is a family in every target, from INTERMARC (`$e famille`) as from
   UNIMARC (722)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as mxc]))

(deftest a-family-is-one-in-every-target
  (doseq [[fmt title field nm] [[:intermarc "245" ["700" "  " "3" "15304037" "a" "Dupain-Triel" "e" "famille" "4" "0410"] "Dupain-Triel, famille"]
                                [:intermarc "245" ["700" "  " "3" "12049564" "a" "Grimaldi" "e" "maison" "4" "0370"] "Grimaldi, maison"]
                                [:unimarc "200" ["722" "  " "3" "15304037" "a" "Dupain-Triel (famille)" "4" "350"] "Dupain-Triel (famille)"]]
          :let [r (mxc/record fmt field [title "1 " "a" "Plan"])]]
    (testing nm
      (is (re-find (re-pattern (str "<name type=\"family\" valueURI=\"[^\"]*\"><namePart>" (java.util.regex.Pattern/quote nm) "</namePart>")) (mxc/out :mods r)))
      (is (str/includes? (mxc/out :dc r) (str "<dc:contributor>" nm "</dc:contributor>")))
      (is (str/starts-with? (first (mxc/marc (mxc/out :marc21 r) "700")) "3_ $a"))
      (is (re-find #"E74_Group" (mxc/out :ntriples r)))
      (is (not (re-find #"E21_Person" (mxc/out :ntriples r))))
      (is (re-find (re-pattern (str "\"type\":\"Group\",\"_label\":\"" (java.util.regex.Pattern/quote nm))) (mxc/out :linked-art r)))
      (is (= {} (mxc/faults r))))))

(deftest an-instrumental-ensemble-is-named-as-it-stands
  (let [r (mxc/record :intermarc ["710" "  " "3" "14246720" "a" "Bubber Miley's Mileage Makers" "b" "ens instr"] ["245" "1 " "a" "Disque"])]
    (is (str/starts-with? (first (mxc/marc (mxc/out :marc21 r) "710")) "2_ $a"))
    (is (= {} (mxc/faults r)))))
