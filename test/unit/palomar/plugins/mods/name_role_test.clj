(ns palomar.plugins.mods.name-role-test
  "A MODS name's role (ADR 0082): `roleTerm` creator (or the MARC relator
   code `cre`) is read as the creator; any other role term, and `usage`, are
   reported, not dropped unsaid. A name whose role is not stated is written to
   Dublin Core as `dc:contributor`, as the Library of Congress MODS → DC
   stylesheet does, never as a guessed `dc:creator`; and the audit reads a
   role the source does not state as no role, not as any."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private source
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>T</title></titleInfo>"
       "<name type=\"personal\" usage=\"primary\"><namePart>Hughes, Sally</namePart></name>"
       "<name type=\"personal\"><namePart>Writer, Wes</namePart><role><roleTerm type=\"text\">creator</roleTerm></role></name>"
       "<name type=\"personal\"><namePart>Coder, Cy</namePart><role><roleTerm type=\"code\" authority=\"marcrelator\">cre</roleTerm></role></name>"
       "<name type=\"personal\"><namePart>Drawer, Di</namePart><role><roleTerm type=\"text\" authority=\"marcrelator\">illustrator</roleTerm></role></name>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(defn- record [] (first (:records (convert/to-wemi :mods {} source))))

(defn- roles [r]
  (let [as   (:assertions r)
        role (into {} (keep #(when (= :canon/role (:predicate %)) [(:subject %) (:value %)]) as))]
    (into {} (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %)))
                      [(:value %) (role (:subject %) (when (map? (:value %)) :ref))])
                   as))))

(deftest a-creator-role-term-is-read
  (is (= {"Hughes, Sally" nil "Writer, Wes" :creator "Coder, Cy" :creator "Drawer, Di" nil}
         (select-keys (roles (record)) ["Hughes, Sally" "Writer, Wes" "Coder, Cy" "Drawer, Di"]))))

(deftest a-role-not-read-is-reported
  (let [{:keys [records ingest]} (convert/to-wemi :mods {} source)
        losses (filter #(= :import (get-in % [:detail :loss/edge])) (concat ingest (mapcat :diagnostics records)))
        about  (fn [nm] (filter #(= nm (get-in % [:detail :loss/value :name])) losses))]
    (testing "another role term"
      (is (some #(= "illustrator" (get-in % [:detail :loss/value :role])) (about "Drawer, Di"))))
    (testing "usage"
      (is (some #(= "primary" (get-in % [:detail :loss/value :usage])) (about "Hughes, Sally"))))
    (testing "a creator role term, read, is not reported"
      (is (empty? (about "Writer, Wes"))))))

(deftest a-name-of-no-stated-role-is-a-dc-contributor
  (let [{out :output} (convert/convert {:from :mods :to :dc :source source})]
    (is (str/includes? out "<dc:creator>Writer, Wes</dc:creator>"))
    (is (str/includes? out "<dc:creator>Coder, Cy</dc:creator>"))
    (is (str/includes? out "<dc:contributor>Hughes, Sally</dc:contributor>"))
    (is (str/includes? out "<dc:contributor>Drawer, Di</dc:contributor>"))))

(defn- verdict [to f]
  (fid/verdict (with-redefs [convert/exporters (update-in (var-get #'convert/exporters) [to :render]
                                                          (fn [render] (comp f render)))]
                 (fid/audit {:from :mods :to to :source source}))))

(deftest a-guessed-role-is-flagged
  (is (= :faithful (verdict :dc identity)))
  (testing "a name whose role is not stated, written as dc:creator: a role the source never stated"
    (is (= :flagged (verdict :dc #(str/replace % "<dc:contributor>Hughes, Sally</dc:contributor>"
                                               "<dc:creator>Hughes, Sally</dc:creator>")))))
  (testing "a creator written as dc:contributor"
    (is (= :flagged (verdict :dc #(str/replace % "<dc:creator>Writer, Wes</dc:creator>"
                                               "<dc:contributor>Writer, Wes</dc:contributor>"))))))
