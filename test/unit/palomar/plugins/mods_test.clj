(ns palomar.plugins.mods-test
  "Unit tests for the MODS spoke (WP-4) on the three real LoC fixtures (book,
   book-chapter, journal-article): nested extraction of the bibliographic core
   onto the canonical floor, host-relationship exclusion, nonSort/name assembly,
   the report-at-ingest loss, and the WEMI projection."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.plugins :as plug]
            [palomar.plugins.dc :as dc]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.project :as project]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.mapping :as mapping]
            [palomar.plugins.marc21 :as marc21]
            [palomar.plugins.mods :as mods]
            [palomar.plugins.mods.export :as mods-export]
            [palomar.runtime :as runtime]))

(defn- fixture [name] (slurp (str "test/fixtures/documentary/mods/" name ".xml")))

(defn- ingest+normalize [name]
  (let [reg      (plug/register plug/empty-registry mods/plugin)
        compiled (mapping/compile-mappings (plug/all-mappings reg)
                                           (plug/effective-transforms reg))
        {:keys [records diagnostics]} (mods/importer {} (fixture name))]
    {:record  (first records)
     :canon   (:record (runtime/run-phase (first records) compiled :normalize))
     :ingest  diagnostics}))

(defn- literals [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value)
       set))

(deftest book-maps-the-nested-core-onto-the-floor
  (testing "titleInfo/name/originInfo/identifier of the book reach canonical"
    (let [{:keys [record canon]} (ingest+normalize "loc_mods_book")]
      (is (= :mods/r11761548 (:id record)))                       ; from recordInfo/recordIdentifier
      (is (= #{"Sound and fury"} (literals canon :canon/title)))
      (is (= #{"Alterman, Eric" "Cornell University Press"}        ; name + publisher
             (literals canon :canon/agent)))
      ;; two dateIssued: a transcription and its machine form, one date (ADR 0128)
      (is (= #{"c1999"} (literals canon :canon/date)))
      (is (contains? (literals canon :canon/identifier) "99042030"))   ; lccn
      (is (= 2 (count (literals canon :canon/note)))))))               ; two notes

(deftest unmodelled-top-level-elements-are-reported-not-dropped
  (testing "typeOfResource/language/… become :import :dropped loss; subject and genre are read (ADR 0075)"
    (let [{:keys [ingest]} (ingest+normalize "loc_mods_book")
          ls (dx/losses ingest)]
      (is (every? #(= :loss/dropped (:code %)) ls))
      (is (every? #(= :import (get-in % [:detail :loss/edge])) ls))
      ;; an originInfo's place, issuance and a date's machine form beside
      ;; its transcription are reported too (ADR 0139)
      (is (= #{:mods/typeOfResource :mods/language
               :mods/physicalDescription :mods/classification
               :mods/originInfo-place :mods/originInfo-issuance :mods/originInfo-dateIssued}
             (set (map #(get-in % [:detail :loss/source-field]) ls)))))))

(deftest the-host-relateditem-is-not-read-as-the-records-own-title
  (testing "a chapter keeps its own title/creator; the host book is excluded"
    (let [{:keys [record canon]} (ingest+normalize "loc_mods_book_chapter")]
      (is (= :mods/rAmin1994a (:id record)))                      ; from <identifier> (no recordInfo)
      (is (= #{"Models, Fantasies and Phantoms of Transition"} (literals canon :canon/title)))
      (is (= #{"Amin, Ash"} (literals canon :canon/agent)))        ; family, then given (ADR 0149)
      (testing "the host (relatedItem) title and editor do NOT leak in"
        (is (not (contains? (literals canon :canon/title) "Post-Fordism")))
        (is (not (str/includes? (str/join " " (literals canon :canon/agent)) "Blackwell")))))))

(deftest nonsort-is-restored-on-the-title
  (testing "the journal title keeps its leading article"
    (let [{:keys [canon]} (ingest+normalize "loc_mods_journal")]
      (is (= #{"The Urban Question as a Scale Question"} (literals canon :canon/title)))
      (is (= #{"Brenner, Neil"} (literals canon :canon/agent))))))

(deftest mods-reaches-the-wemi-pivot-and-rdf
  (testing "the floor projects to a full WEMI chain and serialises"
    (let [{:keys [canon]} (ingest+normalize "loc_mods_book")
          wemi (project/project canon)
          nt   (export/->ntriples wemi)]
      (is (= 1 (count (view/manifestations wemi))))
      (is (= 1 (count (view/expressions wemi))))
      (is (= 1 (count (view/works wemi))))
      (is (str/includes? nt "lrmoo/F1_Work"))
      (is (str/includes? nt "Sound and fury")))))

(deftest the-plugin-conforms-and-composes-with-the-other-spokes
  (testing "MODS is a well-formed plugin; its mapping ids don't collide with DC/MARC21"
    (is (= :palomar/mods (:id mods/plugin)))
    (is (= 30 (count (:mapping mods/plugin))))              ; +uniform-title, +contents, +performers, +accessCondition (2), +name-relator (ADR 0109), +name-authority, +name-identifier (ADR 0110), +dateOther of three events (ADR 0120), +notes of access and of holdings
    (let [reg (reduce plug/register plug/empty-registry [mods/plugin dc/plugin marc21/plugin])]
      (is (some? (mapping/compile-mappings (plug/all-mappings reg)
                                           (plug/effective-transforms reg)))))))

;; ---------------------------------------------------------------------------
;; Uniform-title bridging (titleInfo type="uniform" -> :canon/uniform-title)
;; ---------------------------------------------------------------------------

(defn- normalize-xml
  "Ingest a raw MODS XML string (record id `rid`) and run :normalize to the floor."
  ([xml] (normalize-xml xml :mods/x))
  ([xml rid]
   (let [reg      (plug/register plug/empty-registry mods/plugin)
         compiled (mapping/compile-mappings (plug/all-mappings reg)
                                            (plug/effective-transforms reg))
         {:keys [records]} (mods/importer {:record-id rid} xml)]
     (:record (runtime/run-phase (first records) compiled :normalize)))))

(defn- mods-doc [transcribed]
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\">"
       "<titleInfo><title>" transcribed "</title></titleInfo>"
       "<titleInfo type=\"uniform\"><title>Fables</title></titleInfo>"
       "<name><namePart>La Fontaine, Jean de</namePart></name>"
       "</mods>"))

(deftest uniform-titleinfo-splits-from-the-transcribed-title
  (testing "<titleInfo type=\"uniform\"> maps to :canon/uniform-title, not conflated with :canon/title"
    (let [canon (normalize-xml (mods-doc "Fables choisies"))]
      (is (= #{"Fables choisies"} (literals canon :canon/title)))       ; transcribed only
      (is (= #{"Fables"} (literals canon :canon/uniform-title))))))     ; the uniform title kept apart

(deftest uniform-title-bridges-mods-variants-to-one-work
  (testing "two MODS editions, different transcribed titles, same uniform title -> one Work"
    (let [a (project/project (normalize-xml (mods-doc "Fables choisies") :mods/a))
          b (project/project (normalize-xml (mods-doc "Les plus belles fables") :mods/b))]
      (is (= (:id (first (view/works a))) (:id (first (view/works b))))))))

(deftest uniform-title-survives-the-mods-round-trip
  (testing "export emits :canon/uniform-title as <titleInfo type=\"uniform\">, and it re-imports as uniform (not conflated)"
    (let [xml (mods-export/->mods-xml (normalize-xml (mods-doc "Fables choisies")))]
      (is (str/includes? xml "<titleInfo type=\"uniform\"><title>Fables</title>"))
      (is (str/includes? xml "<titleInfo><title>Fables choisies</title>"))
      (testing "a real round-trip: re-importing the exported XML keeps the split"
        (let [re (normalize-xml xml)]
          (is (= #{"Fables choisies"} (literals re :canon/title)))      ; transcribed stays transcribed
          (is (= #{"Fables"} (literals re :canon/uniform-title))))))))   ; uniform stays uniform, not a 2nd title

(deftest a-typed-titleinfo-is-no-title-proper
  (testing "D5: an alternative, abbreviated or translated title (MODS
            titleInfo @type, MARC 246, 210, 242) is not the title proper:
            only the untyped titleInfo maps to :canon/title; the others are
            kept as native :mods/variant-title, which the floor does not lift"
    (let [xml   (str "<mods xmlns=\"http://www.loc.gov/mods/v3\">"
                     "<titleInfo><nonSort>The</nonSort><title>Annual report</title></titleInfo>"
                     "<titleInfo type=\"alternative\"><title>Report of the year</title></titleInfo>"
                     "<titleInfo type=\"abbreviated\"><title>Annu. rep.</title></titleInfo>"
                     "<titleInfo type=\"translated\" lang=\"fre\"><title>Rapport annuel</title></titleInfo>"
                     "</mods>")
          {:keys [records]} (mods/importer {:record-id :mods/x} xml)
          canon (normalize-xml xml)]
      (is (= #{"The Annual report"} (literals canon :canon/title)))
      (is (= #{"Report of the year" "Annu. rep." "Rapport annuel"}
             (literals (first records) :mods/variant-title))))))

(deftest a-nonsort-article-is-joined-as-it-is-written
  (doseq [[ns t want] [["L'" "art" "L'art"] ["L’" "art" "L’art"] ["The " "art" "The art"] ["The" "art" "The art"] ["al-" "Kitab" "al-Kitab"] ["[" "Sans titre]" "[Sans titre]"]]
          :let [r (first (:records (convert/to-wemi :mods {} (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><nonSort>" ns "</nonSort><title>" t "</title></titleInfo>"
                                                                  "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))))]]
    (is (= [want] (distinct (keep #(when (and (= :canon/title (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))) (pr-str ns t))))
