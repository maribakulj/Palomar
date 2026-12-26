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
            [palomar.mentions :as mentions]
            [palomar.plugins.agent-ids :as agent-ids]
            [palomar.plugins.agents :as agents]
            [palomar.model :as model]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.subjects :as subjects]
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
   :canon/subject-source      #{:canon/subject}
   :canon/subject-subdivision #{:canon/subject}})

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
  "A string as a twin's value is compared: whitespace collapsed, and without
   the ISBD punctuation and brackets that end or wrap a heading."
  [s]
  (-> (str s) (str/replace #"[\[\]]" "") (str/replace #"[\s:;,/=]+$" "") (str/replace #"\s+" " ") str/trim))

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

(defn written-through-twin
  "A predicate on `record`'s native string facts: true when the fact's
   value is written through its canonical twin, a fact `written?` accepts
   that was read from the same source field (`source-keys`) into a field the native is
   lifted to (`native-targets`), of the same value, or holding it as a
   word for a native joined with others (`combined-natives`) (ADR 0092)."
  [record written?]
  (let [by-frag (reduce (fn [m a] (reduce #(update %1 %2 (fnil conj []) a) m (source-keys a)))
                        {} (filter #(and (= "canon" (namespace (:predicate %))) (string? (:value %)) (written? %))
                                   (:assertions record)))]
    (fn [{:keys [predicate value] :as a}]
      (boolean
       (when-let [to-fields (and (string? value) (native-targets predicate))]
         (let [v (twin-text value)
               word (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote v) "(?![\\p{L}\\p{N}])"))]
           (some (fn [c]
                   (and (contains? to-fields (:predicate c))
                        (let [w (twin-text (:value c))]
                          (or (= w v) (and (contains? combined-natives predicate) (re-find word w))))))
                 (mapcat by-frag (source-keys a)))))))))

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

(defn- unlifted
  "One `:dropped` loss, naming its value, per value of a conditional native
   (`conditional-natives`) that no canonical field of `record` holds (the
   condition left it out), when the predicate itself is not reported
   (`expressed?`): the value is not written."
  [record written own-ns target]
  (let [live   (remove model/out-of-force? (:assertions record))
        canon  (into #{} (keep #(when (string? (:value %)) [(:predicate %) (str/trim (:value %))])) live)
        ;; a joined native is held by a canonical value read from its field
        by-key (into #{} (for [a live :when (and (= "canon" (namespace (:predicate a))) (string? (:value a)))
                               k (source-keys a)]
                           [(:predicate a) k]))
        held?  (fn [a p v]
                 (if (contains? combined-natives p)
                   (some (fn [f] (some #(contains? by-key [f %]) (source-keys a))) (native-targets p))
                   (some #(contains? canon [% (str/trim v)]) (native-targets p))))]
    (for [a live
          :let [p (:predicate a) v (:value a)]
          :when (and (contains? conditional-natives p) (string? v) (not (str/blank? v)) (not (derived? a))
                     (expressed? written own-ns p)
                     (not (held? a p v)))]
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :export
                :source-field p
                :value        v
                :cause        :unimplemented
                :message      (str (pr-str p) " " (pr-str v) " is on no canonical field (its mapping's condition left it out): not written by the " target " export")}))))

(defn unexpressed
  "One `:dropped` export loss per distinct predicate of `record` with a literal
   (non-reference), non-derived value the export does not write. `written` is the
   set of canonical fields and coords the export writes; `own-ns` (optional)
   names the target's own native namespace, whose fields the exporter accounts
   for itself. `target` names the format in the message. Plus one loss per
   value a conditional mapping did not lift (`unlifted`), whatever its
   namespace."
  ([record written target] (unexpressed record written nil target))
  ([record written own-ns target]
   (concat
    (for [p (->> (:assertions record)
                 (remove #(model/reference-value? (:value %)))
                 (remove derived?)
                 (map :predicate)
                 distinct
                 (remove #(= :canon/loss-marker %))
                 (remove #(expressed? written own-ns %)))]
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :export
                :source-field p
                :cause        :unimplemented
                :message      (str (pr-str p) " is not written by the " target " export")}))
    ;; a native lifted only under a condition: the values it left out
    (unlifted record written own-ns target))))

(defn provider-losses
  "One `:dropped` export loss per provider of a digital surrogate (`:canon/role
   :provider`): DC, MODS and MARC21 have no agent element that does not state a
   role in the work, so it is not written."
  [record target]
  (for [nm (distinct (keep #(when (= :provider (:coord %)) (:value %)) (qualified/values record :canon/agent :canon/role)))]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/agent :value nm
              :cause :inexpressible
              :message (str "the provider " (pr-str nm) " of the digital surrogate has no " target
                            " element that does not state a role in the work; not written")})))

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
    (for [[[nm role :as k] n] (sort-by (comp pr-str key) occs)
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
   than its field's (`agents/written-role`, ADR 0119): a creator whose
   coded functions do not assert it created, written a contributor."
  [record target]
  (for [[nm role w] (distinct (for [o (agents/occurrences record)
                                    :let [w (agents/written-role o)]
                                    :when (not= w (:role o))]
                                [(:name o) (:role o) w]))]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/agent
              :value nm :aspect :qualifier :cause :inexpressible
              :message (str (pr-str nm) " is a " (name role) " by its field, but no function the record codes for it says it made the content: "
                            target " writes it as a " (name w))})))

(defn scope-losses
  "One `:under-specified` loss per rights statement scoped to the digital
   surrogate written where the scope cannot be said."
  [record target]
  (for [o (qualified/occurrences record :canon/rights [:canon/rights-scope]) :when (:canon/rights-scope o)]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/rights-scope
              :value (:value o) :aspect :qualifier :cause :inexpressible
              :message (str "rights " (pr-str (:value o)) " hold for the digital surrogate only; " target " writes them as the resource's")})))
