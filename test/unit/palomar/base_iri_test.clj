(ns palomar.base-iri-test
  "An institution's base IRI for the nodes Palomar mints (remediation C2):
   `:base-iri` / `--base-iri` names every minted node under it, in every RDF
   writer and in Linked Art; the default is unchanged; a base that is no IRI
   prefix is refused."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.rdf-read :as rr]))

(def ^:private marc21 "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")
(def ^:private lido "test/fixtures/documentary/lido/staedel-lido-wrap.xml")
(def ^:private base "https://data.example.org/id/")

(def ^:private readers
  {:ntriples nt/parse :crm nt/parse :crm-only nt/parse :prov nt/parse
   :nquads nt/parse-quads :trig rr/parse-trig :turtle rr/parse-turtle :jsonld rr/parse-jsonld})

(defn- iris [to output]
  (into #{} (comp (mapcat (fn [q] (take 3 q))) (keep :iri)) ((readers to) output)))

(defn- export [from source to opts]
  (:output (convert/convert (merge {:from from :to to :source source} opts))))

(deftest every-rdf-writer-names-minted-nodes-under-the-base
  (doseq [to (sort (keys readers))]
    (let [plain (iris to (export :marc21 (slurp marc21) to {}))
          based (iris to (export :marc21 (slurp marc21) to {:base-iri base}))]
      (testing (str to ": by default, minted nodes are urn:palomar: IRIs")
        (is (some #(str/starts-with? % "urn:palomar:ent:") plain)))
      (testing (str to ": with a base, no minted node is left under urn:palomar:ent: or :appellation:")
        (is (some #(str/starts-with? % (str base "ent/")) based))
        (is (not-any? #(re-find #"^urn:palomar:(ent|appellation|marc):" %) based))))))

(deftest linked-art-names-minted-nodes-under-the-base
  (let [plain (export :lido (slurp lido) :linked-art {})
        based (export :lido (slurp lido) :linked-art {:base-iri base})]
    (is (str/includes? plain "urn:palomar:ent:"))
    (is (str/includes? based (str base "ent/")))
    (is (not (str/includes? based "urn:palomar:ent:")))))

(deftest a-base-is-an-iri-prefix
  (doseq [bad ["data.example.org/" "https://example.org/a b/" "https://example.org/id"]]
    (is (thrown? clojure.lang.ExceptionInfo (export :marc21 (slurp marc21) :ntriples {:base-iri bad})) bad))
  (is (string? (export :marc21 (slurp marc21) :ntriples {:base-iri "https://example.org/id#"}))))

(deftest the-cli-takes-a-base
  (let [{:keys [exit out]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--base-iri" base])]
    (is (= 0 exit))
    (is (str/includes? out (str "<" base "ent/"))))
  (is (= 2 (:exit (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--base-iri" "not an iri"])))))

(deftest the-manifest-records-the-base
  (let [m (str (System/getProperty "java.io.tmpdir") "/palomar-c2-" (System/nanoTime) ".edn")]
    (try
      (is (= 0 (:exit (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--base-iri" base "--manifest" m]))))
      (is (= base (get-in (edn/read-string (slurp m)) [:options :base-iri])))
      (finally (io/delete-file m true)))))

(deftest the-default-is-unchanged-and-audited
  (testing "the audit, which renders without a base, still finds every relation"
    (is (empty? (get-in (fidelity/audit {:from :marc21 :to :ntriples :source (slurp marc21)}) [:relations :unaccounted])))))
