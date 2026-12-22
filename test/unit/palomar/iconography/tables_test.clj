(ns palomar.iconography.tables-test
  "Indexing tables: the grammars of their cells, their translation."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.iconography.descriptions :as desc]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.tables :as tables]))

(defn- terms [grammar cell] (map (juxt :term :under) (:terms (tables/read-cell grammar cell))))

(deftest a-list-is-its-terms
  (is (= [["25F23(LION)" []] ["11H(JEROME)36" []]] (terms :list "25F23(LION); 11H(JEROME)36 ;"))))

(deftest the-joconde-syntax-is-read
  (testing "a theme, its elements, their precisions"
    (is (= [["portrait" []] ["homme" ["portrait"]] ["à mi-corps" ["portrait" "homme"]] ["de face" ["portrait" "homme"]] ["livre" ["portrait"]]]
           (terms :joconde "portrait (homme : à mi-corps, de face ; livre)"))))
  (testing "nested, and several themes"
    (is (= [["scène biblique" []] ["Vierge" ["scène biblique"]] ["assis" ["scène biblique" "Vierge"]] ["fond de paysage" []] ["mer" ["fond de paysage"]]]
           (terms :joconde "scène biblique (Vierge (assis)) ; fond de paysage (mer)"))))
  (testing "a parenthesis left open or closed twice loses no term, and is told"
    (is (= [["figure" []] ["femme" ["figure"]] ["ligne" ["figure" "femme"]]] (terms :joconde "figure (femme : ligne")))
    (is (= [["a" []] ["b" []]] (terms :joconde "a) , b")))
    (is (= [false false true] (map #(:balanced? (tables/read-cell :joconde %)) ["figure (femme" "a) , b" "a (b)"]))))
  (is (= {:terms [] :balanced? true} (tables/read-cell :joconde "")))
  (is (= ["x" "y"] (map first (terms :joconde ":: x ;; , () : y")))))

(def ^:private table "REF\tTITRE\tREPR\n001\tLion\tlion ; objet\n002\tRien\t\n003\tAutre\t25F23(LION)\n")

(deftest a-table-is-read-by-its-columns
  (is (= [["001" 2] ["002" 0] ["003" 1]]
         (map (juxt :record (comp count :terms)) (tables/read-table table {:id "REF" :subject "REPR"}))))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"no column \"SUJET\"" (tables/read-table table {:id "REF" :subject "SUJET"})))
  (is (thrown? clojure.lang.ExceptionInfo (tables/read-table table {:id "REF" :subject "REPR" :grammar :nope}))))

(def ^:private aat "http://vocab.getty.edu/aat/7")

(deftest a-table-is-translated-term-by-term
  (let [scheme (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en" "fr"]})
        ctx    (desc/context [{:row 4 :set "urn:x:set" :subject "https://iconclass.org/25F23%28LION%29" :relation :exact :object aat
                               :object-label "lion" :justification "semapv:ManualMappingCuration"}]
                 {:from-id :iconclass :to-id :aat :from scheme})
        rows   (tables/read-table table {:id "REF" :subject "REPR"})
        report (vec (tables/translate-table ctx rows))]
    (is (= [["001" :unknown-label] ["001" :unknown-label] ["003" :exact]] (map (juxt :record :outcome) report)))
    (is (= {:descriptions 3 :by-outcome {:unknown-label 2 :exact 1} :concepts 1 :records {:all 2 :sure 1}} (desc/summary report)))
    (is (= ["003" "25F23(LION)" "exact" "exact" "asserted" aat "lion" "0" "" "urn:x:set" "4"]
           (str/split (last (str/split-lines (tables/report->tsv report))) #"\t")))
    (is (= 4 (count (str/split-lines (tables/report->tsv report)))) "a term with no answer has its line")
    (is (= [["https://iconclass.org/25F23%28LION%29" 1]] (tables/usage scheme :iconclass rows)))))

(deftest a-word-is-no-id-of-a-vocabulary-whose-ids-look-like-words
  (let [ark    "http://data.culture.fr/thesaurus/resource/ark:/67717/"
        skos   "http://www.w3.org/2004/02/skos/core#"
        scheme (schemes/from-triples [[{:iri (str ark "x1")} {:iri "http://www.w3.org/1999/02/22-rdf-syntax-ns#type"} {:iri (str skos "Concept")}]
                                      [{:iri (str ark "x1")} {:iri (str skos "prefLabel")} {:lit "homme" :lang "fr"}]]
                                     {:id :joconde})
        ctx    (desc/context [{:row 1 :set "urn:x:s" :subject (str ark "x1") :relation :exact :object "https://iconclass.org/31A"
                               :justification "semapv:ManualMappingCuration"}]
                 {:from-id :joconde :to-id :iconclass :from scheme})]
    (is (= [["homme" :exact] ["x1" :exact] ["femme" :unknown-label]]
           (map (juxt :label :outcome) (tables/translate-table ctx [{:record "r" :terms [{:term "homme"} {:term "x1"} {:term "femme"}]}]))))))

(deftest a-word-is-made-no-id-when-no-scheme-can-tell
  (let [ctx (desc/context [] {:from-id :joconde :to-id :iconclass})]
    (is (= [nil nil "http://data.culture.fr/thesaurus/resource/ark:/67717/T523-1"]
           (map :concept (tables/translate-table ctx [{:record "r" :terms [{:term "homme"} {:term "saint Jérôme 2"} {:term "T523-1"}]}])))))
  (is (= ["http://vocab.getty.edu/aat/1"]
         (map :concept (tables/translate-table (desc/context [] {:from-id :aat :to-id :iconclass}) [{:record "r" :terms [{:term "1"}]}])))))
