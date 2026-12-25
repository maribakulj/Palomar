(ns palomar.audit-occurrence-test
  "Three blind spots the replayed mutation campaign found, each an occurrence
   of a value accounted for by another (ADR 0089): one loss of a name's role
   accounts for one fact of that name, not for its creator dropped too; a
   form dropped from Linked Art is not accounted for by the same heading
   written as what the text is about; a creator dropped is checked, though
   its name is still written as a subject, without its ending punctuation."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">o1</controlfield>"
       (apply str fields)
       "</record></collection>"))

(defn- verdict
  ([to src] (fid/verdict (fid/audit {:from :marc21 :to to :source src})))
  ([to src mutate]
   (let [real (var-get #'convert/exporters)]
     (with-redefs [convert/exporters (update-in real [to :render] (fn [render] (comp mutate render)))]
       (verdict to src)))))

(def ^:private creator-also-contained
  (marc (field "100" "1" " " "a" "Kinsella, John," "e" "author.")
        (field "245" "1" "0" "a" "Monsoon")
        (field "700" "1" " " "a" "Dawes, Kwame," "e" "author.")
        (field "700" "1" "2" "a" "Kinsella, John," "t" "Works." "k" "Selections.")))

(deftest one-loss-of-a-role-accounts-for-one-fact
  (let [drop-creator #(str/replace-first % #"<name(?: [^>]*)?><namePart>Kinsella[^<]*</namePart><role>.*?</role></name>" "")]
    (is (= :faithful (verdict :mods creator-also-contained)))
    (is (= :flagged (verdict :mods creator-also-contained drop-creator)))))

(def ^:private form-and-topic
  (marc (field "100" "1" " " "a" "Doe, Jane.")
        (field "245" "1" "0" "a" "Songs")
        (field "650" " " "0" "a" "Indie pop music.")
        (field "655" " " "7" "a" "Indie pop music." "2" "lcgft")))

(defn- drop-forms [doc]
  (str/join "\n" (for [l (str/split-lines doc)]
                   (let [d (json/read-str l)]
                     (if (get d "classified_as") (json/write-str (dissoc d "classified_as")) l)))))

(deftest a-form-dropped-is-not-the-topic-written
  (is (= :faithful (verdict :linked-art form-and-topic)))
  (is (= :flagged (verdict :linked-art form-and-topic drop-forms)))
  (testing "nor a topic written as a form"
    (is (= :flagged (verdict :linked-art form-and-topic
                             #(str/replace % "\"about\"" "\"classified_as\""))))))

(def ^:private creator-also-subject
  (marc (field "110" "2" " " "a" "Seoul Museum of History,")
        (field "245" "1" "0" "a" "Catalogue")
        (field "610" "2" "0" "a" "Seoul Museum of History" "v" "Catalogs.")))

(deftest a-creator-dropped-is-checked-though-its-name-is-a-subject
  (let [drop-creator #(str/replace-first % #"<name(?: [^>]*)?><namePart>Seoul[^<]*</namePart><role>.*?</role></name>" "")]
    (is (= :faithful (verdict :mods creator-also-subject)))
    (is (= :flagged (verdict :mods creator-also-subject drop-creator)))))
