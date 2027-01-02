(ns palomar.plugins.marc21
  "MARC21 (MARCXML / MARC21slim) importer spoke (WP-4, ADR 0007/0009).

   The institutional headline format. Built on the shared `palomar.plugins.marcxml`
   core (same parse as INTERMARC), so a `<record>` of leader/controlfield/datafield
   becomes native `:marc21/f*` assertions; a declarative MARC21→canonical mapping
   (ADR 0009) then renames the bibliographic subset onto the canonical floor at
   `:normalize`, and the generic projection (ADR 0013) gives it a WEMI view.

   ## Ingest is lossless; loss surfaces downstream

   Unlike the mapping-driven shape adapter (the Dublin Core spoke), this focused
   parser captures **every** field as `:marc21/f*` — nothing is dropped at ingest.
   The mapping renames the modelled subset to `:canon/*`; the rest (subjects 6xx,
   physical description 300, cataloguing source 040, …) stay on the record as
   native assertions and are reported as loss at the projection edge (canonical
   fields with no WEMI home) and the export edge (predicates a target cannot
   express). So MARC21, like INTERMARC, is loss-aware by *retention* — nothing
   silently vanishes — where Dublin Core is loss-aware by *report-at-ingest*.

   ## Mapping to the canonical floor (the modelled subset)

   | MARC21                                  | canonical            |
   |-----------------------------------------|----------------------|
   | `245 $a`                                | `:canon/title`       |
   | `240 $a $k $l …` (in order, ADR 0155)   | `:canon/uniform-title` |
   | `100/110/111 $a`, `700/710/711/720 $a`, `260 $b` (but of an unpublished resource) | `:canon/agent` |
   | `260 $c`, `264 $c` but of a copyright notice (of a production, distribution or manufacture, its event as `:canon/role`; the 260 `$c` of a resource Leader/06 types as unpublished, `:creation`, ADR 0136) | `:canon/date` |
   | `010/015-017/020/022/024/025/028/030/032/035/037 $a` | `:canon/identifier` |
   | `856 $u` but of a related resource, or of a part (`$3`) | `:canon/digital-object` |

   A 700 or 710 with a `$t` names a work: of second indicator 2, one the
   resource contains, whose author is a contributor; of any other, a related
   work, whose author is not read (ADR 0086).
   | `500/504/505/508/511/520 $a`, `310/521/538 $a`, each with its kind | `:canon/note` |

   Every rule trims (MARC subfields can carry significant padding, e.g. the `010`
   LCCN). The richer `100 $3`-style authority WEMI derivation INTERMARC enjoys has no
   MARC21 equivalent here, so MARC21 takes the floor projection (string-key
   identity), not the enriched one.

   ## Scope (V1)

   - One Record per `<record>`; id `:marc/r<001>` from the control number.
   - The canonical→MARC21 exporter is `palomar.plugins.marc21.export`.
   - Leader/008 fixed-field decoding and indicator semantics are out of scope."
  (:require [clojure.data.xml :as xml]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.input :as input]
            [palomar.plugins.marcxml :as marcxml]
            [palomar.plugins.record-id :as record-id]))

;; ---------------------------------------------------------------------------
;; Record identity
;; ---------------------------------------------------------------------------

(def ^:private marc21slim-uri "http://www.loc.gov/MARC21/slim")

(defn- record-id-from-control
  "`:marc/r<001>` from the control number. The `r` prefix guards against a
   digit-leading keyword name (an EDN round-trip hazard, ADR 0001). A control
   number with characters outside `[A-Za-z0-9]` (e.g. a space in
   \"CF 91000008\") is slugged and gets a digest suffix, so two distinct control
   numbers share an id only on a 40-bit digest collision
   (`palomar.plugins.record-id`)."
  [control-number]
  (record-id/from-identifier "marc" "r" control-number))

(defn- record-id
  "`record-id-from-control` of the 001, qualified by the 003 when the record
   has one (`:marc/o<003>-<001>-h…`): a control number is unique only within
   the organisation that issued it, so two records with one 001 and two 003s
   are two records. Nil with no 001: the record is unidentified (ADR 0122)."
  [elem]
  (when-let [cn (marcxml/control-value elem "001")]
    (if-let [org (some-> (marcxml/control-value elem "003") str/trim not-empty)]
      (record-id/from-qualified-identifier "marc" "o" org cn)
      (record-id-from-control cn))))

;; ---------------------------------------------------------------------------
;; MARC21 → canonical mapping (ADR 0009)
;; ---------------------------------------------------------------------------

(def mapping
  "Declarative MARC21→canonical mapping for the modelled bibliographic subset.
   Several MARC fields collapse onto one canonical predicate (the agent fields,
   the identifier flavours). The agents keep their responsibility as a
   `:canon/role` coord: 1XX main entries are `:creator`, 7XX added entries
   `:contributor`, 260 $b `:publisher`, so only a main entry keys the Work.
   264 $b is not read: its second indicator says whether it names a publisher,
   a distributor or a manufacturer, and the flat subfields a mapping reads do
   not carry indicators (only the field fragment's locator does). Relator
   codes ($4/$e) are not read yet."
  [{:mapping/id :map/marc21-title :mapping/from :marc21/f245_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:parted :absent}}
   {:mapping/id :map/marc21-title-part :mapping/from [:marc21/f245_a :marc21/f245_n :marc21/f245_p] :mapping/to :canon/title
    :mapping/combine [" " " "] :mapping/combine-within :field :mapping/combine-repeated #{:marc21/f245_n :marc21/f245_p}
    :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/where {:parted #{"p"}}
    :mapping/doc "A title that names a part (`$n`, `$p`) is the part's: \"Annual report.\" alone names another resource (ADR 0151)."}
   {:mapping/id :map/marc21-uniform-240 :mapping/from [:marc21/f240_a :marc21/f240_d :marc21/f240_f :marc21/f240_g :marc21/f240_h :marc21/f240_k :marc21/f240_l :marc21/f240_m :marc21/f240_n :marc21/f240_o :marc21/f240_p :marc21/f240_r :marc21/f240_s] :mapping/to :canon/uniform-title
    :mapping/combine [" " " " " " " " " " " " " " " " " " " " " " " "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/combine-repeated #{:marc21/f240_d :marc21/f240_f :marc21/f240_g :marc21/f240_h :marc21/f240_k :marc21/f240_l :marc21/f240_m :marc21/f240_n :marc21/f240_o :marc21/f240_p :marc21/f240_r :marc21/f240_s}
    :mapping/transform [:trim]
    :mapping/doc "A uniform title is its whole access point, in the field's order (`$a $k $l`: \"Poems. Selections. English\"); its `$a` alone names the whole work (ADR 0155)."}
   {:mapping/id :map/marc21-author-100 :mapping/from [:marc21/f100_a :marc21/f100_b :marc21/f100_c] :mapping/to :canon/agent
    :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:marc21/f100_c} :mapping/numerals #{:marc21/f100_c}
    :mapping/transform [:trim :named]
    :mapping/doc "A person's heading: its name, numeration and titles (`$a $b $c`), as the source punctuates them; its dates and fuller form are not part of the name (ADR 0147)."
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/marc21-corporate-110 :mapping/from [:marc21/f110_a :marc21/f110_b] :mapping/to :canon/agent
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/marc21-meeting-111 :mapping/from [:marc21/f111_a :marc21/f111_q :marc21/f111_e] :mapping/to :canon/agent
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim :named]
    :mapping/doc "A meeting's name is its entry element, the meeting named after a jurisdiction (`$q`) and its subordinate units (`$e`), in the field's order: \"Paris.\" alone names the city; its number, date and place stay native (ADR 0101, 0164)."
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/marc21-added-700 :mapping/from [:marc21/f700_a :marc21/f700_b :marc21/f700_c] :mapping/to :canon/agent
    :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:marc21/f700_c} :mapping/numerals #{:marc21/f700_c}
    :mapping/transform [:trim :named]
    :mapping/where {:titled [:not #{"t"}]}
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/marc21-analytic-700 :mapping/from [:marc21/f700_a :marc21/f700_b :marc21/f700_c] :mapping/to :canon/agent
    :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:marc21/f700_c} :mapping/numerals #{:marc21/f700_c}
    :mapping/transform [:trim :named]
    :mapping/where {:titled #{"t"} :ind2 #{"2"}}
    :mapping/qualifier {:value :contributor :as :canon/role}
    :mapping/doc "A name/title entry of second indicator 2 (analytical) names a work the resource contains: its name contributed to the resource. Of any other indicator, it names a related work, whose author is none of the resource's (ADR 0086)."}
   {:mapping/id :map/marc21-added-corporate-710 :mapping/from [:marc21/f710_a :marc21/f710_b] :mapping/to :canon/agent
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim :named]
    :mapping/where {:titled [:not #{"t"}]}
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/marc21-analytic-710 :mapping/from [:marc21/f710_a :marc21/f710_b] :mapping/to :canon/agent
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim :named]
    :mapping/where {:titled #{"t"} :ind2 #{"2"}}
    :mapping/qualifier {:value :contributor :as :canon/role}
    :mapping/doc "As 700: an analytical name/title entry's name contributed to the resource (ADR 0086)."}
   {:mapping/id :map/marc21-added-meeting-711 :mapping/from [:marc21/f711_a :marc21/f711_q :marc21/f711_e] :mapping/to :canon/agent
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim :named]
    :mapping/where {:titled [:not #{"t"}]}
    :mapping/qualifier {:value :contributor :as :canon/role}
    :mapping/doc "An added meeting contributed to the resource, as a 710 does; its name is a 111's (ADR 0118, 0164)."}
   {:mapping/id :map/marc21-analytic-711 :mapping/from [:marc21/f711_a :marc21/f711_q :marc21/f711_e] :mapping/to :canon/agent
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim :named]
    :mapping/where {:titled #{"t"} :ind2 #{"2"}}
    :mapping/qualifier {:value :contributor :as :canon/role}
    :mapping/doc "As 710: an analytical meeting name/title entry's name contributed to the resource (ADR 0086, 0118)."}
   {:mapping/id :map/marc21-uncontrolled-720 :mapping/from :marc21/f720_a :mapping/to :canon/agent
    :mapping/transform [:trim :named]
    :mapping/where {:titled [:not #{"t"}]}
    :mapping/qualifier {:value :contributor :as :canon/role}
    :mapping/doc "An uncontrolled name added entry contributed to the resource, as a 700 does; it states no kind of agent its first indicator does not (a person, 1, or other, 2): of a blank one, no mention (ADR 0106, 0159)."}
   {:mapping/id :map/marc21-publisher-260 :mapping/from :marc21/f260_b :mapping/to :canon/agent
    :mapping/transform [:trim]
    :mapping/where {:unpublished :absent}
    :mapping/qualifier {:value :publisher :as :canon/role}
    :mapping/doc "The imprint's $b is the publisher, unless the record types the resource as unpublished: it then names who produced it, as a 264 of second indicator 0 (ADR 0136)."}
   {:mapping/id :map/marc21-publisher-264 :mapping/from :marc21/f264_b :mapping/to :canon/agent
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"1"}}
    :mapping/qualifier {:value :publisher :as :canon/role}
    :mapping/doc "264 with second indicator 1 is a publication statement: its $b is the publisher."}
   {:mapping/id :map/marc21-date-260 :mapping/from :marc21/f260_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:unpublished :absent}
    :mapping/doc "The imprint's $c is the date of publication of a resource MARC 21 does not type as unpublished."}
   {:mapping/id :map/marc21-creation-date-260 :mapping/from :marc21/f260_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:unpublished #{"unpublished"}}
    :mapping/qualifier {:value :creation :as :canon/role}
    :mapping/doc "Of a resource MARC 21 types as unpublished (Leader/06 d, f, p, t), the 260 $c is the date of its creation: no publication (ADR 0136)."}
   {:mapping/id :map/marc21-date-264 :mapping/from :marc21/f264_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"1"}}
    :mapping/doc "264 of second indicator 1 is a publication statement: its $c is the date of publication. Of 4, a copyright notice, it is no date of the resource (ADR 0086); of 0, 2 and 3, the date of another event (ADR 0120)."}
   {:mapping/id :map/marc21-unspecified-date-264 :mapping/from :marc21/f264_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"0" "1" "2" "3" "4"}]}
    :mapping/qualifier {:value :unspecified :as :canon/role}
    :mapping/doc "264 of a blank, absent or invalid second indicator states no event: its $c is a date of no stated event, no publication (ADR 0128)."}
   {:mapping/id :map/marc21-production-date-264 :mapping/from :marc21/f264_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"0"}}
    :mapping/qualifier {:value :production :as :canon/role}
    :mapping/doc "264 of second indicator 0 is a production statement: its $c dates the production of an unpublished resource, no publication (ADR 0120)."}
   {:mapping/id :map/marc21-distribution-date-264 :mapping/from :marc21/f264_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"2"}}
    :mapping/qualifier {:value :distribution :as :canon/role}
    :mapping/doc "264 of second indicator 2 is a distribution statement: its $c dates a distribution (ADR 0120)."}
   {:mapping/id :map/marc21-manufacture-date-264 :mapping/from :marc21/f264_c :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"3"}}
    :mapping/qualifier {:value :manufacture :as :canon/role}
    :mapping/doc "264 of second indicator 3 is a manufacture statement: its $c dates a manufacture (ADR 0120)."}
   {:mapping/id :map/marc21-lccn-010 :mapping/from :marc21/f010_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/marc21-isbn-020 :mapping/from :marc21/f020_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/marc21-issn-022 :mapping/from :marc21/f022_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/marc21-standard-024 :mapping/from :marc21/f024_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/marc21-sysnum-035 :mapping/from :marc21/f035_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/marc21-national-bibliography-015 :mapping/from :marc21/f015_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "015 $a, the national bibliography number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-national-agency-016 :mapping/from :marc21/f016_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "016 $a, the national bibliographic agency's control number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-deposit-017 :mapping/from :marc21/f017_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "017 $a, the copyright or legal deposit number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-acquisition-025 :mapping/from :marc21/f025_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "025 $a, the overseas acquisition number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-publisher-number-028 :mapping/from :marc21/f028_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "028 $a, the publisher's or distributor's number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-coden-030 :mapping/from :marc21/f030_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "030 $a, the CODEN designation (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-postal-032 :mapping/from :marc21/f032_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "032 $a, the postal registration number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-stock-037 :mapping/from :marc21/f037_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "037 $a, the stock number (ADR 0105); its source is no identifier."}
   {:mapping/id :map/marc21-url-856 :mapping/from :marc21/f856_u :mapping/to :canon/digital-object
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"2"}] :materials :absent}
    :mapping/doc "856 of second indicator 2 links a related resource (a table of contents, a publisher's description), not the resource or a version of it (ADR 0086); one with a $3 links the part of the resource it specifies, not the whole (ADR 0121)."}
   {:mapping/id :map/marc21-note-500 :mapping/from :marc21/f500_a :mapping/to :canon/note
    :mapping/transform [:trim]}
   {:mapping/id :map/marc21-contents-505 :mapping/from :marc21/f505_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}}
   {:mapping/id :map/marc21-bibliography-504 :mapping/from :marc21/f504_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :bibliography :as :canon/note-kind}
    :mapping/doc "504 $a, the bibliography note; its $b, a count of references, is not read."}
   {:mapping/id :map/marc21-thesis-502
    :mapping/from [:marc21/f502_a :marc21/f502_b :marc21/f502_c :marc21/f502_d :marc21/f502_g :marc21/f502_o] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" " "--" ", " ". " ". "] :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :thesis :as :canon/note-kind}
    :mapping/doc "502, the dissertation note: its text, or its degree, institution, year, other information and identifier, as the format's display of them (`Ph. D.--University of Louisville, 1997`)."}
   {:mapping/id :map/marc21-production-credits-508 :mapping/from :marc21/f508_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :production-credits :as :canon/note-kind}
    :mapping/doc "508 $a, the creation and production credits."}
   {:mapping/id :map/marc21-frequency-310 :mapping/from :marc21/f310_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :frequency :as :canon/note-kind}
    :mapping/doc "310 $a, the current frequency of a serial; its date $b is not read."}
   {:mapping/id :map/marc21-audience-521 :mapping/from :marc21/f521_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :audience :as :canon/note-kind}
    :mapping/doc "521 $a, the target audience; its source $b is not read."}
   {:mapping/id :map/marc21-access-506 :mapping/from :marc21/f506_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :access :as :canon/note-kind}}
   {:mapping/id :map/marc21-system-requirements-538 :mapping/from :marc21/f538_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :system-requirements :as :canon/note-kind}
    :mapping/doc "538 $a, the system details."}
   {:mapping/id :map/marc21-credits-511 :mapping/from :marc21/f511_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :credits :as :canon/note-kind}}
   {:mapping/id :map/marc21-summary-520 :mapping/from :marc21/f520_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}
   ;; 540 Terms Governing Use and Reproduction: the terms ($a) or their URI
   ;; ($u); with `$3 digital reproduction` (materials specified) they are the
   ;; digital surrogate's, not the work's
   {:mapping/id :map/marc21-rights-540 :mapping/from :marc21/f540_a :mapping/to :canon/rights
    :mapping/transform [:trim] :mapping/where {:materials [:not #{"digital reproduction"}]}}
   {:mapping/id :map/marc21-rights-uri-540 :mapping/from :marc21/f540_u :mapping/to :canon/rights
    :mapping/transform [:trim] :mapping/where {:materials [:not #{"digital reproduction"}]}}
   {:mapping/id :map/marc21-rights-540-digital :mapping/from :marc21/f540_a :mapping/to :canon/rights
    :mapping/transform [:trim] :mapping/where {:materials #{"digital reproduction"}}
    :mapping/qualifier {:value :digital-surrogate :as :canon/rights-scope}}
   {:mapping/id :map/marc21-rights-uri-540-digital :mapping/from :marc21/f540_u :mapping/to :canon/rights
    :mapping/transform [:trim] :mapping/where {:materials #{"digital reproduction"}}
    :mapping/qualifier {:value :digital-surrogate :as :canon/rights-scope}}])

;; ---------------------------------------------------------------------------
;; Importer (ADR 0007)
;; ---------------------------------------------------------------------------

(defn- source->string
  "Accept either a raw string or an ADR 0007 tagged source map."
  [source]
  (cond
    (string? source) source
    (map? source)    (case (:source/kind source)
                       :string (:source/value source)
                       :file   (input/text (io/file (:source/value source)))
                       (throw (ex-info "Unsupported source kind for MARC21"
                                       {:kind (:source/kind source)})))
    :else (throw (ex-info "MARC21 importer expects a string or tagged source"
                          {:source source}))))

(def unpublished-types
  "MARC 21 Leader/06 types of an unpublished resource: manuscript music
   (`d`), manuscript cartographic material (`f`), mixed materials (`p`, an
   archival collection) and manuscript language material (`t`). Of such a
   resource, the 260 records its production, and its `$c` the date of its
   creation, not of a publication (ADR 0136)."
  #{"d" "f" "p" "t"})

(defn- subs-at [s i] (when (< i (count s)) (subs s i (inc i))))

(def ^:private other-formats
  "MARC 21 Leader/06 types of a record of another MARC 21 format than the
   bibliographic one, by format: its fields have that format's meaning (an
   authority 100 is the heading it establishes, no creator). A MARCXML
   collection may hold any of them (ADR 0172)."
  {"z" :marc21/authority "w" :marc21/classification "q" :marc21/community
   "u" :marc21/holdings "v" :marc21/holdings "x" :marc21/holdings "y" :marc21/holdings})

(defn- kind-of
  "The kind of record element `e`: the format its Leader/06 states, else
   bibliographic."
  [e]
  (get other-formats (some-> (marcxml/leader-of e) (subs-at 6)) :marc21/bibliographic))

(defn- policies
  "The MARCXML family policies for the MARC21 spoke (shared by `ingest`/`stream`)."
  [opts]
  {:ns        "marc21"
   ;; MARC21slim's `record`, or an un-namespaced one — not an SRU envelope's
   ;; `zs:record`, which wraps the real record in `recordData`
   :record?   (fn [e] (and (= "record" (marcxml/local-name e))
                           (contains? #{"" marc21slim-uri} (xml/qname-uri (:tag e)))))
   :record-id record-id
   :no-id     "no 001 control number"
   ;; a document with no record is a MARC21 one only when its root is a
   ;; collection, or an SRU or OAI-PMH envelope that found nothing
   :container? (fn [e] (contains? #{"collection" "searchRetrieveResponse" "OAI-PMH"} (marcxml/local-name e)))
   :label     "MARC21"
   :kind      (fn [e] (or (:kind opts) (kind-of e)))
   :source    (fn [e] (marcxml/control-value e "001"))
   ;; a resource MARC 21 types as unpublished: its imprint dates its
   ;; creation (ADR 0136)
   :record-locate (fn [e] (when (unpublished-types (some-> (marcxml/leader-of e) (subs-at 6))) {:unpublished "unpublished"}))})

(defn ingest
  "Parse a MARC21slim `xml-string` (a `<collection>` of `<record>`s, or a bare
   `<record>`) into a vector of Records carrying native `:marc21/*` assertions.
   `opts` may carry `:kind` (default: the format Leader/06 states, `kind-of`)."
  [xml-string opts]
  (marcxml/parse-records xml-string (policies opts)))

(defn stream
  "Streaming importer (WP-7): a **lazy** record seq from a MARCXML `readable`
   (a flat `<collection>` dump). The caller manages the reader (`with-open`) and
   consumes lazily — bounded memory (`docs/eval/scale.md`)."
  [opts readable]
  (marcxml/stream-records readable (policies opts)))

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics []})`.
   Ingest is lossless (every field retained as `:marc21/*`); loss is reported by
   the downstream projection/export, not here."
  [opts source]
  {:records     (ingest (source->string source) opts)
   :diagnostics []})

(def plugin
  "The MARC21 (MARCXML) importer plugin (ADR 0007). Exposes `:mapping` as data
   (compiled to `:normalize` rules) and the `:importer` closure."
  {:plugin/spec-version 1
   :id                  :palomar/marc21
   :input-format        :xml
   :mapping             mapping
   :importer            importer
   :stream-importer     stream                          ; WP-7 lazy record seq from a Reader
   :doc                 "MARC21 (MARCXML) importer — fields/subfields as :marc21/* assertions; bibliographic subset mapped to the canonical floor."})
