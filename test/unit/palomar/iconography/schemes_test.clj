(ns palomar.iconography.schemes-test
  "Concept schemes: which vocabulary an IRI is of, a SKOS file read as a
   scheme, and one interface over it and Iconclass."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.iconography.schemes :as schemes]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.rules :as rules]))

(def ^:private iconclass (delay (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en" "fr"]})))

(deftest an-iri-says-which-vocabulary-it-is-of
  (doseq [[iri scheme id canonical]
          [["http://www.iconclass.org/rkd/25H217/" :iconclass "25H217" "https://iconclass.org/25H217"]
           ["https://iconclass.org/31A(%2B74)" :iconclass "31A(+74)" "https://iconclass.org/31A%28%2B74%29"]
           ["https://www.wikidata.org/wiki/Q3706062" :wikidata "Q3706062" "http://www.wikidata.org/entity/Q3706062"]
           ["http://vocab.getty.edu/page/aat/300011851" :aat "300011851" "http://vocab.getty.edu/aat/300011851"]
           ["http://d-nb.info/gnd/4035964-5" :gnd "4035964-5" "https://d-nb.info/gnd/4035964-5"]
           ["http://data.bnf.fr/ark:/12148/cb11944030k#about" :bnf "cb11944030k" "https://data.bnf.fr/ark:/12148/cb11944030k"]
           ["http://data.culture.fr/thesaurus/resource/ark:/67717/T523-477" :joconde "T523-477" "http://data.culture.fr/thesaurus/resource/ark:/67717/T523-477"]]]
    (is (= {:scheme scheme :local id :iri canonical} (schemes/identify iri)) iri)
    (is (= (schemes/identify iri) (schemes/identify canonical)) "the written form names the same concept"))
  (testing "an IRI of no vocabulary known here is itself, of no scheme"
    (is (= {:scheme nil :local nil :iri "https://example.org/c/1"} (schemes/identify "https://example.org/c/1"))))
  (testing "an iconclass.org IRI that names no notation is of no scheme: nothing is guessed"
    (is (nil? (:scheme (schemes/identify "https://iconclass.org/help")))))
  (testing "a code names a concept of the scheme it is given with"
    (is (= "https://iconclass.org/25F23%28LION%29" (:iri (schemes/coin :iconclass "25F23(LION)"))))
    (is (= "http://vocab.getty.edu/aat/300011851" (:iri (schemes/coin :aat "300011851"))))
    (is (nil? (schemes/coin :iconclass "nonsense")))
    (is (nil? (schemes/coin :aat "not a number")))
    (is (nil? (schemes/coin :nowhere "1")))))

(def ^:private skos-nt
  (str "<http://ex.org/animal> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.w3.org/2004/02/skos/core#Concept> .\n"
       "<http://ex.org/animal> <http://www.w3.org/2004/02/skos/core#prefLabel> \"animal\"@fr .\n"
       "<http://ex.org/animal> <http://www.w3.org/2004/02/skos/core#narrower> <http://ex.org/felin> .\n"
       "<http://ex.org/felin> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.w3.org/2004/02/skos/core#Concept> .\n"
       "<http://ex.org/felin> <http://www.w3.org/2004/02/skos/core#prefLabel> \"félin\"@fr .\n"
       "<http://ex.org/lion> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.w3.org/2004/02/skos/core#Concept> .\n"
       "<http://ex.org/lion> <http://www.w3.org/2004/02/skos/core#prefLabel> \"lion\"@fr .\n"
       "<http://ex.org/lion> <http://www.w3.org/2004/02/skos/core#prefLabel> \"lion\"@en .\n"
       "<http://ex.org/lion> <http://www.w3.org/2004/02/skos/core#altLabel> \"Panthera leo\" .\n"
       "<http://ex.org/lion> <http://www.w3.org/2004/02/skos/core#notation> \"T-12\" .\n"
       "<http://ex.org/lion> <http://www.w3.org/2004/02/skos/core#broader> <http://ex.org/felin> .\n"
       "<http://ex.org/lion> <http://www.w3.org/2004/02/skos/core#broader> <http://ex.org/embleme> .\n"
       "<http://ex.org/embleme> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.w3.org/2004/02/skos/core#Concept> .\n"
       "<http://ex.org/embleme> <http://www.w3.org/2004/02/skos/core#prefLabel> \"emblème\"@fr .\n"
       "<http://ex.org/note> <http://www.w3.org/2004/02/skos/core#prefLabel> \"no concept\"@fr .\n"))

(deftest a-skos-file-is-a-scheme
  (let [s (schemes/from-triples (nt/parse skos-nt) {:id :test})]
    (is (= {:id "http://ex.org/lion" :notation "T-12" :labels {"fr" "lion" "en" "lion"} :alts {nil ["Panthera leo"]}}
           (schemes/concept s "http://ex.org/lion")))
    (is (nil? (schemes/concept s "http://ex.org/note")) "a node not said to be a concept is none")
    (is (= #{"http://ex.org/felin" "http://ex.org/embleme"} (schemes/broader s "http://ex.org/lion")) "several broader concepts are kept")
    (is (= #{"http://ex.org/animal"} (schemes/broader s "http://ex.org/felin")) "narrower is broader, read the other way")
    (is (= [["http://ex.org/embleme" 1] ["http://ex.org/felin" 1] ["http://ex.org/animal" 2]] (schemes/ancestors s "http://ex.org/lion")))
    (testing "found by its label or its notation, whatever case and accents"
      (is (= #{"http://ex.org/lion"} (schemes/by-label s "LION")))
      (is (= #{"http://ex.org/lion"} (schemes/by-label s "panthera  leo")))
      (is (= #{"http://ex.org/felin"} (schemes/by-label s "felin")))
      (is (= #{} (schemes/by-label s "tigre"))))
    (is (= 4 (count (schemes/concept-ids s))))))

(deftest iconclass-answers-as-any-scheme-by-iri
  (let [s @iconclass]
    (is (= "25F23(LION)" (:notation (schemes/concept s "http://www.iconclass.org/rkd/25F23(LION)/"))))
    (is (= #{"https://iconclass.org/25F23%28...%29"} (schemes/broader s "https://iconclass.org/25F23(LION)")))
    (is (= ["https://iconclass.org/25F23%28...%29" 1] (first (schemes/ancestors s "https://iconclass.org/25F23(LION)"))))
    (is (nil? (schemes/concept s "http://ex.org/lion")))
    (is (= #{} (schemes/broader s "http://ex.org/lion")))
    (is (contains? (schemes/by-label s "beasts of prey, predatory animals: lion") "https://iconclass.org/25F23%28LION%29"))))

(deftest a-label-is-picked-in-the-language-asked-for
  (let [c (schemes/concept (schemes/from-triples (nt/parse skos-nt) {:id :test}) "http://ex.org/felin")]
    (is (= "félin" (schemes/label c "fr")))
    (is (= "félin" (schemes/label c "en")) "else in one it has")
    (is (nil? (schemes/label nil "fr")))))

(deftest the-vocabularies-of-images-are-those-the-lido-rules-read
  (testing "a subject in a vocabulary of images is depicted: the LIDO rules and this table agree on Iconclass"
    (is (schemes/shows? :iconclass))
    (is (not (schemes/shows? :aat)))
    (is (some #(contains? % :subject/ofness) (rules/vocab-concepts :lido/subject-schemes "https://iconclass.org/25F23")))))
