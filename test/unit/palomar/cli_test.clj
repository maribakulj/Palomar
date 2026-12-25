(ns palomar.cli-test
  "Tests for the CLI core `run` (pure: returns {:exit :out :err}, no print/exit).
   Exercises the happy paths, the format listing, the default record-id, file
   output, and the error exits."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [palomar.cli :as cli]
            [palomar.manifest :as manifest]))

(def ^:private marc21 "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")
(def ^:private dc "test/fixtures/documentary/dublin-core/w3c_dc_example1.xml")
(def ^:private iiif-manifest "test/fixtures/documentary/iiif/manifest_book_simple.json")

(deftest converts-and-reports
  (testing "convert MARC21 -> Linked Art: output to :out, loss report to :err"
    (let [{:keys [exit out err]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "linked-art"])]
      (is (= 0 exit))
      (is (str/includes? out "LinguisticObject"))
      (is (str/includes? out "The Great Ray Charles"))
      (is (str/includes? err "Loss report"))
      (is (str/includes? err "2 records converted")))))

(deftest dublin-core-defaults-its-record-id-from-the-filename
  (testing "DC needs a record-id; without --record-id the CLI derives one and still converts"
    (let [{:keys [exit out]} (cli/run ["convert" dc "--from" "dc" "--to" "turtle"])]
      (is (= 0 exit))
      (is (str/includes? out "@prefix lrmoo:"))
      (is (str/includes? out "Dublin Core Tutorial")))))

(deftest writes-to-a-file-with-out
  (testing "--out writes the document to a file; stdout stays empty"
    (let [path (str (System/getProperty "java.io.tmpdir") "/palomar-cli-" (System/nanoTime) ".jsonld")]
      (try
        (let [{:keys [exit out err]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "jsonld" "--out" path])]
          (is (= 0 exit))
          (is (= "" out))
          (is (str/includes? err (str "wrote " path)))
          (is (str/includes? (slurp path) "@graph")))
        (finally (.delete (java.io.File. path)))))))

(deftest formats-and-help
  (testing "formats lists the supported source and target formats"
    (let [{:keys [exit err]} (cli/run ["formats"])]
      (is (= 0 exit))
      (is (str/includes? err "linked-art"))
      (is (str/includes? err "intermarc"))))
  (testing "--help and no-args print usage with exit 0"
    (is (= 0 (:exit (cli/run ["--help"]))))
    (is (str/includes? (:err (cli/run ["--help"])) "Usage:"))
    (is (str/includes? (:err (cli/run [])) "Usage:"))))

(deftest error-exits
  (testing "a missing input file exits 2"
    (let [{:keys [exit err]} (cli/run ["convert" "nope.xml" "--from" "dc" "--to" "turtle"])]
      (is (= 2 exit))
      (is (str/includes? err "not found"))))
  (testing "an unknown format exits 2 with the supported set"
    (let [{:keys [exit err]} (cli/run ["convert" marc21 "--from" "bogus" "--to" "turtle"])]
      (is (= 2 exit))
      (is (str/includes? err "error:"))))
  (testing "missing --from exits 2 with usage"
    (let [{:keys [exit err]} (cli/run ["convert" marc21 "--to" "turtle"])]
      (is (= 2 exit))
      (is (str/includes? err "needs"))))
  (testing "an unknown command exits 2"
    (is (= 2 (:exit (cli/run ["frobnicate"]))))))

(deftest validate-command
  (testing "a titled source validates with exit 0"
    (let [{:keys [exit err]} (cli/run ["validate" marc21 "--from" "marc21"])]
      (is (= 0 exit))
      (is (str/includes? err "VALID"))
      (is (not (str/includes? err "INVALID")))))
  (testing "a titleless record warns; errors-only passes, errors-and-warnings fails (exit 1)"
    (let [path (str (System/getProperty "java.io.tmpdir") "/palomar-notitle-" (System/nanoTime) ".xml")]
      (try
        (spit path "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:creator>Anon</dc:creator></metadata>")
        (is (= 0 (:exit (cli/run ["validate" path "--from" "dc"]))))
        (let [{:keys [exit err]} (cli/run ["validate" path "--from" "dc" "--policy" "errors-and-warnings"])]
          (is (= 1 exit))
          (is (str/includes? err "INVALID"))
          (is (str/includes? err "missing-title")))
        (finally (.delete (java.io.File. path))))))
  (testing "validate needs --from"
    (is (= 2 (:exit (cli/run ["validate" marc21]))))))

;; --- report / inspect / reconcile (read-only verbs) -------------------------

(def ^:private intermarc
  "test/fixtures/documentary/intermarc/sru/intermarcXchange/bnf-sru-victor-hugo-50.xml")

(def ^:private intermarc-bovary
  "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml")

(deftest report-emits-the-loss-report-only
  (testing "report MARC21 -> DC: the loss report to stdout, no converted document"
    (let [{:keys [exit out]} (cli/run ["report" marc21 "--from" "marc21" "--to" "dc"])]
      (is (= 0 exit))
      (is (str/includes? out "Loss report"))
      (is (str/includes? out "by category"))
      (is (str/includes? out "2 records"))
      (is (not (str/includes? out "<dc:title")))))          ; the document is NOT emitted
  (testing "report needs --to"
    (let [{:keys [exit err]} (cli/run ["report" marc21 "--from" "marc21"])]
      (is (= 2 exit))
      (is (str/includes? err "report needs --to")))))

(deftest report-format-edn-emits-the-raw-machine-readable-map
  (testing "report --format edn: a parseable conversion-report map, no prose"
    (let [{:keys [exit out]} (cli/run ["report" marc21 "--from" "marc21" "--to" "dc" "--format" "edn"])
          m (edn/read-string out)]
      (is (= 0 exit))
      (is (map? m))
      (is (contains? m :by-category))                     ; the structured account, not prose
      (is (contains? m :by-edge))
      (is (= 2 (:records m)))
      (is (not (str/includes? out "Loss report")))))      ; the text rendering is suppressed
  (testing "report --format rejects an unknown format"
    (let [{:keys [exit err]} (cli/run ["report" marc21 "--from" "marc21" "--to" "dc" "--format" "xml"])]
      (is (= 2 exit))
      (is (str/includes? err "must be")))))

(deftest report-format-json-is-valid-and-namespace-preserving
  (testing "report --format json: valid JSON, the same account as edn,"
    (let [{:keys [exit out]} (cli/run ["report" marc21 "--from" "marc21" "--to" "dc" "--format" "json"])
          m (json/read-str out)]                            ; parses back, so it is valid JSON
      (is (= 0 exit))
      (is (map? m))
      (is (= 2 (get m "records")))
      (is (contains? m "by-category"))
      (is (contains? m "by-edge"))
      (is (not (str/includes? out "Loss report")))          ; no prose, like edn
      (testing "namespaces survive on both keys and vector values (no collisions)"
        ;; data.json's default key-fn is `name`, which would drop the namespace;
        ;; the report qualifies them, so :canon/date -> \"canon/date\", not \"date\".
        (is (every? #(re-find #"^[a-z0-9]+/" %) (get m "source-fields")))
        (is (some #(str/starts-with? % "canon/") (get m "source-fields")))
        (is (some #(str/starts-with? % "marc21/") (get m "source-fields")))   ; the MARC fields DC cannot write
        (is (every? #(str/includes? % "/")
                    (keys (get-in m ["by-edge" "import" "by-source-field"]))))))))

;; --- degenerate-input handling (WP-9 hardening) -----------------------------

(def ^:private mods "test/fixtures/documentary/mods/loc_mods_book.xml")

(deftest convert-warns-when-zero-records-parsed
  (testing "wrong --from (MODS fed as marc21) is no MARC21 document: refused, exit 2"
    (let [{:keys [exit out err]} (cli/run ["convert" mods "--from" "marc21" "--to" "dc"])]
      (is (= 2 exit))
      (is (= "" out))
      (is (str/includes? err "not a MARC21 document"))))
  (testing "an empty MARC21 collection yields 0 records: the conversion fails (exit 3, ADR 0122),"
    (testing "not a silent exit-0 success that writes nothing"
      (let [f (doto (java.io.File/createTempFile "palomar-empty-" ".xml") .deleteOnExit)]
        (spit f "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"/>")
        (let [{:keys [exit out err]} (cli/run ["convert" (str f) "--from" "marc21" "--to" "dc"])]
          (is (= 3 exit))                                   ; nothing written: a chain must see it
          (is (= "" out))                                   ; nothing was produced
          (is (str/includes? err "0 records parsed"))
          (is (str/includes? err "--from marc21")))))))     ; actionable: points at the likely cause

(deftest convert-fails-cleanly-on-malformed-input
  (testing "garbage input exits 2 with a parse error, never an unhandled crash"
    (let [f (java.io.File/createTempFile "palomar-malformed-" ".xml")]
      (try
        (spit f "this is not xml {{")
        (let [{:keys [exit out err]} (cli/run ["convert" (str f) "--from" "marc21" "--to" "dc"])]
          (is (= 2 exit))
          (is (= "" out))
          (is (str/includes? err "error")))
        (finally (.delete f))))))

(deftest inspect-shows-the-floor-and-the-minted-entities
  (testing "inspect MARC21: the canonical floor and the WEMI entities per record"
    (let [{:keys [exit out]} (cli/run ["inspect" marc21 "--from" "marc21"])]
      (is (= 0 exit))
      (is (str/includes? out "2 records"))
      (is (str/includes? out ":marc/oDLC-5637241-h2ba4a58a4b"))
      (is (str/includes? out ":canon/title"))
      (is (str/includes? out "The Great Ray Charles"))
      (is (str/includes? out "entities:"))
      (is (str/includes? out "lrmoo/F3_Manifestation"))
      (is (str/includes? out "lrmoo/F2_Expression")))))

(deftest reconcile-groups-agents-by-authority-id
  (testing "reconcile INTERMARC (Victor Hugo 50): agents reconciled by ISNI"
    (let [{:keys [exit out]} (cli/run ["reconcile" intermarc "--from" "intermarc"])]
      (is (= 0 exit))
      (is (str/includes? out "reconciled to"))
      (is (str/includes? out "distinct agent"))
      (is (str/includes? out "isni.org"))))
  (testing "reconcile MARC21: honest 'none' (no authority-identified agents on the floor)"
    (let [{:keys [exit out]} (cli/run ["reconcile" marc21 "--from" "marc21"])]
      (is (= 0 exit))
      (is (str/includes? out "no authority-identified agents")))))

(deftest read-only-verbs-validate-their-inputs
  (testing "a missing file is an exit-2, not a crash"
    (is (= 2 (:exit (cli/run ["inspect" "/no/such/file.xml" "--from" "marc21"]))))
    (is (= 2 (:exit (cli/run ["reconcile" marc21]))))))         ; missing --from

;; --- apply-repairs (curate the inferred :proposed claims, ADR 0005) ----------

(deftest apply-repairs-curates-the-proposed-claims
  (testing "DC --policy accept: the three string-key WEMI proposals (the Work and the names; the record's own Expression is stated, ADR 0070) are accepted"
    (let [{:keys [exit out]} (cli/run ["apply-repairs" dc "--from" "dc" "--policy" "accept"])]
      (is (= 0 exit))
      (is (str/includes? out "3 proposals curated"))
      (is (str/includes? out "3 accepted"))
      (is (str/includes? out "proposed → accepted"))))
  (testing "the default policy is the conservative flag (route to needs-review, none accepted)"
    (let [{:keys [exit out]} (cli/run ["apply-repairs" dc "--from" "dc"])]
      (is (= 0 exit))
      (is (str/includes? out "(flag)"))
      (is (str/includes? out "3 needs-review"))))
  (testing "MARC21 (two records, added entries only — no Work): two WEMI proposals, the
            Expressions' names; their R4 and the publication events are stated,
            nothing to curate (ADR 0042, 0070)"
    (let [{:keys [exit out]} (cli/run ["apply-repairs" marc21 "--from" "marc21" "--policy" "reject"])]
      (is (= 0 exit))
      (is (str/includes? out "2 proposals curated"))
      (is (str/includes? out "2 rejected")))))

(deftest apply-repairs-exports-the-curated-records
  (testing "--to exports the curated records; the curation outcome moves to stderr"
    (let [rej (cli/run ["apply-repairs" dc "--from" "dc" "--policy" "reject" "--to" "ntriples"])
          acc (cli/run ["apply-repairs" dc "--from" "dc" "--policy" "accept" "--to" "ntriples"])]
      (is (= 0 (:exit rej)))
      (is (str/includes? (:err rej) "3 rejected"))
      (is (str/includes? (:out rej) "lrmoo/F3_Manifestation"))
      (is (not (str/includes? (:out rej) "R3_is_realised_in")))     ; a rejected claim is not exported
      (is (str/includes? (:out acc) "R3_is_realised_in"))))
  (testing "an unknown --to exits 2"
    (is (= 2 (:exit (cli/run ["apply-repairs" dc "--from" "dc" "--to" "bogus"]))))))

(deftest apply-repairs-guards-its-inputs
  (testing "an unknown --policy exits 2"
    (let [{:keys [exit err]} (cli/run ["apply-repairs" dc "--from" "dc" "--policy" "bogus"])]
      (is (= 2 exit))
      (is (str/includes? err "unknown --policy"))))
  (testing "a missing --from exits 2"
    (is (= 2 (:exit (cli/run ["apply-repairs" dc]))))))

;; --- conformance (institutional profile check, WP-6) ------------------------

(deftest conformance-checks-against-a-profile
  (testing "MARC21 vs Linked Art: conformant under errors-only (only richness warnings)"
    (let [{:keys [exit err]} (cli/run ["conformance" marc21 "--from" "marc21" "--profile" "linked-art"])]
      (is (= 0 exit))
      (is (str/includes? err "CONFORMANT"))
      (is (not (str/includes? err "NON-CONFORMANT")))
      (is (str/includes? err "Linked Art (Louvre)"))
      (is (str/includes? err "expression-realises-work"))))
  (testing "raising the acceptance threshold makes the warnings non-conformant (exit 1)"
    (let [{:keys [exit err]} (cli/run ["conformance" marc21 "--from" "marc21"
                                       "--profile" "linked-art" "--policy" "errors-and-warnings"])]
      (is (= 1 exit))
      (is (str/includes? err "NON-CONFORMANT")))))

(deftest conformance-fails-a-titleless-record-and-guards-its-inputs
  (testing "a titleless DC record fails the name requirement (exit 1)"
    (let [path (str (System/getProperty "java.io.tmpdir") "/palomar-conf-" (System/nanoTime) ".xml")]
      (try
        (spit path "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:creator>Anon</dc:creator></metadata>")
        (let [{:keys [exit err]} (cli/run ["conformance" path "--from" "dc" "--profile" "linked-art"])]
          (is (= 1 exit))
          (is (str/includes? err "NON-CONFORMANT"))
          (is (str/includes? err "has-name")))
        (finally (.delete (java.io.File. path))))))
  (testing "a missing --profile exits 2 with the available set"
    (let [{:keys [exit err]} (cli/run ["conformance" marc21 "--from" "marc21"])]
      (is (= 2 exit))
      (is (str/includes? err "needs --profile"))))
  (testing "an unknown --profile exits 2"
    (is (= 2 (:exit (cli/run ["conformance" marc21 "--from" "marc21" "--profile" "bogus"]))))))

(deftest conformance-supports-the-intermarc-profile
  (testing "INTERMARC Bovary showcase vs the BnF INTERMARC profile: conformant"
    (let [{:keys [exit err]} (cli/run ["conformance" intermarc-bovary "--from" "intermarc" "--profile" "intermarc"])]
      (is (= 0 exit))
      (is (str/includes? err "CONFORMANT"))
      (is (not (str/includes? err "NON-CONFORMANT")))
      (is (str/includes? err "BnF INTERMARC"))
      (is (str/includes? err "heading-authority-linked")))))

(deftest conformance-supports-the-iiif-profile
  (testing "a real IIIF manifest vs the IIIF Presentation 3.0 profile: fully conformant"
    (let [{:keys [exit err]} (cli/run ["conformance" iiif-manifest "--from" "iiif" "--profile" "iiif"])]
      (is (= 0 exit))
      (is (str/includes? err "CONFORMANT"))
      (is (not (str/includes? err "NON-CONFORMANT")))
      (is (str/includes? err "IIIF Presentation 3.0")))))

;; --- convert --stream (WP-7 bounded-memory streaming) -----------------------

(deftest convert-stream-writes-bounded-output-to-out
  (testing "convert --stream lazily parses and writes the document to --out"
    (let [path (str (System/getProperty "java.io.tmpdir") "/palomar-stream-" (System/nanoTime) ".nt")]
      (try
        (let [{:keys [exit out err]} (cli/run ["convert" marc21 "--from" "marc21"
                                               "--to" "ntriples" "--stream" "--out" path])
              written (slurp path)]
          (is (= 0 exit))
          (is (= "" out))                                   ; document went to the file, not :out
          (is (str/includes? err "streamed"))
          (is (str/includes? err "Loss report"))
          (is (str/includes? written "lrmoo/F3_Manifestation"))
          (is (str/includes? written "The Great Ray Charles")))
        (finally (.delete (java.io.File. path)))))))

(deftest a-streamed-marcxml-is-one-document
  (testing "the stream writes its collection element once, around every record"
    (let [path (str (System/getProperty "java.io.tmpdir") "/palomar-stream-" (System/nanoTime) ".xml")]
      (try
        (let [{:keys [exit]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "marc21" "--stream" "--out" path])
              written (slurp path)]
          (is (= 0 exit))
          (is (= 1 (count (re-seq #"<collection" written))))
          (is (< 1 (count (re-seq #"<record" written))))
          (is (some? (.parse (.newDocumentBuilder (javax.xml.parsers.DocumentBuilderFactory/newInstance))
                             (java.io.File. ^String path)))))
        (finally (.delete (java.io.File. path)))))))

(deftest convert-stream-guards-its-inputs
  (testing "--stream requires --out"
    (let [{:keys [exit err]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--stream"])]
      (is (= 2 exit))
      (is (str/includes? err "requires --out"))))
  (testing "--stream rejects a non-streamable spoke (Dublin Core is not a flat dump)"
    (let [{:keys [exit err]} (cli/run ["convert" dc "--from" "dc" "--to" "ntriples"
                                       "--stream" "--out" "/tmp/palomar-x.nt"])]
      (is (= 2 exit))
      (is (str/includes? err "not supported")))))

(deftest convert-stream-replaces-existing-out-only-on-success
  (testing "an existing --out is replaced by the streamed document"
    (let [out (str (System/getProperty "java.io.tmpdir") "/palomar-replace-" (System/nanoTime) ".nt")]
      (try
        (spit out "PREVIOUS OUTPUT")
        (let [{:keys [exit]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples"
                                       "--stream" "--out" out])]
          (is (= 0 exit))
          (is (str/includes? (slurp out) "lrmoo/F3_Manifestation")))
        (finally (.delete (java.io.File. out))))))
  (testing "when the final move fails, the previous --out is left intact (not deleted first)"
    (let [out (str (System/getProperty "java.io.tmpdir") "/palomar-keep-" (System/nanoTime) ".nt")]
      (try
        (spit out "PREVIOUS OUTPUT")
        (with-redefs-fn {#'palomar.cli/replace-file! (fn [_ _] false)}
          (fn []
            (let [{:keys [exit err]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples"
                                               "--stream" "--out" out])]
              (is (= 2 exit))
              (is (str/includes? err "could not move")))))
        (is (= "PREVIOUS OUTPUT" (slurp out)))
        (finally (.delete (java.io.File. out)))))))

(deftest convert-stream-refuses-to-overwrite-its-input
  (testing "--out naming the input file (even by another path) is refused and the input is untouched"
    (let [dir   (str (System/getProperty "java.io.tmpdir") "/palomar-same-" (System/nanoTime))
          input (str dir "/in.xml")]
      (try
        (.mkdirs (java.io.File. dir))
        (spit input (slurp marc21))
        (let [{:keys [exit err]} (cli/run ["convert" input "--from" "marc21" "--to" "ntriples"
                                           "--stream" "--out" (str dir "/./in.xml")])]
          (is (= 2 exit))
          (is (str/includes? err "is the input file"))
          (is (= (slurp marc21) (slurp input))))
        (finally (.delete (java.io.File. input)) (.delete (java.io.File. dir)))))))

(deftest convert-stream-fails-atomically-leaving-no-partial-out
  (testing "a malformed input mid-stream: exit 2 and NO --out file is left (all-or-nothing, like batch)"
    (let [bad (str (System/getProperty "java.io.tmpdir") "/palomar-bad-" (System/nanoTime) ".xml")
          out (str (System/getProperty "java.io.tmpdir") "/palomar-out-" (System/nanoTime) ".nt")]
      (try
        ;; one good record, then a truncated/unclosed second record -> data.xml throws mid-stream
        (spit bad (str "<marc:collection xmlns:marc=\"http://www.loc.gov/MARC21/slim\">"
                       "<marc:record><marc:controlfield tag=\"001\">1</marc:controlfield>"
                       "<marc:datafield tag=\"245\"><marc:subfield code=\"a\">First</marc:subfield></marc:datafield></marc:record>"
                       "<marc:record><marc:controlfield tag=\"001\">2</marc:controlfield>UNCLOSED"))
        (let [{:keys [exit]} (cli/run ["convert" bad "--from" "marc21" "--to" "ntriples" "--stream" "--out" out])]
          (is (= 2 exit))
          (is (not (.exists (java.io.File. out)))))      ; no partial file left behind
        (finally (.delete (java.io.File. bad)) (.delete (java.io.File. out))))))
  (testing "a bad --out directory fails cleanly (exit 2), not with an uncaught crash"
    (let [{:keys [exit err]} (cli/run ["convert" marc21 "--from" "marc21" "--to" "ntriples"
                                       "--stream" "--out" "/no/such/palomar-dir/out.nt"])]
      (is (= 2 exit))
      (is (str/includes? err "error:")))))

(deftest a-record-id-that-cannot-mint-fragments-is-refused-up-front
  (testing "a '.' or a missing namespace in --record-id gives a clear error, not a mid-run failure"
    (doseq [bad ["x/a.b" "plain" "doc/2024" "doc/two words"]]
      (let [{:keys [exit err]} (cli/run ["convert" dc "--from" "dc" "--to" "ntriples" "--record-id" bad])]
        (is (= 2 exit) bad)
        (is (str/includes? err "--record-id must be ns/name") bad))))
  (testing "a well-formed id converts"
    (is (= 0 (:exit (cli/run ["convert" dc "--from" "dc" "--to" "ntriples" "--record-id" "doc/x"]))))))

(deftest apply-repairs-records-who-decided-in-the-prov-history
  (testing "--by names the curator in the PROV record of the decisions (ADR 0028)"
    (let [{:keys [exit out]} (cli/run ["apply-repairs" dc "--from" "dc" "--policy" "reject" "--to" "prov" "--by" "curator-1"])]
      (is (zero? exit))
      (is (str/includes? out "wasInvalidatedBy"))
      (is (str/includes? out "\"curator-1\"")))))

(deftest convert-states-facts-only-unless-asked
  (testing "a flat RDF target holds no :proposed WEMI link by default; --with-proposals states them (ADR 0042)"
    (let [plain (cli/run ["convert" dc "--from" "dc" "--to" "ntriples"])
          props (cli/run ["convert" dc "--from" "dc" "--to" "ntriples" "--with-proposals"])
          facts (cli/run ["convert" dc "--from" "dc" "--to" "ntriples" "--facts-only"])]
      (is (not (str/includes? (:out plain) "R3_is_realised_in")))
      (is (str/includes? (:err plain) "withheld"))
      (is (str/includes? (:out props) "R3_is_realised_in"))
      (is (= (:out plain) (:out facts)) "--facts-only, once the opt-in, is the default"))))

(deftest an-invalid-record-fails-a-conversion-on-demand
  (testing "convert --fail-on-invalid exits 1 and writes nothing, batch and stream; without it the report says how many"
    (let [f   (java.io.File/createTempFile "palomar-invalid-" ".xml")
          out (java.io.File/createTempFile "palomar-out-" ".nt")]
      (.delete out)
      (spit f "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>BAD</lido:lidoRecID><lido:frobnicate/></lido:lido>")
      (let [{:keys [exit err]} (cli/run ["convert" (str f) "--from" "lido" "--to" "ntriples" "--fail-on-invalid"])]
        (is (= 1 exit))
        (is (clojure.string/includes? err "INVALID")))
      (let [{:keys [exit]} (cli/run ["convert" (str f) "--from" "lido" "--to" "ntriples" "--stream" "--out" (str out) "--fail-on-invalid"])]
        (is (= 1 exit))
        (is (not (.exists out)) "nothing written"))
      (let [{:keys [exit err]} (cli/run ["convert" (str f) "--from" "lido" "--to" "ntriples"])]
        (is (= 0 exit))
        (is (clojure.string/includes? err "1 record not valid")))
      (.delete f))))

(deftest a-streamed-conversion-names-its-document-as-batch-does
  (testing "convert --stream to PROV-O writes the provenance a batch conversion writes, document digest included"
    (let [f    "test/fixtures/documentary/lido/staedel-lido-wrap.xml"
          out1 (java.io.File/createTempFile "palomar-batch-" ".nt")
          out2 (java.io.File/createTempFile "palomar-stream-" ".nt")]
      (.delete out2)
      (is (= 0 (:exit (cli/run ["convert" f "--from" "lido" "--to" "prov" "--out" (str out1)]))))
      (is (= 0 (:exit (cli/run ["convert" f "--from" "lido" "--to" "prov" "--stream" "--out" (str out2)]))))
      (let [lines #(set (remove clojure.string/blank? (clojure.string/split-lines (slurp %))))]
        (is (some #(clojure.string/includes? % "vocab#sha256") (lines out2)))
        (is (= (lines out1) (lines out2))))
      (.delete out1)
      (.delete out2))))

(deftest a-piped-stream-is-read-once
  (testing "convert --stream reads a named pipe once: it converts, and says no record names its document"
    (let [dir  (.toFile (java.nio.file.Files/createTempDirectory "palomar-fifo-" (make-array java.nio.file.attribute.FileAttribute 0)))
          fifo (java.io.File. dir "in.xml")
          out  (java.io.File. dir "out.nt")]
      (when (zero? (.waitFor (.start (ProcessBuilder. ^java.util.List ["mkfifo" (str fifo)]))))
        (let [writer (future (spit fifo (slurp "test/fixtures/documentary/marc21/marcxml/loc_collection.xml")))
              {:keys [exit err]} (cli/run ["convert" (str fifo) "--from" "marc21" "--to" "ntriples" "--stream" "--out" (str out)])]
          @writer
          (is (= 0 exit) err)
          (is (clojure.string/includes? err "no record names its document"))
          (is (pos? (count (slurp out))))))
      (run! #(.delete ^java.io.File %) (reverse (file-seq dir))))))

(deftest a-streamed-conversion-writes-its-manifest
  (testing "convert --stream --manifest writes the run manifest, its output fingerprinted, and the vocabularies the run read"
    (let [f   "test/fixtures/documentary/lido/staedel-lido-wrap.xml"
          out (java.io.File/createTempFile "palomar-stream-" ".nt")
          man (java.io.File/createTempFile "palomar-manifest-" ".edn")]
      (.delete out) (.delete man)
      (let [{:keys [exit err]} (cli/run ["convert" f "--from" "lido" "--to" "ntriples" "--stream" "--out" (str out) "--manifest" (str man)])]
        (is (= 0 exit) err)
        (is (.exists man) "the manifest is written")
        (let [m (clojure.edn/read-string (slurp man))]
          (is (= (:sha256 (manifest/fingerprint (slurp out))) (get-in m [:outputs 0 :sha256])) "the output as written")
          (is (true? (get-in m [:options :stream?])))
          (is (some #(clojure.string/ends-with? (:path %) "attribution-qualifiers.edn") (:vocabularies m)) "the vocabularies, fingerprinted")))
      (.delete out) (.delete man))))

(deftest a-manifest-that-cannot-be-written-leaves-the-output-as-it-was
  (testing "a streamed --manifest into no directory fails before --out is replaced"
    (let [f   "test/fixtures/documentary/lido/staedel-lido-wrap.xml"
          out (java.io.File/createTempFile "palomar-stream-" ".nt")]
      (spit out "before")
      (let [{:keys [exit]} (cli/run ["convert" f "--from" "lido" "--to" "ntriples" "--stream" "--out" (str out)
                                     "--manifest" "/nonexistent-palomar-dir/m.edn"])]
        (is (= 2 exit))
        (is (= "before" (slurp out)) "--out untouched"))
      (.delete out))))

;; --- L1: no path names two of the input, the output and the manifest ------

(defn- bytes-of [f] (when (.exists (java.io.File. ^String f)) (vec (java.nio.file.Files/readAllBytes (.toPath (java.io.File. ^String f))))))

(def ^:private scratch-dirs (atom []))

(defn- scratch-dir []
  (let [d (str (java.nio.file.Files/createTempDirectory "palomar-paths-" (make-array java.nio.file.attribute.FileAttribute 0)))]
    (swap! scratch-dirs conj d)
    d))

(defn- clean-scratch! []
  (doseq [d @scratch-dirs
          f (reverse (sort-by #(count (str %)) (file-seq (java.io.File. ^String d))))]
    (java.nio.file.Files/deleteIfExists (.toPath ^java.io.File f)))
  (reset! scratch-dirs []))

(use-fixtures :each (fn [t] (try (t) (finally (clean-scratch!)))))

(defn- symlink! [link target]
  (java.nio.file.Files/createSymbolicLink (.toPath (java.io.File. ^String link)) (.toPath (java.io.File. ^String target))
                                          (make-array java.nio.file.attribute.FileAttribute 0)))

(deftest no-two-paths-of-a-conversion-name-one-file
  (testing "--out, --manifest and the input name three files, by any path, symbolic links included; a refusal changes no byte (review of 2026-11-09, L1)"
    (doseq [stream? [false true]
            [label paths] [["--manifest is the input"   (fn [d] {:out (str d "/out.nt") :manifest (str d "/in.xml")})]
                           ["--manifest is --out"       (fn [d] {:out (str d "/out.nt") :manifest (str d "/./out.nt")})]
                           ["--out is the input"        (fn [d] {:out (str d "/../" (.getName (java.io.File. ^String d)) "/in.xml") :manifest (str d "/m.edn")})]
                           ["--manifest links to --out" (fn [d] (symlink! (str d "/link.edn") (str d "/out.nt")) {:out (str d "/out.nt") :manifest (str d "/link.edn")})]
                           ["--out links to the input"  (fn [d] (symlink! (str d "/link.nt") (str d "/in.xml")) {:out (str d "/link.nt") :manifest (str d "/m.edn")})]]]
      (let [d (scratch-dir)
            input (str d "/in.xml")]
        (spit input (slurp marc21))
        (spit (str d "/out.nt") "earlier output")
        (let [{:keys [out manifest]} (paths d)
              before (into {} (for [f [input (str d "/out.nt") (str d "/m.edn")]] [f (bytes-of f)]))
              {:keys [exit err]} (cli/run (cond-> ["convert" input "--from" "marc21" "--to" "ntriples" "--out" out "--manifest" manifest]
                                            stream? (conj "--stream")))]
          (testing (str label (when stream? ", streamed"))
            (is (= 2 exit) err)
            (is (str/includes? (str err) "choose another path") err)
            (is (= before (into {} (for [f (keys before)] [f (bytes-of f)]))) "no byte changed")))))))

(deftest distinct-paths-are-converted-and-the-manifest-cites-the-output
  (testing "three distinct files: the conversion runs, and the manifest's output is the file published, byte for byte (L1)"
    (doseq [stream? [false true]]
      (let [d (scratch-dir)
            out (str d "/out.nt") man (str d "/m.edn")
            {:keys [exit err]} (cli/run (cond-> ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--out" out "--manifest" man]
                                          stream? (conj "--stream")))]
        (is (= 0 exit) err)
        (is (= (:sha256 (manifest/fingerprint (java.io.File. out)))
               (get-in (edn/read-string (slurp man)) [:outputs 0 :sha256])))))))

(deftest a-manifest-that-cannot-be-published-is-not-a-success
  (testing "the output published, the manifest not: exit 2, and the report says what was published (L1)"
    (doseq [stream? [false true]]
      ;; a directory where the manifest goes, made once the paths are
      ;; checked (a directory given as --manifest is refused, O1 review):
      ;; the move over it fails
      (let [d (scratch-dir)
            out (str d "/out.nt")
            man (str d "/m.edn")
            ->edn manifest/->edn
            {:keys [exit err]} (with-redefs [manifest/->edn (fn [m] (.mkdirs (java.io.File. (str man "/x"))) (->edn m))]
                                 (cli/run (cond-> ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--out" out "--manifest" man]
                                            stream? (conj "--stream"))))]
        (is (= 2 exit) err)
        (is (str/includes? (str err) "the output was published") err)
        (is (str/includes? (str err) "no manifest describes") err)))))

(deftest an-output-is-written-where-its-path-leads
  (testing "a link is written through, a private file stays private, a pipe is written into (L1 review)"
    (doseq [stream? [false true]]
      (let [d (scratch-dir)
            run #(cli/run (cond-> ["convert" marc21 "--from" "marc21" "--to" "ntriples" "--out" %] stream? (conj "--stream")))]
        (spit (str d "/target.nt") "old")
        (symlink! (str d "/link.nt") (str d "/target.nt"))
        (is (= 0 (:exit (run (str d "/link.nt")))))
        (is (java.nio.file.Files/isSymbolicLink (.toPath (java.io.File. (str d "/link.nt")))) "the link is kept")
        (is (str/includes? (slurp (str d "/target.nt")) "<") "its target has the output")
        (let [f (str d "/private.nt")
              perms (java.nio.file.attribute.PosixFilePermissions/fromString "rw-------")]
          (spit f "old")
          (java.nio.file.Files/setPosixFilePermissions (.toPath (java.io.File. f)) perms)
          (is (= 0 (:exit (run f))))
          (is (= perms (java.nio.file.Files/getPosixFilePermissions (.toPath (java.io.File. f)) (make-array java.nio.file.LinkOption 0)))))
        (let [fifo (str d "/pipe")
              _    (.waitFor (.start (ProcessBuilder. ["mkfifo" fifo])))
              got  (future (slurp fifo))]
          (is (= 0 (:exit (run fifo))))
          (is (str/includes? (deref got 60000 "") "<") "the reader of the pipe has the output")
          (is (not (java.nio.file.Files/isRegularFile (.toPath (java.io.File. fifo)) (make-array java.nio.file.LinkOption 0))) "the pipe is a pipe still"))))))

(deftest the-cli-writes-utf-8-whatever-the-locale
  ;; under a POSIX locale the JVM's stdout encoding
  ;; is ASCII, and a document's every non-ASCII character became `?`
  (let [ascii (fn [^java.io.ByteArrayOutputStream b] (java.io.PrintStream. b true "US-ASCII"))
        out   (java.io.ByteArrayOutputStream.)
        err   (java.io.ByteArrayOutputStream.)
        [o e] [System/out System/err]]
    (try
      (System/setOut (ascii out))
      (System/setErr (ascii err))
      (cli/emit! {:out "Éléonore — «titre»\n" :err "perte — champ\n"})
      (finally (System/setOut o) (System/setErr e)))
    (is (= "Éléonore — «titre»\n" (String. (.toByteArray out) "UTF-8")))
    (is (= "perte — champ\n" (String. (.toByteArray err) "UTF-8")))))
