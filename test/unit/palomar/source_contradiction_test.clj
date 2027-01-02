(ns palomar.source-contradiction-test
  "A fault of a function the importers, the projection and the exporters share is
   seen: the audit holds what an output says against the fields of the source with
   tables of its own (`fidelity/standard`). Each fault is seeded in the shared
   function, for the reading, the writing and the audit alike."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.fidelity.standard :as standard]
            [palomar.marc-source :as s]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.authorship :as authorship]
            [palomar.plugins.content :as content]
            [palomar.plugins.events :as events]
            [palomar.plugins.imprint-names :as imprint-names]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.subjects :as subjects]))

(def ^:private title {:marc21 ["24510" "a" "A title"] :unimarc ["200  " "a" "A title"] :intermarc ["245  " "a" "A title"]})

(defn- read-of [fmt fs] (s/record fmt (apply (s/source fmt) (title fmt) fs)))

(defn- contradicted
  "The reasons the audit of `r` in `to` gives for what is misattributed."
  [to r]
  (into #{} (keep :reason) (:misattributed (s/audit to r))))

(def ^:private numbers identifiers/occurrences)
(def ^:private topics  subjects/occurrences)
(def ^:private agents* authorship/occurrences)

(def ^:private as-authors
  {#'authorship/occurrences (fn [r] (map #(assoc % :author? true) (agents* r)))})

(def ^:private faults
  "`[what fault reason {format [field targets]}]`."
  [["a plain date made a copyright" {#'events/date-nature (constantly :copyright)} :event-of-date
    {:marc21    [["260  " "a" "Paris :" "b" "X," "c" "1998 (printemps)"] [:mods]]
     :unimarc   [["210  " "a" "Paris" "c" "X" "d" "1998 (printemps)"] [:mods]]
     :intermarc [["260  " "a" "Paris" "c" "X" "d" "1998 (printemps)"] [:mods]]}]
   ["a copyright made a publication" {#'events/date-nature (constantly nil)} :event-of-date
    {:marc21    [["260  " "a" "Paris :" "b" "X," "c" "cop. 1998"] [:ntriples :linked-art :mods]]
     :unimarc   [["210  " "a" "Paris" "c" "X" "d" "cop. 1998"] [:ntriples :linked-art :mods]]
     :intermarc [["260  " "a" "Paris" "c" "X" "d" "cop. 1998"] [:ntriples :linked-art :mods]]}]
   ["a publisher made a distributor" {#'events/distributor? (constantly true)} :event-of-agent
    {:marc21    [["260  " "a" "Paris :" "b" "Hachette diffusion," "c" "1998"] [:linked-art :mods]]
     :unimarc   [["210  " "a" "Paris" "c" "Hachette diffusion" "d" "1998"] [:linked-art :mods]]
     :intermarc [["260  " "a" "Paris" "c" "Hachette diffusion" "d" "1998"] [:linked-art :mods]]}]
   ["the formula of no name made a name" {#'events/unnamed? (constantly false) #'events/no-name #"-" #'imprint-names/agent? (constantly true)} :no-name
    {:marc21    [["260  " "a" "Paris :" "b" "[s.n.]," "c" "1998"] [:ntriples :linked-art :dc :mods]]
     :unimarc   [["210  " "a" "Paris" "c" "[s.n.]" "d" "1998"] [:ntriples :linked-art :dc :mods]]
     :intermarc [["260  " "a" "Paris" "c" "[s.n.]" "d" "1998"] [:ntriples :linked-art :dc :mods]]}]
   ["an ISBN typed ISSN" {#'identifiers/occurrences (fn [r] (map #(cond-> % (= :isbn (:kind %)) (assoc :kind :issn)) (numbers r)))} :kind-of-number
    {:marc21    [["020  " "a" "9782070368228"] [:linked-art :mods]]
     :unimarc   [["010  " "a" "9782070368228"] [:linked-art :mods]]
     :intermarc [["020  " "a" "9782070368228"] [:linked-art :mods]]}]
   ["a form made what the resource is about" {#'subjects/occurrences (fn [r] (map #(assoc % :relation :about :kind :topic) (topics r)))} :relation-of-subject
    {:marc21    [["655 7" "a" "Romans policiers"] [:mods]]
     :unimarc   [["608  " "a" "Romans policiers"] [:mods :marc21]]
     :intermarc [["608  " "a" "Romans policiers"] [:mods :marc21]]}]
   ["a text made an image" {#'content/types (constantly #{:sti})} :resource-class
    {:marc21 [["500  " "a" "N"] [:linked-art]] :unimarc [["300  " "a" "N"] [:linked-art]] :intermarc [["300  " "a" "N"] [:linked-art]]}]
   ["an illustrator made the author" as-authors :no-maker
    {:marc21    [["7001 " "a" "Doré, Gustave" "4" "ill"] [:linked-art]]
     :unimarc   [["702 |" "a" "Doré" "b" "Gustave" "4" "440"] [:linked-art]]
     :intermarc [["700  " "a" "Doré" "m" "Gustave" "4" "0440"] [:linked-art]]}]
   ["an illustrator taken for one by the codes" {#'agents/author? (constantly true)} :no-maker
    {:marc21 [["1001 " "a" "Doré, Gustave" "4" "ill"] [:linked-art :ntriples]]}]])

(deftest a-fault-of-a-shared-function-is-seen
  (doseq [[what fault reason by-format] faults [fmt [field tos]] by-format to tos]
    (testing (str what ", " (name fmt) " to " (name to))
      (is (not (contains? (contradicted to (read-of fmt [field])) reason)) "nothing is said of an honest one")
      (is (= :faithful (s/verdict to (read-of fmt [field]))))
      (with-redefs-fn fault
        #(let [r (read-of fmt [field])]
           (is (contains? (contradicted to r) reason))
           (is (= :flagged (s/verdict to r))))))))

(deftest what-the-tables-say
  (testing "who is named"
    (is (every? standard/nameless? ["s.n." "[s.n.]" "[S.l. : s.n.]" "publisher not identified" "[éditeur non identifié]"]))
    (is (not-any? standard/nameless? ["SN" "Seuil" "" nil "S. Nathan"])))
  (testing "a claim no field of the source holds is not judged"
    (is (empty? (standard/errors (read-of :marc21 [["260  " "b" "X" "c" "1998"]]) [[:date :copyright "2003"] [:agent :distribution "Y"] [:maker nil "Z"]]))))
  (testing "nor any of a record of another format"
    (is (empty? (standard/errors {:assertions [] :fragments []} [[:name nil "s.n."]])))))
