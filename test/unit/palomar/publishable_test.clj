(ns palomar.publishable-test
  "A fact a target states must carry its provenance (remediation C1): the
   `PublishableAssertion` profile, the `:export/unsourced-fact` diagnostic, and
   the refusal `:require-provenance?` / `--require-provenance` asks for."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]
            [palomar.loss-report :as lr]
            [palomar.model :as model]))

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

(defn- opts [from] (if (= from :dc) {:record-id :dc/x} {}))

(defn- unsourced
  "`to-wemi` as a plugin that forgets the provenance of every title would."
  [real]
  (fn [from o source]
    (update (real from o source) :records
            (partial mapv (fn [r] (update r :assertions
                                          (partial mapv #(if (= :canon/title (:predicate %)) (dissoc % :provenance) %))))))))

(deftest the-profile-requires-provenance
  (let [a (model/assertion {:subject :x/r :predicate :canon/title :value "T"})]
    (is (model/valid-assertion? a) "an assertion may come with no provenance")
    (is (not (model/publishable? a)) "a fact may not")
    (is (some? (model/explain-publishable a)))
    (is (not (model/publishable? (assoc a :provenance {}))) "an empty provenance says nothing")
    (is (model/publishable? (assoc a :provenance {:pass :ingest})))))

(deftest every-real-fixture-is-publishable
  (testing "each spoke's facts carry their provenance: no diagnostic, and the refusal lets them through"
    (doseq [from (keys fixtures)
            to   [:ntriples :jsonld :linked-art :dc]
            :when (convert/accepts? to (convert/source-resource-type from))]
      (let [{:keys [loss]} (convert/convert {:from from :to to :source (slurp (fixtures from)) :opts (opts from)
                                             :require-provenance? true})]
        (is (nil? (:unsourced-facts loss)) (str from " -> " to))))))

(deftest an-unsourced-fact-is-diagnosed-then-refused
  (let [real convert/to-wemi]
    (with-redefs [convert/to-wemi (unsourced real)]
      (testing "a fact-stating target says which facts have no provenance"
        (let [{:keys [loss output]} (convert/convert {:from :marc21 :to :ntriples :source (slurp (fixtures :marc21))})]
          (is (seq output))
          (is (= 2 (:records (:unsourced-facts loss))))
          (is (pos? (:facts (:unsourced-facts loss))))
          (is (str/includes? (lr/format-conversion-report loss) "no provenance"))))
      (testing "a history target states no fact: nothing to say"
        (let [{:keys [loss]} (convert/convert {:from :marc21 :to :prov :source (slurp (fixtures :marc21))})]
          (is (nil? (:unsourced-facts loss)))))
      (testing ":require-provenance? refuses the export"
        (let [e (try (convert/convert {:from :marc21 :to :ntriples :source (slurp (fixtures :marc21))
                                       :require-provenance? true})
                     nil
                     (catch clojure.lang.ExceptionInfo e e))]
          (is (some? e))
          (is (str/includes? (ex-message e) "no provenance"))
          (is (pos? (:unsourced (ex-data e)))))))))

(deftest the-cli-refuses-and-writes-nothing
  (let [real convert/to-wemi
        out  (str (System/getProperty "java.io.tmpdir") "/palomar-c1-" (System/nanoTime) ".nt")]
    (testing "--require-provenance on real data: converted"
      (let [{:keys [exit]} (cli/run ["convert" (fixtures :marc21) "--from" "marc21" "--to" "ntriples"
                                     "--require-provenance" "--out" out])]
        (is (= 0 exit))
        (is (.exists (io/file out)))
        (io/delete-file out true)))
    (testing "--require-provenance with an unsourced fact: exit 1, nothing written"
      (with-redefs [convert/to-wemi (unsourced real)]
        (let [{:keys [exit err]} (cli/run ["convert" (fixtures :marc21) "--from" "marc21" "--to" "ntriples"
                                           "--require-provenance" "--out" out])]
          (is (= 1 exit))
          (is (str/includes? err "UNSOURCED"))
          (is (not (.exists (io/file out)))))))))
