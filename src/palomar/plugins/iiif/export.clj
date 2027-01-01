(ns palomar.plugins.iiif.export
  "Canonical → IIIF Presentation 3.0 manifest exporter (WP-4) — the reverse of
   `palomar.plugins.iiif`, closing the **fifth and final** spoke round-trip (source
   manifest → canonical floor → manifest), after DC, MARC21 and MODS.

   IIIF describes a *digitised object*, so its floor mapping is the narrowest of the
   spokes: only `:canon/title` (→ `label`), `:canon/identifier` (→ the manifest
   `id`), `:canon/digital-object` (→ the `Image` bodies painted on canvases, the
   Image's own `rights`, `:canon/image-rights`, on the body and its Canvas's,
   `:canon/canvas-rights`, on the Canvas), `:canon/note` (→ `summary`; an
   attribution note with a label → `requiredStatement`, its label and value
   each in its own language), `:canon/rights` (→ `rights`) and the agents of
   role `:provider` with a URI id (→ `provider`). The exporter
   rebuilds exactly that manifest tree, and the loss report (ADR 0015) accounts
   the gap:

   - **export edge, `:dropped`** — the floor predicates IIIF has no home for. A
     manifest carries no bibliographic creator or date, so an agent that is not
     a provider and `:canon/date` (and any other non-IIIF floor predicate) cannot
     be expressed and are dropped. This is IIIF's floor-coverage gap, the
     converse of the importer's report-at-ingest. So is a rights statement that
     is no URI (IIIF `rights` MUST be one), any rights beyond the first, and a
     provider with no URI id (an Agent MUST have one), and the statements of the
     description (`:canon/statement`): this export writes no `metadata` pairs.
   - **export edge, `:under-specified`** — `summary` and `metadata` both collapsed
     onto `:canon/note` at import; on export notes are emitted as `summary`, so
     the summary/metadata distinction is not recoverable.

   A manifest is emitted only when it meets the Presentation 3.0 MUSTs: an HTTP(S)
   `id`, a `label` with at least one entry, and `items` with at least one Canvas;
   and each Canvas MUST have an extent, so an image is placed only when its
   `:canon/width`/`:canon/height` are known (the IIIF importer keeps them; a MARC
   856 URL has none). Otherwise nothing is emitted for the record and a warning
   loss names what is missing (`missing-required`) — no structurally plausible but
   invalid manifest. Titles and notes keep their `:canon/lang` in the language
   maps (`none` when the floor has no language).

   Output is a Presentation 3.0 manifest (`clojure.data.json`, slashes unescaped so
   URIs stay readable), re-importable through `palomar.plugins.iiif`; the manifest
   `id` is the first HTTP(S) URI among `:source` (the original manifest URI) and
   the identifiers, so the trip is id-stable.
   A Canvas keeps the id of the one the source painted the image on, and its
   painting annotations target it, with the region painted (ADR 0134): the
   images of one Canvas are written on one Canvas (ADR 0173); the
   AnnotationPage and Annotation ids are derived from the Canvas's, and are
   ignored by the importer (which reads only the `Image` body ids), so the
   trip is idempotent.
   Kept out of the plugin `:exporter` slot to avoid a require cycle — wired by
   `palomar.convert`."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.qualified :as qualified]))

(def ^:private context "http://iiif.io/api/presentation/3/context.json")

(def ^:private emitted-predicates
  "The canonical floor predicates the IIIF manifest can express (title, the id,
   the digitised images, a display summary, the rights, the providers among the
   agents). Any other floor content predicate is dropped on export — IIIF has no
   home for it; the agents that are not providers are reported one by one."
  #{:canon/title :canon/identifier :canon/digital-object :canon/note :canon/rights :canon/agent})

(def ^:private written-coords
  "The coords the IIIF export writes: languages, the Canvas extent, the rights
   of the Image body and of its Canvas, a note's kind and label (an attribution
   is the `requiredStatement`; another kind is reported, `export-losses`), an
   agent's role and id (a provider's), a rights statement's scope (one with
   none is reported, as the resource's own rights written as the manifest's)."
  #{:canon/lang :canon/width :canon/height :canon/image-rights :canon/canvas-rights :canon/note-kind
    :canon/note-label :canon/note-label-lang :canon/role :canon/agent-id :canon/rights-scope})

(defn- canon-literals [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value)))

(defn- occurrences
  "`{:value …coords}` for each `pred` literal of `record`, with the coords the
   IIIF export reads (`palomar.plugins.qualified`)."
  [record pred]
  (qualified/occurrences record pred (vec written-coords)))

(defn- lang-map
  "A IIIF 3.0 language map of `occs`, grouped by `:lang` in first-seen order; an
   occurrence with no language goes under `none`."
  [occs]
  (reduce (fn [m {value :value lang :canon/lang}] (update m (or lang "none") (fnil conj []) value))
          (array-map) occs))

(defn- placeable? [{width :canon/width height :canon/height}] (and (pos-int? width) (pos-int? height)))

(defn- manifest-base
  "Strip a trailing `/manifest(.json)` from the manifest URI to form a base for the
   synthesised canvas/annotation ids (which the importer ignores)."
  [id]
  (str/replace (str id) #"/manifest(\.json)?$" ""))

(defn- http-uri? [s] (and (string? s) (boolean (re-matches #"(?i)https?://\S+" s))))

(defn- painted-on
  "`{subject {:canvas uri :region xywh :choice c}}`: where the source painted
   each image of `record` (ADR 0031), from the evidence its fragment's values
   carry: the Canvas's id, the region when only part of it is painted, and
   the Choice of the Canvas it is an alternative of."
  [record]
  (into {} (for [a (:assertions record)
                 ev (get-in a [:provenance :evidence])
                 :let [uri (get-in ev [:source :uri])]
                 :when (http-uri? uri)]
             [(:subject a) {:canvas uri :choice (get-in ev [:source :choice]) :region (when (= :fragment (get-in ev [:selector :type])) (get-in ev [:selector :value]))}])))

(defn- digital-objects
  "The `:canon/digital-object` occurrences of `record`, each with where the
   source painted it (`painted-on`) under `::canvas`, `::region` and
   `::choice`."
  [record]
  (let [on   (painted-on record)
        live (remove model/out-of-force? (:assertions record))
        subj (map :subject (filter #(and (= :canon/digital-object (:predicate %)) (string? (:value %))) live))]
    (map (fn [o s] (let [{:keys [canvas region choice]} (get on s)]
                     (cond-> o canvas (assoc ::canvas canvas) region (assoc ::region region) choice (assoc ::choice choice))))
         (occurrences record :canon/digital-object) subj)))

(defn- image-body [{image-id :value rights :canon/image-rights}]
  (cond-> (array-map "id" image-id "type" "Image")
    (http-uri? rights) (assoc "rights" rights)))

(defn- paintings
  "The images of one Canvas grouped by the Annotation that paints them, in
   order: the alternatives of one Choice together, any other image alone."
  [images]
  (let [k (fn [i img] (if-let [c (::choice img)] [:choice c] [:image i]))
        ks (map-indexed k images)
        by (group-by first (map vector ks images))]
    (for [g (distinct ks)] (map second (by g)))))

(defn- canvas
  "The Canvas `images` are painted on (`by-canvas`): one, with one Annotation
   per painting (`paintings`), its `rights` (`:canon/canvas-rights`) on the
   Canvas, each Image's own (`:canon/image-rights`) on its body. The Canvas
   has the id of the one the source painted the images on, and each
   annotation targets it, with the region painted; an id is made from
   `base` only for an image whose source gave none (ADR 0134, 0173)."
  [base i images]
  (let [{width :canon/width height :canon/height cid ::canvas} (first images)
        cid    (or cid (str base "/canvas/" i))
        rights (some #(when (http-uri? (:canon/canvas-rights %)) (:canon/canvas-rights %)) images)
        anno   (fn [n imgs]
                 (let [region (::region (first imgs))]
                   (array-map
                    ;; the first keeps the id a Canvas of one image has
                    "id"         (str cid "/annotation" (when (pos? n) (str "/" (inc n))))
                    "type"       "Annotation"
                    "motivation" "painting"
                    "body"       (if (next imgs)
                                   (array-map "type" "Choice" "items" (mapv image-body imgs))
                                   (image-body (first imgs)))
                    "target"     (cond-> cid region (str "#" region)))))]
    (cond->
     (array-map
      "id"     cid
      "type"   "Canvas"
      "height" height
      "width"  width)
      rights (assoc "rights" rights)
      :always
      (assoc
       "items"  [(array-map
                  "id"    (str cid "/page")
                  "type"  "AnnotationPage"
                  "items" (vec (map-indexed anno (paintings images))))]))))

(defn- by-canvas
  "`images` grouped by the Canvas the source painted them on, in the order
   of each Canvas's first image; an image of no stated Canvas has its own."
  [images]
  (let [ks (map-indexed (fn [i img] (or (::canvas img) i)) images)
        by (group-by first (map vector ks images))]
    (for [k (distinct ks)] (map second (by k)))))

(defn- manifest-id
  "The manifest `id`: the first HTTP(S) URI among `:source` (the original
   manifest URI) and the `:canon/identifier`s — a MARC control number or an
   LCCN in `:source` is not a manifest id — else `:source`, for the message."
  [record]
  (or (first (filter http-uri? (cons (:source record) (canon-literals record :canon/identifier))))
      (:source record)))

(defn missing-required
  "The Presentation 3.0 MUSTs `record`'s manifest would miss, as a sorted vector of
   property names (`[]` when it can be emitted): an HTTP(S) `id`, a `label` with at
   least one entry, `items` with at least one Canvas (an image with a known extent)."
  [record]
  (let [id (manifest-id record)]
    (cond-> []
      (not (http-uri? id))                                             (conj "id")
      (empty? (occurrences record :canon/title))                     (conj "label")
      (not-any? placeable? (occurrences record :canon/digital-object)) (conj "items"))))

(defn- attribution
  "The note of `record` written as its `requiredStatement`: the first
   attribution note with a label (Presentation 3.0 allows one statement, and it
   MUST have a label: none is invented)."
  [record]
  (first (filter #(and (= :attribution (:canon/note-kind %)) (:canon/note-label %))
                 (occurrences record :canon/note))))

(defn- required-statement
  "The `requiredStatement` of an attribution: its label in the label's own
   language, its value in the value's."
  [{:keys [value] lang :canon/lang label :canon/note-label label-lang :canon/note-label-lang}]
  (array-map "label" {(or label-lang "none") [label]} "value" {(or lang "none") [value]}))

(defn- rights
  "The manifest `rights`: the first `:canon/rights` that is a URI."
  [record]
  (first (filter http-uri? (canon-literals record :canon/rights))))

(defn- rights-scope
  "The `:canon/rights-scope` of `record`'s rights statement `r`, if any."
  [record r]
  (some #(when (= r (:value %)) (:canon/rights-scope %)) (occurrences record :canon/rights)))

(defn- provider? [o] (and (= :provider (:canon/role o)) (http-uri? (:canon/agent-id o))))

(defn- providers
  "The `provider` Agents: each agent of role `:provider` with a URI id, as an
   Agent MUST have, its names a language map."
  [record]
  (let [ps (filter provider? (occurrences record :canon/agent))]
    (for [[id occs] (group-by :canon/agent-id ps)]
      (array-map "id" id "type" "Agent" "label" (lang-map occs)))))

(defn manifest
  "Build the IIIF Presentation 3.0 manifest map for `record` from its canonical
   floor, or `nil` when it would not be a valid manifest (`missing-required`)."
  [record]
  (when (empty? (missing-required record))
    (let [id     (manifest-id record)
          titles (occurrences record :canon/title)
          images (filter placeable? (digital-objects record))
          attrib (attribution record)
          notes  (remove #(= attrib %) (occurrences record :canon/note))
          rts    (rights record)
          provs  (vec (providers record))
          base   (manifest-base id)]
      ;; built from its pairs: an array map keeps its key order only up to
      ;; eight keys when assoc'ed to
      (apply array-map
             (cond-> ["@context" context
                      "id"       id
                      "type"     "Manifest"
                      "label"    (lang-map titles)]
               (seq notes) (conj "summary" (lang-map notes))
               rts         (conj "rights" rts)
               attrib      (conj "requiredStatement" (required-statement attrib))
               (seq provs) (conj "provider" provs)
               :always     (conj "items" (vec (map-indexed (fn [i imgs] (canvas base (inc i) imgs)) (by-canvas images)))))))))

(defn ->json
  "Render `record`'s canonical content as a IIIF Presentation 3.0 manifest JSON
   string, or `nil` if it carries nothing exportable."
  [record]
  (when-let [m (manifest record)]
    (json/write-str m :escape-slash false)))

;; --- loss accounting --------------------------------------------------------

(defn- value-loss [record field value message]
  (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field field :value value
            :message message}))

(defn- rights-losses
  "One `:dropped` per rights value not written: a manifest rights that is no URI
   or beyond the first, an image's rights that is no URI (`rights` MUST be one)."
  [record]
  (let [written (rights record)]
    (concat
     (for [r (distinct (canon-literals record :canon/rights)) :when (not= r written)]
       (value-loss record :canon/rights r
                   (str "rights " (pr-str r) (if (http-uri? r) " is not the first rights URI" " is no URI")
                        ": a IIIF manifest has one rights URI")))
     (when (and written (nil? (rights-scope record written)))
       [(dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/rights
                  :value written :aspect :qualifier
                  :message (str "rights " (pr-str written) " are the described resource's own; written as the rights of the IIIF manifest's content")})])
     (for [o (filter placeable? (occurrences record :canon/digital-object))
           [k what] [[:canon/image-rights "image"] [:canon/canvas-rights "Canvas"]]
           :let  [r (get o k)]
           :when (and (some? r) (not (http-uri? r)))]
       (value-loss record k r (str what " rights " (pr-str r) " is no URI: an Image or Canvas rights MUST be one"))))))

(defn- agent-losses
  "One `:dropped` per agent not written: one that is not a provider (a manifest
   names no creator or publisher), or a provider with no URI id."
  [record]
  (for [o (occurrences record :canon/agent) :when (not (provider? o))]
    (value-loss record :canon/agent (:value o)
                (if (= :provider (:canon/role o))
                  (str "provider " (pr-str (:value o)) " has no URI id: a IIIF Agent MUST have one")
                  (str "agent " (pr-str (:value o)) " (" (if-let [r (:canon/role o)] (name r) "no role")
                       ") has no IIIF home: a manifest names its providers only")))))

(defn- note-kind-losses
  "A note of a kind written to the `summary` keeps its text but not its kind."
  [record]
  (let [attrib (attribution record)]
    (for [o (occurrences record :canon/note)
          :when (and (:canon/note-kind o) (not= attrib o))]
      (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/note-kind
                :value (:canon/note-kind o) :aspect :qualifier
                :message (str "a " (name (:canon/note-kind o)) " note is written in the summary; its kind is not")}))))

;; No pair of `metadata` is written by this export, so a statement has no place.
(defn- statement-losses
  "One `:dropped` loss for the statements of the description (`:canon/statement`:
   title and responsibility, edition, publication, material, series, language,
   country…) a record carries: none is written in the manifest."
  [record]
  (when-let [parts (seq (filter #(and (contains? (cov/coord-bases (:predicate %)) :canon/statement)
                                      (not (cov/derived? %)))
                                (:assertions record)))]
    [(ledger/about
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :export
                :source-field :canon/statement
                :cause        :unimplemented
                :message      "the statements of the description are not written by the IIIF export: it writes no metadata pairs"})
      (map ledger/fact parts))]))

(defn export-losses
  "Loss for the canonical→IIIF projection (ADR 0015). A record whose manifest is
   not emitted has one `:dropped` warning naming the missing MUSTs, and every
   predicate it carries is unexpressed (`export-coverage/unexpressed`) — nothing
   else, as nothing was written. Otherwise: images with no Canvas extent, floor
   predicates IIIF cannot express (`:export :dropped`, e.g. date), each agent
   that is no provider with a URI id and each rights value not written
   (`:export :dropped`), the surplus identifiers beyond the single manifest `id`
   (`:export :dropped`), and the note collapse onto `summary`
   (`:export :under-specified`)."
  [record]
  (if-let [missing (seq (missing-required record))]
    (cons (dx/loss {:category     :dropped
                    :severity     :warning
                    :subject      (:id record)
                    :edge         :export
                    :source-field :iiif/manifest
                    :message      (str "no IIIF manifest emitted: Presentation 3.0 requires "
                                       (str/join ", " missing))})
          ;; with no canvas there is no manifest to write them in (ADR 0068)
          (map #(assoc-in % [:detail :loss/cause] :inexpressible)
               (concat (cov/unexpressed record #{} "IIIF") (statement-losses record))))
    (concat
     (when-let [n (seq (remove placeable? (occurrences record :canon/digital-object)))]
       [(dx/loss {:category     :dropped
                  :subject      (:id record)
                  :edge         :export
                  :source-field :canon/digital-object
                  :message      (str (count n) " digital object(s) with no canvas extent (width/height) — "
                                     "a IIIF Canvas must have one, so they are not placed")})])
     (cov/unexpressed record (into emitted-predicates written-coords) "IIIF")
     (statement-losses record)
     (rights-losses record)
     (agent-losses record)
     (note-kind-losses record)
     (when (> (count (canon-literals record :canon/identifier)) 1)
       [(dx/loss {:category     :dropped
                  :subject      (:id record)
                  :edge         :export
                  :source-field :canon/identifier
                  :cause        :inexpressible
                  :message      "a IIIF manifest carries a single id; surplus identifiers are dropped"})])
     ;; one per note written to the summary, naming it: an attribution written
     ;; as the requiredStatement is in no summary and is not covered (M1 review)
     (for [v (distinct (map :value (remove #(= (attribution record) %) (occurrences record :canon/note))))]
       (dx/loss {:category     :under-specified
                 :subject      (:id record)
                 :edge         :export
                 :source-field :canon/note
                 :value        v
                 :message      (str "note " (pr-str v) " emitted in the display-only summary; summary/metadata distinction not recoverable")})))))

(defn exporter
  "ADR 0007 exporter: render the canonical view of `records` as IIIF Presentation
   3.0 manifests and report the projection loss (ADR 0015).
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep ->json) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
