(ns palomar.plugins.unimarc
  "UNIMARC-SRU importer (WP-4, ADR 0007) — the BnF's public diffusion format and
   the third MARC-family spoke, completing MARC21 / INTERMARC / UNIMARC.

   The wire shape is the same MARCXChange XML the BnF SRU returns for INTERMARC
   (`format=\"UNIMARC\"`), so the field/subfield parse is the shared
   `palomar.plugins.marcxml` core; this namespace supplies only the UNIMARC
   policies (a record is an `<mxc:record>`; its id is its ARK's,
   `:bnf/<cb-number>`, else its 001's, ADR 0182) and the UNIMARC→canonical
   mapping. UNIMARC tag semantics differ from
   MARC21/INTERMARC:

   | UNIMARC                                  | canonical               |
   |------------------------------------------|-------------------------|
   | `200 $a` (titre propre)                  | `:canon/title`          |
   | `500 $a $s $u …` (titre uniforme entier)  | `:canon/uniform-title`  |
   | `700 $a, $b`, `710 $a` (principale)      | `:canon/agent`, `:canon/role :creator` |
   | `701/702 $a, $b`, `711/712 $a` (alternative, secondaire) | `:canon/agent`, `:canon/role :contributor` |
   | `703 $a, $b`, `713 $a`, `723 $a` (provenance) of a function that is no copy's | `:canon/agent`, `:canon/role :contributor` |
   | `210 $d` (date de publication; d'un événement non dit, indicateur 2 `1` ou notice d'un manuscrit, ADR 0137) | `:canon/date` |
   | `214 $d` (date de l'événement que dit l'indicateur 2, ADR 0181) | `:canon/date`, `:canon/role` cet événement (aucun : une publication) |
   | `001`, `003` (the BnF's ARK), `010 $a` ISBN, `011 $a` ISSN | `:canon/identifier` |
   | `856 $u`                                 | `:canon/digital-object` |
   | the notes of `30X`-`33X`, each with its kind, but those on a copy (ADR 0233) | `:canon/note` |
   | `464 $t` (pièce d'un enregistrement sonore, ADR 0233) | `:canon/note` of contents |

   A person's name is its entry element and the rest of the name, `$a, $b`,
   joined within one field (`:mapping/combine-within :field`): `701` and
   `702` are repeatable, and two authors keep each their own forename (ADR
   0083). The surname alone, which every bibliographic target wrote before,
   is no name the source gives; the RDF view's agent already read both
   (`mentions/heading`). A body's name is its `$a`,
   its units and what qualifies them (`body-name`). Subjects (`6xx`) are read by
   `palomar.plugins.subjects`; the series, the hosts and the description by
   `palomar.statements`. A field none of them reads stays on the record as
   native assertions, and each exporter reports it.

   An alternative responsibility (`701`, `711`) is a contributor: the BnF
   derives it from the added entry of its INTERMARC record (`700`, `710`),
   which the INTERMARC spoke reads as a contributor, and its own Dublin
   Core of the same records writes it either way (ADR 0129)."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.input :as input]
            [palomar.plugins.events :as events]
            [palomar.plugins.marcxml :as marcxml]))

(def manuscript-types
  "UNIMARC record label position 6 types of a manuscript: language material
   (`b`), music (`d`) and cartographic material (`f`). A manuscript is not
   published: its 210 states no publication (ADR 0137)."
  #{"b" "d" "f"})

(defn- level
  "Which way the links to a 462 or a 463 of the record `e` of label `l` go:
   `down`, to the parts of a set (a collection, or a record of the highest
   level); `up`, from a part to the one piece it is in; nil when the record does
   not say."
  [l e]
  (let [pieces (count (filter #(and (map? %) (= "463" (marcxml/attr % "tag"))) (:content e)))]
    (cond (or (= "c" (subs l 7 8)) (= "1" (subs l 8 9))) "down"
          (= 1 pieces)                                   "up")))

(def ^:private copy-functions
  "The UNIMARC function codes of who did something to one copy: a binder and a
   designer of bindings, a donor, a former owner, a seller; and the one of no
   function named."
  #{"110" "120" "320" "390" "570" "753"})

(def ^:private work-functions
  "The UNIMARC function codes of who makes the work, its expression or its edition and
   can have done so to no single copy: an actor, an author, a composer, a publisher,
   a director, a translator. An annotator, an illuminator, a calligrapher, a
   dedicator or a signer, whose hand may be on one copy, is in none."
  #{"005" "010" "018" "030" "070" "072" "075" "080" "090" "180" "200" "205" "212" "220" "230" "245" "250" "273" "275"
    "300" "330" "340" "370" "440" "460" "470" "480" "520" "545" "550" "590" "600" "605" "630" "635" "650" "651" "670"
    "673" "677" "690" "695" "721" "727" "730" "755" "770"})

(defn of-copy?
  "Whether the heading `tag` of function codes `codes` is that of a provenance
   field (703, 713, 723), which names someone of one copy, unless its functions say it
   makes the resource: one of them is of the work (`work-functions`) and none of a
   copy (`copy-functions`)."
  [tag codes]
  (boolean (and (#{"703" "713" "723"} tag) (or (some copy-functions codes) (not-any? work-functions codes)))))

(defn- locate
  "A UNIMARC datafield locator's own keys: `:copy \"copy\"` when it names someone of
   a copy (`of-copy?`), which the agent mappings leave out; `:author \"author\"` when it is
   a 711 of a body that drew a map (`$4 180`) with the one of its 710 (`:mapped`)."
  [{:keys [tag subfields] :as loc}]
  (let [f4 (for [[c v] subfields :when (and (= "4" c) v)] (str/trim (str v)))]
    (cond-> loc
      (of-copy? tag f4)                                        (assoc :copy "copy")
      (and (:mapped loc) (= "711" tag) (some #{"180"} f4)) (assoc :author "author"))))

(defn- policies
  "The MARCXChange family policies for the UNIMARC spoke (shared by `ingest`/`stream`);
   UNIMARC and INTERMARC differ only in the `ns`, and a UNIMARC record of a
   manuscript type marks its fields `:unpublished` (ADR 0137), one of no 200 and
   a 540 `:untitled` (ADR 0242), a field of someone of a copy its `:copy` (`locate`), one that links to a 462 or a 463 with its `:level`."
  [opts]
  (assoc (marcxml/mxc-policies "unimarc" opts)
         :locate locate
         :record-locate (fn [e] (let [l    (marcxml/leader-of e)
                                      tags (into #{} (comp (filter map?) (map #(marcxml/attr % "tag"))) (:content e))]
                                  (cond-> nil
                                    (and l (> (count l) 6) (manuscript-types (subs l 6 7))) (assoc :unpublished "unpublished")
                                    (and (tags "540") (not (tags "200")))                    (assoc :untitled "540")
                                    (and l (> (count l) 8) (or (tags "462") (tags "463")))   (assoc :level (level l e))
                                    ;; a map whose main responsibility is the body that drew it
                                    (some (fn [f] (and (map? f) (= "710" (marcxml/attr f "tag"))
                                                       (some #(and (map? %) (= "4" (marcxml/attr % "code")) (= ["180"] (map str/trim (filter string? (:content %))))) (:content f))))
                                          (:content e))                                      (assoc :mapped "mapped"))))))

(defn ingest
  "Parse a UNIMARC MARCXChange `xml-string` into a vector of Records with native
   `:unimarc/*` assertions. `opts` may carry `:kind` (else from the record `type`)."
  [xml-string opts]
  (marcxml/parse-records xml-string (policies opts)))

(defn stream
  "Streaming importer (WP-7): a **lazy** record seq from a MARCXChange `readable`
   (a flat `<mxc:collection>` dump; SRU pages are small and use `ingest`). The
   caller manages the reader and consumes lazily — bounded (`docs/eval/scale.md`)."
  [opts readable]
  (marcxml/stream-records readable (policies opts)))

(defn- source->string [source]
  (cond
    (string? source) source
    (map? source)    (case (:source/kind source)
                       :string (:source/value source)
                       :file   (input/text (io/file (:source/value source)))
                       (throw (ex-info "Unsupported source kind for UNIMARC"
                                       {:kind (:source/kind source)})))
    :else (throw (ex-info "UNIMARC importer expects a string or tagged source"
                          {:source source}))))

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics []})`."
  [opts source]
  {:records     (ingest (source->string source) opts)
   :diagnostics []})

(def ^:private date-214-mappings
  "One mapping per event a 214 states by its second indicator
   (`events/field-events`, the table its RDF event is made from), its `$d` the
   date of that event, a publication's having no role (ADR 0120); one for an
   indicator that states none, `:unspecified` (ADR 0128). A 4 is a copyright
   notice, whose `$d` is no date of the resource (ADR 0086)."
  (let [kinds (get-in events/field-events ["unimarc" "214" :kind])
        rule  (fn [event where]
                (cond-> {:mapping/id        (keyword "map" (str "unimarc-" (name event) "-date-214"))
                         :mapping/from      :unimarc/f214_d
                         :mapping/to        :canon/date
                         :mapping/transform [:trim]
                         :mapping/where     {:ind2 where}}
                  (not= :publication event) (assoc :mapping/qualifier {:value event :as :canon/role})))]
    (conj (mapv (fn [[ind2 event]] (rule event #{ind2})) (sort kinds))
          (rule :unspecified [:not (conj (set (keys kinds)) "4")]))))

(def ^:private qualified-body
  "How a body's name is joined (`body-name`): its units after full stops, and
   what tells it from another of the same name (its place, its years, the number,
   date and place of a meeting) in one pair of parentheses after what it follows."
  (into [". " ". "] (repeat 4 [" (" ")" " ; "])))

(defn- body-name
  "The subfields of field `tag` that name a body: its entry element, its units and
   what qualifies them, `$c` a qualifier, `$d $f $e` the number, the date and the
   place of a meeting."
  [tag]
  (mapv #(keyword "unimarc" (str "f" tag "_" %)) ["a" "b" "c" "d" "f" "e"]))

(def ^:private field-mappings
  "The mappings of every field but the 214 (`date-214-mappings`)."
  [{:mapping/id :map/unimarc-title :mapping/from :unimarc/f200_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:parted :absent}}
   {:mapping/id :map/unimarc-title-part :mapping/from [:unimarc/f200_a :unimarc/f200_h :unimarc/f200_i] :mapping/to :canon/title
    :mapping/combine [". " ". "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f200_h :unimarc/f200_i}
    :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/where {:parted #{"p"}}
    :mapping/doc "A title that names a part (`$h`, `$i`) is the part's, joined as ISBD gives it (ADR 0151)."}
   {:mapping/id :map/unimarc-supplied-title :mapping/from :unimarc/f540_a :mapping/to :canon/title
    :mapping/transform [:trim]
    :mapping/where {:untitled #{"540"}}
    :mapping/doc "The title a cataloguer supplies (540) names a record that has no 200: the BnF converts the key title of an untitled serial to it, and writes it as the title in its own Dublin Core (ADR 0242)."}
   {:mapping/id :map/unimarc-uniform-500 :mapping/from [:unimarc/f500_a :unimarc/f500_h :unimarc/f500_i :unimarc/f500_k :unimarc/f500_l :unimarc/f500_m :unimarc/f500_n :unimarc/f500_q :unimarc/f500_r :unimarc/f500_s :unimarc/f500_u :unimarc/f500_w] :mapping/to :canon/uniform-title
    :mapping/combine [". " ". " ". " ". " ". " ". " ". " ". " ". " ". " ". "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/combine-repeated #{:unimarc/f500_h :unimarc/f500_i :unimarc/f500_k :unimarc/f500_l :unimarc/f500_m :unimarc/f500_n :unimarc/f500_q :unimarc/f500_r :unimarc/f500_s :unimarc/f500_u :unimarc/f500_w}
    :mapping/transform [:trim]
    :mapping/doc "A uniform title is its whole access point, its elements joined in the field's order by ISBD's full stop (`$a $s $u`: \"Messa concertata. Op. 5, no 1. Ré majeur\", ADR 0155)."}
   {:mapping/id :map/unimarc-author-700
    :mapping/from [:unimarc/f700_a :unimarc/f700_b :unimarc/f700_d :unimarc/f700_c] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f700_c}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/unimarc-author-701
    :mapping/from [:unimarc/f701_a :unimarc/f701_b :unimarc/f701_d :unimarc/f701_c] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f701_c}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-author-702
    :mapping/from [:unimarc/f702_a :unimarc/f702_b :unimarc/f702_d :unimarc/f702_c] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f702_c}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-family-720
    :mapping/from [:unimarc/f720_a :unimarc/f720_d :unimarc/f720_c] :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f720_c}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}
    :mapping/doc "A family: a main author (720), another (721), one of a secondary responsibility (722), as 700 to 702 are a person's."}
   {:mapping/id :map/unimarc-family-721
    :mapping/from [:unimarc/f721_a :unimarc/f721_d :unimarc/f721_c] :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f721_c}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-family-722
    :mapping/from [:unimarc/f722_a :unimarc/f722_d :unimarc/f722_c] :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f722_c}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-corporate-710 :mapping/from (body-name "710") :mapping/to :canon/agent
    :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/unimarc-corporate-711 :mapping/from (body-name "711") :mapping/to :canon/agent
    :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:author [:not #{"author"}]}
    :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-main-body-711 :mapping/from (body-name "711") :mapping/to :canon/agent
    :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:author #{"author"}}
    :mapping/transform [:trim :named]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/unimarc-corporate-712 :mapping/from (body-name "712") :mapping/to :canon/agent
    :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-maker-703
    :mapping/from [:unimarc/f703_a :unimarc/f703_b :unimarc/f703_d :unimarc/f703_c] :mapping/combine [", " " " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f703_c}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-maker-713
    :mapping/from (body-name "713") :mapping/combine qualified-body :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-maker-723
    :mapping/from [:unimarc/f723_a :unimarc/f723_d :unimarc/f723_c] :mapping/combine [" " ", "] :mapping/combine-within :field :mapping/combine-repeated #{:unimarc/f723_c}
    :mapping/where {:copy [:not #{"copy"}]}
    :mapping/to :canon/agent :mapping/transform [:trim :named]
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/unimarc-date-210 :mapping/from :unimarc/f210_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"1"}] :unpublished :absent}}
   {:mapping/id :map/unimarc-unpublished-date-210 :mapping/from :unimarc/f210_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 #{"1"}}
    :mapping/qualifier {:value :unspecified :as :canon/role}
    :mapping/doc "A 210 of second indicator 1 describes a resource not published: its $d dates no publication, and its event is not stated (ADR 0128)."}
   {:mapping/id :map/unimarc-manuscript-date-210 :mapping/from :unimarc/f210_d :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/where {:ind2 [:not #{"1"}] :unpublished #{"unpublished"}}
    :mapping/qualifier {:value :unspecified :as :canon/role}
    :mapping/doc "The 210 of a manuscript (record label position 6 b, d, f) describes no publication: its $d dates no stated event, as of a 210 of second indicator 1 (ADR 0137)."}
   {:mapping/id :map/unimarc-control :mapping/from :unimarc/f001 :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-ark :mapping/from :unimarc/f003 :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-isbn-010 :mapping/from :unimarc/f010_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-issn-011 :mapping/from :unimarc/f011_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-ismn-013 :mapping/from :unimarc/f013_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-isrc-016 :mapping/from :unimarc/f016_a :mapping/to :canon/identifier
    :mapping/transform [:trim]
    :mapping/doc "016, the International Standard Recording Code of the recording."}
   {:mapping/id :map/unimarc-publisher-number-071 :mapping/from :unimarc/f071_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-ean-073 :mapping/from :unimarc/f073_a :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-url-856 :mapping/from :unimarc/f856_u :mapping/to :canon/digital-object
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-note-300 :mapping/from :unimarc/f300_a :mapping/to :canon/note
    :mapping/transform [:trim]}
   {:mapping/id :map/unimarc-contents-327 :mapping/from :unimarc/f327_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}}
   {:mapping/id :map/unimarc-bibliography-320 :mapping/from :unimarc/f320_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :bibliography :as :canon/note-kind}}
   {:mapping/id :map/unimarc-production-credits-322 :mapping/from :unimarc/f322_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :production-credits :as :canon/note-kind}}
   {:mapping/id :map/unimarc-cast-323 :mapping/from :unimarc/f323_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :credits :as :canon/note-kind}}
   {:mapping/id :map/unimarc-frequency-326 :mapping/from [:unimarc/f326_a :unimarc/f326_b] :mapping/to :canon/note
    :mapping/combine ", " :mapping/combine-within :field
    :mapping/transform [:trim]
    :mapping/qualifier {:value :frequency :as :canon/note-kind}}
   {:mapping/id :map/unimarc-audience-333 :mapping/from :unimarc/f333_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :audience :as :canon/note-kind}}
   {:mapping/id :map/unimarc-system-requirements-337 :mapping/from :unimarc/f337_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :system-requirements :as :canon/note-kind}}
   {:mapping/id :map/unimarc-references-321
    :mapping/from [:unimarc/f321_a :unimarc/f321_c :unimarc/f321_x :unimarc/f321_u] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine ", " :mapping/combine-within :field :mapping/combine-repeated :join :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/doc "321, an index, abstract or reference outside the resource, `$a`, and the place in it, `$c`, its ISSN and its address."}
   {:mapping/id :map/unimarc-access-371 :mapping/from :unimarc/f371_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :access :as :canon/note-kind}
    :mapping/doc "371, the conditions of access to the resource (`libre et intégral`, `payant`)."}
   {:mapping/id :map/unimarc-piece-464
    :mapping/from [:unimarc/f464_v :unimarc/f464_t :unimarc/f464_o :unimarc/f464_f :unimarc/f464_g] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [". " " : " " / " " ; "] :mapping/combine-within :field
    :mapping/combine-repeated {:unimarc/f464_t " ; " :unimarc/f464_f " ; " :unimarc/f464_g " ; "} :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}
    :mapping/doc "464, a piece of the resource (a track of a recording), its number, title, other title information and those responsible for it: a part of its contents (ADR 0233)."}
   {:mapping/id :map/unimarc-abstract-330 :mapping/from :unimarc/f330_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}
   {:mapping/id :map/unimarc-abstract-329 :mapping/from :unimarc/f329_a :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}
    :mapping/doc "329 $a, a field of the BnF's own: what a critic says of the resource (`marcxml/review?`), its INTERMARC 833."}
   {:mapping/id :map/unimarc-incipit-036 :mapping/label "Incipit : "
    :mapping/from [:unimarc/f036_t :unimarc/f036_q] :mapping/to :canon/note
    :mapping/combine ["" [" (" ")"]] :mapping/combine-within :field :mapping/combine-repeated {:unimarc/f036_t " ; "}
    :mapping/transform [:trim]
    :mapping/doc "036 $t, the first words sung, and $q, the part of the work they open (`rondeau`)."}
   {:mapping/id :map/unimarc-musical-incipit-036 :mapping/label "Incipit musical : "
    :mapping/from [:unimarc/f036_g :unimarc/f036_n :unimarc/f036_o :unimarc/f036_p] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" : " " " " "] :mapping/combine-within :field
    :mapping/transform [:trim]
    :mapping/doc "036 $g, $n, $o and $p, the key, the key signature, the time signature and the first notes of a piece, in the code of the source."}
   {:mapping/id :map/unimarc-transcribed-address-214 :mapping/label "Adresse transcrite : "
    :mapping/from [:unimarc/f214_s] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "214 $s, the address of an old resource in its own words."}
   {:mapping/id :map/unimarc-transcribed-parts-214 :mapping/label "Mention transcrite : "
    :mapping/from [:unimarc/f214_r] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field :mapping/combine-repeated :join
    :mapping/transform [:trim]
    :mapping/doc "214 $r, a part of a printed address in its own words."}
   {:mapping/id :map/unimarc-opinion-329 :mapping/label "Avis critique : "
    :mapping/from [:unimarc/f329_c] :mapping/to :canon/note
    :mapping/combine " ; " :mapping/combine-within :field
    :mapping/transform [:trim]
    :mapping/doc "329 $c, the opinion of a review (`Bravo !`)."}
   {:mapping/id :map/unimarc-reviewer-329 :mapping/from :unimarc/f329_k :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/doc "329 $k, who gave the review, a sentence of its own (`Avis critique donné par …`)."}
   {:mapping/id :map/unimarc-thesis-328
    :mapping/from [:unimarc/f328_z :unimarc/f328_a :unimarc/f328_b :unimarc/f328_c :unimarc/f328_e :unimarc/f328_d :unimarc/f328_t] :mapping/to :canon/note
    :mapping/combine-anchor :any
    :mapping/combine [" " " " " : " " : " ", " ". "] :mapping/combine-within :field :mapping/combine-order :source
    :mapping/transform [:trim]
    :mapping/qualifier {:value :thesis :as :canon/note-kind}
    :mapping/doc "328, the thesis note: its text, or its introductory words, degree, discipline, body, year and title (ADR 0277)."}])

(def ^:private note-fields
  "The general notes on the resource beside 300: on its coded data, its
   description and responsibility, its edition, publication and physical
   description, availability, related titles, subject access, the original
   it reproduces, its awards and type of electronic resource. 316 to 318 describe a
   copy, and are not read, 325 a reproduction of the resource, a related one."
  ["302" "303" "304" "305" "306" "307" "308" "310" "311" "312" "313" "314" "315" "324" "334" "336"])

(def mapping
  "UNIMARC→canonical mapping for the bibliographic core (ADR 0009). Several fields
   collapse onto one canonical predicate (the agents, the identifiers, the notes);
   the round-trip exporters report the collapse as loss (ADR 0015)."
  (-> field-mappings
      (into date-214-mappings)
      (into (for [t note-fields]
              {:mapping/id (keyword "map" (str "unimarc-note-" t)) :mapping/from (keyword "unimarc" (str "f" t "_a")) :mapping/to :canon/note
               :mapping/transform [:trim]}))))

(def plugin
  "The UNIMARC (BnF MARCXChange) importer plugin (ADR 0007)."
  {:plugin/spec-version 1
   :id                  :palomar/unimarc
   :input-format        :xml
   :mapping             mapping
   :importer            importer
   :stream-importer     stream                          ; WP-7 lazy record seq from a Reader
   :doc                 "UNIMARC (BnF diffusion) importer — fields/subfields as :unimarc/* assertions; bibliographic subset mapped to the canonical floor."})
