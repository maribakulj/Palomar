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
            [clojure.string :as str]
            [palomar.input :as input]
            [palomar.plugins.coded-terms :as coded-terms]
            [palomar.plugins.content :as content]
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

(defn of-copy?
  "Whether the heading `tag` of first function code `code` names someone who did
   something to a copy, and no agent of the resource: its function is a copy's
   (`copy-function?`), or it is a 703 or a 713 of none. A 703 or a 713 of another
   function (a participant, `0920`; the author of a commentary, `0120`) is a
   contributor, as the BnF's own Dublin Core of the record has it (ADR 0270, 0291)."
  [tag code]
  (or (copy-function? code) (and (contains? #{"703" "713"} tag) (str/blank? code))))

(defn- imprint-form
  "How the 260 at locator `loc` gives its elements: `{:transcribed \"r\"}` when `$r` has
   its own words, and `$e` and `$f` the place and the publisher as the catalogue has
   them, no `$a` or `$c` giving any; `{:misplaced \"d\"}` when its `$d` has no number and
   its `$e` is a year, each in the other's place: neither is read (ADR 0277)."
  [{:keys [subfields]}]
  (let [of (fn [c] (some (fn [[k v]] (when (= c k) (str v))) subfields))]
    (cond
      (and (of "d") (of "e") (not (re-find #"\d" (of "d"))) (re-matches #"\W*\d{4}\W*" (of "e"))) {:misplaced "d"}
      (and (of "r") (not (of "a")) (not (of "c")))                                            {:transcribed "r"})))

(defn- locate
  "An INTERMARC datafield locator's own keys: `:copy \"copy\"` when it names
   someone of a copy (`of-copy?`), which the agent mappings leave out (ADR
   0104); how a 260 gives its elements (`imprint-form`); and `:author \"author\"` when it
   is a body that drew a map whose record has no main entry (`:unheaded`): the BnF
   converts the 710 `$4 0150` of one to a UNIMARC 710 and 711, those of the main
   responsibility."
  [{:keys [tag subfields] :as loc}]
  (let [f4s (for [[c v] subfields :when (and (= "4" c) v)] (str/trim (str v)))
        f4  (first f4s)]
    (cond-> loc
      (of-copy? tag f4) (assoc :copy "copy")
      (and (:unheaded loc) (= "710" tag) (some #{"0150"} f4s)) (assoc :author "author")
      (= "260" tag)     (merge (imprint-form loc)))))

(defn- facts-of
  "What the record element `e` says of the nature of its resource, as the native
   facts `palomar.plugins.content` reads: its leader, its 009, its content types
   and its numbers of an edition."
  [e]
  (let [text (fn [x] (apply str (filter string? (:content x))))]
    {:assertions
     (cons {:predicate :intermarc/leader :value (str (marcxml/leader-of e))}
           (for [f (:content e) :when (map? f) :let [tag (marcxml/attr f "tag")]
                 [p v] (case tag
                         "009"                     [[:intermarc/f009 (text f)]]
                         ("051" "020" "028" "038") (for [s (:content f) :when (and (map? s) (= "a" (marcxml/attr s "code")))]
                                                     [(keyword "intermarc" (str "f" tag "_a")) (text s)])
                         nil)]
             {:predicate p :value v}))}))

(defn- unpublished?
  "Whether the record element `e` says that its resource was made and not
   published: a manuscript (`content/manuscript?`), a made thing
   (`content/object?`)."
  [e]
  (let [r (facts-of e)] (or (content/manuscript? r) (content/object? r))))

(def ^:private survey-words
  "Subfield of a map's 044 -> the letter before a year -> what was done that year, in the
   words of the BnF's UNIMARC 315 of the same records: `$a`, its survey, and `$b`, its
   drawing, whose `a` is a draft."
  {"a" {"a" "Lever topographique" "c" "Photographie aérienne verticale" "d" "Lever photogrammétrique ou stéréographique"}
   "b" {"a" "Minute" "b" "Dessin cartographique"}})

(defn survey-text
  "The years `v` of subfield `code` of a 044 (`a1958`, `a1958 ; d1959`) in words, or nil
   when the letter of one is of no known meaning."
  [code v]
  (let [ps (for [p (str/split (str v) #"\s*;\s*") :let [[_ l y] (re-matches #"([a-z])(\d{4})" (str/trim p)) w (get-in survey-words [code l])]]
             (when w (str w " : " y)))]
    (when (and (seq ps) (every? some? ps)) (str/join " ; " ps))))

(defn- review-term
  "The age or the opinion of a review, its code at the end of `v`, after a label or
   not, in words (`coded-terms/term`), or nil when the code is not known."
  [v]
  (let [[_ label code] (re-matches #"(.* )?(\S+)" (str v))]
    (some->> (coded-terms/term "833" code) (str label))))

(defn- moving-images?
  "Whether the record element `e` codes moving images: a 009 that begins with `h`."
  [e]
  (boolean (some #(and (= :intermarc/f009 (:predicate %)) (str/starts-with? (:value %) "h")) (:assertions (facts-of e)))))

(defn- policies
  "The MARCXChange family policies for the INTERMARC spoke (shared by
   `ingest`/`stream`): UNIMARC's, under the `ns` \"intermarc\", with the
   copy's mark on a datafield's locator (`locate`), and every field of a
   resource that was not published marked `:unpublished` (`unpublished?`)."
  [opts]
  (assoc (marcxml/mxc-policies "intermarc" opts)
         :locate locate
         ;; a record of no 245 is named by its 243, and one of neither by its key title
         :record-locate (fn [e] (let [tags (into #{} (comp (filter map?) (map #(marcxml/attr % "tag"))) (:content e))]
                                  (merge (cond (tags "245") nil (tags "243") {:untitled "243"} (tags "222") {:untitled "222"})
                                         (when-not (some tags ["100" "110"]) {:unheaded "unheaded"})
                                         (when (moving-images? e) {:moving "moving"})
                                         (when (unpublished? e) {:unpublished "unpublished"}))))))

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

(def ^:private event-marks
  "The marks before the country code, place, body and date of an event, as
   the BnF writes them in UNIMARC: \"(fr) Paris, BnF, 20050608\"; the codes
   and dates are the source's own."
  [[" (" ")"] " " ", " ", "])

(def ^:private qualified-body
  "How a body's name is joined (`body-name`): its units after full stops, and
   what tells it from another of the same name (its place, its years, the number,
   date and place of a meeting) in one pair of parentheses after what it follows."
  (into [". " ". "] (repeat 5 [" (" ")" " ; "])))

(defn- body-name
  "The subfields of field `tag` that name a body: its entry element, its units and
   what qualifies them, `$c` a place, `$q` years or a kind, `$i $d $l` the number, the date and the
   place of a meeting."
  [tag]
  (mapv #(keyword "intermarc" (str "f" tag "_" %)) ["a" "b" "c" "q" "i" "d" "l"]))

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
   collaborator), as 720-727 and 730-737, its publishers, distributors,
   producers and manufacturers, are (ADR 0242), a person `$a, $m`, a group
   `$a` and its `$b` units; a heading whose function is a copy's
   (`copy-function?`) is none, nor is a 703 or a 713 of no function
   (`of-copy?`), a contributor. The 100 authority link
   (BnF id / ISNI) is not carried: the floor is string-only (ADR 0003); that
   identity lives on the enriched `derive-wemi` rung."
  [{:mapping/id :map/intermarc-title :mapping/from :intermarc/f245_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:parted :absent}}
   {:mapping/id :map/intermarc-collective-title :mapping/from :intermarc/f243_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:untitled #{"243"}}
    :mapping/doc "The title the cataloguer gives a collection of pieces (243) names a record that has no 245, as the BnF's own UNIMARC 200 $a and Dublin Core of the same records do (ADR 0190)."}
   {:mapping/id :map/intermarc-key-title :mapping/from :intermarc/f222_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:untitled #{"222"}}
    :mapping/doc "The key title of a serial (222) names a record that has neither 245 nor 243, as in the BnF's own Dublin Core of the same records (ADR 0242)."}
   {:mapping/id :map/intermarc-title-part :mapping/from [:intermarc/f245_a :intermarc/f245_h :intermarc/f245_i] :mapping/to :canon/title
    :mapping/combine [". " ". "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f245_h :intermarc/f245_i}
    :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/where {:parted #{"p"}}
    :mapping/doc "A title that names a part (`$h`, `$i`) is the part's, joined as ISBD gives it (ADR 0151)."}
   {:mapping/id :map/intermarc-uniform-144 :mapping/from [:intermarc/f144_a :intermarc/f144_b :intermarc/f144_k :intermarc/f144_l :intermarc/f144_n :intermarc/f144_p :intermarc/f144_q] :mapping/to :canon/uniform-title
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-order :source
    :mapping/combine-repeated #{:intermarc/f144_b :intermarc/f144_k :intermarc/f144_l :intermarc/f144_n :intermarc/f144_p :intermarc/f144_q}
    :mapping/transform [:trim]
    :mapping/doc "144, the uniform title of a musical work, which the BnF converts to a UNIMARC 500, element by element; its $u, a number to sort by, and its $w, codes, are no part of it (ADR 0234)."}
   {:mapping/id :map/intermarc-uniform-141 :mapping/from [:intermarc/f141_a :intermarc/f141_h :intermarc/f141_i :intermarc/f141_j :intermarc/f141_l :intermarc/f141_m :intermarc/f141_q] :mapping/to :canon/uniform-title
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-order :source
    :mapping/combine-repeated #{:intermarc/f141_h :intermarc/f141_i :intermarc/f141_j :intermarc/f141_l :intermarc/f141_m :intermarc/f141_q}
    :mapping/transform [:trim]
    :mapping/doc "141, the uniform title of an anonymous classic or a sacred text, which the BnF converts to a UNIMARC 500, element by element; its $n, which the BnF does not convert, is no part of it (ADR 0285)."}
   {:mapping/id :map/intermarc-uniform-741 :mapping/from [:intermarc/f741_a :intermarc/f741_h :intermarc/f741_i :intermarc/f741_j :intermarc/f741_l :intermarc/f741_m :intermarc/f741_q] :mapping/to :canon/uniform-title
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-order :source
    :mapping/combine-repeated #{:intermarc/f741_h :intermarc/f741_i :intermarc/f741_j :intermarc/f741_l :intermarc/f741_m :intermarc/f741_q}
    :mapping/transform [:trim]
    :mapping/doc "741, another text of the kind a 141 names that the resource holds, a UNIMARC 500 too (ADR 0285)."}
   {:mapping/id :map/intermarc-uniform-145 :mapping/from [:intermarc/f145_a :intermarc/f145_d :intermarc/f145_e :intermarc/f145_f :intermarc/f145_h :intermarc/f145_i :intermarc/f145_l :intermarc/f145_m :intermarc/f145_q] :mapping/to :canon/uniform-title
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-order :source
    :mapping/combine-repeated #{:intermarc/f145_d :intermarc/f145_e :intermarc/f145_f :intermarc/f145_h :intermarc/f145_i :intermarc/f145_l :intermarc/f145_m :intermarc/f145_q}
    :mapping/transform [:trim]
    :mapping/doc "145, the uniform title of a work that is no music, which the BnF converts to a UNIMARC 500, element by element; its $u, a number to sort by, and its $w, codes, are no part of it (ADR 0234)."}
   {:mapping/id :map/intermarc-agent
    :mapping/from [:intermarc/f100_a :intermarc/f100_m :intermarc/f100_h :intermarc/f100_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f100_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-performer-101
    :mapping/from [:intermarc/f101_a :intermarc/f101_m :intermarc/f101_h :intermarc/f101_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f101_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-corporate-110
    :mapping/from (body-name "110") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-performer-111
    :mapping/from (body-name "111") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-author-700
    :mapping/from [:intermarc/f700_a :intermarc/f700_m :intermarc/f700_h :intermarc/f700_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f700_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-performer-701
    :mapping/from [:intermarc/f701_a :intermarc/f701_m :intermarc/f701_h :intermarc/f701_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f701_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-collaborator-702
    :mapping/from [:intermarc/f702_a :intermarc/f702_m :intermarc/f702_h :intermarc/f702_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f702_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-corporate-710
    :mapping/from (body-name "710") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}] :author [:not #{"author"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-main-body-710
    :mapping/from (body-name "710") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:author #{"author"}}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/intermarc-performer-711
    :mapping/from (body-name "711") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-collaborator-712
    :mapping/from (body-name "712") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-participant-703
    :mapping/from [:intermarc/f703_a :intermarc/f703_m :intermarc/f703_h :intermarc/f703_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f703_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-participant-713
    :mapping/from (body-name "713") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-publisher-720
    :mapping/from [:intermarc/f720_a :intermarc/f720_m :intermarc/f720_h :intermarc/f720_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f720_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-distributor-721
    :mapping/from [:intermarc/f721_a :intermarc/f721_m :intermarc/f721_h :intermarc/f721_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f721_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-sound-producer-722
    :mapping/from [:intermarc/f722_a :intermarc/f722_m :intermarc/f722_h :intermarc/f722_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f722_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-producer-725
    :mapping/from [:intermarc/f725_a :intermarc/f725_m :intermarc/f725_h :intermarc/f725_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f725_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-audiovisual-producer-726
    :mapping/from [:intermarc/f726_a :intermarc/f726_m :intermarc/f726_h :intermarc/f726_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f726_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-manufacturer-727
    :mapping/from [:intermarc/f727_a :intermarc/f727_m :intermarc/f727_h :intermarc/f727_e] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:intermarc/f727_e}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-publisher-730
    :mapping/from (body-name "730") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-distributor-731
    :mapping/from (body-name "731") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-sound-producer-732
    :mapping/from (body-name "732") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-producer-735
    :mapping/from (body-name "735") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-audiovisual-producer-736
    :mapping/from (body-name "736") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-manufacturer-737
    :mapping/from (body-name "737") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/intermarc-date :mapping/from :intermarc/f260_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"2" "4"}] :unpublished :absent :misplaced :absent}
    :mapping/doc "A 260 of a publication (second indicator 1), or of none, the address: its $d is the date of publication (ADR 0167)."}
   {:mapping/id :map/intermarc-production-date-260 :mapping/from :intermarc/f260_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"2" "4"}] :unpublished #{"unpublished"} :misplaced :absent}
    :mapping/qualifier {:value :production :as :canon/role}
    :mapping/doc "The 260 $d of a manuscript or of a made thing dates its production: it was not published (ADR 0136, 0190)."}
   {:mapping/id :map/intermarc-distribution-date :mapping/from :intermarc/f260_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"2" "4"} :misplaced :absent}
    :mapping/qualifier {:value :distribution :as :canon/role}
    :mapping/doc "A 260 of second indicator 2 or 4 is a distribution statement, which the BnF converts to a UNIMARC 214 #2: its $d dates a distribution, no publication (ADR 0190)."}
   {:mapping/id :map/intermarc-production-date-261 :mapping/from :intermarc/f261_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :production :as :canon/role}
    :mapping/doc "261 is the production of a resource not published, which the BnF converts to a UNIMARC 214 #1 (ADR 0190)."}
   {:mapping/id :map/intermarc-manufacture-date-270 :mapping/from :intermarc/f270_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :manufacture :as :canon/role}
    :mapping/doc "270 is the printing of the resource, which the BnF converts to a UNIMARC 214 #3."}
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
   {:mapping/id :map/intermarc-plate-number-023 :mapping/from :intermarc/f023_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "023 $a, a plate number or another number of printed music, which the BnF converts to a UNIMARC 071 of first indicator 2 or 3 (ADR 0231)."}
   {:mapping/id :map/intermarc-ismn-024 :mapping/from :intermarc/f024_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-matrix-number-027 :mapping/from :intermarc/f027_m :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "027 $m, a matrix number, which the BnF converts to a UNIMARC 071 of first indicator 1 (ADR 0231)."}
   {:mapping/id :map/intermarc-isrc-030 :mapping/from :intermarc/f030_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "030, the International Standard Recording Code of the recording, which the BnF converts to a UNIMARC 016."}
   {:mapping/id :map/intermarc-ean-038 :mapping/from :intermarc/f038_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-url-856 :mapping/from :intermarc/f856_u :mapping/to :canon/digital-object
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-contents-327 :mapping/from :intermarc/f327_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}}
   {:mapping/id :map/intermarc-contents-331
    :mapping/from [:intermarc/f331_n :intermarc/f331_a :intermarc/f331_e :intermarc/f331_f :intermarc/f331_j :intermarc/f331_g :intermarc/f331_l] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" ; " ". " " : " " / " " / " " ; " [" (" ")"]] :mapping/combine-within :field
    :mapping/combine-repeated {:intermarc/f331_n ", " :intermarc/f331_a " ; " :intermarc/f331_e " : " :intermarc/f331_f " ; " :intermarc/f331_j " ; " :intermarc/f331_g " ; " :intermarc/f331_l " ; "}
    :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}
    :mapping/doc "331, one piece of the contents (a track), its number, title, other title information, author, performers, others responsible for it and duration: the BnF converts it to a UNIMARC 464, `$v N° 1 $t Sarah (11 min 49 s) $g Sylvère Johnson, Composer`, without the performers (ADR 0233, 0277)."}
   {:mapping/id :map/intermarc-credits-313
    :mapping/from [:intermarc/f313_k :intermarc/f313_a] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" ; " " "] :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f313_a ", "} :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :credits :as :canon/note-kind}
    :mapping/doc "313, the performers, its words in $k (\"Avec\"), which the BnF converts to a UNIMARC 323."}
   {:mapping/id :map/intermarc-recording-314 :mapping/label "Enregistrement : "
    :mapping/from [:intermarc/f314_p :intermarc/f314_a :intermarc/f314_c :intermarc/f314_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine event-marks :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f314_d " - "} :mapping/combine-order :source
    :mapping/where {:ind1 #{"2"}}
    :mapping/transform [:trim]
    :mapping/doc "314 of first indicator 2, the place and dates of the recording, which the BnF converts to a UNIMARC 305 opened by the same words. Of 3 the BnF writes \"Tournage\", a filming, of still images and of a print of 1714 too: it is read of moving images (`filming-314`), and of another indicator, of which the BnF writes nothing, no field is (ADR 0233)."}
   {:mapping/id :map/intermarc-performance-315 :mapping/label "Première représentation : "
    :mapping/from [:intermarc/f315_p :intermarc/f315_a :intermarc/f315_c :intermarc/f315_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine event-marks :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f315_d " - "} :mapping/combine-order :source
    :mapping/where {:ind1 #{"1"}}
    :mapping/transform [:trim]
    :mapping/doc "315 of first indicator 1, the place and date of the first performance of the work (the opera's, the ballet's), which is not the one a record describes (265): worded as the first broadcast of a 316 is (ADR 0255)."}
   {:mapping/id :map/intermarc-filming-314 :mapping/label "Tournage : "
    :mapping/from [:intermarc/f314_p :intermarc/f314_a :intermarc/f314_c :intermarc/f314_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine event-marks :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f314_d " - "} :mapping/combine-order :source
    :mapping/where {:ind1 #{"3"} :moving #{"moving"}}
    :mapping/transform [:trim]
    :mapping/doc "314 of first indicator 3 in a record of moving images, the place and dates of the filming, which the BnF converts to a UNIMARC 305 opened by the same word (ADR 0277)."}
   {:mapping/id :map/intermarc-filming-315 :mapping/label "Tournage : "
    :mapping/from [:intermarc/f315_p :intermarc/f315_a :intermarc/f315_c :intermarc/f315_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine event-marks :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f315_d " - "} :mapping/combine-order :source
    :mapping/where {:ind1 #{"3"} :moving #{"moving"}}
    :mapping/transform [:trim]
    :mapping/doc "315 of first indicator 3 in a record of moving images: the same."}
   {:mapping/id :map/intermarc-first-broadcast-316 :mapping/label "Première diffusion : "
    :mapping/from [:intermarc/f316_p :intermarc/f316_a :intermarc/f316_c :intermarc/f316_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine event-marks :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f316_d " - "} :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "316, the country and date of the first broadcast, which the BnF converts to a UNIMARC 300 opened by the same words."}
   {:mapping/id :map/intermarc-references-309
    :mapping/from [:intermarc/f309_a :intermarc/f309_v] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [". " ", "] :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "309, a reference that describes the resource and the place in it, which the BnF converts to a UNIMARC 321 $a and $c."}
   {:mapping/id :map/intermarc-indexed-in-321
    :mapping/from [:intermarc/f321_t :intermarc/f321_x :intermarc/f321_u :intermarc/f321_v] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine ", " :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "321, an index or directory that covers the serial, its ISSN and its addresses, a UNIMARC 321 too."}
   {:mapping/id :map/intermarc-source-325 :mapping/label "Source : "
    :mapping/from [:intermarc/f325_a :intermarc/f325_m :intermarc/f325_n :intermarc/f325_u] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "325, the document a reproduction was made from and where it is held, which the BnF converts to a UNIMARC 305 opened by the same word."}
   {:mapping/id :map/intermarc-described-from-340
    :mapping/from [:intermarc/f340_a :intermarc/f340_u :intermarc/f340_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" " [" (" ")"]] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "340, the issue the description was made from, its address and the date it was seen, which the BnF converts to a UNIMARC 303."}
   {:mapping/id :map/intermarc-system-requirements-337
    :mapping/from [:intermarc/f337_k :intermarc/f337_a] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [". " " : "] :mapping/combine-within :field :mapping/combine-repeated {:intermarc/f337_k ". " :intermarc/f337_a " ; "} :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :system-requirements :as :canon/note-kind}
    :mapping/doc "337, the configurations the resource needs, each `$k` followed by its requirements, which the BnF joins the same way in a UNIMARC 337."}
   {:mapping/id :map/intermarc-frequency-326 :mapping/from [:intermarc/f326_a :intermarc/f326_d] :mapping/to :canon/note
    :mapping/combine ", " :mapping/combine-within :field
    :mapping/transform [:trim]
    :mapping/qualifier {:value :frequency :as :canon/note-kind}}
   {:mapping/id :map/intermarc-abstract-830 :mapping/from :intermarc/f830_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}
    :mapping/doc "830 $a, a summary taken from elsewhere, which the BnF converts to a UNIMARC 330."}
   {:mapping/id :map/intermarc-abstract-330 :mapping/from :intermarc/f330_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}
   {:mapping/id :map/intermarc-holding-393 :mapping/from :intermarc/f393_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :holding :as :canon/note-kind}
    :mapping/doc "393 $a, what the BnF holds of the resource, in words; its $c, a code of no published list, is not read."}
   {:mapping/id :map/intermarc-holding-385
    :mapping/from [:intermarc/f385_v :intermarc/f385_k :intermarc/f385_t :intermarc/f385_u] :mapping/to :canon/note
    :mapping/combine [", " " " " " ". "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :holding :as :canon/note-kind}
    :mapping/doc "385, the volume or the set the BnF keeps the resource in, opened by its own words (`Ouvrage ou suite conservé sous la cote :`), its title, its call number and its record's address."}
   {:mapping/id :map/intermarc-published-in-385
    :mapping/from [:intermarc/f385_a :intermarc/f385_k :intermarc/f385_d :intermarc/f385_r :intermarc/f385_n] :mapping/to :canon/note
    :mapping/combine [" : " ". " ". - " ", " ". "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/where {:ind2 [:not #{"1"}]}
    :mapping/transform [:trim]
    :mapping/doc "385 of a publication, `$a`, the one the resource appeared in, opened by its own words (`Dessin publié dans`), its date, the place in it and its address, which the BnF converts to a UNIMARC 305."}
   {:mapping/id :map/intermarc-extracted-from-385 :mapping/label "Extrait de : "
    :mapping/from [:intermarc/f385_a :intermarc/f385_d :intermarc/f385_r :intermarc/f385_n] :mapping/to :canon/note
    :mapping/combine [". - " ", " ". "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/where {:ind2 #{"1"}}
    :mapping/transform [:trim]
    :mapping/doc "385 of second indicator 1, the publication the resource was taken from, in the words of the BnF's UNIMARC 305."}
   {:mapping/id :map/intermarc-thesis-328
    :mapping/from [:intermarc/f328_k :intermarc/f328_a :intermarc/f328_b :intermarc/f328_c :intermarc/f328_f :intermarc/f328_d :intermarc/f328_u] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" " " : " " : " " : " ", " " ; n° "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :thesis :as :canon/note-kind}
    :mapping/doc "328, the thesis the resource is, or was made from in the words of `$k`: its degree, discipline, places, year and number, which the BnF converts to a UNIMARC 328 (ADR 0277)."}
   {:mapping/id :map/intermarc-original-324
    :mapping/from [:intermarc/f324_k :intermarc/f324_a :intermarc/f324_b :intermarc/f324_c :intermarc/f324_g :intermarc/f324_d] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" " " " " : " " : " ", "] :mapping/combine-within :field
    :mapping/combine-repeated {:intermarc/f324_b {:intermarc/f324_b " ; " :intermarc/f324_c " ; "} :intermarc/f324_c " ; "} :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "324, the original of a reproduction, in words, or its imprint after the words of `$k`, which the BnF converts to a UNIMARC 324 (ADR 0277)."}
   {:mapping/id :map/intermarc-award-317 :mapping/from :intermarc/f317_p :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/doc "317 $p, a prize the resource had, which the BnF converts to a UNIMARC 334."}
   {:mapping/id :map/intermarc-found-at-317 :mapping/label "Provenance : "
    :mapping/from [:intermarc/f317_d] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "317 $d, the hoard, the excavation or the place a coin or another object comes from."}
   {:mapping/id :map/intermarc-last-received-341 :mapping/label "Dernier numéro reçu au titre du dépôt légal : "
    :mapping/from [:intermarc/f341_a :intermarc/f341_u :intermarc/f341_d] :mapping/to :canon/note
    :mapping/combine [" " [" (" ")"]] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "341, the last issue received, its address and the date it was seen, in the words of the BnF's UNIMARC 306."}
   {:mapping/id :map/intermarc-audience-369 :mapping/from :intermarc/f369_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :audience :as :canon/note-kind}
    :mapping/doc "369 $a, the readers the resource is for."}
   {:mapping/id :map/intermarc-abstract-832 :mapping/from :intermarc/f832_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}
    :mapping/doc "832 $a, a summary, which the BnF converts to a UNIMARC 330 as it does an 830."}
   {:mapping/id :map/intermarc-transcribed-address-260 :mapping/label "Adresse transcrite : "
    :mapping/from [:intermarc/f260_r] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "260 $r, the address of an old resource in its own words, the other subfields giving its elements as the catalogue has them (ADR 0277)."}
   {:mapping/id :map/intermarc-transcribed-printer-270 :mapping/label "Mention d'impression transcrite : "
    :mapping/from [:intermarc/f270_r] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "270 $r, what an old resource says of its printing, in its own words."}
   {:mapping/id :map/intermarc-surveys-044
    :mapping/from [:intermarc/f044_a] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim :surveys]
    :mapping/doc "044 $a of a map, the years it was surveyed, each after the letter that says how, which the BnF converts to a UNIMARC 315 in words (`Lever topographique : 1968`, ADR 0279)."}
   {:mapping/id :map/intermarc-drawings-044
    :mapping/from [:intermarc/f044_b] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim :drawings]
    :mapping/doc "044 $b of a map, the years it was drawn, each after its own letter: `a` is a draft there (`Minute : 1978`)."}
   {:mapping/id :map/intermarc-obverse-legend-545 :mapping/label "Légende du droit : "
    :mapping/from [:intermarc/f545_a] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:ind2 #{"1"}}
    :mapping/transform [:trim]
    :mapping/doc "545 of second indicator 1, the obverse of a coin, of 2, its reverse: $a what is written there, $l what is shown (ADR 0279)."}
   {:mapping/id :map/intermarc-biography-890 :mapping/label "Biographie : "
    :mapping/from [:intermarc/f890_n :intermarc/f890_a] :mapping/to :canon/note
    :mapping/combine " : " :mapping/combine-within :field :mapping/combine-anchor :any
    :mapping/transform [:trim]
    :mapping/doc "The life of a contributor ($n), as a publisher gives it."}
   {:mapping/id :map/intermarc-obverse-545 :mapping/label "Droit : "
    :mapping/from [:intermarc/f545_l] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:ind2 #{"1"}}
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-reverse-legend-545 :mapping/label "Légende du revers : "
    :mapping/from [:intermarc/f545_a] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:ind2 #{"2"}}
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-reverse-545 :mapping/label "Revers : "
    :mapping/from [:intermarc/f545_l] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/where {:ind2 #{"2"}}
    :mapping/transform [:trim]}
   {:mapping/id :map/intermarc-coin-reference-545
    :mapping/from [:intermarc/f545_t :intermarc/f545_v] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine ". " :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "545 $t, the work that describes the coin, and $v, its number there."}
   {:mapping/id :map/intermarc-coin-issue-545 :mapping/from :intermarc/f545_e :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/doc "545 $e, the issue or the type of the coin (`émission 1`)."}
   {:mapping/id :map/intermarc-weight-280 :mapping/label "Poids : "
    :mapping/from [:intermarc/f280_p] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "280 $p, the weight of a coin or another object (ADR 0279)."}
   {:mapping/id :map/intermarc-die-axis-280 :mapping/label "Axe des coins : "
    :mapping/from [:intermarc/f280_x] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "280 $x, the axis of the dies of a coin, in hours."}
   {:mapping/id :map/intermarc-denomination-259 :mapping/label "Dénomination : "
    :mapping/from [:intermarc/f259_a :intermarc/f259_e] :mapping/to :canon/note
    :mapping/combine [", "] :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "259 $a, the denomination of a coin, and $e, the standard it was struck to."}
   {:mapping/id :map/intermarc-duration-282 :mapping/label "Durée : "
    :mapping/from [:intermarc/f282_l] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "282 $l, how long a resource with no carrier lasts."}
   {:mapping/id :map/intermarc-contents-829
    :mapping/from [:intermarc/f829_a :intermarc/f829_l :intermarc/f829_t :intermarc/f829_f] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine " " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}
    :mapping/doc "829, the contents as the record of another library gives them, each part with its own marks."}
   {:mapping/id :map/intermarc-technique-285 :mapping/label "Technique et support : "
    :mapping/from [:intermarc/f285_f :intermarc/f285_j :intermarc/f285_g :intermarc/f285_k] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" : " " ; " " ; "] :mapping/combine-within :field
    :mapping/combine-repeated {:intermarc/f285_f ", " :intermarc/f285_j ", " :intermarc/f285_g ", " :intermarc/f285_k ", "}
    :mapping/transform [:trim] :mapping/combine-part :technique
    :mapping/doc "285, what kind of image it is, its technique and what it is made on, in the source's own words, or the term of its code, those of one field together (ADR 0279)."}
   {:mapping/id :map/intermarc-material-286 :mapping/label "Matière et technique : "
    :mapping/from [:intermarc/f286_f :intermarc/f286_g :intermarc/f286_j :intermarc/f286_h] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" : " " ; " " ; "] :mapping/combine-within :field
    :mapping/combine-repeated {:intermarc/f286_f ", " :intermarc/f286_g ", " :intermarc/f286_j ", " :intermarc/f286_h ", "}
    :mapping/transform [:trim] :mapping/combine-part :technique
    :mapping/doc "286, what an object, or the part of it `$f` names (its binding), is made of and how: together, as the matter of a binding is not the object's."}
   {:mapping/id :map/intermarc-durations-245 :mapping/label "Durées : "
    :mapping/from [:intermarc/f245_t :intermarc/f245_a :intermarc/f245_b :intermarc/f245_e] :mapping/to :canon/note
    :mapping/combine [[" (" ")"] " ; " " ; " " : "] :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "245 $t, how long each of the titles of a recording lasts, beside them: the BnF puts it after each title of its UNIMARC 200, where it is no part of the title."}
   {:mapping/id :map/intermarc-watermark-308 :mapping/label "Filigranes : "
    :mapping/from [:intermarc/f308_a :intermarc/f308_b] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine ", " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "308, the watermark of the paper and its place, in the words of the BnF's UNIMARC 307."}
   {:mapping/id :map/intermarc-place-245 :mapping/label "Numéro ou place dans l'ensemble : "
    :mapping/from [:intermarc/f245_v] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "245 $v, the place of a print in the book or the set it is from (`T. II, p. 67`), which is no part of its title."}
   {:mapping/id :map/intermarc-countermark-545 :mapping/label "Contremarque : "
    :mapping/from [:intermarc/f545_c] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "545 $c, what was struck on a coin after it was made."}
   {:mapping/id :map/intermarc-audience-833 :mapping/from :intermarc/f833_m :mapping/to :canon/note
    :mapping/transform [:trim :review-term]
    :mapping/qualifier {:value :audience :as :canon/note-kind}
    :mapping/doc "833 $m, the age of the readers a review gives, by its code, which the BnF converts to a UNIMARC 333."}
   {:mapping/id :map/intermarc-review-833 :mapping/from :intermarc/f833_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}
    :mapping/doc "833 $a, the text of a review, which the BnF converts to a UNIMARC 329."}
   {:mapping/id :map/intermarc-opinion-833 :mapping/label "Avis critique : "
    :mapping/from [:intermarc/f833_n] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field
    :mapping/transform [:trim :review-term]
    :mapping/doc "833 $n, the opinion of a review, by its code, a UNIMARC 329 $c."}
   {:mapping/id :map/intermarc-incipit-520 :mapping/label "Incipit : "
    :mapping/from [:intermarc/f520_a :intermarc/f520_e] :mapping/to :canon/note
    :mapping/combine ["" [" (" ")"]] :mapping/combine-within :field
    :mapping/transform [:trim]
    :mapping/doc "520 $a, the first words sung, and $e, the part of the work they open (`rondeau`)."}
   {:mapping/id :map/intermarc-musical-incipit-524 :mapping/label "Incipit musical : "
    :mapping/from [:intermarc/f524_t :intermarc/f524_a] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine " : " :mapping/combine-within :field
    :mapping/transform [:trim]
    :mapping/doc "524 $t, the key of a piece, and $a, its first notes in the code of the source."}
   {:mapping/id :map/intermarc-incipit-522 :mapping/label "Incipit : "
    :mapping/from [:intermarc/f522_t] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "522 $t, the first words sung, which the BnF converts to a UNIMARC 036 $t."}
   {:mapping/id :map/intermarc-files-257 :mapping/label "Fichiers : "
    :mapping/from [:intermarc/f257_n :intermarc/f257_i :intermarc/f257_f :intermarc/f257_h :intermarc/f257_d :intermarc/f257_b] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" " ", " ", " ", " ", "] :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "257 $n to $b, the number and the kind of the files of an electronic resource, their format, sampling rate, definition and size, of which the BnF's UNIMARC 230 has the number, the kind, the rate and the definition."}])

(def ^:private note-fields
  "The general notes, which the BnF converts to a UNIMARC note (300, 302, 317
   and 338 to 300, 323 to 303, 350 to 304, 351 to 305, 352 to 306, 353 to
   307, 306 to 336, 310 and 324 to their own). None describes a copy; what the
   BnF holds is a note of its own kind (385, 393), 307 and 333, of which its
   UNIMARC has nothing, and 354, its 313, are words on the resource too. 376, a reproduction described as a
   resource of its own, is not read."
  ["300" "302" "306" "307" "310" "317" "323" "333" "338" "350" "351" "352" "353" "354"])

(def mapping
  "`field-mappings`, and one general note per field of `note-fields`, each
   reading the fields whole (`:mapping/read`, ADR 0310)."
  (mapv #(assoc % :mapping/read :occurrence)
        (into field-mappings
              (for [t note-fields]
                {:mapping/id (keyword "map" (str "intermarc-note-" t)) :mapping/from (keyword "intermarc" (str "f" t "_a")) :mapping/to :canon/note
                 :mapping/transform [:trim]}))))

(def plugin
  "The INTERMARC-SRU importer plugin (ADR 0007). Ships `:mapping` (used to populate
   the canonical floor alongside `derive-wemi`'s enriched WEMI) and the `:importer`."
  {:plugin/spec-version 1
   :id                  :palomar/intermarc
   :input-format        :xml
   :mapping             mapping
   :transforms          {:surveys (partial survey-text "a") :drawings (partial survey-text "b") :review-term review-term :technique coded-terms/technique}
   :importer            importer
   :stream-importer     stream                          ; WP-7 lazy record seq from a Reader
   :doc                 "INTERMARC-SRU (InterMARCXChange) importer — fields/subfields as :intermarc/* assertions; bibliographic core mapped to the canonical floor."})
