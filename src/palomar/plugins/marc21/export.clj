(ns palomar.plugins.marc21.export
  "Canonical -> MARC 21 (MARCXML) exporter, the reverse of
   `palomar.plugins.marc21`, and the account of what it does not carry.

   A record is written from the canonical floor:

   - its leader, 008, 041 and 044 from what its source codes
     (`palomar.plugins.marc21.coded`); a record whose type or level no source
     code tells is not written (ADR 0195, 0196);
   - its description (245, 250, 254 to 256, 260, 264, 300, 362, 490) from the
     statements of its source (`palomar.plugins.marc21.description`, ADR
     0197), a MARC 21 source's fields as they are;
   - its agents, notes, subjects, numbers, rights and digital objects from
     their own canonical fields, here. A title, a date or a publisher that a
     statement writes is not written again.

   Agents follow their `:canon/role`: the first creator is the 1XX main
   entry, other creators and contributors are 7XX added entries, a publisher
   no statement holds is an imprint's `$b`. Each is written in the field of
   its kind (100/700, 110/710, 111/711), by the occurrence it was read from
   (`heading`). A role-less agent counts as a creator, as in the Work key, so
   a record that keyed a Work still keys it after a MARC round trip.

   An indicator is the source's, or what the field itself establishes, never
   guessed (ADR 0124, 0132); one MARC 21 does not define is declared.

   The losses (ADR 0015) are of two edges: on import, every native field the
   floor does not carry; on export, what the floor holds and MARC 21 does not
   say. Each names the facts it accounts for (`palomar.ledger`, ADR 0168).

   Output is a `<record>` string in the MARC21slim namespace, re-importable
   through `palomar.plugins.marc21`; its control fields, its persistent
   identifier and its 040 are `palomar.plugins.marc21.source`'s. Kept out of the plugin `:exporter` slot
   to avoid a require cycle."
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.isni :as isni]
            [palomar.ledger :as ledger]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agent-ids :as agent-ids]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.asides :as asides]
            [palomar.plugins.content :as content]
            [palomar.plugins.credits :as credits]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.marc21 :as marc21]
            [palomar.plugins.marc21.coded :as coded]
            [palomar.plugins.marc21.description :as description]
            [palomar.plugins.marc21.fields :as f :refer [field piece]]
            [palomar.plugins.marc21.indicators :as ind]
            [palomar.plugins.marc21.names :as names]
            [palomar.plugins.marc21.source :as source]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.marcxml :as marcxml]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.transforms :as tx]
            [palomar.text :as text]))

(def canon->marc
  "Ordered canonical→MARC `[predicate tag subfield]`: the field of a value
   that neither a statement nor the field's own rule (the function named
   beside it) places elsewhere."
  [[:canon/title          "245" "a"]    ; see `title-fields`
   [:canon/uniform-title  "240" "a"]
   [:canon/agent          "700" "a"]    ; per :canon/role, see `agent-fields`
   [:canon/date           "260" "c"]    ; per :canon/role, see `date-fields`
   [:canon/identifier     "024" "a"]    ; by its kind, see `identifier-fields`
   [:canon/digital-object "856" "u"]
   [:canon/note           "500" "a"]    ; per :canon/note-kind, see `note-fields`
   [:canon/rights         "540" "a"]])  ; a URI in $u, see `rights-fields`

(defn- literals
  "The `:canon/*` string assertions of `record` on canonical `pred`, in
   order, `[value facts]` for each: a value and the fact it is."
  [record pred]
  (for [a (:assertions record) :when (and (= pred (:predicate a)) (string? (:value a)))]
    [(:value a) [(ledger/fact a)]]))

;; --- fields: what is written, and the facts it writes ------------------------
;;
;; A field and its pieces are `palomar.plugins.marc21.fields`'. An indicator
;; left nil is the tag's fixed one (`indicators`), else blank.

(defn- merge-same
  "`fields` without the ones that say what an earlier one says: the one
   written writes the facts of both."
  [fields]
  (let [said (fn [f] (update f :subfields (partial mapv #(dissoc % :facts))))
        same (group-by said fields)]
    (for [k (distinct (map said fields)) :let [fs (same k)]]
      (assoc (first fs) :subfields
             (apply mapv (fn [& ps] (assoc (first ps) :facts (vec (distinct (mapcat :facts ps))))) (map :subfields fs))))))

(defn- in-groups
  "`[key xs]` of `xs` grouped by `f`, in the order the keys first come."
  [f xs]
  (let [g (group-by f xs)] (for [k (distinct (map f xs))] [k (g k)])))

(defn- marc-relator?
  "True when relator `code` is a MARC21 relator code (three letters), not one
   of another scheme (`unimarc:330`, ADR 0071)."
  [code]
  (boolean (re-matches #"[a-z]{3}" code)))

(defn- address
  "The URI a `$1` holds for the identifier `v` of an agent: itself when it is one,
   the address of a valid ISNI (`isni/iri`); nil for any other."
  [v]
  (if (re-matches #"(?i)https?://\S+" v) v (isni/iri v)))

(defn- unlisted-function
  "The name of the function of code `c` of a UNIMARC or INTERMARC source that no
   MARC relator is known for (`credits/function-label`), or nil."
  [c]
  (when (re-find #"^(unimarc|intermarc):" (str c)) (credits/function-label c)))

(defn- relator-subfields
  "The `$4` of each MARC21 relator agent occurrence `o` attests
   (`:canon/relator`), then its authority records in `$0`, as its source writes
   them (ADR 0110), and its URIs and the addresses of its ISNIs in `$1`
   (`address`), the number of a UNIMARC or
   an INTERMARC one after the code of its organization
   (`source/authority-number`)."
  [record o]
  (let [s (agents/subject o)]
    (vec (concat (for [c (:relators o) :let [label (unlisted-function c)] :when label] (piece :relator-term label [[s :canon/relator c]]))
                 (for [c (:relators o) :when (marc-relator? c)] (piece "4" c [[s :canon/relator c]]))
                 (for [v (:authorities o) :let [n (source/authority-number record v)] :when n] (piece "0" n [[s :canon/agent-authority v]]))
                 (for [[u vs] (in-groups address (:ids o)) :when u] (piece "1" u (for [v vs] [s :canon/agent-id v])))))))

(defn- repeat-relators
  "The subfields a 7XX that repeats the main entry's name `nm` carries after
   its `$a`, so the two fields say which is which: from a
   MARC21 source, the `$e` of the occurrence it is (`palomar.mentions`, the
   one read from the same field: a name may have several added entries, each
   with its function);
   then the `$4` of each relator occurrence `o` attests. With neither, none:
   the tag says which is which, and a `$e` naming the floor's role would come
   back as a relator no source attests."
  [record nm role o]
  (let [own (into #{} (for [a (:assertions record)
                            :when (and (= (agents/subject o) (:subject a)) (= :canon/agent (:predicate a)))
                            e (model/evidence-of a) :when (:fragment e)]
                        (:fragment e)))
        m  (some #(when (and (= :agent (:type %)) (= nm (:name %)) (= role (:responsibility %))
                             (some (comp own :fragment) (get-in % [:source :evidence])))
                    %)
                 (mentions/mentions record))
        sf (get-in m [:source :subfields])
        es (when (and m (= :marc21 (get-in m [:source :format])))
             (for [[c v] sf :when (and (= (if (#{"111" "711"} (get-in m [:source :field])) "j" "e") c) (not (str/blank? v)))]
               ;; the term of a function whose code is the relator's
               (piece :relator-term (str/trim v) (or (seq (map #(vector (agents/subject o) :canon/relator %) (:relators o)))
                                                     [[(agents/subject o) :canon/agent nm]]))))
        rs (relator-subfields record o)]
    (vec (concat es rs))))

(def ^:private group-parts
  "Per field of a MARC 21 source, the subfields of a group's name that follow
   its entry element (`$a`): its subordinate units, and a meeting's number, date and
   place."
  {"110" #{"b"} "710" #{"b"} "111" #{"q" "e" "n" "d" "c"} "711" #{"q" "e" "n" "d" "c"}})

(def ^:private body-qualifiers
  "Per format of the BnF, the subfields that qualify the name of a body, `:name`,
   and the number, date and place of a meeting by their MARC 21 code."
  {:intermarc {:name #{"c" "q"} "i" "n" "d" "d" "l" "c"}
   :unimarc   {:name #{"c"} "d" "n" "f" "d" "e" "c"}})

(def ^:private person-parts
  "Per source format, how a person's heading is written in MARC 21: the
   subfields joined in its `$a` (the entry element and, for INTERMARC and
   UNIMARC, the forename), and the subfields written as its numeration
   (`$b`), titles (`$c`) and dates (`$d`), by their source codes (ADR 0147,
   0249)."
  {:marc21    {:a ["a"] "b" "b" "c" "c"}
   :intermarc {:a ["a" "m"] "h" "b" "e" "c" "d" "d"}
   :unimarc   {:a ["a" "b"] "d" "b" "c" "c" "f" "d"}})

(defn- punctuated
  "The parts `[code value source-code …]` of a person's heading, in the order
   MARC 21 has them (`$a $b $c $d`), each ended by the comma that stands before
   a title or dates; none before one in parentheses (`Thomas $c (Anglo-Norman
   poet)`), nor before a numeration, of source code `numeration`, that is an
   addition to the name (`Le Blond, Jean $c II`)."
  [numeration parts]
  (let [ps (sort-by first parts)]
    (map (fn [[c v & more] [nxt said from]]
           (into [c (if (and (#{"c" "d"} nxt) (not= numeration from) (not (str/ends-with? v ",")) (not (str/starts-with? (str said) "("))) (str v ",") v)] more))
         ps (concat (rest ps) [nil]))))

(defn- words [s] (re-seq #"[\p{L}\p{N}]+" (text/norm (str s))))

(defn- gives?
  "Whether a heading of entry element `a` and source subfields `sfs` is that of the
   name `nm`: it begins it, and every word of it is in them. A name a curator
   corrected is not."
  [sfs a nm]
  (let [as (words a) ns (words nm)]
    (boolean (and a (= as (take (count as) ns)) (every? (into #{} (mapcat (comp words second)) sfs) ns)))))

(defn- body-parts
  "The parts `[code value]` of a body's heading from the subfields `sfs` of a BnF
   source: its entry element in `$a`, each unit in `$b` after a full stop, and what
   qualifies either in parentheses after it. The number, date and place of a
   meeting (`meeting?`), of its own name or of a body's, are in `$n`, `$d` and `$c`, in one pair of
   parentheses: `$n (13 : $d 2008 : $c Marseille, France)`; for a body that is no
   meeting they qualify it as the rest does."
  [fmt meeting? sfs]
  (let [spec  (body-qualifiers fmt)
        kind  (fn [c] (cond (#{"a" "b"} c) :name (and meeting? (string? (spec c))) :event (or ((:name spec) c) (spec c)) :qualifier))
        ;; a source may open a parenthesis it does not close
        bare  (fn [v] (let [v (str/trim v)] (cond-> v (and (str/starts-with? v "(") (not (str/includes? v ")"))) (subs 1))))
        runs  (partition-by first (for [[c v] sfs :let [k (kind c)] :when (and k (not (str/blank? v)))] [(if (= :name k) [k c v] k) c v]))
        built (reduce (fn [out [[k c] :as run]]
                        (let [vs (map (comp bare #(nth % 2)) run)]
                          (cond
                            (= :qualifier k) (update-in out [(dec (count out)) 1] str " (" (str/join " ; " vs) ")")
                            (= :event k)     (into out (let [n (count run)]
                                                         (map-indexed (fn [i [[_ c] v]] [(spec c) (str (when (zero? i) "(") v (if (= i (dec n)) ")" " :"))]) (map vector run vs))))
                            :else            (conj (cond-> out (seq out) (update-in [(dec (count out)) 1] #(if (str/ends-with? % ".") % (str % "."))))
                                                   [(if (= "a" c) "a" "b") (first vs)]))))
                      [] (drop-while #(= :qualifier (ffirst %)) runs))]
    built))

(defn- person-heading
  "The parts `[code value source-code]` of a person's heading from its source
   subfields `sfs` (`person-parts`), its `$a` the first, when they give the name
   `nm` the floor holds (`gives?`); else the name whole in `$a`."
  [fmt sfs nm]
  (let [{a-codes :a :as spec} (get person-parts fmt)
        a (when spec (mentions/heading sfs a-codes))]
    (if-not (gives? sfs a nm)
      [["a" nm]]
      (let [;; MARC 21 writes a numeration (`$b`) only in a forename heading:
            ;; after a surname and its forenames it is an addition (`$c`)
            surname? (names/surname? fmt sfs)
            parts    (cons ["a" a] (for [[c v] sfs :let [to (get spec c) to (if (and surname? (= "b" to)) "c" to)]
                                         :when (and (string? to) (not (str/blank? v)))]
                                     [to (str/trim v) c v]))]
        ;; a MARC 21 source's has its own order and punctuation
        (if (= :marc21 fmt) parts (punctuated (some (fn [[c to]] (when (= "b" to) c)) spec) parts))))))

(defn- heading-context
  "What `heading` reads of `record` for each of its agents: the locator of each
   fragment (`:frags`), and the `[subject name]` of each name a curator gave in
   place of its source's (`:curated`)."
  [record]
  {:frags   (into {} (map (juxt :id :locator)) (:fragments record))
   :curated (into #{} (keep #(when (and (= :canon/agent (:predicate %)) (= :curate/supersede (get-in % [:provenance :rule]))) [(:subject %) (:value %)])) (:assertions record))})

(defn- heading
  "How agent `o` is written, by the occurrence it was read from
   (`m`, `palomar.mentions`), as `{:tag :ind1 :parts}` for the main entry
   (`main?`) or an added entry, `:parts` its subfields, the name's first: a
   person's or a family's name a 100/700, a corporate body's a 110/710, its
   entry element in `$a` and its subordinate units in `$b`, with what qualifies them
   (`body-parts`), a meeting's (`meeting?`, `mentions/meeting?`) a 111/711; one entered
   under a body (`mentions/meeting-of-a-body?`) is that body's. The first
   indicator, the form of the name, is a MARC 21 source's own, else the one the
   source's heading establishes (`names/form`, ADR 0248); a name its source
   does not give (`gives?`) is whole in `$a`. A body's name of no
   established form is a 720 of its kind (`:unformed?`): none is guessed (ADR
   0159). An agent no occurrence states the kind of (a MARC21 720, ADR 0106) is
   a 720 of no kind, and never the main entry (ADR 0116)."
  [record {:keys [frags curated]} m meeting? main? {nm :name :as o}]
  (let [fixed? (contains? curated [(agents/subject o) nm])
        fmt   (get-in m [:source :format])
        src   (get-in m [:source :field])
        sfs   (get-in m [:source :subfields])
        loc   (some-> (get-in m [:source :evidence]) first :fragment frags)
        ind1  (if (= :marc21 fmt)
                (let [i (str (:ind1 loc))] (when (re-matches #"[0-9]" i) i))
                (names/form record (:kind m) loc))
        unformed? (and (nil? ind1) (not= :marc21 fmt) (#{:person :person-or-family :group} (:kind m)))
        part  (get group-parts src)]
    (cond
      ;; a MARC 21 source's uncontrolled name stays one: its first
      ;; indicator says its kind, not its form
      (and (= :marc21 fmt) (= "720" src)) {:tag "720" :ind1 (if (#{"1" "2"} (str (:ind1 loc))) (str (:ind1 loc)) " ") :parts [["a" nm]]}
      ;; the form of the name is not stated: an uncontrolled name of its kind
      unformed? {:tag "720" :ind1 (if (= :group (:kind m)) "2" "1") :parts [["a" nm]] :unformed? true}
      :else
      (case (:kind m)
        :group  (let [a   (some (fn [[c v]] (when (= "a" c) v)) sfs)
                      tag (if meeting? (if main? "111" "711") (if main? "110" "710"))]
                  {:tag   tag
                   :ind1  ind1
                   ;; a MARC 21 meeting's `$q` and `$e` keep their codes
                   ;; (ADR 0164), and its number, date and place, `$n $d
                   ;; $c`, which its heading holds and its `$0` names
                   ;; with it (ADR 0167)
                   :parts (cond
                            (or fixed? (not (gives? sfs a nm))) [["a" nm]]
                            (= :marc21 fmt) (cons ["a" a] (for [[c v] sfs :when (contains? part c)] (if meeting? [c v c v] ["b" v])))
                            :else           (body-parts fmt (or meeting? (mentions/meeting-of-a-body? m)) sfs))})
        ;; a person's numeration, titles and dates in their own subfields
        ;; (ADR 0147, 0249)
        :family (if (= :marc21 fmt)
                  {:tag (if main? "100" "700") :ind1 "3" :parts [["a" nm]]}
                  {:tag (if main? "100" "700") :ind1 "3" :parts (person-heading fmt sfs nm)})
        (:person :person-or-family) {:tag (if main? "100" "700") :ind1 ind1 :parts (person-heading fmt sfs nm)}
        {:tag "720" :ind1 " " :parts [["a" nm]]}))))

(defn- unformed-agents
  "Each of `record`'s agent occurrences written as a 720 because no source
   states the form of the name (`heading`, ADR 0159): a name twice, when two
   of its occurrences are, since a loss of a role accounts for one fact of
   it (ADR 0089)."
  [record]
  (let [ctx   (heading-context record)
        of    (mentions/mention-finder record)]
    (for [o (agents/occurrences record)
          :let [m (of o)]
          :when (and m (:unformed? (heading record ctx m (mentions/meeting? record m) false o)))]
      o)))

(declare publication-field)

(defn- of-copy
  "The agents of one copy `record`, of a BnF format, names
   (`asides/copy-agents`). A MARC 21 record's are written in the field it gives
   them, whose function says it."
  [record]
  (when (#{:intermarc :unimarc} (f/source-format record)) (asides/copy-agents record)))

(defn- resource-agents
  "`record`'s agent occurrences (`agents/occurrences`) but those of one copy
   (`of-copy`), which have fields of their own."
  [record]
  (let [fs    (into #{} (map :fragment) (of-copy record))
        copy? (into #{} (for [a (:assertions record) :when (and (= :canon/agent (:predicate a)) (some (comp fs :fragment) (model/evidence-of a)))] (:subject a)))]
    (remove (comp copy? agents/subject) (agents/occurrences record))))

(defn- main-creator
  "The name of the main entry of `record`: its first creator, one of a copy none."
  [record]
  (some #(when (= :creator (:role %)) (:name %)) (resource-agents record)))

(defn- copy-agent-fields
  "An added entry for each agent of one copy of the resource (`of-copy`): its
   heading, its function, by its MARC relator (`asides/copy-relators`) or its
   source's name for it, its authority record, and in `$5` the institution whose
   copy it is, as MARC 21 has for an added entry that is a copy's (ADR 0270)."
  [record]
  (let [ctx (heading-context record)]
    (for [{:keys [mention fragment relators] nm :name} (of-copy record)
          :let [{:keys [tag ind1 parts]} (heading record ctx mention (mentions/meeting? record mention) false {:name nm})
                of     (fn [codes t] (asides/native-facts record fragment (fn [c v] (and (codes c) (= (str t) (str/trim v))))))
                told   (fn [v] (asides/native-facts record fragment (fn [c x] (and (not (#{"3" "1" "0" "o" "4"} c)) (not (str/blank? x))
                                                                                   (asides/words-of? v (str/replace (str/trim x) #"[\s,;:]+$" ""))))))
                codes  (distinct (:relators mention))
                fmt    (get-in mention [:source :format])
                sayers (for [c codes :let [k (str (name fmt) ":" c)]] [c (asides/copy-relators k) (credits/function-label k)])
                ;; what the floor keeps of it, when its field is one of an agent of the resource
                floor  (let [as (filter #(some (comp #{fragment} :fragment) (model/evidence-of %)) (:assertions record))
                             s  (into #{} (comp (filter #(= :canon/agent (:predicate %))) (map :subject)) as)]
                         (fn [p v] (for [a as :when (and (s (:subject a)) (= p (:predicate a)) (= v (:value a)))] (ledger/fact a))))]]
      (field tag (concat (map-indexed (fn [i [c v]] (piece c v (cond->> (told v) (zero? i) (concat (floor :canon/agent nm))))) parts)
                         (for [[c r l] sayers :when (and (nil? r) l)] (piece :relator-term l (concat (floor :canon/relator (str (name fmt) ":" c)) (of #{"4"} c))))
                         (when (and (empty? relators) (not-any? last sayers)) [(piece :relator-term asides/copy-agent-words nil)])
                         (for [r relators] (piece "4" r (concat (floor :canon/relator r) (mapcat (fn [[c x]] (when (= r x) (concat (floor :canon/relator (str (name fmt) ":" c)) (of #{"4"} c)))) sayers))))
                         (for [[c v] (get-in mention [:source :subfields]) :when (= "3" c) :let [n (source/authority-number record (str/trim v))] :when n] (piece "0" n (concat (floor :canon/agent-authority (str/trim v)) (of #{"3"} (str/trim v)))))
                         (for [[u vs] (in-groups address (:ids mention)) :when u] (piece "1" u (mapcat (fn [v] (concat (floor :canon/agent-id v) (of #{"1" "o"} v))) vs)))
                         (when-let [o (source/organization record)] [(piece "5" o nil)]))
             [ind1 nil]))))

(defn- agent-fields
  "A field for each of `record`'s agents, by role:
   the first creator (`agents/creators`; an agent of no stated role is
   none, ADR 0130) is the main entry; a publisher is 260 $b; every other agent is an added entry,
   each in the field of its kind (`heading`). A 1XX or 7XX carries the `$4`
   of each MARC21 relator its occurrence attests (`:canon/relator`, ADR
   0071). One field per tag, name and relators: a creator who is also the
   publisher is a 1XX and 260 $b. The main entry is one occurrence: another
   agent of its name, a contributor, is an added entry, not dropped as the
   main entry's double, with its relator (`repeat-relators`), so that the
   two fields say which is which. A publisher whose fact is `written?`, in the
   publication statement it was read from, is not written again."
  [record written?]
  (let [occs  (resource-agents record)
        [pub pub-inds] (publication-field record)
        main  (main-creator record)
        main? (fn [{nm :name role :role}] (and (= nm main) (= :creator role)))
        ctx   (heading-context record)
        of    (mentions/mention-finder record)
        said-by (fn [o] [[(agents/subject o) :canon/agent (:name o)]])
        entry (fn [main? o post]
                (let [m (of o)
                      meeting? (and m (mentions/meeting? record m))
                      {:keys [tag ind1 parts]} (heading record ctx m meeting? main? o)
                      ;; the dates are their source field's: the name has none; a meeting's
                      ;; number and place are of both, and a person's titles of the name
                      facts (fn [c from raw]
                              (let [own (when (and from (or (= "d" c) (and meeting? (#{"n" "c"} c))))
                                          [[(:id record) (keyword (name (get-in m [:source :format])) (str "f" (get-in m [:source :field]) "_" from)) raw]])]
                                (if (= "d" c) (or own (said-by o)) (concat own (said-by o)))))]
                  (field tag (concat (for [[c v from raw] parts] (piece c v (facts c from raw))) post) [ind1 nil])))
        mo    (first (filter main? occs))
        mainf (when main (entry true mo (relator-subfields record mo)))
        ;; the same heading stated twice is one main entry, which writes both
        ;; (one that says something else is not: its facts stay unwritten, and
        ;; the audit flags them)
        said  (fn [f] (update f :subfields (partial mapv #(dissoc % :facts))))
        again (for [o occs :when (and main (main? o) (not (identical? o mo)))
                    :let [f (entry true o (relator-subfields record o))] :when (= (said f) (said mainf))]
                f)]
    (merge-same
     (concat
      ;; a main entry whose kind no source states is a 720, an added entry
      (when mainf [mainf])
      again
      ;; a provider of a digital surrogate is not written
      ;; (`export-coverage/provider-losses`)
      (for [{nm :name role :role :as o} occs
            :when (and (not= :provider role) (or (= :publisher role) (not (main? o)))
                       (not (and (= :publisher role) (every? written? (said-by o)))))]
        (cond
          (= :publisher role) (field pub [(piece "b" nm (said-by o))] pub-inds)
          (= nm main)         (entry false o (repeat-relators record nm role o))
          :else               (entry false o (relator-subfields record o))))))))

(defn- unwritten-relators
  "One `:dropped` loss per relator an agent occurrence attests that no `$4`
   writes: a code of another scheme (`unimarc:330`), or a publisher's (260
   `$b` has no relator)."
  [record]
  (for [{nm :name role :role rs :relators :as o} (agents/occurrences record)
        c rs
        :when (and (not= :provider role) (or (= :publisher role) (not (or (marc-relator? c) (unlisted-function c)))))]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/relator
               :value c :aspect :qualifier :cause :unimplemented
               :message (str "relator " c " of " nm " is not a MARC21 relator code, and its list gives it no name: no $4 or $e writes it")})
     [[(agents/subject o) :canon/relator c]])))

(def ^:private no-organization
  " is the number of an authority record of no stated organization: a $0 holds a number after its organization's code")

(defn- unwritten-ids
  "One `:dropped` loss per identifier of an agent occurrence no `$0` or `$1`
   writes: a publisher's (260 `$b` has none), a provider's (not written),
   an id that is no URI and no valid ISNI (`$1` holds a URI; ADR 0110), the number of an authority
   record whose organization no source names (ADR 0245)."
  [record]
  (for [{nm :name role :role as :authorities is :ids :as o} (agents/occurrences record)
        :let [none (case role :publisher ": a 260 $b has no $0 or $1" :provider ": the provider is not written" nil)]
        [p v] (distinct (concat (for [v as :when (or none (nil? (source/authority-number record v)))] [:canon/agent-authority v])
                                (for [v is :when (or none (nil? (address v)))] [:canon/agent-id v])))]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
               :value v :aspect :qualifier :cause (if none :inexpressible :unimplemented)
               :message (str "identifier " v " of " nm (or none (if (= :canon/agent-authority p) no-organization " is no URI and no ISNI: no $1 writes it")))})
     [[(agents/subject o) p v]])))

(defn- native-locators
  "`(key a)` of each of `record`'s `pred` assertions -> the locator of the
   native field it was read from (its evidence's fragment)."
  [record pred key]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))]
    (into {} (for [a (:assertions record)
                   :when (= pred (:predicate a))
                   :let [loc (some frags (keep :fragment (model/evidence-of a)))]
                   :when loc]
               [(key a) loc]))))

(def ^:private note-kind->tag
  "MARC field for a note of a known `:canon/note-kind`; a general note is 500."
  {:abstract "520" :contents "505" :credits "511" :production-credits "508" :bibliography "504" :thesis "502" :frequency "310" :audience "521"
   :system-requirements "538" :access "506"
   ;; of the library its `$5` names
   :holding "500"})

(def ^:private note-indicators
  "The first indicator of a 505, a 511 and a 521 whose source states none: no
   display constant (8, 0), which says nothing of the contents' completeness nor
   of a cast (ADR 0132)."
  {"505" "8" "511" "0" "521" "8"})

(def ^:private abstract-sources
  "Format and tag of an abstract -> the subfield that says who wrote it, the
   assigning source (`$c`) of a MARC 21 520."
  {[:unimarc "330"] "2" [:intermarc "830"] "2" [:intermarc "832"] "2"})

(defn- note-fields
  "A field for each of `record`'s notes, by `:canon/note-kind`, with the first
   indicator of the MARC 21 field it was read from, when that field has the
   same tag and its value is one MARC 21 defines (a 521 of `1`, an interest age
   level); one of what a library holds has that library in `$5`, and an
   abstract its author in `$c` (`abstract-sources`)."
  [record]
  (let [fmt  (f/source-format record)
        all  (native-locators record :canon/note :subject)
        locs (if (= :marc21 fmt) all {})
        by   (fn [o] (let [{:keys [tag subfields]} (all (qualified/subject o)) c (abstract-sources [fmt tag])]
                       (for [[x v] subfields :when (and c (= c x) (tx/strip-space v))]
                         (piece "c" (tx/strip-space v) [[(:id record) (keyword (name fmt) (str "f" tag "_" c)) v]]))))]
    (for [{:keys [value coord] :as o} (qualified/values record :canon/note :canon/note-kind)
          :let [tag  (get note-kind->tag coord "500")
                loc  (locs (qualified/subject o))
                own  (when (= tag (:tag loc)) (let [i (str (:ind1 loc))] (when (contains? (first (ind/defined tag)) i) i)))
                ind1 (or own
                         ;; a review is no summary (bd520)
                         (when (and (= "520" tag) (marcxml/review? fmt (all (qualified/subject o)))) "1")
                         (note-indicators tag))]]
      (field tag (cond-> [(piece "a" value [[(qualified/subject o) :canon/note value]])]
                   (= :holding coord) (conj (piece "5" (source/organization record) nil))
                   (= "520" tag)      (into (by o)))
             (when ind1 [ind1 nil])))))

(defn- address?
  "Whether the address `v` of `record` is one for the `$u` of an 856, a URI: the BnF has its
   own number of an image there. A MARC 21 source's is as it has it."
  [record v]
  (or (= :marc21 (f/source-format record)) (boolean (re-find #"^[A-Za-z][A-Za-z0-9+.\-]*:\S" (str v)))))

(defn- address-losses
  "A loss for each digital object of `record` that is no `address?`."
  [record]
  (for [[v facts] (literals record :canon/digital-object) :when (not (address? record v))]
    (ledger/about (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/digital-object :cause :inexpressible :value v
                            :message (str (pr-str v) " is no URI, which the $u of an 856 is: not written")})
                  facts)))

(defn- mark-fields
  "A 500 for each trade mark `record` names (`palomar.plugins.trade-marks`), and for
   each label it gives with no number, in words: MARC 21 has no heading for a mark."
  [record]
  (for [{:keys [note facts]} (asides/occurrences record :marc21)]
    (field "500" [(piece "a" note facts)])))

(defn- creation-in-imprint?
  "True when the record written is of a type MARC 21 says unpublished
   (`marc21/unpublished-types`, Leader/06 d, f, p, t): its 260 `$c` dates
   its creation (ADR 0136)."
  [record]
  (boolean (some-> (coded/record-type record) second marc21/unpublished-types)))

(defn- publication-field
  "`[tag]` or `[tag inds]` of the field a publication is written in: the 260
   imprint, but of a record written as unpublished, whose 260 dates its
   creation (`creation-in-imprint?`), a 264 of second indicator 1, which
   states a publication whatever the type of record (ADR 0137)."
  [record]
  (if (creation-in-imprint? record) ["264" [" " "1"]] ["260"]))

(def ^:private event->ind2
  "The second indicator of the 264 a date of an event other than a
   publication (`:canon/role`) is written in (ADR 0120)."
  {:production "0" :distribution "2" :manufacture "3"})

(defn- date-fields
  "A field for each of `record`'s dates: a date of
   a production, distribution or manufacture the `$c` of a 264 of that
   second indicator, a publication's (no `:canon/role`) the 260 `$c` of the
   imprint; the date of the creation of a resource the record types as
   unpublished (`creation-in-imprint?`) the 260 `$c` too (ADR 0136). A date
   of another event, or of none stated (`:creation`, `:unspecified`, ADR
   0128), has no field: it is not written (`unwritten-dates`). None whose
   fact is `written?`, in the publication statement it was read from, is
   written again."
  [record written?]
  (let [own? (creation-in-imprint? record)
        [pub pub-inds] (publication-field record)]
    (for [{:keys [value coord] :as o} (qualified/values record :canon/date :canon/role)
          :let [i2 (event->ind2 coord)
                c  (piece "c" value [[(qualified/subject o) :canon/date value]])]
          :when (and (or i2 (nil? coord) (and own? (= :creation coord)))
                     (not (written? [(qualified/subject o) :canon/date value])))]
      (cond
        i2           (field "264" [c] [" " i2])
        (nil? coord) (field pub [c] pub-inds)
        :else        (field "260" [c])))))

(defn- unwritten-dates
  "One `:export :dropped` loss per date `date-fields` does not write: of no
   stated event, or of the creation (ADR 0128) of a resource not typed as
   unpublished. MARC 21 says a 260 or 264 `$c` of a publication or another
   event of the resource, and no field holds such a date without saying
   which. None is made for a date `written?` in its publication statement."
  [record written?]
  (for [[{:keys [value coord]} os] (in-groups identity (remove #(written? [(qualified/subject %) :canon/date (:value %)])
                                                               (qualified/values record :canon/date :canon/role)))
        :when (and coord (not (event->ind2 coord))
                   (not (and (= :creation coord) (creation-in-imprint? record))))]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/date
               :value value :cause :inexpressible
               :message (str (pr-str value) (if (= :creation coord) " dates the creation of the content" " dates no stated event")
                             ": MARC 21 has no field that holds it without making it a publication's, and it is not written")})
     (for [o os] [(qualified/subject o) :canon/date value]))))

(defn- rights-fields
  "A field for each of `record`'s rights statements: 540, the terms
   governing use and reproduction, `$u` for a URI and `$a` for a text;
   rights of the digital surrogate only are preceded by `$3 digital
   reproduction` (materials specified)."
  [record]
  (for [{v :value scope :canon/rights-scope :as o} (qualified/occurrences record :canon/rights [:canon/rights-scope])
        :let [facts [[(qualified/subject o) :canon/rights v]]
              text  (piece (if (re-matches #"(?i)https?://\S+" v) "u" "a") v facts)]]
    (field "540" (if scope [(piece "3" "digital reproduction" [[(qualified/subject o) :canon/rights-scope scope]]) text] [text]))))

(def ^:private subject-kind->tag
  "MARC21 subject field for a subject of a kind; one of relation `:form`
   is a 655 whatever its kind."
  {:person "600" :family "600" :corporate "610" :meeting "611" :work "630" :event "647"
   :period "648" :topic "650" :place "651" :genre "655" :term "653"})

(def ^:private term-ind2
  "The second indicator of a 653, by what its index term names (the codes of
   `subjects/fields`); blank for anything else."
  {:topic "0" :person "1" :corporate "2" :meeting "3" :period "4" :place "5" :genre "6"})

(def ^:private scheme->ind2
  "The second indicator that names a Subject Heading and Term Source Code;
   any other code is ind2 7 and `$2`."
  (set/map-invert subjects/marc21-schemes))

(def ^:private subdivision-code {:form "v" :topic "x" :period "y" :place "z"})

(defn- main-subfields
  "The `[code value]` subfields of the main part of the subject field at
   `loc`, of source format `fmt`, read as `subjects/read-field` reads it
   (neither a control subfield nor a subdivision), values trimmed; nil when
   the format or tag has no such spec."
  [fmt loc]
  (let [{:keys [control subdivisions parts] :as spec}
        (if (= :intermarc fmt) (get subjects/intermarc-fields (:tag loc)) (get-in subjects/fields [fmt (:tag loc)]))
        main? (fn [c] (if parts
                        (and (contains? parts c) (not (contains? subdivisions c)) (not= "7" c))
                        (not (or (contains? control c) (contains? subdivisions c)))))]
    (when spec
      (not-empty (vec (for [[c v] (:subfields loc)
                            :let [v (some-> v str/trim not-empty)]
                            :when (and v (main? c))]
                        [c v]))))))

(defn- person-main
  "The main part `text` of a subject that is a person or a family, in the
   subfields of its UNIMARC or INTERMARC field's (`person-heading`), when the
   parts of that field are all it is made of; nil otherwise (ADR 0249)."
  [fmt loc text]
  (let [sfs  (for [[c v] (main-subfields fmt loc)] [c (subjects/coded-label v)])
        spec (person-parts fmt)
        name-codes (set (:a spec))]
    (when (and (= "a" (ffirst sfs)) (= text (str/join ", " (map second sfs)))
               (every? #(or (name-codes %) (spec %)) (map first sfs))
               (apply distinct? (filter name-codes (map first sfs))))
      (for [[c v] (person-heading fmt sfs (mentions/heading sfs (:a spec)))] [c v]))))

(defn- own-main
  "The main part of subject `s` in its source's own subfields: a MARC 21
   one's, when the field written is the source's (`tag`) and they make the main
   part the floor holds (ADR 0148); the name, titles and dates of a person of
   a UNIMARC or an INTERMARC one (`person-main`); nil otherwise."
  [s fmt loc tag]
  (cond
    (and (= :marc21 fmt) (= tag (:tag loc)))
    (let [sfs (main-subfields :marc21 loc)]
      (when (and sfs (= (subjects/main-part s) (str/join " " (map second sfs)))) sfs))
    (and (#{:unimarc :intermarc} fmt) (= "600" tag) loc)
    (person-main fmt loc (subjects/main-part s))))

(defn- uncontrolled?
  "Whether subject `s` is a name of a body or a meeting of a BnF format whose field
   `loc` does not say the form (`names/form`): a 610 and a 611 say it in their first
   indicator and have no value for an unknown one, so it is an index term (653)."
  [record fmt {:keys [kind relation]} loc]
  (boolean (and (#{:unimarc :intermarc} fmt) (#{:corporate :meeting} kind) (not (#{:form :index-term} relation))
                (nil? (names/form record kind loc)))))

(defn- subject-field
  "`[tag subfields [ind1 ind2]]` for subject `s` (`subjects/occurrences`):
   the field by its kind (`:form` a 655), the family name's first indicator
   3, the scheme in the second indicator or `$2` (none, or one the LoC's lists
   have no code for: 4, not specified; `coded/term-source`),
   the main part in a MARC 21 source's own subfields (a name's dates in
   `$d`, a title in `$t`, ADR 0148), else in `$a`, each subdivision by its kind, its id in `$0`, its
   indexing source in `$5`. An index term, or a name of no stated form (`uncontrolled?`), is a 653, whose second
   indicator says what it names (`term-ind2`), its heading whole in `$a` and nothing else: a 653 has no
   subdivision, scheme, id or source (ADR 0084), and its main part alone
   is a term the source does not state (ADR 0145)."
  ([s] (subject-field s nil))
  ([{:keys [kind relation scheme id source subdivisions] :as s} {:keys [fmt loc record]}]
   (let [tag  (cond (= :form relation) "655"
                    ;; a MARC 21 name and title stays in its name's field (ADR 0148)
                    (and (= :marc21 fmt) (= :work kind) (contains? #{"600" "610" "611"} (:tag loc))) (:tag loc)
                    :else (subject-kind->tag kind "650"))
         term (when scheme (coded/term-source fmt scheme (= "655" tag)))
         ind2 (cond (nil? term) "4" (scheme->ind2 term) (scheme->ind2 term) :else "7")
         main (subjects/main-part s)
         ;; the first indicator the source states (ADR 0124): a MARC21
         ;; field's own, when it is the field written; of a name, the form
         ;; its heading establishes; of a title, its nonfiling characters
         own  (case fmt
                :marc21  (when (= tag (:tag loc)) (let [i (str (:ind1 loc))] (when (re-matches #"[ 0-9]" i) i)))
                (:unimarc :intermarc) (when (contains? #{"600" "610" "611"} tag) (names/form record kind loc))
                nil)
         own  (if (and (nil? own) (= "630" tag)) (:digit (ind/filing main)) own)]
     (if (or (= :index-term relation) (and (= :term kind) (not= :form relation)) (uncontrolled? record fmt s loc))
       ["653" [["a" (:heading s)]] [(or (when (and (= :marc21 fmt) (= "653" (:tag loc))) (re-matches #"[ 0-2]" (str (:ind1 loc)))) " ") (term-ind2 kind " ")]]
       [tag
        (cond-> (vec (or (own-main s fmt loc tag) [["a" main]]))
          :always (into (for [{k :kind t :text} subdivisions] [(subdivision-code k "x") t]))
          (= "7" ind2) (conj ["2" term])
          id (conj ["0" id])
          source (conj ["5" source]))
        [(cond (= :family kind) "3" own own :else " ") ind2]]))))

(defn- subject-pieces
  "The field of subject `s` (`subject-field`), each subfield with the facts
   of the subject it writes: its heading, a subdivision, its id (`$0`),
   source (`$5`) or scheme (`$2`; the second indicator states a scheme of
   its own, and the field's `$a` answers for it)."
  [{:keys [fragment heading scheme source subdivisions] stated :id :as s} {:keys [fmt record] :as src}]
  (let [id     (when stated (source/authority-number record stated))
        [tag sfs inds] (subject-field (assoc s :id id) src)
        whole  [fragment :canon/subject heading]
        subs   (vec (for [d subdivisions] [fragment :canon/subject-subdivision {:value/kind :structured :value/fields d}]))
        plain? (= "653" tag)
        n-main (if plain? 1 (- (count sfs) (count subs) (count (filter some? [id source])) (if (= "7" (second inds)) 1 0)))
        tail   (when-not plain?
                 (concat (map vector subs)
                         (when (= "7" (second inds)) [[[fragment :canon/subject-scheme scheme]]])
                         (when id [[[fragment :canon/subject-id stated]]])
                         (when source [[[fragment :canon/subject-source source]]])))
        main   (cond-> [whole] (and scheme (not plain?) (scheme->ind2 (coded/term-source fmt scheme (= "655" tag)))) (conj [fragment :canon/subject-scheme scheme]))
        facts  (concat (repeat n-main main) (map-indexed (fn [i fs] (cond->> fs (< i (count subs)) (cons whole))) tail))]
    (field tag (map (fn [[c v] fs] (piece c v fs)) sfs facts) inds)))

(defn- merged-subject-parts
  "A loss for each subject of `record` whose main part its source states in
   several subfields and the export writes in one `$a` (a UNIMARC 600 `$a
   $b $f $t`): what is the name, the dates or the title is not told apart
   (ADR 0148)."
  [record]
  (let [fmt   (f/source-format record)
        slocs (native-locators record :canon/subject :subject)]
    (for [s (subjects/occurrences record)
          :let [loc (slocs (:fragment s))
                [tag sfs] (subject-field s {:fmt fmt :loc loc :record record})]
          :when (and loc (< 1 (count (main-subfields fmt loc))) (= 1 (count (filter #(= "a" (first %)) sfs)))
                     (not (own-main s fmt loc tag)))]
      (dx/loss {:category     :under-specified
                :subject      (:id record)
                :edge         :export
                :source-field :canon/subject
                :aspect       :qualifier
                :value        (subjects/main-part s)
                :cause        :unimplemented
                :message      (str "subject " (pr-str (:heading s)) " is written in one subfield: its source's parts (a name, its dates, a title) are not told apart")}))))

(defn- title-fields
  "The fields of `record`'s titles that no title statement writes
   (`written?`): a 245 for the first, when there is none yet
   (`titled?`), its first indicator saying whether a main entry is written
   (`main?`), its second, the count of nonfiling characters
   (`indicators/filing`; ADR 0247); a 246, a varying form
   of title, for any other, the 245 being given once."
  [record written? titled? main?]
  (map-indexed (fn [i [v facts]]
                 (if (and (zero? i) (not titled?))
                   (field "245" [(piece "a" v facts)] [(if main? "1" "0") (:digit (ind/filing v))])
                   (field "246" [(piece "a" v facts)] ["3" " "])))
               (remove (comp (partial every? written?) second) (literals record :canon/title))))

;; --- identifiers ----------------------------------------------------------------

(def ^:private kind-fields
  "Kind of identifier (`palomar.plugins.identifiers`) -> the field MARC 21
   gives it, `[tag ind1 ind2]`. A number of no stated kind is an 024 of
   unspecified type."
  {:isbn ["020" " " " "] :issn ["022" " " " "] :ismn ["024" "2" " "] :isrc ["024" "0" " "] :ean ["024" "3" " "]
   :lccn ["010" " " " "] nil ["024" "8" " "]})

(def ^:private malformed-codes
  "The subfield of a field of `kind-fields` for a number that has not the form
   of its kind: a canceled or invalid ISBN or standard number (`$z`), an
   incorrect ISSN (`$y`)."
  {"020" "z" "022" "y" "024" "z"})

(defn- standard-number
  "`[value valid?]`: how MARC 21 writes identifier `id` of `kind-fields`. Of an
   ISBN, an ISMN, an ISRC and an EAN the hyphens and the spaces are not carried, nor the
   word ISBN before one; one that has not the form of its kind, or an ISBN whose
   check digit is not its digits', is as its source writes it, and no valid
   number (ADR 0249)."
  [{:keys [value kind misfit]}]
  (let [ds (str/replace (str value) #"[\s\p{Pd}]" "")]
    (case (or kind misfit)
      :isbn        (let [n (str/replace ds #"(?i)^ISBN:?" "")]
                     (cond (identifiers/isbn? n)                                 [n true]
                           ;; a number with its qualifier is as it is
                           (and kind (re-find #"[()]" ds))           [value true]
                           :else                                     [value false]))
      (:ismn :isrc :ean) (if misfit [value false] [ds true])
      [value (nil? misfit)])))

(defn- publisher-number-indicators
  "The indicators of the 028 of a publisher's number read at `loc`: the first,
   its type, what its field says (`identifiers/number-type`); an INTERMARC
   028's by the `type` of the record it is of and its `contents`: an issue number (0) of a sound recording or
   of a multimedia item that holds one, a video's (4), another (5), which is that of what
   `quals` say is a book; the second, whether a
   note or an added entry is made of it: none (0)."
  [fmt loc type contents quals]
  [(or (identifiers/number-type fmt loc)
       (when (some #(re-find #"(?iu)^(?:livre|livret|brochure|partition|cahier|manuel)\b" (:value %)) quals) "5")
       (case type ("i" "j") "0" "o" (if (some contents [:prm :spw :snd]) "0" "5") "g" "4" ("c" "d") "3" "5"))
   "0"])

(def ^:private source-codes
  "MARC 21 number field -> the subfield that says whose number it is."
  {"015" "2" "016" "2" "017" "b" "024" "2" "028" "b" "032" "b" "037" "b"})

(def ^:private label-codes
  "Format and tag of a publisher's number -> its label's subfield."
  {[:unimarc "071"] "b" [:intermarc "023"] "e" [:intermarc "027"] "e" [:intermarc "028"] "e"})

(def ^:private price-codes
  "Format and tag of a number -> the subfield that gives the price of what has it, the
   terms of its availability: the `$c` of a MARC 21 020, by the Library of Congress's
   table of the UNIMARC 010."
  {[:unimarc "010"] "d" [:intermarc "020"] "d"})

(defn- prices-of
  "The subfields of code `c` of a number field's `locator` that give the price of its
   number `v`: those after its `$a` and before the next, and those before the
   first."
  [{:keys [subfields]} c v]
  (let [runs (reduce (fn [acc [x _ :as sf]] (if (and (= "a" x) (some #(= "a" (first %)) (peek acc))) (conj acc [sf]) (conj (pop acc) (conj (peek acc) sf))))
                     [[]] subfields)]
    (filter #(= c (first %)) (first (filter (fn [run] (some (fn [[x w]] (and (= "a" x) (= (tx/strip-space (str w)) (tx/strip-space (str v))))) run)) runs)))))

(defn- own-number?
  "Whether identifier `id` of a UNIMARC or an INTERMARC `record` is the record's
   own: its control number, or the persistent identifier an 024 has."
  [record {:keys [value locator]}]
  (or (and (= "001" (:tag locator)) (= value (source/control-number record)))
      (and (= "003" (:tag locator)) (boolean (some #(= value (:value (first (:subfields %)))) (source/persistent record))))))

(defn- identifier-fields
  "A field for each identifier of `record` (ADR 0196): a MARC 21 source's in
   its own field, its indicators and the source of its number; any other
   by its kind (`kind-fields`), a publisher's number in an 028 with its label, also
   when another field gives it as a number of another kind.
   What a number is the number of is its `$q`, the prices of it one `$c`
   (`prices-of`); one that has not the form of its
   kind is in the field of its kind, as invalid (`malformed-codes`)."
  [record]
  (let [fmt    (f/source-format record)
        type   (second (coded/record-type record))
        native (fn [loc c] (for [[x v] (:subfields loc)
                                 :when (and (= c x) (tx/strip-space v))]
                             [(tx/strip-space v) [[(:id record) (keyword (name fmt) (str "f" (:tag loc) "_" c)) v]]]))
        ids    (identifiers/occurrences record)
        quals  (fn [{:keys [qualifies]}] (for [[_ _ v :as f] qualifies] (piece "q" (tx/strip-space v) [f])))
        publisher (fn [{:keys [value fact] :as id} loc]
                    (field "028"
                           (into [(piece "a" value [fact])]
                                 (concat (when-let [[l fs] (some->> (label-codes [fmt (:tag loc)]) (native loc) first)] [(piece "b" l fs)])
                                         (quals id)))
                           (publisher-number-indicators fmt loc type (content/types record) (quals id))))]
    (if (= :marc21 fmt)
      (for [[loc os] (in-groups :locator ids)
            :let [{:keys [tag ind1 ind2 subfields]} loc]]
        (if (nil? tag)
          (field "024" (for [{:keys [value fact]} os] (piece "a" value [fact])) ["8" " "])
          (let [src (source-codes tag)]
            (field tag
                   (first (reduce (fn [[out os] [c v]]
                                    (cond (nil? (tx/strip-space v)) [out os]
                                          (and (= "a" c) (seq os))  [(conj out (piece "a" (:value (first os)) [(:fact (first os))])) (rest os)]
                                          (= src c)                 [(conj out (piece c (tx/strip-space v) [[(:id record) (keyword "marc21" (str "f" tag "_" c)) v]])) os]
                                          :else                     [out os]))
                                  [[] os] subfields))
                   [(str (or ind1 " ")) (str (or ind2 " "))]))))
      (merge-same
       (for [{:keys [value kind misfit locator published fact] :as id} ids
             ;; the number of a record: its own is the 001, and its persistent
             ;; one an 024 (`palomar.plugins.marc21.source`)
             :let  [n (when (and (= :record-number kind) (not (own-number? record id))) (source/authority-number record value))]
             :when (or n (not= :record-number kind))
             ;; a barcode, or a matrix number, that is another number of the
             ;; publisher's too is in the field of each
             loc   (cons locator published)]
         (cond
           (or (= :publisher-number kind) (not (identical? loc locator)))
           (publisher id loc)
           n
           (field "035" [(piece "a" n [fact])] [" " " "])
           :else
           (let [[tag i1 i2] (kind-fields (or kind misfit))
                 [v valid?]  (standard-number id)]
             (field tag (concat [(piece (if valid? "a" (malformed-codes tag "a")) v [fact])] (quals id)
                                (when-let [c (and (= "020" tag) (price-codes [fmt (:tag locator)]))]
                                  (when-let [ps (seq (mapcat #(native (assoc locator :subfields [%]) c) (prices-of locator c (nth fact 2))))]
                                    ;; the $c is not repeatable
                                    [(piece "c" (str/join ", " (map first ps)) (mapcat second ps))])))
                    [i1 i2]))))))))

(defn- wrong-number-fields
  "A field for each number `record` gives as a wrong one
   (`identifiers/wrong-numbers`), in the subfield MARC 21 has for it
   (`malformed-codes`): `020 $z`, with what it is the
   number of, `$q`. The `$y` and `$z` of a MARC 21 022 are its own, and so are
   the indicators of its field."
  [record]
  (for [{:keys [value kind locator facts]} (identifiers/wrong-numbers record)
        :let [[tag i1 i2] (kind-fields kind)
              [i1 i2] (if (and (= :marc21 (f/source-format record)) (= tag (:tag locator))) [(str (:ind1 locator)) (str (:ind2 locator))] [i1 i2])
              own  (when (= :marc21 (f/source-format record)) (some (fn [[c v]] (when (and (#{"y" "z"} c) (= value (tx/strip-space (str v)))) c)) (:subfields locator)))
              code (or own (malformed-codes tag))]
        :when (and kind code)]
    (field tag (cons (piece code value [(first facts)]) (for [[_ _ v :as f] (rest facts)] (piece "q" (tx/strip-space v) [f]))) [i1 i2])))

(defn- number-losses
  "The losses of `record`'s numbers, from a UNIMARC or an INTERMARC source: one
   that is no valid number of its field's kind, which MARC 21 has a subfield
   for and a reader leaves out; one of a record of no stated organization, not
   written."
  [record]
  (when (#{:unimarc :intermarc} (f/source-format record))
    (for [{:keys [value kind fact locator] :as id} (identifiers/occurrences record)
          :let [bare? (and (= :record-number kind) (not (own-number? record id)) (nil? (source/authority-number record value)))]
          :when (or bare? (and (not (#{:record-number :publisher-number} kind)) (not (second (standard-number id)))))]
      (ledger/about
       (dx/loss (merge {:subject (:id record) :edge :export :source-field :canon/identifier :value value :cause :inexpressible}
                       (if bare?
                         {:category :dropped
                          :message  (str (pr-str value) " is the number of a record of no stated organization: an 035 holds a number after its organization's code")}
                         {:category :under-specified :aspect :qualifier
                          :message (str (pr-str value) " is no valid number of the kind its field (" (:tag locator)
                                        ") holds: it is written there as an invalid one, which a MARC 21 reading leaves out")})))
       [fact]))))

(defn- own-uniform-title
  "A MARC 21 source's uniform title `v`, read from 240 `loc`, in the
   source's own subfields, when they make that title; nil otherwise (ADR
   0155)."
  [v loc]
  (when (= "240" (:tag loc))
    (let [codes (get-in marcxml/uniform-title-codes ["marc21" "240"])
          sfs   (vec (for [[c x] (:subfields loc)
                           :let [x (some-> x str/trim not-empty)]
                           :when (and x (contains? codes c))]
                       [c x]))]
      (when (and (= "a" (ffirst sfs)) (= v (str/join " " (map second sfs)))) sfs))))

(def ^:private uniform-title-places
  "Element of a uniform title (`marcxml/uniform-title-elements`) -> its subfield
   in a 240, by the Library of Congress's specifications, field 500. `$a $f $l
   $o $r` are not repeatable."
  {:title "a" :part-number "n" :part-name "p" :date "f" :form "k" :language "l" :misc "g" :version "s" :medium "m" :designation "n" :key "r"})

(defn- laid-uniform-title
  "The uniform title of the BnF's field at `loc` in the subfields of a 240, each
   ended by a full stop before the next; an element whose subfield is not
   repeatable and already open goes on in it. Nil when it has no title, or comes
   from another format."
  [loc]
  (let [ps (marcxml/uniform-title-parts loc)]
    (when (= :title (ffirst ps))
      (let [dot (fn [t] (if (re-find #"[.…?!]$" t) t (str t ".")))]
        (reduce (fn [sfs [kind t]]
                  ;; an arrangement is no form subheading
                  (let [c (if (and (= :form kind) (re-find #"(?i)^arr(?:\.|angement\b|\b)" t)) "o" (uniform-title-places kind)) i (when (contains? #{"a" "f" "l" "o" "r"} c) (first (keep-indexed (fn [i [d]] (when (= c d) i)) sfs)))]
                    (cond (empty? sfs) [[c t]]
                          i            (update-in sfs [i 1] #(str (dot %) " " t))
                          :else        (conj (update-in sfs [(dec (count sfs)) 1] dot) [c t]))))
                [] ps)))))

(defn- main-uniform-title
  "The uniform title of `record` that is the one of its main entry, of several: the one a
   UNIMARC (500, second indicator 1) or an INTERMARC (141, 144 or 145) source says it is;
   nil when it says it of none."
  [record]
  (let [locs   (native-locators record :canon/uniform-title :value)
        titles (literals record :canon/uniform-title)]
    (if (= 1 (count titles))
      (ffirst titles)
      (some (fn [[v]] (let [l (locs v)] (when (or (and (= "500" (:tag l)) (= "1" (str (:ind2 l)))) (#{"141" "144" "145"} (:tag l))) v))) titles))))

(defn- uniform-title-fields
  "A field for each of `record`'s uniform titles, each element of its access
   point in its own subfield (`own-uniform-title`, `laid-uniform-title`). The main one
   (`main-uniform-title`) is the 240, the title of the work of the main entry, when a name is
   that entry (`named?`), else the main entry itself, a 130; any other is a 730. A
   MARC21 source's 240 gives its own indicators. Else printed or displayed (1),
   and its nonfiling characters (`indicators/filing`)."
  [record named?]
  (let [marc21? (= :marc21 (f/source-format record))
        locs    (native-locators record :canon/uniform-title :value)
        titles  (literals record :canon/uniform-title)
        main    (if marc21? (constantly true) #{(main-uniform-title record)})]
    (for [[v facts] titles
          :let [loc (locs v) main? (main v)]]
      (field (cond (not main?) "730" (or marc21? named?) "240" :else "130")
             (for [[c x] (or (if marc21? (own-uniform-title v loc) (laid-uniform-title loc)) [["a" v]])] (piece c x facts))
             (cond (and marc21? (= "240" (:tag loc))) [(:ind1 loc) (:ind2 loc)]
                   (and main? (or marc21? named?))    ["1" (:digit (ind/filing v))]
                   :else                              [(:digit (ind/filing v)) nil])))))

(defn- filing-losses
  "The losses of the titles of `record` written here whose nonfiling
   characters no source states (`indicators/filing-loss`): a 245 no statement
   writes, a 130, a 240, a 730, a 630."
  [record fields]
  (when-not (= :marc21 (f/source-format record))
    (distinct
     (for [{:keys [tag subfields]} fields
           :let [[what v] (case tag
                            "245" (when-not (some #(= :canon/statement-part (second %)) (mapcat :facts subfields)) ["a 245" (:value (first subfields))])
                            "240" ["a 240" (:value (first subfields))]
                            ("130" "730") [(str "a " tag) (:value (first subfields))]
                            "630" ["a 630" (:value (first subfields))]
                            nil)
                 l (when v (ind/filing-loss (:id record) what v))]
           :when l]
       l))))

(defn- subject-read-back
  "Subject `s` as a MARC21 re-import reads its field back (`subject-field`):
   a scheme with no LoC code is not written (`coded/term-source`); a 655 is a genre of relation `:form`, any other field of relation
   `:about`; a subdivision of a kind MARC21 has no code for is a topic; a
   6XX has no place for the heading's language. `loc` gives the field of a fragment."
  [record loc {:keys [kind relation scheme id] :as s}]
  (let [fmt   (f/source-format record)
        form? (or (= :form relation) (= :genre kind))
        term? (or (= :index-term relation) (and (= :term kind) (not form?)) (uncontrolled? record fmt s (loc (:fragment s))))]
    (if term?
      (assoc s :relation :index-term :kind (if (term-ind2 kind) kind :term) :lang nil :scheme nil :id nil :element-ids {} :source nil :subdivisions [])
      (-> s
          ;; a `$0` is the heading's: none is written of an element (ADR 0230)
          (assoc :element-ids {} :id (when (and id (source/authority-number record id)) id))
          (assoc :kind (if form? :genre (if (subject-kind->tag kind) kind :topic))
                 :relation (if form? :form :about)
                 :lang nil
                 :scheme (when (and scheme (coded/term-source fmt scheme form?)) scheme))
          (update :subdivisions (partial mapv #(update % :kind (fn [k] (if (subdivision-code k) k :topic)))))))))

(defn- xml-escape [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")))

(def ^:private indicators
  "The indicators a field states whatever the record. Any other field: blank,
   undefined."
  {})

(defn- datafield-line [{:keys [tag subfields] [ind1 ind2] :inds}]
  (str "  <datafield tag=\"" tag "\" ind1=\"" (or ind1 (get-in indicators [tag 0] " "))
       "\" ind2=\"" (or ind2 (get-in indicators [tag 1] " ")) "\">"
       (apply str (for [{:keys [code value]} subfields]
                    (str "<subfield code=\"" code "\">" (xml-escape value) "</subfield>")))
       "</datafield>"))

(defn- written-facts
  "The facts `fields` write."
  [fields]
  (into #{} (comp (mapcat #(concat (:facts %) (mapcat :facts (:subfields %))))) fields))

(defn- areas
  "`{:fields :losses :main? :named?}`: the fields of `record`'s description and of its
   coded languages and countries, and what they do not say
   (`palomar.plugins.marc21.description`, `.coded`); `:named?` says that a name is its main
   entry (100, 110, 111), `:main?` that a name or a uniform title is."
  [record]
  (let [named? (boolean (some #(contains? #{"100" "110" "111"} (:tag %)) (agent-fields record (constantly true))))
        main?  (or named? (and (not= :marc21 (f/source-format record)) (some? (main-uniform-title record))))
        d      (description/fields record main?)
        c      (coded/fields record)]
    {:main? main? :named? named? :fields (concat (:fields d) (:fields c)) :losses (concat (:losses d) (:losses c))}))

(defn- datafields
  "The fields (`palomar.plugins.marc21.fields`) of `record`, sorted by tag
   (MARC field order): those of its description and coded data (`areas`),
   then what they do not write already. The publishers and the dates no
   publication statement holds make one imprint field, 260 or 264; a subject
   field states its indicators (`subject-field`)."
  [record]
  (let [{own :fields :keys [main? named?]} (areas record)
        written? (written-facts own)
        fmt    (f/source-format record)
        slocs  (native-locators record :canon/subject :subject)
        fields (for [[p tag code] canon->marc
                     f (case p
                         :canon/title (title-fields record written? (some #(= "245" (:tag %)) own) main?)
                         :canon/uniform-title (uniform-title-fields record named?)
                         :canon/agent (concat (agent-fields record written?) (copy-agent-fields record))
                         :canon/note  (concat (note-fields record) (mark-fields record))
                         :canon/date  (date-fields record written?)
                         :canon/rights (rights-fields record)
                         :canon/digital-object (let [locs (native-locators record :canon/digital-object :value)]
                                                 (for [[v facts] (literals record p) :when (address? record v)] (field tag [(piece code v facts)] [(ind/access (locs v) v) nil])))
                         :canon/identifier (concat (identifier-fields record) (wrong-number-fields record))
                         (for [[v facts] (literals record p)] (field tag [(piece code v facts)])))]
                 f)
        imprint? (fn [{:keys [tag inds]}] (or (= "260" tag) (and (= "264" tag) (= [" " "1"] inds))))
        imprint (fn [tag] (->> fields (filter #(and (imprint? %) (= tag (:tag %)))) (mapcat :subfields) (sort-by :code)))]
    (sort-by :tag
             (cond-> (into (vec own) cat [(source/persistent record) (source/cataloguing record) (remove imprint? fields)])
               (seq (imprint "260")) (conj (field "260" (imprint "260")))
               (seq (imprint "264")) (conj (field "264" (imprint "264") [" " "1"]))
               :always (into (map #(subject-pieces % {:fmt fmt :record record :loc (slocs (:fragment %))}) (subjects/occurrences record)))))))

(def record-type
  "The record's status, type of record and bibliographic level as MARC 21
   codes them, or nil (`palomar.plugins.marc21.coded/record-type`)."
  coded/record-type)

(defn ->marcxml
  "Render `record`'s canonical content as a MARC21slim `<record>` document, or
   `nil` if it carries nothing exportable. `001`, `003` and `005` say which
   record it is, whose, and of when (`palomar.plugins.marc21.source`); `008` from the coded data
   (`coded/field-008`). A record whose type of record is
   not known (`record-type`) is not written: MARCXML requires a leader, and
   its Leader/06 has no code for an unknown type (ADR 0081). A field is written once,
   but for the instruments of 048, whose repetition is their number (ADR 0313)."
  [record]
  (let [rtype (coded/record-type record)
        ctrl  (source/control-fields record)
        lines (when rtype
                (concat (for [{:keys [tag value]} (concat ctrl [(coded/field-008 record)])]
                          (str "  <controlfield tag=\"" tag "\">" (xml-escape value) "</controlfield>"))
                        (let [fs (datafields record) counted (set (map datafield-line (filter #(= "048" (:tag %)) fs)))]
                          (reduce (fn [ls l] (if (and (some #{l} ls) (not (counted l))) ls (conj ls l))) [] (map datafield-line fs)))))]
    (when (and rtype (or (seq ctrl) (seq (:assertions record))))
      (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\">\n"
           "  <leader>" (coded/leader record rtype) "</leader>\n"
           (str/join "\n" lines)
           "\n</record>"))))

;; --- loss accounting --------------------------------------------------------

(def collapsed-predicates
  "Canonical predicates several MARC fields collapsed onto at import (derived from
   the marc21 mapping's many-to-one structure) — their MARC tag/flavour is not
   recoverable on export. `:canon/note` is not among them any more: each note
   field's kind travels as `:canon/note-kind`, so 500/505/511/520 come back;
   nor is `:canon/rights`: a URI is written to 540 $u, a text to 540 $a; nor a
   date, which its publication statement writes; nor an identifier, whose
   field its kind, or its own source field, gives.
   Several subfields of one field (a title's `$a $n $p`, ADR 0151) are no
   collapse: the field is."
  (->> marc21/mapping
       (group-by :mapping/to)
       (keep (fn [[to rules]]
               (let [tag #(second (re-find #"^f(\d{3})" (name %)))
                     fs  (mapcat #(let [f (:mapping/from %)] (if (vector? f) f [f])) rules)]
                 (when (> (count (distinct (map tag fs))) 1) to))))
       (remove #{:canon/note :canon/rights :canon/date :canon/identifier})
       set))

(def ^:private mapped-natives
  "The native fields the floor carries: those the marc21 mapping lifts, the
   subject fields' subfields the subject step lifts (ADR 0075), the
   descriptive fields' the statements read (ADR 0190), and a heading's
   identifiers (ADR 0110)."
  (into (set (filter #(= "marc21" (namespace %)) (concat (keys subjects/native-targets) (keys statements/native-targets) (keys agent-ids/native-targets))))
        ;; a combine lifts each of its fields
        (mapcat #(let [f (:mapping/from %)] (if (vector? f) f [f]))) marc21/mapping))

(def ^:private otherwise-reconstructed
  "Native MARC fields the exporter rebuilds other than from the canonical floor —
   `001`, emitted from `:source` as the control number, and `003`, the
   organisation that qualifies it, so they round-trip and must not be reported
   as a floor-coverage drop."
  #{:marc21/f001 :marc21/f003})

(defn- own-facts
  "The native facts of a MARC 21 source `record` its fields write as they are
   (a number's source, its 008)."
  [record]
  (when (coded/record-type record)
    (into #{} (filter #(= "marc21" (namespace (second %))))
          (written-facts (concat [(coded/field-008 record)] (source/control-fields record) (source/cataloguing record) (identifier-fields record) (wrong-number-fields record)
                                 (:fields (areas record)))))))

(defn pivot-dropped-fields
  "Distinct native `:marc21/f*` predicates on `record` that no canonical mapping
   lifts and the exporter does not otherwise reconstruct — the MARC fields a
   round-trip through the floor actually drops. Sorted."
  [record]
  (->> (:assertions record)
       (remove (comp (or (own-facts record) #{}) ledger/fact))
       (map :predicate)
       (filter #(= "marc21" (namespace %)))
       (remove mapped-natives)
       (remove otherwise-reconstructed)
       distinct
       (sort-by str)))

(def ^:private written-canon
  "The canonical fields and coords the MARC21 export writes (`canon->marc`; the
   role picks 100/700/260 $b; a MARC21 relator is a $4, `unwritten-relators`
   reports any other; a subject and its coords, `subject-field`, whose
   read-back reports what a field does not carry)."
  (into #{:canon/role :canon/relator :canon/agent-authority :canon/agent-id :canon/note-kind :canon/rights-scope
          :canon/subject :canon/subject-kind :canon/subject-relation :canon/subject-scheme
          :canon/subject-id :canon/subject-element-id :canon/subject-source :canon/subject-subdivision
          :canon/statement :canon/statement-area :canon/statement-event :canon/statement-part}
        (map first) canon->marc))

(defn- unplaced-note-kinds
  "One `:dropped` loss per note kind MARC21 has no field for (an attribution):
   such a note is written as a 500 general note, its kind is not."
  [record]
  (for [k (distinct (keep :coord (qualified/values record :canon/note :canon/note-kind)))
        :when (not (contains? note-kind->tag k))]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/note-kind :cause :unimplemented
              :value k :aspect :qualifier
              :message (str "a " (name k) " note is written as a 500 general note; its kind is not")})))

(defn- unread-natives
  "One `:dropped` loss per descriptive, language or country subfield of
   `record` that no statement holds, and that no fact is read from: a language
   field's value that is no code. `through` are the natives a statement was
   read from, `written?` says a native is written as it is."
  [record through written?]
  (let [twin (cov/twins record (constantly true))]
    (for [a (:assertions record)
          :let [f (ledger/fact a)]
          :when (and (contains? statements/native-targets (:predicate a)) (string? (:value a)) (model/in-force? a)
                     (tx/strip-space (:value a))
                     (not (contains? through f)) (not (written? f)) (empty? (twin a)))]
      (ledger/about
       (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field (:predicate a) :value (:value a)
                 :cause :unimplemented
                 :message (str (pr-str (:predicate a)) " " (pr-str (:value a)) " is no value the description reads: not written")})
       [f]))))

(defn- still-lost
  "`losses` without what `written?` says is written: a loss of a value names
   only the facts that are not, and one that names none any more is none."
  [losses written?]
  (keep (fn [l]
          (let [fs (ledger/facts-of l)]
            (if (or (empty? fs) (not= :value (dx/loss-aspect l)))
              l
              (let [left (remove written? fs)]
                (when (seq left) (vary-meta l assoc ::ledger/facts (set left)))))))
        losses))

(declare record-losses)

(defn- written
  "`{:fields :written? :through}` of `record`: the fields written, whether a
   fact is written by them, itself or through the statement read from it, and
   those last facts, `{native-fact [part-fact …]}`."
  [record]
  (let [fields  (datafields record)
        in      (written-facts (concat (source/control-fields record) [(coded/field-008 record)] fields))
        through (reduce (fn [m [f ps]] (update m f (fnil into []) ps)) {} (description/native-facts record))]
    {:fields fields :through through
     :written? (fn [f] (boolean (or (in f) (some in (through f)))))}))

(defn export-losses
  "Loss for the canonical→MARC round-trip (ADR 0015): the floor-coverage drops
   (`:import :dropped`, per native field the floor never carried), the stated
   indicators written blank (`:export :dropped`), the
   many-to-one collapses (`:export :under-specified`), and one `:export :dropped`
   per other predicate the export does not write (`export-coverage/unexpressed`:
   a relation, a language, another spoke's native fields)."
  [record]
  (if-not (coded/record-type record)
    (cons (dx/loss {:category     :dropped
                    :severity     :warning
                    :subject      (:id record)
                    :edge         :export
                    :source-field :marc21/leader
                    :cause        :inexpressible
                    :message      (str "no MARC 21 record written: its leader requires a type of record and a "
                                       "bibliographic level (Leader/06, 07), which the source does not state in a "
                                       "form MARC 21 has a code for")})
          (concat (map #(assoc-in % [:detail :loss/cause] :inexpressible) (cov/unexpressed record #{} "MARC21"))
                  (when-let [ps (seq (filter #(= :canon/statement-part (:predicate %)) (:assertions record)))]
                    [(ledger/about (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/statement-part
                                             :cause :inexpressible :message "the description is not written: no MARC 21 record is"})
                                   (map ledger/fact ps))])))
    (let [{:keys [written?] :as w} (written record)]
      (still-lost (record-losses record w) written?))))

(defn- record-losses
  "The losses of `record`, one MARC 21 has a type for (`export-losses`), some
   of whose facts may be `written?`, by the `fields` written."
  [record {:keys [written? through fields]}]
  (concat
   (:losses (areas record))
   (unread-natives record through written?)
   (cov/unexpressed record written-canon "marc21" "MARC21")
   (unplaced-note-kinds record)
   (unwritten-relators record)
   (unwritten-ids record)
   (unwritten-dates record written?)
     ;; an indicator the source does not state and no rule gives (ADR 0132)
   (ind/undefined-losses (:id record) (->marcxml record))
   (subjects/unwritten-coords record "MARC21" (partial subject-read-back record (native-locators record :canon/subject :subject)))
   (number-losses record)
   (address-losses record)
   (source/losses record)
   (filing-losses record fields)
   (merged-subject-parts record)
     ;; a title with a part that no title statement writes (ADR 0151)
   (marcxml/title-part-losses record "MARC21"
                              (let [told (into #{} (for [a (:assertions record) :when (and (= :canon/title (:predicate a)) (written? (ledger/fact a)))] (:value a)))]
                                (fn [v _] (told v))))
   (marcxml/uniform-title-losses record "MARC21" (fn [v loc] (if (= :marc21 (f/source-format record)) (own-uniform-title v loc) (laid-uniform-title loc))))
   (when (some #(some (fn [k] (not (str/blank? (get-in % [:locator k])))) [:ind1 :ind2])
               (:fragments record))
     [(dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :export
                :source-field :marc21/indicators
                :aspect       :qualifier
                :cause        :unimplemented
                :message      "field indicators are not all carried by the floor: one that is not a MARC 21 source's own, nor given by what the field states, is written blank"})])
     ;; a name whose form no source states is a 720 (ADR 0159)
   (for [o (unformed-agents record) :let [nm (:name o)]]
     (ledger/about
      (dx/loss {:category     :under-specified
                :subject      (:id record)
                :edge         :export
                :source-field :canon/agent
                :aspect       :qualifier
                :cause        :inexpressible
                :value        nm
                :message      (str nm " is written as a 720 uncontrolled name: the source does not state the form of the name, which the first indicator of a 1XX or 7XX says and which is not guessed; a 720 is no main entry, and is read as a contributor")})
      [[(agents/subject o) :canon/agent nm]]))
   (cov/provider-losses record "MARC21")
   (cov/occurrence-losses record "MARC21")
   ;; a creator after the first is a 700 added entry, which a MARC21 reader
   ;; takes for a contributor: the role is not carried
   (let [main     (main-creator record)
         unformed (into #{} (map :name) (unformed-agents record))]
     (for [[_ os] (in-groups :name (filter #(and (= :creator (:role %)) (not= main (:name %)) (not (unformed (:name %))))
                                           (resource-agents record)))
           :let [nm (:name (first os))]]
       (ledger/about
        (dx/loss {:category     :under-specified
                  :subject      (:id record)
                  :edge         :export
                  :source-field :canon/agent
                  :aspect       :qualifier
                  :value        nm
                 ;; its relator, when the source attests one, is written as
                 ;; its $4; the floor's creator role is not
                  :cause        :unimplemented
                  :message      (str "co-creator " nm " is written as a 700 added entry, read as a contributor: MARC21 keeps one main entry, so the creator role is not carried")})
        (for [o os] [(agents/subject o) :canon/agent nm]))))
   ;; the heading of an agent of one copy, entered as the resource's first
   (let [left (into #{} (map agents/subject) (resource-agents record))]
     (for [o (agents/occurrences record) :when (and (= :creator (:role o)) (not (left (agents/subject o))))]
       (ledger/about
        (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/agent :value (:name o)
                  :aspect :qualifier :cause :inexpressible
                  :message (str (:name o) " did something to one copy, by every function the record codes for it: written as an added entry of that copy, and not as the creator its field is of")})
        [[(agents/subject o) :canon/agent (:name o)]])))
   (for [f (pivot-dropped-fields record)]
     (ledger/about
      (dx/loss {:category     :dropped
                :subject      (:id record)
                :edge         :import
                :source-field f
                :cause        :unimplemented
                :message      (str (name f) " not carried onto the canonical floor — dropped on a pivot round-trip")})
      (map ledger/fact (filter #(= f (:predicate %)) (:assertions record)))))
   (for [p (sort-by str collapsed-predicates)
         :when (seq (literals record p))]
     (dx/loss {:category     :under-specified
               :subject      (:id record)
               :edge         :export
               :source-field p
               :aspect       :granularity
               :cause        :unimplemented
               :message      (str (name p) " collapsed several MARC fields at import; the original MARC tag is not recoverable")}))))

(defn export-ledger
  "The ledger (`palomar.ledger`, ADR 0168) of `record`'s MARC 21 export: for
   each fact it states, the places `->marcxml` writes it in, or the losses
   of `export-losses` that name it. A place is `{:tag :occurrence :index
   :code :value}`: the subfield, of that code and value, at that index of
   the tag's n-th field."
  [record]
  (let [losses  (export-losses record)
        typed?  (coded/record-type record)
        {:keys [fields through]} (when typed? (written record))
        f008    (when typed? (coded/field-008 record))
        places (for [[tag fs] (group-by :tag fields)
                     [n f] (map-indexed vector fs)
                     [i {:keys [code value facts]}] (map-indexed vector (:subfields f))]
                 [{:tag tag :occurrence n :index i :code code :value value} facts])]
    (cov/complete record (ledger/ledger (concat places (when typed? (for [{:keys [tag value facts]} (cons f008 (source/control-fields record))] [{:tag tag :occurrence 0 :value value} facts])))
                                        through losses))))

(defn exporter
  "ADR 0007 exporter: render the canonical view of `records` as MARC21slim XML and
   report the round-trip loss (ADR 0015).
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep ->marcxml) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
