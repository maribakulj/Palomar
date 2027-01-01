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

   Every value of the document that is not read is a named import loss
   (`palomar.plugins.unread`, ADR 0205), wherever it is: a manifest's
   `behavior`, a Canvas's `label`, an image's `service`, `format` or size, an
   alternative's label, a metadata pair with no label, a Canvas that paints no
   image, a non-painting Annotation, a painted body that is not an Image. Only
   `ignored` is left out. `metadata`, `requiredStatement` and a provider's
   label keep one string; each other one is a `:coerced` loss.

   An annotation that paints part of its Canvas says so with a media fragment
   on its target or with a FragmentSelector: both are read.

   ## Scope (V1)

   - IIIF Presentation 3.0, one Record per Manifest; id from `:record-id`, else a
     slug of the manifest URI.
   - A 2.x manifest, a Collection or any other JSON is refused, by name."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.record-id :as record-id]
            [palomar.plugins.unread :as unread]))

;; ---------------------------------------------------------------------------
;; JSON-LD navigation
;; ---------------------------------------------------------------------------

(defn- at
  "The node under key `k` of the JSON node `[value path]`, nil when it has none."
  [[v path] k]
  (when-some [x (when (map? v) (get v k))] [x (conj path k)]))

(defn- each
  "The nodes of the array `node`, or the node itself when it is no array."
  [[v path :as node]]
  (cond (nil? node)     []
        (sequential? v) (map-indexed (fn [i x] [x (conj path i)]) v)
        :else           [node]))

(defn- lang-entries
  "`[[lang string path] …]` for a IIIF value node, in document order: a
   language map `{\"en\" [\"…\"]}` gives each string with its language (the
   `none` key, no language, gives nil); a plain string or array has none."
  [[v path :as node]]
  (if (map? v)
    (for [lang  (keys v)
          [s p] (each (at node lang))
          :when (string? s)]
      [(when (not= "none" lang) lang) s (if (string? (get v lang)) (conj path lang) p)])
    (for [[s p] (each node) :when (string? s)] [nil s p])))

(defn- filled-entries
  "`lang-entries` whose string is not blank: an empty string is no value."
  [node]
  (remove #(str/blank? (second %)) (lang-entries node)))

(defn- string-at
  "The node under `k` of `node` when it is a string that is not blank."
  [node k]
  (let [[v :as n] (at node k)] (when (and (string? v) (not (str/blank? v))) n)))

(defn- of-type? [t [v]] (and (map? v) (= t (get v "type"))))

(defn- painting? [[anno]]
  (boolean (some #{"painting"} (let [m (get anno "motivation")] (if (sequential? m) m [m])))))

(defn- bodies
  "`[[body choice] …]`, the body nodes of an Annotation, each alternative of
   a `Choice` with the rank of its Choice in the Annotation."
  [anno]
  (mapcat (fn [i b] (if (of-type? "Choice" b) (map #(vector % i) (each (at b "items"))) [[b nil]]))
          (range) (filter (comp map? first) (each (at anno "body")))))

(defn- canvases [m] (filter #(of-type? "Canvas" %) (each (at m "items"))))

(defn- annotations [canvas]
  (for [page (each (at canvas "items"))
        anno (each (at page "items"))
        :when (map? (first anno))]
    anno))

(defn- region-of
  "The `xywh=…` dimension of a media fragment (`t=0,3&xywh=0,0,10,20`), or nil."
  [fragment]
  (some #(re-matches #"xywh=.+" %) (str/split (str fragment) #"&")))

(defn- target
  "`{:region :read}` of the target of an annotation of the Canvas `cid`: the
   `xywh=…` of the part it paints, from the target's own fragment or from the
   FragmentSelector of a SpecificResource, nil when it paints the whole; and
   the paths this reads. A target that says something else too (a time,
   another selector, another Canvas) is not in `:read`: it is reported."
  [anno cid]
  (let [[t :as node]     (at anno "target")
        source           (if (map? t) (or (string-at node "source") (string-at (at node "source") "id") (string-at node "id")) node)
        [base fragment]  (str/split (str (first source)) #"#" 2)
        selectors        (filter #(of-type? "FragmentSelector" %) (each (at node "selector")))
        value            #(get (first %) "value")
        said?            (fn [f] (or (nil? f) (= f (region-of f))))]
    {:region (some region-of (cons fragment (map value selectors)))
     :read   (concat (when (and (= base cid) (said? fragment)) [(second source)])
                     (for [s selectors, k ["value" "conformsTo"] :when (said? (value s))] (conj (second s) k)))}))

(defn- paintings
  "Every painting of an Image on the manifest's canvases, in canvas order,
   repeats included: `{:id :width :height :canvas :region :body-rights
   :canvas-rights}` and the paths it is read at, `:read`. `:width`/`:height`
   are the Canvas's extent, `:canvas` its id, `:region` the painted `xywh`
   when the annotation targets part of it, `:body-rights` the Image body's own
   `rights` and `:canvas-rights` its Canvas's; `:choice`, the same for the
   alternatives of one Choice and for no other image of the Canvas, when it
   is one. An image painted earlier has that painting's canvas as `:again`:
   the floor carries a digital object once."
  [m]
  (let [all (for [canvas (canvases m)
                  [i anno] (map-indexed vector (annotations canvas))
                  :when  (painting? anno)
                  [body choice] (bodies anno)
                  :let   [id     (string-at body "id")
                          extent (fn [k] (let [[v :as n] (at canvas k)] (when (pos-int? v) n)))
                          [w h]  [(extent "width") (extent "height")]
                          cid    (string-at canvas "id")
                          [br cr] [(string-at body "rights") (string-at canvas "rights")]
                          {:keys [region read]} (target anno (first cid))]
                  :when  (and id (of-type? "Image" body))]
              {:id (first id) :width (first w) :height (first h) :canvas (first cid) :region region
               :body-rights (first br) :canvas-rights (first cr) :choice (when choice (str i "-" choice))
               :read (into (vec read) (keep second) (into [id w h cid br cr] (each (at anno "motivation"))))})]
    (second (reduce (fn [[seen out] {:keys [id canvas] :as p}]
                      [(if (contains? seen id) seen (assoc seen id canvas))
                       (conj out (cond-> p (contains? seen id) (assoc :again (get seen id)) (contains? seen id) (assoc :again? true)))])
                    [{} []] all))))

;; ---------------------------------------------------------------------------
;; Extraction to native :iiif/* assertions
;; ---------------------------------------------------------------------------

(def ^:private ignored
  "What this reader does not report, and why (`palomar.plugins.unread`)."
  {"@context"      "the JSON-LD context, the same for every manifest"
   "type"          "the class of a node, which decides how it is read"
   "page-id"       "an AnnotationPage names nothing the record says of the object"
   "annotation-id" "nor does an Annotation"})

(defn- field
  "The name of the leaf at `path` of manifest `m`: its key, under the part of
   the tree it is in (`canvas-label`, `body-service`, `provider-homepage`);
   `annotation` in an Annotation that paints nothing, `painting-body` in a
   painted body that is no Image."
  [m path]
  (let [ks     (vec (filter string? path))
        within (fn [part n] (if-let [k (get ks n)] (str part "-" k) part))
        ;; the path of the Annotation: items i items j items k
        anno   (when (= ["items" "items" "items"] (vec (take 3 ks))) (get-in m (take 6 path)))
        body   (when (= "body" (get ks 3))
                 (let [b (take-while #(or (integer? %) (= "items" %)) (drop 7 path))]
                   [(get-in m (concat (take 7 path) b)) (+ 4 (count (filter string? b)))]))]
    (cond
      (#{["items" "width"] ["items" "height"]} ks)   "canvas-extent"
      (and (map? anno) (not (painting? [anno])))     "annotation"
      (and body (#{"Image" "Choice"} (get (first body) "type"))) (within "body" (second body))
      body                                           "painting-body"
      anno                                           (within "annotation" 3)
      (= ["items" "items"] (take 2 ks))              (within "page" 2)
      (= "items" (first ks))                         (within "canvas" 1)
      (= "provider" (first ks))                      (within "provider" 1)
      :else                                          (first ks))))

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

(defn- kept-one
  "One `:coerced` loss per string of `node` beyond the one kept, naming it."
  [rid field what node]
  (for [[_ s] (rest (filled-entries node))]
    (dx/loss {:category :coerced :subject rid :edge :import :source-field field :value s
              :message (str what " kept one string; " (pr-str s) " is not carried")})))

(defn- content
  "`{:fragments :assertions :read :losses}`: the native `:iiif/*` content of
   manifest `m`, the paths it was read at, and what the reading itself
   loses (one string kept of several, an image painted twice, a Choice)."
  [rid manifest]
  (let [m       [manifest []]
        langs   (fn [pred k] (map-indexed (fn [i [lang s p]] (assoc (qualified rid pred i s {"lang" lang}) :read [p]))
                                          (lang-entries (at m k))))
        shown   (paintings m)
        images  (map-indexed (fn [i {:keys [id width height body-rights canvas-rights read] :as img}]
                               (assoc (qualified rid "image" i id
                                                 {"width" width "height" height
                                                  "image-rights" body-rights "canvas-rights" canvas-rights}
                                                 (image-evidence img))
                                      :read read))
                             (remove :again? shown))
        again   (for [{:keys [id canvas region again read]} (filter :again? shown)]
                  {:read   read
                   :losses [(dx/loss {:category :dropped :subject rid :edge :import :source-field :iiif/image
                                      :message (str "image " id " is painted again on canvas " canvas (when region (str " (" region ")"))
                                                    "; only its first painting, on canvas " again ", is carried")})]})
        ;; the requiredStatement: one attribution, its value with its
        ;; language, its label apart with the label's own language (no
        ;; joined string to split again)
        rs      (at m "requiredStatement")
        attrib  (let [[label value] [(at rs "label") (at rs "value")]
                      [llang l] (first (filled-entries label))
                      [vlang v] (first (filled-entries value))]
                  (when v
                    [(assoc (qualified rid "required-statement" 0 v
                                       {"lang" vlang "required-statement-label" l "required-statement-label-lang" llang})
                            :read   (map last (mapcat filled-entries [label value]))
                            :losses (concat
                                     (mapcat #(kept-one rid :iiif/required-statement "a requiredStatement's label or value" %) [label value])
                                     (when-not l
                                       [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :iiif/required-statement
                                                  :message "a requiredStatement with no label (Presentation 3.0 requires one): its value is carried as an attribution with no label"})])))]))
        provs   (keep-indexed (fn [i agent]
                                (let [label (at agent "label") id (string-at agent "id")]
                                  (when-let [[lang nm] (first (filled-entries label))]
                                    (assoc (qualified rid "provider" i nm {"provider-id" (first id) "lang" lang})
                                           :read   (cons (second id) (map last (filled-entries label)))
                                           :losses (kept-one rid :iiif/provider "a provider's label" label)))))
                              (each (at m "provider")))
        flat    (concat
                 (for [k ["id" "rights"] :let [[v p] (string-at m k)] :when v]
                   {:assertions [(assertion rid k v)] :read [p]})
                 (for [pair (each (at m "metadata"))
                       :let [[label value] [(at pair "label") (at pair "value")]
                             [llang l] (first (filled-entries label))
                             [vlang v] (first (filled-entries value))]
                       :when (and l v)]
                   {:assertions [(assertion rid "metadata" (str l ": " v))]
                    :read       (map last (mapcat filled-entries [label value]))
                    :losses     (concat (mapcat #(kept-one rid :iiif/metadata "a metadata label or value" %) [label value])
                                        (for [lang (distinct (remove nil? [llang vlang]))]
                                          (dx/loss {:category :dropped :subject rid :edge :import :source-field :iiif/metadata-lang
                                                    :aspect :qualifier :value lang
                                                    :message (str "the language " (pr-str lang) " of a metadata label or value is not carried")})))}))
        painted (for [c (canvases m), a (annotations c) :when (painting? a)] a)
        tree    [{:losses (concat
                           (when (some (fn [a] (some #(of-type? "Choice" %) (each (at a "body")))) painted)
                             [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :iiif/image
                                        :message "a Choice's alternatives are carried as separate images; only a IIIF output says that they are alternatives"})])
                           (when (some (fn [[b]] (and (of-type? "Image" b) (not (string-at b "id")))) (mapcat bodies painted))
                             [(dx/loss {:category :dropped :subject rid :edge :import :source-field :iiif/image
                                        :message "a painted Image with no id cannot be carried"})]))}]
        quals   (concat (langs "label" "label") (langs "summary" "summary") images attrib provs)
        parts   (concat quals flat again tree)]
    {:fragments  (mapv :fragment quals)
     :assertions (vec (mapcat :assertions parts))
     :read       (into #{} (mapcat :read) parts)
     :losses     (vec (distinct (mapcat :losses parts)))}))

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

(defn- manifest
  "The Presentation 3.0 Manifest `json-string` holds. Any other JSON is an
   error that says what it is."
  [json-string]
  (let [m    (input/json-value json-string)
        kind (when (map? m) (or (get m "type") (get m "@type")))]
    (when-not (and (map? m) (= "Manifest" (get m "type")))
      (throw (ex-info (str "IIIF importer expects a Presentation 3.0 Manifest (type \"Manifest\"), not "
                           (case kind
                             nil "a JSON value of no stated type"
                             "Collection" "a Collection: convert each Manifest it lists"
                             "sc:Manifest" "a Presentation 2 one: upgrade it to 3.0 first"
                             (str "a " kind)))
                      {:type kind})))
    m))

(defn- read-manifest
  "`{:record :losses}` of manifest `m`: what its reading loses, then every
   value of the document it does not read (ADR 0205)."
  [opts m]
  (let [rid (record-id-of opts m)
        {:keys [fragments assertions read losses]} (content rid m)]
    {:record (model/record {:id         rid
                            :kind       (or (:kind opts) :iiif/manifest)
                            :source     (get m "id")
                            :fragments  fragments
                            :assertions assertions})
     :losses (into losses (unread/losses {:subject rid :format "iiif" :label "IIIF" :read read :ignored ignored}
                                         (unread/json-leaves m [] #(field m %))))}))

(defn ingest
  "Parse a IIIF Presentation 3.0 manifest `json-string` into a one-Record vector
   carrying native `:iiif/*` assertions. `opts` may carry `:record-id` and `:kind`."
  [json-string opts]
  [(:record (read-manifest opts (manifest json-string)))])

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics [...]})`.
   Every value of the manifest it does not read is an import loss."
  [opts source]
  (let [{:keys [record losses]} (read-manifest opts (manifest (source->string source)))]
    {:records [record] :diagnostics losses}))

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
