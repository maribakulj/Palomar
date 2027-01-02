(ns palomar.model
  "Canonical internal representation (IR).

   Defines schemas and constructors for Record, Assertion, Value, Provenance,
   Diagnostic, Repair and Fragment. No logic lives here — only data shapes,
   constructors, and shape-level predicates.

   The model knows only the structural vocabulary (`:meta/*`). Documentary
   predicates (title, agent, date, ...) live in `palomar.plugins.canonical`
   or in format-specific plugins.

   See ADR 0001 (assertion-based IR), ADR 0003 (vocabulary layering) and
   ADR 0005 (status model)."
  (:require [clojure.string :as str]
            [malli.core :as m]
            [palomar.text :as text]))

;; ---------------------------------------------------------------------------
;; Structural vocabulary
;;
;; The closed set of predicates the core itself recognizes. Anything else
;; comes from plugins. See ADR 0003.
;; ---------------------------------------------------------------------------

(def meta-id         :meta/id)
(def meta-kind       :meta/kind)
(def meta-source     :meta/source)
(def meta-fragment   :meta/fragment)
(def meta-diagnostic :meta/diagnostic)
(def meta-provenance :meta/provenance)

(def structural-vocabulary
  #{meta-id meta-kind meta-source meta-fragment meta-diagnostic meta-provenance})

(defn structural?
  "True if `predicate` belongs to the core's structural vocabulary."
  [predicate]
  (contains? structural-vocabulary predicate))

;; ---------------------------------------------------------------------------
;; Statuses (ADR 0005)
;;
;; Two disjoint families: machine truth and human workflow.
;; ---------------------------------------------------------------------------

(def machine-statuses  #{:asserted :proposed :retracted :superseded})
(def workflow-statuses #{:accepted :rejected :needs-review :conflicted})
(def statuses          (into machine-statuses workflow-statuses))

(def ^:private out-of-force-status? #{:rejected :superseded :retracted})

(defn machine-status? [s] (contains? machine-statuses s))
(defn workflow-status? [s] (contains? workflow-statuses s))

;; ---------------------------------------------------------------------------
;; Scalar schemas
;; ---------------------------------------------------------------------------

(def Severity
  [:enum :error :warning :info])

(def Phase
  "The five phases of the pipeline: ingest → normalize → validate → infer →
   repair (ADR 0004, ADR 0020). `:infer` and `:repair` emit proposals
   (ADR 0005); the `:repair` phase additionally carries repair operations
   that `apply-repairs` surfaces for human curation — never auto-applied in
   V1. Projection to target formats is done by exporters after the pipeline,
   not as a phase."
  [:enum :ingest :normalize :validate :infer :repair])

(def Status
  (into [:enum] statuses))

(def Confidence
  [:and :double [:>= 0.0] [:<= 1.0]])

(def Id
  "A subject or record identifier. Opaque to the core."
  [:or :keyword :string :uuid])

(def Predicate
  "An assertion predicate. Always a keyword; the core does not interpret
   namespaces."
  :keyword)

;; ---------------------------------------------------------------------------
;; Provenance
;; ---------------------------------------------------------------------------

(def Evidence
  "One attestation of an assertion in a source (ADR 0031): where in which
   document the value was read. `:source` names the document (`:uri`,
   `:version`, `:sha256`, `:retrieved`, as known); `:fragment` the record
   fragment holding it; `:selector` the place inside, as a W3C Web Annotation
   selector in data (`{:type :xpath :value \"…\"}`, `{:type :fragment :value
   \"xywh=…\" :conforms-to …}`, `{:type :text-quote :exact …}`, `:refined-by`
   for a selector inside a selector). Every key is optional; the shapes of
   source and selector are the producer's, opaque to the core."
  [:map
   [:source {:optional true} [:map-of :keyword :any]]
   [:fragment {:optional true} Id]
   [:selector {:optional true} [:map-of :keyword :any]]])

(def Provenance
  "Where an assertion came from. All fields optional; a bare `{}` is valid
   (e.g. for hand-constructed test data). `:bindings` is the rule match that
   produced the item (variable → value). `:also` lists the other provenances
   that derived the same fact: the runtime keeps one assertion per fact
   (ADR 0008) but every path of proof. `:evidence` lists where the
   value is attested in its sources (ADR 0031) — the documentary provenance, as
   opposed to the transformation one the other keys describe."
  [:map
   [:source {:optional true} :any]
   [:pass {:optional true} Phase]
   [:rule {:optional true} :keyword]
   [:derivation {:optional true} [:vector Id]]
   [:timestamp {:optional true} inst?]
   [:bindings {:optional true} :map]
   [:evidence {:optional true} [:vector Evidence]]
   [:also {:optional true} [:vector :map]]])

;; ---------------------------------------------------------------------------
;; Fragment (pointer into raw source)
;; ---------------------------------------------------------------------------

(def Fragment
  [:map
   [:id Id]
   [:source :any]
   [:locator {:optional true} :any]
   [:raw {:optional true} :string]])

;; ---------------------------------------------------------------------------
;; Entity (synthesized subject — ADR 0014 / 0016 / 0017)
;;
;; A minted entity is a subject the pipeline *synthesizes* (a Work, an
;; Expression…) that exists in no single source — unlike a Fragment, which
;; points into raw source. Entities are first-class subjects (see
;; `known-subjects`); their identity is content-based (`mint-entity-id`), so the
;; same entity minted independently from two records collapses by id at merge
;; (ADR 0008). The `:kind` is an opaque keyword supplied by a plugin (e.g.
;; `:lrmoo/work`); the core never interprets it.
;; ---------------------------------------------------------------------------

(def Entity
  [:map
   [:id Id]
   [:kind :keyword]
   ;; Optional *external* authority IRI for this entity (e.g. an ISNI), distinct
   ;; from `:id` which is the *internal* content-derived key used for
   ;; clustering/dedup (`mint-entity-id`). Set only when a source or a
   ;; reconciliation states an IRI that names the entity itself; RDF export
   ;; prefers it over a synthetic `urn:palomar:` IRI. An IRI built from a
   ;; record's identifier (a data.bnf.fr IRI from an ARK) is none: it names the
   ;; institution's description, not the entity (ADR 0013, 0158).
   [:iri {:optional true} :string]
   ;; Optional identifiers the source states for this entity (an INTERMARC-NG
   ;; entity record's ARK): they fix it, and are written as its identifiers,
   ;; never as its IRI (ADR 0158).
   [:identifiers {:optional true} [:vector :string]]
   ;; Optional entity type its authority states (\"person\", \"corporateBody\",
   ;; \"family\", or the authority's own term): on a `:reconcile/authority`
   ;; entity, what the export of an identity claim checks (ADR 0061).
   [:entity-type {:optional true} :string]
   ;; Optional input the id was minted from, `[kind key]` (`mint-entity-id`'s
   ;; arguments: the kind minted under, which a projection may later refine,
   ;; and the canonical key, a string or a vector of parts). Kept so that the
   ;; id can be computed again under another scheme (ADR 0066); absent on an
   ;; entity whose id was not minted from a key (an IRI kept as is, an id read
   ;; from an older document).
   [:key {:optional true} [:tuple :keyword [:or [:string {:min 1}] [:vector {:min 1} :any]]]]
   [:provenance {:optional true} Provenance]])

;; ---------------------------------------------------------------------------
;; Fragment identity (ADR 0012)
;;
;; Fragments minted by importers need stable, distinct, reproducible ids.
;; The canonical scheme encodes the owning record id and a locator path
;; into a `:frag`-namespaced keyword. The single sanctioned constructor
;; is `mint-fragment-id`; plugins do not roll their own.
;; ---------------------------------------------------------------------------

(defn- encode-locator-segment
  "Encode one locator segment as a string. Predicate segments are
   namespaced keywords (`:ns/name` → `\"ns-name\"`); index segments are
   non-negative integers (decimal string)."
  [seg]
  (cond
    (and (keyword? seg) (namespace seg))
    (let [seg-ns (namespace seg)
          seg-nm (name seg)]
      (when (str/includes? seg-ns "-")
        (throw (ex-info "Locator predicate namespace must not contain '-' — it is the ns/name separator in fragment ids, so a hyphen there breaks injectivity (ADR 0012)"
                        {:segment seg})))
      (when (or (str/includes? seg-ns ".") (str/includes? seg-nm "."))
        (throw (ex-info "Locator predicate must not contain '.' — it is the path separator in fragment ids (ADR 0012)"
                        {:segment seg})))
      (str seg-ns "-" seg-nm))

    (and (int? seg) (not (neg? seg)))
    (str seg)

    (keyword? seg)
    (throw (ex-info "Locator predicate segments must be namespaced keywords (ADR 0001)"
                    {:segment seg}))

    :else
    (throw (ex-info "Locator segments must be namespaced keywords or non-negative integers"
                    {:segment seg}))))

(defn- validate-locator!
  "Reject locators that do not match the ADR 0012 schema: a non-empty
   sequence alternating namespaced predicate keywords and non-negative
   integer occurrence indices, with even total length."
  [locator]
  (when-not (sequential? locator)
    (throw (ex-info "Locator must be a sequential collection" {:locator locator})))
  (when (empty? locator)
    (throw (ex-info "Locator must be non-empty" {:locator locator})))
  (when (odd? (count locator))
    (throw (ex-info "Locator must alternate predicate keywords and integer indices (even length)"
                    {:locator locator})))
  (doseq [[i seg] (map-indexed vector locator)]
    (if (even? i)
      (when-not (and (keyword? seg) (namespace seg))
        (throw (ex-info "Locator predicate position must be a namespaced keyword"
                        {:locator locator :position i :segment seg})))
      (when-not (and (int? seg) (not (neg? seg)))
        (throw (ex-info "Locator index position must be a non-negative integer"
                        {:locator locator :position i :segment seg})))))
  locator)

(defn mint-fragment-id
  "Construct a fragment id from a record id and a locator path. Returns
   a keyword in the `:frag` namespace whose name encodes the record id
   followed by the locator segments — see ADR 0012 for the scheme.

   The record-id must be a namespaced keyword; the locator must be a
   non-empty vector alternating namespaced predicate keywords with
   non-negative integer occurrence indices.

   Examples:

     (mint-fragment-id :record/r42 [:dc/title 0])
     ;; => :frag/record.r42.dc-title.0

     (mint-fragment-id :record/r42 [:crm/P108 0 :crm/P14 0])
     ;; => :frag/record.r42.crm-P108.0.crm-P14.0

   The record-id and every predicate must be free of '.', and predicate
   namespaces must be free of '-' (these are the fragment-id path and
   ns/name separators; a stray one would break injectivity or round-trip).
   Predicate *names* may contain hyphens. Throws ex-info if the record-id
   is not a namespaced keyword, if it or a predicate violates the separator
   rule, or if the locator does not match the schema."
  [record-id locator]
  (when-not (and (keyword? record-id) (namespace record-id))
    (throw (ex-info "mint-fragment-id requires a namespaced keyword record-id"
                    {:record-id record-id})))
  (when (or (str/includes? (namespace record-id) ".")
            (str/includes? (name record-id) "."))
    (throw (ex-info "Record-id must not contain '.' — it is the path separator in fragment ids (ADR 0012)"
                    {:record-id record-id})))
  (validate-locator! locator)
  (let [record-prefix (str (namespace record-id) "." (name record-id))
        segments      (mapv encode-locator-segment locator)]
    (keyword "frag" (str/join "." (cons record-prefix segments)))))

(defn sha256-hex
  "The first `n` hex digits of the SHA-256 of `s` — a byte array as is, anything
   else as its string's UTF-8 bytes. The one digest behind every content-derived
   id and IRI (entity ids, record-id suffixes, appellation and activity IRIs) and
   the run manifest's file fingerprints."
  [s n]
  (let [bytes (.digest (java.security.MessageDigest/getInstance "SHA-256")
                       ^bytes (if (bytes? s) s (.getBytes (str s) "UTF-8")))]
    ;; one pass, not a `format` a byte: every minted id goes through here (K4)
    (subs (.formatHex (java.util.HexFormat/of) bytes) 0 n)))

(defn printed
  "`x` as EDN prints it, whatever the printer's options of the caller (the
   `*print-length*` of a REPL, its namespace maps, its metadata): what is digested,
   ordered or compared as text is printed by this."
  [x]
  (binding [*print-namespace-maps* false *print-length* nil *print-level* nil *print-meta* false
            *print-dup* false *print-readably* true]
    (pr-str x)))

(defn canonical
  "A print-stable form of a value, for hashing: equal values (`=`) give equal
   forms whatever their construction. Maps become key-sorted entry vectors and
   sets sorted vectors (a map's printed order follows its insertion or hash
   order, so `pr-str` of two equal maps can differ); every leaf is tagged with
   its type, so `\"1\"`, `1` and `:1` stay distinct. Vectors and lists keep
   their order (an uncertain value's alternatives are ordered)."
  [x]
  (cond
    (map? x)        [:map (vec (sort-by printed (map (fn [[k v]] [(canonical k) (canonical v)]) x)))]
    (set? x)        [:set (vec (sort-by printed (map canonical x)))]
    (sequential? x) [:seq (mapv canonical x)]
    (keyword? x)    [:kw (str x)]
    (string? x)     [:str x]
    (int? x)        [:int (long x)]
    (double? x)     [:dbl x]
    (boolean? x)    [:bool x]
    (uuid? x)       [:uuid (str x)]
    (inst? x)       [:inst (inst-ms x)]
    (nil? x)        [:nil]
    :else           [:other (printed x)]))

(defn content-digest
  "`n` hex digits of the SHA-256 of `x`'s `canonical` form."
  [x n]
  (sha256-hex (printed (canonical x)) n))

(def assertion-id-hex
  "The hex digits of an assertion id's digest: 16, 64 bits. An assertion id
   is matched within one record (its curation decisions, its duplicates),
   where 64 bits keep a collision out of reach; across records it only names
   a statement in a PROV export (a collision among 10⁷ statements: ~3·10⁻⁶).
   Widening it would rewrite every decision's `:about` (ADR 0066)."
  16)

(defn assertion-id
  "The content-derived id of assertion `a`: `:asr/h<16 hex>` over its canonical
   subject, predicate and value (ADR 0027). Status, confidence and provenance are
   not part of it, so an assertion keeps its id when a curator changes its
   status, and the same fact derived twice has one id. It is never stored on the
   assertion; recompute it. The `h` keeps the name from starting with a digit,
   which no EDN reader would read back (ADR 0034)."
  [a]
  (keyword "asr" (str "h" (content-digest [(:subject a) (:predicate a) (:value a)] assertion-id-hex))))

(defn encode-name
  "`s` as a keyword-name segment that reads back as EDN and decodes back
   (`decode-name`): letters, digits and `-` stay; every other character, and a
   first character that is not a letter, is written `_` and its UTF-8 bytes in
   hex (`:` is `_3A`, `_` itself `_5F`). Injective, so two strings never share a
   segment; `_` followed by anything but two hex digits never occurs in it,
   which a caller may use as a separator (ADR 0040)."
  [s]
  (apply str
         (map-indexed
          (fn [i c]
            (if (re-matches (if (zero? i) #"[A-Za-z]" #"[A-Za-z0-9-]") c)
              c
              (apply str (map #(text/fmt "_%02X" (bit-and (int %) 0xff)) (.getBytes ^String c "UTF-8")))))
          (map #(String. (Character/toChars (int %))) (.toArray (.codePoints (str s)))))))

(defn decode-name
  "The string `encode-name` made `n` from."
  [n]
  (let [out (java.io.ByteArrayOutputStream.)]
    (loop [i 0]
      (when (< i (count n))
        (if (= \_ (.charAt ^String n i))
          (do (.write out (Integer/parseInt (subs n (inc i) (+ i 3)) 16)) (recur (+ i 3)))
          (do (.write out (.getBytes (subs n i (inc i)) "UTF-8")) (recur (inc i))))))
    (String. (.toByteArray out) "UTF-8")))

(defn tuple-key
  "An unambiguous string for the tuple `parts` (strings, keywords, numbers): its
   printed EDN vector, so `[\"a|b\" \"c\"]` and `[\"a\" \"b|c\"]` stay apart, as
   `\"1\"` and `1` do. Joining parts with a separator,
   as keys once did, made distinct tuples one key. It always starts with `[`."
  [parts]
  (printed (vec parts)))

(def entity-id-scheme
  "The entity id scheme `mint-entity-id` mints (ADR 0066): 2, a 128-bit digest
   (32 hex digits). Scheme 1, a 64-bit digest (16 hex), is the first half of
   the digest of the same input: `mint-entity-id-v1` still computes it, so a
   document written under scheme 1 can be mapped onto scheme 2
   (`palomar.ids`)."
  2)

(def entity-id-hex
  "The hex digits of an entity id's digest, by scheme."
  {1 16 2 32})

(defn- mint-entity-id*
  [scheme kind key]
  (when-not (keyword? kind)
    (throw (ex-info "mint-entity-id requires a keyword kind" {:kind kind})))
  (when-not (or (and (string? key) (seq key) (not (str/starts-with? key "[")))
                (and (vector? key) (seq key)))
    (throw (ex-info "mint-entity-id requires a non-empty string key not starting with [, or a vector of parts"
                    {:key key})))
  (keyword "ent" (str (name kind) "." (sha256-hex (printed [kind (if (vector? key) (tuple-key key) key)])
                                                  (entity-id-hex scheme)))))

(defn mint-entity-id
  "Construct a content-based identifier for a synthesized entity. Returns a
   keyword in the `:ent` namespace whose name is the entity `kind` followed by a
   stable 128-bit hash of the canonical key — see ADR 0016 / 0017 / 0066.

   Unlike `mint-fragment-id` (which encodes a source locator), an entity id is a
   pure function of *content*: `kind` plus an opaque, plugin-supplied canonical
   `key` — a string that is itself an identifier (an ARK, an IRI), or a vector
   of parts, encoded by `tuple-key`; a string key may not start with `[`, so
   the two forms never meet. Two records that imply the same entity therefore mint the same
   id independently — no shared state — and collapse by id at merge (ADR 0008).
   The core does not interpret `kind` or `key`; it only hashes them. The entity
   keeps its key (`entity`'s `:key`), so that its id can be computed again
   under another scheme.

   Example:

     (mint-entity-id :lrmoo/work [\"flaubert\" \"madame bovary\"])
     ;; => :ent/work.<32 hex chars>

   `kind` must be a keyword; `key` a non-empty string or a non-empty vector.

   Collision policy (ADR 0066). The hash is the first 128 bits of
   SHA-256, and the kind is part of both the hashed input and the id, so ids
   collide only between two keys of one kind. For n entities of a kind the
   chance of any collision is about n²/2¹²⁹: ~10⁻²⁰ for 10⁹. Scheme 1 (64 bits,
   `mint-entity-id-v1`) gave ~3·10⁻² for 10⁹: one silent merge of two Works in
   a large union catalogue was a real risk. The runtime still flags the
   detectable case, one id with two different `:iri`s or two different `:key`s
   (`:entity-id-collision`)."
  [kind key]
  (mint-entity-id* entity-id-scheme kind key))

(defn mint-entity-id-v1
  "The id `mint-entity-id` minted under scheme 1 (64 bits, 16 hex digits), for
   mapping a document written then onto the current scheme (ADR 0066)."
  [kind key]
  (mint-entity-id* 1 kind key))

(defn minted-entity-id?
  "True if `id` has the shape of a minted entity id under `scheme`: an `:ent`
   keyword whose name ends in `.` and the scheme's hex digits."
  [scheme id]
  (and (keyword? id) (= "ent" (namespace id))
       (boolean (re-matches (re-pattern (str ".+\\.[0-9a-f]{" (entity-id-hex scheme) "}")) (name id)))))

(defn remint
  "The id of entity `e` computed again from its `:key` under `scheme` (default
   the current one), or nil when it has none (ADR 0066)."
  ([e] (remint entity-id-scheme e))
  ([scheme e]
   (when-let [[kind key] (:key e)]
     (mint-entity-id* scheme kind key))))

(defn entity-id-v1
  "Scheme 2 entity id `id` cut to scheme 1's width: the same kind, the first
   16 hex digits of its digest. That is the entity's scheme 1 id when its key
   names no other entity (a key holding an id holds the scheme's own:
   `palomar.ids` computes those from `:key`, ADR 0066). nil for an id that is
   not a scheme 2 minted id."
  [id]
  (when (minted-entity-id? 2 id)
    (let [n (name id)]
      (keyword "ent" (subs n 0 (- (count n) 16))))))

;; ---------------------------------------------------------------------------
;; Value
;;
;; Values are either bare primitives (the 90% case — strings, numbers,
;; keywords, etc.) or tagged maps for references, structured values and
;; uncertain values. Tagged maps carry a `:value/kind` discriminator.
;;
;; The schema is recursive: structured and uncertain values contain other
;; values, so we use Malli's local registry + :ref mechanism.
;; ---------------------------------------------------------------------------

(defn finite-double?
  "True if `x` is a double that is neither NaN nor an infinity. Used by the
   Primitive schema to forbid non-finite doubles at validate time. Public
   so tests and importers can guard inputs before constructing assertions."
  [x]
  (and (double? x)
       (not (Double/isNaN x))
       (not (Double/isInfinite x))))

(def Primitive
  "Bare primitive values. Doubles are constrained to finite values: NaN
   and the infinities are rejected at validate time *and* at generation
   time. A NaN-valued assertion would be a silent foot-gun (NaN ≠ NaN
   breaks dedup, equality, and EDN round-trip), so it is forbidden by
   the schema rather than left as an importer concern."
  (let [finite-double [:and
                       [:double {:gen/fmap (fn [d]
                                             (if (or (Double/isNaN d)
                                                     (Double/isInfinite d))
                                               0.0
                                               d))}]
                       [:fn {:error/message "must be finite (not NaN, not Infinity)"}
                        finite-double?]]]
    [:or :string :int finite-double :boolean :keyword :uuid inst?]))

(def Value
  [:schema
   {:registry
    {::value [:or
              Primitive
              [:ref ::reference]
              [:ref ::structured]
              [:ref ::uncertain]]

     ::reference [:map
                  [:value/kind [:= :reference]]
                  [:value/target Id]
                  [:value/role {:optional true} :keyword]]

     ::structured [:map
                   [:value/kind [:= :structured]]
                   [:value/fields [:map-of :keyword [:ref ::value]]]]

     ::uncertain [:map
                  [:value/kind [:= :uncertain]]
                  [:value/alternatives [:vector [:ref ::value]]]
                  [:value/basis {:optional true} :any]]}}
   [:ref ::value]])

(defn reference-value? [x]
  (and (map? x) (= :reference (:value/kind x))))

(defn structured-value? [x]
  (and (map? x) (= :structured (:value/kind x))))

(defn uncertain-value? [x]
  (and (map? x) (= :uncertain (:value/kind x))))

(defn primitive-value? [x]
  (or (string? x) (int? x) (double? x) (boolean? x)
      (keyword? x) (uuid? x) (inst? x)))

;; ---------------------------------------------------------------------------
;; Assertion
;; ---------------------------------------------------------------------------

(def Assertion
  [:map
   [:subject Id]
   [:predicate Predicate]
   [:value Value]
   [:provenance {:optional true} Provenance]
   [:confidence {:optional true} Confidence]
   [:status {:optional true} Status]])

;; ---------------------------------------------------------------------------
;; Repair
;; ---------------------------------------------------------------------------

(def Repair
  [:map
   [:description :string]
   [:operation :keyword]
   [:basis {:optional true} :any]
   [:applicable? {:optional true} :boolean]
   [:safe? {:optional true} :boolean]])

;; ---------------------------------------------------------------------------
;; Diagnostic
;; ---------------------------------------------------------------------------

(def Diagnostic
  [:map
   [:severity Severity]
   [:code :keyword]
   [:subject Id]
   [:message {:optional true} :string]
   ;; Generic structured payload for diagnostics that need more than a
   ;; message — e.g. loss diagnostics carry their edge and source field here
   ;; (ADR 0015). Opaque to the core; keys are namespaced by the producer.
   [:detail {:optional true} [:map-of :keyword :any]]
   [:repairs {:optional true} [:vector Repair]]
   [:provenance {:optional true} Provenance]])

;; ---------------------------------------------------------------------------
;; Record (top-level IR envelope)
;; ---------------------------------------------------------------------------

(def Annotation
  "A statement *about an assertion* (ADR 0027): a curation decision, or a
   relation an application records (an agent supports it, it derives from
   another). `:about` is the target's `assertion-id`. Annotations live apart from
   the assertions: the rule matcher, the exporters and the loss accounting never
   see them, so a statement about a claim is never mistaken for a documentary
   fact. The predicate vocabulary belongs to whoever writes them."
  [:map
   [:about :keyword]
   [:predicate Predicate]
   [:value Value]
   [:provenance {:optional true} Provenance]])

(def Record
  [:map
   [:id Id]
   [:kind :keyword]
   [:source {:optional true} :any]
   [:fragments {:optional true} [:vector Fragment]]
   [:entities {:optional true} [:vector Entity]]
   [:assertions {:optional true} [:vector Assertion]]
   [:annotations {:optional true} [:vector Annotation]]
   [:diagnostics {:optional true} [:vector Diagnostic]]
   [:provenance {:optional true} Provenance]])

;; ---------------------------------------------------------------------------
;; Validators
;; ---------------------------------------------------------------------------

(defn valid-record?     [x] (m/validate Record x))
(defn valid-assertion?  [x] (m/validate Assertion x))
(defn valid-diagnostic? [x] (m/validate Diagnostic x))
(defn valid-value?      [x] (m/validate Value x))
(defn valid-repair?     [x] (m/validate Repair x))
(defn valid-fragment?   [x] (m/validate Fragment x))
(defn valid-entity?     [x] (m/validate Entity x))
(defn valid-provenance? [x] (m/validate Provenance x))
(defn valid-annotation? [x] (m/validate Annotation x))

(defn explain-record     [x] (m/explain Record x))
(defn explain-assertion  [x] (m/explain Assertion x))

(defn sourced?
  "True when assertion `a` carries its provenance: a `:provenance` that names
   the `:pass` it entered the pivot by (ingest, a rule pass…). The evidence
   of where in the source it was read (ADR 0031) is more, and not required."
  [a]
  (some? (get-in a [:provenance :pass])))

(def PublishableAssertion
  "An assertion a target may state as a fact: an `Assertion`
   that is `sourced?`. The IR keeps provenance optional, for hand-made and test
   data; a fact export checks this profile (`:export/unsourced-fact`), and
   refuses a fact outside it under `:require-provenance?`."
  [:and Assertion
   [:fn {:error/message "a fact must carry its provenance: a :provenance naming its :pass"} sourced?]])

(defn publishable?
  "True when `x` is a `PublishableAssertion`."
  [x]
  (m/validate PublishableAssertion x))

(defn explain-publishable
  "Why `x` is not a `PublishableAssertion` (malli explanation), or nil."
  [x]
  (m/explain PublishableAssertion x))
(defn explain-diagnostic [x] (m/explain Diagnostic x))
(defn explain-value      [x] (m/explain Value x))

;; ---------------------------------------------------------------------------
;; Constructors
;;
;; Constructors return plain maps with sensible defaults applied. They do NOT
;; validate — callers that want validation call `valid-*?` or `explain-*`.
;; This keeps constructors cheap on the hot path.
;; ---------------------------------------------------------------------------

(defn reference
  "Construct a reference value pointing to `target` (an Id), optionally
   qualified by a `role` keyword."
  ([target] {:value/kind :reference :value/target target})
  ([target role] {:value/kind :reference :value/target target :value/role role}))

(defn structured
  "Construct a structured value from a map of keyword → Value."
  [fields]
  {:value/kind :structured :value/fields fields})

(defn uncertain
  "Construct an uncertain value from a vector of alternatives, optionally
   annotated with `basis`."
  ([alternatives] {:value/kind :uncertain :value/alternatives (vec alternatives)})
  ([alternatives basis] {:value/kind :uncertain
                         :value/alternatives (vec alternatives)
                         :value/basis basis}))

(defn provenance
  "Construct a Provenance map. All fields optional; missing ones are omitted."
  [{:keys [source pass rule derivation timestamp evidence]}]
  (cond-> {}
    source          (assoc :source source)
    pass            (assoc :pass pass)
    rule            (assoc :rule rule)
    derivation      (assoc :derivation (vec derivation))
    timestamp       (assoc :timestamp timestamp)
    (seq evidence)  (assoc :evidence (vec (distinct evidence)))))

(defn evidence-of
  "The evidence `a`'s provenance carries, its own and its alternative
   justifications' (`:also`), distinct, in order."
  [a]
  (let [p (:provenance a)]
    (vec (distinct (concat (:evidence p) (mapcat :evidence (:also p)))))))

(defn fragment
  "Construct a Fragment. `id` and `source` are required."
  [{:keys [id source locator raw]}]
  (cond-> {:id id :source source}
    locator (assoc :locator locator)
    raw     (assoc :raw raw)))

(defn entity
  "Construct a synthesized Entity. Required: :id, :kind. :iri, :identifiers,
   :key and :provenance optional. `id` is normally produced by
   `mint-entity-id`; `:kind` is a plugin keyword (e.g. :lrmoo/work); `:iri` is
   the external authority IRI when known, `:identifiers` the identifiers its
   source states (ADR 0158). `:key` is the canonical key `id` was minted from, under
   `:mint-kind` (default `:kind`): the entity keeps them as `[mint-kind key]`,
   so that `remint` computes its id again (ADR 0066). See ADR 0017."
  [{:keys [id kind iri identifiers entity-type key mint-kind provenance]}]
  (cond-> {:id id :kind kind}
    iri        (assoc :iri iri)
    (seq identifiers) (assoc :identifiers (vec identifiers))
    key        (assoc :key [(or mint-kind kind) key])
    entity-type (assoc :entity-type entity-type)
    provenance (assoc :provenance provenance)))

(defn assertion
  "Construct an Assertion. Required: :subject, :predicate, :value.
   Defaults: :status :asserted. :provenance is optional, and so is
   :confidence: a score is stated by whoever has one (a reconciliation's,
   a mapping's), never made up, so that a threshold cannot read a default
   as a measure (review of 2026-11-09, L2)."
  [{:keys [subject predicate value provenance confidence status]
    :or   {status :asserted}}]
  (cond-> {:subject subject
           :predicate predicate
           :value value
           :status status}
    (some? confidence) (assoc :confidence confidence)
    provenance         (assoc :provenance provenance)))

(defn repair
  "Construct a Repair proposal. Required: :description, :operation."
  [{:keys [description operation basis applicable? safe?]}]
  (cond-> {:description description :operation operation}
    (some? basis)       (assoc :basis basis)
    (some? applicable?) (assoc :applicable? applicable?)
    (some? safe?)       (assoc :safe? safe?)))

(defn diagnostic
  "Construct a Diagnostic. Required: :severity, :code, :subject.
   :message, :detail, :repairs and :provenance are optional."
  [{:keys [severity code subject message detail repairs provenance]}]
  (cond-> {:severity severity :code code :subject subject}
    message    (assoc :message message)
    detail     (assoc :detail detail)
    repairs    (assoc :repairs (vec repairs))
    provenance (assoc :provenance provenance)))

(defn annotation
  "Construct an Annotation about the assertion `about` (an assertion, or its
   `assertion-id`). Required: :about, :predicate, :value."
  [{:keys [about predicate value provenance]}]
  (cond-> {:about     (if (map? about) (assertion-id about) about)
           :predicate predicate
           :value     value}
    provenance (assoc :provenance provenance)))

(defn record
  "Construct a Record. Required: :id, :kind. Collections default to empty."
  [{:keys [id kind source fragments entities assertions annotations diagnostics provenance]}]
  (cond-> {:id id :kind kind}
    (some? source) (assoc :source source)
    fragments      (assoc :fragments (vec fragments))
    entities       (assoc :entities (vec entities))
    assertions     (assoc :assertions (vec assertions))
    annotations    (assoc :annotations (vec annotations))
    diagnostics    (assoc :diagnostics (vec diagnostics))
    provenance     (assoc :provenance provenance)))

(defn assertion-by-id
  "The assertion of `record` whose `assertion-id` is `id`, or nil."
  [record id]
  (some #(when (= id (assertion-id %)) %) (:assertions record)))

(defn annotations-of
  "The annotations of `record` about `a` (an assertion or its id), in order."
  [record a]
  (let [id (if (map? a) (assertion-id a) a)]
    (filterv #(= id (:about %)) (:annotations record))))

(defn orphan-annotations
  "The annotations of `record` whose target assertion is not on it. Not an
   error: a decision outlives a claim an export or a rule dropped, and still
   says what happened to it."
  [record]
  (let [ids (into #{} (map assertion-id) (:assertions record))]
    (filterv #(not (contains? ids (:about %))) (:annotations record))))

;; ---------------------------------------------------------------------------
;; Status predicates
;; ---------------------------------------------------------------------------

(defn- status= [expected]
  (fn [x] (= expected (:status x))))

(def asserted?     (status= :asserted))
(def proposed?     (status= :proposed))
(def retracted?    (status= :retracted))
(def superseded?   (status= :superseded))
(def accepted?     (status= :accepted))
(def rejected?     (status= :rejected))
(def needs-review? (status= :needs-review))
(def conflicted?   (status= :conflicted))

(defn in-force?
  "Assertions the pipeline treats as currently true: :asserted or :accepted.
   An assertion with no status is asserted (ADR 0064): the one reading an
   export, an inference and a merge share."
  [x]
  (let [s (:status x)]
    (or (nil? s) (= :asserted s) (= :accepted s))))

(defn pending?
  "Assertions that represent unresolved proposals awaiting human action
   or further machine processing: proposed, flagged for review, or in
   conflict between two decisions (ADR 0064)."
  [x]
  (let [s (:status x)]
    (or (= :proposed s) (= :needs-review s) (= :conflicted s))))

(def ^:private status-rank
  "Where a status stands in the order merging reads (ADR 0064): a machine
   proposal, then a fact, then a claim flagged for review, then a decision.
   The decisions that take a claim out of force agree with each other and
   are ordered (a curator's rejection over a retraction over a
   supersession); an acceptance is ordered against none of them. A conflict
   is above everything."
  {:proposed 0 :asserted 1 :needs-review 2 :superseded 3 :retracted 4 :rejected 5 :accepted 5 :conflicted 6})

(defn status-join
  "The status of one fact claimed with statuses `a` and `b` (ADR 0064): the
   higher of the two, an absent status read as `:asserted`; an acceptance
   and a decision that takes the claim out of force are `:conflicted`. A
   join: commutative, associative and idempotent, so the status a merged
   fact keeps does not depend on the order its claims arrive in."
  [a b]
  (let [a  (or a :asserted)
        b  (or b :asserted)
        ra (status-rank a -1)
        rb (status-rank b -1)]
    (cond
      (= a b)                                   a
      (= 5 ra rb)                               :conflicted
      (and (= :accepted a) (out-of-force-status? b)) :conflicted
      (and (= :accepted b) (out-of-force-status? a)) :conflicted
      (> rb ra)                                 b
      :else                                     a)))

(def out-of-force-statuses
  "Statuses of assertions that no longer hold (ADR 0005): a curator rejected the
   claim, or it was superseded or retracted. Inference must not read them and an
   export must not emit them."
  #{:rejected :superseded :retracted})

(defn out-of-force?
  "True for an assertion whose status is in `out-of-force-statuses`."
  [x]
  (contains? out-of-force-statuses (:status x)))

(defn- referenced-ids
  "Ids an assertion mentions: its subject and, for a reference value, its target."
  [a]
  (cond-> [(:subject a)]
    (reference-value? (:value a)) (conj (:value/target (:value a)))))

(defn stage
  "How far from its source assertion `a` is: 0 a native value (`:pass
   :ingest`), 2 a claim a projection derived (`:infer`), 1 what lies
   between, the canonical floor and a curator's own claim (ADR 0201)."
  [a]
  (case (get-in a [:provenance :pass]) :ingest 0 :infer 2 1))

(defn- cut-fragments
  "The fragments of `record` a claim taken out no longer reaches: `{fragment-id
   stage}`, the stage of the link lost. `dropped` and `kept` are its
   assertions; only a dropped link that is not in force cuts, and a kept
   link of its stage or later holds the fragment."
  [record dropped kept]
  (let [frag? (into #{} (map :id) (:fragments record))
        links (fn [as] (reduce (fn [m a] (let [t (when (reference-value? (:value a)) (:value/target (:value a)))]
                                           (if (frag? t) (update m t (fnil max 0) (stage a)) m)))
                               {} as))
        held  (links kept)]
    (into {} (remove (fn [[f s]] (<= s (held f -1)))) (links (remove in-force? dropped)))))

(defn filter-assertions
  "`record` keeping only the assertions `keep?` accepts. A claim on a fragment
   goes with the link that led to it (ADR 0202): when the record's claim \"this
   is its agent\" is rejected or superseded, or withheld, and no other claim
   kept links the fragment, its name and its role are no facts of the record
   either (a native value the source states stays, unless the native link
   went). An entity with no
   authority `:iri` nor stated `:identifiers` that some dropped assertion mentioned, and no kept one does,
   goes too: it existed only through the dropped claims (a Work or Expression
   inferred by a proposal a curator rejected). Entities the dropped assertions
   never mentioned are left alone. What was dropped is known of the result
   (`dropped`)."
  [record keep?]
  (if-let [as (seq (:assertions record))]
    (let [[kept dropped]
          (loop [{kept true dropped false} (group-by (comp boolean keep?) as)]
            (let [cut  (if dropped (cut-fragments record dropped kept) {})
                  cut? (fn [a] (and (contains? cut (:subject a)) (<= (cut (:subject a)) (stage a)) (not (out-of-force? a))))
                  {gone true left false} (when (seq cut) (group-by cut? kept))]
              ;; a claim cut may itself link a fragment: again, until none is,
              ;; what was cut counting as its link did
              (if (seq gone)
                (recur {true left false (into dropped (map #(assoc % :status :superseded)) gone)})
                [kept dropped])))
          still   (into #{} (mapcat referenced-ids) kept)
          orphans (into #{} (comp (mapcat referenced-ids) (remove still)) dropped)]
      (cond-> (-> (assoc record :assertions (vec kept))
                  (vary-meta update ::dropped (fnil into []) dropped))
        (and (seq orphans) (:entities record))
        (update :entities (partial filterv #(or (:iri %) (seq (:identifiers %)) (not (contains? orphans (:id %))))))))
    record))

(defn dropped
  "The assertions `filter-assertions` left out of `record`: a reader of its
   source fields tells by them a field no claim reads from one whose reading
   was taken out. They are metadata, no part of the record."
  [record]
  (::dropped (meta record)))

(defn without-out-of-force
  "`record` without its out-of-force assertions (`out-of-force?`), nor the
   entities that existed only through them (`filter-assertions`)."
  [record]
  (filter-assertions record (complement out-of-force?)))

;; ---------------------------------------------------------------------------
;; Simple queries
;; ---------------------------------------------------------------------------

(defn assertions-for
  "Return the subset of a record's assertions whose predicate equals `p`."
  [record p]
  (filterv #(= p (:predicate %)) (:assertions record)))

(defn has-assertion?
  "True if the record contains at least one assertion with predicate `p`."
  [record p]
  (boolean (some #(= p (:predicate %)) (:assertions record))))

;; ---------------------------------------------------------------------------
;; Cross-field consistency
;;
;; Shape validity (Malli) and consistency are different things. A record can
;; be shape-valid but logically incoherent — most commonly when assertion
;; subjects refer to ids that don't exist on the record. The matcher will
;; silently fail to bind those, which is one of the most frustrating bugs
;; for plugin authors. `record-consistent?` makes that contract explicit.
;; ---------------------------------------------------------------------------

(defn known-subjects
  "Set of identifiers a record's assertions may legitimately address: the
   record itself, every fragment id, and every synthesized entity id it carries
   (ADR 0017)."
  [record]
  (into #{(:id record)}
        (concat (map :id (:fragments record))
                (map :id (:entities record)))))

(defn duplicate-assertion-ids
  "The `assertion-id`s two or more of `record`'s assertions share. A claim a
   curation step or the clustering writes is one per fact (ADR 0027): its
   status and its history are those of that one claim, so a copy would
   split them (`one-claim-per-fact?`). Not part of `record-consistent?`:
   an importer may state a native value once per source occurrence (two
   INTERMARC `676 $v 23` give two `:intermarc/f676_v \"23\"` on the record)."
  [record]
  (vec (for [[id n] (frequencies (map assertion-id (:assertions record))) :when (< 1 n)] id)))

(defn one-claim-per-fact?
  "True when no two of `record`'s assertions share an `assertion-id`."
  [record]
  (empty? (duplicate-assertion-ids record)))

(defn record-consistent?
  "True if every assertion's `:subject` is either the record's `:id` or
   one of its fragment ids. Diagnostics' `:subject` is checked the same
   way. This is the contract every importer must guarantee — silently
   inconsistent records fail to match any rule and produce no
   diagnostic, which is the worst possible failure mode."
  [record]
  (let [allowed (known-subjects record)]
    (and (every? #(contains? allowed (:subject %)) (:assertions record))
         (every? #(contains? allowed (:subject %)) (:diagnostics record)))))

(defn explain-consistency
  "Return a map describing every assertion or diagnostic whose subject is
   not in `known-subjects`, or nil if the record is consistent. Intended
   for importer test suites and CLI diagnostics — *not* for hot-path use."
  [record]
  (let [allowed   (known-subjects record)
        bad-asrt  (filterv #(not (contains? allowed (:subject %)))
                           (:assertions record))
        bad-diag  (filterv #(not (contains? allowed (:subject %)))
                           (:diagnostics record))]
    (when (or (seq bad-asrt) (seq bad-diag))
      {:record-id     (:id record)
       :known-subjects allowed
       :bad-assertions  bad-asrt
       :bad-diagnostics bad-diag})))
