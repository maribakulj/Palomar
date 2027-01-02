(ns palomar.described-objects-and-performances-test
  "A record of a performance or of a made thing, in RDF and in Linked Art: an E7
   Activity, an E22 Human-Made Object, and no F2 or F3."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.mxc :as mxc :refer [out]]))

(defn- performance [& fields]
  (apply mxc/record-of :intermarc "00842c0 m 22000272  45v " ["245" "1 " "a" "Coriolan" "e" "drame"]
         ["700" "  " "3" "12345678" "a" "Boll" "m" "Andre" "4" "0350"] ["700" "  " "3" "12345679" "a" "Vilar" "m" "Jean" "4" "1010"] fields))

(def ^:private given ["265" "  " "a" "Paris" "p" "fr" "c" "Theatre Marigny" "d" "19560312"])

(defn- thing [& fields]
  (apply mxc/record-of :intermarc "00842c0 m 22000272  45o " ["051" "  " "a" "tdf" "b" "n"] ["243" "  " "a" "Couronne" "e" "accessoire"]
         ["260" "  " "d" "1953"] ["280" "  " "a" "1 couronne" "d" "20 cm"] ["700" "  " "3" "12345678" "a" "Boll" "m" "Andre" "4" "0350"] fields))

(defn- doc [r] (json/read-str (first (remove str/blank? (str/split-lines (out :linked-art r))))))
(defn- contents [d k] (set (map #(get % "content") (get d k))))

(deftest a-performance-is-an-activity
  (let [r (performance given) ttl (out :ntriples r) d (doc r)]
    (is (str/includes? ttl "cidoc-crm/E7_Activity"))
    (is (not (re-find #"F[123]_|F2[78]_|F30_" ttl)))
    (is (re-find #"E7_Activity\S+> <\S+P7_took_place_at>" ttl))
    (is (str/includes? ttl "P82_at_some_time_within> \"19560312\""))
    (is (= "Activity" (get d "type")))
    (is (= #{"Paris" "Theatre Marigny"} (set (map #(get % "_label") (get d "took_place_at")))))
    (is (= "19560312" (get-in d ["timespan" "identified_by" 0 "content"])))
    (is (contains? (contents d "referred_to_by") "Paris (fr) : Theatre Marigny, 19560312"))
    (testing "who performs carries it out, and any other agent is related to it by function"
      (is (= ["Vilar, Jean"] (map #(get % "_label") (get d "carried_out_by"))))
      (is (= #{"Vilar, Jean" "Boll, Andre"} (set (map #(get-in % ["assigned" 0 "_label"]) (get d "attributed_by"))))))
    (is (not-any? #(contains? d %) ["created_by" "language" "used_for" "about" "conceptually_part_of"]))
    (is (= {} (mxc/faults r)))))

(deftest a-performance-of-no-stated-day-has-its-coded-year
  (let [r (performance ["008" "850214s1985    fr"] ["265" "  " "a" "Paris"])]
    (is (= {} (mxc/faults r)))))

(deftest a-made-thing-is-an-object
  (let [r (thing) ttl (out :ntriples r) d (doc r)]
    (is (str/includes? ttl "cidoc-crm/E22_Human-Made_Object"))
    (is (not (re-find #"F[123]_|F2[78]_|F3[02]_" ttl)))
    (is (= "HumanMadeObject" (get d "type")))
    (is (= "[Couronne]" (get d "_label")))
    (is (contains? (contents d "referred_to_by") "1953"))
    (is (contains? (contents d "referred_to_by") "1 couronne ; 20 cm"))
    (is (= "Boll, Andre" (get-in d ["attributed_by" 0 "assigned" 0 "_label"])))
    (is (not-any? #(contains? d %) ["created_by" "language" "about"]))
    (is (= {} (mxc/faults r)))))

(deftest what-it-is-indexed-under-is-said-of-it
  (doseq [r [(thing ["606" "  " "3" "11932700" "a" "Renards"] ["608" "  " "3" "11975940" "a" "Catalogues"])
             (performance given ["606" "  " "3" "11932700" "a" "Renards"] ["608" "  " "3" "11975940" "a" "Catalogues"])]
          :let [nt (out :ntriples r) d (doc r)]]
    (is (str/includes? nt "\"Subject Heading\""))
    (is (re-find #"E33\S+> <\S+P67_refers_to>" nt))
    (is (not (str/includes? nt "P129_is_about")))
    (is (some #(= "Catalogues" (get % "_label")) (get d "classified_as")))
    (is (some #(and (= "about" (get % "assigned_property")) (= "Renards" (get-in % ["assigned" 0 "_label"]))) (get d "attributed_by")))
    (is (= {} (mxc/faults r)))))

(deftest a-published-object-is-a-manifestation
  (testing "the number of an edition says that there are many copies"
    (is (str/includes? (out :ntriples (thing ["028" "  " "a" "1234" "b" "Jeux Nathan"])) "F3_Manifestation")))
  (testing "a thing that is not the whole content"
    (is (= "PropositionalObject" (get (doc (mxc/record-of :intermarc "00842c0 m 22000272  45o " ["051" "  " "a" "tdf" "b" "n"] ["051" "  " "a" "txt" "b" "n"] ["245" "1 " "a" "Jeu"])) "type")))))

(deftest the-audit-sees-another-class-and-another-place
  (let [sees (fn [to r from in] (is (not= :faithful (mxc/verdict to r #(str/replace % from in))) (str to " " from)))]
    (sees :linked-art (thing) "\"type\":\"HumanMadeObject\"" "\"type\":\"PropositionalObject\"")
    (sees :linked-art (performance given) "\"type\":\"Activity\"" "\"type\":\"PropositionalObject\"")
    (sees :linked-art (performance given) "Theatre Marigny" "Theatre Hebertot")
    (sees :ntriples (performance given) "\"Theatre Marigny\"" "\"Theatre Hebertot\"")
    (sees :ntriples (performance given) "\"19560312\"" "\"19560313\"")
    (sees :ntriples (thing) "E22_Human-Made_Object" "F3_Manifestation")))

(deftest the-making-of-a-thing-is-an-event
  (let [r    (mxc/record-of :intermarc "00842c0 m 22000272  45o " ["051" "  " "a" "tdf" "b" "n"] ["243" "  " "a" "Médaille"]
                            ["260" "  " "a" "Paris" "c" "Hubert Ponscarme" "d" "1953"])
        ttl  (out :ntriples r)
        made (get (doc r) "produced_by")]
    (is (= {} (mxc/faults r)))
    (is (re-find #"E22\S+> <\S+P108i_was_produced_by> <\S+E12_Production" ttl))
    (is (re-find #"E12_Production\S+> <\S+P7_took_place_at>" ttl))
    (is (re-find #"E12_Production\S+> <\S+P14_carried_out_by>" ttl))
    (is (= ["Production" "Paris" "1953" "Hubert Ponscarme"]
           [(get made "type") (get-in made ["took_place_at" 0 "_label"]) (get-in made ["timespan" "identified_by" 0 "content"])
            (get-in made ["referred_to_by" 0 "content"])]))
    (testing "the audit sees a production without its date, or with another's"
      (is (= :flagged (mxc/verdict :linked-art r #(str/replace % #"\"timespan\":\{[^}]*\}\]\}" "\"timespan\":{\"type\":\"TimeSpan\"}"))))
      (is (= :flagged (mxc/verdict :ntriples r #(str/replace % #"[^\n]*P82_at_some_time_within[^\n]*\n" ""))))
      (is (= :flagged (mxc/verdict :linked-art r #(str/replace % "\"type\":\"Place\",\"_label\":\"Paris\"" "\"type\":\"Place\",\"_label\":\"Rome\"")))))))

(deftest a-thing-of-no-known-maker-nor-date-has-no-production
  (let [r (mxc/record-of :intermarc "00842c0 m 22000272  45o " ["051" "  " "a" "tdf" "b" "n"] ["243" "  " "a" "Médaille"] ["260" "  " "a" "[S.l.]" "c" "[s.n.]" "d" "[s.d.]"])]
    (is (not (str/includes? (out :ntriples r) "E12_Production")))
    (is (nil? (get (doc r) "produced_by")))
    (is (= {} (mxc/faults r)))))
