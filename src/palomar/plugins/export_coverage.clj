(ns palomar.plugins.export-coverage
  "What an exporter does not write, reported rather than left silent.

   Each floor exporter (DC, MARC21, MODS, IIIF) writes a known set of canonical
   fields and qualifier coords. A record can carry more: a canonical field the
   target has no element for, a coord the target cannot say, another spoke's
   native fields (INTERMARC → DC). `unexpressed` turns each such predicate into
   one export-edge `:dropped` loss, so the loss report names it and the fidelity
   audit (`palomar.fidelity`) finds every absent value accounted for.

   A native field is not lost when its value is written through the canonical
   field a spoke mapping lifts it to: `:dc/title` reaches MARC as 245 through
   `:canon/title`. `native-targets` indexes every spoke mapping for that, so a
   native is reported only when none of its canonical targets is written.

   A coord is reported only when the field it qualifies is written and the coord
   is not (a MARC title loses its `:canon/lang`); when the field itself is not
   written, the field's own loss covers its coords.

   Assertions an inference or repair pass derived (the WEMI view's strings) are
   not source content and are not reported here: the projection accounts for them."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.mentions :as mentions]
            [palomar.plugins.agent-ids :as agent-ids]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.coded-terms :as coded-terms]
            [palomar.model :as model]
            [palomar.plugins.intermarc :as intermarc]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.transforms :as tx]
            [palomar.spokes :as spokes]))

(def native-targets
  "Native predicate → the set of canonical predicates spoke mappings lift it to:
   the mapping's `:mapping/to`, and for a `{:from :as}` qualifier its `:as`;
   the subject subfields the subject step lifts (`subjects/native-targets`),
   and a heading's identifiers (`agent-ids/native-targets`)."
  (merge-with into
              (reduce (fn [idx {:mapping/keys [from to qualifier]}]
                        (cond-> (reduce #(update %1 %2 (fnil conj #{}) to)
                                        idx (if (vector? from) from [from]))
                          (:from qualifier) (update (:from qualifier) (fnil conj #{}) (:as qualifier))))
                      {}
                      (mapcat :mapping (vals spokes/plugins)))
              subjects/native-targets
              statements/native-targets
              agent-ids/native-targets))

(def conditional-natives
  "Native predicates a spoke mapping lifts only under a condition
   (`:mapping/where`, e.g. a MARC21 264 `$b` with second indicator 1, a
   publisher): a value the condition left out is on no canonical field, so
   the native is written through its canonical field only value by value
   (`unlifted`). So are a subject field's scheme, id and source subfields,
   of which the subject step lifts the first (`subjects/first-only-natives`:
   a UNIMARC subdivision's own `$3` is not). A native a conditional rule
   joins with others (a corporate body's `$a` and `$b`, ADR 0101) is one too,
   and so is a heading's identifier: a field that names no agent of the
   resource (a name/title entry) has none on the floor (ADR 0110)."
  (-> subjects/first-only-natives
      (into (keys agent-ids/native-targets))
      (into (comp (filter :mapping/where) (map :mapping/from) (mapcat #(if (vector? %) % [%])))
            (mapcat :mapping (vals spokes/plugins)))))

(def combined-natives
  "Native predicates a spoke mapping joins with others into one canonical value
   (`:mapping/combine`, e.g. INTERMARC 100 $a + $m → \"Flaubert, Gustave\"),
   and the subfields a subject heading joins (`subjects/heading-natives`):
   their value is written as a part of that value, never on its own."
  (into subjects/heading-natives (comp (map :mapping/from) (filter vector?) cat)
        (mapcat :mapping (vals spokes/plugins))))

(defn survey-text
  "What the native value `v` of `predicate` is written as where a code of it is put in
   words: a year of a map's 044 (`intermarc/survey-text`), a code that stands for a
   term (`coded-terms/native-term`)."
  [predicate v]
  (or (when-let [code ({:intermarc/f044_a "a" :intermarc/f044_b "b"} predicate)] (intermarc/survey-text code v))
      (coded-terms/native-term predicate v)
      v))

(defn native-text
  "`survey-text`, and the term or the label of a BnF coded value of a heading
   (`subjects/native-label`)."
  [predicate v]
  (if (contains? subjects/heading-natives predicate) (subjects/native-label predicate v) (survey-text predicate v)))

(def coord-bases
  "Qualifier coord → the canonical fields it qualifies. A coord is covered by
   its field's loss when the field is not written."
  {:canon/lang          #{:canon/title :canon/uniform-title :canon/note :canon/agent :canon/rights :canon/subject}
   :canon/role          #{:canon/agent :canon/date}
   :canon/relator       #{:canon/agent}
   :canon/agent-id      #{:canon/agent}
   :canon/agent-authority #{:canon/agent}
   :canon/note-kind     #{:canon/note}
   :canon/note-label    #{:canon/note}
   :canon/note-label-lang #{:canon/note}
   :canon/width         #{:canon/digital-object}
   :canon/height        #{:canon/digital-object}
   :canon/image-rights  #{:canon/digital-object}
   :canon/canvas-rights #{:canon/digital-object}
   :canon/rights-scope  #{:canon/rights}
   :canon/subject-kind        #{:canon/subject}
   :canon/subject-relation    #{:canon/subject}
   :canon/subject-scheme      #{:canon/subject}
   :canon/subject-id          #{:canon/subject}
   :canon/subject-element-id  #{:canon/subject}
   :canon/subject-source      #{:canon/subject}
   :canon/subject-subdivision #{:canon/subject}
   :canon/statement-area      #{:canon/statement}
   :canon/statement-event     #{:canon/statement}
   :canon/statement-part      #{:canon/statement}})

(defn coord
  "`predicate` when it is a qualifier coord (`coord-bases`), else nil."
  [predicate]
  (when (contains? coord-bases predicate) predicate))

(def structured-derived
  "Fields of a structured native that its importer computed rather than read
   from the source: a rank, an event's kind, an actor's responsibility, the
   element a name was read in. They are bookkeeping, not values, so the
   fidelity audit does not look for them in the output; every other string
   field of a structured value it does."
  {:ead/creator   #{:element}
   :eac/relation  #{:element}
   :lido/event    #{:index :kind}
   :lido/actor    #{:event :responsibility}
   :lido/material #{:event :role}
   :lido/subject-person #{}})

(def joined-fields
  "Fields of a structured native its importer joined from several source
   values with \"; \" (an actor's roles): each is a source value of its own,
   which an exporter may write apart (one MARC `$e` per role)."
  {:lido/actor #{:role}})

(defn structured-values
  "The source values a structured native `a` holds, as `[field value]`: each
   string field of its value but those `structured-derived` names, a joined
   field once per value it joins."
  [{:keys [predicate value]}]
  (when (model/structured-value? value)
    (for [[k v] (:value/fields value)
          :when (and (string? v) (not (str/blank? v)) (not (contains? (get structured-derived predicate) k)))
          v'    (if (contains? (get joined-fields predicate) k) (str/split v #"; ") [v])]
      [k v'])))

(defn unwritten-fields
  "The losses of an exporter that writes only the fields `written`
   (`{predicate #{field…}}`, or a function of a value's fields to the set it
   writes of them) of the structured natives of `record`: one
   `:under-specified` loss per predicate whose in-force values hold another
   source field (a type, a role, life dates…), naming them, and for those
   fields only."
  [record written edge-note]
  (for [[p fields] written
        :let [extra (->> (:assertions record)
                         (filter #(and (= p (:predicate %)) (model/structured-value? (:value %)) (model/in-force? %)))
                         (mapcat #(let [fs (:value/fields (:value %))
                                        w  (if (set? fields) fields (fields fs))]
                                    (for [[k v] fs
                                          :when (and (string? v) (not (str/blank? v)) (not (contains? (get structured-derived p) k))
                                                     (not (contains? w k)))]
                                      k)))
                         distinct sort)]
        :when (seq extra)]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field p :fields extra
              :message (str (pr-str p) ": " (str/join ", " (map name extra)) " not written " edge-note)})))

(defn twin-text
  "A string as a twin's value is compared: whitespace collapsed, none of any kind at its edges, and without
   the ISBD punctuation and brackets that end or wrap a heading, nor the parenthesis
   it opens and does not close."
  [s]
  (-> (or (tx/strip-space (str s)) "") (str/replace #"^\(([^()]+)$" "$1") (str/replace #"[\[\]]" "") (str/replace #"(?<![\s:;,/=])[\s:;,/=]+$" "") (str/replace #"\s+" " ") str/trim))

(defn source-keys
  "The source places fact `a` was read from: each evidence's fragment, or,
   for an evidence that names none (a DC or MODS element), the selector of
   the element read, which is relative to the record's root. Two facts of
   one record with a key in common were read from the same source field
   (ADR 0094)."
  [a]
  (into #{} (keep (fn [e] (or (some->> (:fragment e) (vector :fragment))
                              (some->> (:selector e) (vector :selector)))))
        (model/evidence-of a)))

(defn- all-keys
  "Every source place fact `a` was read from: its evidences' fragments and
   selectors both (a MODS subject is read into a fragment its native heading
   does not name), or, of a fact no evidence locates (a IIIF label), one place
   for all such."
  [a]
  (or (not-empty (into #{} (mapcat #(keep (fn [k] (when-let [v (k %)] [k v])) [:fragment :selector])) (model/evidence-of a)))
      #{::unlocated}))

(defn fact-text
  "The text a canonical fact holds: its string, or the authority number of an
   element of a subject; nil for any other."
  [{:keys [predicate value]}]
  (cond (string? value) value (= :canon/subject-element-id predicate) (get-in value [:value/fields :id])))

(defn twins
  "A function of a native string fact of `record` to the canonical facts
   that write its value: those `written?` accepts, read from the same source
   field (`source-keys`) into a field the native is lifted to
   (`native-targets`), of the same value, or holding it as a word for a
   native joined with others (`combined-natives`) (ADR 0092). The native's
   value is compared as `text` gives it, by default whole: a BnF coded date
   (`+* 1601......- 1700......+:XVIIe siècle:`) says more than its label,
   which alone does not write it. `keys-of` gives the places a fact was read
   from."
  [record written? & [text keys-of]]
  (let [text    (or text survey-text)
        keys-of (or keys-of source-keys)
        by-frag (reduce (fn [m a] (reduce #(update %1 %2 (fnil conj []) a) m (keys-of a)))
                        {} (filter #(and (= "canon" (namespace (:predicate %))) (fact-text %) (written? %))
                                   (:assertions record)))]
    (fn [{:keys [predicate value] :as a}]
      (when-let [to-fields (and (string? value) (native-targets predicate))]
        (let [v (twin-text (text predicate value))
              word (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote v) "(?![\\p{L}\\p{N}])"))]
          (distinct
           (filter (fn [c]
                     (and (contains? to-fields (:predicate c))
                          (let [w (twin-text (fact-text c))]
                            (or (= w v) (and (contains? combined-natives predicate) (re-find word w))))))
                   (mapcat by-frag (keys-of a)))))))))

(defn written-through-twin
  "A predicate on `record`'s native string facts: true when the fact's
   value is written through a canonical twin (`twins`) that `written?`
   accepts (ADR 0092)."
  [record written?]
  (let [of (twins record written?)]
    (fn [a] (boolean (seq (of a))))))

(defn through-fragments
  "`written?` extended to a reference to a fragment (a DC or MODS title,
   the record pointing at the fragment that holds it): written when every
   value of the same field on the fragment is (ADR 0094)."
  [record written?]
  (let [by (group-by (juxt :subject :predicate) (:assertions record))]
    (fn [a]
      (or (written? a)
          (boolean
           (when (model/reference-value? (:value a))
             (let [vs (get by [(:value/target (:value a)) (:predicate a)])]
               (and (seq vs) (every? #(and (not (model/reference-value? (:value %))) (written? %)) vs)))))))))

(defn derived?
  "True when assertion `a` was derived by an inference or repair pass rather
   than read from the source or mapped from it."
  [a]
  (contains? #{:infer :repair} (get-in a [:provenance :pass])))

(defn- expressed? [written own-ns p]
  (cond
    (contains? written p)            true
    (= own-ns (namespace p))         true
    (contains? coord-bases p)        (not-any? written (coord-bases p))
    (contains? native-targets p)     (boolean (some written (native-targets p)))
    :else                            false))

(defn- squashed [s] (str/trim (str/replace (str s) #"\s+" " ")))

(defn- unlifted
  "One `:dropped` loss, naming its value, per native value a spoke reads
   (`native-targets`) that no canonical field of `record` holds, when the
   predicate itself is not reported (`expressed?`): a condition left it out
   (`conditional-natives`), or its field has not the subfield it is joined to (a
   name's `$b` with no `$a`, a subject's subdivision with no heading). One its
   reader already said it left out (an import loss of that value) is not said
   again, nor one a part of a statement holds, whose own losses say what of it is
   not written (`statement-export/losses`)."
  [record written own-ns target]
  (let [live   (remove model/out-of-force? (:assertions record))
        canon  (into #{} (for [a live
                               :let [v (case (:predicate a)
                                         :canon/subject-element-id (get-in a [:value :value/fields :id])
                                         :canon/statement-part     (get-in a [:value :value/fields :text])
                                         (:value a))]
                               :when (and (= "canon" (namespace (:predicate a))) (string? v))
                               k (source-keys a)]
                           [(:predicate a) k (squashed v)]))
        ;; a joined native is held by a canonical value read from its field
        by-key (into #{} (for [a live :when (and (= "canon" (namespace (:predicate a))) (string? (:value a)))
                               k (source-keys a)]
                           [(:predicate a) k]))
        of     (twins record (constantly true) native-text)
        said   (into #{} (comp (filter #(= :import (dx/loss-edge %))) (map (juxt dx/loss-source-field #(get-in % [:detail :loss/value]))))
                     (dx/losses (:diagnostics record)))
        held?  (fn [a p v]
                 (cond
                   ;; a code of no known meaning
                   (contains? coded-terms/natives p)
                   (some? (coded-terms/native-term p v))
                   ;; a fact that cites no place of its source: its subject's
                   (empty? (source-keys a))
                   (some #(and (= (:subject a) (:subject %)) (= v (:value %)) (contains? (native-targets p) (:predicate %))) live)
                   ;; what a name read from its field leaves out of it, the
                   ;; audit is to see
                   (contains? combined-natives p)
                   (or (some (fn [f] (some #(contains? by-key [f %]) (source-keys a))) (native-targets p))
                       (and (not (contains? conditional-natives p)) (or (some #{:canon/statement-part} (native-targets p)) (said [p (str/trim v)]))))
                   (not (contains? conditional-natives p))
                   (or (some #{:canon/statement-part} (native-targets p)) (seq (of a)) (said [p (str/trim v)]))
                   ;; read from that very field: the same value in another
                   ;; field (one authority number of two headings) is not it
                   :else
                   (some (fn [f] (some #(contains? canon [f % (squashed v)]) (source-keys a))) (native-targets p))))]
    (for [a live
          :let [p (:predicate a) v (:value a)]
          :when (and (contains? native-targets p) (string? v) (not (str/blank? v)) (not (derived? a))
                     (expressed? written own-ns p)
                     (not (held? a p v)))]
      (ledger/about
       (dx/loss {:category     :dropped
                 :subject      (:id record)
                 :edge         :export
                 :source-field p
                 :value        v
                 :cause        :unimplemented
                 :message      (str (pr-str p) " " (pr-str v) " is on no canonical field ("
                                    (if (tx/unnamed? v) "it says that no name is known" "its field does not meet the condition it is read under")
                                    "): not written by the " target " export")})
       [(ledger/fact a)]))))

(defn unexpressed
  "One `:dropped` export loss per distinct predicate of `record` with a literal
   (non-reference), non-derived value the export does not write. `written` is the
   set of canonical fields and coords the export writes; `own-ns` (optional)
   names the target's own native namespace, whose fields the exporter accounts
   for itself. `target` names the format in the message. A loss names the
   predicate; of an element's authority number, the field of the source
   (`subjects/element-id-field`). Plus one loss per
   value a conditional mapping did not lift (`unlifted`), whatever its
   namespace."
  ([record written target] (unexpressed record written nil target))
  ([record written own-ns target]
   (concat
    (let [literals (->> (:assertions record)
                        (remove #(model/reference-value? (:value %)))
                        (remove derived?))
          facts    (group-by :predicate literals)]
      (for [p (->> literals
                   (map :predicate)
                   distinct
                   (remove #(= :canon/loss-marker %))
                   (remove #(expressed? written own-ns %)))
            [field as] (group-by #(if (= :canon/subject-element-id p) (subjects/element-id-field record %) p) (facts p))]
        (ledger/about
         (dx/loss {:category     :dropped
                   :subject      (:id record)
                   :edge         :export
                   :source-field field
                   :cause        :unimplemented
                   :message      (str (pr-str p) " is not written by the " target " export")})
         (map ledger/fact as))))
    ;; a native lifted only under a condition: the values it left out
    (unlifted record written own-ns target))))

(defn provider-losses
  "One `:dropped` export loss per provider of a digital surrogate (`:canon/role
   :provider`): DC, MODS and MARC21 have no agent element that does not state a
   role in the work, so it is not written."
  [record target]
  (for [[nm os] (qualified/by-value (filter #(= :provider (:canon/role %)) (qualified/occurrences record :canon/agent [:canon/role])))]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/agent :value nm
               :cause :inexpressible
               :message (str "the provider " (pr-str nm) " of the digital surrogate has no " target
                             " element that does not state a role in the work; not written")})
     (map #(vector (qualified/subject %) :canon/agent nm) os))))

(defn occurrence-losses
  "One `:ambiguity-collapsed` export loss per name and role the source gives
   more often than the canonical floor holds it: two
   identical `dc:creator` \"Martin, Jean\" are two occurrences (two local
   agents, two Linked Art actors) but one floor value, so a floor export
   (DC, MODS, MARC21) writes one name. A name the floor does not carry at
   all is another loss's (`unexpressed`)."
  [record target]
  (let [floor (frequencies (for [{:keys [value coord]} (qualified/values record :canon/agent :canon/role)] [value coord]))
        occs  (frequencies (for [m (mentions/mentions record) :when (= :agent (:type m))] [(:name m) (:responsibility m)]))]
    (for [[[nm role :as k] n] (sort-by (comp model/printed key) occs)
          :let [f (get floor k 0)]
          :when (and (pos? f) (< f n))]
      (dx/loss {:category :ambiguity-collapsed :subject (:id record) :edge :export :source-field :canon/agent
                :cause :unimplemented
                :message (str n " occurrences of " (pr-str nm) (when role (str " (" (name role) ")"))
                              " are " f " value of the canonical floor: " target " writes the name " f " time(s)")}))))

(defn date-event-losses
  "One `:under-specified` loss per date of a stated event (`:canon/role`, ADR
   0120; a publication, of no role; the creation, ADR 0128) `target` writes
   as a plain date of no event (Dublin Core's `dc:date`), having no event to
   say it of. A date of no stated event (`:unspecified`) loses nothing there."
  [record target]
  (for [{v :value e :coord} (distinct (qualified/values record :canon/date :canon/role))
        :when (not= :unspecified e)]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/date
              :value v :aspect :qualifier :cause :inexpressible
              :message (str (pr-str v) " dates a " (if e (name e) "publication") ": " target
                            " has no event to say it of, and writes a date of none")})))

(defn role-losses
  "One `:under-specified` loss per name `target` writes in another role
   than its field's (`agents/written-role`, ADR 0119, 0153): a creator whose
   coded functions do not make it an author, written a contributor."
  [record target]
  (let [os (for [o (agents/occurrences record) :let [w (agents/written-role o)] :when (and w (not= w (:role o)))]
             [[(:name o) (:role o) w] [(agents/subject o) :canon/agent (:name o)]])
        by (group-by first os)]
    (for [[nm role w :as k] (distinct (map first os))]
      (ledger/about
       (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/agent
                 :value nm :aspect :qualifier :cause :inexpressible
                 :message (str (pr-str nm) " is a " (name role) " by its field, but no function the record codes for it makes it an author: "
                               target " writes it as a " (name w))})
       (map second (by k))))))

(defn copy-agent-losses
  "One `:dropped` loss per agent `target` does not write because its every
   function is one of a copy (`agents/written?`): a former owner, a donor, a
   binder made nothing of the resource; and one per native value its name was
   read from."
  [record target]
  (let [off   (remove agents/written? (agents/occurrences record))
        names (into #{} (map :name) off)
        live  (when (seq names) (filter #(and (string? (:value %)) (not (model/out-of-force? %))) (:assertions record)))
        told  (into #{} (comp (filter agents/written?) (map :name)) (agents/occurrences record))
        theirs (into #{} (map agents/subject) off)
        keys  (into #{} (mapcat source-keys) (filter #(and (= :canon/agent (:predicate %)) (names (:value %)) (not (told (:value %)))) live))
        loss  (fn [p v message] (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
                                          :value v :aspect :value :cause :inexpressible :message message}))]
    (concat
     (for [nm names]
       (ledger/about (loss :canon/agent nm (str (pr-str nm) " did something to one copy, by every function the record codes for it: "
                                                target " describes the resource, and does not name it"))
                     (for [a live :when (and (= :canon/agent (:predicate a)) (= nm (:value a)) (theirs (:subject a)))] (ledger/fact a))))
     (for [{p :predicate v :value :as a} live
           :when (and (contains? (native-targets p) :canon/agent) (some keys (source-keys a)))]
       (ledger/about (loss p v (str (pr-str p) " " (pr-str v) " names an agent of one copy, which " target " does not name"))
                     [(ledger/fact a)])))))

(defn scope-losses
  "One `:under-specified` loss per rights statement scoped to the digital
   surrogate written where the scope cannot be said."
  [record target]
  (for [o (qualified/occurrences record :canon/rights [:canon/rights-scope]) :when (:canon/rights-scope o)]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/rights-scope
              :value (:value o) :aspect :qualifier :cause :inexpressible
              :message (str "rights " (pr-str (:value o)) " hold for the digital surrogate only; " target " writes them as the resource's")})))

(defn complete
  "`ledger` (`palomar.ledger/ledger`) of an export of `record`, with an entry
   for each fact that has none of its own because another answers for it:

   - a coord (`coord-bases`: a language, a relator) of a value that is not
     written goes with that value: its entry has the value's losses;
   - a native field read into a canonical fact is written, or lost,
     `:through` it (`twins`);
   - a native its own reader left out of the floor, saying so of that very
     value (an import loss the record carries, ADR 0080), has that loss.

   A fact that fits none of these is left without an entry."
  [record ledger]
  (let [live    (remove #(or (model/out-of-force? %) (model/reference-value? (:value %))) (:assertions record))
        by-subj (group-by :subject live)
        coord   (fn [{:keys [subject predicate]}]
                  (when-let [bases (coord-bases predicate)]
                    (let [es (map (comp ledger ledger/fact) (filter #(contains? bases (:predicate %)) (by-subj subject)))]
                      (when (and (seq es) (every? #(and (seq (:losses %)) (empty? (:at %))) es))
                        {:losses (vec (distinct (mapcat :losses es)))}))))
        ;; a heading's BnF coded value is read into the floor as its label
        of      (twins record (constantly true) native-text all-keys)
        carried (group-by (juxt dx/loss-source-field #(get-in % [:detail :loss/value]))
                          (filter #(= :import (dx/loss-edge %)) (dx/losses (:diagnostics record))))]
    (reduce (fn [m a]
              (let [f (ledger/fact a)]
                (if (contains? m f)
                  m
                  (if-let [e (or (coord a)
                                 (when-let [ts (seq (of a))] {:through (mapv ledger/fact ts)})
                                 (when-let [ls (carried [(:predicate a) (:value a)])] {:losses (vec ls)}))]
                    (assoc m f e)
                    m))))
            ledger live)))
