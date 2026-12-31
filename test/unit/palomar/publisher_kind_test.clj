(ns palomar.publisher-kind-test
  "A publisher whose source states no kind is a statement of the Publishing
   activity, whatever another agent of the same name is (ADR 0117, 0133):
   a corporate author named as its publisher does not make the publisher a
   Group, and no actor is written without its node."
  (:require [clojure.data.json :as json]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private src
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><recordInfo><recordIdentifier source=\"dnb\">p1</recordIdentifier></recordInfo>"
       "<name type=\"corporate\"><namePart>Wallraf-Richartz-Museum</namePart>"
       "<role><roleTerm authority=\"marcrelator\" type=\"code\">aut</roleTerm></role></name>"
       "<originInfo eventType=\"publication\"><publisher>Wallraf-Richartz-Museum</publisher>"
       "<dateIssued>1961</dateIssued></originInfo>"
       "<titleInfo><title>100 Jahre Wallraf-Richartz-Museum</title></titleInfo></mods>"))

(deftest a-publisher-of-no-stated-kind-is-a-statement-even-named-as-a-group
  (let [doc (json/read-str (:output (convert/convert {:from :mods :to :linked-art :source src})))
        act (first (get doc "used_for"))]
    (is (every? #(get % "id") (concat (get-in doc ["created_by" "carried_out_by"]) (get act "carried_out_by"))) (pr-str doc))
    (is (nil? (get act "carried_out_by")) (pr-str act))
    (is (= ["Wallraf-Richartz-Museum"] (map #(get % "content") (get act "referred_to_by"))) (pr-str act))
    (is (= :faithful (fid/verdict (fid/audit {:from :mods :to :linked-art :source src}))))))
