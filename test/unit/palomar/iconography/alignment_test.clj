(ns palomar.iconography.alignment-test
  "Mapping sets: SSSOM read and written, the mappings a SKOS file states,
   what makes one curated, and the checks run over a set."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.iconography.alignment :as al]
            [palomar.iconography.schemes :as schemes]
            [palomar.plugins.lrmoo.ntriples :as nt]))

(def ^:private joc "http://data.culture.fr/thesaurus/resource/ark:/67717/")
(def ^:private ic #(str "https://iconclass.org/" %))

(def ^:private tsv
  (str "# mapping_set_id: https://example.org/sets/joconde-iconclass\n"
       "# license: https://creativecommons.org/publicdomain/zero/1.0/\n"
       "# mapping_date: 2026-12-01\n"
       "# curie_map:\n"
       "#   joc: http://data.culture.fr/thesaurus/resource/ark:/67717/\n"
       "#   ic: https://iconclass.org/\n"
       "#   ex: https://example.org/people/\n"
       "subject_id\tsubject_label\tpredicate_id\tpredicate_modifier\tobject_id\tobject_label\tmapping_justification\tauthor_id\tconfidence\tobject_type\tcomment\n"
       "joc:T1\tlion\tskos:exactMatch\t\tic:25F23(LION)\tlion\tsemapv:ManualMappingCuration\tex:a|ex:b\t0.9\t\t\n"
       "joc:T2\ttigre\tskos:broadMatch\t\tic:25F23\tbeasts of prey\tsemapv:LexicalMatching\t\t\t\t\n"
       "joc:T3\tlion couché\tskos:exactMatch\tNot\tic:25F23(LION)\t\tsemapv:ManualMappingCuration\tex:a\t\t\t\n"
       "joc:T4\tsaint Jérôme au lion\tskos:exactMatch\t\tic:11H(JEROME) + ic:25F23(LION)\t\tsemapv:ManualMappingCuration\tex:a\t\tcomposed entity expression\t\n"
       "joc:T5\tbiniou\tskos:exactMatch\t\tsssom:NoTermFound\t\tsemapv:ManualMappingCuration\tex:a\t\t\tno bagpipe of this kind\n"))

(deftest a-sssom-table-is-read
  (let [{:keys [set mappings]} (al/read-sssom tsv)]
    (is (= "https://example.org/sets/joconde-iconclass" (:mapping_set_id set)))
    (is (= {:subject (str joc "T1") :subject-label "lion" :relation :exact
            :object (ic "25F23%28LION%29") :object-label "lion"
            :justification "semapv:ManualMappingCuration" :authors ["https://example.org/people/a" "https://example.org/people/b"]
            :confidence 0.9 :date "2026-12-01" :set "https://example.org/sets/joconde-iconclass" :row 1}
           (first mappings))
        "CURIEs expanded, IRIs in their canonical form, set-level slots propagated")
    (is (= [:exact :broad :exact :exact :exact] (map :relation mappings)))
    (is (true? (:not? (nth mappings 2))))
    (is (= {:all [(ic "11H%28JEROME%29") (ic "25F23%28LION%29")]} (:object (nth mappings 3))) "a compound object, all of its members")
    (is (= :none (:object (nth mappings 4))) "a curator looked and found no equivalent: said, not left out")))

(deftest what-cannot-be-read-is-refused-with-its-line
  (doseq [[what bad] {"no mapping set id"     (str/replace tsv "# mapping_set_id: https://example.org/sets/joconde-iconclass\n" "")
                      "an undeclared prefix"  (str/replace tsv "joc:T2" "nope:T2")
                      "a missing predicate"   (str/replace tsv "tigre\tskos:broadMatch" "tigre\t")
                      "a missing justification" (str/replace tsv "semapv:LexicalMatching" "")
                      "a confidence off scale" (str/replace tsv "\t0.9\t" "\t9\t")
                      "an unknown modifier"   (str/replace tsv "\tNot\t" "\tnever\t")
                      "a compound not said to be one" (str/replace tsv "composed entity expression" "")
                      "a missing column"      (str/replace tsv "mapping_justification" "why")
                      "a row too long"        (str tsv "a\tb\tc\td\te\tf\tg\th\ti\tj\tk\tl\n")
                      "a prefix map on one line" (str/replace tsv #"(?s)# curie_map:\n.*?\nsubject_id" "# curie_map: {joc: 'http://x.org/'}\nsubject_id")
                      "a prefix map that is text" (str/replace tsv #"(?s)# curie_map:\n.*?\nsubject_id" "# curie_map: none\nsubject_id")
                      "a prefix map that is a list" (str/replace tsv #"#   joc: " "#   - joc: ")
                      "a list in a map"       (str/replace tsv "#   ex: https" "#   - https")
                      "nothing"               ""}]
    (is (thrown? clojure.lang.ExceptionInfo (al/read-sssom bad)) what))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"line 10" (al/read-sssom (str/replace tsv "joc:T2" "nope:T2")))))

(deftest an-empty-prefix-map-is-read
  (is (= 1 (count (:mappings (al/read-sssom (str "# mapping_set_id: https://example.org/s\n# curie_map: {}\n"
                                                 "subject_id\tpredicate_id\tobject_id\tmapping_justification\n"
                                                 (ic "25F") "\tskos:exactMatch\thttp://vocab.getty.edu/aat/1\tsemapv:ManualMappingCuration\n")))))))

(deftest a-set-is-written-as-it-is-read
  (let [s (al/read-sssom tsv)]
    (is (= (:mappings s) (:mappings (al/read-sssom (al/->sssom s)))))
    (is (= (al/->sssom s) (al/->sssom (al/read-sssom (al/->sssom s)))) "the writer is stable")))

(deftest a-relation-is-only-what-its-predicate-says
  (is (= :unspecified (al/relation-of "http://www.w3.org/2004/02/skos/core#mappingRelation")) "a link of no stated kind")
  (is (= :broad (al/relation-of "http://www.w3.org/2004/02/skos/core#broadMatch")))
  (is (nil? (al/relation-of "http://www.w3.org/2004/02/skos/core#broader")) "a hierarchical relation is no mapping")
  (testing "a table with an unread predicate keeps the row, with no relation"
    (let [m (second (:mappings (al/read-sssom (str/replace tsv "tigre\tskos:broadMatch" "tigre\tskos:seeAlso"))))]
      (is (nil? (:relation m)))
      (is (= "http://www.w3.org/2004/02/skos/core#seeAlso" (:predicate m))))))

(deftest curated-means-a-person-decided
  (let [[m1 m2] (:mappings (al/read-sssom tsv))]
    (is (al/curated? m1))
    (is (not (al/curated? m2)) "a string comparison decides nothing")
    (is (al/curated? (assoc m2 :reviewers ["https://example.org/people/c"])) "unless someone reviewed it")
    (is (not (al/curated? (assoc m2 :reviewers ["https://example.org/people/c"] :reviewer-agreement -1.0))) "and agreed")
    (testing "a reviewer who disagrees outweighs who made it, and how"
      (doseq [j ["semapv:ManualMappingCuration" "semapv:MappingReview"]]
        (is (not (al/curated? (assoc m1 :justification j :reviewers ["https://example.org/people/c"] :reviewer-agreement -1.0))) j)))
    (is (not (al/curated? (assoc m1 :justification "semapv:UnspecifiedMatching"))))))

(deftest the-mappings-a-skos-file-states
  (let [t  (str "<" joc "T1> <http://www.w3.org/2004/02/skos/core#exactMatch> <http://www.iconclass.org/rkd/25F23(LION)/> .\n"
                "<" joc "T1> <http://www.w3.org/2004/02/skos/core#exactMatch> <https://www.wikidata.org/wiki/Q140> .\n"
                "<" joc "T1> <http://www.w3.org/2004/02/skos/core#prefLabel> \"lion\"@fr .\n"
                "<" joc "T2> <http://www.w3.org/2004/02/skos/core#broadMatch> <http://www.iconclass.org/rkd/25F23/> .\n")
        ms (al/from-skos (nt/parse t) {:set "https://example.org/s"})]
    (is (= [[(str joc "T1") :exact "http://www.wikidata.org/entity/Q140"] [(str joc "T1") :exact (ic "25F23%28LION%29")] [(str joc "T2") :broad (ic "25F23")]]
           (sort-by (juxt first last) (map (juxt :subject :relation :object) ms))))
    (is (every? #(= "semapv:UnspecifiedMatching" (:justification %)) ms) "the file does not say how they were made")
    (is (not-any? al/curated? ms))
    (testing "whoever imports it may say so, in their own name"
      (is (every? al/curated? (al/from-skos (nt/parse t) {:set "https://example.org/s" :justification "semapv:ManualMappingCuration" :authors ["https://example.org/people/a"]}))))
    (is (= 2 (count (al/from-skos (nt/parse t) {:set "https://example.org/s" :to :iconclass}))) "towards one vocabulary")))

(deftest a-mapping-read-backwards
  (is (= [:exact :narrow :broad :close :related :unspecified]
         (map #(:relation (al/invert {:subject "a" :object "b" :relation %})) [:exact :broad :narrow :close :related :unspecified])))
  (is (= ["b" "a"] ((juxt :subject :object) (al/invert {:subject "a" :object "b" :relation :broad}))))
  (is (nil? (al/invert {:subject "a" :object {:all ["b" "c"]} :relation :exact})) "one part of a compound is not the whole")
  (is (nil? (al/invert {:subject "a" :object :none :relation :exact}))))

(def ^:private skos-core "http://www.w3.org/2004/02/skos/core#")
(defn- concept-nt [iri up]
  (str "<" iri "> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <" skos-core "Concept> .\n"
       (when up (str "<" iri "> <" skos-core "broader> <" up "> .\n"))))
(def ^:private source (schemes/from-triples (nt/parse (str (concept-nt (str joc "T0") nil) (concept-nt (str joc "T1") (str joc "T0")) (concept-nt (str joc "T2") (str joc "T0")))) {:id :joconde}))
(def ^:private target (delay (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en"]})))

(defn- check [& ms]
  (set (map :problem (al/problems (map-indexed (fn [i m] (merge {:row (inc i) :justification "semapv:ManualMappingCuration"} m)) ms)
                                  {:from source :to @target}))))

(deftest a-set-is-checked
  (let [m (fn [s r o] {:subject (str joc s) :relation r :object (ic o)})]
    (is (= #{} (check (m "T1" :exact "25F23%28LION%29") (m "T0" :exact "25F"))))
    (testing "SKOS forbids an exact match that is also broad or related"
      (is (= #{:contradiction} (check (m "T1" :exact "25F") (m "T1" :broad "25F")))))
    (testing "a pair both said and denied"
      (is (= #{:contradiction} (check (m "T1" :exact "25F") (assoc (m "T1" :exact "25F") :not? true)))))
    (is (= #{:duplicate} (check (m "T1" :exact "25F") (m "T1" :exact "25F"))))
    (is (= #{:unknown-subject} (check (m "T9" :exact "25F"))))
    (is (= #{:unknown-object} (check (m "T1" :exact "25F99"))))
    (testing "one concept exactly two others, one broader than the other: both cannot be exact"
      (is (= #{:conflated-objects} (check (m "T1" :exact "25F") (m "T1" :exact "25F23")))))
    (testing "two concepts exactly one: they are said to be the same"
      (is (= #{:conflated-subjects} (check (m "T1" :exact "25F") (m "T2" :exact "25F")))))
    (testing "the hierarchies crossed: a narrower concept exactly a broader one"
      (is (= #{:crossed-hierarchy} (check (m "T1" :exact "25F") (m "T0" :exact "25F23")))))
    (is (= #{:unread-predicate} (check (assoc (m "T1" nil "25F") :predicate (str skos-core "seeAlso")))))
    (testing "each problem names its rows"
      (is (= [1 2] (:rows (first (al/problems [(assoc (m "T1" :exact "25F") :row 1) (assoc (m "T1" :broad "25F") :row 2)] {}))))))))
