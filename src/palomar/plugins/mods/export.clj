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
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.marc21.fields :as marc-fields]
            [palomar.plugins.mods :as mods]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.record-id :as record-id]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.marcxml :as marcxml]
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
;; the ledger (`leaves`) are both read off it (ADR 0168, 0240).

(defn- el
  "An element `tag` of `attrs` (`[name value]`, or `[name value facts]` for
   one that writes a fact; one of no value is none) and children."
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
           :attrs (apply mapv (fn [& as] [(ffirst as) (second (first as)) (vec (distinct (mapcat #(nth % 2 nil) as)))]) (map :attrs es))
           :content (if (seq (:content e)) (apply mapv (fn [& cs] (union-facts cs)) (map :content es)) []))
    (assoc e :facts (vec (distinct (mapcat :facts es))))))

(defn- merge-same
  "`elements` without the ones that say what an earlier one says: the one
   written writes the facts of both."
  [elements]
  (let [same (group-by without-facts elements)]
    (for [k (distinct (map without-facts elements))] (union-facts (same k)))))

(defn- leaves
  "The attributes that write a fact and the texts of element `e`, in document
   order, `[code value facts]`: a code is the path from the top-level element
   (`role/roleTerm`, `@valueURI`; `.`, its own text)."
  ([e] (leaves nil e))
  ([path {:keys [attrs content]}]
   (let [at (fn [x] (if path (str path "/" x) x))]
     (concat (for [[k v facts] attrs :when (seq facts)] [(at (str "@" k)) v facts])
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
(def ^:private no-original
  "`language` is the language the content of the resource is in, and its `objectPart` a part of the resource; the language of the original is neither")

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
   :physical    {:extent "extent" :details "extent" :dimensions "extent" :accompanying "extent"}
   :series      {:title "title" :parallel "title" :other "subTitle" :responsibility "note" :part-number "partNumber" :part-name "partName"
                 :number "partNumber" :issn "identifier"}
   :series-entry {:title "title" :part-number "partNumber" :part-name "partName" :number "partNumber" :issn "identifier"}
   :host        {:title "title" :number "part" :issn "identifier"}
   :language    {:text "language" :sung "language" :summary "language" :contents "language" :libretto "language" :accompanying "language"
                 :subtitles "language" :title-page "language" :title-proper "language"
                 :original (se/none no-original) :intermediate (se/none no-original)}
   :country     {:iso-3166 "country" :marc "country"}
   :coded-date  {:type (se/none "MODS has no element for a type of date") :first "date" :second "date"}})

(def ^:private object-parts
  "The `language/@objectPart` of a code that is not the text's, in the terms of
   the Library of Congress's mapping of a MARC 21 041; the two UNIMARC adds
   (the title page's, the title proper's) in their own."
  {:sung "sung or spoken text" :summary "summary" :contents "table of contents" :libretto "libretto"
   :accompanying "accompanying material" :subtitles "subtitle or caption" :title-page "title page" :title-proper "title proper"})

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
   `skip` characters of the first do not file, and are its `nonSort`."
  [s ps skip]
  (wrap "titleInfo" [["type" (when (= :parallel (:as (first ps))) "translated")]]
        (apply concat
               (for [[i {:keys [at text] :as p}] (map-indexed vector ps)
                     :let [t (se/unmarked text) n (if (and (zero? i) (= "title" at)) skip 0)]]
                 [(when (pos? n) (el "nonSort" nil (part-text s p (subs t 0 n))))
                  (el at nil (part-text s p (subs t n)))]))))

(defn- title-elements
  "The elements of title statement `s`: a `titleInfo` per title with its other
   title information and its parts, a responsibility `note` per title that has
   one, and the medium as a `form`."
  [{:keys [locator] :as s}]
  (let [skip (fn [ps] (if (= 1 (:order (first ps))) (nonfiling locator (se/unmarked (:text (first ps)))) 0))]
    (concat
     (mapcat (fn [g]
               (let [ps (filter #(#{"title" "subTitle" "partNumber" "partName"} (:at %)) g)]
                 [(title-info s ps (skip ps))
                  (some->> (composed :title s (filter #(= "note" (:at %)) g)) (el "note" [["type" "statement of responsibility"]]))]))
             (se/title-groups s))
     (for [p (se/written s "form")]
       ;; the general material designation is a term of the cataloguing rules MARC 21's 245 $h follows
       (wrap "physicalDescription" nil
             [(el "form" [["authority" (when (= "h" (some (fn [[c v]] (when (= v (:text p)) c)) (:subfields locator))) "gmd")]]
                  (part-text s p (:text p)))])))))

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
  "The `originInfo` of a coded date: a date of no stated event, in its machine
   form, its two years the ends of a period."
  [s]
  (let [ps (se/written s "date")]
    (wrap "originInfo" nil
          (for [[p point] (map vector ps ["start" "end"])]
            (el "dateOther" [["encoding" "w3cdtf"] ["point" (when (next ps) point)]] (part-text s p (:text p)))))))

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
          (concat (for [g groups] (title-info s (map #(assoc % :as (:kind %)) g) 0))
                  [(some->> (composed :series s (se/written s "note")) (el "note" [["type" "statement of responsibility"]]))]
                  (for [p (se/written s "identifier")] (issn-element s p))))))

(defn- language-element
  "The `language` of the code the part `p` of statement `s` is, of the
   `objectPart` its kind says; the code's list is ISO 639-2/B unless the field
   names another (`$2`)."
  [{:keys [locator] :as s} {:keys [kind text] :as p}]
  (let [other? (and (= "7" (:ind2 locator)) (some #(= "2" (first %)) (:subfields locator)))]
    (wrap "language" [["objectPart" (object-parts kind)]]
          [(el "languageTerm" [["type" "code"] ["authority" (when-not other? "iso639-2b")]] (part-text s p text))])))

(defn- statement-elements
  "The MODS elements of statement `s` (`statement-export/placed`)."
  [{:keys [area] :as s}]
  (remove nil?
          (case area
            :title       (title-elements s)
            :publication (for [ps (partition-by #(se/nature s %) (se/written s))] (origin-info (se/nature s (first ps)) s ps))
            :coded-date  [(coded-origin s)]
            :edition     [(some->> (composed area s (se/written s)) (el "edition" nil) (el "originInfo" nil))]
            :country     (for [p (se/written s)]
                           (el "originInfo" nil
                               (el "place" nil
                                   (el "placeTerm" [["type" "code"] ["authority" (if (= :marc (:kind p)) "marccountry" "iso3166")]] (part-text s p (:text p))))))
            :material    (concat (cartographics s)
                                 (for [at ["form" "note"] p (se/written s at)]
                                   (el "physicalDescription" nil (el at nil (part-text s p (:text p))))))
            :numbering   [(some->> (composed area s (se/written s)) (el "note" [["type" "date/sequential designation"]]))]
            :physical    [(some->> (composed area s (se/written s)) (el "extent" nil) (el "physicalDescription" nil))]
            (:series :series-entry) [(series-element s)]
            :host        [(host-element s)]
            :language    (for [p (se/written s)] (language-element s p))
            nil)))

(def ^:private area-order [:title :publication :edition :country :coded-date :language :physical :material :numbering :series :series-entry :host])

(defn- placed
  "The statements of `record`, each part where MODS has it
   (`statement-export/placed`), area by area."
  [record]
  (sort-by #(.indexOf ^java.util.List area-order (:area %)) (se/placed statement-table record)))

(def ^:private note-kind->element
  "The MODS element of a note of a known `:canon/note-kind`, a function of its
   text; a general note is `<note>`."
  (let [typed (fn [type] (fn [t] (el "note" [["type" type]] t)))]
    {:abstract            (fn [t] (el "abstract" nil t))
     :contents            (fn [t] (el "tableOfContents" nil t))
     :credits             (typed "performers")
     :production-credits  (typed "creation/production credits")
     :bibliography        (typed "bibliography")
     :frequency           (fn [t] (el "originInfo" nil (el "frequency" nil t)))
     :audience            (fn [t] (el "targetAudience" nil t))
     :system-requirements (typed "system details")}))

(defn- note-elements
  "An element for each of `record`'s notes, by `:canon/note-kind`."
  [record]
  (for [{:keys [value coord] :as o} (qualified/values record :canon/note :canon/note-kind)]
    ((get note-kind->element coord (partial el "note" nil)) (txt value [[(qualified/subject o) :canon/note value]]))))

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

(defn- relator-roles
  "The role terms of the MARC relator codes of agent occurrence `o` (ADR 0109)."
  [o]
  (for [c (distinct (:relators o)) :when (marc-relator? c)]
    (el "role" nil (el "roleTerm" [["type" "code"] ["authority" "marcrelator"]] (txt c (subject-facts o :canon/relator c))))))

(defn- uri-string? [v] (boolean (re-matches #"(?i)https?://\S+" v)))

(defn- value-uri
  "The authority of an agent a `name` writes as its `@valueURI`: the first
   that is a URI (ADR 0110)."
  [authorities]
  (first (filter uri-string? authorities)))

(defn- name-identifiers
  "The `nameIdentifier` of each id of agent occurrence `o` (ADR 0110)."
  [o]
  (for [v (distinct (:ids o))] (el "nameIdentifier" nil (txt v (subject-facts o :canon/agent-id v)))))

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
   id (ADR 0110). One element per name, kind, role and relators written: a
   name credited as creator and contributor is a creator's `<name>` and a
   bare one. A `name` states the kind its source states (`name-type`). A provider of a digital surrogate is not written
   (`export-coverage/provider-losses`)."
  [record]
  (let [of (mentions/mention-finder record)]
    (merge-same
     (for [{nm :name role :role as :authorities :as o} (agents/occurrences record)
           :when (and (not= :provider role) (agents/written? o))
           :let [t    (txt nm (subject-facts o :canon/agent nm))
                 as   (value-uri as)
                 role (agents/written-role o)]]
       (if (= :publisher role)
         (el "originInfo" nil (el "publisher" nil t))
         (apply el "name" [["type" (name-type record (of o))] ["valueURI" as (subject-facts o :canon/agent-authority as)]]
                (concat [(el "namePart" nil t) (when (= :creator role) (creator-role o))]
                        (relator-roles o)
                        (name-identifiers o))))))))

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
                                 :when (or none (not= v (value-uri as)))]
                             [:canon/agent-authority v (cond none none
                                                             (uri-string? v) "a name has one @valueURI"
                                                             :else "it is no URI, which a @valueURI is")])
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
         :when (or (= :publisher role) (= :provider role) (not (marc-relator? c)) (not (agents/written? o)))]
     [(dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/relator
                :cause (if (marc-relator? c) :inexpressible :unimplemented) :value c :aspect :qualifier
                :message (str "relator " (pr-str c) " of " (pr-str nm) " is not written: "
                              (cond (not (agents/written? o)) "its agent is a copy's, and is not written"
                                    (marc-relator? c)         "a MODS publisher has no role"
                                    :else                     "it is no MARC relator code"))})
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

(defn- subject-element
  "The MODS element for subject `s` (`subjects/occurrences`): one of
   relation `:form` is a top-level `genre` holding its heading; any other a
   `subject` whose first child names it by kind and whose following
   children are its subdivisions; its language `@lang`, its scheme
   `@authority`, its id `@valueURI` when it is a URI (a record number is
   none), and so the id of each element on the element's own child. An index
   term is a `subject` too, as the Library of Congress maps an 653, but a code
   of a trade list, which is no topic, a `note`."
  [{:keys [fragment heading kind relation scheme lang subdivisions element-ids] :as s}]
  (let [whole [fragment :canon/subject heading]
        id    (subjects/iri-id s)
        attrs [["lang" lang [[fragment :canon/lang lang]]]
               ["authority" scheme [[fragment :canon/subject-scheme scheme]]]
               ["valueURI" id [[fragment :canon/subject-id id]]]]
        uri   (fn [n] (let [u (get element-ids n)]
                        ["valueURI" (subjects/iri-id {:id u}) [[fragment :canon/subject-element-id (model/structured {:order n :id u})]]]))]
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
   it is a URI."
  [{:keys [kind relation] :as s}]
  (let [s (assoc s :source nil :id (subjects/iri-id s) :element-ids (into {} (filter #(subjects/iri-id {:id (val %)})) (:element-ids s)))]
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
   the record's own number, or of another source than MARC has none. One that
   has not the form of its kind is of that type and `@invalid`; what its source
   says it is the number of (a binding, a container) is its `@displayLabel`.
   The number of a part of the resource is in a `relatedItem` of type
   `constituent`, whose `part` says which: a top-level `identifier` is the
   resource's own."
  [record]
  (let [fmt (marc-fields/source-format record)]
    (for [{:keys [value kind leading misfit qualifier qualifies part? fact locator] :as i} (identifiers/occurrences record)
          :let [type  (when (marc-source? i)
                        (case (or kind leading misfit)
                          (:isbn :issn :ismn :ean :lccn) (name (or kind leading misfit))
                          :publisher-number              (number-types (identifiers/number-type fmt locator))
                          nil))
                part? (and part? (marc-source? i))
                id    (el "identifier" [["type" type] ["invalid" (when (and type misfit) "yes")]
                                        ["displayLabel" (when (and (seq qualifies) (not part?)) qualifier) qualifies]]
                          (txt value [fact]))]]
      (if part?
        ;; a qualifier in the number's own subfield is a part of its value
        (el "relatedItem" [["type" "constituent"]] (el "part" nil (el "text" nil (txt qualifier (or (seq qualifies) [fact])))) id)
        id))))

(defn- web-address?
  "Whether `v` is an absolute URI, which a `location/url` is (`xs:anyURI`)."
  [v]
  (boolean (and (re-matches #"[A-Za-z][A-Za-z0-9+.\-]*:\S+" v)
                (try (.isAbsolute (java.net.URI. v)) (catch java.net.URISyntaxException _ (re-matches #"(?i)(https?|ftp)://[^\s<>\"{}|\\^`]+" v))))))

(defn- url-losses
  "One `:dropped` loss per digital object of `record` that is no URI."
  [record]
  (one-per-loss
   (for [[v facts] (canon-literals record :canon/digital-object) :when (not (web-address? v))]
     [(dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/digital-object :cause :inexpressible :value v
                :message (str (pr-str v) " is no URI, which a MODS url is: not written")})
      facts])))

(defn- elements
  "The top-level elements of `record`'s MODS document, in document order, but
   its `recordInfo`. MODS is nested, so each value is in a small element tree;
   agents are placed by role (`agent-elements`), notes by kind
   (`note-elements`)."
  [record]
  (let [;; what a statement says is written from it, in its own elements
        said (mapcat statement-elements (placed record))
        rest (se/uncovered record)]
    (concat
     said
     (literal-elements rest :canon/title #(el "titleInfo" nil (el "title" nil %)))
     (literal-elements rest :canon/uniform-title #(el "titleInfo" [["type" "uniform"]] (el "title" nil %)))
     (agent-elements rest)
     (date-elements rest)
     (identifier-elements rest)
     (note-elements rest)
     (for [[v facts] (canon-literals rest :canon/digital-object) :when (web-address? v)] (el "location" nil (el "url" nil (txt v facts))))
     (rights-elements rest)
     (map subject-element (subjects/occurrences rest)))))

(defn- still-lost
  "`losses` of the predicates of `record` the export does not write, each
   naming only the facts no element writes after all (what an identifier is
   the number of, a subject's language), and none that names no other."
  [record losses]
  (let [told (into #{} (comp (mapcat leaves) (mapcat peek)) (elements record))]
    (keep (fn [l]
            (let [fs (ledger/facts-of l)]
              (if (some told fs)
                (when-let [left (seq (remove told fs))] (vary-meta l assoc ::ledger/facts (set left)))
                l)))
          losses)))

(defn ->mods-xml
  "Render `record`'s canonical content as a MODS v3 `<mods>` document, or `nil` if
   it carries nothing exportable. `recordInfo/recordIdentifier` comes from `:source`
   (the original record id) for an id-stable round-trip."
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
  (concat
   (still-lost record (cov/unexpressed record written-canon "mods" "MODS"))
   (se/losses record (placed record) "MODS")
   (url-losses record)
   (unplaced-note-kinds record)
   (relator-losses record)
   (id-losses record)
   (subjects/unwritten-coords record "MODS" subject-read-back)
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
   (marcxml/uniform-title-losses record "MODS" (constantly false))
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
               :message      (str (name p) " collapsed several MODS elements at import; the original element is not recoverable")}))))

(defn export-ledger
  "The ledger (`palomar.ledger`, ADR 0168, 0240) of `record`'s MODS export: for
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
