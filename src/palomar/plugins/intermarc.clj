(ns palomar.plugins.intermarc
  "INTERMARC-SRU importer (WP-4, ADR 0007).

   Parses BnF InterMARCXChange — the MARCXChange XML the BnF SRU API returns —
   into IR records carrying native `:intermarc/*` assertions. A focused parser
   (the structure is regular and known) rather than the generic shape adapter.

   Mapping:
   - one `<mxc:record>` → one Record, id `:bnf/<cb-number>` from its ARK
     (else from its 001, ADR 0182),
     `:kind :intermarc/<type>` (e.g. `:intermarc/bibliographic`);
   - each `<controlfield tag=\"T\">` → `:intermarc/fT` = text;
   - each `<subfield code=\"C\">` of `<datafield tag=\"T\">` →
     `:intermarc/fT_C` = text (repeatable: one assertion per occurrence).

   Tags and subfield codes are numeric, so predicate *names* are prefixed `f`
   (`:intermarc/f145_3`): a keyword name may not start with a digit, and an
   un-prefixed `:intermarc/145_3` would not round-trip through EDN (ADR 0001).
   This subfield granularity is exactly what WEMI derivation reads — `f145_3` is the
   embedded Work-authority link, `f100_3` the author's, `f245_a` the title.

   Like every plugin (ADR 0007) this exposes an `:importer` closure; the core
   never sees `:intermarc/*`. Indicators and the leader are not yet captured
   (a later refinement).

   The MARCXML field/subfield parse lives in `palomar.plugins.marcxml` (shared
   with the MARC21 spoke); this namespace supplies only the INTERMARC policies:
   a record is an `<mxc:record>` (a `record` carrying the `id` ARK, vs the SRU
   `<srw:record>` wrapper that has none), its id is its ARK's or its 001's, and its
   `:kind` comes from the `type` attribute."
  (:require [clojure.java.io :as io]
            [clojure.string]
            [palomar.input :as input]
            [palomar.plugins.marcxml :as marcxml]))

;; ---------------------------------------------------------------------------
;; Public API + plugin
;; ---------------------------------------------------------------------------

(defn copy-function?
  "Whether an INTERMARC function code is a copy's (\"Intervenant sur
   l'exemplaire\", 4010-4990: a former owner, a binder, a donor…), as the
   BnF's function code tables (\"Référentiel : Fonctions\", July 2015) list
   them: such a heading names someone who did something to one copy, not
   an agent of the resource."
  [code]
  (boolean (and code (re-matches #"4\d\d\d" code) (<= 4010 (parse-long code) 4990))))

(defn- locate
  "An INTERMARC datafield locator's own key: `:copy \"copy\"` when its first
   function code (`$4`) is a copy's (`copy-function?`), which the agent
   mappings leave out (ADR 0104)."
  [{:keys [subfields] :as loc}]
  (let [f4 (some (fn [[c v]] (when (= "4" c) (some-> v str clojure.string/trim))) subfields)]
    (cond-> loc (copy-function? f4) (assoc :copy "copy"))))

(defn- policies
  "The MARCXChange family policies for the INTERMARC spoke (shared by
   `ingest`/`stream`): UNIMARC's, under the `ns` \"intermarc\", with the
   copy's mark on a datafield's locator (`locate`)."
  [opts]
  (assoc (marcxml/mxc-policies "intermarc" opts)
         :locate locate
         ;; a record of no 245 is named by its 243
         :record-locate (fn [e] (when-not (some #(= "245" (marcxml/attr % "tag")) (filter map? (:content e))) {:untitled "243"}))))

(defn ingest
  "Parse an InterMARCXChange `xml-string` into a vector of Records carrying native
   `:intermarc/*` assertions. `opts` may carry `:kind` (else derived from each
   record's `type`). The controlled author is recombined from the 100 subfields by
   the `:map/intermarc-agent` combine mapping, not by a pre-pass."
  [xml-string opts]
  (marcxml/parse-records xml-string (policies opts)))

(defn stream
  "Streaming importer (WP-7): a **lazy** record seq from a MARCXChange `readable`
   (a flat `<mxc:collection>` dump; SRU pages are small and use `ingest`). The
   caller manages the reader and consumes lazily — bounded (`docs/eval/scale.md`)."
  [opts readable]
  (marcxml/stream-records readable (policies opts)))

(defn- source->string
  "Accept either a raw string or an ADR 0007 tagged source map."
  [source]
  (cond
    (string? source) source
    (map? source)    (case (:source/kind source)
                       :string (:source/value source)
                       :file   (input/text (io/file (:source/value source)))
                       (throw (ex-info "Unsupported source kind for INTERMARC"
                                       {:kind (:source/kind source)})))
    :else (throw (ex-info "INTERMARC importer expects a string or tagged source"
                          {:source source}))))

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics []})`."
  [opts source]
  {:records (ingest (source->string source) opts)
   :diagnostics []})

(def ^:private field-mappings
  "INTERMARC→canonical mapping for the bibliographic core. INTERMARC reaches the
   WEMI pivot through the *enriched* `derive-wemi` rung (the 145 $3 authority link),
   not the floor projection — but populating `:canon/*` too lets the round-trip
   exporters (DC, MARC21) and the Linked Art creator read off it. The agent is the
   *controlled* 100 main entry, **recombined declaratively** from its subfields —
   `$a` (surname) + `$m` (forename), catalog form \"Surname, Forename\" — by a
   `:mapping/combine` rule, not the transcribed 245 $f responsibility statement
   (which can be compound — multiple names and roles). The other headings
   follow the BnF's INTERMARC (B) sheets (ADR 0104): 101/110/111 a creator,
   700-702 and 710-712 a contributor (X00 author, X01 performer, X02
   collaborator), a person `$a, $m`, a group `$a` and its `$b` units; a
   heading whose function is a copy's (`copy-function?`) is none, nor 703,
   a provenance, nor 72X/73X, the publishers, distributors and producers,
   which stay native. The 100 authority link
   (BnF id / ISNI) is not carried: the floor is string-only (ADR 0003); that
   identity lives on the enriched `derive-wemi` rung."
  [{:mapping/id :map/intermarc-title :mapping/from :intermarc/f245_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:parted :absent}}
   {:mapping/id :map/intermarc-collective-title :mapping/from :intermarc/f243_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:untitled #{"243"}}
    :mapping/doc "The title the cataloguer gives a collection of pieces (243) names a record that has no 245, as the BnF's own UNIMARC 200 $a and Dublin Core of the same records do (ADR 0190)."}
   {:mapping/id :map/intermarc-title-part :mapping/from [:intermarc/f245_a :intermarc/f245_h :intermarc/f245_i] :mapping/to :canon/title
    :mapping/combine [". " ". "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f245_h :intermarc/f245_i}
    :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/where {:parted #{"p"}}
    :mapping/doc "A title that names a part (`$h`, `$i`) is the part's, joined as ISBD gives it (ADR 0151)."}
   {:mapping/id :map/intermarc-agent
    :mapping/from [:intermarc/f100_a :intermarc/f100_m :intermarc/f100_h :intermarc/f100_e] :mapping/combine [", " " " ", "]
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-performer-101
    :mapping/from [:intermarc/f101_a :intermarc/f101_m :intermarc/f101_h :intermarc/f101_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f101_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-corporate-110
    :mapping/from [:intermarc/f110_a :intermarc/f110_b] :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-performer-111
    :mapping/from [:intermarc/f111_a :intermarc/f111_b] :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-author-700
    :mapping/from [:intermarc/f700_a :intermarc/f700_m :intermarc/f700_h :intermarc/f700_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f700_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-performer-701
    :mapping/from [:intermarc/f701_a :intermarc/f701_m :intermarc/f701_h :intermarc/f701_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f701_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-collaborator-702
    :mapping/from [:intermarc/f702_a :intermarc/f702_m :intermarc/f702_h :intermarc/f702_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f702_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-corporate-710
    :mapping/from [:intermarc/f710_a :intermarc/f710_b] :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-performer-711
    :mapping/from [:intermarc/f711_a :intermarc/f711_b] :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-collaborator-712
    :mapping/from [:intermarc/f712_a :intermarc/f712_b] :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-date :mapping/from :intermarc/f260_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"2" "4"}]}
    :mapping/doc "A 260 of a publication (second indicator 1), or of none, the address: its $d is the date of publication (ADR 0167)."}
   {:mapping/id :map/intermarc-distribution-date :mapping/from :intermarc/f260_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"2" "4"}}
    :mapping/qualifier {:value :distribution :as :canon/role}
    :mapping/doc "A 260 of second indicator 2 or 4 is a distribution statement, which the BnF converts to a UNIMARC 214 #2: its $d dates a distribution, no publication (ADR 0190)."}
   {:mapping/id :map/intermarc-production-date-261 :mapping/from :intermarc/f261_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :production :as :canon/role}
    :mapping/doc "261 is the production of a resource not published, which the BnF converts to a UNIMARC 214 #1 (ADR 0190)."}
   {:mapping/id :map/intermarc-date-263 :mapping/from :intermarc/f263_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/doc "263, a further address of a serial, which the BnF converts to a UNIMARC 210 (ADR 0190)."}
   {:mapping/id :map/intermarc-control :mapping/from :intermarc/f001 :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-ark :mapping/from :intermarc/f003 :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-isbn-020 :mapping/from :intermarc/f020_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-issn-022 :mapping/from :intermarc/f022_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-publisher-number-028 :mapping/from :intermarc/f028_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-ean-038 :mapping/from :intermarc/f038_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-url-856 :mapping/from :intermarc/f856_u :mapping/to :canon/digital-object
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-contents-327 :mapping/from :intermarc/f327_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}}
   {:mapping/id :map/intermarc-abstract-330 :mapping/from :intermarc/f330_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}])

(def ^:private note-fields
  "The general notes, which the BnF converts to a UNIMARC note (300, 302 and
   317 to 300, 350 to 304, 352 to 306, 306 to 336, 310 and 326 to their
   own). None describes a copy."
  ["300" "302" "306" "310" "317" "326" "350" "352"])

(def mapping
  "`field-mappings`, and one general note per field of `note-fields`."
  (into field-mappings
        (for [t note-fields]
          {:mapping/id (keyword "map" (str "intermarc-note-" t)) :mapping/from (keyword "intermarc" (str "f" t "_a")) :mapping/to :canon/note
           :mapping/transform [:trim]})))

(def plugin
  "The INTERMARC-SRU importer plugin (ADR 0007). Ships `:mapping` (used to populate
   the canonical floor alongside `derive-wemi`'s enriched WEMI) and the `:importer`."
  {:plugin/spec-version 1
   :id                  :palomar/intermarc
   :input-format        :xml
   :mapping             mapping
   :importer            importer
   :stream-importer     stream                          ; WP-7 lazy record seq from a Reader
   :doc                 "INTERMARC-SRU (InterMARCXChange) importer — fields/subfields as :intermarc/* assertions; bibliographic core mapped to the canonical floor."})
