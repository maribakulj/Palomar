(ns palomar.convert-test
  "Tests for the end-to-end conversion assembly: every source spoke reaches the
   pivot, every target serialisation renders, and the loss report accounts all
   edges — proving the parts compose into one `convert` call."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as cv]
            [palomar.curate :as curate]
            [palomar.model :as model]))

(def ^:private fixtures
  {:intermarc    "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"
   :intermarc-ng "test/fixtures/documentary/intermarc-ng/examples/fleurs-du-mal-oemi.xml"
   :unimarc      "test/fixtures/documentary/unimarc/sru/bnf-sru-verne-unimarc.xml"
   :dc           "test/fixtures/documentary/dublin-core/w3c_dc_example1.xml"
   :marc21       "test/fixtures/documentary/marc21/marcxml/loc_collection.xml"
   :mods         "test/fixtures/documentary/mods/loc_mods_book.xml"
   :iiif         "test/fixtures/documentary/iiif/manifest_image_simple.json"})

(defn- src [k] (slurp (fixtures k)))

(deftest every-spoke-reaches-the-rdf-pivot
  (testing "all seven importers convert to the LRMoo N-Triples pivot"
    (doseq [from [:intermarc :intermarc-ng :unimarc :dc :marc21 :mods :iiif]]
      (let [{:keys [output records loss]}
            (cv/convert {:from from :to :ntriples :source (src from)
                         :opts (if (= from :dc) {:record-id :dc/x} {})})]
        (is (pos? records) (str from " produced records"))
        (is (str/includes? output "lrmoo/F3_Manifestation") (str from " reached WEMI"))
        (is (pos? (:total loss)) (str from " reported loss"))
        (is (contains? (:by-edge loss) :export) (str from " has an export edge"))))))

(deftest the-pivot-renders-to-every-target
  (testing "one source (MARC21 Ray Charles) serialises to all ten targets"
    (let [s (src :marc21)]
      (doseq [[to needle] [[:ntriples   "lrmoo/F3_Manifestation"]
                           [:turtle     "@prefix lrmoo:"]
                           [:jsonld     "@graph"]
                           [:crm        "cidoc-crm/E73_Information_Object"]
                           [:crm-only   "cidoc-crm/E73_Information_Object"]
                           [:linked-art "\"type\":\"LinguisticObject\""]
                           [:dc         "<dc:title"]
                           [:marc21     "<controlfield tag=\"001\""]
                           [:mods       "<mods xmlns="]]]
        (let [{:keys [output loss]} (cv/convert {:from :marc21 :to to :source s})]
          (is (str/includes? output needle) (str "target " to))
          (is (pos? (:total loss)) (str "target " to " reported loss"))))
      (testing "target :iiif — a MARC record is not a valid manifest (no URI id, no canvas extent): refused, and said so"
        (let [{:keys [output loss]} (cv/convert {:from :marc21 :to :iiif :source s})]
          (is (= "" output))
          (is (contains? (set (:source-fields loss)) :iiif/manifest)))))))

(deftest the-marc21-to-linked-art-path-is-faithful
  (testing "MARC21 -> pivot -> Linked Art carries the title onto the edition's text (a LinguisticObject, not a physical object)"
    (let [{:keys [output]} (cv/convert {:from :marc21 :to :linked-art :source (src :marc21)})]
      (is (str/includes? output "\"type\":\"LinguisticObject\""))
      (is (not (str/includes? output "HumanMadeObject")))
      (is (str/includes? output "The Great Ray Charles"))
      (is (str/includes? output "https://linked.art/ns/v1/linked-art.json")))))

(deftest loss-report-merges-all-three-edges
  (testing "DC -> Linked Art: ingest (DC unmodelled) + projection + export loss in one report"
    (let [{:keys [loss output]} (cv/convert {:from :dc :to :linked-art :source (src :dc)
                                             :opts {:record-id :dc/x}})
          fields (set (:source-fields loss))]
      (is (pos? (get-in loss [:by-edge :import :total])))
      (is (pos? (get-in loss [:by-edge :projection :total])))
      (is (pos? (get-in loss [:by-edge :export :total])))
      (is (contains? fields :dc/language))     ; DC report-at-ingest
      (is (contains? fields :canon/date))      ; not on the Linked Art profile
      ;; the subject is written (`about`), so its DC element is no loss (ADR 0094)
      (is (str/includes? output "Dublin Core Meta Tags"))
      (is (not (contains? (get-in loss [:by-edge :export :by-source-field]) :dc/subject))))))

(deftest convert-report-adds-rendered-text
  (let [r (cv/convert-report {:from :dc :to :turtle :source (src :dc) :opts {:record-id :dc/x}})]
    (is (string? (:report r)))
    (is (str/includes? (:report r) "Loss report"))
    (is (str/includes? (:report r) "import edge"))))

(deftest rejects-unknown-formats
  (is (= #{:intermarc :intermarc-ng :unimarc :dc :marc21 :mods :iiif :ead :eac-cpf :lido :edn :oai} (cv/source-formats)))
  (is (contains? (cv/target-formats) :linked-art))
  (is (thrown? Exception (cv/convert {:from :bogus :to :ntriples :source "x"})))
  (is (thrown? Exception (cv/convert {:from :dc :to :bogus :source "x" :opts {:record-id :r}}))))

;; --- the export status policy (audit S08) -----------------------------------

(defn- dc-wemi [] (:records (cv/to-wemi :dc {:record-id :dc/x} (src :dc))))

(deftest a-rejected-claim-is-never-exported
  (testing "after rejecting the inferred WEMI links (the Work's: the record's own Expression is stated, ADR 0070), no target emits them"
    (let [rejected (:records (curate/curate (dc-wemi) curate/reject-all))
          accepted (:records (curate/curate (dc-wemi) curate/accept-all))]
      (is (not (str/includes? (:output (cv/export-records :ntriples rejected)) "R3_is_realised_in")))
      (is (str/includes? (:output (cv/export-records :ntriples accepted)) "R3_is_realised_in"))
      (testing "the entities themselves (not claims) are still typed"
        (is (str/includes? (:output (cv/export-records :ntriples rejected)) "lrmoo/F3_Manifestation"))))))

(deftest the-prov-record-keeps-the-history
  (testing "a rejected claim is no fact in N-Triples, but PROV-O records it, reified, with its status (ADR 0025)"
    (let [rejected (:records (curate/curate (dc-wemi) curate/reject-all))
          prov     (:output (cv/export-records :prov rejected))]
      (is (cv/keeps-history? :prov))
      (is (not (cv/keeps-history? :ntriples)))
      (is (str/includes? prov "\"rejected\""))
      (is (str/includes? prov "R3_is_realised_in"))
      (is (not (str/includes? (:output (cv/export-records :ntriples rejected)) "R3_is_realised_in"))))))

(deftest a-fact-export-states-no-uncurated-inference
  (testing "by default the :proposed WEMI chain is withheld from a fact export until accepted (post-audit test 11, ADR 0042)"
    (let [uncurated (dc-wemi)
          accepted  (:records (curate/curate (dc-wemi) curate/accept-all))
          plain     (cv/export-records :ntriples uncurated)]
      (is (not (str/includes? (:output plain) "R3_is_realised_in")))
      (is (pos? (:withheld plain)) "and says how many claims it withheld")
      (is (str/includes? (:output (cv/export-records :ntriples accepted)) "R3_is_realised_in"))
      (is (zero? (:withheld (cv/export-records :ntriples accepted))))))
  (testing ":with-proposals? states them too; a dataset keeps them in their graph"
    (is (str/includes? (:output (cv/export-records :ntriples (dc-wemi) {:with-proposals? true})) "R3_is_realised_in"))
    (is (str/includes? (:output (cv/export-records :trig (dc-wemi))) "R3_is_realised_in")))
  (testing "the report says what was withheld and how to get it"
    (let [r (cv/convert-report {:from :dc :to :ntriples :source (src :dc) :opts {:record-id :dc/x}})]
      (is (pos? (get-in r [:loss :withheld-proposals])))
      (is (str/includes? (:report r) "--with-proposals")))))

(deftest an-entity-that-only-a-rejected-claim-made-is-not-exported
  (testing "after reject-all, the inferred Work is neither linked nor typed"
    (let [rejected (:records (curate/curate (dc-wemi) curate/reject-all))
          nt       (:output (cv/export-records :ntriples rejected))]
      (is (not (str/includes? nt "lrmoo/F1_Work")))
      (is (str/includes? nt "lrmoo/F2_Expression"))          ; the record's own Expression stays (ADR 0070)
      (is (str/includes? nt "lrmoo/F3_Manifestation"))))     ; and its Manifestation
  (testing "with :in-force-only? an uncurated Work is not typed"
    (let [nt (:output (cv/export-records :ntriples (dc-wemi) {:in-force-only? true}))]
      (is (not (str/includes? nt "lrmoo/F1_Work")))
      (is (str/includes? nt "lrmoo/F2_Expression")))))

(deftest a-stating-target-reports-the-provenance-it-leaves-out
  (testing "MARC values are anchored in their source; only a history target writes the anchors (ADR 0033)"
    (let [aspect (fn [to] (get-in (cv/convert {:from :marc21 :to to :source (src :marc21)})
                                  [:loss :by-aspect :provenance] 0))]
      (is (pos? (aspect :ntriples)))
      (is (pos? (aspect :mods)))
      (is (zero? (aspect :prov)))
      (is (zero? (aspect :trig))))))

(deftest loss-aspects-name-what-a-conversion-touched
  (let [{:keys [loss]} (cv/convert {:from :intermarc :to :crm-only :source (src :intermarc)})]
    (is (pos? (get-in loss [:by-aspect :class] 0)) "E73 collapse and super-class typing")
    (is (pos? (get-in loss [:by-aspect :relation] 0)) "R3/R4/R7 generalised to P130/P165/P128")
    (is (= (:total loss) (reduce + (vals (:by-aspect loss)))))))

(deftest a-batch-digests-its-source-once
  ;; the digest of the whole document was taken once per record: a batch of n
  ;; records hashed the document n times (review of 2026-12-20)
  (let [src   (slurp "test/fixtures/documentary/marc21/marcxml/loc_classification.xml")
        real  model/sha256-hex
        whole (atom 0)]
    (with-redefs [model/sha256-hex (fn [x n] (when (identical? x src) (swap! whole inc)) (real x n))]
      (let [{:keys [records]} (cv/to-wemi :marc21 {} src)]
        (is (< 100 (count records)))
        (is (= 1 @whole) "the document is digested once")
        (is (apply = (map #(get-in % [:provenance :source :sha256]) records)) "every record names the same document")))))

(deftest a-dataset-s-facts-graph-needs-provenance-as-n-triples-does
  ;; N-Quads and TriG state facts in their facts graph: --require-provenance
  ;; holds them to it, as N-Triples; PROV-O, which states no fact, records an
  ;; unsourced claim as it is (review of 2026-12-20)
  (let [r    (first (:records (cv/to-wemi :marc21 {} (slurp (:marc21 fixtures)))))
        bare {:subject (:id r) :predicate :canon/note :value "no provenance" :status :asserted}
        r'   (update r :assertions conj bare)]
    (doseq [to [:ntriples :nquads :trig]]
      (testing (str to ": refused under :require-provenance?")
        (is (thrown-with-msg? clojure.lang.ExceptionInfo #"no provenance"
                              (cv/export-records to [r'] {:require-provenance? true}))))
      (testing (str to ": warned without it")
        (is (some #(= cv/unsourced-code (:code %)) (:loss (cv/export-records to [r'] {}))))))
    (testing "a dataset's proposals and history graphs state no fact"
      (let [pending (update r :assertions conj (assoc bare :status :proposed))]
        (is (string? (:output (cv/export-records :nquads [pending] {:require-provenance? true}))))))
    (testing "PROV-O records the claim, and is not refused"
      (is (string? (:output (cv/export-records :prov [r'] {:require-provenance? true})))))))
