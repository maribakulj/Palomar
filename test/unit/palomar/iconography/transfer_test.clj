(ns palomar.iconography.transfer-test
  "What a mapping lets one say in another vocabulary of what a description
   says in its own: the answers, how sure each is, and what is lost."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.iconography.alignment :as al]
            [palomar.iconography.schemes :as schemes]
            [palomar.iconography.transfer :as transfer]
            [palomar.plugins.lrmoo.ntriples :as nt]))

(defn- scheme
  "A scheme from `{concept #{broader}}`."
  [up]
  (schemes/from-triples
   (nt/parse (apply str (for [[c bs] up]
                          (apply str "<http://s/" c "> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.w3.org/2004/02/skos/core#Concept> .\n"
                                 "<http://s/" c "> <http://www.w3.org/2004/02/skos/core#prefLabel> \"" c "\" .\n"
                                 (for [b bs] (str "<http://s/" c "> <http://www.w3.org/2004/02/skos/core#broader> <http://s/" b "> .\n"))))))
   {:id :test}))

(def ^:private from (scheme {"animal" #{} "emblem" #{} "feline" #{"animal"} "lion" #{"feline" "emblem"} "cub" #{"lion"}}))
(def ^:private to (scheme {"t-animals" #{} "t-beasts" #{"t-animals"} "t-lion" #{"t-beasts"} "t-heraldry" #{}}))

(defn- m
  ([s r o] (m s r o {}))
  ([s r o more] (merge {:subject (str "http://s/" s) :relation r :justification "semapv:ManualMappingCuration" :row 1
                        :object (cond (keyword? o) o (map? o) (update-vals o #(mapv (partial str "http://s/") %)) :else (str "http://s/" o))}
                       more)))

(def ^:private computed {:justification "semapv:LexicalMatching"})

(defn- answers [concept & ms]
  (map (fn [{:keys [object relation status steps]}] [(subs object 9) relation status steps])
       (:answers (transfer/translate (transfer/index ms {:from from :to to}) (str "http://s/" concept)))))

(defn- outcome [concept & ms]
  (:outcome (transfer/translate (transfer/index ms {:from from :to to}) (str "http://s/" concept))))

(deftest a-curated-equivalence-carries-over
  (is (= [["t-lion" :exact :asserted 0]] (answers "lion" (m "lion" :exact "t-lion"))))
  (is (= :exact (outcome "lion" (m "lion" :exact "t-lion")))))

(deftest a-broader-concept-is-true-and-says-less
  (is (= [["t-beasts" :broad :asserted 0]] (answers "lion" (m "lion" :broad "t-beasts"))))
  (is (= :broader (outcome "lion" (m "lion" :broad "t-beasts")))))

(deftest what-is-not-sure-is-only-proposed
  (doseq [r [:close :narrow :unspecified]]
    (is (= [["t-lion" r :proposed 0]] (answers "lion" (m "lion" r "t-lion"))) (str r " does not say the image shows the object"))
    (is (= :proposed (outcome "lion" (m "lion" r "t-lion")))))
  (is (= [["t-lion" :exact :proposed 0]] (answers "lion" (m "lion" :exact "t-lion" computed))) "an equivalence nobody decided"))

(deftest what-is-only-related-is-never-carried-over
  (is (= [] (answers "lion" (m "lion" :related "t-heraldry"))))
  (is (= :related-only (outcome "lion" (m "lion" :related "t-heraldry")))))

(deftest a-concept-of-no-mapping-takes-its-ancestors
  (testing "what shows a cub shows a lion, and so what a lion is mapped to: true, and less precise"
    (is (= [["t-lion" :broad :asserted 1]] (answers "cub" (m "lion" :exact "t-lion")))))
  (testing "the nearest mapped ancestor of each branch, not those above it"
    (is (= [["t-beasts" :broad :asserted 1]] (answers "lion" (m "feline" :exact "t-beasts") (m "animal" :exact "t-animals"))))
    (is (= #{["t-beasts" :broad :asserted 1] ["t-heraldry" :broad :asserted 1]}
           (set (answers "lion" (m "feline" :exact "t-beasts") (m "emblem" :exact "t-heraldry"))))))
  (testing "never through a mapping that is not at least as broad"
    (is (= [] (answers "cub" (m "lion" :close "t-lion") (m "lion" :narrow "t-lion") (m "lion" :unspecified "t-heraldry")))))
  (testing "a computed equivalence of an ancestor is as sure as it is itself"
    (is (= [["t-lion" :broad :proposed 1]] (answers "cub" (m "lion" :exact "t-lion" computed)))))
  (testing "no further than asked"
    (is (= [] (map :object (:answers (transfer/translate (transfer/index [(m "animal" :exact "t-animals")] {:from from :to to :max-steps 1}) "http://s/lion")))))))

(deftest a-proposal-does-not-hide-what-is-sure
  (testing "a computed equivalence beside a sure broader answer: both are given, each for what it is"
    (is (= [["t-lion" :exact :proposed 0] ["t-animals" :broad :asserted 2]]
           (answers "lion" (m "lion" :exact "t-lion" computed) (m "animal" :exact "t-animals"))))
    (is (= :broader (outcome "lion" (m "lion" :exact "t-lion" computed) (m "animal" :exact "t-animals"))))))

(deftest an-answer-that-another-implies-is-left-out
  (is (= [["t-lion" :exact :asserted 0]] (answers "lion" (m "lion" :exact "t-lion") (m "lion" :broad "t-animals")))
      "t-animals is above t-lion"))

(deftest a-compound
  (testing "a concept two others express together: each is true of the image, and that they were one subject is lost"
    (is (= [["t-lion" :part :asserted 0] ["t-heraldry" :part :asserted 0]] (answers "lion" (m "lion" :exact {:all ["t-lion" "t-heraldry"]}))))
    (is (= :parts (outcome "lion" (m "lion" :exact {:all ["t-lion" "t-heraldry"]})))))
  (testing "a concept two others cover between them: one or the other, the mapping does not say which"
    (is (= [["t-lion" :either :proposed 0] ["t-heraldry" :either :proposed 0]] (answers "lion" (m "lion" :exact {:any ["t-lion" "t-heraldry"]}))))))

(deftest a-denial-outweighs-any-mapping
  (is (= [] (answers "lion" (m "lion" :exact "t-lion" computed) (m "lion" :exact "t-lion" {:not? true}))))
  (testing "it denies the relation it names only: not exact may still be broader"
    (is (= [["t-beasts" :broad :asserted 0]] (answers "lion" (m "lion" :broad "t-beasts") (m "lion" :exact "t-beasts" {:not? true}))))))

(deftest a-denial-holds-against-what-an-ancestor-says
  (is (= [] (answers "lion" (m "animal" :exact "t-animals") (m "lion" :broad "t-animals" {:not? true}))))
  (is (= [] (answers "cub" (m "animal" :exact "t-animals") (m "lion" :broad "t-animals" {:not? true})))
      "a cub is an animal by being a lion only")
  (testing "on the branch it denies, not on another"
    (is (= [["t-animals" :broad :asserted 3]] (answers "cub" (m "animal" :exact "t-animals") (m "emblem" :broad "t-animals" {:not? true})))))
  (testing "a denial of any link denies each"
    (is (= [] (answers "lion" (m "lion" :exact "t-lion") (m "lion" :unspecified "t-lion" {:not? true})))))
  (testing "a link of no stated kind, denied"
    (is (= :denied (outcome "lion" (m "lion" :unspecified "t-lion") (m "lion" :unspecified "t-lion" {:not? true})))))
  (testing "and says so, in place of a subject nobody mapped"
    (is (= :denied (outcome "lion" (m "animal" :exact "t-animals") (m "lion" :broad "t-animals" {:not? true}))))
    (is (= :denied (outcome "lion" (m "lion" :exact "t-lion" computed) (m "lion" :exact "t-lion" {:not? true})))))
  (testing "nor does what is under the denied concept pass"
    (is (= [] (answers "lion" (m "feline" :exact "t-beasts") (m "lion" :broad "t-animals" {:not? true})))))
  (testing "one a program computed refutes no person's mapping"
    (is (= [["t-lion" :exact :asserted 0]] (answers "lion" (m "lion" :exact "t-lion") (m "lion" :exact "t-lion" (assoc computed :not? true)))))))

(deftest a-concept-its-vocabulary-does-not-hold-gets-nothing-sure
  (let [r (transfer/translate (transfer/index [(m "tiger" :exact "t-lion")] {:from from :to to}) "http://s/tiger")]
    (is (= :unknown-concept (:outcome r)))
    (is (= [:proposed] (map :status (:answers r))) "what its row says is not lost, nor sure"))
  (let [ic (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en"]})
        r  (transfer/translate (transfer/index [(assoc (m "" :exact "t-lion") :subject "https://iconclass.org/25F23")] {:from ic :to to}) "https://iconclass.org/25F239")]
    (is (= :unknown-concept (:outcome r)) "a digit too many")
    (is (not-any? #(= :asserted (:status %)) (:answers r)))))

(deftest a-cycle-hides-no-answer
  (let [loop-to   (scheme {"t1" #{"t2"} "t2" #{"t1"}})
        loop-from (scheme {"a" #{"b"} "b" #{"c"} "c" #{"b"}})
        run (fn [opts id & ms] (let [r (transfer/translate (transfer/index ms opts) (str "http://s/" id))] [(:outcome r) (set (map #(subs (:object %) 9) (:answers r)))]))]
    (is (= [:parts #{"t1" "t2"}] (run {:to loop-to} "x" (m "x" :exact {:all ["t1" "t2"]}))))
    (is (= [:broader #{"t1" "t3"}] (run {:from loop-from} "a" (m "b" :exact "t1") (m "c" :exact "t3"))))))

(deftest what-has-no-answer-says-why
  (is (= :unmapped (outcome "lion" (m "lion" :exact :none computed))) "a program that finds nothing is no search by a person")
  (is (= :no-equivalent (outcome "lion" (m "lion" :exact :none))) "a curator looked")
  (is (= :unmapped (outcome "lion" (m "animal" :related "t-heraldry"))) "nobody did")
  (is (= :unknown-concept (outcome "tiger" (m "lion" :exact "t-lion"))))
  (testing "a curator's no equivalent does not refute what an ancestor's says"
    (is (= [["t-animals" :broad :asserted 2]] (answers "lion" (m "lion" :exact :none) (m "animal" :exact "t-animals"))))))

(deftest each-answer-names-its-mapping
  (let [a (first (:answers (transfer/translate (transfer/index [(m "lion" :exact "t-lion" {:row 7 :set "http://set" :confidence 0.8})] {:from from :to to}) "http://s/cub")))]
    (is (= {:row 7 :set "http://set" :confidence 0.8} (select-keys (:mapping a) [:row :set :confidence])))
    (is (= "http://s/lion" (:through a)))))

(deftest two-tables-composed
  (let [compose (fn [r1 r2] (map (juxt :subject :relation :object) (transfer/compose [(m "a" r1 "hub")] [(m "hub" r2 "z")])))]
    (is (= [["http://s/a" :exact "http://s/z"]] (compose :exact :exact)))
    (is (= [["http://s/a" :broad "http://s/z"]] (compose :exact :broad)))
    (is (= [["http://s/a" :broad "http://s/z"]] (compose :broad :broad)))
    (is (= [["http://s/a" :narrow "http://s/z"]] (compose :narrow :exact)))
    (is (= [["http://s/a" :close "http://s/z"]] (compose :close :exact)))
    (is (= [["http://s/a" :unspecified "http://s/z"]] (compose :unspecified :exact)))
    (testing "two published links of no stated kind, as Wikidata's, make one"
      (is (= [["http://s/a" :unspecified "http://s/z"]] (compose :unspecified :unspecified) (compose :unspecified :broad))))
    (doseq [[r1 r2] [[:broad :narrow] [:narrow :broad] [:close :close] [:close :broad] [:related :exact] [:unspecified :related]]]
      (is (= [] (compose r1 r2)) (str r1 " then " r2 " says nothing of the two ends"))))
  (testing "a composition is computed, whatever made its two steps: proposed until someone reviews it"
    (let [c (first (transfer/compose [(m "a" :exact "hub")] [(m "hub" :exact "z")]))]
      (is (= "semapv:MappingChaining" (:justification c)))
      (is (not (al/curated? c)))
      (is (= "by http://s/hub" (:comment c)))))
  (testing "one row a pair, however many hubs, and a denial never chains"
    (is (= 1 (count (transfer/compose [(m "a" :exact "h1") (m "a" :exact "h2")] [(m "h1" :exact "z") (m "h2" :exact "z")]))))
    (is (= [] (transfer/compose [(m "a" :exact "hub" {:not? true})] [(m "hub" :exact "z")])))))
