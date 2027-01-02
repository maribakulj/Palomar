(ns palomar.plugins.mods.export-test
  "Round-trip tests (WP-4): MODS → canonical floor → MODS, the third spoke
   round-trip and the first on a *nested* format. The LoC `Sound and fury` record
   imports, normalises to the floor, and exports back to MODS; the test pins what
   the pivot preserves (the bibliographic core) and what it costs (the subTitle the
   floor never carried + the name/publisher and abstract/note collapses, ADR 0015),
   then proves the trip is id-stable and idempotent."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins :as plug]
            [palomar.plugins.mapping :as mapping]
            [palomar.plugins.mods :as mods]
            [palomar.plugins.mods.export :as mex]
            [palomar.runtime :as runtime]))

(def ^:private fixture (slurp "test/fixtures/documentary/mods/loc_mods_book.xml"))

(defn- compiled []
  (let [reg (plug/register plug/empty-registry mods/plugin)]
    (mapping/compile-mappings (plug/all-mappings reg) (plug/effective-transforms reg))))

(defn- ->canonical
  "Import MODS `xml`, return the normalised floor record whose id matches `id`
   (or the first record when `id` is nil)."
  [xml id]
  (let [recs (mods/ingest xml {})
        rec  (if id (first (filter #(= id (:id %)) recs)) (first recs))]
    (:record (runtime/run-phase rec (compiled) :normalize))))

(defn- floor-literals [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value)
       set))

(deftest reconstructs-the-floor-core-as-mods
  (testing "the pivot rebuilds recordIdentifier + the nested bibliographic core"
    (let [out (mex/->mods-xml (->canonical fixture :mods/r11761548))]
      (is (str/includes? out "xmlns=\"http://www.loc.gov/mods/v3\""))
      (is (str/includes? out "<recordInfo><recordIdentifier>11761548</recordIdentifier></recordInfo>")) ; from :source
      (is (str/includes? out "<titleInfo><title>Sound and fury</title></titleInfo>"))
      (is (str/includes? out "<name type=\"personal\" valueURI=\"http://id.loc.gov/authorities/names/n92101908\"><namePart>Alterman, Eric</namePart><role><roleTerm type=\"text\" authority=\"marcrelator\">creator</roleTerm></role></name>")
          "the creator keeps its role term (ADR 0082) and its authority (ADR 0110)")
      (is (str/includes? out "<originInfo><publisher>Cornell University Press</publisher></originInfo>")) ; role kept
      (is (not (str/includes? out "<name><namePart>Cornell University Press")))
      (is (str/includes? out "<originInfo><dateIssued>c1999</dateIssued></originInfo>"))
      (is (str/includes? out "<identifier>99042030</identifier>"))
      (testing "both notes come back as <note> (the note-type collapsed)"
        (is (= 2 (count (re-seq #"<note>" out))))))))

(deftest the-subtitle-does-not-survive-the-trip
  (testing "subTitle is captured natively but the floor has no home for it — gone on the round-trip"
    (let [out (mex/->mods-xml (->canonical fixture :mods/r11761548))]
      (is (not (str/includes? out "punditocracy")))
      (is (not (str/includes? out "subTitle"))))))

(deftest the-round-trip-is-id-stable-and-idempotent
  (testing "MODS -> floor -> MODS -> floor -> MODS: recordIdentifier stable, output fixes"
    (let [c1   (->canonical fixture :mods/r11761548)
          out1 (mex/->mods-xml c1)
          c2   (->canonical out1 nil)
          out2 (mex/->mods-xml c2)]
      (is (= :mods/r11761548 (:id c2)))                       ; recordIdentifier round-trips the id
      (is (= out1 out2))                                      ; stable after the first pass
      (testing "the surviving floor values are unchanged (sets preserved)"
        (is (= #{"Sound and fury"} (floor-literals c2 :canon/title)))
        (is (= #{"Alterman, Eric" "Cornell University Press"} (floor-literals c2 :canon/agent)))
        (is (= #{"c1999"} (floor-literals c2 :canon/date)) "the coded form is another form of the date (ADR 0128)")
        (is (contains? (floor-literals c2 :canon/identifier) "99042030"))
        (is (= 2 (count (floor-literals c2 :canon/note))))))))

(deftest loss-report-accounts-the-pivot-cost
  (testing "subTitle is a dropped native; neither agent nor note is an export-edge collapse any more"
    (let [canon  (->canonical fixture :mods/r11761548)
          losses (mex/export-losses canon)]
      (is (contains? (set (mex/pivot-dropped-fields canon)) :mods/subtitle))
      (is (some #(and (= :dropped (dx/loss-category %)) (= :mods/subtitle (dx/loss-source-field %))) losses))
      (testing "name/publisher -> :canon/agent, abstract/note -> :canon/note and the dates of each event -> :canon/date (ADR 0120) are the collapses"
        (is (= #{:canon/agent :canon/note :canon/date} mex/collapsed-predicates))
        (testing "but the publisher keeps its role, so the agent collapse is recovered on export"
          (is (not-any? #(and (= :under-specified (dx/loss-category %))
                              (= :canon/agent (dx/loss-source-field %))) losses)))
        (testing "and a note's kind brings its element back, so the note collapse is not reported"
          (is (not-any? #(and (= :under-specified (dx/loss-category %))
                              (= :canon/note (dx/loss-source-field %))) losses)))))))

(deftest an-abstract-comes-back-as-an-abstract
  (testing "MODS abstract and note both import to :canon/note; the abstract's :canon/note-kind restores it"
    (let [src (str "<mods xmlns=\"http://www.loc.gov/mods/v3\">"
                   "<titleInfo><title>T</title></titleInfo>"
                   "<abstract>What the book argues.</abstract><note>Includes index.</note>"
                   "<recordInfo><recordIdentifier>a1</recordIdentifier></recordInfo></mods>")
          out (mex/->mods-xml (->canonical src :mods/ra1))]
      (is (str/includes? out "<abstract>What the book argues.</abstract>"))
      (is (str/includes? out "<note>Includes index.</note>")))))

(deftest rights-come-back-as-an-access-condition
  (testing "a rights statement is a use-and-reproduction accessCondition, and reads back as one (M1)"
    (let [src (str "<mods xmlns=\"http://www.loc.gov/mods/v3\">"
                   "<titleInfo><title>T</title></titleInfo>"
                   "<accessCondition type=\"use and reproduction\">http://creativecommons.org/licenses/by/4.0/</accessCondition>"
                   "<accessCondition type=\"restriction on access\">Reading room only.</accessCondition>"
                   "<recordInfo><recordIdentifier>r1</recordIdentifier></recordInfo></mods>")
          {:keys [diagnostics]} (mods/importer {} src)
          c1  (->canonical src :mods/rr1)
          out (mex/->mods-xml c1)]
      (is (= #{"http://creativecommons.org/licenses/by/4.0/"} (floor-literals c1 :canon/rights)))
      (is (str/includes? out "<accessCondition type=\"use and reproduction\">http://creativecommons.org/licenses/by/4.0/</accessCondition>"))
      (is (= out (mex/->mods-xml (->canonical out nil))) "the trip is idempotent")
      (testing "an access restriction is no rights statement: it is a note of access"
        (is (empty? (dx/losses diagnostics)))
        (is (str/includes? out "<accessCondition type=\"restriction on access\">Reading room only.</accessCondition>"))))))

(deftest rights-given-as-xlink-href-are-read
  (testing "an accessCondition's xlink:href is a rights URI, kept beside its text; an empty one is reported (M1 review)"
    (let [src (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">"
                   "<titleInfo><title>T</title></titleInfo>"
                   "<accessCondition type=\"use and reproduction\" xlink:href=\"http://rightsstatements.org/vocab/InC/1.0/\">In Copyright</accessCondition>"
                   "<accessCondition type=\"use and reproduction\" xlink:href=\"http://creativecommons.org/publicdomain/mark/1.0/\"/>"
                   "<accessCondition>   </accessCondition>"
                   "<recordInfo><recordIdentifier>x1</recordIdentifier></recordInfo></mods>")
          {:keys [diagnostics]} (mods/importer {} src)
          c (->canonical src :mods/rx1)]
      (is (= #{"http://rightsstatements.org/vocab/InC/1.0/" "In Copyright" "http://creativecommons.org/publicdomain/mark/1.0/"}
             (floor-literals c :canon/rights)))
      (is (some #(and (= :mods/accessCondition (dx/loss-source-field %)) (re-find #"neither" (:message %)))
                (dx/losses diagnostics)))))
  (testing "the rights of a digital reproduction keep their scope through MODS"
    (let [src (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>T</title></titleInfo>"
                   "<accessCondition type=\"use and reproduction\" displayLabel=\"digital reproduction\">http://creativecommons.org/licenses/by/4.0/</accessCondition>"
                   "<recordInfo><recordIdentifier>x2</recordIdentifier></recordInfo></mods>")
          c   (->canonical src :mods/rx2)
          out (mex/->mods-xml c)]
      (is (some #(and (= :canon/rights-scope (:predicate %)) (= :digital-surrogate (:value %))) (:assertions c)))
      (is (str/includes? out "displayLabel=\"digital reproduction\">http://creativecommons.org/licenses/by/4.0/<"))
      (is (= out (mex/->mods-xml (->canonical out nil)))))))

(deftest a-canonless-record-renders-nothing
  (testing "a record with no canonical content and no :source renders nil"
    (is (nil? (mex/->mods-xml (model/record {:id :mods/empty :kind :mods/record}))))))
