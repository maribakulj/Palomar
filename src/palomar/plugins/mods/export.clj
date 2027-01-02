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
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [palomar.agent-equivalence :as eq]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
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

(defn- attr-escape [s] (str/replace (xml-escape s) "\"" "&quot;"))

;; --- elements that name the facts they write -----------------------------------
;;
;; An element is `{:tag :attrs [[name value facts] …] :content [child …]}`, a
;; child an element or a text, `{:text :facts}`. The document (`render`) and
;; the ledger (`leaves`) are both read off it (ADR 0168, 0300).

(defn- el
  "An element `tag` of `attrs` (`[name value]`, or `[name value facts]` for
   one that holds a value of the record; one of no value is none) and children."
  [tag attrs & content]
  {:tag tag :attrs (vec (filter second attrs)) :content (vec (remove nil? content))})

(defn- wrap
  "An element `tag` of `attrs` and `children`, or nil when it has no child."
  [tag attrs children]
  (when (seq (remove nil? children)) (apply el tag attrs children)))

(defn- txt
  "The text `v`, which writes `facts`."
  [v facts]
  {:text v :facts (vec facts)})

(defn- render [{:keys [tag attrs content text]}]
  (if tag
    (str "<" tag (apply str (for [[k v] attrs] (str " " k "=\"" (attr-escape v) "\""))) ">"
         (apply str (map render content)) "</" tag ">")
    (xml-escape text)))

(defn- without-facts [{:keys [tag] :as e}]
  (if tag
    (-> e (update :attrs (partial mapv #(vec (take 2 %)))) (update :content (partial mapv without-facts)))
    (dissoc e :facts)))

(defn- union-facts
  "Elements that say the same, as one that writes the facts of each."
  [[e :as es]]
  (if (:tag e)
    (assoc e
           :attrs (apply mapv (fn [& as] [(ffirst as) (second (first as)) (when (some #(nth % 2 nil) as) (vec (distinct (mapcat #(nth % 2 nil) as))))]) (map :attrs es))
           :content (if (seq (:content e)) (apply mapv (fn [& cs] (union-facts cs)) (map :content es)) []))
    (assoc e :facts (vec (distinct (mapcat :facts es))))))

(defn- merge-same
  "`elements` without the ones that say what an earlier one says: the one
   written writes the facts of both."
  [elements]
  (let [same (group-by without-facts elements)]
    (for [k (distinct (map without-facts elements))] (union-facts (same k)))))

(defn- leaves
  "The attributes that hold a value and the texts of element `e`, in document
   order, `[code value facts]`: a code is the path from the top-level element
   (`role/roleTerm`, `@valueURI`; `.`, its own text)."
  ([e] (leaves nil e))
  ([path {:keys [attrs content]}]
   (let [at (fn [x] (if path (str path "/" x) x))]
     (concat (for [[k v facts] attrs :when facts] [(at (str "@" k)) v facts])
             (mapcat #(if (:tag %) (leaves (at (:tag %)) %) [[(or path ".") (:text %) (:facts %)]]) content)))))

(defn- canon-literals
  "Record floor literal values for canonical `pred` (string assertions), each
   with its fact. The MODS mapping is flat at the floor, so these are
   record-level."
  [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map (juxt :value #(vector (ledger/fact %))))))

(defn- literal-elements [record pred f]
  (for [[v facts] (canon-literals record pred)] (f (txt v facts))))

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

(defn- web-address?
  "Whether `v` is an absolute URI, which a `location/url` is (`xs:anyURI`)."
  [v]
  (boolean (and (re-matches #"[A-Za-z][A-Za-z0-9+.\-]*:\S+" v)
                (try (.isAbsolute (java.net.URI. v)) (catch java.net.URISyntaxException _ (re-matches #"(?i)(https?|ftp)://[^\s<>\"{}|\\^`]+" v))))))

(defn- part-text
  "The text `v` of part `p` of statement `s`."
  [s p v]
  (txt v [(se/part-fact s p)]))

(defn- composed
  "The parts `ps` of statement `s`, of `area`, as one ISBD text
   (`statement-export/compose`), or nil."
  [area s ps]
  (when-let [t (se/compose area ps)] (txt t (map #(se/part-fact s %) ps))))

(defn- nonfiling
  "How many characters of the title proper `text` read from the field of
   `locator` do not file: what the BnF's mark says (`:filing`), or the second
   indicator of a MARC 21 245. Zero when it says none, or cuts a word."
  [{:keys [filing tag ind2]} text]
  (let [n (or filing (when (and (= "245" tag) (nil? filing) (re-matches #"[1-9]" (str ind2))) (parse-long ind2)) 0)]
    (if (and (< 0 n (count text)) (re-find #"[\s'’\-\[(\"«]$" (subs text 0 n))) n 0)))

(defn- title-info
  "The `titleInfo` of the title parts `ps` of one title of statement `s`;
   `skip` characters of the first do not file, and are its `nonSort`.
   `supplied?` says that the cataloguer made it, and not the resource;
   `beside?` that the resource bears another, to which this one is an
   alternative."
  [s ps skip supplied? beside?]
  (wrap "titleInfo" [["type" (cond (= :parallel (:as (first ps))) "translated" beside? "alternative")] ["supplied" (when supplied? "yes")]]
        (apply concat
               (for [[i {:keys [at text] :as p}] (map-indexed vector ps)
                     :let [t (se/unmarked text) n (if (and (zero? i) (= "title" at)) skip 0)]]
                 [(when (pos? n) (el "nonSort" nil (part-text s p (subs t 0 n))))
                  (el at nil (part-text s p (subs t n)))]))))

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
                 [(title-info s ps (skip ps) (or (statements/supplied? s) (boolean (re-matches #"\[[^\[\]]*\]" (str (:text (first ps)))))) beside?)
                  (some->> (composed :title s (filter #(= "note" (:at %)) g)) (el "note" [["type" "statement of responsibility"]]))]))
             (se/title-groups s))
     (for [p (se/written s "form")]
       ;; the general material designation is a term of the cataloguing rules MARC 21's 245 $h follows
       (wrap "physicalDescription" nil
             [(el "form" [["authority" (when (= "h" (some (fn [[c v]] (when (= v (:text p)) c)) (:subfields locator))) "gmd")]]
                  (part-text s p (se/unmarked (:text p))))])))))

(def ^:private origin-dates
  "What a publication statement states (`statement-export/nature`) -> the
   `eventType` of its `originInfo` and the tag and attributes of its date
   (ADR 0120, 0128, 0136)."
  {nil           [nil "dateIssued" nil]
   :publication  ["publication" "dateIssued" nil]
   :production   ["production" "dateOther" [["type" "production"]]]
   :creation     ["production" "dateCreated" nil]
   :distribution ["distribution" "dateOther" [["type" "distribution"]]]
   :manufacture  ["manufacture" "dateOther" [["type" "manufacture"]]]
   :copyright    ["copyright" "copyrightDate" nil]
   :unspecified  [nil "dateOther" nil]})

(defn- origin-info
  "The `originInfo` of the parts `ps`, in order, of statement `s`, of `event`."
  [event s ps]
  (let [[event-type date-tag date-attrs] (origin-dates event)]
    (wrap "originInfo" [["eventType" event-type]]
          (for [{:keys [at text] :as p} ps]
            (case at
              "place"     (wrap "place" nil [(el "placeTerm" [["type" "text"]] (part-text s p (se/unmarked text)))])
              "publisher" (el "publisher" nil (part-text s p (se/unmarked text)))
              "date"      (el date-tag date-attrs (part-text s p text)))))))

(defn- coded-origin
  "The `originInfo` of a coded date: a date of no stated event, or that of the
   performance the record describes, by its `type`, in its machine form when its
   year is known whole, its two years the ends of a period."
  [s]
  (let [ps (se/written s "date" "performance date")]
    (wrap "originInfo" nil
          (for [[p point] (map vector ps ["start" "end"])]
            (el "dateOther" [["type" (when (= "performance date" (:at p)) "performance")]
                             ["encoding" (when (re-matches #"\d{4}" (:text p)) "w3cdtf")]
                             ["point" (when (next ps) point)]]
                (part-text s p (:text p)))))))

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
      (wrap "subject" nil
            [(wrap "cartographics" nil
                   (for [{:keys [at text] :as p} (sort-by #(.indexOf ^java.util.List ["scale" "projection" "coordinates"] (:at %)) g)]
                     (el at nil (part-text s p (se/unmarked text)))))]))))

(defn- issn-element
  "The `identifier` of a related item's ISSN, the part `p` of statement `s`, of
   that type when it has the form of one."
  [s {:keys [text] :as p}]
  (let [v (se/unmarked text)]
    (el "identifier" [["type" (when (re-matches #"\d{4}-?\d{3}[\dXx]" v) "issn")]] (part-text s p v))))

(defn- host-element
  "The `relatedItem` of the publication a host statement says the resource is
   a part of: its title, the number the resource has in it, its ISSN."
  [s]
  (wrap "relatedItem" [["type" "host"]]
        (for [{:keys [at text] :as p} (se/written s)]
          (case at
            "title"      (wrap "titleInfo" nil [(el "title" nil (part-text s p (se/unmarked text)))])
            "part"       (wrap "part" nil [(el "text" nil (part-text s p text))])
            "identifier" (issn-element s p)))))

(defn- series-element
  "The `relatedItem` of a series statement, or of the heading of a series."
  [s]
  (let [ps     (se/written s "title" "subTitle" "partNumber" "partName")
        groups (reduce (fn [acc p] (if (or (empty? acc) (= "title" (:at p))) (conj acc [p]) (conj (pop acc) (conj (peek acc) p)))) [] ps)]
    (wrap "relatedItem" [["type" "series"]]
          (concat (for [g groups] (title-info s (map #(assoc % :as (:kind %)) g) 0 false false))
                  [(some->> (composed :series s (se/written s "note")) (el "note" [["type" "statement of responsibility"]]))]
                  (for [p (se/written s "identifier")] (issn-element s p))))))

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
        title? (fn [p] (or whole? (= "title" (:at p))))
        label  (seq (se/written s "displayLabel"))]
    (wrap "titleInfo"
          [["type" (case event :abbreviated "abbreviated" :parallel "translated" "alternative")]
           ["otherType" (when-not (= :parallel event) (statements/event-label :variant event))]
           ["displayLabel" (when label (str/join " ; " (map :text label))) (map (partial se/part-fact s) label)]]
          (cons (some->> (composed :variant s (filter title? ps)) (el "title" nil))
                (for [{:keys [at text] :as p} (remove title? ps)] (el at nil (part-text s p (se/unmarked text))))))))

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
        of    (fn [at] (se/written s at))
        whole (fn [tag attrs p] (el tag attrs (part-text s p (:text p))))]
    (wrap "relatedItem" [["type" type] ["otherType" (when-not type label)] ["displayLabel" label]]
          (concat [(wrap "titleInfo" nil (concat (for [p (of "title")] (el "title" nil (part-text s p (se/unmarked (:text p)))))
                                                 (for [p (of "subTitle")] (whole "subTitle" nil p))))]
                  (for [p (of "date")] (el "originInfo" nil (whole "dateIssued" nil p)))
                  [(some->> (composed :related s (of "venue")) (el "note" [["type" "venue"]]))]
                  (for [{:keys [kind] :as p} (of "identifier")]
                    (case kind :issn (issn-element s p) :isbn (whole "identifier" [["type" "isbn"]] p) (whole "identifier" nil p)))
                  [(wrap "location" nil (concat (for [p (of "physicalLocation")] (whole "physicalLocation" nil p))
                                                (for [p (of "url")] (whole "url" nil p))))]
                  (for [p (of "part")] (el "part" nil (whole "text" nil p)))))))

(defn- classification-element
  "The `classification` of a class mark, by its scheme: a MARC code of it as its
   `@authority`, or its name, the source's or its field's, as its
   `@displayLabel`."
  [{:keys [event] :as s}]
  (let [marks (se/written s "classification")]
    (for [p marks
          :let [next-mark (some #(when (< (:order p) (:order %)) (:order %)) marks)
                ;; the one of the field is every mark's; of several, each is the one
                ;; of the mark before it
                attr (fn [nm at]
                       (let [qs (se/written s at)
                             q  (if (next qs) (first (filter #(< (:order p) (:order %) (or next-mark Long/MAX_VALUE)) qs)) (first qs))]
                         (when q [nm (:text q) [(se/part-fact s q)]])))]]
      (el "classification"
          [["authority" (case event :dewey "ddc" :udc "udc" nil)]
           (attr "edition" "edition")
           (when-not (#{:dewey :udc} event)
             (or (attr "displayLabel" "scheme") ["displayLabel" (statements/event-label :classification event) []]))]
          (part-text s p (:text p))))))

(defn- other-list?
  "Whether the language field at `locator` takes its codes of another list than
   ISO 639-2, which it names (MARC 21 041 `$2`)."
  [{:keys [ind2 subfields]}]
  (boolean (and (= "7" ind2) (some #(= "2" (first %)) subfields))))

(defn- language-element
  "The `language` of the code the part `p` of statement `s` is, of the
   `objectPart` its kind says; the code's list is ISO 639-2/B unless the field
   names another (`$2`)."
  [{:keys [locator] :as s} {:keys [kind text] :as p}]
  (let [other? (other-list? locator)]
    (wrap "language" [["objectPart" (object-parts kind)]]
          [(el "languageTerm" [["type" "code"] ["authority" (when-not other? "iso639-2b")]] (part-text s p text))])))

(def country-label
  "The `displayLabel` of the note of the country a performance's record codes,
   in the words the formats define that code by."
  "Country of publication or production")

(defn- statement-elements
  "The MODS elements of statement `s` (`statement-export/placed`), a country in a note by
   its name in `lang`."
  [lang {:keys [area] :as s}]
  (remove nil?
          (case area
            :title       (title-elements s)
            :publication (for [ps (se/publisher-groups s)] (origin-info (se/nature s (first ps)) s ps))
            :performance [(some->> (se/performance-text s) (#(txt % (map (partial se/part-fact s) (se/written s)))) (el "note" [["type" "venue"]]))]
            :coded-date  [(coded-origin s)]
            :edition     (when-let [t (composed area s (se/written s))]
                           [(if (seq (se/written s "version"))
                              (el "note" [["type" "version identification"]] t)
                              (el "originInfo" nil (el "edition" nil t)))])
            :country     (for [p (se/written s)]
                           (if (= "country note" (:at p))
                             (el "note" [["displayLabel" country-label]] (part-text s p (or (code-names/country (:text p) lang) (:text p))))
                             (el "originInfo" nil
                                 (el "place" nil
                                     (el "placeTerm" [["type" "code"] ["authority" (if (= :marc (:kind p)) "marccountry" "iso3166")]] (part-text s p (:text p)))))))
            :material    (concat (cartographics s)
                                 (for [at ["form" "note"] p (se/written s at)]
                                   (el "physicalDescription" nil (el at nil (part-text s p (:text p))))))
            :numbering   [(some->> (composed area s (se/written s)) (el "note" [["type" "date/sequential designation"]]))]
            :physical    [(some->> (composed area s (se/written s)) (el "extent" nil) (el "physicalDescription" nil))]
            (:series :series-entry) [(series-element s)]
            :host        [(host-element s)]
            :variant     [(variant-element s)]
            :related     [(related-element s)]
            :classification (classification-element s)
            ;; of the text it was translated from, which is another resource
            :language    (for [p (se/written s)]
                           (case (:at p)
                             "original"     (el "relatedItem" [["type" "original"]] (language-element s p))
                             "intermediate" (el "relatedItem" [["otherType" "intermediate translation"]] (language-element s p))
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

(defn- beside
  "The statements `ss`, a title the cataloguer made marked `:beside?` when another
   is the resource's own."
  [ss]
  (let [own? (fn [s] (and (= :title (:area s)) (not (statements/supplied? s)) (some (comp #{:proper} :kind) (:parts s))))]
    (if (some own? ss) (map #(cond-> % (and (= :title (:area %)) (statements/supplied? %)) (assoc :beside? true)) ss) ss)))

(defn- uniform-title-elements
  "An element for each of `record`'s uniform titles: the number and the
   name of a part in `partNumber` and `partName`, as the Library of Congress maps
   a 240 `$n` and `$p`, and every other element of the access point in the
   `title`; the access point whole when its source does not tell them apart."
  [record]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))]
    (merge-same
     (for [a (:assertions record) :when (and (= :canon/uniform-title (:predicate a)) (string? (:value a)))
           :let [ps   (some marcxml/uniform-title-parts (keep frags (keep :fragment (model/evidence-of a))))
                 t    (fn [v] (txt v [(ledger/fact a)]))
                 part (fn [k tag] (for [[kind v] ps :when (= k kind)] (el tag nil (t v))))]]
       (apply el "titleInfo" [["type" "uniform"]]
              (if (= :title (ffirst ps))
                (cons (el "title" nil (t (str/join ". " (map second (remove (comp #{:part-number :part-name} first) ps)))))
                      (concat (part :part-number "partNumber") (part :part-name "partName")))
                [(el "title" nil (t (:value a)))]))))))

(defn- copy-note
  "A note of one copy, of `type`, its text `t`."
  [type t]
  (el "location" nil (el "holdingSimple" nil (el "copyInformation" nil (el "note" [["type" type]] t)))))

(def ^:private note-kind->element
  "The MODS element of a note of a known `:canon/note-kind`, a function of its
   text; a general note is `<note>`."
  (let [typed (fn [type] (fn [t] (el "note" [["type" type]] t)))]
    {:abstract            (fn [t] (el "abstract" nil t))
     :contents            (fn [t] (el "tableOfContents" nil t))
     :credits             (typed "performers")
     :production-credits  (typed "creation/production credits")
     :bibliography        (typed "bibliography")
     :thesis              (typed "thesis")
     :frequency           (fn [t] (el "originInfo" nil (el "frequency" nil t)))
     :audience            (fn [t] (el "targetAudience" nil t))
     :system-requirements (typed "system details")
     :access              (fn [t] (el "accessCondition" [["type" "restriction on access"]] t))
     ;; what the library holds of it
     :holding             (fn [t] (copy-note nil t))}))

(defn- note-elements
  "An element for each of `record`'s notes, by `:canon/note-kind`; an abstract that is
   a review (`marcxml/review?`) is labelled one, as the Library of Congress maps a 520."
  [record]
  (let [fmt     (mentions/source-format record)
        fields  (into {} (map (juxt :id :locator)) (:fragments record))
        reviews (into #{} (for [a (:assertions record)
                                :when (and (= :canon/note (:predicate a)) (some #(marcxml/review? fmt (fields %)) (keep :fragment (model/evidence-of a))))]
                            (:subject a)))]
    (for [{:keys [value coord] :as o} (qualified/values record :canon/note :canon/note-kind)
          :let [t (txt value [[(qualified/subject o) :canon/note value]])]]
      (if (and (= :abstract coord) (reviews (qualified/subject o)))
        (el "abstract" [["displayLabel" "Review"]] t)
        ((get note-kind->element coord (partial el "note" nil)) t)))))

(defn- subject-facts
  "The fact of `predicate` and `value` on the subject of agent occurrence `o`."
  [o predicate value]
  [[(agents/subject o) predicate value]])

(defn- creator-role
  "The role a creator's `<name>` is written with: the MARC relator term the
   importer, and the Library of Congress MODS → DC stylesheet, read as the
   creator."
  [o]
  (el "role" nil (el "roleTerm" [["type" "text"] ["authority" "marcrelator"]]
                     (txt "creator" (subject-facts o :canon/agent (:name o))))))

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
  {"intermarc" [["authority" "intermarc"] ["authorityURI" "http://data.bnf.fr/vocabulary/roles/"]] "unimarc" [["authority" "unimarc"]]})

(defn- relator-roles
  "The role terms of the functions of agent occurrence `o`: a MARC relator code
   (ADR 0109); the name its source's own list gives a function no MARC relator
   is known for (`credits/function-label`); or the code itself, of the list it
   is a code of, when that list names it nowhere Palomar reads."
  [o]
  (for [c (distinct (:relators o))
        :let [[attrs v] (if (marc-relator? c)
                          [[["type" "code"] ["authority" "marcrelator"]] c]
                          (if-let [label (credits/function-label c)]
                            [[["type" "text"]] label]
                            (when-let [[scheme code] (own-code c)] [(cons ["type" "code"] (role-lists scheme)) code])))]
        :when v]
    (el "role" nil (el "roleTerm" attrs (txt v (subject-facts o :canon/relator c))))))

(defn- uri-string? [v] (boolean (re-matches #"(?i)https?://\S+" v)))

(defn- authority-uri
  "The URI of the authority record of `record`'s source that `v` names: `v`
   itself when it is one; the ARK of the catalogue for a number of the BnF's,
   which that number gives (`agent-equivalence/bnf-ark`, ADR 0270); nil for any other."
  [record v]
  (cond (uri-string? (str v))                                   v
        (= marc-source/bnf-code (marc-source/organization record)) (eq/bnf-ark v)))

(defn- written-authority
  "The authority of an agent a `name` writes as its `@valueURI`: the first of its
   `authorities` that is a URI (ADR 0110), else the first that has one
   (`authority-uri`)."
  [record authorities]
  (or (first (filter uri-string? authorities)) (first (filter #(authority-uri record %) authorities))))

(defn- authority-number
  "The number `v` of an authority record of `record`, after the code of the
   organization whose record it is, `(FrPBN)11907966`; nil for a URI, or when
   the record does not say whose it is."
  [record v]
  (let [n (marc-source/authority-number record v)] (when (and n (str/starts-with? n "(") (not (uri-string? v))) n)))

(defn- name-identifiers
  "The `nameIdentifier` of each id of agent occurrence `o` of `record` (ADR 0110),
   and, of type `local`, of each authority record of it that only a number
   names."
  [record o]
  (concat (for [v (distinct (:ids o))] (el "nameIdentifier" nil (txt v (subject-facts o :canon/agent-id v))))
          (for [v (distinct (:authorities o)) :let [n (authority-number record v)] :when n]
            (el "nameIdentifier" [["type" "local"]] (txt n (subject-facts o :canon/agent-authority v))))))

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
  "An element for each of `record`'s dates: the date of a
   production, distribution or manufacture an `originInfo` of that
   `eventType` with its `dateOther`, as the LoC writes a MARC 264 of second
   indicator 0, 2 or 3; the date of the creation a `dateCreated`, and a
   date of no stated event a `dateOther` of no type (ADR 0128); a
   publication's the `dateIssued`."
  [record]
  (for [{v :value e :coord :as o} (qualified/values record :canon/date :canon/role)
        :let [t (txt v [[(qualified/subject o) :canon/date v]])]]
    (cond
      (date-events e)    (el "originInfo" [["eventType" (name e)]] (el "dateOther" [["type" (name e)]] t))
      (= :creation e)    (el "originInfo" nil (el "dateCreated" nil t))
      (= :unspecified e) (el "originInfo" nil (el "dateOther" nil t))
      :else              (el "originInfo" nil (el "dateIssued" nil t)))))

(defn- agent-elements
  "An element for each of `record`'s agents, by the role MODS
   writes it in (`agents/written-role`): a publisher is
   `originInfo/publisher`, a creator a `name` with the role term `creator`,
   every other agent a bare `name`; a `name` carries a role
   term per MARC relator code of its agent (ADR 0109), the first of its
   authorities that is a URI as its `@valueURI` and a `nameIdentifier` per
   id (ADR 0110), and the dates of the life its field gives
   (`credits/life-dates`). One element per name, kind, role and relators written: a
   name credited as creator and contributor is a creator's `<name>` and a
   bare one. A `name` states the kind its source states (`name-type`). A provider of a digital surrogate is not written
   (`export-coverage/provider-losses`)."
  [record]
  (let [of (mentions/mention-finder record) dates (credits/life-dates record)]
    (merge-same
     (for [{nm :name role :role as :authorities :as o} (agents/occurrences record)
           :when (and (not= :provider role) (agents/written? o))
           :let [t    (txt nm (subject-facts o :canon/agent nm))
                 a    (written-authority record as)
                 life (dates o)
                 role (agents/written-role o)]]
       (if (= :publisher role)
         (el "originInfo" nil (el "publisher" nil t))
         (apply el "name" [["type" (name-type record (of o))] ["valueURI" (when a (authority-uri record a)) (subject-facts o :canon/agent-authority a)]]
                (concat [(el "namePart" nil t)
                         (when (:text life) (el "namePart" [["type" "date"]] (txt (:text life) (:facts life))))
                         (when (= :creator role) (creator-role o))]
                        (relator-roles o)
                        (name-identifiers record o))))))))

(defn- one-per-loss
  "The losses of `[loss facts]` pairs, one per loss said, naming the facts of
   each."
  [pairs]
  (let [facts (reduce (fn [m [l fs]] (update m l (fnil into []) fs)) {} pairs)]
    (for [l (distinct (map first pairs))] (ledger/about l (facts l)))))

(defn- id-losses
  "One `:dropped` export loss per identifier of an agent MODS does not
   write: a publisher's (`originInfo/publisher` has none), a provider's
   (not written), an authority that is no URI, or past the first URI (a
   `name` has one `@valueURI`; ADR 0110)."
  [record]
  (one-per-loss
   (for [{nm :name role :role as :authorities is :ids :as o} (agents/occurrences record)
         :let [none (if (agents/written? o)
                      (case role :publisher "a MODS publisher has none" :provider "the provider is not written" nil)
                      "its agent is a copy's, and is not written")]
         [p v why] (concat (for [v (distinct as)
                                 :when (or none (not (or (= v (written-authority record as)) (authority-number record v))))]
                             [:canon/agent-authority v (cond none none
                                                             (uri-string? v) "a name has one @valueURI"
                                                             :else "it is the number of a record of no stated organization, and no URI")])
                           (for [v (distinct is) :when none]
                             [:canon/agent-id v none]))]
     [(dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
                :cause :inexpressible :value v :aspect :qualifier
                :message (str "identifier " (pr-str v) " of " (pr-str nm) " is not written: " why)})
      (subject-facts o p v)])))

(defn- relator-losses
  "One `:dropped` export loss per relator of an agent MODS does not write: a
   publisher's (`originInfo/publisher` has no role), or a code of another
   scheme than MARC's (ADR 0109)."
  [record]
  (one-per-loss
   (for [{nm :name role :role rels :relators :as o} (agents/occurrences record)
         c (distinct rels)
         :let [said? (or (marc-relator? c) (credits/function-label c) (own-code c))]
         :when (or (= :publisher role) (= :provider role) (not said?) (not (agents/written? o)))]
     [(dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/relator
                :cause (if (marc-relator? c) :inexpressible :unimplemented) :value c :aspect :qualifier
                :message (str "relator " (pr-str c) " of " (pr-str nm) " is not written: "
                              (cond (not (agents/written? o)) "its agent is a copy's, and is not written"
                                    said?                     "a MODS publisher has no role"
                                    :else                     "it is no MARC relator code, and its list gives it no name"))})
      (subject-facts o :canon/relator c)])))

(def digital-reproduction
  "The `displayLabel` of an `accessCondition` whose rights hold for the digital
   reproduction only (`:canon/rights-scope :digital-surrogate`); the importer
   reads it back as that scope."
  "digital reproduction")

(defn- rights-elements
  "An element for each rights statement: a use-and-reproduction
   `accessCondition`, labelled `digital reproduction` when it is the digital
   surrogate's."
  [record]
  (for [{v :value scope :canon/rights-scope :as o} (qualified/occurrences record :canon/rights [:canon/rights-scope])]
    (el "accessCondition" [["type" "use and reproduction"] ["displayLabel" (when scope digital-reproduction)]]
        (txt v [[(qualified/subject o) :canon/rights v]]))))

(defn- of-type [type] (fn [id t] (el "name" [["type" type] id] (el "namePart" nil t))))
(defn- in-tag [tag] (fn [id t] (el tag [id] t)))

(def ^:private subject-kind->part
  "The `subject` child that names a subject of a kind, a function of its
   `valueURI` attribute and its text; MODS has none for an event, written as a
   `topic`."
  {:person    (of-type "personal")
   :family    (of-type "family")
   :corporate (of-type "corporate")
   :meeting   (of-type "conference")
   :work      (fn [id t] (el "titleInfo" [id] (el "title" nil t)))
   :place     (in-tag "geographic")
   :period    (in-tag "temporal")
   :genre     (in-tag "genre")
   :topic     (in-tag "topic")})

(def ^:private subdivision-part
  {:topic (in-tag "topic") :place (in-tag "geographic") :period (in-tag "temporal") :form (in-tag "genre")})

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
   `@authority`, its id `@valueURI` when a URI is known of it
   (`subject-uri`), and so the id of each element on the element's own child. An index
   term is a `subject` too, as the Library of Congress maps an 653, but a code
   of a trade list, which is no topic, a `note`."
  [record {:keys [fragment heading kind relation scheme lang subdivisions element-ids] :as s}]
  (let [whole [fragment :canon/subject heading]
        id    (subject-uri record (:id s))
        attrs [["lang" lang [[fragment :canon/lang lang]]]
               ["authority" scheme [[fragment :canon/subject-scheme scheme]]]
               ["valueURI" id [[fragment :canon/subject-id (:id s)]]]]
        uri   (fn [n] (let [u (get element-ids n)]
                        ["valueURI" (subject-uri record u) [[fragment :canon/subject-element-id (model/structured {:order n :id u})]]]))]
    (cond
      (= :form relation) (el "genre" attrs (txt heading [whole]))
      (subjects/trade-code? s) (el "note" [["type" "index term"]] (txt heading [whole]))
      :else
      (apply el "subject" attrs
             ((subject-kind->part kind (:topic subject-kind->part)) (uri 0) (txt (subjects/main-part s) [whole]))
             (for [{k :kind t :text n :order :as d} subdivisions]
               ((subdivision-part k) (uri n) (txt t [whole [fragment :canon/subject-subdivision (model/structured d)]])))))))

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
  "An element for each of `record`'s identifiers, with the `@type`
   its MARC field states (`identifiers/occurrences`); one of no stated kind,
   the record's own number, or of another source than MARC has none; one that two
   fields say is two of a publisher's numbers has an element for each. One that
   has not the form of its kind is of that type and `@invalid`; what its source
   says it is the number of (a binding, a container) is its `@displayLabel`.
   The number of a part of the resource is in a `relatedItem` of type
   `constituent`, whose `part` says which: a top-level `identifier` is the
   resource's own."
  [record]
  (let [fmt (marc-fields/source-format record)]
    (for [{:keys [value kind leading misfit qualifier qualifies part? fact locator published] :as i} (remove :none? (identifiers/occurrences record))
          :let [own   (when (marc-source? i)
                        (case (or kind leading misfit)
                          (:isbn :issn :ismn :isrc :ean :lccn) (name (or kind leading misfit))
                          :publisher-number              (number-types (identifiers/number-type fmt locator))
                          nil))]
          type (distinct (cons own (keep #(number-types (identifiers/number-type fmt %)) published)))
          :let [part? (and part? (marc-source? i))
                id    (el "identifier" [["type" type] ["invalid" (when (and type misfit (= type own)) "yes")]
                                        ["displayLabel" (when (and (seq qualifies) (not part?)) qualifier) qualifies]]
                          (txt value [fact]))]]
      (if part?
        ;; a qualifier in the number's own subfield is a part of its value
        (el "relatedItem" [["type" "constituent"]] (el "part" nil (el "text" nil (txt qualifier (or (seq qualifies) [fact])))) id)
        id))))

(defn- url-losses
  "One `:dropped` loss per digital object of `record` that is no URI."
  [record]
  (one-per-loss
   (for [[v facts] (canon-literals record :canon/digital-object) :when (not (web-address? v))]
     [(dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/digital-object :cause :inexpressible :value v
                :message (str (pr-str v) " is no URI, which a MODS url is: not written")})
      facts])))

(defn- resource-type-elements
  "A `typeOfResource` for each content the record codes. It writes no fact: the
   codes are several, and the audit judges what they name."
  [record]
  (for [v (content/type-names record)] (el "typeOfResource" nil (txt v nil))))

(defn- aside-element
  "The element of what `record` says of its resource in words
   (`palomar.plugins.asides`): a trade mark or a label, a `note` of that type;
   the agent of a copy, a `note` of the copy (`copyInformation`), of the type the
   Library of Congress gives its history; a number its source says is wrong, an
   `identifier` of its type and `@invalid`."
  [{:keys [kind text relators number facts]}]
  (case kind
    :provenance   (copy-note (case (first relators) "fmo" "ownership" "dnr" "acquisition" nil) (txt text facts))
    :wrong-number (el "identifier" [["type" (name (:kind number))] ["invalid" "yes"] ["displayLabel" (:qualifier number) facts]] (txt (:value number) facts))
    (el "note" [["type" "trade mark"]] (txt text facts))))

(defn- all-elements
  "The top-level elements `record` is written with, in document order, one for
   each thing it says, also where two say the same (`elements`), and but its
   `recordInfo`. MODS is nested, so each value is in a small element tree;
   agents are placed by role (`agent-elements`), notes by kind
   (`note-elements`)."
  [record]
  (let [;; what a statement says is written from it, in its own elements
        said (mapcat (partial statement-elements (code-names/catalogue-language record)) (beside (placed record)))
        rest (se/uncovered record)]
    (concat
     said
     (literal-elements rest :canon/title #(el "titleInfo" nil (el "title" nil %)))
     (uniform-title-elements rest)
     (agent-elements rest)
     (date-elements rest)
     (identifier-elements rest)
     (note-elements rest)
     (for [[v facts] (canon-literals rest :canon/digital-object) :when (web-address? v)] (el "location" nil (el "url" nil (txt v facts))))
     (rights-elements rest)
     (resource-type-elements rest)
     (map aside-element (asides/occurrences rest :mods))
     (map (partial subject-element rest) (subjects/occurrences rest)))))

(defn- elements
  "The top-level elements of `record`'s MODS document but its `recordInfo`: each
   is written once, and writes the facts of all that say the same (ADR 0313)."
  [record]
  (merge-same (all-elements record)))

(defn- still-lost
  "`losses` of the predicates of `record` the export does not write, each
   naming only the facts no element writes after all (what an identifier is
   the number of, a subject's language), and none that names no other."
  [record losses]
  (let [source (reduce (fn [m a] (update m (ledger/fact a) (fnil into #{}) (keep :fragment (model/evidence-of a)))) {} (:assertions record))
        ;; the fields each element is written from, those of its identifier or its
        ;; agent when it has one: a value two fields give may be written for one
        from   (fn [fs]
                 (let [own (filter #(contains? #{:canon/identifier :canon/agent} (second %)) fs)]
                   (if (seq own) (into #{} (mapcat source) own) (reduce set/intersection (map #(set (source %)) fs)))))
        said   (reduce (fn [m e] (let [fs (distinct (mapcat peek (leaves e)))] (if (seq fs) (let [fr (from fs)] (reduce (fn [m f] (update m f (fnil into #{}) fr)) m fs)) m))) {} (all-elements record))
        told   (fn [f] (when-let [fr (said f)] (or (= "canon" (namespace (second f))) (every? fr (source f)))))]
    (keep (fn [l]
            (let [fs (ledger/facts-of l)]
              (if (some told fs)
                (when-let [left (seq (remove told fs))] (vary-meta l assoc ::ledger/facts (set left)))
                l)))
          losses)))

(defn ->mods-xml
  "Render `record`'s canonical content as a MODS v3 `<mods>` document, or `nil` if
   it carries nothing exportable. `recordInfo/recordIdentifier` comes from `:source`
   (the original record id) for an id-stable round-trip. An element of `<mods>` is
   written once (ADR 0313)."
  [record]
  (let [rid   (record-id/source-identifier record)
        lines (cond-> (vec (elements record))
                rid (conj (el "recordInfo" nil (el "recordIdentifier" nil (txt rid nil)))))]
    (when (seq lines)
      (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.7\">\n"
           (str/join "\n" (map #(str "  " (render %)) lines))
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
  "`[name facts]` of the agents exported as a bare `<name>` whose stated role was
   contributor — the one agent distinction this export does not carry. Each
   is reported by its name: a role written for no other name is lost."
  [record]
  (let [os (filter #(= :contributor (:role %)) (agents/occurrences record))
        by (group-by :name os)]
    (for [nm (distinct (keep :name os))] [nm (mapcat #(subject-facts % :canon/agent nm) (by nm))])))

(def ^:private written-canon
  "The canonical fields and coords the MODS export writes (`elements`; the role
   picks name vs originInfo/publisher; a subject and its coords,
   `subject-element`, whose read-back reports what an element does not carry)."
  (into #{:canon/title :canon/uniform-title :canon/agent :canon/date :canon/identifier :canon/note
          :canon/digital-object :canon/rights
          :canon/role :canon/relator :canon/agent-authority :canon/agent-id :canon/note-kind :canon/rights-scope
          :canon/subject :canon/subject-kind :canon/subject-relation :canon/subject-scheme
          :canon/subject-id :canon/subject-element-id :canon/subject-source :canon/subject-subdivision}
        se/coords))

(defn- unplaced-note-kinds
  "One `:dropped` loss per note kind MODS has no field for (an attribution):
   such a note is written as a general <note>, its kind is not."
  [record]
  (one-per-loss
   (for [{k :coord v :value :as o} (qualified/values record :canon/note :canon/note-kind)
         :when (and k (not (contains? note-kind->element k)))]
     [(dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/note-kind :cause :unimplemented
                :value k :aspect :qualifier
                :message (str "a " (name k) " note is written as a general <note>; its kind is not")})
      [[(qualified/subject o) :canon/note v]]])))

(defn export-losses
  "Loss for the canonical→MODS round-trip (ADR 0015): the captured-but-unmapped
   natives dropped through the floor (`:import :dropped`), the many-to-one
   collapses MODS can express but the floor cannot (`:export :under-specified`),
   and one `:export :dropped` per other predicate it does not write
   (`export-coverage/unexpressed`)."
  [record]
  (->
   (concat
    (still-lost record (cov/unexpressed record written-canon "mods" "MODS"))
    (se/losses record (placed record) "MODS")
    (url-losses record)
    (identifiers/unnumbered-losses record "MODS")
    (unplaced-note-kinds record)
    (relator-losses record)
    (id-losses record)
    (subjects/unwritten-coords record "MODS" (partial subject-read-back record))
    (for [s (subjects/occurrences record) :when (subjects/trade-code? s)]
      (ledger/about
       (dx/loss {:category :under-specified :subject (:id record) :edge :export
                 :source-field :canon/subject :value (:heading s) :aspect :qualifier :cause :inexpressible
                 :message (str "index term " (pr-str (:heading s)) " is a code of a trade list, no topic: written as a <note>, which a MODS reading takes for no subject")})
       [[(:fragment s) :canon/subject (:heading s)]]))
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
      (ledger/about
       (dx/loss {:category     :dropped
                 :subject      (:id record)
                 :edge         :import
                 :source-field f
                 :cause        :unimplemented
                 :message      (str (name f) " captured natively but not lifted to the floor — dropped on a pivot round-trip")})
       (map ledger/fact (filter #(= f (:predicate %)) (:assertions record)))))
    (for [[nm facts] (role-lost-names record)]
      (ledger/about
       (dx/loss {:category     :under-specified
                 :subject      (:id record)
                 :edge         :export
                 :source-field :canon/agent
                 :value        nm
                 :aspect       :qualifier
                 :cause        :unimplemented
                 :message      "contributor role not carried by MODS <name> on export"})
       facts))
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

(defn export-ledger
  "The ledger (`palomar.ledger`, ADR 0168, 0300) of `record`'s MODS export: for
   each fact it states, the places `->mods-xml` writes it in, or the losses
   of `export-losses` that name it. A place is `{:tag :occurrence :index
   :code :value}`: the text or attribute of that `code` (`leaves`) and value, at
   that index of the n-th top-level element of the tag. A title, a date or a
   publisher that a statement says, and a native field a statement was read
   from, are written through its parts."
  [record]
  (let [places (for [[tag es] (group-by :tag (elements record))
                     [n e] (map-indexed vector es)
                     [i [code value facts]] (map-indexed vector (leaves e))]
                 [{:tag tag :occurrence n :index i :code code :value value} facts])]
    (cov/complete record (ledger/ledger places (se/through record) (export-losses record)))))

(defn exporter
  "ADR 0007 exporter: render the canonical view of `records` as MODS v3 XML and
   report the round-trip loss (ADR 0015).
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep ->mods-xml) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
