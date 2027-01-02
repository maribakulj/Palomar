(ns palomar.fidelity
  "Occurrence-level fidelity audit of a conversion.

   The loss report (`palomar.loss-report`) aggregates what each component
   *declares* it lost. That is not evidence of preservation: an exporter that
   silently leaves out one occurrence of a predicate it otherwise handles
   declares nothing, and the report stays clean. This namespace *observes* the
   output instead. It renders each record, decodes the document with a parser for
   its format, and classifies every string-valued assertion of the record:

   - `:present`     — the value appears in the decoded output;
   - `:reported`    — absent, but a loss diagnostic names its predicate for that
                      subject or for the record;
   - `:unaccounted` — absent and not reported: a silent loss.

   A conversion may be called lossless for a target only when nothing is
   `:unaccounted`. Values are compared whitespace-insensitively (XML text is
   trimmed by the mappings). The check is by value: a value that happens to occur elsewhere
   in the output counts as present, so this can miss a loss (false negative) but
   never invents one. A target with no decoder here is reported as unchecked.

   Strings are not all a graph says. For the RDF targets (`relation-targets`:
   N-Triples, CRM, CRM-only, N-Quads, and Turtle, TriG and JSON-LD read back by
   `palomar.plugins.lrmoo.rdf-read`)
   the audit also checks every relation (ADR 0033): each reference assertion the
   RDF view expresses must survive as the triple `iri(subject) —p→ iri(object)`,
   `p` its predicate or the CIDOC-CRM super-property a pure-CRM export writes in
   its place. A Work the export leaves unlinked from its Expression keeps every
   title, so no string check sees it; this one does. The relations are reported
   apart, under `:relations`, with the same three classes.

   A string found in a DC, MODS, MARC21 or IIIF output does not say under which
   field it was written: an author written as a subject keeps its string. For
   these targets (`reimport-targets`) the output is read back by Palomar's own
   reader for the format and its canonical facts compared, field by field,
   under `:roles`; what the re-import states that the record
   never did is `:invented`. A Linked Art output is not rendered from the
   RDF view and its context is remote, so it is read by its structure:
   the roles of its museum object (production actors and
   techniques, materials, types, keeper, owner, what its visual content
   represents and is about) are compared with the CIDOC-CRM paths the record
   states, under `:roles` and `:invented` too."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.convert :as convert]
            [palomar.curate :as curate]
            [palomar.diagnostics :as dx]
            [palomar.fidelity.description :as description]
            [palomar.fidelity.kinds :as kinds]
            [palomar.fidelity.ledger-audit :as ledger-audit]
            [palomar.fidelity.mods-ledger :as mods-ledger]
            [palomar.fidelity.rdf-standard :as rdf-standard]
            [palomar.fidelity.standard :as standard]
            [palomar.fidelity.statement-audit :as statement-audit]
            [palomar.fidelity.reading :as reading]
            [palomar.fidelity.wording :as wording]
            [palomar.identity :as identity]
            [palomar.inferences :as inferences]
            [palomar.ledger :as ledger]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.retention :as retention]
            [palomar.plugins.agent-ids :as agent-ids]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.content :as content]
            [palomar.plugins.authorship :as authorship]
            [palomar.plugins.events :as events]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.lido :as lido]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.rdf-read :as rr]
            [palomar.plugins.marc21.export :as marc21-export]
            [palomar.plugins.marc21.source :as source]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.asides :as asides]
            [palomar.plugins.transforms :as tx]
            [palomar.spokes :as spokes]
            [palomar.xml :as rx]))

;; --- decoders: every string value a document carries -------------------------

(defn- rdf-strings
  "The decoder of an RDF syntax read by `parse`: the IRIs and literals of its
   subjects and objects."
  [parse]
  (fn [doc] (into #{} (mapcat (fn [[s _ o]] (keep #(or (:lit %) (:iri %)) [s o]))) (parse doc))))

(def ^:private nt-strings (rdf-strings nt/parse))
(def ^:private nq-strings (rdf-strings nt/parse-quads))

(defn- json-values [x]
  (cond
    (string? x)     [x]
    (map? x)        (concat (keys x) (mapcat json-values (vals x)))   ; a language map's keys are content
    (sequential? x) (mapcat json-values x)
    (number? x)     [(str x)]
    :else           []))

(defn- json-strings [doc]
  (with-open [r (java.io.PushbackReader. (java.io.StringReader. doc) 64)]
    (loop [acc #{}]
      (let [v (json/read r :eof-error? false :eof-value ::eof)]
        (if (= ::eof v) acc (recur (into acc (json-values v))))))))

(defn- xml-node-strings [node]
  (when (map? node)
    (concat (vals (:attrs node))
            (let [t (str/join (filter string? (:content node)))]
              (when-not (str/blank? t) [t (str/trim t)]))
            (mapcat xml-node-strings (:content node)))))

(defn- xml-strings [doc]
  (let [body (str/replace doc #"<\?xml[^>]*\?>" "")]
    (set (xml-node-strings (rx/parse-str (str "<fidelity-wrap>" body "</fidelity-wrap>"))))))

(defn- marc21-strings
  "The strings of a MARCXML document, the Subject Heading and Term Source
   Code a subject field's second indicator names (`0`: lcsh): MARC21 states
   that scheme by the indicator, not in a subfield; and each agent's name as
   a MARC21 reader joins it (a body's `$a` and `$b`, ADR 0116), each
   title (a part's `$a $n $p`, ADR 0151), each uniform title (its access
   point's elements, ADR 0155) and each subject's heading (ADR 0148)."
  [doc]
  (let [body (str/replace doc #"<\?xml[^>]*\?>" "")
        tree (rx/parse-str (str "<fidelity-wrap>" body "</fidelity-wrap>"))
        els  (tree-seq map? (comp (partial filter map?) :content) tree)
        read (try (:records (convert/to-wemi :marc21 {} doc)) (catch clojure.lang.ExceptionInfo _ nil))]
    (-> (set (xml-node-strings tree))
        (into (keep (fn [{{:keys [tag ind2]} :attrs}]
                      (when (and tag (re-matches #"6\d\d" tag)) (subjects/marc21-schemes ind2))))
              els)
        (into (keep #(when (and (#{:canon/agent :canon/title :canon/uniform-title} (:predicate %)) (string? (:value %))) (:value %)))
              (mapcat :assertions read))
        ;; and each subject's heading as the reader joins its subfields (a
        ;; name's `$a` and `$d`, ADR 0148)
        (into (map :heading) (mapcat subjects/occurrences read)))))

(def ^:private decoders
  {:ntriples   nt-strings
   :crm        nt-strings
   :crm-only   nt-strings
   :turtle     (rdf-strings rr/parse-turtle)
   :jsonld     (rdf-strings rr/parse-jsonld)
   :linked-art json-strings
   :iiif       json-strings
   :dc         xml-strings
   :marc21     marc21-strings
   :marc21-archival xml-strings
   :marc21-fonds    xml-strings
   :marc21-authority xml-strings
   :marc21-object   xml-strings
   :mods       xml-strings
   :prov       nt-strings
   :nquads     nq-strings
   :trig       (rdf-strings rr/parse-trig)})

(defn decodable-targets
  "The targets whose output this audit can decode."
  []
  (set (keys decoders)))

;; --- the audit ---------------------------------------------------------------

(defn- norm
  "Whitespace-insensitive form of a value: XML text is trimmed of white space
   of every kind, as the mappings' `:trim` does (ADR 0096), and its runs of
   whitespace are not significant to the spokes' mappings."
  [s]
  (str/replace (or (tx/strip-space (str s)) "") #"\s+" " "))

(defn- unmarked
  "`v` without the mark of punctuation its subfield leaves at its end, before
   the next one; `marks`, those it may be, or a `+` after a space."
  ([v] (unmarked v ",;:/="))
  ([v marks] (str/replace v (re-pattern (str "(?:\\s*[" marks "]|\\s\\+)$")) "")))

(def ^:private written-aspects
  "Loss aspects that leave the value written: only its qualifier, granularity
   or provenance is lost (`diagnostics/loss-aspects`)."
  #{:qualifier :granularity :provenance})

(def ^:private value-aspects
  "Loss aspects of the value itself, a loss of none included: every aspect
   but `written-aspects`."
  (conj (apply disj dx/loss-aspects written-aspects) nil))

(defn carried-import-losses
  "The import-edge losses `record` carries on its diagnostics: what the
   reading of its source left out, reported on the record so that a stream
   carries them (the MARC family's non-sorting marks, a corrupt value, an
   undated 619 `$z`; ADR 0080)."
  [record]
  (filter #(= :import (dx/loss-edge %)) (dx/losses (:diagnostics record))))

(defn- reported?
  "The loss in `losses` (truthy) that accounts for a value: one that names `predicate` for `subject` or for the record
   — or, for a qualifier coord, names a field it qualifies (a dropped title takes
   its language with it, `export-coverage/coord-bases`). A part of a
   structured value (`field` of `whole`) is reported only by a loss that names
   that field or that value, or names neither: one
   field lost does not account for the others; a loss naming one string
   value accounts for that value only.

   A native value is also reached through the canonical fields a spoke mapping
   lifts it to (`export-coverage/native-targets`), but only by a loss naming
   that very value (trimmed): a value-less loss on a canonical field (a
   collapse, a role not carried) says nothing of which native was written
   (M1 review).

   A loss that touched only a value's qualifier, granularity or provenance
   (`diagnostics/loss-aspect`: a role not carried, fields collapsed) says the
   value itself is written: it accounts for no absent value of the field it
   qualifies, only for a qualifier coord's own value (a note kind dropped, a
   subject's indexing source), and so for a native lifted to such a coord
   among other fields, by a loss naming that very value."
  [losses rid {:keys [subject predicate value field whole]}]
  (let [;; a fact the loss names: an element's authority number, whose loss names the
        ;; field of the source; a value joined in a text that is withheld
        about? (fn [l] (and (or (= :canon/subject-element-id predicate)
                                (and (not= "canon" (namespace predicate)) (not (written-aspects (dx/loss-aspect l)))))
                            (some (fn [[s p v]] (and (= s subject) (= p predicate) (or (nil? whole) (= whole (:value/fields v)) (= whole v)))) (ledger/facts-of l))))
        own    (into #{predicate} (cov/coord-bases predicate))
        lifted (let [l (get cov/native-targets predicate)] (into (set l) (mapcat cov/coord-bases l)))
        ;; a coord, or a native lifted to coords only (a subject's $5)
        coord? (or (contains? cov/coord-bases predicate)
                   (let [l (get cov/native-targets predicate)] (and (seq l) (every? cov/coord-bases l))))]
    (some #(when (and (or (= subject (:subject %)) (= rid (:subject %)))
                      (or coord? (not (written-aspects (dx/loss-aspect %)))
                          ;; a native lifted to a qualifier coord among
                          ;; others (an INTERMARC 619 `$z`, a period or the
                          ;; term's source): a loss of that coord's very value
                          (and (contains? lifted (dx/loss-source-field %)) (contains? cov/coord-bases (dx/loss-source-field %))))
                      (let [{fs :loss/fields v :loss/value} (:detail %)
                            sf (dx/loss-source-field %)]
                        (or (about? %)
                            (and (contains? own sf)
                                 (or (nil? field) (nil? fs) (contains? fs field))
                                 ;; a loss about one value (a string, or a structured
                                 ;; value's fields) accounts for that value only
                                 (or (nil? v) (and (nil? field) (nil? value)) (= v (if field whole value))))
                            (let [v (if (map? v) (:id v) v)] ; the number of an element
                              (and (or (contains? lifted sf) (= predicate sf)) (nil? field) (string? v) (string? value) (= (norm v) (norm value)))))))
             %)
          losses)))

(defn- value-reported?
  "The loss in `losses` (truthy) that names `fact`'s field (its own or one it is lifted
   to) and one of the string `values`: an attribution's value or label is
   accounted for by a loss about that statement only, never by a value-less one."
  [losses rid {:keys [subject predicate]} values]
  (let [fields (let [l (get cov/native-targets predicate)]
                 (-> #{predicate} (into (cov/coord-bases predicate)) (into l) (into (mapcat cov/coord-bases l))))
        vs     (set (map norm values))]
    (some #(when (and (or (= subject (:subject %)) (= rid (:subject %)))
                      (contains? fields (dx/loss-source-field %))
                      (let [v (get-in % [:detail :loss/value])] (and (string? v) (contains? vs (norm v)))))
             %)
          losses)))

(defn- written-in-pieces?
  "True when the parts of heading `v` (`subjects/heading-parts`), in order,
   fall into runs each of which, joined, is among `seen`: a heading is
   written part by part, or with a main part that is already a chain (an
   INTERMARC 619 `$a`) before its subdivisions."
  [seen v]
  (let [parts (vec (subjects/heading-parts v))
        n     (count parts)
        ;; reach[i]: the first i parts fall into seen runs
        reach (reduce (fn [reach j]
                        (conj reach (boolean (some #(and (nth reach %)
                                                         (contains? seen (norm (str/join " -- " (subvec parts % j)))))
                                                   (range j)))))
                      [true]
                      (range 1 (inc n)))]
    (peek reach)))

(defn- cleaned-seen?
  "True when fact `a`, an agent's or a place's name, is among the decoded
   strings `seen` as the events rule cleans it (`events/clean`): a
   publisher transcribed in parentheses, \"(Gesellschaft …)\", is the
   name an event writes without them (ADR 0114, 0145)."
  [seen {:keys [predicate value]}]
  (and (contains? #{:canon/agent :canon/place} predicate) (string? value)
       (when-let [c (events/clean value)] (contains? seen (norm c)))))

(defn- present?
  "True when `value` of `predicate` is among the decoded strings `seen`. A
   combined native is written only as a part of the joined value, so for one any
   decoded string containing it counts (`export-coverage/combined-natives`),
   without its closing punctuation; a
   heading (`subjects/joined-fields`) is written in pieces, so it counts
   when its parts fall into runs each seen (`written-in-pieces?`); a part of
   a heading that is a BnF coded value is written as its label
   (`subjects/native-label`)."
  [seen predicate value]
  (let [v (norm (cov/native-text predicate value))]
    (or (contains? seen v)
        (and (contains? subjects/joined-fields predicate)
             (written-in-pieces? seen v))
        ;; without the mark that closes it before a part the join leaves
        ;; out (\"Peace Conference,\" before a date, ADR 0164)
        (and (contains? cov/combined-natives predicate)
             (let [b (str/replace v #"(?<![\s:;,/=])[\s:;,/=]+$" "")]
               (and (seq b) (some #(str/includes? % b) seen)))))))

;; --- what the audited export states -------------------------------------------

(def ^:dynamic ^:private *stated?*
  "The assertions the audited export states (a history target aside): bound
   by `audit-record` to the export's status policy — without proposals, the
   facts in force; with them, every assertion not out of force."
  (complement model/out-of-force?))

;; --- relations ----------------------------------------------------------------

(def ^:private relation-parsers
  "The targets whose relations this audit checks, with the parser of their
   output into `[s p o …]` terms."
  {:ntriples nt/parse :crm nt/parse :crm-only nt/parse :nquads nt/parse-quads
   :turtle rr/parse-turtle :jsonld rr/parse-jsonld :trig rr/parse-trig})

(def ^:private dataset-targets
  "The targets that write a dataset (named graphs, ADR 0029)."
  #{:nquads :trig})

(defn relation-targets
  "The targets whose relations (reference assertions) this audit checks."
  []
  (set (keys relation-parsers)))

(defn- relation-triples
  "The `[s p o]` IRI triples of an RDF `doc` of target `to` (literal objects
   left out)."
  [to doc]
  (into #{} (keep (fn [[s p o]] (when (and (:iri s) (:iri o)) [(:iri s) (:iri p) (:iri o)])))
        ((relation-parsers to) doc)))

(defn- relations
  "The relations of `record` the RDF view expresses, as `{:subject :predicate
   :target}`: its reference assertions on an LRMoo, CRM or SKOS predicate, under
   the export's status policy. Unlike string values, derived ones are checked:
   a WEMI link an inference pass made is exactly what the export must carry."
  [to record]
  (distinct
   (for [a (:assertions record)
         :when (and (model/reference-value? (:value a))
                    (rdf-standard/viewable? (:predicate a))
                    (or (convert/keeps-history? to) (*stated?* a)))]
     {:subject (:subject a) :predicate (:predicate a) :target (:value/target (:value a))})))

(defn- relation-audit
  "Classify the relations of `record` against the decoded `doc` (see the ns doc)."
  [to record doc losses]
  (let [idx     (into {} (keep (fn [e] (when-let [i (:iri e)] [(:id e) i]))) (:entities record))
        iri     #(or (get idx %) (rdf-standard/node-iri export/*base-iri* %))
        seen    (if (str/blank? doc) #{} (relation-triples to doc))
        rels    (relations to record)
        present (fn [{:keys [subject predicate target]}]
                  (some #(contains? seen [(iri subject) % (iri target)]) (rdf-standard/predicate-iris to predicate)))
        ;; a view that expresses a predicate has no loss of it to declare: one
        ;; that says so excuses a fault of its own (ADR 0176)
        lost?   (fn [r] (and (empty? (rdf-standard/predicate-iris to (:predicate r))) (reported? losses (:id record) r)))
        klass   (group-by #(cond (present %) :present
                                 (lost? %)   :reported
                                 :else       :unaccounted)
                          rels)]
    {:checked     (count rels)
     :present     (count (:present klass))
     :reported    (count (:reported klass))
     :unaccounted (vec (:unaccounted klass))}))

(def ^:private string-predicates
  "The predicates whose string the RDF view writes on an appellation the
   entity is identified by (`P1` → `E41` → `P190`, ADR 0022), not on the entity."
  #{:lrmoo/R33_has_string :crm/P190_has_symbolic_content})

(def ^:private xsd-string "http://www.w3.org/2001/XMLSchema#string")

(defn- term
  "An object term of an output triple as a comparable key: an IRI, or a
   literal by its whitespace-insensitive form, its language tag (in lower
   case) and its datatype (`xsd:string` read as none, as RDF 1.1 does): a
   literal whose language or datatype changed is another value."
  [o]
  (if (:iri o)
    [:iri (:iri o)]
    [:lit (norm (:lit o)) (some-> (:lang o) str/lower-case) (let [d (:datatype o)] (when-not (= xsd-string d) d))]))

(defn- string-languages
  "String → the language tag (in lower case) `record` gives that title or
   subject heading: a `:canon/title`, `:canon/uniform-title` or
   `:canon/subject` fragment carrying a well-formed `:canon/lang`; a string
   given two languages has none. The language an entity's appellation of
   that string is written in (ADR 0077)."
  [record]
  (let [hits (for [p     [:canon/title :canon/uniform-title :canon/subject]
                   {:keys [value coord]} (qualified/values record p :canon/lang)
                   :let  [l (rdf-standard/language-tag coord)]
                   :when l]
               [value (str/lower-case l)])]
    (into {} (for [[v ls] (group-by first hits)
                   :let  [ls (distinct (map second ls))]
                   :when (= 1 (count ls))]
               [v (first ls)]))))

(defn- iri-of
  "Entity id → the IRI an RDF view writes for it: its authority `:iri`, else
   the minted one."
  [record]
  (let [idx (into {} (keep (fn [e] (when-let [i (:iri e)] [(:id e) i]))) (:entities record))]
    #(or (get idx %) (rdf-standard/node-iri export/*base-iri* %))))

(defn- forms
  "The ways the RDF view may write assertion `a`, built from the assertion
   and the audit's own terms (`rdf-standard`), not from the exporter: a seq of alternatives, each the triples `[s p term]`
   that together say it. A reference is `s —p→ o`, `p` any IRI the predicate
   may be written as (`rdf-standard/predicate-iris`); an entity's string hangs on its
   appellation, in the language `langs` gives that string, but a text's (an
   E33 of `texts`), which is its own; any other value is
   `s —p→ \"v\"`, with no language and no datatype. Empty for an assertion
   the view does not express."
  [to iri langs texts {:keys [subject predicate value]}]
  (when (rdf-standard/viewable? predicate)
    (let [s (iri subject)]
      (cond
        (model/reference-value? value)
        (for [p (rdf-standard/predicate-iris to predicate)] [[s p [:iri (iri (:value/target value))]]])

        (and (string? value) (string-predicates predicate) (not (contains? texts subject)))
        (let [n (rdf-standard/appellation-iri export/*base-iri* s value)]
          [[[s rdf-standard/identified-by [:iri n]]
            [n rdf-standard/rdf-type [:iri rdf-standard/appellation-class]]
            [n rdf-standard/symbolic-content [:lit (norm value) (get langs value) nil]]]])

        (or (string? value) (number? value) (boolean? value))
        (for [p (rdf-standard/predicate-iris to predicate)] [[s p [:lit (norm value) nil nil]]])))))

(defn- identifier-forms
  "The triples that write the record's identifiers among `as` on its one
   Manifestation: F3 —P1→ E42 —P190→ \"v\" (ADR 0093)."
  [record iri as]
  (when-let [m (rdf-standard/manifestation record)]
    (let [mi (iri (:id m)) own? (identifiers/of-resource? record)]
      (for [a as
            :when (and (= :canon/identifier (:predicate a)) (= (:id record) (:subject a))
                       (string? (:value a)) (not (str/blank? (:value a))) (not (wording/no-number? (:value a))) (own? (:value a)))
            :let [n (rdf-standard/identifier-iri export/*base-iri* mi (:value a))]
            t [[mi rdf-standard/identified-by [:iri n]]
               [n rdf-standard/rdf-type [:iri rdf-standard/identifier-class]]
               [n rdf-standard/symbolic-content [:lit (norm (:value a)) nil nil]]]]
        t))))

(defn- entity-identifier-forms
  "The triples that write the identifiers a source states for an entity
   (`:identifiers`, an INTERMARC-NG entity record's ARK) on its node: node
   —P1→ E42 —P190→ \"id\" (ADR 0158)."
  [record iri]
  (for [e (:entities record) :when (rdf-standard/term-iri (:kind e))
        v (distinct (:identifiers e))
        :let [ni (iri (:id e)) n (rdf-standard/identifier-iri export/*base-iri* ni v)]
        t [[ni rdf-standard/identified-by [:iri n]]
           [n rdf-standard/rdf-type [:iri rdf-standard/identifier-class]]
           [n rdf-standard/symbolic-content [:lit (norm v) nil nil]]]]
    t))

(defn- subject-id-forms
  "The triples that write the ids of the record's linked subjects among `as`
   that are no IRI on the subject's node: node —P1→ E42 —P190→ \"id\"
   (ADR 0108)."
  [record iri as]
  (let [nodes (subjects/linked-nodes record)]
    (for [[n id] (concat (for [a as
                               :let [n  (and (= :canon/subject-id (:predicate a)) (nodes (:subject a)))
                                     id (when n (subjects/written-id {:id (:value a)}))]
                               :when id]
                           [n id])
                         ;; an element's number, on the element's node (ADR 0230)
                         (let [stated (into #{} (keep #(when (= :canon/subject-element-id (:predicate %))
                                                         [(:subject %) (get-in % [:value :value/fields :order]) (get-in % [:value :value/fields :id])]))
                                            as)]
                           (for [{:keys [fragment order node id]} (subjects/element-identifiers record) :when (stated [fragment order id])]
                             [node id])))
          :let [ni (iri n) e (rdf-standard/identifier-iri export/*base-iri* ni id)]
          t [[ni rdf-standard/identified-by [:iri e]]
             [e rdf-standard/rdf-type [:iri rdf-standard/identifier-class]]
             [e rdf-standard/symbolic-content [:lit (norm id) nil nil]]]]
      t)))

(defn- agent-id-forms
  "The triples that write the authority records and ids of the record's
   agents among `as` on the node of each actor the view states for them:
   actor —P1→ E42 —P190→ \"id\" (ADR 0111)."
  [record iri as]
  (let [actors (agent-ids/actor-nodes record)]
    (for [a as
          :when (and (#{:canon/agent-authority :canon/agent-id} (:predicate a)) (string? (:value a)))
          n (actors (:subject a))
          :let [ni (iri n) e (rdf-standard/identifier-iri export/*base-iri* ni (:value a))]
          t [[ni rdf-standard/identified-by [:iri e]]
             [e rdf-standard/rdf-type [:iri rdf-standard/identifier-class]]
             [e rdf-standard/symbolic-content [:lit (norm (:value a)) nil nil]]]]
      t)))

(defn- note-forms
  "The triples that write the record's notes among `as` on its one
   Manifestation: F3 —P3_has_note→ \"text\" (ADR 0095)."
  [record iri as]
  (when-let [m (rdf-standard/manifestation record)]
    (let [note? (rdf-standard/note? record as)]
      (for [a as :when (note? a)]
        [(iri (:id m)) rdf-standard/has-note [:lit (norm (:value a)) nil nil]]))))

(defn- expected-triples
  "Every triple the RDF view of `record`'s assertions `as` may write (the set
   `forms` allows, its identifiers, `identifier-forms`, those its source
   states for an entity, `entity-identifier-forms`, and its notes,
   `note-forms`), and each entity typed by one of its classes."
  [to record as]
  (let [iri   (iri-of record)
        langs (string-languages record)
        texts (export/text-nodes record)]
    (-> (set (for [e (:entities record) c (rdf-standard/class-iris to (:kind e))] [(iri (:id e)) rdf-standard/rdf-type [:iri c]]))
        (into (comp (mapcat #(forms to iri langs texts %)) cat) as)
        ;; an Expression with a language is a text (ADR 0198)
        (into (keep #(when (= :crm/P72_has_language (:predicate %)) [(iri (:subject %)) rdf-standard/rdf-type [:iri export/text-class]])) as)
        (into (identifier-forms record iri as))
        (into (entity-identifier-forms record iri))
        (into (subject-id-forms record iri as))
        (into (agent-id-forms record iri as))
        (into (note-forms record iri as)))))

(defn- in-scope
  "The assertions of `record` an RDF `doc`'s graph `g` may state: for a dataset
   each graph its status's (ADR 0029); otherwise those the audited export
   writes (`audit-record`'s policy: proposals included, out of force only for
   a history target)."
  [to record g]
  (let [as (:assertions record)]
    (cond
      (= g rdf-standard/facts-graph)     (filter model/in-force? as)
      (= g rdf-standard/proposals-graph) (filter model/pending? as)
      (= g rdf-standard/history-graph)   (filter model/out-of-force? as)
      (convert/keeps-history? to)   as
      :else                         (filter *stated?* as))))

(defn- invention-audit
  "The triples of an RDF `doc` of target `to` that no assertion of `record`
   explains (`expected-triples`): a fact the export invented, or one it wrote
   in a graph its status does not belong to. A dataset's default graph may
   only type its named graphs. Its provenance graph, the PROV-O record the
   `:prov` target is audited for, is not read here."
  [to record doc]
  (if (str/blank? doc)
    []
    (let [quads   ((relation-parsers to) doc)
          by-g    (group-by #(:iri (nth % 3 nil)) quads)
          dataset? (contains? dataset-targets to)]
      (vec (for [[g qs] by-g
                 :when (not (and dataset? (= g rdf-standard/provenance-graph)))
                 :let  [ok (if (and dataset? (nil? g))
                             ;; the default graph only says what each named graph is
                             (set (for [[n c] rdf-standard/graph-classes] [n rdf-standard/rdf-type [:iri c]]))
                             (expected-triples to record (in-scope to record g)))]
                 [s p o] qs
                 :let  [t [(:iri s) (:iri p) (term o)]]
                 :when (not (contains? ok t))]
             (cond-> {:subject (:iri s) :predicate (:iri p) :object (or (:iri o) (:lit o))}
               g (assoc :graph g)))))))

(defn- required-triples
  "The triples the RDF view of `record`'s assertions `as` must hold: for each
   assertion it expresses, every one `forms` gives (the additive CRM view
   writes a relation under both its terms), with its notes and the identifiers
   of its entities; and for each entity `described`, by its IRI, every class
   of its kind. An identity claim between agents is left to `relation-audit`:
   its rule may write it as one term or another, or as none (ADR 0061)."
  [to record as described]
  (let [iri   (iri-of record)
        langs (string-languages record)
        texts (export/text-nodes record)
        here  (filter #(described (iri (:id %))) (:entities record))]
    (-> (set (for [e here c (rdf-standard/class-iris to (:kind e))] [(iri (:id e)) rdf-standard/rdf-type [:iri c]]))
        (into (comp (remove #(identity/relation? (:predicate %))) (mapcat #(forms to iri langs texts %)) cat) as)
        (into (keep #(when (= :crm/P72_has_language (:predicate %)) [(iri (:subject %)) rdf-standard/rdf-type [:iri export/text-class]])) as)
        (into (identifier-forms record iri as))
        (into (entity-identifier-forms (assoc record :entities here) iri))
        (into (subject-id-forms record iri as))
        (into (agent-id-forms record iri as))
        (into (note-forms record iri as)))))

(defn- omission-audit
  "The triples an RDF `doc` of target `to` must hold and does not
   (`required-triples`), each in the graph its assertion's status puts it in:
   the other half of `invention-audit`. What the view expresses it must
   write, whatever loss says it did not (ADR 0176). The `relations`
   `relation-audit` already found missing are not said twice."
  [to record doc relations]
  (let [iri      (iri-of record)
        said     (into #{} (for [{:keys [subject predicate target]} relations p (rdf-standard/predicate-iris to predicate)]
                             [(iri subject) p [:iri (iri target)]]))
        by-g     (group-by #(:iri (nth % 3 nil)) (if (str/blank? doc) [] ((relation-parsers to) doc)))
        dataset? (contains? dataset-targets to)
        missing  (fn [g required]
                   (let [has (into #{} (map (fn [[s p o]] [(:iri s) (:iri p) (term o)])) (by-g g))]
                     (for [[s p o :as t] (required (into #{} (mapcat (fn [[s _ [k v]]] (cond-> [s] (= :iri k) (conj v)))) has))
                           :when (not (or (contains? has t) (contains? said t)))]
                       (cond-> {:subject s :predicate p :target (second o)} g (assoc :graph g)))))]
    (vec (distinct
          (if dataset?
            (concat
             (missing nil (fn [_] (for [[n c] rdf-standard/graph-classes :when (by-g n)] [n rdf-standard/rdf-type [:iri c]])))
             (for [g [rdf-standard/facts-graph rdf-standard/proposals-graph rdf-standard/history-graph]
                   :let [as (in-scope to record g)]
                   m (missing g #(required-triples to record as %))]
               m))
            (missing nil #(required-triples to record (in-scope to record nil) %)))))))

(defn- literals-by-subject
  "For an RDF `doc` of target `to`: subject IRI → the normalised literals it
   carries, directly or through an appellation it is identified by (`P1` →
   `P190`, ADR 0022), so a value is found on its own node, not anywhere."
  [to doc]
  (let [ts      ((relation-parsers to) doc)
        p1      (str rdf-standard/crm-base "P1_is_identified_by")
        direct  (reduce (fn [m [s _ o]] (if (and (:iri s) (:lit o)) (update m (:iri s) (fnil conj #{}) (norm (:lit o))) m))
                        {} ts)
        appells (reduce (fn [m [s p o]] (if (and (= p1 (:iri p)) (:iri o)) (update m (:iri s) (fnil conj #{}) (:iri o)) m))
                        {} ts)]
    (into {} (for [s (into (set (keys direct)) (keys appells))]
               [s (into (get direct s #{}) (mapcat direct (get appells s)))]))))

(defn- languages-by-subject
  "For an RDF `doc` of target `to`: subject IRI → the language tags of the
   literals it carries, directly or through an appellation it is identified
   by, lower-cased: a subject's heading written `\"Climate change\"@en`
   says its language."
  [to doc]
  (let [ts      ((relation-parsers to) doc)
        p1      (str rdf-standard/crm-base "P1_is_identified_by")
        direct  (reduce (fn [m [s _ o]] (if (and (:iri s) (:lang o)) (update m (:iri s) (fnil conj #{}) (str/lower-case (:lang o))) m))
                        {} ts)
        appells (reduce (fn [m [s p o]] (if (and (= p1 (:iri p)) (:iri o)) (update m (:iri s) (fnil conj #{}) (:iri o)) m))
                        {} ts)]
    (into {} (for [s (into (set (keys direct)) (keys appells))]
               [s (into (get direct s #{}) (mapcat direct (get appells s)))]))))

(def ^:private attribution-predicates
  "The predicates of an attribution's value and label, on its fragment."
  #{:canon/note :iiif/required-statement :canon/note-label :iiif/required-statement-label})

(defn- attribution-pairs
  "For a IIIF `doc`: the `[label value]` pairs its `requiredStatement`s write,
   normalised, every label string with every value string of one statement."
  [doc]
  (with-open [r (java.io.PushbackReader. (java.io.StringReader. doc) 64)]
    (loop [acc #{}]
      (let [m (json/read r :eof-error? false :eof-value ::eof)]
        (if (= ::eof m)
          acc
          (let [rs  (when (map? m) (get m "requiredStatement"))
                lvs (fn [x] (when (map? x) (mapcat #(if (sequential? %) % [%]) (vals x))))]
            (recur (into acc (for [l (lvs (get rs "label")) v (lvs (get rs "value"))
                                   :when (and (string? l) (string? v))]
                               [(norm l) (norm v)])))))))))

(defn- attributions
  "`{fragment [label value]}` for each attribution note of `record` with a
   label: its fragment carries `:canon/note-kind :attribution`."
  [record]
  (let [on (fn [s p] (some #(when (and (= s (:subject %)) (= p (:predicate %)) (string? (:value %))) (:value %))
                           (:assertions record)))]
    (into {} (for [a (:assertions record)
                   :when (and (= :canon/note-kind (:predicate a)) (= :attribution (:value a)))
                   :let [s (:subject a)
                         l (or (on s :canon/note-label) (on s :iiif/required-statement-label))
                         v (or (on s :canon/note) (on s :iiif/required-statement))]
                   :when (and l v)]
               [s [(norm l) (norm v)]]))))

;; --- re-import: DC, MODS, MARC21, IIIF ------------------------

(def ^:private reimport-opts
  "The XML targets whose output the audit re-imports with Palomar's own reader
   for that format, with the options it is read with."
  {:dc {:record-id :fidelity/reimport} :mods {} :marc21 {} :iiif {}})

(defn reimport-targets
  "The targets whose output the audit re-imports to check each value's role."
  []
  (set (keys reimport-opts)))

(defn- roles-of
  "Subject -> the `:canon/role` stated of it (an agent's fragment: creator,
   contributor, publisher…), in assertions `as`."
  [as]
  (into {} (keep (fn [{:keys [subject predicate value]}]
                   (when (and (= :canon/role predicate) (keyword? value)) [subject value])))
        as))

(defn- canonical-facts
  "The `[field role value]` canonical facts of assertions `as`: each string
   value of a `:canon/*` field (an agent's name, a title, a date, a note…),
   normalised, with the `:canon/role` its subject states (nil when none): an
   author and an illustrator are both `:canon/agent`, and only the role tells
   them apart. A relator (`:canon/relator`, ADR 0071) is the relator of one
   agent: its role is that agent's name, normalised, so that a relator
   written on another agent is not the same fact; so is an agent's
   authority or id (ADR 0110). A subject's heading
   (`:canon/subject`, ADR 0075) has its kind as its role; its scheme, id and
   source are of that heading (their role is the heading, normalised), and
   each subdivision is its text, of that heading and of its kind."
  [as]
  (let [role    (roles-of as)
        named   (into {} (keep (fn [{:keys [subject predicate value]}]
                                 (when (and (= :canon/agent predicate) (string? value)) [subject (norm value)])))
                      as)
        heading (into {} (keep (fn [{:keys [subject predicate value]}]
                                 (when (and (= :canon/subject predicate) (string? value)) [subject (norm value)])))
                      as)
        kind    (into {} (keep (fn [{:keys [subject predicate value]}]
                                 (when (= :canon/subject-kind predicate) [subject value])))
                      as)]
    (into #{}
          (keep (fn [{:keys [subject predicate value]}]
                  (cond
                    (and (= :canon/subject-subdivision predicate) (= :structured (:value/kind value)))
                    (let [{k :kind t :text} (:value/fields value)]
                      (when (string? t) [predicate [(heading subject) k] (norm t)]))

                    (and (= "canon" (namespace predicate)) (string? value))
                    [predicate
                     (case predicate
                       (:canon/relator :canon/agent-authority :canon/agent-id) (named subject)
                       :canon/subject (kind subject)
                       (:canon/subject-scheme :canon/subject-id :canon/subject-source) (heading subject)
                       (role subject))
                     (norm value)])))
          as)))

(defn- occurrences
  "`[field value]` -> how many subjects of assertions `as` state that string
   value in that `:canon/*` field: a heading and a keyword of one string are
   two occurrences of it, an agent named twice two."
  [as]
  (frequencies (into [] (comp (keep (fn [{:keys [subject predicate value]}]
                                      (when (and (keyword? predicate) (= "canon" (namespace predicate)) (string? value))
                                        [subject predicate (norm value)])))
                              (distinct)
                              (map (fn [[_ p v]] [p v])))
                     as)))

(defn- fact-reported?
  "True when a loss in `losses`, about one of `subjects`, names canonical
   `fact`'s field, or a coord of it (a subject's kind lost names its
   heading), and its very value; with `aspects`, a loss of one of them only
   (a role lost is a loss of a `:qualifier`)."
  ([losses subjects fact] (fact-reported? losses subjects fact nil))
  ([losses subjects [field _ value] aspects]
   (some #(and (contains? subjects (:subject %))
               (or (nil? aspects) (contains? aspects (dx/loss-aspect %)))
               (let [sf (dx/loss-source-field %)]
                 (or (= field sf) (contains? (get cov/coord-bases sf) field)))
               (let [v (get-in % [:detail :loss/value])] (and (string? v) (= value (norm v)))))
         losses)))

(defn- coord-reported?
  "True when canonical `fact` is a coord in a role (a provider's label
   language, `[:canon/lang :provider \"en\"]`) and a loss in `losses`, about
   one of `subjects`, names a value of a field it qualifies that the record
   states in that same role (`mine`): the field's value is not written, and
   takes its coord with it."
  [losses subjects mine [field role _]]
  (when-let [bases (and role (get cov/coord-bases field))]
    (some #(and (contains? subjects (:subject %))
                (contains? bases (dx/loss-source-field %))
                (let [v (get-in % [:detail :loss/value])]
                  (and (string? v) (contains? mine [(dx/loss-source-field %) role (norm v)]))))
          losses)))

(defn- field-reported?
  "True when a value-less loss in `losses`, about one of `subjects`, names
   `field`: what the format does not carry of that field, declared for the
   field as a whole (a field not written, its kinds collapsed)."
  [losses subjects field]
  (some #(and (contains? subjects (:subject %))
              (= field (dx/loss-source-field %))
              (not (string? (get-in % [:detail :loss/value]))))
        losses))

(defn- role-reported?
  "True when a value-less loss in `losses`, about one of `subjects`, says
   that `field`'s roles are not carried (aspect `:qualifier`): the format
   writes none, so a fact read back with no role lost its role, declared. A
   loss naming a value accounts for that value alone (`fact-reported?`), and
   a loss of another aspect (an occurrence collapsed) for no role (ADR 0085)."
  [losses subjects field]
  (some #(and (contains? subjects (:subject %))
              (= field (dx/loss-source-field %))
              (= :qualifier (dx/loss-aspect %))
              (not (string? (get-in % [:detail :loss/value]))))
        losses))

(def ^:private identity-natives
  "Native fields a record target writes the record's own control number in:
   the identity of the record, not a fact about the resource."
  #{:marc21/f001 :marc21/f003 :marc21/f005})

(defn- written-leader?
  "True when `v` is the MARC 21 leader the export writes for `record`: its
   status, type of record and bibliographic level (05 to 07) those the
   source's own leader gives (`marc21-export/record-type`, ADR 0081); its
   other positions are the export's stated conventions."
  [record predicate v]
  (and (= :marc21/leader predicate) (= 24 (count v))
       (= (subs v 5 8) (apply str (marc21-export/record-type record)))))

(def ^:private condition-natives
  "A native's value a mapping is restricted to (`:mapping/where {:materials
   #{v}}`, a MARC21 540 `$3` \"digital reproduction\") -> the coord that
   mapping states for it (`:canon/rights-scope`): the value is no fact of its
   own, it says which mapping reads its field."
  (into {} (for [m     (mapcat :mapping (vals spokes/plugins))
                 :let  [mat (get-in m [:mapping/where :materials]) as (get-in m [:mapping/qualifier :as])
                        from (:mapping/from m)]
                 :when (and (set? mat) as (keyword? from))
                 v     mat]
             [[(keyword (namespace from) (str (first (str/split (name from) #"_")) "_3")) (norm v)] as])))

(defn- unplaced-facts
  "What the re-import's reader could not place on the canonical floor:
   `[field nil value]` for each ingest loss (`:unread` when the reader names
   the element it dropped, not its value), and for each
   native string value of its records (`:marc21/f300_a`, `:dc/subject`…) that
   no mapping lifts to a canonical fact of the re-import with that value
   (`export-coverage/native-targets`), unless `record` states that very native
   value itself (a native round-trip) or it is the record's control number
   (`identity-natives`). An honest export writes its canonical facts; a value
   written outside them was moved or invented."
  [back record]
  (let [as      (mapcat :assertions (:records back))
        placed  (into #{} (keep #(when (and (= "canon" (namespace (:predicate %))) (string? (:value %)))
                                   [(:predicate %) (norm (:value %))]))
                      as)
        ;; a part of a subject heading is placed as a part of it, or as a
        ;; subdivision (ADR 0075)
        parts   (into #{} (mapcat (fn [[p v]] (when (= :canon/subject p) (cons v (subjects/heading-parts v))))) placed)
        ;; a relator code (`$4`) is read onto the floor by the relator
        ;; step, not by a mapping (ADR 0071)
        lifted? (fn [p v] (or (some #(contains? placed [% v]) (get cov/native-targets p))
                              (and (contains? cov/combined-natives p) (contains? (get cov/native-targets p) :canon/subject)
                                   (some #(str/includes? % v) parts))
                              ;; a part of a joined name (a body's `$a` and
                              ;; `$b`) is placed as a part of it (ADR 0116)
                              (and (contains? cov/combined-natives p) (contains? (get cov/native-targets p) :canon/agent)
                                   (let [w (str/replace v #"(?<![\s.,;:])[\s.,;:]+$" "")]
                                     (and (seq w) (some (fn [[q x]] (and (= :canon/agent q) (str/includes? x w))) placed))))
                              (and (= "marc21" (namespace p)) (re-matches #"f\d{3}_4" (name p))
                                   (contains? placed [:canon/relator v]))
                              ;; a value naming which mapping reads its field,
                              ;; placed when the coord that mapping states is
                              (when-let [c (condition-natives [p v])]
                                (some #(= c (:predicate %)) as))))
        own     (into #{} (keep #(when (string? (:value %)) [(:predicate %) (norm (:value %))])) (:assertions record))
        native  (for [{:keys [predicate value]} as
                      :let [v (when (string? value) (norm value))]
                      :when (and v (not (str/blank? v))
                                 ;; the target format's own fields (not the
                                 ;; WEMI view the re-import derives from them)
                                 (contains? #{"dc" "mods" "marc21" "iiif"} (namespace predicate))
                                 (not (identity-natives predicate))
                                 (not (written-leader? record predicate v))
                                 (not (lifted? predicate v))
                                 ;; judged against the source by `wording/dc-type-errors`
                                 (not (and (= :dc/type predicate) (wording/content-name? value)))
                                 (not (contains? own [predicate v])))]
                  [predicate nil v])
        ;; a reader that drops a whole element names it without its value; one
        ;; that carried it less precisely (a IIIF Choice's images, ADR 0173)
        ;; dropped no element. The type of resource is judged against the source
        ;; by `wording/resource-type-errors`, not by its reading back
        dropped (keep (fn [l] (let [v (get-in l [:detail :loss/value])]
                                (cond (= :mods/typeOfResource (dx/loss-source-field l)) nil
                                      (and (= :dc/type (dx/loss-source-field l)) (wording/content-name? v)) nil
                                      (string? v) [(dx/loss-source-field l) nil (norm v)]
                                      (not= :under-specified (dx/loss-category l)) [(dx/loss-source-field l) nil :unread])))
                      (:ingest back))]
    (into #{} (concat native dropped))))

(defn- bare
  "A name as an output writes it: without the ISBD punctuation that ends a
   transcribed heading (`Breton, André,`), compared whitespace-insensitively."
  [s]
  (norm (str/replace (str/replace (str s) #"[\[\]]" "") #"(?<![\s:;,/=])[\s:;,/=]+$" "")))

(def ^:private unstated-role
  "Target -> the role its re-import reads an agent whose role the record does
   not state back with: Dublin Core writes such a name as `dc:contributor`
   (ADR 0082); a target missing here writes it with no role."
  {:dc :contributor})

(declare actor-name)

(def ^:private role-rank
  "The agent roles ranked by how much they say: a creator made the content,
   a contributor took part. Other roles (a publisher) are not ranked."
  {:creator 2 :contributor 1})

(defn- stronger-role?
  "True when agent role `r`, as an output writes it, says more than every
   role of `rs` the record gives that agent: a contributor written as a
   creator. A loss of the role's precision accounts for a weaker role, never
   for a stronger one (ADR 0142)."
  [r rs]
  (boolean (when-let [k (role-rank r)]
             (every? #(< (get role-rank % 0) k) rs))))

(defn- mention-kinds
  "`{name #{kind}}`: the kinds (`:person`, `:group`, `:family`) the mentions
   of `record` state, by full name (`mentions/full-name`, as `actor-name`
   compares it)."
  [record]
  (reduce (fn [m x] (if-let [k (:kind x)] (update m (actor-name (mentions/full-name record x)) (fnil conj #{}) k) m))
          {} (mentions/mentions record)))

(def ^:private kind-targets
  "The re-imported targets that write an agent's kind: a MARC21 heading's
   field, a MODS `name/@type`."
  #{:marc21 :mods})

(defn- kind-errors
  "The agents a re-import `back` of an output reads as of a kind `record`
   does not state them as (ADR 0117): a corporate body written as a
   personal name, a person as a body, a family as a person, a name of no
   stated kind written as one's; and, for a target that writes kinds
   (`kind-targets`: MARC21, MODS), an agent of a kind the record states
   that the re-import reads with none (ADR 0118). Each is `{:predicate
   :canon/agent :value name :kind k :expected [kinds]}`, `k` nil for a
   kind not written. A name the record does not name is not compared
   here."
  [to record back]
  (let [want  (mention-kinds record)
        names (into #{} (map #(actor-name (mentions/full-name record %))) (mentions/mentions record))]
    (distinct
     (for [r (:records back)
           x (mentions/mentions r)
           :let [k (:kind x) v (mentions/full-name r x) n (actor-name v) ks (get want n #{})]
           :when (and (contains? names n)
                      (if k
                        (not (contains? ks k))
                        (and (contains? kind-targets to) (seq ks))))]
       {:predicate :canon/agent :value v :kind k :expected (vec (sort ks))}))))

(def ^:private written-role-targets
  "The re-imported targets that write a creator by its field in the role
   its coded functions give it (`agents/written-role`, ADR 0119, 0153)."
  #{:dc :mods})

(defn- reimport-audit
  "Read `output` of XML target `to` back, and compare its canonical facts with
   those of `record` (decision 6), as `[field role value]`: a string match
   cannot tell an author from a subject, a field of the format can, and the
   role (`:canon/role`) tells an author from an illustrator. Checked are the
   canonical facts of the record whose value the output writes (`seen`; a
   value it does not write is the string audit's). Each is `:present` when
   the re-import states it in the same field and role, `:reported` when a loss
   names that field and that value, or when it is read back with no role and
   a loss says the format drops that field's roles, or when it is not read
   back in its field at all, the record states the same value in another
   field that is (an identifier that is also a relation), and a loss says
   its field is not written; else `:unaccounted`: the value is written, under
   the wrong field or role. A role the record does not state is no role: it
   is present only as the target writes no role (`unstated-role`), never
   under a guessed one (ADR 0082). A creator by its field whose coded
   functions make it no author, read back a creator from a target that
   writes it a contributor (`written-role-targets`), is `:unaccounted`: the
   output asserts a creation the record does not (ADR 0163). A fact of the re-import is
   `:invented` when the record states no fact of that field and role with that
   value (a fact read back with no role is explained by the same field and
   value under any role), and so is every value the re-import's reader had to
   drop: the record never asked for it there, and every agent the re-import
   reads as of a kind the record does not state (`kind-errors`). Returns
   `{:roles {…} :invented […]}`, or `{:roles {:unchecked reason}}` when the output cannot be read
   back."
  [to record output seen losses]
  (let [back (when-not (or (str/blank? output)
                           ;; a Dublin Core document of no element states nothing,
                           ;; and the reader takes it for no Dublin Core (ADR 0213)
                           (and (= :dc to) (not (str/includes? output "<dc:"))))
               (try (convert/to-wemi to (reimport-opts to) output)
                    (catch clojure.lang.ExceptionInfo e {:unchecked (ex-message e)})))]
    (if (:unchecked back)
      {:roles back :invented []}
      (let [got      (canonical-facts (mapcat :assertions (:records back)))
            mine     (canonical-facts (filter *stated?* (:assertions record)))
            by-fv    (group-by (fn [[f _ v]] [f v]) mine)
            subjects (into #{(:id record)} (map :subject) (:assertions record))
            ;; a value the output writes, as the string audit finds it: a
            ;; name also written without its ending punctuation (a subject's)
            checked  (sort-by str (filter (fn [[_ _ v]] (or (contains? seen v) (contains? seen (bare v)))) mine))
            any-role (into #{} (map (fn [[f _ v]] [f v])) got)
            mine-fv  (into #{} (map (fn [[f _ v]] [f v])) mine)
            ;; the value is in the output because the record also states it
            ;; in another field, which the re-import reads back there: this
            ;; fact was not written at all, which a loss on its field reports.
            ;; The other field may be one the export writes in a form a
            ;; reading does not place (a form as `dc:type`), as it says (ADR 0143)
            elsewhere? (fn [f v] (or (some (fn [[g w]] (and (= w v) (not= g f) (contains? mine-fv [g w]))) any-role)
                                     (some #(and (= :under-specified (dx/loss-category %))
                                                 (contains? subjects (:subject %))
                                                 (let [g (dx/loss-source-field %) w (get-in % [:detail :loss/value])]
                                                   (and (string? w) (= v (norm w)) (not= g f) (contains? mine-fv [g v]))))
                                           losses)))
            other-role? (fn [f v] (some (fn [[g r w :as x]] (and (= g f) (= w v) (some? r) (not (contains? mine x)))) got))
            ;; read back in its field in no role the record gives that value
            ;; elsewhere: what a loss of its role leaves written. The value
            ;; read back only as another of its occurrences (a contributor's
            ;; name, dropped, still the publisher's) is not written (ADR 0142),
            ;; unless the output writes as many occurrences of it in its field
            ;; as the record states (a heading and a keyword of one string, ADR 0144), or the
            ;; one element that Dublin Core has for both, but for an agent (ADR 0313)
            n-mine     (occurrences (filter *stated?* (:assertions record)))
            n-got      (occurrences (mapcat :assertions (:records back)))
            role-free? (fn [f v] (or (some (fn [[g q w :as x]] (and (= g f) (= w v) (or (nil? q) (= q (unstated-role to)) (not (contains? mine x))))) got)
                                     (>= (get n-got [f v] 0) (get n-mine [f v] 0) 2)
                                     (and (= :dc to) (not= :canon/agent f) (<= 2 (get n-mine [f v] 0)) (pos? (get n-got [f v] 0)))))
            ;; an agent occurrence is written, where the re-import merges
            ;; two occurrences of one name (two 720s of one string), when the
            ;; relators it alone attests among that name's occurrences are
            ;; read back on that name: what a dropped one would not leave
            occ-back   (mapcat agents/occurrences (:records back))
            own-relators-back? (fn [f r v]
                                 (when (= :canon/agent f)
                                   (let [same   (filter #(= v (norm (:name %))) (agents/occurrences record))
                                         others (into #{} (mapcat :relators) (remove #(= r (:role %)) same))
                                         own    (remove others (mapcat :relators (filter #(= r (:role %)) same)))
                                         back   (into #{} (mapcat :relators) (filter #(= v (norm (:name %))) occ-back))]
                                     (and (seq own) (every? back own)))))
            ;; written in a role that says more than the record's
            stronger?   (fn [f r v] (some (fn [[g q w :as x]] (and (= g f) (= w v) (not (contains? mine x)) (stronger-role? q [r]))) got))
            ;; the names a creator by its field only, whose coded functions
            ;; make it no author: a target that names a creator writes it a
            ;; contributor (ADR 0119, 0153), and one read back a creator
            ;; asserts a creation the record does not (ADR 0163)
            no-author  (when (contains? written-role-targets to)
                         (into #{} (keep (fn [[n os]] (when (every? #(= :contributor (agents/written-role %)) os) n)))
                               (group-by #(norm (:name %)) (filter #(= :creator (:role %)) (agents/occurrences record)))))
            klass    (group-by (fn [[f r v :as fact]]
                                 (cond (and (= :canon/agent f) (= :creator r) (contains? no-author v)
                                            (contains? got fact))                                     :unaccounted
                                       (contains? got fact)                                           :present
                                       ;; a role the source never stated is no role: written
                                       ;; as the target writes no role, never as a guessed one
                                       (and (nil? r) (contains? got [f (unstated-role to) v]))        :present
                                       ;; written in its field in a role the record does not
                                       ;; give that value: a loss of the value says it is not
                                       ;; written, so only one of its role accounts for it (ADR 0087)
                                       (other-role? f v)
                                       (if (and (not (stronger? f r v))
                                                (or (fact-reported? losses subjects fact #{:qualifier})
                                                    (coord-reported? losses subjects mine fact)
                                                    (and (contains? got [f nil v]) (role-reported? losses subjects f))))
                                         :reported :unaccounted)
                                       ;; a loss of the value; one of only its qualifier
                                       ;; (its role, the event of a date) says the value is
                                       ;; written, so accounts for it only when it is read
                                       ;; back in its field, or for a coord's own value (a
                                       ;; subdivision a format does not split, ADR 0135)
                                       (fact-reported? losses subjects fact value-aspects)           :reported
                                       (and (or (role-free? f v) (own-relators-back? f r v) (contains? cov/coord-bases f))
                                            (fact-reported? losses subjects fact written-aspects))   :reported
                                       (coord-reported? losses subjects mine fact)                    :reported
                                       (and (contains? got [f nil v]) (role-reported? losses subjects f)) :reported
                                       (and (not (contains? any-role [f v])) (elsewhere? f v)
                                            (field-reported? losses subjects f))                      :reported
                                       :else                                                          :unaccounted))
                               checked)
            ;; a loss of one value's role accounts for one fact of it: two
            ;; facts of one name (a creator, a contributor) that only such
            ;; losses account for need as many (ADR 0089)
            klass    (let [others   (disj dx/loss-aspects :qualifier)
                           qual-only? (fn [fact] (and (fact-reported? losses subjects fact #{:qualifier})
                                                      (not (fact-reported? losses subjects fact others))
                                                      (not (coord-reported? losses subjects mine fact))))
                           n-losses (fn [[f _ v]] (count (filter #(and (contains? subjects (:subject %))
                                                                       (= :qualifier (dx/loss-aspect %))
                                                                       (let [sf (dx/loss-source-field %)]
                                                                         (or (= f sf) (contains? (get cov/coord-bases sf) f)))
                                                                       (let [w (get-in % [:detail :loss/value])] (and (string? w) (= v (norm w)))))
                                                                 losses)))
                           excess   (into #{} (mapcat (fn [[_ facts]] (drop (n-losses (first facts)) (sort-by str facts))))
                                          (group-by (fn [[f _ v]] [f v]) (filter qual-only? (:reported klass))))]
                       (if (seq excess)
                         (-> klass
                             (update :reported #(vec (remove excess %)))
                             (update :unaccounted (fnil into []) (sort-by str excess)))
                         klass))
            ;; a value the export says it wrote in a form a reading does not
            ;; place (a form as `dc:type`), or places in a field that says less
            ;; (a trade code as a note)
            under?     (fn [[_ _ v]] (and (string? v)
                                          (some #(and (= :under-specified (dx/loss-category %))
                                                      (contains? subjects (:subject %))
                                                      (let [w (get-in % [:detail :loss/value])]
                                                        (and (string? w) (= v (norm w))
                                                             (contains? mine-fv [(dx/loss-source-field %) v]))))
                                                losses)))
            explained? (fn [[f r v :as fact]]
                         (or (contains? mine fact)
                             (and (not (contains? mine-fv [f v])) (under? fact))
                             (and (nil? r) (contains? by-fv [f v]))
                             ;; the record stated no role: the target's reading of none
                             (and (= r (unstated-role to)) (contains? mine [f nil v]))
                             ;; a role the export says it does not carry, of a
                             ;; value the record states in that field: never a
                             ;; stronger role, nor a value of another field (a
                             ;; subdivision written as a heading, ADR 0142)
                             (and (contains? by-fv [f v])
                                  (not (stronger-role? r (map second (by-fv [f v]))))
                                  (fact-reported? losses subjects fact #{:qualifier}))))
            as-map   (fn [[f r v]] (cond-> {:predicate f :value v} r (assoc :role r)))]
        {:roles    {:checked     (count checked)
                    :present     (count (:present klass))
                    :reported    (count (:reported klass))
                    :unaccounted (mapv as-map (:unaccounted klass))}
         :invented (into (vec (for [fact (sort-by str (concat (remove explained? got) (remove under? (unplaced-facts back record))))]
                                (as-map fact)))
                         (kind-errors to record back))}))))

;; --- Linked Art: roles read from the structure ----------------

(defn- la-labels
  "The `_label`s of a Linked Art reference or array of references."
  [x]
  (keep #(when (map? %) (get % "_label")) (if (map? x) [x] x)))

(defn- day-key
  "The day a date value begins on (`end?` false) or ends on, as
   `\"YYYY-MM-DD\"` (a year of four digits at least, its sign kept), or nil:
   a year, a month, a day of the calendar, or an `xsd:dateTime`'s date
   (`\"1668\"`, `\"1890-06\"`, `\"-0096-12-31\"`,
   `\"1668-12-31T23:59:59Z\"`). A time-span's ends compare by day, so two
   ends exchanged within one year, or within a span the source writes
   reversed, are seen (ADR 0141)."
  [v end?]
  (when-let [[_ sign y m d] (re-matches #"\s*(-?)(\d{1,4})(?:-(\d{2})(?:-(\d{2}))?)?(?:T[0-9:.]+Z?)?\s*" (str v))]
    (let [year  (cond-> (parse-long y) (= "-" sign) -)
          month (if m (parse-long m) (if end? 12 1))]
      (when (<= 1 month 12)
        (let [last-day (.lengthOfMonth (java.time.YearMonth/of (int year) (int month)))
              dd       (if d (parse-long d) (if end? last-day 1))]
          (when (<= 1 dd last-day)
            (format "%s%04d-%02d-%02d" sign (parse-long y) month dd)))))))

(defn- instant
  "An ISO 8601 instant (`\"1807-12-31T23:59:59Z\"`) as a `java.time.Instant`,
   or nil."
  [v]
  (try (java.time.Instant/parse (str v)) (catch Exception _ nil)))

(defn- reversed-spans
  "The time-spans of a Linked Art `output`'s productions (their parts' too)
   and acquisitions that begin after they end, each as `\"begin > end\"`
   (ADR 0141)."
  [output]
  (let [docs (for [l (str/split-lines (str output)) :when (not (str/blank? l))] (json/read-str l))]
    (vec (for [d docs :when (= "HumanMadeObject" (get d "type"))
               :let [pb (get d "produced_by")]
               p (concat (when pb (cons pb (get pb "part"))) (get d "changed_ownership_through"))
               :let [{b "begin_of_the_begin" e "end_of_the_end"} (get p "timespan")
                     bi (instant b) ei (instant e)]
               :when (and bi ei (.isAfter ^java.time.Instant bi ei))]
           (str b " > " e)))))

(defn- day
  "A date value as `[year month day]`, a year read as its first day (`end?`
   false) or its last, or nil: `\"1807\"`, `\"-0560-12-31\"`."
  [v end?]
  (when-let [[_ sign y m d] (re-matches #"\s*(-?)(\d{1,4})(?:-(\d{2})-(\d{2}))?\s*" (str v))]
    [(cond-> (parse-long y) (= "-" sign) -) (if m (parse-long m) (if end? 12 1)) (if d (parse-long d) (if end? 31 1))]))

(defn- reversed-in-record?
  "True when `record` states a time-span that begins after it ends (a
   museum-digital date before the common era: `-0560-12-31` to
   `-0560-01-01`): written as the source says it."
  [record]
  (let [on (fn [p] (group-by :subject (filter #(and (= p (:predicate %)) (string? (:value %))) (:assertions record))))
        bs (on :crm/P82a_begin_of_the_begin)
        es (on :crm/P82b_end_of_the_end)]
    (boolean (some (fn [[span b-as]]
                     (some (fn [[b e]] (let [x (day (:value b) false) y (day (:value e) true)]
                                         (and x y (pos? (compare x y)))))
                           (for [b b-as e (get es span)] [b e])))
                   bs))))

(def ^:private date-roles
  "Each time-span end a museum object's audit compares by day -> whether it
   is an end (`day-key`): the production's and the acquisitions' begin and
   end (ADR 0141)."
  {:begin false :end true :acquired-begin false :acquired-end true})

(defn- linked-art-roles
  "What a Linked Art `output` (one JSON document per line) says of its museum
   object, role by role, read from the structure alone: `{role #{label …}}`,
   labels normalised. Each role is a path of the Linked Art model, not a
   rule of the exporter: the production's actors and techniques (its parts'
   too), the object's materials, types, keeper and owner, and what its visual
   content represents and is about (or the object itself, if the document
   says so there). Empty for an output with no object."
  [output]
  (let [docs  (for [l (str/split-lines (str output)) :when (not (str/blank? l))] (json/read-str l))
        hmo   (some #(when (= "HumanMadeObject" (get % "type")) %) docs)
        vis   (filter #(= "VisualItem" (get % "type")) docs)
        prods (when-let [pb (get hmo "produced_by")] (cons pb (get pb "part")))
        roles {:carried-out-by (mapcat #(la-labels (get % "carried_out_by")) prods)
               :technique      (mapcat #(la-labels (get % "technique")) prods)
               :made-of        (la-labels (get hmo "made_of"))
               :classified-as  (la-labels (get hmo "classified_as"))
               :custodian      (la-labels (get hmo "current_custodian"))
               :owner          (la-labels (get hmo "current_owner"))
               ;; read on the object too: a statement counts wherever the
               ;; document makes it
               :represents     (mapcat #(la-labels (get % "represents")) (cons hmo vis))
               :about          (mapcat #(la-labels (get % "about")) (cons hmo vis))
               ;; the object's names, and what is said of it
               :name           (keep #(when (= "Name" (get % "type")) (get % "content")) (get hmo "identified_by"))
               :statement      (keep #(get % "content") (get hmo "referred_to_by"))
               ;; the production's time-span, its two ends apart, and the
               ;; acquisitions' (ADR 0141)
               :begin          (keep #(get-in % ["timespan" "begin_of_the_begin"]) prods)
               :end            (keep #(get-in % ["timespan" "end_of_the_end"]) prods)
               :acquired-begin (keep #(get-in % ["timespan" "begin_of_the_begin"]) (get hmo "changed_ownership_through"))
               :acquired-end   (keep #(get-in % ["timespan" "end_of_the_end"]) (get hmo "changed_ownership_through"))}]
    (if hmo
      (reduce (fn [m [role end?]] (update m role #(into #{} (keep (fn [v] (day-key v end?))) %)))
              (update-vals roles #(into #{} (map norm) %))
              date-roles)
      {})))

(defn- linked-art-text-roles
  "What a Linked Art `output` says of the resource a bibliographic record
   describes: its forms and its medium (`classified_as`) and what it is about
   (`about`, or an assignment of that property, ADR 0243), labels normalised
   (ADR 0089, 0198)."
  [record output]
  (let [los (description/resource-docs record output)]
    {:classified-as (into #{} (comp (mapcat #(la-labels (get % "classified_as"))) (map norm)) los)
     :about         (into #{} (comp (mapcat (fn [d] (concat (get d "about")
                                                            (mapcat #(get % "assigned") (filter #(= "about" (get % "assigned_property")) (get d "attributed_by"))))))
                                    (keep #(get % "_label")) (map norm))
                          los)}))

(defn- record-text-roles
  "The headings of the subjects `record`'s text is linked to
   (`subjects/linked-fragments`): its forms, with the designations of its
   medium and the names of its contents, and what it is about."
  [record]
  (let [linked (subjects/linked-fragments record)
        ss     (filter #(contains? linked (:fragment %)) (subjects/occurrences record))
        hs     (fn [form?] (into #{} (comp (filter #(= form? (= :form (:relation %)))) (map (comp norm :heading))) ss))]
    {:classified-as (into (into (hs true) (map norm) (wording/content-names record)) (comp (mapcat #(statements/texts % :medium)) (map (comp norm unmarked))) (statements/of-area record :title))
     :about (into #{} (comp (filter #(= :about (:relation %))) (map (comp norm :heading))) ss)}))

(def ^:private la-role-paths
  "Each Linked Art role as a path of CIDOC-CRM properties from the object to a
   node whose `P190` is the label: the same facts, as the record states them."
  {:carried-out-by [:crm/P108i_was_produced_by :crm/P14_carried_out_by]
   :technique      [:crm/P108i_was_produced_by :crm/P32_used_general_technique]
   :made-of        [:crm/P45_consists_of]
   :classified-as  [:crm/P2_has_type]
   :custodian      [:crm/P50_has_current_keeper]
   :owner          [:crm/P52_has_current_owner]
   :represents     [:crm/P62_depicts]
   :about          [:crm/P65_shows_visual_item :crm/P129_is_about]})

(defn- record-roles
  "The labels `record` gives its museum object, role by role (`la-role-paths`),
   from its in-force and pending assertions: `{role #{label …}}`, with its
   names (`:name`), what is said of it (`:statement`) and the days its
   production and its acquisitions begin and end (`:begin`, `:end`,
   `:acquired-begin`, `:acquired-end`, `day-key`). The object is the subject a
   production or a material is stated of, or an entity of a physical
   object's class: an object stated of nothing else still has its names
   (ADR 0098)."
  [record]
  (let [as      (filter *stated?* (:assertions record))
        out     (group-by (juxt :subject :predicate) as)
        targets (fn [s p] (keep #(when (model/reference-value? (:value %)) (:value/target (:value %))) (out [s p])))
        label   (fn [s] (keep #(when (string? (:value %)) (norm (:value %))) (out [s :crm/P190_has_symbolic_content])))
        objects (into (into #{} (keep #(when (#{:crm/E22_Human-Made_Object :crm/E19_Physical_Object} (:kind %)) (:id %)))
                            (:entities record))
                      (keep #(when (#{:crm/P108i_was_produced_by :crm/P45_consists_of :crm/P62_depicts
                                      :crm/P65_shows_visual_item :crm/P50_has_current_keeper}
                                    (:predicate %))
                               (:subject %)))
                      as)
        strings (fn [s p] (keep #(when (string? (:value %)) (:value %)) (out [s p])))
        reach   (fn [path] (reduce (fn [nodes p] (mapcat #(targets % p) nodes)) objects path))
        spans   (reach [:crm/P108i_was_produced_by :crm/P4_has_time-span])
        acqs    (reach [:crm/P24i_changed_ownership_through :crm/P4_has_time-span])]
    (into {:name      (into #{} (comp (mapcat label)) objects)
           :statement (into #{} (comp (mapcat #(strings % :crm/P3_has_note)) (map norm)) objects)
           :begin     (into #{} (comp (mapcat #(strings % :crm/P82a_begin_of_the_begin)) (keep #(day-key % false))) spans)
           :end       (into #{} (comp (mapcat #(strings % :crm/P82b_end_of_the_end)) (keep #(day-key % true))) spans)
           :acquired-begin (into #{} (comp (mapcat #(strings % :crm/P82a_begin_of_the_begin)) (keep #(day-key % false))) acqs)
           :acquired-end   (into #{} (comp (mapcat #(strings % :crm/P82b_end_of_the_end)) (keep #(day-key % true))) acqs)}
          (for [[role path] la-role-paths]
            [role (into #{} (mapcat label) (reach path))]))))

(defn- label-reported?
  "True when a loss in `losses`, about one of `subjects`, names `label`: as
   its string value, or as the label, name or content of its structured value
   (a LIDO material or subject the export could not name by a URI). The loss
   names the very value; which native field it came from does not matter. A
   loss that left the value written (its qualifier, granularity or
   provenance lost: a title's language with no AAT term) accounts for no
   label, missing or in another role (ADR 0082). For `role`
   `:carried-out-by`, a loss about an actor who did not carry the production
   out (one who only took part, a publisher) is about another occurrence of
   the name: it accounts for no maker missing."
  ([losses subjects label] (label-reported? losses subjects label nil))
  ([losses subjects label role]
   (some #(and (contains? subjects (:subject %))
               (not (written-aspects (dx/loss-aspect %)))
               (not (and (= :carried-out-by role)
                         (let [r (:responsibility (get-in % [:detail :loss/value]))]
                           (and r (not= "creator" r)))))
               (let [v (get-in % [:detail :loss/value])
                     s (if (map? v) (or (:label v) (:name v) (:content v)) v)]
                 (and (string? s) (= label (norm s)))))
         losses)))

(defn- bound-reported?
  "True when a loss in `losses`, about one of `subjects`, says that the
   bound of date role `role` (`date-roles`) whose day is `day` is not
   written: a loss of a LIDO event whose earliest (a begin) or latest (an
   end) date is that day (ADR 0141, 0156)."
  [losses subjects day role]
  (when (contains? date-roles role)
    (some #(and (contains? subjects (:subject %))
                (= :lido/event (dx/loss-source-field %))
                (let [ev   (get-in % [:detail :loss/value])
                      end? (date-roles role)]
                  (and (map? ev) (= day (day-key (get ev (if end? :latest :earliest)) end?)))))
          losses)))

(defn- linked-art-audit
  "Compare the roles of a museum object's Linked Art `output` with those its
   `record` states (decision 7), or of a text's, its forms and what it is
   about (ADR 0089): a label the output writes must be written in its own
   role (`:roles`, as `reimport-audit`), and no role may hold a label the
   record never states (`:invented`). Labels the output does not write at
   all are the string audit's."
  [record output seen losses]
  (let [object?  (and (not (content/object? record)) (seq (linked-art-roles output)))
        ;; a text: its subjects in their roles (ADR 0089)
        got      (if object? (linked-art-roles output) (linked-art-text-roles record output))
        want     (if object? (record-roles record) (record-text-roles record))
        stated   (into #{} (keep #(when (string? (:value %)) (norm (:value %)))) (:assertions record))
        subjects (into #{(:id record)} (map :subject) (:assertions record))
        ;; a time-span's ends are checked when the output dates that event
        ;; at all: one it does not date is the string audit's
        prod?    (boolean (or (seq (:begin got)) (seq (:end got))))
        acq?     (boolean (or (seq (:acquired-begin got)) (seq (:acquired-end got))))
        dated?   {:begin prod? :end prod? :acquired-begin acq? :acquired-end acq?}
        checked  (for [[role vs] (sort want) v (sort vs)
                       :when (if (contains? dated? role) (dated? role) (contains? seen v))]
                   [role v])
        klass    (group-by (fn [[role v]]
                             (cond (contains? (get got role) v)                                     :present
                                   (or (label-reported? losses subjects v role)
                                       (bound-reported? losses subjects v role))                      :reported
                                   :else                                                           :unaccounted))
                           checked)
        as-map   (fn [[role v]] {:role role :value v})]
    {:roles    {:checked     (count checked)
                :present     (count (:present klass))
                :reported    (count (:reported klass))
                :unaccounted (mapv as-map (:unaccounted klass))}
     ;; a label in a role the record does not give it: invented there, even
     ;; when the record states it in another role (a maker also written as a
     ;; type), and even when a loss names it: a loss says the value is not
     ;; written, never that it is written elsewhere (ADR 0082)
     :invented (vec (concat
                     ;; a time-span that begins after it ends, which the record
                     ;; does not state so: its ends are compared by day
                     ;; above, a reversal is also said as one here
                     (when-not (reversed-in-record? record)
                       (map #(as-map [:time-span %]) (reversed-spans output)))
                     (for [[role vs] (sort got) v (sort vs)
                           :when (and (not (contains? (get want role) v))
                                     ;; Linked Art gathers every note (provenance,
                                     ;; rights, credit, inscriptions) as a statement:
                                     ;; one is invented only when the record never
                                     ;; says it, or says it as the object's name
                                      (or (not= :statement role) (not (contains? stated v))
                                          (contains? (:name want) v)))]
                       (as-map [role v]))))}))

(def ^:private creation-classes
  "The classes of the events an agent is written as the actor of: LRMoo's F27,
   F28, F30 and F32 and the activities that are a part of one, or the CRM
   classes a pure-CRM view writes for them."
  #{(rdf-standard/term-iri :lrmoo/F27_Work_Creation) (rdf-standard/term-iri :lrmoo/F28_Expression_Creation)
    (rdf-standard/term-iri :lrmoo/F30_Manifestation_Creation) (rdf-standard/term-iri :lrmoo/F32_Item_Production_Event)
    (str rdf-standard/crm-base "E7_Activity") (str rdf-standard/crm-base "E65_Creation") (str rdf-standard/crm-base "E12_Production")})

(defn- identifier-nodes
  "The nodes RDF triples `facts` type E42 Identifier: what identifies a node
   (an agent's or a subject's id, ADR 0108 and 0111), not its name."
  [facts]
  (into #{} (keep (fn [[s p [k o]]] (when (and (= rdf-standard/rdf-type p) (= :iri k) (= rdf-standard/identifier-class o)) s))) facts))

(defn- creation-actor-names
  "The names (`bare`) of the actors of the creations and publications an RDF
   output states, from its triples `facts` (`[s p term]`): `c —P14→ a`, `c`
   typed one (`creation-classes`), `a —P1→ n —P190→ \"name\"`, `n` no
   E42 Identifier (an agent's id, ADR 0111); and those of the agents it
   relates to a resource (`P141`, ADR 0199). An agent so named is written as
   an event's actor; which event is not checked."
  [facts]
  (let [p14   (str rdf-standard/crm-base "P14_carried_out_by")
        ids   (identifier-nodes facts)
        made  (into #{} (keep (fn [[s p [k o]]] (when (and (= rdf-standard/rdf-type p) (= :iri k) (creation-classes o)) s))) facts)
        p141  (str rdf-standard/crm-base "P141_assigned")
        acts  (into #{} (keep (fn [[s p [k o]]] (when (and (= :iri k) (or (= p141 p) (and (= p14 p) (made s)))) o))) facts)
        apps  (into {} (keep (fn [[s p [k o]]] (when (and (acts s) (= rdf-standard/identified-by p) (= :iri k) (not (ids o))) [o s]))) facts)]
    (into #{} (keep (fn [[s p [k o]]] (when (and (apps s) (= rdf-standard/symbolic-content p) (= :lit k)) (bare o)))) facts)))

(defn- heads?
  "True when `v` is one of `names`. A floor that keeps a heading's `$a` only
   held the entry element of the name the occurrence gives (ADR 0069), and
   this once accepted it; the floor now holds a person's whole heading, and
   an entry element alone names another person, or none (ADR 0147)."
  [names v]
  (contains? names v))

(defn- creation-actors
  "The actors (`bare` names) of the creations an RDF output states, from its
   triples `facts`, by what was created: `{:work #{…} :expression #{…}
   :design #{…}}`. An F27 is a Work's creation, an F28 an Expression's; in a
   pure-CRM view, an E65 Creation that is no E12 Production is an F27 (the
   F28 is an E12, as a publication is: the two are not told apart, and
   neither is checked), unless it created (P94) an E29 Design or Procedure:
   then it is a design's (ADR 0142). An actor's name is on an appellation,
   not on an E42 Identifier."
  [facts]
  (let [p14   (str rdf-standard/crm-base "P14_carried_out_by")
        ids   (identifier-nodes facts)
        types (reduce (fn [m [s p [k o]]] (if (and (= rdf-standard/rdf-type p) (= :iri k)) (update m s (fnil conj #{}) o) m)) {} facts)
        f27   (rdf-standard/term-iri :lrmoo/F27_Work_Creation)
        f28   (rdf-standard/term-iri :lrmoo/F28_Expression_Creation)
        e65   (str rdf-standard/crm-base "E65_Creation")
        e12   (str rdf-standard/crm-base "E12_Production")
        e29   (str rdf-standard/crm-base "E29_Design_or_Procedure")
        p94   (str rdf-standard/crm-base "P94_has_created")
        designs (into #{} (keep (fn [[s p [k o]]] (when (and (= p94 p) (= :iri k) (contains? (get types o) e29)) s))) facts)
        kind  (fn [s ts] (cond (ts f27) :work
                               (ts f28) :expression
                               (and (ts e65) (not (ts e12))) (if (designs s) :design :work)))
        acts  (keep (fn [[s p [k o]]] (when-let [c (and (= p14 p) (= :iri k) (kind s (get types s #{})))] [c o])) facts)
        apps  (reduce (fn [m [s p [k o]]] (if (and (= rdf-standard/identified-by p) (= :iri k) (not (ids o))) (update m s (fnil conj []) o) m)) {} facts)
        names (reduce (fn [m [s p [k o]]] (if (and (= rdf-standard/symbolic-content p) (= :lit k)) (update m s (fnil conj []) (bare o)) m)) {} facts)]
    (reduce (fn [m [c a]] (update m c (fnil into #{}) (mapcat names (get apps a)))) {} acts)))

(defn- linked-art-text-creators
  "The labels (`bare`) of the actors a Linked Art `output` says created a
   resource (its `created_by`, not a part of it): `{:expression #{…}}`, the
   resource being the Expression the profile folds into it."
  [record output]
  (let [docs (description/resource-docs record output)]
    {:expression (into #{} (comp (mapcat #(la-labels (get-in % ["created_by" "carried_out_by"])))
                                 (map bare))
                       docs)}))

(defn- actor-name
  "A name compared as an actor's: as the events rule cleans it
   (`events/clean`), `bare`, without a closing full stop."
  [s]
  (str/replace (bare (or (events/clean s) s)) #"\.$" ""))

(defn- linked-art-kind-errors
  "The Persons and Groups a Linked Art `output` writes of a kind `record`
   does not state (ADR 0117): a node typed `Person` or `Group` whose
   `_label` is the name of an actor or a mention of the record that is
   never of that kind (an E21 Person a `Person`, an E74 Group or a group
   or family mention a `Group`, a mention of no stated kind neither, ADR
   0118), nor the name of a subject of that kind (a person a `Person`, a
   family, a body or a meeting a `Group`, ADR 0125; a work neither,
   ADR 0148). A name the record
   does not state is the string audit's. Each is `{:predicate :rdf/type
   :value type :expected [types] :name label :reason :actor-class}`."
  [record output]
  (let [la    {:crm/E21_Person #{"Person"} :crm/E74_Group #{"Group"} :crm/E39_Actor #{}
               :person #{"Person"} :group #{"Group"} :family #{"Group"}}
        ;; a work, a name and a title, is neither (ADR 0148)
        subject-la {:person #{"Person"} :family #{"Group"} :corporate #{"Group"} :meeting #{"Group"} :work #{}}
        kinds (into {} (map (juxt :id :kind)) (:entities record))
        add   (fn [m n ts] (update m (actor-name n) (fnil into #{}) ts))
        want  (as-> {} m
                (reduce (fn [m a] (if-let [ts (and (= :crm/P190_has_symbolic_content (:predicate a)) (string? (:value a))
                                                   (la (kinds (:subject a))))]
                                    (add m (:value a) ts) m))
                        m (filter *stated?* (:assertions record)))
                (reduce (fn [m x] (add m (mentions/full-name record x) (get la (:kind x) #{})))
                        m (mentions/mentions record))
                ;; a name the record indexes as a subject of a stated kind
                ;; (a 610 body): its reference is of that kind
                (reduce (fn [m s] (if-let [ts (and (empty? (:subdivisions s)) (subject-la (:kind s)))]
                                    (add m (:heading s) ts) m))
                        m (subjects/occurrences record)))
        docs  (for [l (str/split-lines (str output)) :when (not (str/blank? l))] (json/read-str l))]
    (distinct
     (for [d docs
           n (tree-seq coll? seq d)
           :let [t (when (map? n) (get n "type")) l (when (map? n) (get n "_label"))]
           :when (and (#{"Person" "Group"} t) (string? l))
           :let [ts (get want (actor-name l))]
           :when (and ts (not (contains? ts t)))]
       {:predicate :rdf/type :value t :expected (vec (sort ts)) :name l :reason :actor-class}))))

(defn- actor-errors
  "The actors of `record`'s events (`:crm/P14_carried_out_by` targets, and
   those it relates to its resource, `:crm/P141_assigned`) that
   its inference does not state as the source reads them (ADR 0113): a
   name (`:crm/P190_has_symbolic_content`) that is not the floor's name of
   the agent read in the same source field (`:canon/agent`: the whole
   name, a corporate body's subordinate units with it, ADR 0101), nor one a
   publication area gives in a subfield of its own, a manufacturer's `$f`, a
   distributor's without its function (`standard/imprint-name?`), and a
   class that is not the kind the field states (a Group for a group or a
   family, a Person for a person) or a Person where the field states none.
   Each is `{:predicate :value :expected :reason}`, `:reason` `:actor-name`
   or `:actor-class`. A LIDO actor, which has no field fragment, is read by
   its name: a Person or a Group no actor of that name is typed as is
   flagged. The audit compares an output with the record; this
   compares the record's inferred actors with its own floor, so that an
   output the inference explains is not, for that, faithful."
  [record]
  (let [stated  (filter *stated?* (:assertions record))
        kinds   (into {} (map (juxt :id :kind)) (:entities record))
        actors  (into #{} (keep #(when (#{:crm/P14_carried_out_by :crm/P141_assigned} (:predicate %)) (get-in % [:value :value/target])))
                      stated)
        frags   (fn [a] (into #{} (keep :fragment) (model/evidence-of a)))
        locs    (into {} (map (juxt :id :locator)) (:fragments record))
        floor   (reduce (fn [m a] (if (and (= :canon/agent (:predicate a)) (string? (:value a)))
                                    (reduce #(update %1 %2 (fnil conj #{}) (actor-name (:value a))) m (frags a))
                                    m))
                        {} stated)
        by-frag (into {} (for [m (mentions/mentions record)
                               :let [ev (first (or (:evidence m) (get-in m [:source :evidence])))]
                               :when (:fragment ev)]
                           [(:fragment ev) m]))
        class   (fn [k] (case k (:group :family) :crm/E74_Group :person :crm/E21_Person nil))
        ;; a LIDO actor has no field fragment: its class is the one its type
        ;; states (`lido/actor-class`), read by its name
        lido    (reduce (fn [m a] (if (and (= :lido/actor (:predicate a)) (model/structured-value? (:value a)))
                                    (let [f (:value/fields (:value a))]
                                      (update m (actor-name (:name f)) (fnil conj #{}) (lido/actor-class (:type f))))
                                    m))
                        {} stated)]
    (distinct
     (for [c stated
           :when (and (actors (:subject c)) (= :crm/P190_has_symbolic_content (:predicate c)) (string? (:value c)))
           :let [fs    (frags c)
                 names (into #{} (mapcat floor) fs)
                 m     (some by-frag fs)
                 have  (kinds (:subject c))
                 want  (when m (class (:kind m)))]
           e     [(when (and (seq names) (not (names (actor-name (:value c))))
                             (not-any? #(standard/imprint-name? record (locs %) (:value c)) fs))
                    {:predicate :crm/P190_has_symbolic_content :value (:value c)
                     :expected (first (sort names)) :reason :actor-name})
                  (when (and m (if want (not= want have) (= :crm/E21_Person have)))
                    {:predicate :rdf/type :value have :expected (or want :crm/E39_Actor)
                     :name (:value c) :reason :actor-class})
                  (when-let [ks (and (nil? m) (lido (actor-name (:value c))))]
                    (when (and (#{:crm/E21_Person :crm/E74_Group} have) (not (ks have)))
                      {:predicate :rdf/type :value have :expected (first (sort ks))
                       :name (:value c) :reason :actor-class}))]
           :when e]
       e))))

(defn- isni?
  "Whether the 16 characters `d` are an ISNI: fifteen digits, not all zeros, and
   the check character ISO 7064 MOD 11-2 gives them."
  [d]
  (boolean (and (re-matches #"\d{15}[\dX]" d) (not (re-matches #"0{15}." d))
                (let [sum (reduce (fn [t c] (* 2 (+ t (Character/digit (char c) 10)))) 0 (subs d 0 15))
                      c   (mod (- 12 (mod sum 11)) 11)]
                  (= (subs d 15) (if (= 10 c) "X" (str c)))))))

(defn- identity-errors
  "The agents of a MARC `record` whose IRI is an ISNI its source does not give
   them (ADR 0222): the IRI's 16 characters are no ISNI, or no `$1` or `$o` of
   the field the agent was read from says the same. Each is `{:predicate :value
   :name :reason :identity}`."
  [record]
  (when (authorship/marc? record)
    (let [locs (into {} (map (juxt :id :locator)) (:fragments record))
          said (fn [e] (for [f (keep :fragment (model/evidence-of e)) [c v] (:subfields (locs f)) :when (#{"1" "o"} c)]
                         (str/replace (str v) #"(?i)^\s*isni|[\s-]" "")))]
      (for [{:keys [iri kind] :as e} (:entities record)
            :let [[_ n] (re-matches #"https?://(?:www\.)?isni\.org/isni/(.*)" (str iri))]
            :when (and n (agents/identified-kinds kind) (not (and (isni? n) (some #{n} (said e)))))]
        {:predicate :rdf/about :value iri :name (str/join ", " (said e)) :reason :identity}))))

(defn- design-actors
  "The names (`bare`) of the actors `record` states carried out a designing
   event: of a LIDO design event, in a role that is not passive, with no
   attribution qualifier saying that the design is another's (a former or
   related hand, an influence, a later making) or that the actor only took
   part (ADR 0142)."
  [record]
  (let [fields (fn [p] (keep #(when (and (= p (:predicate %)) (model/structured-value? (:value %))) (:value/fields (:value %)))
                             (:assertions record)))
        ks     (lido/design-keys (fields :lido/event))]
    (into #{} (for [a (fields :lido/actor)
                    :when (and (contains? ks (:event a)) (string? (:name a))
                               (not (and (:role a) (lido/passive? (:role a))))
                               (not (#{"former" "related" "influence" "later-making" "other-role"} (:attribution a))))]
                (bare (:name a))))))

(defn- misattributed
  "The creations an output states that the responsibility `record` attests does
   not justify (ADR 0071, 0220): `[{:predicate :crm/P14_carried_out_by :value
   name :created kind}]` for each actor of `actors` (`{:work names :expression
   names}`) that is none of those the record states made it. Of a MARC record
   (`authorship/makers`): a Work's, a main author or a presumed one; an
   Expression's, the translators of a translated text, else a main author when
   the content is its own; none of whom the floor gives another function. Of any
   other: an author (`agents/authors`), and, of an Expression, a translator when
   the record names one. Of a design's, an actor of a designing event of the
   source in a role that is not passive, with no qualifier saying that another
   made it or that it only took part (`design-actors`, ADR 0142). A name compares
   as `heads?` does, whole (ADR 0147). It reads the record as the exports do: what it cannot see, the reading
   itself, `palomar.gold-test` checks."
  [record actors]
  (let [floor   (group-by (comp bare :name) (agents/occurrences record))
        ;; the names of `os` the floor does not say did something else
        names   (fn [did? os] (into #{} (comp (map (comp bare :name))
                                              (remove (fn [n] (when-let [fs (floor n)] (not-any? #(did? (:role %) (:relators %)) fs)))))
                                    os))
        author? (fn [role rs] (or (agents/author? :creator rs) (agents/presumed-author? role rs)))
        allowed (assoc (if (authorship/marc? record)
                         (let [{:keys [authors translators own?]} (authorship/makers record)
                               trans (names (fn [_ rs] (agents/translator? rs)) translators)]
                           {:work       (names author? authors)
                            :expression (cond (seq translators) trans own? (names author? authors) :else #{})})
                         (let [authors (into #{} (map bare) (concat (agents/authors record) (agents/presumed-authors record)))]
                           {:work authors :expression (or (not-empty (into #{} (map bare) (agents/translators record))) authors)}))
                       :design (design-actors record))
        fits?   (fn [n ok] (some #(heads? #{n} %) ok))]
    (vec (for [[k names] (sort-by key actors) n (sort names)
               :when (not (fits? n (allowed k)))]
           {:predicate :crm/P14_carried_out_by :value n :created k}))))

(def ^:private described-natives
  "The native subfields read into claims about the resource that no canonical
   string repeats: the parts of its statements, and the names, functions and dates of its agents (ADR 0198, 0199)."
  (into (into #{:marc21/f111_j :marc21/f711_j} (keys statements/native-targets))
        (for [[fmt codes] {:intermarc "ambhe4dcqil" :unimarc "ab4fcde" :marc21 "ab4ed"}
              tag (keys (mentions/field-specs fmt)) :when (#{\1 \7} (first tag)) c codes]
          (keyword (name fmt) (str "f" tag "_" c)))))

(defn- said-values
  "The values native `value` of `predicate` is said by: the codes of a language
   field, run together or not, none when it holds no code; else the value."
  [predicate value]
  (if (str/ends-with? (name predicate) "041_a")
    (when (re-matches #"\s*(?:[a-z]{3})+\s*" value) (re-seq #"[a-z]{3}" value))
    [value]))

(defn- all?
  "Whether `pred` holds of every one of `xs`, and there is one."
  [pred xs]
  (boolean (and (seq xs) (every? pred xs))))

(defn- attests?
  "Whether function `code`, a code or a term of `record`'s format, attests
   `relator` (`mentions/attested-relators`)."
  [record code relator]
  (let [fmt (mentions/source-format record)]
    (some #{relator} (cons code (mentions/attested-relators {:source {:format fmt} :relators (when-not (= :marc21 fmt) [code]) :roles [code]})))))

(defn- checked-facts
  "The facts of `record` an audit of target `to` looks for, distinct, as
   `{:subject :predicate :value}`: each string value stated that no pass
   derived (`export-coverage/derived?`; for an RDF target, `rdf?`, those its
   view expresses too), and each source value of a structured one, with
   `:part?`, its `:field` and the `:whole` it is of."
  [to rdf? record]
  (distinct
   (for [a (:assertions record)
         :when (and (or (convert/keeps-history? to) (*stated?* a))
                    (or (not (cov/derived? a))
                        (and rdf? (rdf-standard/viewable? (:predicate a)))))
         [k v] (if (string? (:value a)) [[nil (:value a)]] (cov/structured-values a))
         ;; a value of white space only is no value (ADR 0096)
         :when (or (not (string? v)) (tx/strip-space v))]
     (cond-> {:subject (:subject a) :predicate (:predicate a) :value v}
       k (assoc :part? true :field k :whole (:value/fields (:value a)))))))

(def ^:private no-causes
  "The declared-loss tally with every cause at zero (ADR 0068)."
  {:inexpressible 0 :unimplemented 0 :unclassified 0})

(def ^:private core-predicates
  "The values a reader of a record looks for first: its title, its agents, its
   date. One of them declared lost is said in the verdict's text (ADR 0068)."
  #{:canon/title :canon/agent :canon/date})

(declare ^:private audit-record*)

(defn- tally
  "What an audit says of the facts it `checked`, from their classes `klass`
   (`:present`, `:reported`, `:unaccounted`) and `lost`, the `[predicate
   cause]` of each reported one."
  [to checked klass lost]
  {:target      to
   :checked     (count checked)
   :present     (count (:present klass))
   :reported    (count (:reported klass))
   ;; the facts of fields that describe the record or a copy,
   ;; which descriptive retention leaves out (ADR 0091)
   :record-checked (count (filter (comp retention/record-field? :predicate) checked))
   :record-present (count (filter (comp retention/record-field? :predicate) (:present klass)))
   ;; why each reported value was lost (ADR 0068), and which of
   ;; them a reader looks for first
   :declared    (merge no-causes (frequencies (map second lost)))
   ;; each reported value's field and cause, for the loss tally
   :lost-fields (frequencies lost)
   :core-lost   (into [] (comp (filter #(contains? core-predicates (:predicate %)))
                               (map #(dissoc % :part? :whole)))
                      (:reported klass))
   :unaccounted (mapv #(dissoc % :part? :whole) (:unaccounted klass))})

(defn- leader-faults
  "The leaders of the records `back` reads that say more than the export of
   `record` knows, or are missing: beside its status, type and level (05 to
   07, `written-leader?`), a MARC 21 leader is written with its computed
   lengths left at zero, Unicode, its encoding level unknown (`u`), and its
   form of cataloguing that of the MARC 21 source (unknown where the source's
   is no code of MARC 21), or ISBD (`i`) for a UNIMARC or an INTERMARC record,
   whose description is written with ISBD's punctuation."
  [record back]
  (let [own  (some #(when (= :marc21/leader (:predicate %)) (:value %)) (:assertions record))
        form (if own (let [c (when (< 18 (count own)) (subs own 18 19))] (if (contains? #{" " "a" "c" "i" "n" "u"} c) c "u")) "i")]
    (for [r (:records back)
          :let [l (some #(when (= :marc21/leader (:predicate %)) (:value %)) (:assertions r))]
          :when (not (re-matches (re-pattern (str "0{5}[a-z]{3} a220{5}u" form " 4500")) (str l)))]
      {:predicate :marc21/leader :value (str l)})))

(defn- audit-by-ledger
  "Audit `record` exported to `to`, whose exporter keeps a ledger, by what
   the ledger says of each fact, checked against the `output`
   (`palomar.fidelity.ledger-audit`, ADR 0168). A loss the ledger names
   counts only when it is among `declared`, those the user is given. A value the document does
   not hold is `:unaccounted`; one it holds elsewhere than where the ledger
   says, or in another role than the record's and undeclared, is
   unaccounted in `:roles`."
  [to record output entries declared]
  (let [;; a name is read without what else its element says of its agent
        plain   (if (= :mods to) (:output (wording/agent-details to record output)) output)
        entries (let [told (into #{} (map #(update % :detail dissoc :loss/native)) declared)]
                  (update-vals entries (fn [e] (cond-> e (:losses e) (update :losses (partial filterv told))))))
        back (when-not (str/blank? output)
               (try (convert/to-wemi to (reimport-opts to) plain)
                    (catch clojure.lang.ExceptionInfo e {:unchecked (ex-message e)})))
        seen (if (or (str/blank? output) (:unchecked back)) #{} (into #{} (map norm) ((decoders to) output)))
        {:keys [of invented]} (case to
                                :marc21 (ledger-audit/judge entries record (first (:records back)))
                                :mods   (mods-ledger/judge entries record output (first (:records back))))
        judged  (for [{:keys [subject predicate value whole] :as c} (checked-facts to false record)]
                  (assoc c ::j (of [subject predicate (if whole (model/structured whole) value)])))
        written #{:present :weakened :misread :misplaced}
        ;; a misplaced value the document holds nowhere is lost, and a native
        ;; one: its characters elsewhere are another field's
        class-of (fn [{j ::j v :value p :predicate}]
                   (case (:class j)
                     (:present :weakened :misread) :present
                     :reported                     :reported
                     :misplaced                    (if (and (= "canon" (namespace p)) (contains? seen (norm v))) :present :unaccounted)
                     :silent                       :unaccounted))
        clean   #(dissoc % ::j)
        klass   (group-by class-of judged)
        lost    (for [r (:reported klass)] [(:predicate r) (dx/loss-cause (get-in r [::j :loss]))])
        canon   (filter #(and (= "canon" (namespace (:predicate %))) (= :present (class-of %))
                              (written (get-in % [::j :class]))) judged)
        in-role (group-by #(case (get-in % [::j :class]) :present :present :weakened :reported :unaccounted) canon)
        context (roles-of (:assertions record))]
    (if (:unchecked back)
      (assoc (tally to (map clean judged) {} []) :roles (select-keys back [:unchecked]) :invented [])
      (assoc (tally to (map clean judged) (update-vals klass #(mapv clean %)) lost)
             :roles {:checked     (count canon)
                     :present     (count (:present in-role))
                     :reported    (count (:reported in-role))
                     :unaccounted (vec (for [{:keys [subject predicate value]} (:unaccounted in-role)]
                                         (cond-> {:predicate predicate :value (norm value)}
                                           (context subject) (assoc :role (context subject)))))}
             :invented (-> (vec (concat invented
                                        (when (= :marc21 to)
                                          (concat (for [r (:records back) a (:assertions r)
                                                        :when (and (= :marc21/leader (:predicate a)) (not (written-leader? record (:predicate a) (:value a))))]
                                                    {:predicate (:predicate a) :value (:value a)})
                                                  (leader-faults record back)))
                                        ;; one record is exported: another one is nobody's,
                                        ;; also of the same identifier, which a reader merges
                                        (let [[tag element] (case to :marc21 [:marc21/record #"<(?:\w+:)?record\b"] :mods [:mods/mods #"<(?:\w+:)?mods\b"])]
                                          (for [_ (rest (re-seq element (str output)))] {:predicate tag :value "another record"}))))
                           (into (kind-errors to record back)))))))

(defn audit-record
  "Audit one WEMI `record` exported to `to`, against the loss diagnostics it
   carries, the export's own losses and the extra `losses` (e.g. the import edge).
   Returns `{:target :checked :present :reported :unaccounted [{:subject
   :predicate :value} …]}` over the distinct `{:subject :predicate :value}`
   facts (so present + reported + unaccounted = checked), or `{:target
   :unchecked true}` when `to` has no decoder. For a `relation-targets` target
   it also carries `:relations`, the same account of the record's relations.

   Only the export's losses and the extra `losses` can account for an absent
   value: a projection diagnostic on the record (a Work key built from a
   role-less agent, …) says nothing about what the export wrote. Out-of-force
   assertions are not checked, as the export never emits them by design
   (`convert/export-records`); nor is a claim that rests only on them, but that a
   loss names it (`curate/withhold-dependants`); nor are those an inference or repair pass derived
   (`export-coverage/derived?`), which copy source values checked in their own
   right. A history target (`convert/keeps-history?`, PROV-O) is checked on
   its out-of-force assertions too, since it must record them (ADR 0025). An
   RDF target of `relation-targets` is checked node by node: a value is present
   only on the node of its own subject (or that node's appellation), and the
   strings the RDF view derives are checked as well.
   By default the audit observes the export with its proposals
   (`:with-proposals? true`): it judges the exporter, and withholding them is
   the export's policy. `export-opts` audits the very output `convert` writes
   instead: `:with-proposals?` false checks the
   facts in force only, `:base-iri` names the minted nodes as the export
   does, and `:transaction-time` is the 005 it writes."
  ([to record] (audit-record to record []))
  ([to record losses] (audit-record to record losses {:with-proposals? true}))
  ([to record losses {:keys [with-proposals? base-iri transaction-time] :as export-opts}]
   (binding [*stated?*         (if with-proposals? (complement model/out-of-force?) model/in-force?)
             export/*base-iri* base-iri
             source/*transaction-time* transaction-time]
     (audit-record* to record
                    (if (or (= :edn to) (convert/keeps-history? to))
                      {:record record}
                      (update (curate/withhold-dependants record true) :record curate/as-decided))
                    losses export-opts))))

(defn- echoes
  "A predicate on the `checked` facts of `record`, of the MARC family: true of a native
   value that a field of another tag has too, and that no claim read from its own
   field holds, nor any text `target` makes of it (`asides/occurrences`). The output
   that has that string has it from the other field. Never true for a target that
   describes no resource by claims (`asides/targets`), as PROV-O, which writes each
   native fact as a statement of its own."
  [record target checked]
  (if-not (and (authorship/marc? record) (contains? asides/targets ({:linked-art :graph} target target)))
    (constantly false)
    (let [native? (fn [{:keys [predicate value]}] (and (string? value) (#{"marc21" "intermarc" "unimarc"} (namespace predicate)) (str/includes? (name predicate) "_")))
          tag     (fn [{:keys [predicate]}] (first (str/split (name predicate) #"_")))
          facts   (filter native? checked)
          tags    (reduce (fn [m f] (update m (norm (:value f)) (fnil conj #{}) (tag f))) {} facts)
          shared  (into #{} (filter #(< 1 (count (tags (norm (:value %)))))) facts)]
      (if (empty? shared)
        (constantly false)
        (let [keys-of (reduce (fn [m a] (update m [(:subject a) (:predicate a) (:value a)] (fnil into #{}) (cov/source-keys a))) {} (:assertions record))
              text    (fn [a] (or (cov/fact-text a) (when (model/structured-value? (:value a)) (get-in a [:value :value/fields :text]))))
              by-key  (reduce (fn [m a] (reduce #(update %1 %2 (fnil conj []) (norm (text a))) m (cov/source-keys a)))
                              {} (filter #(and (= "canon" (namespace (:predicate %))) (text %)) (:assertions record)))
              told    (into #{} (mapcat :facts) (asides/occurrences record ({:linked-art :graph} target target)))]
          (fn [{:keys [subject predicate value] :as f}]
            (boolean (and (shared f) (not (contains? told [subject predicate value]))
                          (let [v (unmarked (norm (if (contains? subjects/heading-natives predicate) (subjects/native-label predicate value) value)))]
                            (not-any? (fn [k] (some #(str/includes? % v) (by-key k))) (keys-of [subject predicate value])))))))))))

(defn- audit-by-loss
  "Audit `record` exported to `to` by its `output` alone, decoded by
   `decode`: a value it does not hold is looked for among the losses the
   export declared (`loss`) and those given."
  [to record output loss losses decode]
  (let [rdf?    (contains? relation-parsers to)
        ;; what an agent's element says beside its name is held against the
        ;; agent's own field (`palomar.fidelity.wording`), and the rest read as
        ;; names
        {:keys [output held]} (wording/agent-details to (model/filter-assertions record *stated?*) output)
        ;; what the record's statements say is looked for in the elements that
        ;; are for it, part by part, and anything else in the rest of the
        ;; output (`palomar.fidelity.statement-audit`, ADR 0192)
        stated  (when (#{:dc :mods} to)
                  (statement-audit/audit to (model/filter-assertions record *stated?*) output
                                         (concat loss losses (carried-import-losses record))))
        seen    (if (str/blank? output) #{} (into #{} (map norm) (decode (if stated (:rest stated) output))))
        ;; what a graph says in words, each text whole
        told    (into #{} (mapcat :facts) (when (or rdf? (= :linked-art to))
                                            (filter #(contains? seen (norm (:text %))) (asides/occurrences (model/filter-assertions record *stated?*) :graph))))
        judged  (let [judge (or (:judge stated) (constantly nil))]
                  (fn [{:keys [subject predicate value] :as c}]
                    (let [f [subject predicate value]] (if (or (contains? held f) (contains? told f)) {:class :present} (judge c)))))
           ;; an RDF output is checked node by node: a value counts as present
           ;; only on its own subject (the right text on the wrong
           ;; resource is a loss); and the strings the view derives (a WEMI
           ;; title) are checked too, since an exporter can misplace them
        idx     (into {} (keep (fn [e] (when-let [i (:iri e)] [(:id e) i]))) (:entities record))
        on      (when (and rdf? (not (str/blank? output))) (literals-by-subject to output))
           ;; a value of the RDF view is present only as its own triple: its
           ;; subject, its predicate (or one it may be written as), its value
           ;; a value outside the view (a native kept by a loss-free
           ;; target) only on its own node, as before
        facts   (when (and rdf? (not (str/blank? output)))
                  (into #{} (map (fn [[s p o]] [(:iri s) (:iri p) (term o)])) ((relation-parsers to) output)))
        view-iri (iri-of record)
        langs   (string-languages record)
        texts   (export/text-nodes record)
           ;; an agent is written as the actor of a creation or a publication
           ;; (an F27, F28 or F30, or the CRM class it is written as): its name
           ;; on the actor's appellation, without its ISBD punctuation (ADR 0069)
        makers  (when facts (creation-actor-names facts))
           ;; the floor's title is written on the record's WEMI entities'
           ;; appellations, its date on its events' time-spans (ADR 0036)
        on-kind (fn [kinds] (into #{} (comp (filter #(kinds (:kind %)))
                                            (mapcat #(get on (view-iri (:id %)))))
                                  (:entities record)))
        titles  (when on (on-kind #{:lrmoo/F1_Work :lrmoo/F2_Expression :lrmoo/F3_Manifestation :crm/E7_Activity :crm/E22_Human-Made_Object}))
           ;; a subject's heading is written on the node the view links to
           ;; the Expression, and its IRI id is that node (ADR 0075)
        subj-node (subjects/linked-nodes record)
           ;; an agent's ids are written on the node of each actor the view
           ;; states for it (ADR 0111)
        elements (group-by (juxt :fragment :order) (subjects/element-identifiers record))
        actors  (agent-ids/actor-nodes record)
        tags    (when on (languages-by-subject to output))
        dates   (when on (on-kind #{:crm/E52_Time-Span}))
           ;; an identifier is written on the Manifestation (ADR 0093)
        idents  (when on (on-kind #{:lrmoo/F3_Manifestation :crm/E7_Activity :crm/E22_Human-Made_Object}))
           ;; a note is written on the Manifestation (ADR 0095)
        manif-iri (some->> (rdf-standard/manifestation record) :id view-iri)
        note?   (when (and facts manif-iri) (rdf-standard/note? record (:assertions record)))
        ;; a note or an identifier of a record of one Manifestation has its
        ;; place there: no loss accounts for it (ADR 0176)
        own-number? (identifiers/of-resource? record)
        placed? (fn [{:keys [subject predicate value] :as a}]
                  (and facts manif-iri (string? value) (not (str/blank? value))
                       (or (note? a) (and (= :canon/identifier predicate) (= (:id record) subject) (not (wording/no-number? value))
                                     ;; the number of a part, which a text or its loss says
                                          (own-number? value)))))
        addresses (when (and facts manif-iri)
                    (let [about (into #{} (for [[s p [k o]] facts :when (and (= manif-iri s) (= (str rdf-standard/crm-base "P67i_is_referred_to_by") p) (= :iri k))] o))]
                      (into #{} (for [[s p [k v]] facts :when (and (about s) (= rdf-standard/symbolic-content p) (= :lit k))] v))))
        here?   (fn [{:keys [subject predicate value] :as a}]
                  (if-let [alts (seq (forms to view-iri langs texts a))]
                    (boolean (some (fn [alt] (every? #(contains? facts %) alt)) alts))
                    (or (contains? (get on (or (get idx subject) (rdf-standard/node-iri export/*base-iri* subject)) #{}) (norm value))
                        (and (= :canon/agent predicate) (string? value) (heads? makers (bare value)))
                        (and (= :canon/title predicate) (string? value) (some #(contains? titles %) [(norm value) (bare value) (norm (str "[" value "]"))]))
                        (and (= :canon/date predicate) (string? value) (contains? dates (norm value)))
                        (and (= :canon/identifier predicate) (string? value) (contains? idents (norm value)))
                        ;; an address is a text about the resource
                        (and (= :canon/digital-object predicate) (string? value) manif-iri (contains? addresses (norm value)))
                        (and note? (note? a) (contains? facts [manif-iri rdf-standard/has-note [:lit (norm value) nil nil]]))
                        (and (#{:canon/agent-authority :canon/agent-id} predicate) (string? value)
                             (some (fn [n] (let [ni (view-iri n) e (rdf-standard/identifier-iri export/*base-iri* ni value)]
                                             (and (contains? facts [ni rdf-standard/identified-by [:iri e]])
                                                  (contains? facts [e rdf-standard/symbolic-content [:lit (norm value) nil nil]]))))
                                   (actors subject)))
                        (when-let [n (subj-node subject)]
                          (case predicate
                            :canon/subject    (contains? (get on (view-iri n) #{}) (norm value))
                              ;; an IRI id is the node; another, an
                              ;; identifier of it (ADR 0108)
                            ;; an element's number, an identifier of its node (ADR 0230)
                            :canon/subject-element-id
                            (let [{:keys [order id]} (:value/fields value)]
                              (some #(let [ni (view-iri (:node %)) e (rdf-standard/identifier-iri export/*base-iri* ni id)]
                                       (and (contains? facts [ni rdf-standard/identified-by [:iri e]])
                                            (contains? facts [e rdf-standard/symbolic-content [:lit (norm id) nil nil]])))
                                    (elements [subject order])))
                            :canon/subject-id (or (= value (view-iri n))
                                                  (let [e (rdf-standard/identifier-iri export/*base-iri* (view-iri n) value)]
                                                    (and (contains? facts [(view-iri n) rdf-standard/identified-by [:iri e]])
                                                         (contains? facts [e rdf-standard/symbolic-content [:lit (norm value) nil nil]]))))
                              ;; its scheme, as the authority document that
                              ;; lists its node (ADR 0107)
                            :canon/subject-scheme (let [d (view-iri (subjects/scheme-node value))]
                                                    (and (contains? (get on d #{}) (norm value))
                                                         (contains? facts [d (str rdf-standard/crm-base "P71_lists") [:iri (view-iri n)]])))
                              ;; a subject's language, as its heading's tag
                            :canon/lang       (boolean (some->> (rdf-standard/language-tag value) str/lower-case
                                                                (contains? (get tags (view-iri n) #{}))))
                            false)))))
          ;; a native the view writes through its canonical twin: a fact of
          ;; a field the native is lifted to, read from the same source
          ;; field, of the same value (or holding it, for a native joined
          ;; with others into one value), and present itself (ADR 0092)
        frags   (when on
                  (reduce (fn [m a] (update m [(:subject a) (:predicate a) (:value a)] (fnil into #{})
                                            (cov/source-keys a)))
                          {} (:assertions record)))
        by-frag (when on
                  (reduce (fn [m a] (reduce #(update %1 %2 (fnil conj []) a) m (cov/source-keys a)))
                          {} (filter #(and (= "canon" (namespace (:predicate %))) (cov/fact-text %) (*stated?* %))
                                     (:assertions record))))
        twin?   (fn [{:keys [subject predicate value]}]
                  (when-let [to-fields (and on (string? value) (not= "canon" (namespace predicate))
                                            (cov/native-targets predicate))]
                    (let [text (cov/native-text predicate value)
                          v (norm text) b (bare text)]
                      (some (fn [c]
                              (and (contains? to-fields (:predicate c))
                                   (let [w (norm (cov/fact-text c))]
                                     (or (= w v) (= (bare (cov/fact-text c)) b)
                                         (and (contains? cov/combined-natives predicate)
                                              (re-find (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote v) "(?![\\p{L}\\p{N}])")) w))))
                                   (here? c)))
                            (mapcat by-frag (get frags [subject predicate value]))))))
          ;; a native a claim about the resource was read with (a statement,
          ;; an agent's function, a date): the claim, read from the same
          ;; source field, is written, and holds the value, or the node it
          ;; points at does (ADR 0198, 0199)
        claimed (when on
                  (reduce (fn [m a] (reduce #(update %1 %2 (fnil conj []) a) m (cov/source-keys a)))
                          {} (filter #(and (= :infer (get-in % [:provenance :pass])) (*stated?* %)) (:assertions record))))
        holds?  (fn [re c]
                  (if (model/reference-value? (:value c))
                    (some #(re-find re %) (get on (view-iri (:value/target (:value c)))))
                    (and (string? (:value c)) (re-find re (norm (:value c))))))
        ;; the relator an agent's function attests is the type of what it did,
        ;; whose code its source gives (ADR 0199)
        code?   (fn [{:keys [subject predicate value]}]
                  (when (and on (= :canon/relator predicate))
                    (some (fn [c] (and (#{:crm/P2_has_type :crm/P177_assigned_property_of_type} (:predicate c)) (here? c)
                                       (some #(attests? record % value) (get on (view-iri (:value/target (:value c)))))))
                          (mapcat claimed (get frags [subject predicate value])))))
        said?   (fn [{:keys [subject predicate value]}]
                  (when (and on (string? value) (contains? described-natives predicate))
                    ;; a term of function (MARC 21 $e, $j) may end with a full stop too
                    (all? (fn [v] (let [v  (str/replace (unmarked (norm v) (if (re-find #"_[ej]$" (name predicate)) ".,;:/=" ",;:/=")) #"^\(([^()]+)$" "$1")
                                        re (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote v) "(?![\\p{L}\\p{N}])"))]
                                    (some #(and (holds? re %) (here? %)) (mapcat claimed (get frags [subject predicate value])))))
                          (said-values predicate value))))
        ;; the same in Linked Art's documents, read by their structure
        la-said? (if-let [f (when (= :linked-art to) (description/linked-art-holds? record output))]
                   (let [published? (description/linked-art-published? record output)
                         publisher? (into #{} (keep #(when (and (= :canon/role (:predicate %)) (= :publisher (:value %))) (:subject %))) (:assertions record))]
                     (fn [{:keys [subject predicate value] :as a}]
                       (and (string? value)
                            (if (or (= :canon/date predicate) (and (= :canon/agent predicate) (publisher? subject)))
                              (published? (unmarked value))
                              (and (or (= :canon/relator predicate) (contains? described-natives predicate))
                                   (all? #(f (assoc a :value %)) (said-values predicate value)))))))
                   (constantly false))
          ;; the import-edge losses the record carries (what its reading
          ;; left out, ADR 0080) account for an absent source value as the
          ;; importer's do; its projection diagnostics still do not
        all     (concat loss losses (carried-import-losses record))
           ;; a value of an event is looked for where the export wrote that
           ;; event, when it says where (`convert/scopes-of`): the production's
           ;; actor in the production, not on the object
        scopes  (when-let [f (convert/scopes-of to)] (f record output))
           ;; a structured native's source values are checked as its predicate's
           ;; values, as a string native's are
        checked (checked-facts to rdf? record)
           ;; a part of a structured value may be written inside a larger
           ;; string (life dates in \"1634-1693\", the value printed whole in
           ;; PROV-O), so it is present when a decoded string holds it as a
           ;; word of its own: \"1634\" in \"1634-1693\", not in \"16345\"; a
           ;; number padded or not (\"850\" in \"0850-12-31\", F7 review)
        normed  (delay (into [] (comp (map norm) (distinct)) seen))
        part-in (fn [{:keys [predicate value whole]}]
                  (let [v  (cond-> (norm value) (= :canon/statement-part predicate) unmarked)
                        re (re-pattern (str "(?<![\\p{L}\\p{N}])" (when (re-matches #"\d+" v) "0*")
                                            (java.util.regex.Pattern/quote v)
                                               ;; a date may go on as an xsd:dateTime (\"1924-01-01T00:00:00Z\")
                                            (if (re-matches #"-?\d{4}-\d{2}-\d{2}" v) "(?=T|(?![\\p{L}\\p{N}]))" "(?![\\p{L}\\p{N}])")))
                        ev (when (contains? (:predicates scopes) predicate) (or (:event whole) (:index whole)))]
                    (some #(re-find re %) (if ev (map norm (get-in scopes [:strings ev])) @normed))))
          ;; the code of a language or a country, said by its name (ADR 0310)
        lang    (code-names/catalogue-language record)
        named?  (fn [{:keys [predicate value whole]}]
                  (let [kind (or (:kind whole)
                                 (when-let [[_ tag code] (re-matches #"f(\d{3})_(.)" (name predicate))]
                                   (statements/kind-of (keyword (namespace predicate)) tag code)))
                        name-of (cond (#{:iso-3166 :marc} kind)                                          #(code-names/country % lang)
                                      (contains? (:language statements/part-kinds) kind) #(code-names/language % lang))]
                    (and name-of (string? value)
                         (every? #(when-let [n (name-of %)] (contains? seen (norm n)))
                                 (if (re-matches #"(?:[a-z]{3}){2,}" value) (re-seq #"[a-z]{3}" value) [value])))))
           ;; a IIIF attribution is present only as one requiredStatement
           ;; holding its label and its value together, not as two strings
           ;; written anywhere (M1 review)
        attribs (when (= :iiif to) (attributions record))
        pairs   (when (and (seq attribs) (not (str/blank? output))) (attribution-pairs output))
          ;; an output that writes nothing pairs nothing: what the record
          ;; holds is accounted for by the export's losses, field by field
        paired? (fn [{:keys [subject predicate]}]
                  (and (not (str/blank? output))
                       (contains? attribs subject) (contains? attribution-predicates predicate)))
        ;; a source value that another field has too, and that nothing read from its
        ;; own field holds, is not said by the string the other wrote
        echo?   (if rdf? (constantly false) (echoes record to checked))
        klass   (group-by #(cond (judged %) (:class (judged %))
                                 (and (echo? %) (not (la-said? %))) (if (reported? all (:id record) %) :reported :unaccounted)
                                 (if (paired? %) (contains? pairs (attribs (:subject %)))
                                     (if (:part? %) (or (part-in %) (named? %)) (if rdf? (or (here? %) (twin? %) (said? %) (code? %) (named? %)) (or (named? %) (present? seen (:predicate %) (:value %))
                                                                                          ;; written without the ISBD punctuation that ends it
                                                                                                                                                     (contains? seen (bare (:value %)))
                                                                                                                                                     (contains? seen (norm (unmarked (:value %))))
                                                                                          ;; a qualifier that opens a parenthesis it does not close
                                                                                                                                                     (and (contains? cov/combined-natives (:predicate %)) (re-matches #"\([^)]+" (str (:value %)))
                                                                                                                                                          (present? seen (:predicate %) (subs (:value %) 1)))
                                                                                          ;; a name or place an event writes as the events
                                                                                          ;; rule cleans it, its wrapping parentheses gone (ADR 0145)
                                                                                                                                                     (cleaned-seen? seen %)
                                                                                                                          ;; a title the cataloguer made, in brackets
                                                                                                                                                     (and (#{:canon/title :intermarc/f243_a} (:predicate %)) (contains? seen (norm (str "[" (:value %) "]"))))
                                                                                                                                                     (la-said? %))))) :present
                                 (paired? %) (if (value-reported? all (:id record) % (attribs (:subject %))) :reported :unaccounted)
                                 (placed? %)                                                  :unaccounted
                                 (reported? all (:id record) %)                               :reported
                                 :else                                                        :unaccounted)
                          checked)
        lost    (for [r (:reported klass)]
                  [(:predicate r) (dx/loss-cause (cond (judged r)  (:loss (judged r))
                                                       (paired? r) (value-reported? all (:id record) r (attribs (:subject r)))
                                                       :else       (reported? all (:id record) r)))])]
    (cond-> (tally to checked klass lost)
      (relation-parsers to) (assoc :relations (let [rels (relation-audit to record output all)]
                                                (update rels :unaccounted into (omission-audit to record output (:unaccounted rels))))
                                   :invented (invention-audit to record output)
                                   :misattributed (-> (misattributed record (if facts (creation-actors facts) {}))
                                                      (into (actor-errors record))
                                                      (into (identity-errors record))
                                                      (into (description/rdf-errors record facts view-iri))
                                                      (into (standard/errors record (standard/rdf-claims facts)))))
      (= :linked-art to)    (assoc :misattributed (-> (misattributed record (linked-art-text-creators record output))
                                                      (into (actor-errors record))
                                                      (into (identity-errors record))
                                                      (into (linked-art-kind-errors record output))
                                                      (into (description/linked-art-errors record output))))
      (reimport-opts to)    (merge (if stated
                                     (reimport-audit to (update record :assertions (fn [as] (vec (remove (:said? stated) as)))) (:rest stated) seen all)
                                     (reimport-audit to record output seen all)))
      (= :linked-art to)    (merge (linked-art-audit record output seen all)))))

(defn- audit-record*
  "`audit-record` of the export of `given`, held against `record`, which is
   `given` as its curator left it, without the claims `withheld`, each of which
   a loss of the export must name."
  [to given {:keys [record withheld]} losses export-opts]
  (if-let [decode (decoders to)]
    (let [{:keys [output loss]} (convert/export-records to [given] export-opts)
          named  (into #{} (mapcat ledger/facts-of) loss)
          silent (for [a withheld :when (not (named (ledger/fact a)))] (select-keys a [:subject :predicate :value]))
          misread (concat (wording/errors to record output) (reading/errors to record output (into #{} (mapcat dx/loss-source-fields) loss))
                          (kinds/errors to record output))
          ;; what the output says that the source's own fields contradict
          denied (standard/errors record (standard/claims to output (= "marc21" (some-> (:kind record) namespace))))]
      (cond-> (if-let [ledger (convert/ledger-of to)]
                (let [stated (model/filter-assertions record *stated?*)]
                  (audit-by-ledger to stated output (ledger stated) (concat loss losses (dx/losses (:diagnostics record)))))
                (audit-by-loss to record output loss losses decode))
        (seq silent)  (update :unaccounted (fnil into []) silent)
        (seq misread) (update :misattributed (fnil into []) misread)
        (seq denied) (update :misattributed (fnil into []) denied)))
    {:target to :unchecked true}))

(defn audit
  "Audit converting `source` from spoke `from` to `to` (as `convert/convert`
   would), record by record. Returns `{:target :records :checked :present
   :reported :unaccounted [...] :inferences {:inferred :undeclared}}`, or
   `{:target :unchecked true}`. `:inferences` tells which relations a rule
   read into the source, and which no rule declares (ADR 0055).

   It also says how much was kept (ADR 0068): `:retention` is the present
   values over the checked ones plus `:ingest-lost`, the losses the reading
   of the source declared (one per loss), nil when there is nothing to keep; `:declared` tallies the reported
   values by the cause of their loss (`:inexpressible`, `:unimplemented`,
   `:unclassified`); `:core-lost` lists the titles, agents and dates among
   them.

   `:export` holds the options the output is written with, as `convert`
   takes them (`:with-proposals?`, `:base-iri`, `:transaction-time`): the audit judges that
   output, proposals counted as stated only when they are written. It
   defaults to `{:with-proposals? true}`, the widest output; the CLI passes
   what `convert` would write."
  [{:keys [from to source opts export] :or {opts {} export {:with-proposals? true}}}]
  (if-not (decoders to)
    {:target to :from from :unchecked true}
    (let [{:keys [records ingest]} (convert/to-wemi from opts source)
          per (mapv #(audit-record to % ingest export) records)
          ;; what the reading of the source dropped never reaches the output:
          ;; it counts against the retention, one per loss (ADR 0068)
          ingest-lost (count (distinct (concat (filter #(= :import (dx/loss-edge %)) (dx/losses ingest))
                                               (mapcat carried-import-losses records))))]
      (cond-> {:target      to
               :from        from
               ;; what was stated without the source saying it in so many
               ;; words, and what no rule declares
               :inferences  {:inferred (inferences/inferred records) :undeclared (inferences/undeclared records)}
               :records     (count records)
               :checked     (reduce + (map :checked per))
               :present     (reduce + (map :present per))
               :reported    (reduce + (map :reported per))
               :declared    (apply merge-with + no-causes (keep :declared per))
               :core-lost   (vec (mapcat :core-lost per))
               :ingest-lost ingest-lost
               ;; nothing checked keeps nothing: no retention to state
               :retention   (let [n (+ (reduce + (map :checked per)) ingest-lost)]
                              (when (pos? n) (double (/ (reduce + (map :present per)) n))))
               :unaccounted (vec (mapcat :unaccounted per))}
        ;; a source that holds no record was not checked: nothing read is not
        ;; nothing lost
        (empty? records)
        (assoc :unchecked true)

        (or (relation-parsers to) (reimport-opts to) (= :linked-art to) (some (comp seq :invented) per))
        (assoc :invented (vec (mapcat :invented per)))

        (or (relation-parsers to) (= :linked-art to) (some (comp seq :misattributed) per))
        (assoc :misattributed (vec (mapcat :misattributed per)))

        (or (reimport-opts to) (= :linked-art to))
        (assoc :roles (let [rs (map :roles per) unchecked (keep :unchecked rs)]
                        (cond-> {:checked     (reduce + (keep :checked rs))
                                 :present     (reduce + (keep :present rs))
                                 :reported    (reduce + (keep :reported rs))
                                 :unaccounted (vec (mapcat :unaccounted rs))}
                          (seq unchecked) (assoc :unchecked (vec (distinct unchecked))))))

        (relation-parsers to)
        (assoc
         :relations {:checked     (reduce + (map (comp :checked :relations) per))
                     :present     (reduce + (map (comp :present :relations) per))
                     :reported    (reduce + (map (comp :reported :relations) per))
                     :unaccounted (vec (mapcat (comp :unaccounted :relations) per))})))))

;; --- the verdict and its rendering (ADR 0065) ------------------------------

(defn verdict
  "The verdict of `audit`'s result: `:unchecked` when the target, or a part of
   the check (a re-import), could not be read, or the source held no record; `:flagged` when anything is
   unaccounted (a value, a relation, a role) or invented, or a creation is
   given to an agent the source does not say made it (`:misattributed`);
   else `:faithful`. A flag wins over an unchecked part: what was seen
   wrong is wrong."
  [{:keys [unchecked unaccounted invented relations roles misattributed]}]
  (cond
    (or (seq unaccounted) (seq invented) (seq (:unaccounted relations)) (seq (:unaccounted roles))
        (seq misattributed))                                                                     :flagged
    (or unchecked (:unchecked roles))                                                             :unchecked
    :else                                                                                         :faithful))

(defn- count-line [label {:keys [checked present reported unaccounted]}]
  (str "\n  " label "checked " checked ", present " present ", reported " reported
       ", unaccounted " (count unaccounted)))

(defn- examples [label xs]
  (apply str (for [x (take 5 xs)] (str "\n    " label ": " (pr-str x)))))

(defn format-audit
  "Human-readable rendering of `audit`'s result, both ways (ADR 0065): what the
   output lost (values, relations, roles) and what it invented, with up to five
   examples of each, the retention and the causes of the declared losses (ADR
   0068), then the verdict, which does not read `faithful` alone when a title,
   an agent or a date is declared lost. Never prints."
  [{:keys [target from records unchecked unaccounted invented relations roles
           retention ingest-lost declared core-lost misattributed] :as a}]
  (let [head (str "Fidelity audit — " (if from (str (name from) " → ") "") (name target)
                  (when records (str ", " records (if (= 1 records) " record" " records"))))
        v    (verdict a)]
    (if unchecked
      (str head ": unchecked (no reader for this target's output)\nVerdict: unchecked")
      (str head
           (count-line "values:    " a)
           (examples "unaccounted value" unaccounted)
           (when relations (str (count-line "relations: " relations)
                                (examples "unaccounted relation" (:unaccounted relations))))
           (when roles (if (and (:unchecked roles) (not (:checked roles)))
                         (str "\n  roles:     unchecked — " (str/join "; " (flatten [(:unchecked roles)])))
                         (str (count-line "roles:     " roles)
                              (examples "misplaced" (:unaccounted roles))
                              (when (:unchecked roles)
                                (str "\n    unchecked: " (str/join "; " (flatten [(:unchecked roles)])))))))
           (when invented (str "\n  invented: " (count invented) (examples "invented" invented)))
           (when (seq misattributed)
             (str "\n  misattributed creations: " (count misattributed) (examples "misattributed" misattributed)))
           (when retention
             (str "\n  retention: " (format "%.1f%%" (* 100 (double retention)))
                  " (" (:present a) " values written of " (:checked a) " checked"
                  (when (pos? (or ingest-lost 0)) (str ", " ingest-lost " lost at ingest")) ")"))
           (when declared
             (str "\n  declared lost: unimplemented " (:unimplemented declared)
                  ", inexpressible " (:inexpressible declared) ", unclassified " (:unclassified declared)))
           (when (seq core-lost)
             (str "\n  core values declared lost: "
                  (str/join ", " (for [[p n] (sort-by key (frequencies (map :predicate core-lost)))]
                                   (str (name p) " " n)))
                  (examples "core value lost" core-lost)))
           "\nVerdict: " (case v
                           :faithful  (if (seq core-lost)
                                        (str "faithful as declared — nothing lost unreported, nothing invented; but "
                                             (str/join ", " (sort (distinct (map (comp name :predicate) core-lost))))
                                             " values are declared lost, not written")
                                        "faithful — every value written or reported, nothing invented")
                           :flagged   "not faithful — a value lost or misplaced unreported, a value invented, or a creation misattributed"
                           :unchecked "unchecked — a part of the output could not be read back")))))
