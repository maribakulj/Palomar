(ns palomar.plugins.mods
  "MODS (Metadata Object Description Schema, LoC) importer spoke (WP-4,
   ADR 0007/0009).

   MODS is nested (`mods > titleInfo > title`, `mods > name > namePart`,
   `mods > originInfo > dateIssued`), so — unlike the flat Dublin Core spoke — the
   two-segment shape adapter cannot read it; this is a focused parser, like
   INTERMARC/MARC21, that knows the MODS tree and flattens the bibliographic core
   to native `:mods/*` assertions. A declarative MODS→canonical mapping (ADR 0009)
   then lifts that core to the floor at `:normalize`.

   ## Reads the DIRECT children of <mods> only

   A chapter/article wraps its host (book/journal) in `<relatedItem type=\"host\">`
   with its *own* titleInfo/name/originInfo. Reading only the direct children of
   `<mods>` keeps the record's own title/creator and treats the host relationship
   as unmodelled (the floor has no part-whole vocabulary — that is LRMoo R5, out of
   scope here). `nonSort` (\"The\") is prepended to the title; a `name`'s `namePart`s
   are joined in document order.

   ## Mapping to the canonical floor

   | MODS (direct child path)        | canonical            |
   |---------------------------------|----------------------|
   | `titleInfo/title` (+ nonSort, + `partNumber`, `partName`), untyped | `:canon/title` (ADR 0162) |
   | `titleInfo[@type=uniform]/title`| `:canon/uniform-title` |
   | `name` (joined nameParts)       | `:canon/agent`, `:canon/role :creator` when its `roleTerm` is creator (or `cre`); else no role, its role terms and `usage` reported (ADR 0082); a MARC relator code, a `:canon/relator` of the agent (ADR 0109); its `@valueURI` a `:canon/agent-authority`, each `nameIdentifier` a `:canon/agent-id` (ADR 0110) |
   | `originInfo/publisher`          | `:canon/agent`, `:canon/role :publisher` |
   | `originInfo/dateIssued`         | `:canon/date`; of the `originInfo`'s `eventType` when it names another event than a publication; its machine form (`@encoding`) beside a transcription no second date; a range in machine form one value (ADR 0128) |
   | `originInfo/dateCreated`        | `:canon/date`, `:canon/role :creation` (ADR 0128) |
   | `originInfo[@eventType]/dateOther` (production, distribution, manufacture) | `:canon/date`, its event as `:canon/role` |
   | `originInfo/dateOther`, of no `eventType` nor `type` | `:canon/date`, `:canon/role :unspecified` (ADR 0128) |
   | `identifier`                    | `:canon/identifier`  |
   | `abstract`, `tableOfContents`, `note` | `:canon/note` (`:canon/note-kind` `:abstract`, `:contents`; a `note` of `@type` performers `:credits`, creation/production credits, bibliography, system details their own), `targetAudience` `:audience`, `originInfo/frequency` `:frequency`, `accessCondition` of type restriction on access `:access`, a `copyInformation/note` of no type `:holding` |
   | `location/url`                  | `:canon/digital-object` |
   | `accessCondition` (use and reproduction, or untyped): its text, its `xlink:href` | `:canon/rights` (`displayLabel=\"digital reproduction\"`: `:canon/rights-scope :digital-surrogate`) |
   | `subject`, `genre`              | `:canon/subject`, by the subject step (`palomar.plugins.subjects`, ADR 0075) |

   A `subject` is read as its heading (native `:mods/subject`) and a fragment
   that keeps its parts in order (`subject-parts`): the first names what it is
   (`topic`, `name`, `titleInfo`, `geographic`, `temporal`, `genre`), the
   following are its subdivisions; its `@authority` and `@valueURI`, else
   those of its first part. A top-level `genre` is a subject of relation
   `:form` (native `:mods/genre`). Any other child of a `subject`
   (`hierarchicalGeographic`, `cartographics`, `geographicCode`,
   `occupation`) is reported as import loss.

   `titleInfo/subTitle` is captured as native `:mods/subtitle`, its
   `partNumber` and `partName` as `:mods/part-number` and `:mods/part-name`
   (ADR 0103), which the title proper also holds, in document order (ADR
   0162), and the title
   of a `titleInfo` of another type (`alternative`, `abbreviated`,
   `translated`) as native `:mods/variant-title`; none is mapped (they
   surface as loss downstream). Every rule trims.

   ## Loss (no silent drop)

   Unmodelled top-level MODS elements (typeOfResource,
   classification, language, physicalDescription, relatedItem, …) are reported as
   import-edge `:loss/dropped` (ADR 0015) — report-at-ingest, like Dublin Core.
   An `accessCondition` of another type is no rights statement and is reported
   too.
   Within handled containers only the core leaves are lifted. An `originInfo`
   child not read (place, agent, edition, issuance, a copyright date, a
   date's machine form beside its transcription) is reported lost with its
   value (ADR 0139).

   ## Scope (V1)

   - One Record per `<mods>` (a bare `<mods>` or each `<mods>` of a
     `<modsCollection>`); id from `:record-id`, else `recordInfo/recordIdentifier`,
     else the first top-level `identifier`.
   - Import only; element-level core, no DCMI/relatedItem structure."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.record-id :as record-id]
            [palomar.text :as text]
            [palomar.xml :as rx]))

;; ---------------------------------------------------------------------------
;; XML tree navigation (MODS is nested)
;; ---------------------------------------------------------------------------

(defn- local-name [e] (when (and (map? e) (:tag e)) (name (:tag e))))
(defn- text-of [e] (let [ss (filter string? (:content e))] (when (seq ss) (apply str ss))))
(defn- child-elems [e] (filter map? (:content e)))
(defn- children-named [e nm] (filter #(= nm (local-name %)) (child-elems e)))
(defn- child-named [e nm] (first (children-named e nm)))
(defn- elements [tree] (when (map? tree) (cons tree (mapcat elements (:content tree)))))

(defn- name-parts
  "A `name` element's `namePart`s, `[type text]`, text trimmed, blanks
   dropped, in document order."
  [name-elem]
  (for [np (children-named name-elem "namePart")
        :let [v (some-> (text-of np) str/trim not-empty)] :when v]
    [(get-in np [:attrs :type]) v]))

(defn- name-string
  "A `name` element's display string. Its untyped `namePart`s, joined in
   document order (\"Ash\" + \"Amin\" -> \"Ash Amin\"; a single \"Alterman,
   Eric\" passes through); a family name before a given name, after a comma
   (\"Smith, John\"); a term of address after the name, a numeration after a
   space and any other after a comma (\"Louis XIV, King of France\"). A
   date is no part of the name (ADR 0147), and is reported (`name-losses`,
   ADR 0149)."
  [name-elem]
  (let [ps      (name-parts name-elem)
        of      (fn [t] (keep (fn [[ty v]] (when (= t ty) v)) ps))
        joined  (fn [vs] (when (seq vs) (str/join " " vs)))
        base    (->> [(joined (of nil)) (joined (of "family")) (joined (of "given"))]
                     (remove nil?)
                     (str/join ", "))
        roman?  (fn [v] (re-matches #"(?i)[IVXLCDM]+\.?,?" (first (str/split v #"\s+" 2))))]
    (reduce (fn [acc v]
              (cond (str/blank? acc) v
                    (roman? v)       (str acc " " v)
                    :else            (str acc (if (str/ends-with? acc ",") " " ", ") v)))
            base
            (of "termsOfAddress"))))

(defn- role-terms
  "The `role/roleTerm`s of a `name` element, as `{:type :authority :text
   :xpath}`, text trimmed, the XPath relative to the `name`."
  [name-elem]
  (for [[i r] (map-indexed vector (children-named name-elem "role"))
        [j t] (map-indexed vector (children-named r "roleTerm"))
        :let [v (some-> (text-of t) str/trim)] :when (seq v)]
    {:type (get-in t [:attrs :type]) :authority (get-in t [:attrs :authority]) :text v
     :xpath (str "*[local-name()='role'][" (inc i) "]/*[local-name()='roleTerm'][" (inc j) "]")}))

(defn relator-code
  "The MARC relator code a role term states, or nil: a `roleTerm` of type
   `code` and authority `marcrelator` whose text, trimmed and lower-cased
   (an id.loc.gov relator IRI read as its code), is three letters (ADR 0109)."
  [{:keys [type authority text]}]
  (when (and (= "code" type) (= "marcrelator" authority))
    (let [c (some-> text str/trim text/lower (str/replace #"^https?://id\.loc\.gov/vocabulary/relators/" ""))]
      (when (and c (re-matches #"[a-z]{3}" c)) c))))

(defn- creator-term?
  "True for the role term creator: the text `creator`, or the MARC relator
   code `cre` (the Library of Congress MODS → DC stylesheet's test)."
  [{:keys [type text]}]
  (if (= "code" type) (= "cre" text) (= "creator" (text/lower text))))

(defn- title-string
  "A `titleInfo`'s title with its `nonSort` prefix restored: after a space
   (\"The\"), or joined as the two are written when the prefix ends with an
   elision or a hyphen (\"L'\", \"al-\"), or gives its own space."
  [title-info title-elem]
  (let [raw (some-> (child-named title-info "nonSort") text-of)
        ns  (some-> raw str/trim)
        tt  (some-> (text-of title-elem) str/trim)]
    (cond (or (not (seq ns)) (nil? tt))                  tt
          (and (re-find #"['’ʼ\-\[(«\"]$" ns) (= ns (str/triml raw))) (str ns tt)
          :else                                          (str ns " " tt))))

(defn- part-title-string
  "The title proper of an untyped `titleInfo` (`title-string`) with the
   number and name of the part it names, in document order, joined by
   \". \" (\"Abbott & Costello cartoons. Two on the isle\"): the title
   alone names the publication the part belongs to (ADR 0162)."
  [title-info title-elem]
  (when-let [t (title-string title-info title-elem)]
    (reduce (fn [acc p] (str (str/replace acc #"(?<![.\s])[.\s]+$" "") ". " p))
            t
            (keep #(when (contains? #{"partNumber" "partName"} (local-name %)) (some-> (text-of %) str/trim not-empty))
                  (child-elems title-info)))))

(defn- uniform-title-info?
  "True for a `<titleInfo type=\"uniform\">` — the work's controlled title, kept
   apart from the transcribed title proper (MODS distinguishes them by `@type`)."
  [title-info]
  (= "uniform" (get-in title-info [:attrs :type])))

(defn- variant-title-info?
  "True for a `titleInfo` of another `@type` — `alternative`, `abbreviated`,
   `translated` (MARC 246, 210, 242): a title the resource is also known by,
   not its title proper."
  [title-info]
  (let [t (get-in title-info [:attrs :type])]
    (and (some? t) (not= "uniform" t))))

;; ---------------------------------------------------------------------------
;; Extraction to native :mods/* assertions
;; ---------------------------------------------------------------------------

(def handled-elements
  "Top-level MODS elements this V1 parser reads; every other top-level element is
   reported as import loss rather than silently dropped."
  #{"titleInfo" "name" "originInfo" "identifier" "abstract" "tableOfContents" "note" "location"
    "recordInfo" "accessCondition" "subject" "genre" "targetAudience"})

(defn- href-of
  "The `xlink:href` of element `e`, if any."
  [e]
  (some (fn [[k v]] (when (and (= "href" (name k)) (str/includes? (str (namespace k)) "xlink")) v)) (:attrs e)))

(defn- digital-reproduction?
  "True for an `accessCondition` labelled as the digital reproduction's (as
   `palomar.plugins.mods.export` writes the rights of a digital surrogate)."
  [ac]
  (= "digital reproduction" (get-in ac [:attrs :displayLabel])))

(defn- use-and-reproduction?
  "True for an `accessCondition` that states the rights to use the resource:
   typed \"use and reproduction\" (or the older `useAndReproduction`), or untyped."
  [ac]
  (contains? #{nil "use and reproduction" "useAndReproduction"} (get-in ac [:attrs :type])))

(defn- restriction?
  "True for an `accessCondition` that says who may consult the resource."
  [ac]
  (contains? #{"restriction on access" "restrictionOnAccess"} (get-in ac [:attrs :type])))

(def ^:private typed-notes
  "The `note/@type` values that say a kind of note (`canonical/note-kinds`),
   as the Library of Congress's MARC conversion writes them, to the native
   predicate of that note: a 511, a 508, a 504, a 502 and a 538."
  {"performers" "performers-note" "creation/production credits" "production-credits-note"
   "bibliography" "bibliography-note" "thesis" "thesis-note" "system details" "system-requirements-note"})

(defn- assertion
  "A native `:mods/<pred>` assertion, with the XPath of the element it was read
   from (relative to the `<mods>` element, ADR 0031) when given."
  ([rid pred v] (assertion rid pred v nil))
  ([rid pred v xpath]
   (model/assertion {:subject    rid
                     :predicate  (keyword "mods" pred)
                     :value      v
                     :provenance (model/provenance
                                  {:pass     :ingest
                                   :evidence (when xpath [{:selector {:type :xpath :value xpath}}])})})))

(def event-types
  "The `originInfo/@eventType` values whose `dateOther` the reader reads, and
   the export writes: the events of a MARC 264 other than a publication
   (ADR 0120)."
  #{"production" "distribution" "manufacture"})

(defn- step [local i] (str "*[local-name()='" local "'][" (inc i) "]"))

(defn- publication-origin?
  "Whether `originInfo` `oi` states a publication: its `eventType` is
   publication, or it states none (MODS 3.5, ADR 0167)."
  [oi]
  (contains? #{nil "publication"} (get-in oi [:attrs :eventType])))

(defn- indexed-children
  "`[[i child] …]` for the children of `e` named `nm`, `i` their 0-based position
   among them."
  [e nm]
  (map-indexed vector (children-named e nm)))

(defn- read-plain-date?
  "Whether a transcribed date `d` (no `@encoding`) among `oi`'s `el`
   children is read: not when the institution qualifies it (`@qualifier`:
   approximate, inferred, questionable), nor when it bounds a range
   (`@point`) one of whose transcribed bounds is qualified (ADR 0149)."
  [oi el d]
  (let [q?   #(some-> (get-in % [:attrs :qualifier]) str/trim not-empty)
        sibs (remove #(get-in % [:attrs :encoding]) (children-named oi el))]
    (not (or (q? d)
             (and (get-in d [:attrs :point]) (some #(and (get-in % [:attrs :point]) (q? %)) sibs))))))

(defn- origin-dates
  "The dates `originInfo` element `oi` states in its `el` children, each
   `[index value]` (ADR 0128). A date in a machine form (`@encoding`) beside
   a transcribed one is its machine form, not another date: the transcribed
   ones are the dates. A machine form alone is the date, a range (`@point`
   start and end) one value, `start-end`, or `start-` when its end is the
   MARC 9999; a 9999 alone dates nothing. A machine form the institution
   qualifies (`@qualifier`: approximate, inferred, questionable) is no firm
   date, and is not read (`date-losses`)."
  [oi el]
  (let [ds     (for [[j d] (indexed-children oi el) :let [v (some-> (text-of d) str/trim)] :when (seq v)] [j d v])
        plain  (remove (fn [[_ d]] (get-in d [:attrs :encoding])) ds)
        point  (fn [p] (first (filter (fn [[_ d]] (= p (get-in d [:attrs :point]))) ds)))]
    (cond
      ;; transcribed dates: one the institution qualifies is not read, nor a
      ;; range one of whose bounds it qualifies; a range's bounds are one
      ;; value, `start-end` (ADR 0149)
      (seq plain) (let [unread (set (map first (remove #(read-plain-date? oi el (second %)) plain)))
                        firm   (remove #(unread (first %)) plain)
                        pt     (fn [p] (first (filter (fn [[_ d]] (= p (get-in d [:attrs :point]))) firm)))
                        [js _ sv] (pt "start") [je _ ev] (pt "end")
                        range  (cond (and js je) [[js (str sv "-" ev)]]
                                     js          [[js (str sv "-")]]
                                     je          [[je (str "-" ev)]])]
                    (concat range (for [[j d v] firm :when (nil? (get-in d [:attrs :point]))] [j v])))
      (some (fn [[_ d]] (get-in d [:attrs :qualifier])) ds) []
      :else (let [[js _ sv :as s] (point "start") [je _ ev :as e] (point "end")
                  open? (fn [v] (re-matches #"9999|u{4}" v))
                  range (cond (and s e) [[js (if (open? ev) (str sv "-") (str sv "-" ev))]]
                              s         [[js (str sv "-")]]
                              e         (when-not (open? ev) [[je (str "-" ev)]]))]
              (concat range
                      (for [[j d v] ds :when (and (nil? (get-in d [:attrs :point])) (not (open? v)))] [j v]))))))

(defn- date-losses
  "One import-edge `:loss/dropped` per `originInfo` date `origin-dates` does
   not read because the institution qualifies its machine form (ADR 0128)."
  [rid mods]
  (for [oi (children-named mods "originInfo")
        el ["dateIssued" "dateCreated"]
        :let [ds (children-named oi el)]
        :when (and (seq ds) (every? #(get-in % [:attrs :encoding]) ds))
        d ds
        :let [q (get-in d [:attrs :qualifier]) v (text-of d)]
        :when (and q v)]
    (dx/loss {:category     :dropped
              :subject      rid
              :edge         :import
              :source-field (keyword "mods" (if (= "dateIssued" el) "date-issued" "date-created"))
              :value        (str/trim v)
              :message      (str "the " el " " (pr-str (str/trim v)) " is " q ", in a machine form only: it is no firm date, and is not read")})))

(def subject-part-elements
  "The children of a `subject` read as its parts, in document order."
  #{"topic" "name" "titleInfo" "geographic" "temporal" "genre"})

(defn- subject-part
  "`[element text name-type authority uri]` for a part of a `subject`, or nil
   when it holds no text."
  [e]
  (let [el (local-name e)
        t  (case el
             ;; a subject's name with its dates: in a heading they tell the
             ;; person apart (ADR 0149)
             "name"      (some->> (cons (name-string e) (keep (fn [[ty v]] (when (= "date" ty) v)) (name-parts e)))
                                  (remove str/blank?) seq (str/join " "))
             ;; a work's title with the number and name of its part
             ;; ("Bible. Genesis"): the title alone names another (ADR 0103)
             "titleInfo" (some->> (child-elems e)
                                  (filter #(contains? #{"title" "partNumber" "partName"} (local-name %)))
                                  (keep #(some-> (text-of %) str/trim not-empty))
                                  seq
                                  (reduce (fn [acc t] (str (str/replace acc #"(?<![.\s])[.\s]+$" "") ". " t))))
             (some-> (text-of e) str/trim not-empty))]
    (when t
      [el t (get-in e [:attrs :type]) (get-in e [:attrs :authority]) (get-in e [:attrs :valueURI])])))

(defn- subject-parts
  "The parts of a `subject` element (`subject-part`), in document order."
  [subj]
  (keep #(when (contains? subject-part-elements (local-name %)) (subject-part %)) (child-elems subj)))

(defn- subject-locator
  "The locator of the fragment a `subject` (or a top-level `genre`) element at
   position `i` is read into: its parts, its authority, its URI and its
   language."
  [tag i e parts]
  {:tag tag :occurrence i
   :lang      (get-in e [:attrs :lang])
   :authority (or (get-in e [:attrs :authority]) (nth (first parts) 3 nil))
   :uri       (or (get-in e [:attrs :valueURI]) (nth (first parts) 4 nil))
   :parts     (mapv #(subvec % 0 3) parts)})

(defn- subject-fragments
  "One fragment per `subject` with a part and per top-level `genre` with a
   text, `[fragment heading xpath native-pred]`."
  [rid mods]
  (concat
   (for [[i subj] (indexed-children mods "subject")
         :let [parts (subject-parts subj)] :when (seq parts)]
     [(model/fragment {:id (model/mint-fragment-id rid [:mods/subject i]) :source [:mods "subject" i]
                       :locator (subject-locator "subject" i subj parts)})
      (str/join " -- " (map second parts)) (step "subject" i) "subject"])
   (for [[i g] (indexed-children mods "genre")
         :let [t (some-> (text-of g) str/trim not-empty)] :when t]
     [(model/fragment {:id (model/mint-fragment-id rid [:mods/genre i]) :source [:mods "genre" i]
                       :locator (subject-locator "genre" i g [["genre" t nil nil nil]])})
      t (step "genre" i) "genre"])))

(defn- name-predicate
  "The native predicate of a `name`: `creator-name` when a role term says
   creator, else `name`."
  [n]
  (if (some creator-term? (role-terms n)) "creator-name" "name"))

(defn- name-qualifiers
  "The qualifiers of a `name` read on its own fragment, as `[native value
   xpath]`, the XPath relative to the `name`: one `name-relator` per MARC
   relator code, at its first role term (ADR 0109); its `@valueURI`, the
   authority record of the name, as `name-authority`, and each
   `nameIdentifier` as `name-identifier` (ADR 0110)."
  [n]
  (let [firsts (fn [xs] (second (reduce (fn [[seen acc] [_ v :as x]] (if (seen v) [seen acc] [(conj seen v) (conj acc x)])) [#{} []] xs)))]
    (concat
     (firsts (keep (fn [t] (when-let [c (relator-code t)] ["name-relator" c (:xpath t)])) (role-terms n)))
     (when-let [u (some-> (get-in n [:attrs :valueURI]) str/trim not-empty)]
       [["name-authority" u "@valueURI"]])
     (firsts (for [[j e] (map-indexed vector (children-named n "nameIdentifier"))
                   :let [v (some-> (text-of e) str/trim not-empty)] :when v]
               ["name-identifier" v (str "*[local-name()='nameIdentifier'][" (inc j) "]")])))))

(def ^:private name-types
  "The MODS `name/@type`s that state a kind of agent (ADR 0118); the
   mention reads which (`palomar.mentions`)."
  #{"personal" "corporate" "conference" "family"})

(defn- name-type
  "The `@type` of a `name` that states a kind (`name-types`), or nil."
  [n]
  (let [t (some-> (get-in n [:attrs :type]) str/trim text/lower)]
    (when (contains? name-types t) t)))

(defn- fragmented?
  "True when a `name` is read on its own fragment: it has a qualifier
   (`name-qualifiers`) or a `@type` stating its kind (`name-type`)."
  [n]
  (boolean (or (seq (name-qualifiers n)) (name-type n))))

(defn- name-fragments
  "For each `name` with a qualifier (`name-qualifiers`) or a kind
   (`name-type`): `[fragment assertions]`, the record referencing the
   fragment by the name's predicate, the fragment carrying the name and
   each qualifier, as the shape adapter lays down a qualified value. The
   fragment's locator keeps the `@type` (`:name-type`), which the mention
   of the name reads as its kind (ADR 0118). The mapping then lifts the
   name to `:canon/agent`, a code to `:canon/relator`, the authority to
   `:canon/agent-authority` and an identifier to `:canon/agent-id`, on that
   fragment."
  [rid mods]
  (for [[i n] (indexed-children mods "name")
        :let [nm    (name-string n)
              quals (name-qualifiers n)]
        :when (and (seq nm) (fragmented? n))
        :let [fid  (model/mint-fragment-id rid [:mods/name i])
              pred (name-predicate n)
              xp   (step "name" i)
              at   (fn [s p v x] (model/assertion {:subject s :predicate (keyword "mods" p) :value v
                                                   :provenance (model/provenance {:pass :ingest :evidence [{:selector {:type :xpath :value x} :fragment fid}]})}))]]
    [(model/fragment {:id fid :source [:mods "name" i]
                      :locator (cond-> {:tag "name" :occurrence i} (name-type n) (assoc :name-type (name-type n)))})
     (into [(at rid pred (model/reference fid) xp) (at fid pred nm xp)]
           (for [[p v x] quals] (at fid p v (str xp "/" x))))]))

(defn- identifier-type
  "An `identifier`'s stated `@type`, trimmed and lower-cased; nil with none."
  [e]
  (some-> (get-in e [:attrs :type]) str/trim text/lower not-empty))

(defn- identifier-fragments
  "One fragment per `identifier` of a stated `@type`, its locator keeping the
   type (`:type`), which the Linked Art export reads as the identifier's kind
   (ADR 0152)."
  [rid mods]
  (for [[i e] (indexed-children mods "identifier")
        :let [t (identifier-type e)]
        :when (and t (text-of e))]
    (model/fragment {:id (model/mint-fragment-id rid [:mods/identifier i]) :source [:mods "identifier" i]
                     :locator {:tag "identifier" :occurrence i :type t}})))

(defn- record-assertions [rid mods]
  (concat
   ;; the transcribed title proper — the untyped titleInfo
   (for [[i ti] (indexed-children mods "titleInfo")
         :when (nil? (get-in ti [:attrs :type]))
         [j t]  (indexed-children ti "title")
         :let [v (part-title-string ti t)] :when v]
     (assertion rid "title" v (str (step "titleInfo" i) "/" (step "title" j))))
   ;; the work's controlled title — <titleInfo type="uniform"> (the WEMI-derivation key)
   (for [[i ti] (indexed-children mods "titleInfo")
         :when (uniform-title-info? ti)
         [j t]  (indexed-children ti "title")
         :let [v (title-string ti t)] :when v]
     (assertion rid "uniform-title" v (str (step "titleInfo" i) "/" (step "title" j))))
   ;; a title it is also known by: kept natively, the floor has no home for it
   (for [[i ti] (indexed-children mods "titleInfo")
         :when (variant-title-info? ti)
         [j t]  (indexed-children ti "title")
         :let [v (title-string ti t)] :when v]
     (assertion rid "variant-title" v (str (step "titleInfo" i) "/" (step "title" j))))
   (for [[i ti] (indexed-children mods "titleInfo")
         [j st] (indexed-children ti "subTitle")
         :let [v (text-of st)] :when v]
     (assertion rid "subtitle" v (str (step "titleInfo" i) "/" (step "subTitle" j))))
   ;; the number and name of a part ("Vol. 1"), kept natively (ADR 0103)
   (for [[i ti] (indexed-children mods "titleInfo")
         [el pred] [["partNumber" "part-number"] ["partName" "part-name"]]
         [j p]  (indexed-children ti el)
         :let [v (text-of p)] :when v]
     (assertion rid pred v (str (step "titleInfo" i) "/" (step el j))))
   ;; a name whose role term says creator is the creator; any other is
   ;; read with no role, its role reported (`name-losses`); a name with a
   ;; MARC relator code, an authority, an identifier or a kind is read on
   ;; its own fragment (`name-fragments`)
   (for [[i n] (indexed-children mods "name")
         :let [nm (name-string n)] :when (and (seq nm) (not (fragmented? n)))]
     (assertion rid (name-predicate n) nm (step "name" i)))
   ;; the publisher of an `originInfo` of a publication, or of no stated
   ;; event: a digitizer's, a manufacturer's or a distributor's is no
   ;; publisher, and is reported (`origin-losses`, ADR 0167)
   (for [[i oi] (indexed-children mods "originInfo")
         :when (publication-origin? oi)
         [j p]  (indexed-children oi "publisher")
         :let [v (text-of p)] :when v]
     (assertion rid "publisher" v (str (step "originInfo" i) "/" (step "publisher" j))))
   ;; a date issued is of its `originInfo`'s event, a publication when it
   ;; names none; a date created, of the creation (ADR 0128)
   (for [[i oi] (indexed-children mods "originInfo")
         :let [ev (get-in oi [:attrs :eventType])]
         [el pred] [["dateIssued" (cond (contains? #{nil "publication"} ev) "date-issued"
                                        (contains? event-types ev) (str "date-" ev)
                                        :else "date-unspecified")]
                    ["dateCreated" "date-created"]]
         [j v] (origin-dates oi el)]
     (assertion rid pred v (str (step "originInfo" i) "/" (step el j))))
   ;; the date of another event than a publication, as MODS 3.5 and the LoC
   ;; write a MARC 264 of second indicator 0, 2 or 3: an `originInfo` of
   ;; that `eventType` and its `dateOther` of that type (ADR 0120)
   (for [[i oi] (indexed-children mods "originInfo")
         :let [ev (get-in oi [:attrs :eventType])] :when (contains? event-types ev)
         [j d]  (indexed-children oi "dateOther")
         :when (contains? #{nil ev} (get-in d [:attrs :type]))
         :let [v (text-of d)] :when v]
     (assertion rid (str "date-" ev) v (str (step "originInfo" i) "/" (step "dateOther" j))))
   ;; a `dateOther` of no type in an `originInfo` of no event: a date of no
   ;; stated event (ADR 0128)
   (for [[i oi] (indexed-children mods "originInfo")
         :when (nil? (get-in oi [:attrs :eventType]))
         [j d]  (indexed-children oi "dateOther")
         :when (nil? (get-in d [:attrs :type]))
         :let [v (text-of d)] :when v]
     (assertion rid "date-unspecified" v (str (step "originInfo" i) "/" (step "dateOther" j))))
   ;; an identifier the source says is invalid (`@invalid`, a MARC `$z`)
   ;; is not the resource's: kept native, reported (ADR 0149)
   ;; an identifier of a stated `@type` is read on its fragment, whose
   ;; locator keeps the type (`identifier-fragments`, ADR 0152)
   (for [[i e] (indexed-children mods "identifier")
         :let [v (text-of e)] :when v]
     (model/assertion {:subject    rid
                       :predicate  (keyword "mods" (if (= "yes" (some-> (get-in e [:attrs :invalid]) str/trim text/lower)) "invalid-identifier" "identifier"))
                       :value      v
                       :provenance (model/provenance
                                    {:pass     :ingest
                                     :evidence [(cond-> {:selector {:type :xpath :value (step "identifier" i)}}
                                                  (identifier-type e) (assoc :fragment (model/mint-fragment-id rid [:mods/identifier i])))]})}))
   (for [[i a] (indexed-children mods "abstract")
         :let [v (text-of a)] :when v]
     (assertion rid "abstract" v (step "abstract" i)))
   (for [[i toc] (indexed-children mods "tableOfContents")
         :let [v (text-of toc)] :when v]
     (assertion rid "table-of-contents" v (step "tableOfContents" i)))
   (for [[i nt] (indexed-children mods "note")
         :let [v (text-of nt)] :when v]
     (assertion rid (get typed-notes (get-in nt [:attrs :type]) "note") v (step "note" i)))
   (for [[i au] (indexed-children mods "targetAudience")
         :let [v (text-of au)] :when v]
     (assertion rid "audience-note" v (step "targetAudience" i)))
   (for [[i oi] (indexed-children mods "originInfo")
         [j f]  (indexed-children oi "frequency")
         :let [v (text-of f)] :when v]
     (assertion rid "frequency-note" v (str (step "originInfo" i) "/" (step "frequency" j))))
   ;; a url that is also the location of a related item is that item's
   ;; (the LoC writes a MARC 856 42 both ways), kept native (ADR 0121)
   (let [related (set (for [ri (children-named mods "relatedItem")
                            loc (children-named ri "location")
                            u (children-named loc "url")
                            :let [v (text-of u)] :when v]
                        (str/trim v)))]
     (for [[i loc] (indexed-children mods "location")
           [j u]   (indexed-children loc "url")
           :let [v (text-of u)] :when v]
       ;; one with a display label links what the label says (a table of
       ;; contents, a sample), not the resource: a MARC 856 `$3` (ADR 0149)
       (assertion rid (cond (related (str/trim v)) "related-url"
                            (some-> (get-in u [:attrs :displayLabel]) str/trim not-empty) "labelled-url"
                            :else "url")
                  v (str (step "location" i) "/" (step "url" j)))))
   ;; what a library says of its copy, in a note of no type
   (for [[i loc] (indexed-children mods "location")
         [j h]   (indexed-children loc "holdingSimple")
         [k c]   (indexed-children h "copyInformation")
         [l n]   (indexed-children c "note")
         :let    [v (some-> (text-of n) str/trim not-empty)]
         :when   (and v (nil? (get-in n [:attrs :type])))]
     (assertion rid "holding-note" v (str/join "/" [(step "location" i) (step "holdingSimple" j) (step "copyInformation" k) (step "note" l)])))
   (for [[i ac] (indexed-children mods "accessCondition")
         :let   [v (some-> (text-of ac) str/trim not-empty)] :when (and v (restriction? ac))]
     (assertion rid "access-note" v (step "accessCondition" i)))
   ;; a rights statement's text and its URI (xlink:href) are each a value; a
   ;; blank text is none
   (for [[i ac] (indexed-children mods "accessCondition")
         :when (use-and-reproduction? ac)
         :let  [pred (if (digital-reproduction? ac) "digital-access-condition" "access-condition")]
         [v xp] [[(some-> (text-of ac) str/trim not-empty) (step "accessCondition" i)]
                 [(some-> (href-of ac) str/trim not-empty) (str (step "accessCondition" i) "/@*[local-name()='href']")]]
         :when v]
     (assertion rid pred v xp))))

(defn- name-losses
  "One import-edge `:loss/dropped` per role term of a `name` that is not read
   (any but creator, ADR 0082, or a MARC relator code, ADR 0109) and per
   `usage` it states, each naming the name and what was not read: the name
   is written, with no role."
  [rid mods]
  (for [n (children-named mods "name")
        :let [nm (name-string n)] :when (seq nm)
        lost (concat (for [t (role-terms n) :when (not (or (creator-term? t) (relator-code t)))]
                       [:mods/name-role {:name nm :role (:text t)} (str "role " (pr-str (:text t)))])
                     (for [[ty v] (name-parts n) :when (= "date" ty)]
                       [:mods/name-date {:name nm :date v} (str "date " (pr-str v))])
                     (when-let [u (get-in n [:attrs :usage])]
                       [[:mods/name-usage {:name nm :usage u} (str "usage " (pr-str u))]]))
        :let [[field value what] lost]]
    (dx/loss {:category     :dropped
              :subject      rid
              :edge         :import
              :source-field field
              :aspect       :qualifier
              :value        value
              :message      (str "the " what " of name " (pr-str nm) " is not read"
                                 (when-not (= :mods/name-date field) ": the name is read with no role"))})))

(defn- deep-text
  "The text of element `e` and of its descendants, space-joined and trimmed."
  [e]
  (let [ss (->> (tree-seq map? child-elems e) (mapcat :content) (filter string?) (map str/trim) (remove str/blank?))]
    (when (seq ss) (str/join " " ss))))

(defn- read-origin-child?
  "Whether the reader reads child `c` of an `originInfo` of event `ev`: its
   publisher, a transcribed date issued or created, or one in a machine form
   with no transcription beside it (`origin-dates`), a `dateOther` of the
   event or of none (ADR 0120, 0128)."
  [ev oi c]
  (let [nm (local-name c)]
    (case nm
      "publisher" (publication-origin? oi)
      "frequency" true
      ("dateIssued" "dateCreated") (if (nil? (get-in c [:attrs :encoding]))
                                     (read-plain-date? oi nm c)
                                     (not-any? #(nil? (get-in % [:attrs :encoding])) (children-named oi nm)))
      "dateOther" (if (contains? event-types ev)
                    (contains? #{nil ev} (get-in c [:attrs :type]))
                    (and (nil? ev) (nil? (get-in c [:attrs :type]))))
      false)))

(defn- origin-losses
  "One import-edge `:loss/dropped` per distinct value of an `originInfo`
   child the reader does not read (`read-origin-child?`): a place, an
   agent (MODS 3.8's publisher), an edition, an issuance, a
   copyright or capture date, a date's machine form beside its
   transcription (ADR 0139). Its value is reported, so that no source value
   is dropped silently."
  [rid mods]
  (distinct
   (for [oi (children-named mods "originInfo")
         :let [ev (get-in oi [:attrs :eventType])]
         c (child-elems oi)
         :when (not (read-origin-child? ev oi c))
         :let [v (deep-text c) nm (local-name c)]
         :when v]
     (dx/loss {:category     :dropped
               :subject      rid
               :edge         :import
               :source-field (keyword "mods" (str "originInfo-" nm))
               :value        v
               :message      (str "originInfo/" nm " " (pr-str v) " is not read: not carried")}))))

(defn- ingest-losses
  "One import-edge `:loss/dropped` per distinct unmodelled top-level MODS
   element, per name role not read (`name-losses`), and per `originInfo`
   value not read (`origin-losses`)."
  [rid mods]
  (concat
   (name-losses rid mods)
   (date-losses rid mods)
   (origin-losses rid mods)
   (for [nm (distinct (map local-name (child-elems mods)))
         :when (not (contains? handled-elements nm))]
     (dx/loss {:category     :dropped
               :subject      rid
               :edge         :import
               :source-field (keyword "mods" nm)
               :message      (str nm " not modelled by the MODS floor mapping (ADR 0003)")}))
   (for [t (distinct (keep #(when-not (or (use-and-reproduction? %) (and (restriction? %) (not (str/blank? (text-of %))))) (get-in % [:attrs :type]))
                           (children-named mods "accessCondition")))]
     (dx/loss {:category     :dropped
               :subject      rid
               :edge         :import
               :source-field :mods/accessCondition
               :message      (str "accessCondition of type " (pr-str t) " is no rights statement; not carried")}))
   (for [nm (distinct (for [subj (children-named mods "subject") c (child-elems subj)
                            :let [nm (local-name c)] :when (not (contains? subject-part-elements nm))]
                        nm))]
     (dx/loss {:category     :dropped
               :subject      rid
               :edge         :import
               :source-field (keyword "mods" (str "subject-" nm))
               :message      (str "subject/" nm " is not read as a subject part (ADR 0075); not carried")}))
   (when (some #(and (use-and-reproduction? %) (str/blank? (text-of %)) (str/blank? (href-of %)))
               (children-named mods "accessCondition"))
     [(dx/loss {:category     :dropped
                :subject      rid
                :edge         :import
                :source-field :mods/accessCondition
                :message      "an accessCondition with neither text nor xlink:href states nothing; not carried"})])))

;; ---------------------------------------------------------------------------
;; Record identity
;; ---------------------------------------------------------------------------

(defn- record-identifier [mods]
  (some-> (child-named mods "recordInfo") (child-named "recordIdentifier") text-of))

(defn- record-id-of
  "The record's id: `:record-id` of `opts`, else from its recordIdentifier,
   else from its identifier; nil with none of them (ADR 0122)."
  [opts mods]
  (or (:record-id opts)
      ;; injective: a slugged identifier gets a digest suffix
      (when-let [ri (record-identifier mods)] (record-id/from-identifier "mods" "r" ri))
      (when-let [id (some-> (child-named mods "identifier") text-of)]
        (record-id/from-identifier "mods" "r" id))))

;; ---------------------------------------------------------------------------
;; Importer (ADR 0007) + mapping + plugin
;; ---------------------------------------------------------------------------

(defn- source->string [source]
  (cond
    (string? source) source
    (map? source)    (case (:source/kind source)
                       :string (:source/value source)
                       :file   (input/text (io/file (:source/value source)))
                       (throw (ex-info "Unsupported source kind for MODS"
                                       {:kind (:source/kind source)})))
    :else (throw (ex-info "MODS importer expects a string or tagged source"
                          {:source source}))))

(defn- mods-elements
  "The `mods` elements of `xml-string`. A document that holds none and whose
   root is neither `mods` nor `modsCollection` is not a MODS document, and is
   refused: reading it as one that holds nothing would pass it for an empty
   conversion (ADR 0122)."
  [xml-string]
  (let [root (rx/parse-str xml-string)
        ms   (filter #(= "mods" (local-name %)) (elements root))]
    (when (and (empty? ms) (not (contains? #{"mods" "modsCollection"} (local-name root))))
      (throw (ex-info (str "not a MODS document: its root is <" (local-name root) ">")
                      {:root (local-name root)})))
    ms))

(defn- record-of [opts n mods]
  (let [own   (record-id-of opts mods)
        [rid none] (if own [own nil] (record-id/unidentified "mods" n "no recordIdentifier, no identifier"))
        subjs (subject-fragments rid mods)
        names (name-fragments rid mods)]
    (model/record {:id         rid
                   :kind       (or (:kind opts) :mods/record)
                   :source     (record-identifier mods)
                   :diagnostics (if none [none] [])
                   :fragments  (-> (mapv first subjs) (into (map first) names) (into (identifier-fragments rid mods)))
                   :assertions (vec (concat (record-assertions rid mods)
                                            (mapcat second names)
                                            (for [[f heading xpath pred] subjs]
                                              (model/assertion
                                               {:subject rid :predicate (keyword "mods" pred) :value heading
                                                :provenance (model/provenance
                                                             {:pass :ingest
                                                              :evidence [{:selector {:type :xpath :value xpath} :fragment (:id f)}]})}))))})))

(defn ingest
  "Parse a MODS `xml-string` (a bare `<mods>` or a `<modsCollection>`) into Records
   carrying native `:mods/*` assertions. `opts` may carry `:record-id` and `:kind`."
  [xml-string opts]
  (vec (map-indexed #(record-of opts (inc %1) %2) (mods-elements xml-string))))

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics [...]})`.
   Reports unmodelled top-level MODS elements as import loss. Parses once."
  [opts source]
  (let [ms   (mods-elements (source->string source))
        recs (vec (map-indexed #(record-of opts (inc %1) %2) ms))]
    {:records     recs
     :diagnostics (vec (mapcat #(ingest-losses (:id %1) %2) recs ms))}))

(def mapping
  "Declarative MODS→canonical mapping for the bibliographic core."
  [{:mapping/id :map/mods-title :mapping/from :mods/title :mapping/to :canon/title
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-uniform :mapping/from :mods/uniform-title :mapping/to :canon/uniform-title
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-name :mapping/from :mods/name :mapping/to :canon/agent
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-creator-name :mapping/from :mods/creator-name :mapping/to :canon/agent
    :mapping/transform [:trim]
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/mods-name-relator :mapping/from :mods/name-relator :mapping/to :canon/relator
    :mapping/doc "A name's MARC relator code, on the name's own fragment (ADR 0109)."}
   {:mapping/id :map/mods-name-authority :mapping/from :mods/name-authority :mapping/to :canon/agent-authority
    :mapping/doc "A name's `@valueURI`, the authority record of the name, on the name's own fragment (ADR 0110)."}
   {:mapping/id :map/mods-name-identifier :mapping/from :mods/name-identifier :mapping/to :canon/agent-id
    :mapping/doc "A name's `nameIdentifier`, an identifier of the agent, on the name's own fragment (ADR 0110)."}
   {:mapping/id :map/mods-publisher :mapping/from :mods/publisher :mapping/to :canon/agent
    :mapping/transform [:trim]
    :mapping/qualifier {:value :publisher :as :canon/role}}
   {:mapping/id :map/mods-date :mapping/from :mods/date-issued :mapping/to :canon/date
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-creation-date :mapping/from :mods/date-created :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :creation :as :canon/role}
    :mapping/doc "A `dateCreated`, the date of the resource's creation (ADR 0128)."}
   {:mapping/id :map/mods-unspecified-date :mapping/from :mods/date-unspecified :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :unspecified :as :canon/role}
    :mapping/doc "A `dateIssued` of an `originInfo` of an event MODS names and the floor does not (ADR 0128)."}
   {:mapping/id :map/mods-production-date :mapping/from :mods/date-production :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :production :as :canon/role}
    :mapping/doc "The `dateOther` of an `originInfo` of `eventType` production, the date of a production (ADR 0120)."}
   {:mapping/id :map/mods-distribution-date :mapping/from :mods/date-distribution :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :distribution :as :canon/role}
    :mapping/doc "The `dateOther` of an `originInfo` of `eventType` distribution (ADR 0120)."}
   {:mapping/id :map/mods-manufacture-date :mapping/from :mods/date-manufacture :mapping/to :canon/date
    :mapping/transform [:trim]
    :mapping/qualifier {:value :manufacture :as :canon/role}
    :mapping/doc "The `dateOther` of an `originInfo` of `eventType` manufacture (ADR 0120)."}
   {:mapping/id :map/mods-identifier :mapping/from :mods/identifier :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-abstract :mapping/from :mods/abstract :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}
   {:mapping/id :map/mods-contents :mapping/from :mods/table-of-contents :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :contents :as :canon/note-kind}}
   {:mapping/id :map/mods-performers :mapping/from :mods/performers-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :credits :as :canon/note-kind}}
   {:mapping/id :map/mods-production-credits :mapping/from :mods/production-credits-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :production-credits :as :canon/note-kind}}
   {:mapping/id :map/mods-bibliography :mapping/from :mods/bibliography-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :bibliography :as :canon/note-kind}}
   {:mapping/id :map/mods-thesis :mapping/from :mods/thesis-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :thesis :as :canon/note-kind}}
   {:mapping/id :map/mods-system-requirements :mapping/from :mods/system-requirements-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :system-requirements :as :canon/note-kind}}
   {:mapping/id :map/mods-access :mapping/from :mods/access-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :access :as :canon/note-kind}}
   {:mapping/id :map/mods-holding :mapping/from :mods/holding-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :holding :as :canon/note-kind}}
   {:mapping/id :map/mods-audience :mapping/from :mods/audience-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :audience :as :canon/note-kind}}
   {:mapping/id :map/mods-frequency :mapping/from :mods/frequency-note :mapping/to :canon/note
    :mapping/transform [:trim]
    :mapping/qualifier {:value :frequency :as :canon/note-kind}}
   {:mapping/id :map/mods-note :mapping/from :mods/note :mapping/to :canon/note
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-url :mapping/from :mods/url :mapping/to :canon/digital-object
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-access-condition :mapping/from :mods/access-condition :mapping/to :canon/rights
    :mapping/transform [:trim]}
   {:mapping/id :map/mods-digital-access-condition :mapping/from :mods/digital-access-condition :mapping/to :canon/rights
    :mapping/transform [:trim] :mapping/qualifier {:value :digital-surrogate :as :canon/rights-scope}}])

(def plugin
  "The MODS (LoC) XML importer plugin (ADR 0007)."
  {:plugin/spec-version 1
   :id                  :palomar/mods
   :input-format        :xml
   :mapping             mapping
   :importer            importer
   :doc                 "MODS (LoC) importer — bibliographic core onto the canonical floor; unmodelled top-level elements reported as import loss."})
