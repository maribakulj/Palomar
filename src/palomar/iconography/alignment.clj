(ns palomar.iconography.alignment
  "Mapping sets between vocabularies: tables of `subject relation object`,
   each row with who made it and how (ADR 0091).

   The exchange format is SSSOM (Simple Standard for Sharing Ontological
   Mappings, https://w3id.org/sssom/), as TSV with its YAML header:
   `read-sssom`, `->sssom`. The mappings a SKOS file states between its
   concepts and others are read as such a set (`from-skos`).

   A mapping is a map:
   - `:subject`, `:object`, canonical IRIs (`schemes/canonical`). An object
     may be a compound, `{:all [iri…]}` (a concept two others express
     together) or `{:any [iri…]}` (a concept two others cover between them),
     after ISO 25964-2; in SSSOM a `composed entity expression`, its members
     joined by ` + ` or ` | `. It is `:none` when a curator looked and found
     no equivalent (`sssom:NoTermFound`);
   - `:relation`, `relations`: SKOS's five, or `:unspecified`
     (`skos:mappingRelation`), a link whose kind nobody stated. It is never
     read as an equivalence;
   - `:not?`, true when the row denies the relation;
   - `:justification`, a SEMAPV term, `:authors`, `:reviewers`, `:date`,
     `:confidence`, `:set`, `:row`.

   `problems` checks a set before it is used."
  (:require [clojure.string :as str]
            [palomar.iconography.schemes :as schemes]
            [palomar.plugins.lrmoo.ntriples :as nt]))

(def ^:private skos-ns "http://www.w3.org/2004/02/skos/core#")
(def ^:private sssom-ns "https://w3id.org/sssom/")

(def ^:private predicates
  "Relation → the predicate it is written with."
  {:exact (str skos-ns "exactMatch") :close (str skos-ns "closeMatch") :broad (str skos-ns "broadMatch")
   :narrow (str skos-ns "narrowMatch") :related (str skos-ns "relatedMatch") :unspecified (str skos-ns "mappingRelation")})

(def relations
  "What a mapping says of its object: the same as its subject, close to it,
   broader or narrower than it, related, or linked in no stated way."
  (set (keys predicates)))

(def ^:private by-predicate
  (merge (into {} (map (fn [[r p]] [p r])) predicates)
         {"http://www.w3.org/2002/07/owl#sameAs"             :exact
          "http://www.w3.org/2002/07/owl#equivalentClass"    :exact
          "http://www.w3.org/2000/01/rdf-schema#subClassOf"  :broad}))

(defn relation-of
  "The relation predicate IRI `p` states, or nil when it states none read
   here."
  [p]
  (by-predicate p))

;; ---------------------------------------------------------------------------
;; SSSOM
;; ---------------------------------------------------------------------------

(def ^:private built-in-prefixes
  "The prefixes SSSOM reserves: they need no declaration."
  {"sssom" sssom-ns "semapv" "https://w3id.org/semapv/vocab/" "skos" skos-ns "owl" "http://www.w3.org/2002/07/owl#"
   "rdf" "http://www.w3.org/1999/02/22-rdf-syntax-ns#" "rdfs" "http://www.w3.org/2000/01/rdf-schema#"
   "xsd" "http://www.w3.org/2001/XMLSchema#"})

(defn- refuse [line msg]
  (throw (ex-info (str "SSSOM" (when line (str ", line " line)) ": " msg) {:line line})))

(defn- unquote-yaml [v]
  (let [v (str/trim v)]
    (or (second (re-matches #"\"(.*)\"" v)) (second (re-matches #"'(.*)'" v)) v)))

(defn- read-header
  "The metadata of the header lines `[[n text]…]`, `#` taken off: `key:
   value`, a map or a list of scalars indented under `key:`. The YAML SSSOM
   sets use, an empty map or list written `{}` or `[]` among it; anything
   else is refused."
  [lines]
  (first
   (reduce (fn [[m open] [n l]]
             (let [[_ k v]  (re-matches #"(\w+):(?:\s+(.*))?" l)
                   [_ item] (re-matches #"\s*-\s+(.*)" l)
                   [_ k2 v2] (re-matches #"\s+[\"']?([\w.-]*)[\"']?:\s+(\S.*)" l)]
               (cond
                 (str/blank? l)                        [m open]
                 (and k (#{"{}" "[]"} (some-> v str/trim))) [(assoc m (keyword k) (if (= "{}" (str/trim v)) {} [])) nil]
                 (and k (re-find #"^[\[{|>&*]" (str v)))  (refuse n (str "a header value written as YAML of another form: " (pr-str l)))
                 (and (= "curie_map" k) (not (str/blank? v))) (refuse n (str "curie_map is a map of prefixes: " (pr-str l)))
                 (and k (not (str/blank? v)))          [(assoc m (keyword k) (unquote-yaml v)) nil]
                 k                                     [m (keyword k)]
                 (and open item (not= :curie_map open) (not (map? (m open)))) [(update m open (fnil conj []) (unquote-yaml item)) open]
                 (and open k2 (not (vector? (m open)))) [(assoc-in m [open k2] (unquote-yaml v2)) open]
                 :else                                 (refuse n (str "a header line not read: " (pr-str l))))))
           [{} nil] lines)))

(defn- expand
  "The IRI of `v`, an IRI or a CURIE of `prefixes`."
  [prefixes line v]
  (or (when (re-find #"^(?:https?|urn|info):" v) v)
      (when-let [[_ p local] (re-matches #"([\w.-]*):(.*)" v)]
        (when-let [base (prefixes p)] (str base local)))
      (refuse line (str "no prefix is declared for " (pr-str v)))))

(defn- iri [prefixes line v]
  (let [i (schemes/canonical (expand prefixes line v))]
    (when-let [p (nt/iri-problem i)] (refuse line (str (pr-str v) " is no IRI: " p)))
    i))

(def ^:private composed "composed entity expression")

(defn- read-object [prefixes line v type]
  (let [parts (fn [re] (mapv #(iri prefixes line (str/trim %)) (str/split v re)))]
    (cond
      (= (str sssom-ns "NoTermFound") (when-not (= composed type) (try (expand prefixes line v) (catch Exception _ nil)))) :none
      (= composed type) (cond (re-find #"\s\+\s" v) {:all (parts #"\s\+\s")}
                              (re-find #"\s\|\s" v) {:any (parts #"\s\|\s")}
                              :else (refuse line (str "a composed object names no two members joined by ' + ' or ' | ': " (pr-str v))))
      (re-find #"\s[+|]\s" v) (refuse line (str "a compound object, whose object_type must be '" composed "': " (pr-str v)))
      :else (iri prefixes line v))))

(defn- score [line k v lo]
  (when v
    (let [x (try (Double/parseDouble v) (catch NumberFormatException _ nil))]
      (if (and x (<= lo x 1.0)) x (refuse line (str k " " (pr-str v) " is no number from " lo " to 1"))))))

(defn- semapv [prefixes line v]
  (let [i (expand prefixes line v) b (built-in-prefixes "semapv")]
    (if (str/starts-with? i b) (str "semapv:" (subs i (count b))) i)))

(defn- read-row [{:keys [set prefixes columns]} [line text] n]
  (let [cells (str/split text #"\t" -1)
        _     (when (< (count columns) (count cells)) (refuse line (str (count cells) " cells for " (count columns) " columns")))
        row   (into {} (remove (comp str/blank? val)) (zipmap columns (map str/trim cells)))
        need  (fn [k] (or (row k) (refuse line (str "no " k))))
        many  (fn [k f] (when-let [v (row k)] (mapv #(f (str/replace (str/trim %) "\\|" "|")) (str/split v #"(?<!\\)\|"))))
        pred  (expand prefixes line (need "predicate_id"))
        subj  (need "subject_id")
        rel   (relation-of pred)
        slot  (fn [k] (or (row k) (get set (keyword k))))]
    (when (or (= composed (slot "subject_type")) (re-find #"\s[+|]\s" subj))
      (refuse line "a compound subject is not read: put the compound on the object side"))
    (when-not (contains? #{nil "Not"} (row "predicate_modifier"))
      (refuse line (str "predicate_modifier is Not or nothing, got " (pr-str (row "predicate_modifier")))))
    (into {} (filter (comp some? val))
          {:subject            (iri prefixes line subj)
           :subject-label      (row "subject_label")
           :relation           rel
           :predicate          (when-not rel pred)
           :not?               (when (row "predicate_modifier") true)
           :object             (read-object prefixes line (need "object_id") (slot "object_type"))
           :object-label       (row "object_label")
           :justification      (semapv prefixes line (need "mapping_justification"))
           :authors            (many "author_id" #(expand prefixes line %))
           :author-labels      (many "author_label" identity)
           :reviewers          (many "reviewer_id" #(expand prefixes line %))
           :reviewer-agreement (score line "reviewer_agreement" (row "reviewer_agreement") -1.0)
           :confidence         (score line "confidence" (row "confidence") 0.0)
           :similarity         (score line "similarity_score" (row "similarity_score") 0.0)
           :measure            (slot "similarity_measure")
           :tool               (slot "mapping_tool")
           :date               (slot "mapping_date")
           :comment            (row "comment")
           :set                (:mapping_set_id set)
           :row                n})))

(defn read-sssom
  "The mapping set of SSSOM/TSV text `s`: `{:set {slot value} :mappings
   [mapping…]}`. What cannot be read (no set id, a cell that names no IRI, a
   missing predicate or justification) is refused with its line, never
   skipped; a predicate that states no mapping relation is kept as
   `:predicate`, with no `:relation`."
  [s]
  (let [numbered (map-indexed (fn [i l] [(inc i) l]) (str/split-lines (str/replace-first s "\uFEFF" "")))
        [head body] (split-with #(str/starts-with? (second %) "#") numbered)
        set      (read-header (map (fn [[n l]] [n (str/replace-first l #"^#\s?" "")]) head))
        body     (remove (comp str/blank? second) body)
        columns  (some-> (first body) second (str/split #"\t" -1) (->> (mapv str/trim)))]
    (when-not (:mapping_set_id set) (refuse nil "the header names no mapping_set_id"))
    (doseq [c ["subject_id" "predicate_id" "object_id" "mapping_justification"]]
      (when-not (some #{c} columns) (refuse (ffirst body) (str "no column " c))))
    (when-not (apply distinct? columns) (refuse (ffirst body) "a column is named twice"))
    {:set      set
     :mappings (vec (map-indexed (fn [i l] (read-row {:set set :columns columns :prefixes (merge (:curie_map set) built-in-prefixes)} l (inc i)))
                                 (rest body)))}))

(defn- cell [v] (some-> v str (str/replace #"[\t\r\n]+" " ")))

(def ^:private columns
  [["subject_id" :subject] ["subject_label" (comp cell :subject-label)]
   ["predicate_id" #(or (some-> (:relation %) predicates) (:predicate %))]
   ["predicate_modifier" #(when (:not? %) "Not")]
   ["object_id" #(let [{:keys [all any] :as o} (:object %)]
                   (cond (= :none o) (str sssom-ns "NoTermFound") all (str/join " + " all) any (str/join " | " any) :else o))]
   ["object_label" (comp cell :object-label)]
   ["object_type" #(when (map? (:object %)) composed)]
   ["mapping_justification" :justification]
   ["author_id" #(some->> (:authors %) (str/join "|"))]
   ["author_label" #(some->> (:author-labels %) (map (fn [l] (str/replace (cell l) "|" "\\|"))) (str/join "|"))]
   ["reviewer_id" #(some->> (:reviewers %) (str/join "|"))] ["reviewer_agreement" :reviewer-agreement]
   ["mapping_date" :date] ["confidence" :confidence]
   ["similarity_score" :similarity] ["similarity_measure" :measure] ["mapping_tool" (comp cell :tool)]
   ["comment" (comp cell :comment)]])

(def ^:private row-slots
  "The slots each row states, so that the header does not."
  #{:mapping_date :similarity_measure :mapping_tool :object_type :subject_type :curie_map})

(defn ->sssom
  "Mapping set `{:set :mappings}` as SSSOM/TSV: IRIs in full, one row a
   mapping in order, only the columns some row fills."
  [{:keys [set mappings]}]
  (let [used (filter (fn [[c f]] (or (#{"subject_id" "predicate_id" "object_id" "mapping_justification"} c) (some (comp some? f) mappings))) columns)
        abbreviate #(str/replace (str %) (re-pattern (str "^" skos-ns)) "skos:")]
    (str (str/join (for [[k v] (sort-by key (apply dissoc set row-slots))]
                     (if (coll? v)
                       (str "# " (name k) ":\n" (str/join (for [x v] (if (map-entry? x) (str "#   " (key x) ": " (val x) "\n") (str "#   - " x "\n")))))
                       (str "# " (name k) ": " (cell v) "\n"))))
         (str/join "\t" (map first used)) "\n"
         (str/join (for [m mappings]
                     (str (str/join "\t" (for [[c f] used] (cond-> (str (f m)) (= "predicate_id" c) abbreviate))) "\n"))))))

;; ---------------------------------------------------------------------------
;; From SKOS
;; ---------------------------------------------------------------------------

(def unstated
  "How a mapping was made, when its publisher does not say."
  "semapv:UnspecifiedMatching")

(def by-hand "Made by a person." "semapv:ManualMappingCuration")

(defn from-skos
  "The mappings SKOS `triples` state, as a set's (`:set` its id), towards the
   vocabulary `:to` when given. A SKOS file says neither who made a mapping
   nor how: `:justification` is `unstated` unless whoever imports it states
   one, with `:authors`, which makes it their word."
  [triples {:keys [set to justification authors date] :or {justification unstated}}]
  (let [label (reduce (fn [m [s p o]] (if (and (= (str skos-ns "prefLabel") (:iri p)) (:lit o)) (update m (:iri s) #(or % (:lit o))) m)) {} triples)]
    (vec (map-indexed
          (fn [i m] (assoc m :row (inc i)))
          (distinct
           (for [[s p o] triples
                 :let  [r (when (str/starts-with? (str (:iri p)) skos-ns) (relation-of (:iri p)))]
                 :when (and r (:iri s) (:iri o))
                 :let  [{:keys [scheme iri]} (schemes/identify (:iri o))]
                 :when (or (nil? to) (= to scheme))]
             (cond-> {:subject (schemes/canonical (:iri s)) :relation r :object iri :justification justification :set set}
               (label (:iri s)) (assoc :subject-label (label (:iri s)))
               (seq authors)    (assoc :authors (vec authors))
               date             (assoc :date date))))))))

;; ---------------------------------------------------------------------------
;; What a mapping is worth
;; ---------------------------------------------------------------------------

(defn curated?
  "True when a person decided the mapping: made by hand, or reviewed by
   someone who agreed. One its reviewer disagreed with is not, whoever made
   it; nor is one computed, or whose making nobody states."
  [{:keys [justification reviewers reviewer-agreement]}]
  (let [agreement (or reviewer-agreement 1.0)]
    (boolean (or (and (= by-hand justification) (not (neg? agreement)))
                 (and (or (= "semapv:MappingReview" justification) (seq reviewers)) (pos? agreement))))))

(def ^:private inverse {:broad :narrow :narrow :broad})

(defn invert
  "Mapping `m` read from its object to its subject; nil for a compound (one
   member is not the whole) and for no equivalent."
  [{:keys [subject object relation] :as m}]
  (when (string? object)
    (cond-> (assoc (dissoc m :subject-label :object-label) :subject object :object subject :relation (inverse relation relation) :inverted? true)
      (:object-label m)  (assoc :subject-label (:object-label m))
      (:subject-label m) (assoc :object-label (:subject-label m)))))

;; ---------------------------------------------------------------------------
;; The checks
;; ---------------------------------------------------------------------------

(defn- disagree?
  "True when the mappings `ms` of one pair cannot all hold: one said and
   denied; exact and broader, narrower or related (SKOS S46); broader and
   narrower."
  [ms]
  (let [said   (set (keep :relation (remove :not? ms)))
        denied (set (keep :relation (filter :not? ms)))]
    (or (some said denied)
        (and (said :exact) (some said [:broad :narrow :related]))
        (and (said :broad) (said :narrow)))))

(defn problems
  "What is wrong with `mappings`, each `{:problem :rows :subject :object
   :message}`, in the order of the rows. Given the schemes they map `:from`
   and `:to`, a concept neither holds, and what their hierarchies refute, are
   found too:
   - `:unread-predicate`: it states no mapping relation; the row is not used;
   - `:duplicate`: a row that repeats another;
   - `:contradiction`: rows of one pair that cannot all hold;
   - `:unknown-subject`, `:unknown-object`: no concept of its scheme;
   - `:conflated-objects`: one concept exactly two, one broader than the
     other (a person and a scene of their life, say);
   - `:conflated-subjects`: two concepts exactly one;
   - `:crossed-hierarchy`: of two exact mappings, one's subject is under the
     other's, but its object is above."
  [mappings {:keys [from to]}]
  (let [found  (fn [problem ms msg] {:problem problem :rows (vec (sort (keep :row ms))) :subject (:subject (first ms)) :object (:object (first ms)) :message msg})
        good   (remove :not? (filter :relation mappings))
        exact  (filter #(and (= :exact (:relation %)) (string? (:object %))) good)
        above  (memoize (fn [scheme id] (if scheme (into #{} (map first) (schemes/ancestors scheme id)) #{})))
        exacts (group-by :subject exact)]
    (->> (concat
          (for [m mappings :when (nil? (:relation m))]
            (found :unread-predicate [m] (str (:predicate m) " states no mapping relation")))
          (for [[[s o] ms] (group-by (juxt :subject :object) (filter :relation mappings)) :when (disagree? ms)]
            (found :contradiction ms (str s " and " (pr-str o) " are mapped in ways that cannot all hold")))
          (for [[k ms] (group-by (juxt :subject :relation :object :not?) (filter :relation mappings)) :when (next ms)]
            (found :duplicate ms (str (first k) " is mapped " (count ms) " times the same way")))
          (when from
            (for [m mappings :when (nil? (schemes/concept from (:subject m)))]
              (found :unknown-subject [m] (str (:subject m) " is no concept of the source vocabulary"))))
          (when to
            (for [m mappings, o (let [o (:object m)] (cond (string? o) [o] (map? o) (or (:all o) (:any o))))
                  :when (nil? (schemes/concept to o))]
              (found :unknown-object [m] (str o " is no concept of the target vocabulary"))))
          (for [[s ms] exacts, a ms, b ms :when (contains? (above to (:object a)) (:object b))]
            (found :conflated-objects [a b] (str s " is exactly " (:object a) " and exactly the broader " (:object b))))
          (for [[o ms] (group-by :object exact) :let [ss (distinct (map :subject ms))] :when (next ss)]
            (found :conflated-subjects ms (str (count ss) " concepts are exactly " o)))
          (for [a exact, up (above from (:subject a)), b (exacts up) :when (contains? (above to (:object b)) (:object a))]
            (found :crossed-hierarchy [a b] (str (:subject a) " is under " up ", but its equivalent " (:object a) " is above " (:object b)))))
         (sort-by (juxt (comp first :rows) :problem))
         vec)))
