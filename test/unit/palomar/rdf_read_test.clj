(ns palomar.rdf-read-test
  "The Turtle, TriG and JSON-LD readers (remediation B3), checked two ways
   against Apache Jena, the reference parser (a test-only dependency):

   - on every record of the fidelity fixtures, each writer's output read back
     by Palomar's reader and by Jena gives the very triples (or quads) the
     record's RDF view holds;
   - on generated triples, rendering then reading gives the triples back, with
     both readers.

   And a reader refuses, with a position, what its subset does not cover."
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.test.check :as tc]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [palomar.convert :as convert]
            [palomar.plugins.lrmoo.dataset :as dataset]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.rdf-read :as rr])
  (:import [org.apache.jena.graph Node]
           [org.apache.jena.riot Lang RDFParser]
           [org.apache.jena.sparql.core DatasetGraphFactory Quad]))

(def ^:private fixtures
  {:intermarc    "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"
   :intermarc-ng "test/fixtures/documentary/intermarc-ng/examples/fleurs-du-mal-oemi.xml"
   :unimarc      "test/fixtures/documentary/unimarc/sru/bnf-sru-verne-unimarc.xml"
   :dc           "test/fixtures/documentary/dublin-core/w3c_dc_example1.xml"
   :marc21       "test/fixtures/documentary/marc21/marcxml/loc_collection.xml"
   :mods         "test/fixtures/documentary/mods/loc_mods_book.xml"
   :iiif         "test/fixtures/documentary/iiif/manifest_book_simple.json"
   :ead          "test/fixtures/documentary/ead/ead3/ead3_multi_level_optimum.xml"
   :eac-cpf      "test/fixtures/documentary/eac-cpf/example_eac_cpf.xml"
   :lido         "test/fixtures/documentary/lido/staedel-lido-wrap.xml"})

(def ^:private xsd-string "http://www.w3.org/2001/XMLSchema#string")

(defn- term
  "A Jena node as the readers' term map (a plain literal has no datatype)."
  [^Node n]
  (cond
    (.isURI n)   {:iri (.getURI n)}
    (.isBlank n) {:bnode (str (.getBlankNodeLabel n))}
    :else (let [lang (.getLiteralLanguage n) dt (.getLiteralDatatypeURI n)]
            (cond-> {:lit (.getLiteralLexicalForm n)}
              (seq lang)                          (assoc :lang lang)
              (and (empty? lang) (not= dt xsd-string)) (assoc :datatype dt)))))

(defn- jena
  "The quads Jena reads from `doc` in `lang`, `[s p o g]`, `g` nil for the
   default graph."
  [^String doc ^Lang lang]
  (let [dsg (DatasetGraphFactory/create)]
    (-> (RDFParser/create) (.fromString doc) (.lang lang) (.parse dsg))
    (set (for [^Quad q (iterator-seq (.find dsg))]
           [(term (.getSubject q)) (term (.getPredicate q)) (term (.getObject q))
            (when-not (.isDefaultGraph q) (term (.getGraph q)))]))))

(defn- as-quads [triples] (set (map (fn [[s p o]] [s p o nil]) triples)))

(defn- view [triples] (as-quads (map (fn [[s p o]] [{:iri s} {:iri p} o]) triples)))

(defn- records [from]
  (:records (convert/to-wemi from (if (= from :dc) {:record-id :dc/x} {}) (slurp (fixtures from)))))

(deftest the-readers-agree-with-jena-on-every-fixture
  (testing "each writer's output, read by Palomar and by Jena, is the record's RDF view"
    (doseq [from (keys fixtures)
            r    (records from)
            :let [ts (view (export/triples r {}))]
            :when (seq ts)]
      (let [ttl (export/->turtle r) jld (export/->jsonld r) trig (dataset/->trig r)
            quads (set (nt/parse-quads (dataset/->nquads r)))
            msg   (str from " " (:id r))]
        (is (= ts (as-quads (rr/parse-turtle ttl)) (jena ttl Lang/TURTLE)) (str msg " Turtle"))
        (is (= ts (as-quads (rr/parse-jsonld jld)) (jena jld Lang/JSONLD)) (str msg " JSON-LD"))
        (is (= quads (set (rr/parse-trig trig)) (jena trig Lang/TRIG)) (str msg " TriG"))))))

;; --- generated triples ------------------------------------------------------------

(def ^:private namespaces
  ["http://www.cidoc-crm.org/cidoc-crm/" "http://iflastandards.info/ns/lrm/lrmoo/"
   "http://www.w3.org/2002/07/owl#" "http://www.w3.org/2004/02/skos/core#"
   "http://example.org/other/"])

(def ^:private gen-local
  "A local name, with characters a prefixed name must escape or cannot hold
   (but no `#`, bare `%` or `.`/`..` path segment, which would make the IRI
   invalid or not normal: Jena's JSON-LD reader drops or rewrites such an IRI)."
  (gen/such-that #(not (re-find #"(?:^|/)\.\.?(?:/|$)" %))
                 (gen/fmap #(apply str %)
                           (gen/vector (gen/one-of [gen/char-alphanumeric (gen/elements (seq "_-.~/():é·"))]) 0 8))
                 100))

(def ^:private gen-iri
  (gen/one-of [(gen/fmap #(str "urn:palomar:e:" %) (gen/not-empty gen/string-alphanumeric))
               (gen/fmap (fn [[ns l]] (str ns l)) (gen/tuple (gen/elements namespaces) gen-local))]))

(def ^:private gen-text
  (gen/fmap #(apply str %)
            (gen/vector (gen/one-of [gen/char (gen/elements ["é" "漢" "𝄞" "\"" "\\" "\n" "\r" "\t" "'"])]))))

(def ^:private gen-object
  (gen/one-of [(gen/fmap (fn [i] {:iri i}) gen-iri)
               (gen/fmap (fn [s] {:lit s}) gen-text)
               (gen/fmap (fn [[s l]] {:lit s :lang l}) (gen/tuple gen-text (gen/elements ["fr" "en-GB" "de-CH-1996"])))
               (gen/fmap (fn [[s d]] {:lit s :datatype d})
                         (gen/tuple gen-text (gen/elements ["urn:palomar:datatype:x" "http://example.org/dt#t"])))]))

(def ^:private gen-triple
  (gen/one-of [(gen/tuple gen-iri gen-iri gen-object)
               (gen/tuple gen-iri (gen/return export/rdf-type) (gen/fmap (fn [i] {:iri i}) gen-iri))]))

(def ^:private gen-triples (gen/fmap distinct (gen/not-empty (gen/vector gen-triple 1 12))))

(defn- round-trips? [triples]
  (let [ts     (view triples)
        graph  "urn:palomar:graph:test"
        ttl    (export/render-turtle triples)
        jld    (export/render-jsonld triples)
        trig   (export/render-trig [[nil triples] [graph triples]])
        quads  (into ts (map (fn [[s p o]] [s p o {:iri graph}])) ts)]
    (and (= ts (as-quads (rr/parse-turtle ttl)) (jena ttl Lang/TURTLE))
         (= ts (as-quads (rr/parse-jsonld jld)) (jena jld Lang/JSONLD))
         (= quads (set (rr/parse-trig trig)) (jena trig Lang/TRIG)))))

(deftest rendering-then-reading-gives-the-triples-back
  (let [result (tc/quick-check 300 (prop/for-all [ts gen-triples] (round-trips? ts)) :seed 20261214)]
    (is (:pass? result) (pr-str (select-keys result [:shrunk :seed :result])))))

;; --- what a reader refuses ------------------------------------------------------------

(defn- refusal [f doc]
  (try (f doc) nil (catch clojure.lang.ExceptionInfo e [(ex-message e) (ex-data e)])))

(deftest a-reader-refuses-what-it-does-not-cover
  (testing "Turtle and TriG: an unread construct throws with its line and column"
    (doseq [[doc where] [["@base <http://x/> ." [1 1]]
                         ["<http://x/s> <http://x/p> [ <http://x/q> 1 ] ." [1 27]]
                         ["<http://x/s> <http://x/p> ( 1 2 ) ." [1 27]]
                         ["<http://x/s>\n  <http://x/p> \"\"\"long\"\"\" ." [2 16]]
                         ["<s> <http://x/p> 1 ." [1 4]]
                         ["<http://x/s> <http://x/p> u:o ." [1 29]]
                         ["<http://x/s> <http://x/p> \"open ." [1 34]]]]
      (let [[msg data] (refusal rr/parse-turtle doc)]
        (is msg (str "no refusal for " (pr-str doc)))
        (is (= where [(:line data) (:column data)]) (str msg)))))
  (testing "TriG reads what Turtle does not: a graph block"
    (is (refusal rr/parse-turtle "<http://x/g> { <http://x/s> <http://x/p> 1 . }"))
    (is (= [[{:iri "http://x/s"} {:iri "http://x/p"}
             {:lit "1" :datatype "http://www.w3.org/2001/XMLSchema#integer"} {:iri "http://x/g"}]]
           (rr/parse-trig "<http://x/g> { <http://x/s> <http://x/p> 1 . }"))))
  (testing "JSON-LD: a remote context, an unread keyword or an unmapped key throws"
    (doseq [doc ["{\"@context\": \"https://linked.art/ns/v1/linked-art.json\", \"@id\": \"http://x/s\"}"
                 "{\"@context\": {\"@vocab\": \"http://x/\"}, \"@id\": \"http://x/s\"}"
                 "{\"@id\": \"http://x/s\", \"http://x/p\": {\"@list\": [1]}}"
                 "{\"@id\": \"http://x/s\", \"label\": \"unmapped\"}"
                 "{\"@id\": \"http://x/s\", \"http://x/p\": 1.5}"
                 "not json"]]
      (is (refusal rr/parse-jsonld doc) (str "no refusal for " doc)))))
