(ns palomar.plugins.mods.export
  "Canonical → MODS (LoC) exporter (WP-4) — the reverse of `palomar.plugins.mods`,
   closing the **third** spoke round-trip (source MODS → canonical floor → MODS),
   after Dublin Core and MARC21. With the importer it lets the loss model be
   exercised as a real round-trip on a *nested* format.

   The pivot is the canonical floor, not MODS. MODS ingest lifts only the
   bibliographic core to `:canon/*`; a round-trip *through the floor* therefore
   reconstructs only that core, and the loss report accounts the gap (ADR 0015):

   - **export edge, `:under-specified`** — the many-to-one collapses the floor
     imposes. An `abstract` and a `note` both become `:canon/note`, but the
     abstract keeps a `:canon/note-kind`, so each comes back as its own element
     (as do a MARC 505 contents note, `<tableOfContents>`, and a 511 credits
     note, `<note type=\"performers\">`).
     Agents keep their `:canon/role`: a publisher comes back as
     `originInfo/publisher`, a creator as a `<name>` whose `roleTerm` is
     `creator` (ADR 0082), every other agent as a bare `<name>`. A bare
     `<name>` does not carry a contributor role, so that distinction (from
     another spoke) is reported as `:under-specified` when present.
   - **import edge, `:dropped`** — what the MODS importer does not read is
     reported there, at ingest, and not here.

   A record of a MARC family states its description area by area
   (`palomar.plugins.statements`): title, subtitle and parts, responsibility,
   place with its publisher and date, edition, languages, extent, cartographic
   data, numbering and series are written from those statements in MODS's own
   elements, and a part with no element is declared lost, by value, both by
   `statement-table` (ADR 0192). An identifier has the `@type` its MARC field
   states, and a `location/url` is a URI or is not written.

   Output is a `<mods>` document in the MODS v3 namespace (correct XML escaping),
   re-importable through `palomar.plugins.mods`; `recordInfo/recordIdentifier` is
   emitted from the record's `:source` so the trip is id-stable. Like the LRMoo/DC/
   MARC21 exporters this is kept out of the plugin `:exporter` slot to avoid a
   require cycle — wiring is the `palomar.convert` assembly step."
  (:require [clojure.string :as str]
            [palomar.agent-equivalence :as eq]
            [palomar.diagnostics :as dx]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.asides :as asides]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.content :as content]
            [palomar.plugins.credits :as credits]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.marc21.fields :as marc-fields]
            [palomar.plugins.marc21.source :as marc-source]
            [palomar.plugins.mods :as mods]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.record-id :as record-id]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.marcxml :as marcxml]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]))

(defn- xml-escape [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")))

(defn- attr [k v] (when v (str " " k "=\"" (str/replace (xml-escape v) "\"" "&quot;") "\"")))

(def canon->mods
  "Ordered canonical→MODS `[predicate open-tags close-tags]`. MODS is nested, so
   each value is wrapped in a small element tree rather than a flat tag. Agents
   are placed by role (`agent-elements`) and notes by kind (`note-elements`); the
   tags here are the defaults, a `<name>` and a general `<note>`. Ordered for a
   deterministic serialisation."
  [[:canon/title          "<titleInfo><title>"        "</title></titleInfo>"]
   [:canon/uniform-title  "<titleInfo type=\"uniform\"><title>" "</title></titleInfo>"]
   [:canon/agent          "<name><namePart>"          "</namePart></name>"]          ; publisher -> originInfo, see `agent-elements`
   [:canon/date           "<originInfo><dateIssued>"   "</dateIssued></originInfo>"]
   [:canon/identifier     "<identifier>"               "</identifier>"]
   [:canon/note           "<note>"                     "</note>"]                     ; per :canon/note-kind, see `note-elements`
   [:canon/digital-object "<location><url>"            "</url></location>"]
   [:canon/rights         "<accessCondition type=\"use and reproduction\">" "</accessCondition>"]])

(defn- canon-literals
  "Record floor literal values for canonical `pred` (string assertions). The MODS
   mapping is flat at the floor, so these are record-level."
  [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value)))

(defn- element-line [open close value]
  (str "  " open (xml-escape value) close))

(def ^:private no-address "MODS has no element for a publisher's address")
(def statement-table
  "Where the parts of a record's statements go in MODS 3.7, as the Library of
   Congress maps MARC 21 to it (`palomar.plugins.statement-export`, ADR
   0192)."
  {:title       {:proper "title" :further "title" :other-author "title" :parallel "title" :other "subTitle" :remainder "subTitle"
                 :part-number "partNumber" :part-name "partName" :medium "form" :responsibility "note"}
   :edition     {:edition "edition" :additional "edition" :parallel "edition" :responsibility "edition"}
   :material    {:scale "scale" :projection "projection" :coordinates "coordinates" :resource-type "form" :music-format "note"}
   :numbering   {:numbering "note" :first "note" :last "note"}
   :publication {:place "place" :agent "publisher" :date "date" :address (se/none no-address)
                 :manufacture-place "place" :manufacturer "publisher" :manufacture-date "date" :manufacture-address (se/none no-address)}
   ;; a publisher of an originInfo of no event is read as the publisher
   [:publication :unspecified] {:agent (se/none "its field does not say that it published the resource, which a MODS publisher would")}
   [:publication :copyright]   {:agent (se/none "it names who holds the copyright, which a MODS publisher does not say")}
   :performance {:place "venue" :country "venue" :theatre "venue" :director "venue" :date "venue"}
   :physical    {:extent "extent" :details "extent" :dimensions "extent" :accompanying "extent"}
   :series      {:title "title" :parallel "title" :other "subTitle" :responsibility "note" :part-number "partNumber" :part-name "partName"
                 :number "partNumber" :issn "identifier"}
   :series-entry {:title "title" :part-number "partNumber" :part-name "partName" :number "partNumber" :issn "identifier"}
   :host        {:title "title" :number "part" :issn "identifier"}
   :variant     {:label "displayLabel" :proper "title" :qualifier "title" :other "subTitle" :part-number "partNumber" :part-name "partName" :date "title"
                 :responsibility (se/none "a titleInfo has no element for it, and a note of responsibility would be read of the title proper")}
   :related     {:title "title" :other "subTitle" :number "part" :date "date" :reference "identifier" :issn "identifier" :isbn "identifier"
                 :imprint "venue" :url "url" :holder "physicalLocation"}
   [:related :show]      {:date "venue"}
   [:related :same-show] {:date "venue"}
   :classification {:number "classification" :edition "edition" :scheme "scheme"
                    :caption (se/none "MODS has no element for the caption of a class")}
   :language    {:text "language" :sung "language" :summary "language" :contents "language" :libretto "language" :accompanying "language"
                 :subtitles "language" :title-page "language" :title-proper "language"
                 :original "original" :intermediate "intermediate"}
   :country     {:iso-3166 "country" :marc "country"}
   :coded-date  {:type (se/none "MODS has no element for a type of date") :first "date" :second "date"}})

(def ^:private performance-table
  "`statement-table`'s entries for the record of a performance, an event and no
   edition: an `originInfo` would say that it was issued or made. Where and when
   it was given is a `venue` note, the Library of Congress's own for a MARC 21
   518 (date, time and place of an event); the year it codes, in its machine
   form, the date of a performance and of no issue; the country it codes, which
   is of a publication or a production by its field, a note that says so; and what it was a performance of (a
   revival, a first night) a `version identification` note."
  {:country     {:iso-3166 "country note" :marc "country note"}
   :edition     {:edition "version" :additional "version" :parallel "version" :responsibility "version"}
   :coded-date  {:type (se/none "MODS has no element for a type of date") :first "performance date" :second "performance date"}})

(def ^:private object-parts
  "The `language/@objectPart` of a code that is not the text's, in the terms of
   the Library of Congress's mapping of a MARC 21 041; the two UNIMARC adds
   (the title page's, the title proper's) in their own."
  {:sung "sung or spoken text" :summary "summary" :contents "table of contents" :libretto "libretto"
   :accompanying "accompanying material" :subtitles "subtitle or caption" :title-page "title page" :title-proper "title proper"})

(defn- el
  "`<tag>text</tag>`, the text escaped, `attrs` written after the tag."
  ([tag text] (el tag "" text))
  ([tag attrs text] (str "<" tag attrs ">" (xml-escape text) "</" tag ">")))

(defn- wrap [tag attrs children]
  (when (seq (remove str/blank? children)) (str "<" tag attrs ">" (apply str children) "</" tag ">")))

(defn- web-address?
  "Whether `v` is an absolute URI, which a `location/url` is (`xs:anyURI`)."
  [v]
  (boolean (and (re-matches #"[A-Za-z][A-Za-z0-9+.\-]*:\S+" v)
                (try (.isAbsolute (java.net.URI. v)) (catch java.net.URISyntaxException _ (re-matches #"(?i)(https?|ftp)://[^\s<>\"{}|\\^`]+" v))))))

(defn- nonfiling
  "How many characters of the title proper `text` read from the field of
   `locator` do not file: what the BnF's mark says (`:filing`), or the second
   indicator of a MARC 21 245. Zero when it says none, or cuts a word."
  [{:keys [filing tag ind2]} text]
  (let [n (or filing (when (and (= "245" tag) (nil? filing) (re-matches #"[1-9]" (str ind2))) (parse-long ind2)) 0)]
    (if (and (< 0 n (count text)) (re-find #"[\s'’\-\[(\"«]$" (subs text 0 n))) n 0)))

(defn- title-info
  "The `titleInfo` of the title parts `ps` of one title; `skip` characters of
   the first do not file, and are its `nonSort`. `supplied?` says that the
   cataloguer made it, and not the resource; `beside?` that the resource bears
   another, to which this one is an alternative."
  [ps skip supplied? beside?]
  (wrap "titleInfo" (str (cond (= :parallel (:as (first ps))) " type=\"translated\"" beside? " type=\"alternative\"") (when supplied? " supplied=\"yes\""))
        (for [[i {:keys [at text]}] (map-indexed vector ps)
              :let [t (se/unmarked text) n (if (and (zero? i) (= "title" at)) skip 0)]]
          (str (when (pos? n) (el "nonSort" (subs t 0 n))) (el at (subs t n))))))

(defn- title-elements
  "The elements of title statement `s`: a `titleInfo` per title with its other
   title information and its parts, a responsibility `note` per title that has
   one, and the medium as a `form`. Its `:beside?` says that the record gives a
   title the resource bears, and this one is the cataloguer's (`beside`)."
  [{:keys [locator beside?] :as s}]
  (let [skip (fn [ps] (if (= 1 (:order (first ps))) (nonfiling locator (se/unmarked (:text (first ps)))) 0))]
    (concat
     (mapcat (fn [g]
               (let [ps (filter #(#{"title" "subTitle" "partNumber" "partName"} (:at %)) g)]
                 [(title-info ps (skip ps) (or (statements/supplied? s) (boolean (re-matches #"\[[^\[\]]*\]" (str (:text (first ps))))))
                              beside?)
                  (some->> (se/compose :title (filter #(= "note" (:at %)) g)) (el "note" " type=\"statement of responsibility\""))]))
             (se/title-groups s))
     (for [p (se/written s "form")]
       ;; the general material designation is a term of the cataloguing rules MARC 21's 245 $h follows
       (wrap "physicalDescription" "" [(el "form" (if (= "h" (some (fn [[c v]] (when (= v (:text p)) c)) (:subfields locator))) " authority=\"gmd\"" "") (se/unmarked (:text p)))])))))

(def ^:private origin-dates
  "What a publication statement states (`statement-export/nature`) -> the
   `eventType` of its `originInfo` and the tag and attributes of its date
   (ADR 0120, 0128, 0136)."
  {nil           [nil "dateIssued" ""]
   :publication  ["publication" "dateIssued" ""]
   :production   ["production" "dateOther" " type=\"production\""]
   :creation     ["production" "dateCreated" ""]
   :distribution ["distribution" "dateOther" " type=\"distribution\""]
   :manufacture  ["manufacture" "dateOther" " type=\"manufacture\""]
   :copyright    ["copyright" "copyrightDate" ""]
   :unspecified  [nil "dateOther" ""]})

(defn- origin-info
  "The `originInfo` of the parts `ps`, in order, of a statement of `event`."
  [event ps]
  (let [[event-type date-tag date-attrs] (origin-dates event)]
    (wrap "originInfo" (attr "eventType" event-type)
          (for [{:keys [at text]} ps]
            (case at
              "place"     (wrap "place" "" [(el "placeTerm" " type=\"text\"" (se/unmarked text))])
              "publisher" (el "publisher" (se/unmarked text))
              "date"      (el date-tag date-attrs text))))))

(defn- coded-origin
  "The `originInfo` of a coded date: a date of no stated event, or that of the
   performance the record describes, by its `type`, in its machine form when its
   year is known whole, its two years the ends of a period."
  [s]
  (let [ps (se/written s "date" "performance date")]
    (wrap "originInfo" ""
          (for [[p point] (map vector ps ["start" "end"])]
            (el "dateOther" (str (when (= "performance date" (:at p)) " type=\"performance\"") "" (when (re-matches #"\d{4}" (:text p)) " encoding=\"w3cdtf\"") (when (next ps) (attr "point" point))) (:text p))))))

(defn- cartographics
  "The `subject/cartographics` of a material statement: one per scale, each
   with at most one projection, in the schema's order."
  [s]
  (let [ps     (se/written s "scale" "projection" "coordinates")
        groups (reduce (fn [acc p]
                         (if (and (seq acc) (or (= "coordinates" (:at p)) (not-any? #(= (:at p) (:at %)) (peek acc))))
                           (conj (pop acc) (conj (peek acc) p))
                           (conj acc [p])))
                       [] ps)]
    (for [g groups]
      (wrap "subject" ""
            [(wrap "cartographics" ""
                   (for [{:keys [at text]} (sort-by #(.indexOf ^java.util.List ["scale" "projection" "coordinates"] (:at %)) g)]
                     (el at (se/unmarked text))))]))))

(defn- issn-element
  "The `identifier` of a related item's ISSN `text`, of that type when it has
   the form of one."
  [text]
  (let [v (se/unmarked text)]
    (el "identifier" (when (re-matches #"\d{4}-?\d{3}[\dXx]" v) " type=\"issn\"") v)))

(defn- host-element
  "The `relatedItem` of the publication a host statement says the resource is
   a part of: its title, the number the resource has in it, its ISSN."
  [s]
  (wrap "relatedItem" " type=\"host\""
        (for [{:keys [at text]} (se/written s)]
          (case at
            "title"      (wrap "titleInfo" "" [(el "title" (se/unmarked text))])
            "part"       (wrap "part" "" [(el "text" text)])
            "identifier" (issn-element text)))))

(defn- series-element
  "The `relatedItem` of a series statement, or of the heading of a series."
  [s]
  (let [ps     (se/written s "title" "subTitle" "partNumber" "partName")
        groups (reduce (fn [acc p] (if (or (empty? acc) (= "title" (:at p))) (conj acc [p]) (conj (pop acc) (conj (peek acc) p)))) [] ps)]
    (wrap "relatedItem" " type=\"series\""
          (concat (for [g groups] (title-info (map #(assoc % :as (:kind %)) g) 0 false false))
                  [(some->> (se/compose :series (se/written s "note")) (el "note" " type=\"statement of responsibility\""))]
                  (for [{:keys [text]} (se/written s "identifier")] (issn-element text))))))

(def ^:private headings
  "The variant titles that are headings of the catalogue, whole in their `title`."
  #{:form :collective :cartographic-series})

(defn- variant-element
  "The `titleInfo` of a variant title: of the type MODS has for it, a parallel
   title being `translated` as the Library of Congress maps a 246 of second
   indicator 1, and of the `@otherType` that says which title it is; the words
   its source introduces it with are its `@displayLabel`. A heading the
   catalogue groups publications under is whole in its `title`."
  [{:keys [event] :as s}]
  (let [whole? (headings event)
        ps     (remove #(= :label (:kind %)) (se/written s))
        title? (fn [p] (or whole? (= "title" (:at p))))]
    (wrap "titleInfo"
          (str (attr "type" (case event :abbreviated "abbreviated" :parallel "translated" "alternative"))
               (when-not (#{:parallel} event) (attr "otherType" (statements/event-label :variant event)))
               (attr "displayLabel" (some :text (se/written s "displayLabel"))))
          (cons (some->> (se/compose :variant (filter title? ps)) (el "title"))
                (for [{:keys [at text]} (remove title? ps)] (el at (se/unmarked text)))))))

(def ^:private related-types
  "The relation of a related resource -> the `relatedItem/@type` MODS has for
   it; any other is an `@otherType`."
  (merge (zipmap [:continues :continues-in-part :supersedes :supersedes-in-part :absorbed :absorbed-in-part :merger-of :separated-from] (repeat "preceding"))
         (zipmap [:continued-by :continued-in-part-by :superseded-by :superseded-in-part-by :absorbed-by :absorbed-in-part-by :split-into
                  :merged-to-form :changed-back-to] (repeat "succeeding"))
         {:other-edition "otherVersion" :translated-as "otherVersion" :other-medium "otherFormat" :reproduced-as "otherFormat"
          :translation-of "original" :reproduction-of "original" :reviewed "reviewOf" :part "constituent" :contained-title "constituent"}))

(defn- related-element
  "The `relatedItem` of a related resource, its relation in its `@type` or
   `@otherType`, and named in its `@displayLabel`."
  [{:keys [event] :as s}]
  (let [label (statements/event-label :related event)
        type  (related-types event)
        of    (fn [at] (se/written s at))]
    (wrap "relatedItem" (str (if type (attr "type" type) (attr "otherType" label)) (attr "displayLabel" label))
          (concat [(wrap "titleInfo" "" (concat (for [p (of "title")] (el "title" (se/unmarked (:text p)))) (for [p (of "subTitle")] (el "subTitle" (:text p)))))]
                  (for [p (of "date")] (wrap "originInfo" "" [(el "dateIssued" (:text p))]))
                  [(some->> (se/compose :related (of "venue")) (el "note" " type=\"venue\""))]
                  (for [{:keys [kind text]} (of "identifier")]
                    (case kind :issn (issn-element text) :isbn (el "identifier" " type=\"isbn\"" text) (el "identifier" text)))
                  [(wrap "location" "" (concat (for [p (of "physicalLocation")] (el "physicalLocation" (:text p)))
                                               (for [p (of "url")] (el "url" (:text p)))))]
                  (for [p (of "part")] (wrap "part" "" [(el "text" (:text p))]))))))

(defn- classification-element
  "The `classification` of a class mark, by its scheme: a MARC code of it as its
   `@authority`, or its name as its `@displayLabel`."
  [{:keys [event] :as s}]
  (let [of (fn [at] (some :text (se/written s at)))]
    (for [p (se/written s "classification")]
      (el "classification" (str (attr "authority" (case event :dewey "ddc" :udc "udc" nil)) (attr "edition" (of "edition"))
                                (when-not (#{:dewey :udc} event) (attr "displayLabel" (or (of "scheme") (statements/event-label :classification event)))))
          (:text p)))))

(defn- other-list?
  "Whether the language field at `locator` takes its codes of another list than
   ISO 639-2, which it names (MARC 21 041 `$2`)."
  [{:keys [ind2 subfields]}]
  (boolean (and (= "7" ind2) (some #(= "2" (first %)) subfields))))

(defn- language-element
  "The `language` of the code `text`, of the `objectPart` its kind says; the
   code's list is ISO 639-2/B unless the field names another (`$2`)."
  [{:keys [locator]} {:keys [kind text]}]
  (let [other? (other-list? locator)]
    (wrap "language" (attr "objectPart" (object-parts kind))
          [(el "languageTerm" (str " type=\"code\"" (when-not other? " authority=\"iso639-2b\"")) text)])))

(def country-label
  "The `displayLabel` of the note of the country a performance's record codes,
   in the words the formats define that code by."
  "Country of publication or production")

(defn- statement-elements
  "The MODS elements of statement `s` (`statement-export/placed`), a country in a note by
   its name in `lang`."
  [lang {:keys [area] :as s}]
  (remove str/blank?
          (case area
            :title       (title-elements s)
            :publication (for [ps (se/publisher-groups s)] (origin-info (se/nature s (first ps)) ps))
            :performance [(some->> (se/performance-text s) (el "note" " type=\"venue\""))]
            :coded-date  [(coded-origin s)]
            :edition     (if (seq (se/written s "version"))
                           [(some->> (se/compose area (se/written s)) (el "note" " type=\"version identification\""))]
                           [(some->> (se/compose area (se/written s)) (el "edition") vector (wrap "originInfo" ""))])
            :country     (for [p (se/written s)]
                           (if (= "country note" (:at p))
                             (el "note" (attr "displayLabel" country-label) (or (code-names/country (:text p) lang) (:text p)))
                             (wrap "originInfo" ""
                                   [(wrap "place" ""
                                          [(el "placeTerm" (str " type=\"code\" authority=\"" (if (= :marc (:kind p)) "marccountry" "iso3166") "\"") (:text p))])])))
            :material    (concat (cartographics s)
                                 (for [p (se/written s "form")] (wrap "physicalDescription" "" [(el "form" (:text p))]))
                                 (for [p (se/written s "note")] (wrap "physicalDescription" "" [(el "note" (:text p))])))
            :numbering   [(some->> (se/compose area (se/written s)) (el "note" " type=\"date/sequential designation\""))]
            :physical    [(some->> (se/compose area (se/written s)) (el "extent") vector (wrap "physicalDescription" ""))]
            (:series :series-entry) [(series-element s)]
            :host        [(host-element s)]
            :variant     [(variant-element s)]
            :related     [(related-element s)]
            :classification (classification-element s)
            ;; of the text it was translated from, which is another resource
            :language    (for [p (se/written s)]
                           (case (:at p)
                             "original"     (wrap "relatedItem" " type=\"original\"" [(language-element s p)])
                             "intermediate" (wrap "relatedItem" (attr "otherType" "intermediate translation") [(language-element s p)])
                             (language-element s p)))
            nil)))

(def ^:private area-order [:title :variant :publication :performance :edition :country :coded-date :language :physical :material :numbering :series :series-entry :host :related :classification])

(defn- placed
  "The statements of `record`, each part where MODS has it
   (`statement-export/placed`), area by area."
  [record]
  (let [show? (content/performance? record)
        days  (mapcat #(statements/texts % :date) (statements/of-area record :performance))]
    (sort-by #(.indexOf ^java.util.List area-order (:area %))
             (se/placed (cond-> statement-table show? (merge performance-table)) record
                        (fn [{:keys [area locator] :as s} {:keys [kind text]}]
                          (cond
                            (and show? (seq days) (= :coded-date area) (not (statements/coded-apart record s)) (not-any? #(str/includes? % text) days))
                            {:cause :unimplemented :why "the day of the performance, which the record gives, is written instead"}
                            (and (= :related area) (= :url kind) (not (web-address? text)))
                            {:cause :inexpressible :why "it is no URI, which a MODS url is"}
                            (and (= :language area) (not (other-list? locator)) (not (statements/iso-639-2? text)))
                            {:cause :inexpressible :why "it is no code of ISO 639-2, which the languageTerm would say it is"}))))))

(defn- uniform-title-elements
  "`[open close value]` for each of `record`'s uniform titles: the number and the
   name of a part in `partNumber` and `partName`, as the Library of Congress maps
   a 240 `$n` and `$p`, and every other element of the access point in the
   `title`; the access point whole when its source does not tell them apart."
  [record open close]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))]
    (distinct
     (for [a (:assertions record) :when (and (= :canon/uniform-title (:predicate a)) (string? (:value a)))
           :let [ps   (some marcxml/uniform-title-parts (keep frags (keep :fragment (model/evidence-of a))))
                 part (fn [k tag] (apply str (for [[kind t] ps :when (= k kind)] (el tag t))))]]
       (if (= :title (ffirst ps))
         [open (str "</title>" (part :part-number "partNumber") (part :part-name "partName") "</titleInfo>")
          (str/join ". " (map second (remove (comp #{:part-number :part-name} first) ps)))]
         [open close (:value a)])))))

(def ^:private note-kind->element
  "MODS element for a note of a known `:canon/note-kind`; a general note is `<note>`."
  {:abstract ["<abstract>" "</abstract>"]
   :contents ["<tableOfContents>" "</tableOfContents>"]
   :credits  ["<note type=\"performers\">" "</note>"]
   :production-credits  ["<note type=\"creation/production credits\">" "</note>"]
   :bibliography        ["<note type=\"bibliography\">" "</note>"]
   :thesis              ["<note type=\"thesis\">" "</note>"]
   :frequency           ["<originInfo><frequency>" "</frequency></originInfo>"]
   :audience            ["<targetAudience>" "</targetAudience>"]
   :system-requirements ["<note type=\"system details\">" "</note>"]
   :access              ["<accessCondition type=\"restriction on access\">" "</accessCondition>"]
   ;; what the library holds of it
   :holding             ["<location><holdingSimple><copyInformation><note>" "</note></copyInformation></holdingSimple></location>"]})

(defn- copy-note
  "A note of one copy, of `type`, `text`."
  [type text]
  (wrap "location" "" [(wrap "holdingSimple" "" [(wrap "copyInformation" "" [(el "note" (str (attr "type" type)) text)])])]))

(defn- note-elements
  "`[open close value]` for each of `record`'s notes, by `:canon/note-kind`; an abstract that is
   a review (`marcxml/review?`) is labelled one, as the Library of Congress maps a 520."
  [record open close]
  (let [fmt     (mentions/source-format record)
        fields  (into {} (map (juxt :id :locator)) (:fragments record))
        reviews (into #{} (for [a (:assertions record)
                                :when (and (= :canon/note (:predicate a)) (some #(marcxml/review? fmt (fields %)) (keep :fragment (model/evidence-of a))))]
                            (:subject a)))]
    (for [{:keys [value coord] :as n} (qualified/values record :canon/note :canon/note-kind)]
      (let [[o c] (get note-kind->element coord [open close])]
        [(if (and (= :abstract coord) (reviews (qualified/subject n))) "<abstract displayLabel=\"Review\">" o) c value]))))

(def ^:private creator-role
  "The role a creator's `<name>` is written with: the MARC relator term the
   importer, and the Library of Congress MODS → DC stylesheet, read as the
   creator."
  "<role><roleTerm type=\"text\" authority=\"marcrelator\">creator</roleTerm></role>")

(defn marc-relator?
  "True for a relator MODS writes as a MARC relator code: three letters
   (a code of another scheme, `unimarc:090`, is not one)."
  [c]
  (boolean (and (string? c) (re-matches #"[a-z]{3}" c))))

(defn- own-code
  "`[scheme code]` of a function code of the BnF's own lists (`intermarc:3200`), or
   nil."
  [c]
  (next (re-matches #"(intermarc|unimarc):(\d+)" (str c))))

(def ^:private role-lists
  "The list of function codes of a format -> the attributes of a `roleTerm` of
   it: INTERMARC's is published by the BnF, as data, under that URI."
  {"intermarc" " authority=\"intermarc\" authorityURI=\"http://data.bnf.fr/vocabulary/roles/\"" "unimarc" " authority=\"unimarc\""})

(defn- relator-roles
  "The role terms of an agent's functions: a MARC relator code (ADR 0109); the
   name its source's own list gives a function no MARC relator is known for
   (`credits/function-label`); or the code itself, of the list it is a code of,
   when that list names it nowhere Palomar reads."
  [relators]
  (apply str (for [c (distinct relators)
                   :let [[attrs v] (if (marc-relator? c)
                                     [" type=\"code\" authority=\"marcrelator\"" c]
                                     (if-let [label (credits/function-label c)]
                                       [" type=\"text\"" label]
                                       (when-let [[scheme code] (own-code c)] [(str " type=\"code\"" (role-lists scheme)) code])))]
                   :when v]
               (str "<role>" (el "roleTerm" attrs v) "</role>"))))

(defn- uri-string? [v] (boolean (re-matches #"(?i)https?://\S+" v)))

(defn- authority-uri
  "The URI of the authority record of `record`'s source that `v` names: `v`
   itself when it is one; the ARK of the catalogue for a number of the BnF's,
   which that number gives (`agent-equivalence/bnf-ark`, ADR 0270); nil for any other."
  [record v]
  (cond (uri-string? (str v))                                   v
        (= marc-source/bnf-code (marc-source/organization record)) (eq/bnf-ark v)))

(defn- value-uri
  "What a `name` writes as its `@valueURI`: the first of the `authorities` of an
   agent that is a URI (ADR 0110), else the first that has one
   (`authority-uri`)."
  [record authorities]
  (or (first (filter uri-string? authorities)) (some #(authority-uri record %) authorities)))

(defn- authority-number
  "The number `v` of an authority record of `record`, after the code of the
   organization whose record it is, `(FrPBN)11907966`; nil for a URI, or when
   the record does not say whose it is."
  [record v]
  (let [n (marc-source/authority-number record v)] (when (and n (str/starts-with? n "(") (not (uri-string? v))) n)))

(defn- name-identifiers
  "The `nameIdentifier` of each id of an agent (ADR 0110), and, of type `local`,
   of each authority record of it that only a number names."
  [record ids authorities]
  (str (apply str (for [v (distinct ids)] (str "<nameIdentifier>" (xml-escape v) "</nameIdentifier>")))
       (apply str (for [v (distinct authorities) :let [n (authority-number record v)] :when n]
                    (str "<nameIdentifier type=\"local\">" (xml-escape n) "</nameIdentifier>")))))

(defn- name-type
  "The `@type` of the `name` of an agent read from mention `m` of `record`:
   the kind its source states (ADR 0118), a person `personal`, a family
   `family`, a meeting `conference`, another group `corporate`; nil when it
   states none."
  [record m]
  (case (:kind m)
    :person "personal"
    :family "family"
    :group  (if (mentions/meeting? record m) "conference" "corporate")
    nil))

(def ^:private date-events
  "The events of a date (`:canon/role`) MODS writes as an `originInfo` of
   that `eventType` with a `dateOther` (ADR 0120); any other date is the
   date of issue."
  #{:production :distribution :manufacture})

(defn- date-elements
  "`[open close value]` for each of `record`'s dates: the date of a
   production, distribution or manufacture an `originInfo` of that
   `eventType` with its `dateOther`, as the LoC writes a MARC 264 of second
   indicator 0, 2 or 3; the date of the creation a `dateCreated`, and a
   date of no stated event a `dateOther` of no type (ADR 0128); a
   publication's the `dateIssued` (`open`/`close`)."
  [record open close]
  (for [{v :value e :coord} (qualified/values record :canon/date :canon/role)]
    (cond
      (date-events e)      [(str "<originInfo eventType=\"" (name e) "\"><dateOther type=\"" (name e) "\">") "</dateOther></originInfo>" v]
      (= :creation e)      ["<originInfo><dateCreated>" "</dateCreated></originInfo>" v]
      (= :unspecified e)   ["<originInfo><dateOther>" "</dateOther></originInfo>" v]
      :else                [open close v])))

(defn- agent-elements
  "`[open close value]` for each of `record`'s agents, by the role MODS
   writes it in (`agents/written-role`): a publisher is
   `originInfo/publisher`, a creator a `name` with the role term `creator`,
   every other agent a bare `name` (`open`/`close`); a `name` carries a role
   term per MARC relator code of its agent (ADR 0109), the first of its
   authorities that is a URI as its `@valueURI` and a `nameIdentifier` per
   id (ADR 0110). One element per name, kind, role and relators written: a
   name credited as creator and contributor is a creator's `<name>` and a
   bare one. A `name` states the kind its source states (`name-type`). A provider of a digital surrogate is not written
   (`export-coverage/provider-losses`)."
  [record open close]
  (let [of (mentions/mention-finder record) dates (credits/life-dates record)]
    (distinct
     (for [{nm :name role :role rels :relators as :authorities is :ids :as o} (agents/occurrences record)
           :when (and (not= :provider role) (agents/written? o))
           :let [m    (of o)
                 type (name-type record m)
                 life (when-let [t (:text (dates o))] (str "<namePart type=\"date\">" (xml-escape t) "</namePart>"))
                 tail (str (relator-roles rels) (name-identifiers record is as) "</name>")
                 close (str/replace close "</name>" (str life "</name>"))
                 open (str/replace open "<name>" (str "<name" (attr "type" type) (attr "valueURI" (value-uri record as)) ">"))]]
       (case (agents/written-role o)
         :publisher ["<originInfo><publisher>" "</publisher></originInfo>" nm]
         :creator   [open (str/replace close "</name>" (str creator-role tail)) nm]
         [open (str/replace close "</name>" tail) nm])))))

(defn- id-losses
  "One `:dropped` export loss per identifier of an agent MODS does not
   write: a publisher's (`originInfo/publisher` has none), a provider's
   (not written), an authority that is no URI, or past the first URI (a
   `name` has one `@valueURI`; ADR 0110)."
  [record]
  (distinct
   (for [{nm :name role :role as :authorities is :ids :as o} (agents/occurrences record)
         :let [none (if (agents/written? o)
                      (case role :publisher "a MODS publisher has none" :provider "the provider is not written" nil)
                      "its agent is a copy's, and is not written")]
         [p v why] (concat (for [v (distinct as)
                                 :when (or none (not (or (= v (value-uri record as)) (authority-number record v))))]
                             [:canon/agent-authority v (cond none none
                                                             (uri-string? v) "a name has one @valueURI"
                                                             :else "it is the number of a record of no stated organization, and no URI")])
                           (for [v (distinct is) :when none]
                             [:canon/agent-id v none]))]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
               :cause :inexpressible :value v :aspect :qualifier
               :message (str "identifier " (pr-str v) " of " (pr-str nm) " is not written: " why)}))))

(defn- relator-losses
  "One `:dropped` export loss per relator of an agent MODS does not write: a
   publisher's (`originInfo/publisher` has no role), or a code of another
   scheme than MARC's (ADR 0109)."
  [record]
  (distinct
   (for [{nm :name role :role rels :relators :as o} (agents/occurrences record)
         c (distinct rels)
         :let [said? (or (marc-relator? c) (credits/function-label c) (own-code c))]
         :when (or (= :publisher role) (= :provider role) (not said?) (not (agents/written? o)))]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/relator
               :cause (if (marc-relator? c) :inexpressible :unimplemented) :value c :aspect :qualifier
               :message (str "relator " (pr-str c) " of " (pr-str nm) " is not written: "
                             (cond (not (agents/written? o)) "its agent is a copy's, and is not written"
                                   said?                     "a MODS publisher has no role"
                                   :else                     "it is no MARC relator code, and its list gives it no name"))}))))

(def digital-reproduction
  "The `displayLabel` of an `accessCondition` whose rights hold for the digital
   reproduction only (`:canon/rights-scope :digital-surrogate`); the importer
   reads it back as that scope."
  "digital reproduction")

(defn- rights-elements
  "`[open close value]` for each rights statement: a use-and-reproduction
   `accessCondition`, labelled `digital reproduction` when it is the digital
   surrogate's."
  [record open close]
  (for [o (qualified/occurrences record :canon/rights [:canon/rights-scope])]
    (if (:canon/rights-scope o)
      [(str "<accessCondition type=\"use and reproduction\" displayLabel=\"" digital-reproduction "\">") close (:value o)]
      [open close (:value o)])))

(def ^:private subject-kind->part
  "The `subject` child that names a subject of a kind; MODS has none for an
   event, written as a `topic`."
  {:person    ["<name type=\"personal\"><namePart>" "</namePart></name>"]
   :family    ["<name type=\"family\"><namePart>" "</namePart></name>"]
   :corporate ["<name type=\"corporate\"><namePart>" "</namePart></name>"]
   :meeting   ["<name type=\"conference\"><namePart>" "</namePart></name>"]
   :work      ["<titleInfo><title>" "</title></titleInfo>"]
   :place     ["<geographic>" "</geographic>"]
   :period    ["<temporal>" "</temporal>"]
   :genre     ["<genre>" "</genre>"]
   :topic     ["<topic>" "</topic>"]})

(def ^:private subdivision-part
  {:topic ["<topic>" "</topic>"] :place ["<geographic>" "</geographic>"]
   :period ["<temporal>" "</temporal>"] :form ["<genre>" "</genre>"]})

(defn- subject-uri
  "The IRI of the authority record the id `v` of a subject of `record` names
   (`authority-uri`), or nil."
  [record v]
  (or (subjects/iri-id {:id v}) (when (string? v) (let [u (authority-uri record v)] (when (not= u v) u)))))

(defn- subject-element
  "The MODS element for subject `s` of `record` (`subjects/occurrences`): one of
   relation `:form` is a top-level `genre` holding its heading; any other a
   `subject` whose first child names it by kind and whose following
   children are its subdivisions; its language `@lang`, its scheme
   `@authority`, its id `@valueURI` when a URI is known of it (`subject-uri`), and so the id of each element on the element's own child. An index
   term is a `subject` too, as the Library of Congress maps an 653, but a code
   of a trade list, which is no topic, a `note`."
  [record {:keys [heading kind relation scheme lang subdivisions element-ids] :as s}]
  (let [uri   (fn [open n] (if-let [u (subject-uri record (get element-ids n))] (str/replace-first open ">" (str (attr "valueURI" u) ">")) open))
        attrs (str (attr "lang" lang) (attr "authority" scheme) (attr "valueURI" (subject-uri record (:id s))))]
    (cond
      (= :form relation) (str "  <genre" attrs ">" (xml-escape heading) "</genre>")
      (subjects/trade-code? s) (str "  <note type=\"index term\">" (xml-escape heading) "</note>")
      :else
      (str "  <subject" attrs ">"
           (let [[o c] (subject-kind->part kind (:topic subject-kind->part))] (str (uri o 0) (xml-escape (subjects/main-part s)) c))
           (apply str (for [{k :kind t :text n :order} subdivisions :let [[o c] (subdivision-part k)]] (str (uri o n) (xml-escape t) c)))
           "</subject>"))))

(defn- subject-read-back
  "Subject `s` as a MODS re-import reads its element back (`subject-element`):
   a `genre` its heading whole, with no subdivision; an event a topic; an
   index term what the resource is about; no indexing source; an id only when
   it has a URI."
  [record {:keys [kind relation] :as s}]
  (let [s (assoc s :source nil :id (when (subject-uri record (:id s)) (:id s)) :element-ids (into {} (filter #(subject-uri record (val %))) (:element-ids s)))]
    (if (= :form relation)
      (assoc s :kind :genre :subdivisions [] :element-ids {})
      (assoc s :relation :about :kind (if (subject-kind->part kind) kind :topic)))))

(def ^:private number-types
  "The `identifier/@type` of a publisher's number, by the first indicator of
   the MARC 21 028 or UNIMARC 071 it was read from, in the terms of the Library
   of Congress's mapping."
  {"0" "issue number" "1" "matrix number" "2" "music plate" "3" "music publisher" "4" "videorecording identifier"})

(defn- marc-source? [{:keys [locator]}] (boolean (re-matches #"\d{3}" (str (:tag locator)))))

(defn- identifier-elements
  "`[open close value]` for each of `record`'s identifiers, with the `@type`
   its MARC field states (`identifiers/occurrences`); one of no stated kind,
   the record's own number, or of another source than MARC has none. One that
   has not the form of its kind is of that type and `@invalid`; what its source
   says it is the number of (a binding, a container) is its `@displayLabel`.
   The number of a part of the resource is in a `relatedItem` of type
   `constituent`, whose `part` says which: a top-level `identifier` is the
   resource's own."
  [record open close]
  (let [fmt (marc-fields/source-format record)]
    (for [{:keys [value kind misfit qualifier qualifies part? locator] :as i} (remove :none? (identifiers/occurrences record))
          :let [type  (when (marc-source? i)
                        (case (or kind misfit)
                          (:isbn :issn :ismn :isrc :ean :lccn) (name (or kind misfit))
                          :publisher-number              (number-types (identifiers/number-type fmt locator))
                          nil))
                part? (and part? (marc-source? i))
                attrs (str (attr "type" type) (when (and type misfit) (attr "invalid" "yes"))
                           (when (and (seq qualifies) (not part?)) (attr "displayLabel" qualifier)))]]
      (if part?
        [(str "<relatedItem type=\"constituent\">" (wrap "part" "" [(el "text" qualifier)]) "<identifier" attrs ">") "</identifier></relatedItem>" value]
        [(str/replace open "<identifier>" (str "<identifier" attrs ">")) close value]))))

(defn- written-dates
  "The facts of the life dates `agent-elements` writes."
  [record]
  (let [dates (credits/life-dates record)]
    (mapcat (comp :facts dates) (remove #(or (#{:publisher :provider} (agents/written-role %)) (not (agents/written? %))) (agents/occurrences record)))))

(defn- qualifier-written
  "`losses` of `record` without those of the qualifiers its identifiers are
   written with (`identifier-elements`) and of the dates of its agents."
  [record losses]
  (credits/without-told losses (into (into #{} (comp (remove :none?) (mapcat :qualifies)) (identifiers/occurrences record))
                                     (written-dates record))))

(defn- url-losses
  "One `:dropped` loss per digital object of `record` that is no URI."
  [record]
  (for [v (distinct (canon-literals record :canon/digital-object)) :when (not (web-address? v))]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/digital-object :cause :inexpressible :value v
              :message (str (pr-str v) " is no URI, which a MODS url is: not written")})))

(defn- resource-type-elements
  "A `typeOfResource` for each content the record codes."
  [record]
  (for [v (content/type-names record)] (str "  " (el "typeOfResource" "" v))))

(defn- beside
  "The statements `ss`, a title the cataloguer made marked `:beside?` when another
   is the resource's own."
  [ss]
  (let [own? (fn [s] (and (= :title (:area s)) (not (statements/supplied? s)) (some (comp #{:proper} :kind) (:parts s))))]
    (if (some own? ss) (map #(cond-> % (and (= :title (:area %)) (statements/supplied? %)) (assoc :beside? true)) ss) ss)))

(defn- aside-element
  "The element of what `record` says of its resource in words
   (`palomar.plugins.asides`): a trade mark or a label, a `note` of that type;
   the agent of a copy, a `note` of the copy (`copyInformation`), of the type the
   Library of Congress gives its history; a number its source says is wrong, an
   `identifier` of its type and `@invalid`."
  [{:keys [kind text relators number]}]
  (case kind
    :provenance   (copy-note (case (first relators) "fmo" "ownership" "dnr" "acquisition" nil) text)
    :wrong-number (el "identifier" (str (attr "type" (name (:kind number))) (attr "invalid" "yes") (attr "displayLabel" (:qualifier number))) (:value number))
    (el "note" " type=\"trade mark\"" text)))

(defn ->mods-xml
  "Render `record`'s canonical content as a MODS v3 `<mods>` document, or `nil` if
   it carries nothing exportable. `recordInfo/recordIdentifier` comes from `:source`
   (the original record id) for an id-stable round-trip. An element of `<mods>` is
   written once (ADR 0313)."
  [record]
  (let [rid   (record-id/source-identifier record)
        ;; what a statement says is written from it, in its own elements
        said  (mapcat (partial statement-elements (code-names/catalogue-language record)) (beside (sort-by #(not= :title (:area %)) (placed record))))
        record (se/uncovered record)
        body  (for [[p open close] canon->mods
                    [open close v] (case p
                                     :canon/identifier (identifier-elements record open close)
                                     :canon/digital-object (for [v (canon-literals record p) :when (web-address? v)] [open close v])
                                     :canon/agent (agent-elements record open close)
                                     :canon/date  (date-elements record open close)
                                     :canon/note  (note-elements record open close)
                                     :canon/uniform-title (uniform-title-elements record open close)
                                     :canon/rights (rights-elements record open close)
                                     (for [v (canon-literals record p)] [open close v]))]
                (element-line open close v))
        marks (for [a (asides/occurrences record :mods)] (str "  " (aside-element a)))
        lines (cond-> (-> (mapv #(str "  " %) said) (into body) (into (resource-type-elements record)) (into marks) (into (map (partial subject-element record)) (subjects/occurrences record)))
                rid (conj (element-line "<recordInfo><recordIdentifier>"
                                        "</recordIdentifier></recordInfo>" rid)))]
    (when (seq lines)
      (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.7\">\n"
           (str/join "\n" (distinct lines))
           "\n</mods>"))))

;; --- loss accounting --------------------------------------------------------

(def collapsed-predicates
  "Canonical predicates several MODS elements collapse onto at import (derived from
   the mods mapping's many-to-one structure: name+publisher → agent, abstract+note
   → note, the date of each event → date). The role and the note kind bring most of them back; `export-losses`
   reports only what they do not (a `<name>`'s creator/contributor role)."
  (->> mods/mapping
       (group-by :mapping/to)
       (keep (fn [[to rules]]
               (when (> (count (distinct (map :mapping/from rules))) 1) to)))
       ;; a rights statement's scope brings its accessCondition back
       (remove #{:canon/rights})
       set))

(def ^:private mapped-natives
  "The native elements the floor carries: those the mods mapping lifts, and
   `subject` and `genre`, which the subject step lifts (ADR 0075)."
  (into #{:mods/subject :mods/genre} (map :mapping/from) mods/mapping))

(defn pivot-dropped-fields
  "Distinct native `:mods/*` predicates on `record` that no canonical mapping lifts
   — the captured-but-unmapped natives a round-trip through the floor drops
   (`:mods/subtitle`). Sorted."
  [record]
  (->> (:assertions record)
       (map :predicate)
       (filter #(= "mods" (namespace %)))
       (remove mapped-natives)
       distinct
       (sort-by str)))

(defn- role-lost-names
  "The names of the agents exported as a bare `<name>` whose stated role was
   contributor — the one agent distinction this export does not carry. Each
   is reported by its name: a role written for no other name is lost."
  [record]
  (distinct (keep #(when (= :contributor (:role %)) (:name %)) (agents/occurrences record))))

(def ^:private written-canon
  "The canonical fields and coords the MODS export writes (`canon->mods`; the role
   picks name vs originInfo/publisher; a subject and its coords,
   `subject-element`, whose read-back reports what an element does not carry)."
  (into #{:canon/role :canon/relator :canon/agent-authority :canon/agent-id :canon/note-kind :canon/rights-scope
          :canon/subject :canon/subject-kind :canon/subject-relation :canon/subject-scheme
          :canon/subject-id :canon/subject-element-id :canon/subject-source :canon/subject-subdivision}
        cat [se/coords (map first canon->mods)]))

(defn- unplaced-note-kinds
  "One `:dropped` loss per note kind MODS has no field for (an attribution):
   such a note is written as a general <note>, its kind is not."
  [record]
  (for [k (distinct (keep :coord (qualified/values record :canon/note :canon/note-kind)))
        :when (not (contains? note-kind->element k))]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/note-kind :cause :unimplemented
              :value k :aspect :qualifier
              :message (str "a " (name k) " note is written as a general <note>; its kind is not")})))

(defn export-losses
  "Loss for the canonical→MODS round-trip (ADR 0015): the captured-but-unmapped
   natives dropped through the floor (`:import :dropped`), the many-to-one
   collapses MODS can express but the floor cannot (`:export :under-specified`),
   and one `:export :dropped` per other predicate it does not write
   (`export-coverage/unexpressed`)."
  [record]
  (->
   (concat
    (qualifier-written record (cov/unexpressed record written-canon "mods" "MODS"))
    (se/losses record (placed record) "MODS")
    (url-losses record)
    (identifiers/unnumbered-losses record "MODS")
    (unplaced-note-kinds record)
    (relator-losses record)
    (id-losses record)
    (subjects/unwritten-coords record "MODS" (partial subject-read-back record))
    (for [s (subjects/occurrences record) :when (subjects/trade-code? s)]
      (dx/loss {:category :under-specified :subject (:id record) :edge :export
                :source-field :canon/subject :value (:heading s) :cause :inexpressible
                :message (str "index term " (pr-str (:heading s)) " is a code of a trade list, no topic: written as a <note>, which a MODS reading takes for no subject")}))
    (subjects/name-title-losses record "MODS")
   ;; MODS has a part's number and name (`partNumber`, `partName`), written
   ;; from a statement; a title of none joins them (ADR 0151)
    (marcxml/title-part-losses (se/uncovered record) "MODS" (constantly false))
    (marcxml/uniform-title-losses record "MODS" (fn [_ loc] (when-let [ps (marcxml/uniform-title-parts loc)] (= 1 (count (remove (comp #{:part-number :part-name} first) ps))))))
    (cov/provider-losses record "MODS")
    (cov/occurrence-losses record "MODS")
    (cov/role-losses record "MODS")
    (cov/copy-agent-losses record "MODS")
    (for [f (pivot-dropped-fields record)]
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :import
                :source-field f
                :cause        :unimplemented
                :message      (str (name f) " captured natively but not lifted to the floor — dropped on a pivot round-trip")}))
    (for [nm (role-lost-names record)]
      (dx/loss {:category     :under-specified
                :subject      (:id record)
                :edge         :export
                :source-field :canon/agent
                :value        nm
                :aspect       :qualifier
                :cause        :unimplemented
                :message      "contributor role not carried by MODS <name> on export"}))
    (for [p (sort-by str collapsed-predicates)
          :when (and (not= :canon/agent p) (not= :canon/note p) (not= :canon/date p) ; the role or kind brings the element back
                     (seq (canon-literals record p)))]
      (dx/loss {:category     :under-specified
                :subject      (:id record)
                :edge         :export
                :source-field p
                :aspect       :granularity
                :cause        :unimplemented
                :message      (str (name p) " collapsed several MODS elements at import; the original element is not recoverable")})))
   ;; what is said in words
   (asides/without-said record :mods)))

(defn exporter
  "ADR 0007 exporter: render the canonical view of `records` as MODS v3 XML and
   report the round-trip loss (ADR 0015).
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep ->mods-xml) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
