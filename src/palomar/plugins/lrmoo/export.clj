(ns palomar.plugins.lrmoo.export
  "RDF export of the LRMoo view (WP-2, ADR 0013). Renders a record's WEMI
   entities and their `:lrmoo/*` assertions as RDF — N-Triples for now (the
   canonical, line-based syntax). Turtle and JSON-LD are thin follow-ons over
   the same `triples` seq. Because local LRMoo names are the spec's own, class
   and predicate IRIs come straight from `lrmoo/iri`.

   `triples` yields the graph as data (`[s p o]`, `o` = `{:iri _}` | `{:lit _}`);
   `exporter` follows the ADR 0007 exporter contract. Three RDF serialisations
   render that one seq — N-Triples (canonical, line-based), Turtle (prefixed,
   grouped by subject) and compacted JSON-LD (web-native) — so the CRM
   down-projection and any future view reuse them by augmenting the seq first.
   The view exports the `:lrmoo/*` WEMI vocabulary **and** the `:crm/*` predicates
   the rich graph carries (typing CRM entities — agents `E21_Person`, subjects
   `E55_Type`/`E53_Place` — and their relations, e.g. `:crm/P129_is_about`), so the
   full entity graph reaches RDF, not just the WEMI chain; canonical/native
   predicates remain export loss until their own IRI mappings land. Wiring this into
   the LRMoo plugin map's `:exporter` is a later assembly step (kept out here to
   avoid a cycle with the vocabulary namespace)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.identity :as identity]
            [palomar.model :as model]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.agent-ids :as agent-ids]
            [palomar.plugins.contributions :as contributions]
            [palomar.plugins.lrmoo :as lrmoo]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.lrmoo.description :as description]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.subjects :as subjects]
            [palomar.text :as text]))

(def rdf-type "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")
(def crm-base "http://www.cidoc-crm.org/cidoc-crm/")

(defn- pct-encode
  "`s` with every character outside the IRI-safe set `[A-Za-z0-9._~!$&'()*+,;=@-]`
   percent-encoded from its UTF-8 bytes: a record id made from a file name
   (`:doc/my file`) still gives a valid IRI."
  [s]
  (apply str (for [ch (str s)]
               (if (re-matches #"[A-Za-z0-9._~!$&'()*+,;=@-]" (str ch))
                 ch
                 (apply str (map #(text/fmt "%%%02X" (bit-and % 0xff)) (.getBytes (str ch) "UTF-8")))))))

(def ^:dynamic *base-iri*
  "The IRI prefix the nodes Palomar mints are named under, or
   nil for the default `urn:palomar:` names. Bound by `convert/export-records`
   from its `:base-iri` option, which `base-iri-problem` checks first."
  nil)

(defn base-iri-problem
  "Why `base` cannot prefix a minted node's IRI, or nil when it can: it must be
   an absolute IRI (`ntriples/iri-problem`) ending in `/` or `#`, so that a
   minted name is a segment or a fragment of it."
  [base]
  (or (nt/iri-problem base)
      (when-not (re-find #"[/#]$" base) "does not end in / or #")))

(defn entity-iri
  "Fallback IRI for an entity id, used when the entity carries no authority
   `:iri`. A keyword (a minted `:ent/*` node, a record, a fragment) becomes a
   `urn:palomar:` IRI, or with `*base-iri*` bound the base followed by
   `namespace/name`, its namespace and name percent-encoded where they hold a
   character an IRI may not; a string id is assumed to be an IRI already and
   passes through (the writers refuse it if it is not one, `checked`)."
  [id]
  (cond
    (keyword? id) (if *base-iri*
                    (str *base-iri* (pct-encode (namespace id)) "/" (pct-encode (name id)))
                    (str "urn:palomar:" (pct-encode (namespace id)) ":" (pct-encode (name id))))
    (string? id)  id
    :else         (str (or *base-iri* "urn:palomar:") (pct-encode id))))

(defn- check-iri! [iri]
  (when-let [problem (nt/iri-problem iri)]
    (throw (ex-info (str "refusing to write an invalid IRI <" iri ">: " problem)
                    {:iri iri :problem problem}))))

(defn checked
  "`triples` after checking every IRI they hold (subject, predicate, IRI object,
   datatype): an invalid one throws rather than corrupting the document."
  [triples]
  (doseq [[s p o] triples]
    (check-iri! s)
    (check-iri! p)
    (when (:iri o) (check-iri! (:iri o)))
    (when (:datatype o) (check-iri! (:datatype o))))
  triples)

(defn- iri-index
  "Map entity id → its authority `:iri`, for the entities of `record` that carry
   one (e.g. a Manifestation's data.bnf ARK). Export prefers these over the
   synthetic `urn:palomar:` fallback, for both subject and reference-object IRIs."
  [record]
  (into {} (keep (fn [e] (when-let [i (:iri e)] [(:id e) i]))) (:entities record)))

(defn- crm-term?
  "True for a `:crm/*` keyword (a CIDOC-CRM class or property)."
  [x]
  (and (keyword? x) (= "crm" (namespace x))))

(def skos-base "http://www.w3.org/2004/02/skos/core#")

(def vocab-base
  "The `palomar:` vocabulary (`identity/vocab`)."
  identity/vocab)

(def rico-base
  "The RiC-O namespace, for the archival view (ADR 0045)."
  "https://www.ica.org/standards/RiC/ontology#")

(defn viewable-predicate?
  "Predicates the RDF view expresses: the LRMoo WEMI vocabulary, the CIDOC-CRM
   predicates the rich graph carries (e.g. `:crm/P129_is_about` for a subject),
   the SKOS ones (for concepts), RiC-O, and Palomar's identity relations
   between agents (`palomar.identity`, ADR 0061), written by
   `identity/export-rule`. The floor (`:canon/*`) and native
   (`:intermarc/*`) predicates are still export loss."
  [p]
  (and (keyword? p) (or (contains? #{"lrmoo" "crm" "skos" "rico"} (namespace p))
                        (identity/relation? p))))

(defn term-iri
  "IRI of an `:lrmoo/*`, `:crm/*`, `:skos/*`, `:rico/*` term (class or
   property), or of a Palomar identity relation (its own IRI; what an export
   writes for it is `identity/rdf-predicate`'s)."
  [k]
  (cond (crm-term? k)               (str crm-base (name k))
        (identity/relation? k)      (identity/relation-iris k)
        (= "skos" (namespace k))    (str skos-base (name k))
        (= "rico" (namespace k))    (str rico-base (name k))
        :else                       (lrmoo/iri k)))

(defn- typed-kind?
  "True if entity kind `k` is one the RDF view types — an LRMoo WEMI class or any
   CIDOC-CRM class (so agents `E21_Person`, subjects `E55_Type`/`E53_Place`, … are
   typed, not just F1–F5)."
  [k]
  (or (lrmoo/entity-kind? k)
      (contains? #{:lrmoo/F27_Work_Creation :lrmoo/F28_Expression_Creation :lrmoo/F30_Manifestation_Creation
                   :lrmoo/F32_Item_Production_Event} k)
      (crm-term? k)
      (and (keyword? k) (= "rico" (namespace k)))))

(def appellation-class
  "IRI of `E41_Appellation` (CIDOC CRM), the class of the node an entity's
   string is written on."
  (str crm-base "E41_Appellation"))

(def identified-by
  "IRI of `P1_is_identified_by` (CIDOC CRM), linking an entity to its
   appellation (range E41)."
  (str crm-base "P1_is_identified_by"))

(def symbolic-content
  "IRI of `P190_has_symbolic_content` (CIDOC CRM), the string of an appellation
   (domain E90, of which E41 is a subclass)."
  (str crm-base "P190_has_symbolic_content"))

(def ^:private string-predicates
  "IR shorthands for an entity's string: an LRMoo entity's title and a CRM
   entity's label (a subject concept or place)."
  #{:lrmoo/R33_has_string :crm/P190_has_symbolic_content})

(defn appellation-iri
  "A deterministic IRI for the appellation carrying string `s` of the entity at
   `entity-iri`: the same title of the same entity always names the same node,
   under `*base-iri*` when it is bound."
  [entity-iri s]
  (str (if *base-iri* (str *base-iri* "appellation/") "urn:palomar:appellation:")
       (model/sha256-hex (str entity-iri "|" s) 16)))

(defn- string-triples
  "The RDF for an entity's string `v` (`:lrmoo/R33_has_string` or
   `:crm/P190_has_symbolic_content` in the IR). Neither may sit on the entity:
   R33's domain is F12 Nomen and P190's E90 Symbolic Object, and a Work, an
   Expression or a subject concept is neither. So the string hangs on an
   appellation the entity is identified by: entity —P1_is_identified_by→
   E41_Appellation —P190_has_symbolic_content→ \"v\" (ADR 0022). P1's range is
   E41, which F12 Nomen is not a subclass of, so the node is an E41, not a Nomen."
  [s-iri v lang]
  (let [n (appellation-iri s-iri v)]
    [[s-iri identified-by {:iri n}]
     [n rdf-type {:iri appellation-class}]
     [n symbolic-content (cond-> {:lit v} lang (assoc :lang lang))]]))

(def identifier-class
  "IRI of `E42_Identifier` (CIDOC CRM): the class of the node an
   identifier of the Manifestation is written on (ADR 0093)."
  (str crm-base "E42_Identifier"))

(defn identifier-iri
  "A deterministic IRI for the identifier `v` of the entity at `entity-iri`,
   under `*base-iri*` when it is bound."
  [entity-iri v]
  (str (if *base-iri* (str *base-iri* "identifier/") "urn:palomar:identifier:")
       (model/sha256-hex (str entity-iri "|" v) 16)))

(defn manifestation
  "The one resource the record describes, its Manifestation, a performance or a
   made thing (`view/described`), or nil when it has none or several."
  [record]
  (let [fs (view/described record)]
    (when (= 1 (count fs)) (first fs))))

(defn- identifier-triples
  "The record's identifiers (`:canon/identifier`, in `as`) written on its
   Manifestation: F3 —P1_is_identified_by→ E42_Identifier
   —P190_has_symbolic_content→ \"v\" (ADR 0093). E42 is a symbolic object,
   so the string sits on it, not on an appellation of it. No type is
   written: the floor does not say which scheme an identifier is of. The
   number of a part of the resource (`identifiers/of-resource?`) identifies
   no Manifestation of the record, and is not written."
  [record as iri]
  (when-let [m (manifestation record)]
    (let [mi (iri (:id m)) own? (identifiers/of-resource? record)]
      (for [v (distinct (keep #(when (and (= :canon/identifier (:predicate %)) (= (:id record) (:subject %))
                                          (string? (:value %)) (not (str/blank? (:value %))) (not (model/out-of-force? %))
                                          (own? (:value %)))
                                 (:value %))
                              as))
            :let [n (identifier-iri mi v)]
            t [[mi identified-by {:iri n}]
               [n rdf-type {:iri identifier-class}]
               [n symbolic-content {:lit v}]]]
        t))))

(defn- entity-identifier-triples
  "The identifiers the source states for each of `ents` (`:identifiers`,
   an INTERMARC-NG entity record's ARK), written on its node: node
   —P1_is_identified_by→ E42_Identifier —P190_has_symbolic_content→ \"id\"
   (ADR 0158)."
  [ents iri]
  (for [e ents v (distinct (:identifiers e))
        :let [ni (iri (:id e)) n (identifier-iri ni v)]
        t [[ni identified-by {:iri n}]
           [n rdf-type {:iri identifier-class}]
           [n symbolic-content {:lit v}]]]
    t))

(defn subject-id-triples
  "The ids of `record`'s linked subjects (`:canon/subject-id`, in `as`) that
   are no IRI, written on the subject's node: node —P1_is_identified_by→
   E42_Identifier —P190_has_symbolic_content→ \"id\" (ADR 0108). An IRI id
   is the node itself."
  [record as iri]
  (let [nodes (subjects/linked-nodes record)]
    (for [v (distinct (concat (keep #(when-let [n (and (= :canon/subject-id (:predicate %)) (not (model/out-of-force? %))
                                                       (nodes (:subject %)))]
                                       (when-let [id (subjects/written-id {:id (:value %)})] [n id]))
                                    as)
                              ;; an element's number, on the element's node (ADR 0230)
                              (when (some #(= :canon/subject-element-id (:predicate %)) as)
                                (map (juxt :node :id) (subjects/element-identifiers record)))))
          :let [[n id] v
                ni (iri n)
                e  (identifier-iri ni id)]
          t [[ni identified-by {:iri e}]
             [e rdf-type {:iri identifier-class}]
             [e symbolic-content {:lit id}]]]
      t)))

(defn agent-id-triples
  "The authority records and ids of `record`'s agents (`:canon/agent-authority`,
   `:canon/agent-id`, in `as`) written on the node of each actor the view
   states for the agent (`agent-ids/actor-nodes`): actor
   —P1_is_identified_by→ E42_Identifier —P190_has_symbolic_content→ \"id\"
   (ADR 0111)."
  [record as iri]
  (let [actors (agent-ids/actor-nodes record)]
    (for [[n id] (distinct (for [a as
                                 :when (and (#{:canon/agent-authority :canon/agent-id} (:predicate a))
                                            (string? (:value a)) (not (model/out-of-force? a)))
                                 n (sort-by str (actors (:subject a)))]
                             [n (:value a)]))
          :let [ni (iri n)
                e  (identifier-iri ni id)]
          t [[ni identified-by {:iri e}]
             [e rdf-type {:iri identifier-class}]
             [e symbolic-content {:lit id}]]]
      t)))

(def has-note
  "IRI of `P3_has_note` (CIDOC CRM, domain E1): a note on the
   Manifestation (ADR 0095)."
  (str crm-base "P3_has_note"))

(defn record-note?
  "True when `a`, among `as`, is one of `record`'s notes: a string
   `:canon/note` on the record, or on a fragment the record points at
   through `:canon/note` (a MODS or DC note), not blank."
  [record as]
  (let [refd (into #{} (keep #(when (and (= :canon/note (:predicate %)) (= (:id record) (:subject %))
                                         (model/reference-value? (:value %)))
                                (:value/target (:value %))))
                   as)]
    (fn [{:keys [subject predicate value]}]
      (and (= :canon/note predicate) (string? value) (not (str/blank? value))
           (or (= (:id record) subject) (contains? refd subject))))))

(defn- note-triples
  "The record's notes (`record-note?`, in `as`) written on its one
   Manifestation: F3 —P3_has_note→ \"text\" (ADR 0095). A note's kind,
   label and language are not written."
  [record as iri]
  (when-let [m (manifestation record)]
    (let [mi    (iri (:id m))
          note? (record-note? record as)]
      (for [v (distinct (keep #(when (and (note? %) (not (model/out-of-force? %))) (:value %)) as))]
        [mi has-note {:lit v}]))))

(def text-class
  "IRI of `E33_Linguistic_Object` (CIDOC CRM): the class of a text."
  (str crm-base "E33_Linguistic_Object"))

(defn text-nodes
  "The entities of `record` that are texts of their own (E33 Linguistic
   Objects). A text is a symbolic object, so its string is its content
   (P190), not an appellation of it."
  [record]
  (into #{} (keep #(when (= :crm/E33_Linguistic_Object (:kind %)) (:id %))) (:entities record)))

(defn- text-triples
  "Each Expression `as` give a language is a text too: E33 Linguistic Object,
   the domain of P72 has language, as LRMoo's scope note of F2 says of an
   Expression that includes spoken or written text (ADR 0198)."
  [as iri]
  (for [e (distinct (keep #(when (= :crm/P72_has_language (:predicate %)) (:subject %)) as))]
    [(iri e) rdf-type {:iri text-class}]))

(def ^:private lang-tag
  "A well-formed BCP 47 tag, by its syntax only (`fr`, `en-GB`, `zh-Hant-TW`):
   what N-Triples and Turtle accept after `@`."
  #"[a-zA-Z]{1,8}(-[a-zA-Z0-9]{1,8})*")

(defn language-tag
  "`l` as an RDF language tag (`_` read as `-`, as in `en_GB`), or nil when it is
   not one: a value that would make the literal unparseable is not written."
  [l]
  (when (string? l)
    (let [t (str/replace (str/trim l) "_" "-")]
      (when (re-matches lang-tag t) t))))

(defn string-langs
  "String → language tag for the record's language-qualified canonical titles
   and subject headings: a `:canon/title`, `:canon/uniform-title` or
   `:canon/subject` fragment carrying a well-formed `:canon/lang`
   (`language-tag`). An entity string equal to such a value takes its
   language; a string with two different languages takes none."
  [record]
  (let [hits (for [p     [:canon/title :canon/uniform-title :canon/subject]
                   {:keys [value coord]} (qualified/values record p :canon/lang)
                   :let  [l (language-tag coord)]
                   :when l]
               [value l])]
    (into {} (for [[v ls] (group-by first hits)
                   :let  [ls (distinct (map second ls))]
                   :when (= 1 (count ls))]
               [v (first ls)]))))

(defn triples
  "The LRMoo view of `record` as RDF triples. Each WEMI entity is typed to its
   F-class; each `:lrmoo/*` assertion becomes an object-property triple (when its
   value is a reference) or a literal triple, except an entity's string, which
   is written through an E41 Appellation (`string-triples`). Each item is
   `[s-iri p-iri o]` with `o` = `{:iri s}` | `{:lit v}`.

   An identity claim between agents (`palomar.identity`) is written as
   `identity/rdf-predicate` says (`owl:sameAs`, its own relation, or not at
   all), never as a SKOS mapping (ADR 0061).

   With `{:certified-only? true}`, only `:asserted` assertions are emitted —
   the proof-backed subgraph an institution can ship with no fabricated identity —
   and only the entities those certified claims reference are typed.
   `:langs` gives the strings' languages when `record` is a part of a record
   (a dataset's graph): a title keeps its language whichever graph states it."
  ([record] (triples record {}))
  ([record {:keys [certified-only? langs]}]
   (let [idx     (iri-index record)
         iri     (fn [id] (or (get idx id) (entity-iri id)))
         langs   (or langs (string-langs record))
         as      (cond->> (:assertions record)
                   certified-only? (filterv model/asserted?))
         view-as (filterv #(viewable-predicate? (:predicate %)) as)
         refd    (when certified-only?
                   (into #{} (mapcat (fn [a]
                                       (cons (:subject a)
                                             (when (model/reference-value? (:value a))
                                               [(:value/target (:value a))])))
                                     view-as)))
         ;; an entity is certified if a determinate id (an authority :iri, or an
         ;; identifier its source states, an ARK, ADR 0158) fixes it, or a
         ;; certified claim references it — so a titleless ARK
         ;; Manifestation is kept, but a string-key Work (no iri, only :proposed
         ;; claims) is not (audit R2).
         ents    (cond->> (:entities record)
                   certified-only? (filterv #(or (:iri %) (seq (:identifiers %)) (contains? refd (:id %))
                                                 ;; the record's own identifiers fix its Manifestation
                                                 (and (= (:id %) (:id (manifestation record)))
                                                      (some (fn [a] (and (= :canon/identifier (:predicate a)) (= (:id record) (:subject a)))) as)))))
         ctx     (identity/context record)
         texts   (text-nodes record)]
     (concat
      (for [e ents
            :when (typed-kind? (:kind e))]
        [(iri (:id e)) rdf-type {:iri (term-iri (:kind e))}])
      (mapcat (fn [a]
                (let [v (:value a)]
                  (cond
                    (and (identity/relation? (:predicate a)) (model/reference-value? v))
                    (let [o (iri (:value/target v))]
                      (when-let [p (identity/rdf-predicate a ctx)]
                        [[(iri (:subject a)) p {:iri o}]]))

                    (model/reference-value? v)
                    [[(iri (:subject a)) (term-iri (:predicate a)) {:iri (iri (:value/target v))}]]

                    (and (contains? string-predicates (:predicate a)) (not (texts (:subject a))))
                    (string-triples (iri (:subject a)) v (get langs v))

                    :else
                    [[(iri (:subject a)) (term-iri (:predicate a)) {:lit v}]])))
              view-as)
      (text-triples view-as iri)
      (identifier-triples record as iri)
      (entity-identifier-triples (filter #(typed-kind? (:kind %)) ents) iri)
      (subject-id-triples record as iri)
      (agent-id-triples record as iri)
      (note-triples record as iri)))))

(defn- nt-escape [s]
  (-> (str s)
      (str/replace "\\" "\\\\")
      (str/replace "\"" "\\\"")
      (str/replace "\n" "\\n")
      (str/replace "\r" "\\r")
      (str/replace "\t" "\\t")))

(defn- literal-suffix
  "A literal's language tag (`@fr`) or datatype (`^^<…>`), as N-Triples/Turtle write it."
  [o]
  (cond (:lang o)     (str "@" (:lang o))
        (:datatype o) (str "^^<" (:datatype o) ">")
        :else         ""))

(defn- nt-object [o]
  (if (:iri o)
    (str "<" (:iri o) ">")
    (str "\"" (nt-escape (:lit o)) "\"" (literal-suffix o))))

(defn render-ntriples
  "Render a seq of `[s p o]` triples (o = `{:iri _}` | `{:lit _ :lang :datatype}`) as N-Triples,
   one `<s> <p> o .` per line. Reused by alternative projections (e.g. the CRM
   down-projection) that augment the triple seq before rendering."
  [triples]
  (str/join "\n"
            (for [[s p o] (checked triples)]
              (str "<" s "> <" p "> " (nt-object o) " ."))))

(defn ->ntriples
  "Render `record`'s LRMoo triples as N-Triples. Returns \"\" for a record with no
   LRMoo content. `opts` may carry `:certified-only?` to emit only the
   proof-backed (`:asserted`) subgraph."
  ([record] (->ntriples record {}))
  ([record opts] (render-ntriples (triples record opts))))

;; ---------------------------------------------------------------------------
;; Turtle and JSON-LD — the same triple seq, prefixed/grouped (Turtle) and
;; web-native (compacted JSON-LD). `rdf:type` renders as Turtle's `a` and as
;; JSON-LD's `@type`; IRIs under a known namespace compact to `prefix:local`.
;; ---------------------------------------------------------------------------

(def ^:private rdf-prefixes
  {"crm"   "http://www.cidoc-crm.org/cidoc-crm/"
   "lrmoo" "http://iflastandards.info/ns/lrm/lrmoo/"
   "owl"   "http://www.w3.org/2002/07/owl#"
   "rdf"   "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
   "skos"  "http://www.w3.org/2004/02/skos/core#"})

(def ^:private plain-local
  "A local name every Turtle reader takes unescaped, and JSON-LD reads as the
   suffix of a compact IRI: ASCII letters, digits and `_`, with `-` and `.`
   inside (PN_LOCAL holds more, but only escaped)."
  #"(?:[A-Za-z0-9_](?:[A-Za-z0-9_.-]*[A-Za-z0-9_-])?)?")

(defn- compact-prefix
  "The prefix name of `iri` if it is compactable, else nil: it sits under a
   known namespace and the rest is a plain local name, so `prefix:local` reads
   back as the same IRI (B3: an IRI such as `crm:-x` is not Turtle)."
  [iri]
  (some (fn [[pfx ns]] (when (and (str/starts-with? iri ns) (re-matches plain-local (subs iri (count ns)))) pfx))
        rdf-prefixes))

(defn- compact-iri
  "`prefix:local` if `iri` is compactable (see `compact-prefix`), else nil."
  [iri]
  (when-let [pfx (compact-prefix iri)]
    (str pfx ":" (subs iri (count (rdf-prefixes pfx))))))

(defn- ttl-iri [iri] (or (compact-iri iri) (str "<" iri ">")))
(defn- ttl-term [o] (if (:iri o) (ttl-iri (:iri o)) (str "\"" (nt-escape (:lit o)) "\"" (literal-suffix o))))

(defn- turtle-prefixes
  "The `@prefix` lines for the namespaces `triples` use, in subject,
   predicate or object position."
  [triples]
  (let [used (into (sorted-set)
                   (comp (mapcat (fn [[s p o]]
                                   [(compact-prefix s)
                                    (when (not= p rdf-type) (compact-prefix p))
                                    (when (:iri o) (compact-prefix (:iri o)))]))
                         (remove nil?))
                   triples)]
    (for [pfx used] (str "@prefix " pfx ": <" (rdf-prefixes pfx) "> ."))))

(defn- turtle-statements
  "`triples` as Turtle statements grouped by subject, each line indented by
   `indent`: `a` for `rdf:type`, `;` between predicates, `,` between objects."
  [triples indent]
  (let [by-subj (group-by first triples)]
    (for [s (distinct (map first triples))]
      (let [preds (distinct (map second (by-subj s)))
            lines (for [p preds]
                    (let [os (->> (by-subj s) (filter #(= p (second %))) (map #(nth % 2)))]
                      (str indent "    " (if (= p rdf-type) "a" (ttl-iri p)) " "
                           (str/join " , " (map ttl-term os)))))]
        (str indent (ttl-iri s) "\n" (str/join " ;\n" lines) " .")))))

(defn render-turtle
  "Render a `[s p o]` triple seq as Turtle: `@prefix` headers for the namespaces
   actually used, then statements grouped by subject — `a` for `rdf:type`, `;`
   between predicates and `,` between repeated objects. nil for an empty seq."
  [triples]
  (when (seq (checked triples))
    (let [header (turtle-prefixes triples)]
      (str (str/join "\n" header) (when (seq header) "\n\n")
           (str/join "\n" (turtle-statements triples ""))))))

(defn render-nquads
  "Render `graphs` — `[[graph-iri triples] …]`, `graph-iri` nil for the default
   graph — as N-Quads (https://www.w3.org/TR/n-quads/), one `<s> <p> o <g> .` per
   line. Every IRI is checked, graph names included."
  [graphs]
  (str/join "\n"
            (for [[g ts] graphs
                  :when  (seq ts)
                  [s p o] (checked ts)]
              (do (when g (check-iri! g))
                  (str "<" s "> <" p "> " (nt-object o) (when g (str " <" g ">")) " .")))))

(defn render-trig
  "Render `graphs` (as `render-nquads`) as TriG (https://www.w3.org/TR/trig/): the
   prefixes of every graph, then each non-empty graph as a `<g> { … }` block of
   Turtle statements (the default graph's statements unwrapped). nil when empty."
  [graphs]
  (let [graphs (filter (comp seq second) graphs)]
    (when (seq graphs)
      (doseq [[g ts] graphs] (when g (check-iri! g)) (checked ts))
      (let [header (turtle-prefixes (mapcat second graphs))]
        (str (str/join "\n" header) (when (seq header) "\n\n")
             (str/join "\n\n"
                       (for [[g ts] graphs]
                         (if g
                           (str "<" g "> {\n" (str/join "\n" (turtle-statements ts "    ")) "\n}")
                           (str/join "\n" (turtle-statements ts ""))))))))))

(defn render-jsonld
  "Render a `[s p o]` triple seq as compacted JSON-LD: an `@context` of the
   namespace prefixes and an `@graph` of one node object per subject (`@type` for
   `rdf:type`, `{\"@id\" …}` for IRI objects). nil for an empty seq."
  [triples]
  (when (seq (checked triples))
    (let [by-subj (group-by first triples)
          add     (fn [m k v] (update m k (fn [ex] (cond (nil? ex) v (vector? ex) (conj ex v) :else [ex v]))))
          term    (fn [o] (cond
                            (:iri o)      {"@id" (or (compact-iri (:iri o)) (:iri o))}
                            (:lang o)     {"@value" (:lit o) "@language" (:lang o)}
                            (:datatype o) {"@value" (:lit o) "@type" (:datatype o)}
                            :else         (:lit o)))
          node    (fn [s]
                    (reduce (fn [acc [_ p o]]
                              (if (= p rdf-type)
                                (add acc "@type" (or (compact-iri (:iri o)) (:iri o)))
                                (add acc (or (compact-iri p) p) (term o))))
                            {"@id" s}
                            (by-subj s)))]
      (json/write-str {"@context" rdf-prefixes
                       "@graph"   (mapv node (distinct (map first triples)))}))))

(defn ->turtle
  "Render `record`'s LRMoo triples as Turtle (\"\" when empty). `opts` may carry
   `:certified-only?`."
  ([record] (->turtle record {}))
  ([record opts] (or (render-turtle (triples record opts)) "")))

(defn ->jsonld
  "Render `record`'s LRMoo triples as compacted JSON-LD (\"\" when empty). `opts`
   may carry `:certified-only?`."
  ([record] (->jsonld record {}))
  ([record opts] (or (render-jsonld (triples record opts)) "")))

(def ^:private event-kinds
  "The events the view writes an agent as the actor of (`P14_carried_out_by`):
   the creation of a Work or an Expression (ADR 0069), the publication or
   production of a Manifestation (ADR 0036), the making of its copies or of a thing
   (ADR 0278), and an
   activity that is a part of one or was done with it (ADR 0199)."
  #{:lrmoo/F27_Work_Creation :lrmoo/F28_Expression_Creation :lrmoo/F30_Manifestation_Creation
    :lrmoo/F32_Item_Production_Event :crm/E12_Production :crm/E7_Activity})

(defn- bare-name
  "A heading without the ISBD punctuation that ends it, as an event's actor is
   named (`Breton, André,` → `Breton, André`)."
  [s]
  (-> (str s) (str/replace #"[\[\]]" "") (str/replace #"(?<![\s:;,/=])[\s:;,/=]+$" "") str/trim))

(defn- written-actors
  "The names of the actors `record`'s events are carried out by, or that it
   relates to its resource (`:crm/P141_assigned`): an agent so named is
   written, in its role, by the view."
  [record]
  (let [kinds  (into {} (map (juxt :id :kind)) (:entities record))
        as     (:assertions record)
        actors (into #{} (keep #(when (or (= :crm/P141_assigned (:predicate %))
                                          (and (= :crm/P14_carried_out_by (:predicate %)) (event-kinds (kinds (:subject %)))))
                                  (get-in % [:value :value/target])))
                     as)]
    (into #{} (keep #(when (and (actors (:subject %)) (= :crm/P190_has_symbolic_content (:predicate %)) (string? (:value %)))
                       (bare-name (:value %))))
          as)))

(declare subject-losses unwritten-losses)

(defn export-losses
  "Export-edge loss (ADR 0015): this exporter serialises only the `:lrmoo/*`
   view, so every other predicate the record carries (native `:intermarc/*`,
   canonical, …) is *dropped* from the N-Triples target. One `:loss/dropped`
   diagnostic per distinct dropped predicate per subject, `:edge :export`,
   but an agent the view writes as an event's actor (`written-actors`) is
   not lost, nor a subject it links to the Expression
   (`subjects/linked-fragments`): of that, what its node does not say
   (`subjects/rdf-read-back`)."
  [record]
  (let [linked (subjects/linked-fragments record)]
    (-> (vec (subject-losses record linked))
        (into (when (manifestation record) (description/without-told (identifiers/part-losses record "the LRMoo RDF view") record)))
        (into (description/identity-losses record))
        (into (unwritten-losses record linked)))))

(def ^:private subject-preds
  #{:canon/subject :canon/subject-kind :canon/subject-relation :canon/subject-scheme
    :canon/subject-element-id :canon/subject-id :canon/subject-source :canon/subject-subdivision :canon/lang})

(defn- subject-losses
  "What the node of a linked subject does not say (`subjects/rdf-read-back`):
   its language is said when its heading's literal is tagged with it
   (`string-langs`)."
  [record linked]
  (let [langs (string-langs record)]
    (subjects/unwritten-coords record "LRMoo RDF view"
                               (fn [s]
                                 (if (contains? linked (:fragment s))
                                   (assoc (subjects/rdf-read-back s)
                                          :lang (when (and (:lang s) (= (:lang s) (get langs (:heading s)))) (:lang s)))
                                   s)))))

(defn- norm-text [s] (str/replace (str/trim (str s)) #"\s+" " "))

(defn- strings-on
  "The strings the view writes on `record`'s entities of `kinds`, as the
   audit reads them (whitespace-insensitive)."
  [record kinds]
  (let [ids (into #{} (keep #(when (kinds (:kind %)) (:id %))) (:entities record))]
    (into #{} (keep #(when (and (ids (:subject %)) (string? (:value %)) (viewable-predicate? (:predicate %)))
                       (norm-text (:value %))))
          (:assertions record))))

(defn- written-by-view
  "A predicate of `record`'s floor or of its source the view writes,
   value by value: `(f assertion)` is true when the view writes its value.
   A linked subject's claims are written on its node; an agent the view
   writes as an event's actor (`written-actors`), and its authority and ids
   on that actor's node (`agent-id-triples`); a title on the record's
   WEMI entities, a date on its time-spans, as the audit looks for them; a
   part of a statement where the description table puts it
   (`description/places`); an agent's function and dates
   (`contributions/written?`); and
   a native field through its canonical twin, the fact read from the same
   source field into a field the native is lifted to, of the same value (or
   holding it, for a native joined with others), that the view writes
   (ADR 0092)."
  [record linked]
  (let [written (written-actors record)
        ;; a floor keeping a heading's $a holds the entry element
        ;; of the name written (`Verne` of `Verne, Jules`)
        heads?  (fn [v] (some #(or (= v %) (str/starts-with? % (str v ",")) (str/starts-with? % (str v " ("))) written))
        titles  (strings-on record #{:lrmoo/F1_Work :lrmoo/F2_Expression :lrmoo/F3_Manifestation :crm/E7_Activity :crm/E22_Human-Made_Object})
        dates   (strings-on record #{:crm/E52_Time-Span})
        note?   (record-note? record (:assertions record))
        actors  (agent-ids/actor-nodes record)
        stated? (description/written? record :rdf)
        agent?  (contributions/written? record)
        canon?  (fn [{:keys [predicate value] :as a}]
                  (or (stated? a) (agent? a)
                      (and (subject-preds predicate)
                           (or (contains? linked (:subject a)) (contains? linked (get-in a [:value :value/target]))))
                      ;; an agent's ids, on the actor the view writes for it (ADR 0111)
                      (and (#{:canon/agent-authority :canon/agent-id} predicate) (string? value)
                           (seq (actors (:subject a))))
                      (and (string? value)
                           (case predicate
                             :canon/agent (boolean (heads? (bare-name value)))
                             :canon/title (or (contains? titles (norm-text value)) (contains? titles (norm-text (bare-name value))))
                             :canon/date  (contains? dates (norm-text value))
                             :canon/identifier (and (= (:id record) (:subject a)) (some? (manifestation record))
                                                    (not (str/blank? value)))
                             :canon/note (and (some? (manifestation record)) (note? a))
                             false))))
        twin?   (cov/written-through-twin record canon?)]
    (cov/through-fragments record (fn [{:keys [predicate] :as a}]
                                    (if (= "canon" (namespace predicate)) (canon? a) (or (stated? a) (agent? a) (twin? a)))))))

(defn- unwritten-losses
  [record linked]
  (->> (:assertions record)
       (remove #(viewable-predicate? (:predicate %)))
       (remove (written-by-view record linked))
       (map (juxt :subject :predicate))
       distinct
       (mapv (fn [[subject pred]]
               (dx/loss {:category     :dropped
                         :subject      subject
                         :edge         :export
                         :source-field pred
                         ;; an RDF graph has room for it: the view does not
                         ;; write it (ADR 0068)
                         :cause        :unimplemented
                         :message      (str (pr-str pred)
                                            " is not written by the LRMoo RDF view")})))))

(defn exporter
  "ADR 0007 exporter: render the LRMoo view of `records` as one N-Triples
   document, and report what the target cannot express as export-edge loss
   (ADR 0015). `opts` may carry `:certified-only?` to ship only the
   proof-backed subgraph. `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [opts records]
  {:output      (->> records
                     (into [] (comp (map #(->ntriples % opts)) (remove str/blank?)))
                     (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
