(ns palomar.plugins.lrmoo.linked-art-actor-ids-test
  "A Linked Art actor reference carries an `id` (ADR 0133): the authority's
   when the source identifies the actor, else the node of its occurrence's
   local agent. That node is the record's own: stable from one run to the
   next, never an authority id, and never shared by two records' actors of
   one name."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [clojure.walk :as walk]
            [palomar.convert :as convert]))

(defn- mods [id & names]
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><recordInfo><recordIdentifier>" id "</recordIdentifier></recordInfo>"
       "<titleInfo><title>T " id "</title></titleInfo>"
       (apply str (for [[nm type role auth] names]
                    (str "<name type=\"" type "\"" (when auth (str " authorityURI=\"http://id.loc.gov/authorities/names\" valueURI=\"" auth "\"")) ">"
                         "<namePart>" nm "</namePart><role><roleTerm type=\"text\">" role "</roleTerm></role></name>")))
       "</mods>"))

(defn- docs [xml]
  (map json/read-str (remove str/blank? (str/split-lines (:output (convert/convert {:from :mods :to :linked-art :source xml}))))))

(defn- actors [d]
  (let [acc (atom [])]
    (walk/postwalk #(do (when (and (map? %) (#{"Person" "Group"} (get % "type"))) (swap! acc conj %)) %) d)
    @acc))

(defn- actor [xml nm] (first (filter #(= nm (get % "_label")) (mapcat actors (docs xml)))))

(deftest an-unidentified-actor-is-referenced-by-its-record-s-own-node
  (let [one (mods "1" ["Dupont, Jean" "personal" "creator"])]
    (testing "a creator the source does not identify has an id, and its kind"
      (is (= "Person" (get (actor one "Dupont, Jean") "type")))
      (is (string? (get (actor one "Dupont, Jean") "id"))))
    (testing "the id is the record's own: no authority's, and stable from one run to the next"
      (is (str/starts-with? (get (actor one "Dupont, Jean") "id") "urn:palomar:"))
      (is (= (get (actor one "Dupont, Jean") "id") (get (actor one "Dupont, Jean") "id"))))
    (testing "two records' actors of one name are not one actor: one name is no identity"
      (is (not= (get (actor one "Dupont, Jean") "id")
                (get (actor (mods "2" ["Dupont, Jean" "personal" "creator"]) "Dupont, Jean") "id"))))
    (testing "a group is a Group, with an id"
      (let [g (actor (mods "3" ["Société X" "corporate" "creator"]) "Société X")]
        (is (= "Group" (get g "type")))
        (is (string? (get g "id")))))
    (testing "an authority the source only points to (MODS valueURI, ADR 0110) is not made the actor's id"
      (is (str/starts-with? (get (actor (mods "4" ["Twain, Mark" "personal" "creator" "http://id.loc.gov/authorities/names/n79021164"]) "Twain, Mark") "id")
                            "urn:palomar:")))))

(deftest every-actor-reference-has-an-id
  (testing "no Person or Group of the LoC sample is referenced without an id, as the schema requires"
    (let [xml (slurp "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")
          as  (mapcat actors (map json/read-str (remove str/blank? (str/split-lines (:output (convert/convert {:from :marc21 :to :linked-art :source xml}))))))]
      (is (seq as))
      (is (every? #(get % "id") as)))))

(deftest an-author-by-relator-code-only-has-an-id
  (testing "a MODS name that only its relator code makes an author is referenced by its node"
    (let [xml (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><recordInfo><recordIdentifier>t1</recordIdentifier></recordInfo>"
                   "<titleInfo><title>Early India</title></titleInfo>"
                   "<name type=\"personal\" usage=\"primary\" valueURI=\"http://id.loc.gov/authorities/names/n50007613\"><namePart>Thapar, Romila</namePart>"
                   "<role><roleTerm type=\"text\">author</roleTerm></role><role><roleTerm authority=\"marcrelator\" type=\"code\">aut</roleTerm></role>"
                   "<role><roleTerm authority=\"marcrelator\" type=\"code\">http://id.loc.gov/vocabulary/relators/aut</roleTerm></role>"
                   "<nameIdentifier>http://id.loc.gov/rwo/agents/n50007613</nameIdentifier></name></mods>")
          a   (actor xml "Thapar, Romila")]
      (is (= "Person" (get a "type")))
      (is (string? (get a "id")) (pr-str a)))))
