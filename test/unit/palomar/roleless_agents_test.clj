(ns palomar.roleless-agents-test
  "An agent whose role the source does not state is no creator (ADR 0130):
   a MODS name whose role term is not creator (an editor, by text) is read
   with no role, and no target makes it the creator of the text or the
   key of its Work; nor does the audit take it for an author."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.agents :as agents]))

(defn- mods [& names]
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>A book</title></titleInfo><typeOfResource>text</typeOfResource>"
       (apply str names)
       "<originInfo><publisher>Acme</publisher><dateIssued>1999</dateIssued></originInfo>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(def ^:private editor
  (mods "<name type=\"personal\"><namePart>Smith, John</namePart><role><roleTerm type=\"text\">editor</roleTerm></role></name>"))

(def ^:private author
  (mods "<name type=\"personal\"><namePart>Smith, John</namePart><role><roleTerm type=\"text\">creator</roleTerm></role></name>"))

(defn- rec [src] (first (:records (convert/to-wemi :mods {} src))))

(defn- creators-in-linked-art [src]
  (let [doc (json/read-str (:output (convert/convert {:from :mods :to :linked-art :source src})))]
    (set (map #(get % "_label") (get-in doc ["created_by" "carried_out_by"])))))

(deftest a-name-of-no-stated-role-is-no-creator
  (is (= [] (agents/creators (rec editor))))
  (is (= [] (agents/authors (rec editor))))
  (is (= ["Smith, John"] (agents/creators (rec author))))
  (testing "Linked Art names no creator of the text"
    (is (= #{} (creators-in-linked-art editor)))
    (is (= #{"Smith, John"} (creators-in-linked-art author))))
  (testing "each target is faithful"
    (doseq [to [:linked-art :marc21 :ntriples :dc :mods]]
      (is (= :faithful (fid/verdict (fid/audit {:from :mods :to to :source editor}))) (name to)))))

(deftest the-audit-flags-a-name-of-no-role-made-a-creator
  (testing "a Linked Art output that makes the editor the text's creator is no longer faithful"
    (with-redefs [palomar.convert/exporters
                  (update-in (var-get #'palomar.convert/exporters) [:linked-art :render]
                             (fn [f] (comp #(str/replace % #"\"used_for\""
                                                         "\"created_by\":{\"type\":\"Creation\",\"carried_out_by\":[{\"type\":\"Person\",\"_label\":\"Smith, John\"}]},\"used_for\"")
                                           f)))]
      (is (= :flagged (fid/verdict (fid/audit {:from :mods :to :linked-art :source editor})))))))
