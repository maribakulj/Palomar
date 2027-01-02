(ns palomar.publication-groups-test
  "One publication field of several groups (place, name, date) is read group by
   group (ADR 0225): a distributor is no publisher, a copyright, a legal deposit
   or a recording date is no date of publication, in the graph, Linked Art,
   MODS and Dublin Core alike."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.plugins.events :as events]))

(deftest a-distributor-says-so-apart-from-its-name
  (doseq [s ["[distrib. Abeille musique]" "Belin [diff.]" "Lobster films [distrib.]" "distributed by X" "X (diff.)" "diff. Seuil" "distribué par X"]]
    (is (events/distributor? s) s))
  (doseq [s ["Grasset" "Association pour la diffusion du patrimoine" "X [éd., distrib.]" "Diffusion du livre" "Éd. de la Différence" ""]]
    (is (not (events/distributor? s)) s)))

(deftest a-date-says-what-it-dates
  (doseq [[s k] {"cop. 1998" :copyright "c1998" :copyright "P 2005" :copyright "©1989" :copyright "1998 (cop.)" :copyright
                 "DL 1998" :unspecified "1984 (DL)" :unspecified "1930 (enr.)" :unspecified
                 "impr. 1888" :manufacture "distrib. 1998" :distribution "cop. 1990, DL 1991" :unspecified
                 "1998" nil "[1909]" nil "1999, cop. 1998" nil "1978-1993" nil "1980-" nil "[S.d.]" nil "[18..]" nil}]
    (is (= k (events/date-nature s)) s)))

(deftest the-parts-of-one-field-are-of-their-groups
  (let [p (fn [& kvs] (events/part-events (for [[k t] (partition 2 kvs)] {:kind k :text t}) nil))]
    (is (= [nil nil :distribution :distribution :copyright]
           (p :place "Villars" :agent "Alia vox" :place "France" :agent "[distrib. Abeille musique]" :date "P 2005")))
    (is (= [nil nil nil nil nil] (p :place "Detroit" :agent "A" :place "Warren" :agent "B" :date "1978-1993")))
    (is (= [nil nil :distribution nil] (p :place "Paris" :agent "A" :agent "B [diff.]" :date "1998")) "the place is the publisher's too")
    (is (= [:distribution :distribution :distribution] (p :place "Paris" :agent "B [diff.]" :date "1998")) "a field of a distributor alone")))

(defn- sf [[c v]] (str "<subfield code=\"" c "\">" v "</subfield>"))

(defn- intermarc [& imprint]
  (first (:records (convert/to-wemi :intermarc {}
                                    (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"InterMARC\" type=\"Bibliographic\" id=\"ark:/12148/cb00000001x\">"
                                         "<leader>00842c0 m 22000272  45g </leader><controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cb00000001x</controlfield>"
                                         "<datafield tag=\"245\" ind1=\" \" ind2=\" \"><subfield code=\"a\">T</subfield></datafield>"
                                         "<datafield tag=\"260\" ind1=\" \" ind2=\" \">" (str/join (map sf (partition 2 imprint))) "</datafield></record>")))))

(defn- out [to r] (:output (convert/export-records to [r] {})))

(defn- faithful? [r]
  (every? #(= :faithful (fidelity/verdict (fidelity/audit-record % r [] {:with-proposals? false}))) [:ntriples :linked-art :dc :mods]))

(deftest every-target-tells-the-events-apart
  (let [r  (intermarc "a" "Villars" "c" "Alia vox" "a" "France" "c" "[distrib. Abeille musique]" "d" "P 2005")
        nt (out :ntriples r)
        mo (out :mods r)
        f30 (second (re-find #"(?m)^<([^>]*F30_Manifestation_Creation[^>]*)>" nt))
        of  (fn [p] (count (re-seq (re-pattern (str "(?m)^<" (java.util.regex.Pattern/quote f30) "> <[^>]*" p ">")) nt)))]
    (is (= 1 (of "P14_carried_out_by") (of "P7_took_place_at")))
    (is (zero? (of "P4_has_time-span")) "P 2005 is no date of publication")
    (is (re-find #"E7_Activity[^>]*> <[^>]*P16_used_specific_object>" nt) "a distribution")
    (is (str/includes? mo "<copyrightDate>P 2005</copyrightDate>") mo)
    (is (not (str/includes? mo "dateIssued")) mo)
    (is (re-find #"eventType=\"distribution\"" mo) mo)
    (is (re-find #"<dc:date>P 2005" (out :dc r)) "a date that says itself what it is of")
    (is (faithful? r))))

(deftest a-field-of-a-distributor-states-no-publication
  (let [r (intermarc "a" "Paris" "c" "Lobster films [distrib.]" "d" "1929")]
    (is (not (str/includes? (out :ntriples r) "F30_Manifestation_Creation")))
    (is (str/includes? (out :ntriples r) "P16_used_specific_object"))
    (is (faithful? r))))

(deftest co-publishers-share-one-publication
  (let [nt (out :ntriples (intermarc "a" "Detroit" "c" "A" "a" "Warren" "c" "B" "d" "1978"))]
    (is (= 1 (count (distinct (re-seq #"(?m)^<[^>]*F30_Manifestation_Creation[^>]*>" nt)))))
    (is (str/includes? nt "\"1978\""))))
