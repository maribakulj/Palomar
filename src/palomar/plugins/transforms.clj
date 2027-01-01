(ns palomar.plugins.transforms
  "Core transform stdlib for the mapping schema (ADR 0009) and the
   plugin extension model (ADR 0010).

   A transform is a pure function `(fn [value] -> value-or-nil)`.
   Returning `nil` signals 'couldn't transform' — the surrounding
   mapping then decides what that means (skip, diagnose, or default
   per ADR 0009 §`:on-empty`).

   This namespace ships seven core transforms:

   - `:trim`           — strip leading/trailing white space of every kind
                          from strings; nil when none is left (ADR 0096)
   - `:lowercase`      — locale-insensitive case folding (lower)
   - `:uppercase`      — locale-insensitive case folding (upper)
   - `:parse-int`      — string or number → long, nil on failure
   - `:parse-double`   — string or number → double, nil on failure
   - `:named`          — a name; nil for a formula that says none is
                          known (`s.n.`, `unnamed?`)
   - `:parse-iso-date` — accept ISO-8601 year / year-month / full date
                          forms; pass through; reject anything else

   Plugins extend the transform stdlib via their plugin map's
   `:transforms` key; pooling and conflict rules live in
   `palomar.plugins/effective-transforms`."
  (:require [clojure.string :as str]
            [palomar.text :as text]))

;; ---------------------------------------------------------------------------
;; Core transforms
;;
;; Every core transform is total: it accepts any input and either
;; returns a transformed value or nil. No exceptions thrown for type
;; mismatches.
;; ---------------------------------------------------------------------------

(defn- edge-space?
  "Whether `c` is white space at the edge of a string, of every kind: `\\s` and
   the Unicode space separators (the no-break spaces among them, which
   `str/trim` keeps), the zero-width space and the byte-order mark."
  [c]
  (let [c (char c)]
    (or (<= 9 (int c) 13) (Character/isSpaceChar c) (= \u200B c) (= \uFEFF c))))

(def ^:private nothing-written
  "A string of white space (`edge-space?`) and of format characters only, which
   write nothing by themselves: a joiner, a direction mark, a soft hyphen."
  #"[\s\p{Z}\p{Cf}]*")

(defn strip-space
  "`s` without the white space at its edges (`edge-space?`), or nil when
   nothing visible is left (`nothing-written`): a value of white space only
   is no value (ADR 0096). A format character beside a visible one is the
   value's, and stays."
  [s]
  (when (and (string? s) (not (re-matches nothing-written s)))
    (let [end (loop [i (count s)] (if (edge-space? (nth s (dec i))) (recur (dec i)) i))]
      (subs s (loop [i 0] (if (edge-space? (nth s i)) (recur (inc i)) i)) end))))

(defn- trim* [v]
  (strip-space v))

(defn- lowercase* [v]
  (when (string? v)
    (text/lower v)))

(defn- uppercase* [v]
  (when (string? v)
    (text/upper v)))

(defn- parse-int* [v]
  (cond
    (int? v)    v
    (string? v) (try
                  (Long/parseLong (str/trim v))
                  (catch NumberFormatException _ nil))
    :else       nil))

(defn- parse-double* [v]
  (cond
    (number? v) (double v)
    (string? v) (try
                  (Double/parseDouble (str/trim v))
                  (catch NumberFormatException _ nil))
    :else       nil))

;; ISO-8601 date subset: year, year-month, year-month-day. Leading minus
;; sign permitted for BCE years. Stricter parsing (time, timezone,
;; year-week) is intentionally out of scope for the V1 core stdlib —
;; plugins that need more reach add their own `:dc-date->iso8601`-style
;; transform.
(def ^:private iso-date-re     #"^-?\d{4}-\d{2}-\d{2}$")
(def ^:private iso-year-mon-re #"^-?\d{4}-\d{2}$")
(def ^:private iso-year-re     #"^-?\d{4}$")

(defn- parse-iso-date* [v]
  (when (string? v)
    (let [s (str/trim v)]
      (when (or (re-matches iso-date-re s)
                (re-matches iso-year-mon-re s)
                (re-matches iso-year-re s))
        s))))

(def ^:private unnamed-forms
  "The formulas a cataloguer transcribes for a place or an agent the
   resource does not name (ISBD, RDA, AACR2, RAK, in the corpora's
   languages), as their letters alone, lower-cased and unaccented: \"[S.l.]\",
   \"(S. l. n. d.)\", \"s. n.\", \"n. p.\", \"o. O.\", \"o. V.\", \"Place of
   publication not identified\", \"publisher not identified\", \"Lieu de
   publication non identifié\", \"éditeur non identifié\" (ADR 0114)."
  #{"sl" "sln" "slnd" "slsn" "slsnd" "slnn" "sn" "snd" "sineloco" "sinenomine" "sinelocoetanno" "sinelocoetnomine"
    "np" "npnd" "nplace" "npub" "oo" "ov" "ooov" "oooj" "ohneort" "ohneverlag"
    "placeofpublicationnotidentified" "placeofproductionnotidentified" "placeofdistributionnotidentified"
    "placeofmanufacturenotidentified" "publishernotidentified" "producernotidentified"
    "distributornotidentified" "manufacturernotidentified" "nameofpublishernotidentified"
    "lieudepublicationnonidentifie" "lieudeproductionnonidentifie" "lieudediffusionnonidentifie"
    "lieudefabricationnonidentifie" "lieunonidentifie" "editeurnonidentifie" "nomdelediteurnonidentifie"
    "producteurnonidentifie" "diffuseurnonidentifie" "fabricantnonidentifie" "sansnom" "sanslieu"
    "verlagsortnichtermittelbar" "verlagnichtermittelbar" "erscheinungsortnichtermittelbar"
    "placenotidentified" "placeofpublicationunknown" "placeunknown" "noplaceofpublication" "nopublisher"
    "publisherunknown" "nopublishernamed"
    "lugardepublicacionnoidentificado" "lugardeproduccionnoidentificado" "lugardedistribucionnoidentificado"
    "lugardefabricacionnoidentificado" "lugarnoidentificado" "sinlugar" "editornoidentificado"
    "editorialnoidentificada" "nombredeleditornoidentificado" "productornoidentificado"
    "distribuidornoidentificado" "fabricantenoidentificado" "sineditor" "sineditorial" "sinnombre"})

(defn unnamed?
  "True when the transcribed value `s` says the resource names no place or
   agent there (`unnamed-forms`): it names no entity, and none is made of
   it (ADR 0114). An abbreviation counts only with its full stops (`S.l.`,
   not `Sl`)."
  [s]
  (let [letters (-> (java.text.Normalizer/normalize (text/lower (str s)) java.text.Normalizer$Form/NFD)
                    (str/replace #"[^a-z]" ""))]
    (and (contains? unnamed-forms letters)
         (or (< 5 (count letters)) (str/includes? (str s) ".")))))

(defn- named* [v]
  (when-not (unnamed? v) v))

(def core-transforms
  "The seven core transforms shipped by the runtime. Plugin contributions
   merge into this stdlib at register time — name collisions across
   any pair of contributors (core or plugin) are rejected per ADR 0010."
  {:trim           trim*
   :lowercase      lowercase*
   :uppercase      uppercase*
   :parse-int      parse-int*
   :parse-double   parse-double*
   :named          named*
   :parse-iso-date parse-iso-date*})

;; ---------------------------------------------------------------------------
;; Lossiness (ADR 0015 §Consequences: "transforms should declare when they are
;; lossy, so :coerced is detected automatically"). Case folding irreversibly
;; discards case detail — applying it is a `:coerced` loss. :trim (whitespace is
;; noise, and it is the documented cross-format reconciliation recipe) and the
;; numeric / date parses (which *fail* into a :transform-failed diagnostic rather
;; than silently lose detail) are not lossy. Plugin transforms are not yet
;; classified — their lossiness defaults to false.
;; ---------------------------------------------------------------------------

(def lossy-transforms
  "Core transforms whose application discards detail (ADR 0015 `:coerced`)."
  #{:lowercase :uppercase})

(defn lossy?
  "True if transform name `n` is a known lossy core transform."
  [n]
  (contains? lossy-transforms n))

;; ---------------------------------------------------------------------------
;; Composition
;;
;; ADR 0009 §Transform: `:mapping/transform` is a vector applied
;; left-to-right. `compose` builds that chain against a resolved stdlib
;; map (typically `effective-transforms` from the plugin registry). nil
;; short-circuits the chain — once a stage yields nil, downstream
;; stages are skipped.
;; ---------------------------------------------------------------------------

(defn compose
  "Build a single-arg function from a vector of transform names. Each
   stage is looked up in `transforms-stdlib`; missing names throw at
   compose time so a malformed mapping fails before the first record
   is processed.

   The returned function applies stages left-to-right, short-circuiting
   to nil as soon as any stage returns nil."
  [transforms-stdlib transform-names]
  (let [fns (mapv (fn [n]
                    (if-let [f (get transforms-stdlib n)]
                      f
                      (throw (ex-info "Unknown transform"
                                      {:transform-name n
                                       :available      (set (keys transforms-stdlib))}))))
                  transform-names)]
    (fn apply-chain [value]
      (reduce (fn [v f]
                (if (nil? v)
                  (reduced nil)
                  (f v)))
              value
              fns))))
