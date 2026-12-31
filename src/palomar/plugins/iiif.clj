(ns palomar.plugins.iiif
  "IIIF Presentation 3.0 manifest importer spoke (WP-4, ADR 0007/0009).

   The fifth importer and the first JSON one. A IIIF manifest describes a
   *digitised object* (a book, an image) as a tree: a language-mapped `label`, and
   `items` (Canvases) that nest AnnotationPage → Annotation → `body` (the Image).
   That nesting is past the two-segment shape adapter, so — like MODS — this is a
   focused parser: it flattens the manifest's core to native `:iiif/*` and a
   declarative IIIF→canonical mapping (ADR 0009) lifts it to the floor.

   ## Mapping to the canonical floor

   | IIIF                                   | canonical               |
   |----------------------------------------|-------------------------|
   | `label`, every string, per language    | `:canon/title` + `:canon/lang` |
   | `id` (the manifest URI)                | `:canon/identifier`     |
   | each painted Image body (see below)    | `:canon/digital-object` + `:canon/width`/`:canon/height` |
   | `summary`, every string, per language  | `:canon/note` + `:canon/lang` |
   | `metadata` (label: value)              | `:canon/note`           |
   | `rights` (a URI)                       | `:canon/rights` + `:canon/rights-scope :digital-surrogate` |
   | `requiredStatement` value / label      | `:canon/note` (`:canon/note-kind :attribution`) + `:canon/lang`; `:canon/note-label` + `:canon/note-label-lang` |
   | `provider`, each Agent's label         | `:canon/agent`, `:canon/role :provider` + `:canon/agent-id` (its `id`) + `:canon/lang` |
   | a painted Image body's `rights`        | `:canon/image-rights` on the image's `:canon/digital-object` |
   | its Canvas's `rights`                  | `:canon/canvas-rights` on the same           |

   Language maps are kept, not flattened: each string becomes a fragment
   carrying its `:canon/lang` (the IIIF `none` key means no language), the same
   shape a DC `xml:lang` title takes (ADR 0011). An image is read only where the
   spec paints it — Canvas → AnnotationPage → Annotation with motivation
   `painting` → body (a `Choice`'s items included) — and keeps its Canvas's
   `width`/`height`, the extent a Canvas MUST have, so the exporter can rebuild
   a valid Canvas. Thumbnails and other Images elsewhere in the tree are not
   images of the object.

   A IIIF manifest rarely carries a bibliographic creator (the cookbook fixtures
   carry none), so a creator-less manifest projects to a Manifestation + Expression
   (its title) and the digitised images, with **no Work** — the honest floor result
   for a digital surrogate (ADR 0013). `metadata` pairs are free-form display data
   (the spec is explicit they are not machine-actionable), so they map to notes,
   not to structured agent/date.

   Rights are read at their levels: the manifest's `rights` is the
   record's `:canon/rights`, scoped to the digital surrogate (they are the
   manifest's, not the work's); a painted Image body's `rights` and its
   Canvas's qualify that image, each apart, so each goes back where it was.
   The `requiredStatement` is an attribution note: its value with the value's
   language, its label apart (`:canon/note-label`) with the label's own
   language — no joined string is split again. Each `provider` Agent is an
   agent of role `:provider` carrying its `id`, so the exporter can rebuild the
   Agent it MUST be. A blank string is no value.

   ## Loss (no silent drop)

   Unmodelled top-level manifest keys (`behavior`, `navDate`,
   `seeAlso`, `structures`, …) are reported as import-edge `:loss/dropped`
   (ADR 0015); JSON-LD machinery (`@context`, `type`) is not content and is
   ignored. Inside `items`, every unmodelled Canvas key (`label`, `thumbnail`,
   `annotations`, `duration`, …), every non-painting Annotation and every painted
   body that is not an Image (Text, Sound, Video) is reported too, one loss per
   distinct kind, so the flattening of the Canvas tree is never silent.
   `metadata` and `requiredStatement` keep their first string per label and
   value, and a provider its first label; one with several languages is
   reported as `:coerced`; a requiredStatement with no label (invalid) is
   reported. A provider's `homepage`, `logo` and `seeAlso` are not on the floor
   and are reported, one loss per key; so is a `rights` that is not a string or
   is blank, and a Canvas's `rights` that no carried image takes (it paints no
   Image, or only one painted earlier).

   ## Scope (V1)

   - IIIF Presentation 3.0, one Record per Manifest; id from `:record-id`, else a
     slug of the manifest URI.
   - Import only; 2.x manifests and Collections are out of scope."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.record-id :as record-id]))

;; ---------------------------------------------------------------------------
;; JSON-LD navigation
;; ---------------------------------------------------------------------------

(defn- lang-entries
  "`[[lang string] …]` for a IIIF value, in document order. A 3.0 language map
   `{\"en\" [\"…\"]}` gives each string with its language (the `none` key, no
   language, gives nil); a plain string or array (2.x style) has no language."
  [v]
  (cond
    (string? v)     [[nil v]]
    (sequential? v) (for [s v :when (string? s)] [nil s])
    (map? v)        (for [[lang ss] v
                          s        (if (sequential? ss) ss [ss])
                          :when    (string? s)]
                      [(when (not= "none" lang) lang) s])
    :else           []))

(defn- first-lang [v] (second (first (lang-entries v))))

(defn- several-strings?
  "True when IIIF value `v` holds more than one string (several languages, or
   several strings in one language or a plain array): `first-lang` keeps one."
  [v]
  (< 1 (count (lang-entries v))))

(defn- filled-entries
  "`lang-entries` of `v` whose string is not blank: an empty string is no value."
  [v]
  (remove #(str/blank? (second %)) (lang-entries v)))

(defn- as-seq [v] (cond (sequential? v) v (some? v) [v] :else []))

(defn- painting? [anno]
  (some #{"painting"} (as-seq (get anno "motivation"))))

(defn- bodies
  "The body resources of an Annotation, a `Choice`'s alternatives included,
   each of these with the rank of its Choice in the Annotation as metadata
   (`::choice`)."
  [anno]
  (apply concat
         (map-indexed (fn [i b] (if (= "Choice" (get b "type"))
                                  (map #(vary-meta % assoc ::choice i) (filter map? (get b "items")))
                                  [b]))
                      (filter map? (as-seq (get anno "body"))))))

(defn- canvases [m] (filter #(and (map? %) (= "Canvas" (get % "type"))) (get m "items")))

(defn- annotations [canvas]
  (for [page (filter map? (get canvas "items"))
        anno (filter map? (get page "items"))]
    anno))

(defn- target-region
  "The `xywh=…` media fragment of an annotation's target (`…/canvas/1#xywh=0,0,10,20`),
   or nil when it paints the whole canvas."
  [anno]
  (let [t (get anno "target")
        t (if (map? t) (get t "id") t)]
    (when (string? t) (second (re-find #"#(xywh=[^&]+)" t)))))

(defn- rights-of
  "The `rights` of `x` when it is a string that is not blank, else nil."
  [x]
  (let [r (get x "rights")] (when (and (string? r) (not (str/blank? r))) r)))

(defn- painting-occurrences
  "`{:id :width :height :canvas :region :body-rights :canvas-rights}` for every
   painting of an Image on the manifest's canvases, in canvas order, repeats
   included. `:width`/`:height` are the Canvas's extent, `:canvas` its id,
   `:region` the painted `xywh` when the annotation targets part of it,
   `:body-rights` the Image body's own `rights` and `:canvas-rights` its
   Canvas's; `:choice`, the same for the alternatives of one Choice and for
   no other image of the Canvas, when it is one."
  [m]
  (for [canvas (canvases m)
        [i anno] (map-indexed vector (annotations canvas))
        :when  (painting? anno)
        body   (bodies anno)
        :when  (and (= "Image" (get body "type")) (string? (get body "id")))]
    {:id (get body "id") :width (get canvas "width") :height (get canvas "height")
     :canvas (get canvas "id") :region (target-region anno)
     :body-rights (rights-of body) :canvas-rights (rights-of canvas)
     :choice (when-let [c (::choice (meta body))] (str i "-" c))}))

(defn- painted-images
  "The paintings of `painting-occurrences`, first occurrence of an image id
   kept: the floor carries a digital object once. Each repeat is reported
   (`repeated-image-losses`)."
  [m]
  (reduce (fn [acc img] (if (some #(= (:id img) (:id %)) acc) acc (conj acc img))) [] (painting-occurrences m)))

(defn- repeated-image-losses
  "One `:dropped` loss per painting of an image already painted earlier in the
   manifest: the floor keeps the image once, with its first
   canvas, so the later canvas, and its region, is not carried."
  [rid m]
  (let [occ (painting-occurrences m)]
    (for [[i img] (map-indexed vector occ)
          :let [first-occ (first (filter #(= (:id img) (:id %)) (take i occ)))]
          :when first-occ]
      (dx/loss {:category :dropped :subject rid :edge :import :source-field :iiif/image
                :message (str "image " (:id img) " is painted again on canvas " (:canvas img)
                              (when (:region img) (str " (" (:region img) ")"))
                              "; only its first painting, on canvas " (:canvas first-occ) ", is carried")}))))

;; ---------------------------------------------------------------------------
;; Extraction to native :iiif/* assertions
;; ---------------------------------------------------------------------------

(def ^:private machinery-keys
  "JSON-LD keys that are structure, not content — never reported as loss."
  #{"@context" "type" "@type" "@id"})

(def ^:private handled-keys
  "Top-level manifest keys this V1 parser reads."
  #{"id" "label" "items" "summary" "metadata" "rights" "requiredStatement" "provider"})

(def ^:private handled-canvas-keys
  "Canvas keys this V1 parser reads (the extent, the painted content, the rights)."
  #{"id" "items" "width" "height" "rights"})

(def ^:private handled-agent-keys
  "Keys of a `provider` Agent this parser reads."
  #{"id" "label"})

(defn- assertion [rid pred v]
  (model/assertion {:subject    rid
                    :predicate  (keyword "iiif" pred)
                    :value      v
                    :provenance (model/provenance {:pass :ingest})}))

(defn- qualified
  "One occurrence of `pred` as a fragment (ADR 0011/0012): the record-level
   reference, the value on the fragment, and one coord per `coords` entry
   (`{\"lang\" \"en\"}` → `:iiif/lang`). The value carries `evidence` (ADR
   0031) when given. Returns `{:fragment :assertions}`."
  ([rid pred idx v coords] (qualified rid pred idx v coords nil))
  ([rid pred idx v coords evidence]
   (let [fid (model/mint-fragment-id rid [(keyword "iiif" pred) idx])]
     {:fragment   (model/fragment {:id fid :source [:json (keyword "iiif" pred) idx]})
      :assertions (into [(assertion rid pred (model/reference fid))
                         (cond-> (assertion fid pred v)
                           evidence (assoc-in [:provenance :evidence] [(assoc evidence :fragment fid)]))]
                        (for [[k cv] coords :when (some? cv)] (assertion fid k cv)))})))

(defn- image-evidence
  "Where an image is painted (ADR 0031): its canvas, as the selected resource,
   the region when only part of the canvas is painted (a W3C media fragment),
   and the Choice of the canvas it is an alternative of (ADR 0173)."
  [{:keys [canvas region choice]}]
  (when (string? canvas)
    (cond-> {:source (cond-> {:uri canvas} choice (assoc :choice choice))}
      region (assoc :selector {:type :fragment :value region
                               :conforms-to "http://www.w3.org/TR/media-frags/"}))))

(defn- manifest-content
  "`{:fragments :assertions}` — the native `:iiif/*` content of manifest `m`."
  [rid m]
  (let [langs  (fn [pred v] (map-indexed (fn [i [lang s]] (qualified rid pred i s {"lang" lang}))
                                         (lang-entries v)))
        images (map-indexed (fn [i {:keys [id width height body-rights canvas-rights] :as img}]
                              (qualified rid "image" i id
                                         {"width"         (when (pos-int? width) width)
                                          "height"        (when (pos-int? height) height)
                                          "image-rights"  body-rights
                                          "canvas-rights" canvas-rights}
                                         (image-evidence img)))
                            (painted-images m))
        ;; the requiredStatement: one attribution, its value with its
        ;; language, its label apart with the label's own language (no
        ;; joined string to split again)
        attrib (let [rs (get m "requiredStatement")
                     [llang l] (when (map? rs) (first (filled-entries (get rs "label"))))
                     [vlang v] (when (map? rs) (first (filled-entries (get rs "value"))))]
                 (when v [(qualified rid "required-statement" 0 v
                                     {"lang" vlang "required-statement-label" l "required-statement-label-lang" llang})]))
        provs  (keep-indexed (fn [i agent]
                               (when-let [[lang nm] (when (map? agent) (first (filled-entries (get agent "label"))))]
                                 (qualified rid "provider" i nm
                                            {"provider-id" (let [id (get agent "id")] (when (string? id) id))
                                             "lang"        lang})))
                             (as-seq (get m "provider")))
        quals  (concat (langs "label" (get m "label")) (langs "summary" (get m "summary")) images attrib provs)
        flat   (concat
                (when-let [id (get m "id")] [(assertion rid "id" id)])
                (when-let [r (rights-of m)] [(assertion rid "rights" r)])
                (for [pair (get m "metadata")
                      :let  [l (first-lang (get pair "label"))
                             v (first-lang (get pair "value"))]
                      :when (and l v)]
                  (assertion rid "metadata" (str l ": " v))))]
    {:fragments  (mapv :fragment quals)
     :assertions (vec (concat (mapcat :assertions quals) flat))}))

(defn- loss [rid field message]
  (dx/loss {:category :dropped :subject rid :edge :import :source-field field :message message}))

(defn- rights-losses
  "Import-edge losses of the rights: a `rights` (of the manifest, a Canvas or a
   body) that is not a string or is blank, and a Canvas's `rights` no carried
   image takes (the Canvas paints no Image the floor carries: none, or only a
   repeat of an image painted earlier)."
  [rid m]
  (let [cs     (canvases m)
        taken  (set (keep (fn [{:keys [canvas canvas-rights]}] (when canvas-rights [canvas canvas-rights])) (painted-images m)))
        bs     (for [c cs, a (annotations c) :when (painting? a), b (bodies a)] b)
        holders (concat [m] cs bs)]
    (concat
     (when (some #(and (some? (get % "rights")) (not (string? (get % "rights")))) holders)
       [(loss rid :iiif/rights "a rights that is not a string (a URI) is not carried")])
     (when (some #(and (string? (get % "rights")) (str/blank? (get % "rights"))) holders)
       [(loss rid :iiif/rights "an empty rights is no value; not carried")])
     (for [c cs
           :let  [r (rights-of c)]
           :when (and r (not (contains? taken [(get c "id") r])))]
       (loss rid :iiif/canvas-rights
             (str "Canvas " (get c "id") " rights " r " is not carried: the Canvas paints no image the floor carries"))))))

(defn- canvas-losses
  "Import-edge losses inside `items`: one per distinct unmodelled Canvas key, per
   distinct kind of non-painting Annotation, and per painted body that is not
   an Image, naming its id."
  [rid m]
  (let [cs (canvases m)]
    (concat
     (for [k     (distinct (mapcat keys cs))
           :when (not (or (contains? machinery-keys k) (contains? handled-canvas-keys k)))]
       (loss rid (keyword "iiif" (str "canvas-" k)) (str "Canvas " k " not modelled by the IIIF floor mapping")))
     (for [mv (distinct (for [c cs, a (annotations c) :when (not (painting? a))]
                          (str/join "," (as-seq (get a "motivation")))))]
       (loss rid :iiif/annotation (str "a non-painting annotation (motivation " (pr-str mv) ") is not carried")))
     ;; one per body, naming it when it has an id
     (for [b (distinct (for [c cs, a (annotations c) :when (painting? a)
                             b (bodies a) :when (not= "Image" (get b "type"))]
                         b))
           :let [t (str (get b "type")) id (get b "id")]]
       (dx/loss (cond-> {:category :dropped :subject rid :edge :import :source-field :iiif/painting-body
                         :message (str "a painted " t " body" (when (string? id) (str " " id)) " is not a digital image; not carried")}
                  (string? id) (assoc :value id))))
     (when (some #(= "Choice" (get % "type"))
                 (for [c cs, a (annotations c) :when (painting? a), b (as-seq (get a "body"))] b))
       [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :iiif/image
                  :message "a Choice's alternatives are carried as separate images; only a IIIF output says that they are alternatives"})])
     (when (some #(and (= "Image" (get % "type")) (not (string? (get % "id"))))
                 (for [c cs, a (annotations c) :when (painting? a), b (bodies a)] b))
       [(loss rid :iiif/image "a painted Image with no id cannot be carried")])
     (when (some (fn [c] (some #(and (some? (get c %)) (not (pos-int? (get c %)))) ["width" "height"])) cs)
       [(loss rid :iiif/canvas-extent "a Canvas width or height that is not a positive integer is not carried")])
     (rights-losses rid m))))

(defn- attribution-losses
  "The losses of the `requiredStatement`: none carried when it has no value
   string, a `:coerced` one when its label or value holds several strings."
  [rid m]
  (when-let [rs (get m "requiredStatement")]
    (if-not (and (map? rs) (seq (filled-entries (get rs "value"))))
      [(loss rid :iiif/requiredStatement "a requiredStatement with no value string is not carried")]
      (concat
       (when (empty? (filled-entries (get rs "label")))
         [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :iiif/required-statement
                    :message "a requiredStatement with no label (Presentation 3.0 requires one): its value is carried as an attribution with no label"})])
       (when (or (several-strings? (get rs "label")) (several-strings? (get rs "value")))
         [(dx/loss {:category :coerced :subject rid :edge :import :source-field :iiif/required-statement
                    :message "requiredStatement kept one string for its label and one for its value, each with its own language; the others are not carried"})])))))

(defn- provider-losses
  "The losses of the `provider` Agents: an Agent with no label is not carried,
   one with several label strings keeps one (`:coerced`), and each other key of
   an Agent (`homepage`, `logo`, `seeAlso`, …) is reported once."
  [rid m]
  (let [agents (as-seq (get m "provider"))]
    (concat
     (when (some #(not (and (map? %) (seq (filled-entries (get % "label"))))) agents)
       [(loss rid :iiif/provider "a provider with no label is not carried")])
     (when (some #(and (map? %) (several-strings? (get % "label"))) agents)
       [(dx/loss {:category :coerced :subject rid :edge :import :source-field :iiif/provider
                  :message "a provider kept one label string; the others are not carried"})])
     (for [k     (distinct (mapcat #(when (map? %) (keys %)) agents))
           :when (not (or (contains? machinery-keys k) (contains? handled-agent-keys k)))]
       (loss rid (keyword "iiif" (str "provider-" k)) (str "provider " k " not modelled by the IIIF floor mapping"))))))

(defn- ingest-losses
  "Import-edge losses (ADR 0015): one `:dropped` per unmodelled top-level content
   key, the losses inside `items` (`canvas-losses`), and one `:coerced` per
   string a `metadata` label or value holds beyond the one kept, naming it."
  [rid m]
  (concat
   (for [k (keys m)
         :when (and (not (contains? machinery-keys k))
                    (not (contains? handled-keys k)))]
     (loss rid (keyword "iiif" k) (str k " not modelled by the IIIF floor mapping (ADR 0003)")))
   (canvas-losses rid m)
   (repeated-image-losses rid m)
   ;; one per string a metadata label or value holds beyond the one kept,
   ;; naming it
   (for [pair (get m "metadata")
         k    ["label" "value"]
         [_ v] (rest (lang-entries (get pair k)))
         :when (not (str/blank? v))]
     (dx/loss {:category :coerced :subject rid :edge :import :source-field :iiif/metadata :value v
               :message (str "metadata kept one string per label and value; its " k " " (pr-str v) " is not carried")}))
   (attribution-losses rid m)
   (provider-losses rid m)))

;; ---------------------------------------------------------------------------
;; Record identity
;; ---------------------------------------------------------------------------

(defn- label
  "A short, readable label for a manifest URI: the last path segment, or the one
   before a trailing `manifest`/`manifest.json`."
  [uri]
  (let [segs (remove str/blank? (str/split (str uri) #"/"))
        segs (if (and (seq segs) (re-matches #"manifest(\.json)?" (last segs)))
               (butlast segs)
               segs)]
    (str/replace (record-id/slug (last segs)) #"^-+|-+$" "")))

(defn- record-id-of
  "`:iiif/m-<label>-h<digest>`: the label alone drops the host and most of the
   path, so two manifests ending in the same segment would collide; the digest
   of the full URI keeps the id injective."
  [opts m]
  (or (:record-id opts)
      (when-let [id (get m "id")] (record-id/from-uri "iiif" "m-" (label id) id))
      (throw (ex-info "IIIF manifest needs a :record-id or an id" {}))))

;; ---------------------------------------------------------------------------
;; Importer (ADR 0007) + mapping + plugin
;; ---------------------------------------------------------------------------

(defn- source->string [source]
  (cond
    (string? source) source
    (map? source)    (case (:source/kind source)
                       :string (:source/value source)
                       :file   (input/text (io/file (:source/value source)))
                       (throw (ex-info "Unsupported source kind for IIIF"
                                       {:kind (:source/kind source)})))
    :else (throw (ex-info "IIIF importer expects a string or tagged source"
                          {:source source}))))

(defn- manifest [json-string]
  (let [m (json/read-str json-string)]
    (when-not (map? m)
      (throw (ex-info "IIIF importer expects a JSON object (a Manifest)" {})))
    m))

(defn- record-of [opts m]
  (let [rid                          (record-id-of opts m)
        {:keys [fragments assertions]} (manifest-content rid m)]
    (model/record {:id         rid
                   :kind       (or (:kind opts) :iiif/manifest)
                   :source     (get m "id")
                   :fragments  fragments
                   :assertions assertions})))

(defn ingest
  "Parse a IIIF Presentation 3.0 manifest `json-string` into a one-Record vector
   carrying native `:iiif/*` assertions. `opts` may carry `:record-id` and `:kind`."
  [json-string opts]
  [(record-of opts (manifest json-string))])

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics [...]})`.
   Reports unmodelled top-level manifest keys as import loss."
  [opts source]
  (let [m (manifest (source->string source))]
    {:records     [(record-of opts m)]
     :diagnostics (vec (ingest-losses (record-id-of opts m) m))}))

(def mapping
  "Declarative IIIF→canonical mapping for the manifest core. An image has three
   coords (width, height, rights) and a rule carries one qualifier, so it takes
   three rules; their identical value renames collapse at merge (ADR 0008). So
   do the attribution (its kind, its language) and a provider (its role, its
   id, its language)."
  [{:mapping/id :map/iiif-label :mapping/from :iiif/label :mapping/to :canon/title
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/lang :as :canon/lang}}
   {:mapping/id :map/iiif-id :mapping/from :iiif/id :mapping/to :canon/identifier
    :mapping/transform [:trim]}
   {:mapping/id :map/iiif-image :mapping/from :iiif/image :mapping/to :canon/digital-object
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/width :as :canon/width}}
   {:mapping/id :map/iiif-image-height :mapping/from :iiif/image :mapping/to :canon/digital-object
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/height :as :canon/height}}
   {:mapping/id :map/iiif-summary :mapping/from :iiif/summary :mapping/to :canon/note
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/lang :as :canon/lang}}
   {:mapping/id :map/iiif-metadata :mapping/from :iiif/metadata :mapping/to :canon/note
    :mapping/transform [:trim]}
   ;; rights at their levels, the attribution and the provider
   ;; a manifest's rights are the digital surrogate's, not the work's
   {:mapping/id :map/iiif-rights :mapping/from :iiif/rights :mapping/to :canon/rights
    :mapping/transform [:trim] :mapping/qualifier {:value :digital-surrogate :as :canon/rights-scope}}
   {:mapping/id :map/iiif-image-rights :mapping/from :iiif/image :mapping/to :canon/digital-object
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/image-rights :as :canon/image-rights}}
   {:mapping/id :map/iiif-canvas-rights :mapping/from :iiif/image :mapping/to :canon/digital-object
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/canvas-rights :as :canon/canvas-rights}}
   {:mapping/id :map/iiif-required-statement :mapping/from :iiif/required-statement :mapping/to :canon/note
    :mapping/transform [:trim] :mapping/qualifier {:value :attribution :as :canon/note-kind}}
   {:mapping/id :map/iiif-required-statement-lang :mapping/from :iiif/required-statement :mapping/to :canon/note
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/lang :as :canon/lang}}
   {:mapping/id :map/iiif-required-statement-label :mapping/from :iiif/required-statement :mapping/to :canon/note
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/required-statement-label :as :canon/note-label}}
   {:mapping/id :map/iiif-required-statement-label-lang :mapping/from :iiif/required-statement :mapping/to :canon/note
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/required-statement-label-lang :as :canon/note-label-lang}}
   {:mapping/id :map/iiif-provider :mapping/from :iiif/provider :mapping/to :canon/agent
    :mapping/transform [:trim] :mapping/qualifier {:value :provider :as :canon/role}}
   {:mapping/id :map/iiif-provider-id :mapping/from :iiif/provider :mapping/to :canon/agent
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/provider-id :as :canon/agent-id}}
   {:mapping/id :map/iiif-provider-lang :mapping/from :iiif/provider :mapping/to :canon/agent
    :mapping/transform [:trim] :mapping/qualifier {:from :iiif/lang :as :canon/lang}}])

(def plugin
  "The IIIF Presentation 3.0 manifest importer plugin (ADR 0007)."
  {:plugin/spec-version 1
   :id                  :palomar/iiif
   :input-format        :json
   :mapping             mapping
   :importer            importer
   :doc                 "IIIF Presentation 3.0 manifest importer — label/id/images, rights, attribution and provider onto the canonical floor; unmodelled keys reported as import loss."})
