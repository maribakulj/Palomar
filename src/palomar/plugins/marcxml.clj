(ns palomar.plugins.marcxml
  "Shared MARCXML parsing for the MARC-family spokes (INTERMARC, MARC21).

   MARCXChange (BnF) and MARC21slim (LoC) are the same XML shape — a `record`
   of a `leader`, `controlfield`s (`tag`) and `datafield`s (`tag` + `subfield`s
   keyed by `code`) — differing only in namespace, how a record is recognised,
   and how its id is derived. This namespace owns the common parse; each spoke
   supplies those three policies. Extracted when MARC21 became the second MARC
   parser, so the field/subfield logic lives once (audit R1's drift lesson).

   Two layers come out of a record. The flat one, `:ns/fTAG_CODE`
   (one assertion per subfield) plus `:ns/leader`, is what the mappings read.
   It loses which subfields belong to the same field and the indicators, so
   every field occurrence whose tag is alphanumeric (every MARC tag; a malformed
   tag such as `24 5` keeps only its flat assertions, since it cannot name a
   fragment) is also kept as a **fragment** (ADR 0011/0012), id
   `[:ns/fTAG n]` for the n-th occurrence of TAG, whose `:locator` holds the tag,
   the occurrence, the indicators and the ordered `[code value]` subfields.
   That locator is the faithful capture: a 700 `$a Doré $e ill.` keeps its
   relator next to its name, and two 700s keep their order.

   Elements are matched by **local name** (`(name (:tag elem))`) and attributes
   by local name too, so whichever keyword form `clojure.data.xml` produced for a
   namespace — URI-encoded or aliased — is irrelevant. Predicate *names* are
   prefixed `f` (`:marc21/f245_a`): a keyword name may not start with a digit and
   an un-prefixed `:marc21/245_a` would not round-trip through EDN (ADR 0001)."
  (:require [clojure.data.xml :as xml]
            [clojure.data.xml.tree :as xml-tree]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins.record-id :as record-id]
            [palomar.text :as text]
            [palomar.xml :as rx])
  (:import [clojure.data.xml.event EmptyElementEvent EndElementEvent StartElementEvent]))

(defn local-name
  "Local name (namespace stripped) of an XML element, or nil for a non-element."
  [elem]
  (when (and (map? elem) (:tag elem))
    (name (:tag elem))))

(defn attr
  "Attribute value whose key's local name is `k` (a string), or nil."
  [elem k]
  (some (fn [[ak av]] (when (= k (name ak)) av)) (:attrs elem)))

(defn text-of
  "Concatenated string content of `elem`, or nil if it has none."
  [elem]
  (let [ss (filter string? (:content elem))]
    (when (seq ss) (apply str ss))))

(def ^:private non-sorting-mark
  "The marks around the part of a value that is not sorted (ADR 0079): MARC 21
   in Unicode uses U+0098 and U+009C (the Library of Congress's MARC 21
   specifications, part 1, general character set issues); UNIMARC records
   of the BnF use U+0088 and U+0089, the same marks in ISO 6630. They are
   sorting instructions, no text."
  #"[\u0088\u0089\u0098\u009C]")

(def ^:private filing-fields
  "The title fields where the BnF writes a filing mark, per family."
  {"unimarc" #{"200" "540"} "intermarc" #{"222" "243" "245"}})

(def ^:private filing-link?
  "Per family, the fields of a link to another resource, whose `$t` is the title of its
   record, filing mark included: the UNIMARC 4XX, the INTERMARC 4XX and 76X to 79X."
  {"unimarc" #"4\d\d" "intermarc" #"4\d\d|7[6-9]\d"})

(defn filing-position
  "Where the text of a title subfield `v` of field `tag` starts filing by the
   BnF's `*` (`The *Cambridge historical journal`: 4), or nil when it has no
   such mark: one `*` alone, before a letter or a digit, at the start or after
   a space, an apostrophe or a bracket (ADR 0190)."
  [ns tag v]
  (when (or (contains? (filing-fields ns) tag) (some-> (filing-link? ns) (re-matches (str tag))))
    (when-let [[_ skipped] (re-matches #"((?:[^*]*[\s'’\[(])?)\*(?=[\p{L}\p{N}])[^*]*" (str v))]
      (count skipped))))

(def ^:private title-tags
  "The fields of titles, per family: a title may be a mark alone (`=`, `/`)."
  {"marc21"    #{"130" "210" "222" "240" "242" "243" "245" "246" "247" "440" "490" "730" "740" "773" "830"}
   "unimarc"   #{"200" "225" "410" "461" "464" "500" "501" "510" "512" "513" "514" "515" "516" "517" "518" "520" "530" "531" "532" "540" "541" "545"}
   "intermarc" #{"141" "144" "145" "222" "225" "243" "245" "247" "295" "410" "461" "464" "740" "745" "749" "741"}})

(defn marks-alone?
  "Whether `v`, a subfield of field `tag` of family `ns`, is nothing but the
   punctuation ISBD sets between two elements (`:`, ` / `), what is left of a
   subfield that lost its text. A full stop, a dash, a question mark may be a
   value."
  [ns tag v]
  (boolean (and v (not (contains? (title-tags ns) tag)) (re-matches #"[\s:;,/=]*[:;,/=][\s:;,/=]*" v))))

(defn read-value
  "A subfield's text as Palomar reads it: without its non-sorting marks and,
   in a title field `tag` of family `ns`, its filing mark
   (`filing-position`): they are sorting instructions, no text. Nil when it has
   none but punctuation (`marks-alone?`)."
  [ns tag v]
  (when (and v (not (marks-alone? ns tag v)))
    (let [t (str/replace v non-sorting-mark "")]
      (if-let [n (filing-position ns tag t)] (str (subs t 0 n) (subs t (inc n))) t))))

(defn- non-sorting-losses
  "One import-edge loss per subfield of `elem`'s data fields whose text marks
   a part not to sort: the value is read without the marks, and the sorting
   instruction they carry is not kept (a qualifier of the value)."
  [ns record-id elem]
  (for [field (:content elem)
        :when (= "datafield" (local-name field))
        sf    (:content field)
        :let  [code (attr sf "code") v (text-of sf) tag (attr field "tag")]
        :when (and (= "subfield" (local-name sf)) code v (re-find non-sorting-mark v))]
    (dx/loss {:category     :dropped
              :subject      record-id
              :edge         :import
              :source-field (keyword ns (str "f" tag "_" code))
              :aspect       :qualifier
              :value        (read-value ns tag v)
              :message      (str "the non-sorting part marked in " (pr-str (read-value ns tag v))
                                 " is not kept: the value is read without its marks")})))

(defn- marks-alone-losses
  "One import-edge loss per subfield of `elem`'s data fields that holds
   punctuation alone (`marks-alone?`): it says nothing, and is not read."
  [ns record-id elem]
  (for [field (:content elem)
        :when (= "datafield" (local-name field))
        sf    (:content field)
        :let  [code (attr sf "code") v (text-of sf) tag (attr field "tag")]
        :when (and (= "subfield" (local-name sf)) code (marks-alone? ns tag v))]
    (dx/loss {:category     :dropped
              :subject      record-id
              :edge         :import
              :source-field (keyword ns (str "f" tag "_" code))
              :value        v
              :message      (str (pr-str v) " is punctuation alone, and no value: not read")})))

(defn elements
  "Depth-first seq of every element map in a parsed data.xml `tree`."
  [tree]
  (when (map? tree)
    (cons tree (mapcat elements (:content tree)))))

(defn control-value
  "Text of the first `controlfield` with the given `tag` anywhere in `record-elem`
   (e.g. \"001\", the record control number), or nil."
  [record-elem tag]
  (some (fn [e]
          (when (and (= "controlfield" (local-name e)) (= tag (attr e "tag")))
            (text-of e)))
        (elements record-elem)))

(defn xpath-step
  "One XPath step selecting the `n`-th (1-based) child `local` whose attribute
   `attr` is `v`, by local name (MARCXChange and MARC21slim differ only in
   namespace)."
  [local attr v n]
  (str "*[local-name()='" local "'][@" attr "='" v "'][" n "]"))

(defn field-assertions
  "Native assertions for one control/data `field` of a record, predicate
   namespace `ns` (a string, e.g. \"intermarc\" / \"marc21\"):
   - `controlfield tag=T`            → `:ns/fT` = text;
   - `subfield code=C` of `datafield tag=T` → `:ns/fT_C` = text (one per
     occurrence, repeatable).
   With the field's 0-based occurrence `occ` among the fields of its tag, and
   its fragment id `fid` when it has one, each assertion carries its evidence
   (ADR 0031): the fragment, and an XPath to the subfield relative to the
   record element."
  ([ns record-id field] (field-assertions ns record-id field nil nil))
  ([ns record-id field occ fid]
   (let [tag  (attr field "tag")
         ev   (fn [path] (when occ
                           [(cond-> {:selector {:type :xpath :value path}}
                              fid (assoc :fragment fid))]))
         prov (fn [path] (model/provenance {:pass :ingest :evidence (ev path)}))]
     (case (local-name field)
       "controlfield"
       (when-let [v (text-of field)]
         [(model/assertion {:subject    record-id
                            :predicate  (keyword ns (str "f" tag))
                            :value      v
                            :provenance (prov (when occ (xpath-step "controlfield" "tag" tag (inc occ))))})])

       "datafield"
       (let [field-path (when occ (xpath-step "datafield" "tag" tag (inc occ)))]
         (first
          (reduce (fn [[acc seen] sf]
                    (let [code (attr sf "code")
                          v    (read-value ns tag (text-of sf))
                          k    (inc (get seen code 0))]
                      (if-not (and (= "subfield" (local-name sf)) code)
                        [acc seen]
                        ;; one that is not read keeps its place among those of its code
                        [(cond-> acc v (conj (model/assertion
                                              {:subject    record-id
                                               :predicate  (keyword ns (str "f" tag "_" code))
                                               :value      v
                                               :provenance (prov (when field-path
                                                                   (str field-path "/" (xpath-step "subfield" "code" code k))))})))
                         (assoc seen code k)])))
                  [[] {}]
                  (:content field))))

       nil))))

(def ^:private part-codes
  "Per MARC family, the title field and the codes of the part it names:
   MARC 21 245 `$n $p`, UNIMARC 200 `$h $i`, INTERMARC 245 `$h $i` (ADR 0151)."
  {"marc21" {"245" #{"n" "p"}} "unimarc" {"200" #{"h" "i"}} "intermarc" {"245" #{"h" "i"} "243" #{"h" "i"}}})

(defn parted-titles
  "`[[title locator] …]`: each `:canon/title` of `record` read from a title
   field that names a part (`:parted`, `part-codes`), with that field's
   locator (ADR 0151)."
  [record]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))]
    (distinct
     (for [a (:assertions record)
           :when (and (= :canon/title (:predicate a)) (string? (:value a)))
           :let [loc (some frags (keep :fragment (model/evidence-of a)))]
           :when (:parted loc)]
       [(:value a) loc]))))

(defn title-part-losses
  "A loss for each title of `record` that names a part (`parted-titles`)
   and that `target` writes in one element or subfield, `nil` when `own?`
   says the export writes it in its source's own (`[title loc]`)."
  [record target own?]
  (for [[v loc] (parted-titles record) :when (not (own? v loc))]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/title
              :value v :aspect :qualifier :cause :unimplemented
              :message (str "title " (pr-str v) " is written by the " target " export as one title: its part's number and name are not told apart")})))

(def uniform-title-codes
  "Per family, the uniform-title field and the codes of its access point's
   elements, `$a` first (ADR 0155)."
  {"marc21"  {"240" #{"a" "d" "f" "g" "h" "k" "l" "m" "n" "o" "p" "r" "s"}}
   "unimarc" {"500" #{"a" "h" "i" "k" "l" "m" "n" "q" "r" "s" "u" "w"}}
   "intermarc" {"141" #{"a" "h" "i" "j" "l" "m" "q"} "741" #{"a" "h" "i" "j" "l" "m" "q"} "144" #{"a" "b" "k" "l" "n" "p" "q"} "145" #{"a" "d" "e" "f" "h" "i" "l" "m" "q"}}})

(def uniform-title-elements
  "Per uniform-title field of the BnF's formats, what each subfield of its
   access point is: a UNIMARC 500's as the format defines them, an INTERMARC
   141's (and 741's), 144's and 145's as the BnF converts them to it."
  {"500" {"a" :title "h" :part-number "i" :part-name "k" :date "l" :form "m" :language "n" :misc "q" :version "r" :medium
          "s" :designation "u" :key "w" :form}
   "144" {"a" :title "b" :medium "k" :designation "l" :form "n" :designation "p" :designation "q" :version}
   "141" {"a" :title "h" :part-number "i" :part-name "j" :date "l" :form "m" :language "q" :version}
   "741" {"a" :title "h" :part-number "i" :part-name "j" :date "l" :form "m" :language "q" :version}
   "145" {"a" :title "d" :date "e" :misc "f" :misc "h" :part-number "i" :part-name "l" :form "m" :language "q" :version}})

(defn uniform-title-parts
  "The elements `[kind text]` of the access point of the uniform-title field at
   `loc`, in order; nil for a field of no BnF format."
  [{:keys [tag subfields]}]
  (when-let [kinds (uniform-title-elements tag)]
    (not-empty (vec (for [[c v] subfields :let [k (kinds c) t (some-> v str str/trim not-empty)] :when (and k t)] [k t])))))

(defn review?
  "Whether the field at `loc`, of a record of format `fmt`, holds what a critic says of the
   resource: the BnF's 833 and UNIMARC 329, and a MARC 21 520 of first indicator 1."
  [fmt {:keys [tag ind1]}]
  (case fmt :intermarc (= "833" tag) :unimarc (= "329" tag) :marc21 (and (= "520" tag) (= "1" (str ind1))) false))

(def ^:private work-codes
  "Per uniform-title field, the codes of the elements that name the work,
   and the separator the mapping joins them by: its title, the number and
   name of its part, and a musical work's medium, number and key. The
   others (a language, a form subheading such as \"Selections\", a version,
   an arrangement, a date) name what of the work an expression is
   (ADR 0155)."
  {"240" [#{"a" "d" "m" "n" "p" "r"} " "]
   "500" [#{"a" "h" "i" "r" "s" "u"} ". "]
   "144" [#{"a" "b" "k" "n" "p"} ". "]
   "141" [#{"a" "h" "i"} ". "]
   "741" [#{"a" "h" "i"} ". "]
   "145" [#{"a" "h" "i"} ". "]})

(defn work-title
  "The title of the work the uniform-title field at `loc` names (`work-codes`), or
   nil."
  [loc]
  (let [[codes sep] (get work-codes (:tag loc))
        vs          (when codes (keep (fn [[c v]] (when (codes c) (some-> v str/trim not-empty))) (:subfields loc)))]
    (when (seq vs) (str/join sep vs))))

(defn uniform-work-title
  "The title of the work `record`'s first uniform title names, read from
   its MARC field (`work-codes`), or nil when it was read from no such
   field."
  [record]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))]
    (first
     (for [a (:assertions record)
           :when (and (= :canon/uniform-title (:predicate a)) (string? (:value a)))
           :let [t (work-title (some frags (keep :fragment (model/evidence-of a))))]
           :when t]
       t))))

(defn- composed-uniform-titles
  "`[[uniform-title locator] …]`: each `:canon/uniform-title` of `record`
   read from a field that gives more of its access point than its `$a`."
  [record]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))]
    (distinct
     (for [a (:assertions record)
           :when (and (= :canon/uniform-title (:predicate a)) (string? (:value a)))
           :let [loc   (some frags (keep :fragment (model/evidence-of a)))
                 codes (some (fn [[_ m]] (get m (:tag loc))) uniform-title-codes)]
           :when (and codes (< 1 (count (filter (fn [[c v]] (and (codes c) (not (str/blank? v)))) (:subfields loc)))))]
       [(:value a) loc]))))

(defn uniform-title-losses
  "A loss for each uniform title of `record` whose access point has more
   elements than its `$a` (`composed-uniform-titles`) and that `target`
   writes as one title, `nil` when `own?` says the export writes it in its
   source's own subfields (`[title loc]`)."
  [record target own?]
  (for [[v loc] (composed-uniform-titles record) :when (not (own? v loc))]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/uniform-title
              :value v :aspect :qualifier :cause :unimplemented
              :message (str "uniform title " (pr-str v) " is written by the " target " export as one title: the elements of its access point are not told apart")})))

(defn- field-fragment
  "The fragment for the `n`-th occurrence of `field` (a control or data field):
   its `:locator` is `{:tag :occurrence}` plus, for a controlfield, `:value`, and
   for a datafield, `:ind1`/`:ind2`, the ordered `:subfields` `[[code value] …]`
   and, when it has a `$3` (materials specified), `:materials`, its first `$3`
   trimmed, when it has a `$t` (a title), `:titled \"t\"`, and when it is a
   title field that names a part (`part-codes`), `:parted \"p\"`, and, when
   its title marks it, `:filing`, where filing starts: a mapping
   can be restricted by any (`:mapping/where`). A family's `locate` policy adds
   its own keys to a datafield's locator."
  [ns locate record-id field n]
  (let [tag (attr field "tag")]
    (model/fragment
     {:id      (model/mint-fragment-id record-id [(keyword ns (str "f" tag)) n])
      :source  [:marcxml tag n]
      :locator (if (= "controlfield" (local-name field))
                 {:tag tag :occurrence n :value (text-of field)}
                 (let [sfs (vec (for [sf (:content field)
                                      :when (= "subfield" (local-name sf))]
                                  [(attr sf "code") (read-value ns tag (text-of sf))]))
                       m3  (some (fn [[c v]] (when (= "3" c) (some-> v str/trim))) sfs)
                       filing (some->> (filter #(= "a" (attr % "code")) (:content field)) first text-of (filing-position ns tag))]
                   (cond-> {:tag        tag
                            :occurrence n
                            :ind1       (attr field "ind1")
                            :ind2       (attr field "ind2")
                            :subfields  sfs}
                     m3 (assoc :materials m3)
                     ;; where its title starts filing, said by its mark
                     filing (assoc :filing filing)
                     (some (fn [[c _]] (= "t" c)) sfs) (assoc :titled "t")
                     (when-let [cs (get-in part-codes [ns tag])]
                       (some (fn [[c v]] (and (cs c) (not (str/blank? v)))) sfs)) (assoc :parted "p")
                     locate locate)))})))

(defn- field-fragments
  "One `field-fragment` per control/data field of `elem`, numbered per tag in
   document order."
  [ns locate record-id elem]
  (let [fields (filter #(and (#{"controlfield" "datafield"} (local-name %))
                             (re-matches #"[A-Za-z0-9]+" (str (attr % "tag"))))
                       (:content elem))]
    (first (reduce (fn [[acc seen] f]
                     (let [tag (attr f "tag")
                           n   (get seen tag 0)]
                       [(conj acc (field-fragment ns locate record-id f n)) (assoc seen tag (inc n))]))
                   [[] {}] fields))))

(defn- field-occurrence-assertions
  "`field-assertions` for every field of `elem`, each knowing its occurrence
   among the fields of its tag and, for an alphanumeric tag, its fragment id
   (the same numbering as `field-fragments`)."
  [ns record-id elem]
  (first
   (reduce (fn [[acc seen] f]
             (if (#{"controlfield" "datafield"} (local-name f))
               (let [tag (str (attr f "tag"))
                     n   (get seen tag 0)
                     fid (when (re-matches #"[A-Za-z0-9]+" tag)
                           (model/mint-fragment-id record-id [(keyword ns (str "f" tag)) n]))]
                 [(into acc (field-assertions ns record-id f n fid)) (assoc seen tag (inc n))])
               [acc seen]))
           [[] {}]
           (:content elem))))

(defn leader-of
  "The text of record element `elem`'s leader, or nil."
  [elem]
  (some #(when (= "leader" (local-name %)) (text-of %)) (:content elem)))

(defn- leader-assertion [ns record-id elem]
  (when-let [l (some #(when (= "leader" (local-name %)) (text-of %)) (:content elem))]
    [(model/assertion {:subject    record-id
                       :predicate  (keyword ns "leader")
                       :value      l
                       :provenance (model/provenance {:pass :ingest})})]))

(def ^:private declared-families
  "The MARC family a record's `format` attribute names (MARCXChange), its
   letters alone, in lower case."
  {"marc21" "marc21" "unimarc" "unimarc" "intermarc" "intermarc"})

(defn- check-family!
  "Throws when record element `elem` declares another MARC family than `ns`:
   its fields would be read with another format's meaning (a UNIMARC 101,
   the language, as the INTERMARC author), and no later check could tell
   (ADR 0213). A record that declares none, or one not known, is read as asked."
  [ns n elem]
  (let [declared (attr elem "format")
        family   (some-> declared (str/replace #"[^A-Za-z0-9]" "") (.toLowerCase java.util.Locale/ROOT) declared-families)]
    (when (and family (not= family ns))
      (throw (ex-info (str "record " n " of the document declares the format " (pr-str declared) ", not " ns
                           ": read it with --from " family)
                      {:at n :format declared :from (keyword ns)})))))

(defn- build-record
  "Construct one IR Record from a record `elem`, the `n`th of its document,
   per the family `policies` (`:ns :record-id :kind :source :no-id`, and
   `:locate`, a datafield locator's own keys, and `:record-locate`, the
   keys a record gives every one of its datafields' locators, a fn of the
   record element): the flat assertions (leader and subfields) and one
   fragment per field occurrence. A record whose `:record-id` is nil is
   `unidentified`, `:no-id` saying what it lacks."
  [{:keys [ns record-id kind source locate record-locate no-id]} n elem]
  (check-family! ns n elem)
  (let [own        (record-id elem)
        [rid none] (if own [own nil] (record-id/unidentified ns n (or no-id "no identifier")))
        rl         (when record-locate (not-empty (record-locate elem)))
        locate     (if rl (fn [loc] (cond-> (merge loc rl) locate locate)) locate)]
    (model/record
     {:id         rid
      :kind       (kind elem)
      :source     (when source (source elem))
      :fragments  (field-fragments ns locate rid elem)
      :assertions (vec (concat (leader-assertion ns rid elem)
                               (field-occurrence-assertions ns rid elem)))
      :diagnostics (cond-> (into (vec (non-sorting-losses ns rid elem)) (marks-alone-losses ns rid elem)) none (conj none))})))

(defn parse-records
  "Parse a MARCXML `xml-string` into a vector of IR Records. The caller supplies
   the family policies as fns of the record element:
     `:ns`        predicate namespace string;
     `:record?`   true for an element that is a record root;
     `:record-id` the Record id;
     `:kind`      the Record `:kind`;
     `:source`    (optional) the Record `:source`.
   Each record's fields become native `:ns/f*` assertions via `field-assertions`.
   With `:container?` (a fn of the root element) and `:label`, a document that
   holds no record and whose root is neither a record nor a container of the
   format is refused: it is not a document of the format, and reading it as
   one that holds nothing would pass it for a conversion that lost nothing.
   Eager (whole tree); `stream-records` is the bounded variant for large dumps."
  [xml-string {:keys [record? container? label] :as policies}]
  (let [root (rx/parse-str xml-string)
        rs   (filterv record? (elements root))]
    (when (and container? (empty? rs) (not (record? root)) (not (container? root)))
      (throw (ex-info (str "not a " label " document: its root is <" (local-name root) ">")
                      {:root (local-name root)})))
    (vec (map-indexed #(build-record policies (inc %1) %2) rs))))

(defn stream-records
  "Lazily parse a MARCXML `readable` (a `Reader`/`InputStream`) into a **lazy** seq
   of IR Records — every element matching `:record?`, at any depth, in document
   order — in memory bounded by one record at a time (pull-parsed: each record is
   realised, built and released as the seq is consumed). Same policies as
   `parse-records`.

   A record is not searched inside (a record never nests a record), and the
   descent into other elements is itself lazy, so an SRU page
   (`searchRetrieveResponse/records/record/recordData/record`) streams like a flat
   dump; before, only the root's direct children were read, and an SRU page
   streamed zero records.

   The caller MUST keep `readable` open for the whole consumption (e.g. via
   `with-open`) and must not retain the seq head (a `reduce`/`run!` is fine).
   Measured bounded on a flat dump and on an SRU page (`docs/eval/scale.md`)."
  [readable {:keys [record?] :as policies}]
  ;; Read events, not a tree: in a data.xml tree an element's following sibling
  ;; is only reachable once its whole content has been parsed, so any descent
  ;; that holds the sibling buffers the container — an SRU page's every record
  ;; (measured: an OOM in 128 MB on a 100 MB page). Events are taken one record
  ;; at a time and only that record is built as a tree.
  (letfn [(start? [e] (instance? StartElementEvent e))
          ;; A `record` may be told from its wrapper by its children only (a
          ;; MARCXChange record with no id): they are looked at, one by one,
          ;; as the batch reader sees them, each without its content
          (child-tags [evs]
            (loop [depth 0 evs evs acc []]
              (let [e (first evs)]
                (cond
                  (nil? e)                         acc
                  (start? e)                       (recur (inc depth) (rest evs) (cond-> acc (zero? depth) (conj e)))
                  (instance? EmptyElementEvent e)  (recur depth (rest evs) (cond-> acc (zero? depth) (conj e)))
                  (instance? EndElementEvent e)    (if (zero? depth) acc (recur (dec depth) (rest evs) acc))
                  :else                            (recur depth (rest evs) acc)))))
          (record-start? [e more]
            (and (or (start? e) (instance? EmptyElementEvent e))
                 (or (record? (xml/element (:tag e) (:attrs e)))
                     (and (start? e) (= "record" (local-name e))
                          (record? (apply xml/element (:tag e) (:attrs e)
                                          (map #(xml/element (:tag %) (:attrs %)) (child-tags more))))))))
          (take-element [evs]
            (if (instance? EmptyElementEvent (first evs))
              [[(first evs)] (rest evs)]
              (loop [acc [(first evs)] depth 1 evs (rest evs)]
                (if-let [s (seq evs)]
                  (let [e (first s)]
                    (cond
                      (start? e)                          (recur (conj acc e) (inc depth) (rest s))
                      (instance? EndElementEvent e)       (if (= 1 depth)
                                                            [(conj acc e) (rest s)]
                                                            (recur (conj acc e) (dec depth) (rest s)))
                      :else                               (recur (conj acc e) depth (rest s))))
                  (throw (ex-info "XML ends inside a record" {}))))))
          (records [evs]
            (lazy-seq
             (when-let [s (seq evs)]
               (if (record-start? (first s) (rest s))
                 (let [[own more] (take-element s)]
                   (cons (xml-tree/event-tree own) (records more)))
                 (records (rest s))))))]
    (map-indexed #(build-record policies (inc %1) %2) (records (rx/event-seq readable)))))

;; ---------------------------------------------------------------------------
;; MARCXChange (BnF) family policies — shared by INTERMARC and UNIMARC, which
;; differ only in their predicate/kind namespace. (MARC21slim has a different
;; record shape and supplies its own policies.)
;; ---------------------------------------------------------------------------

(defn- mxc-record?
  "True for an `<mxc:record>` — a `record` element carrying an `id` ARK, or,
   with none, a leader or a field — as opposed to the SRU `<srw:record>`
   wrapper, which has neither."
  [elem]
  (and (= "record" (local-name elem))
       (or (some? (attr elem "id"))
           (some #(contains? #{"leader" "controlfield" "datafield"} (local-name %))
                 (filter map? (:content elem))))))

(def ^:private ark
  "An ARK, whole or at the end of an IRI: its naming authority and its name."
  #"(?:^|/)(ark:/?(\d{5})/(\S+))$")

(defn- identifier-of
  "Where a MARCXChange record element of family `ns` states what identifies
   it, as `{:id record-id :source text}`, or nil when it states nothing
   (ADR 0182). In this order:
   - the ARK of its `id` attribute: `:bnf/<name>` for a BnF ARK (12148),
     else an id of the whole ARK. An `id` that is no ARK is the document's
     own, and identifies nothing outside it;
   - the ARK of its 003, when that is a BnF ARK and its 001 a BnF number
     (`FRBNF…`): the BnF writes in the 003 the ARK it gives the `id`
     attribute. A 003 beside another library's 001 names the record it was
     copied from;
   - its 001, qualified by the agency of its 801 `$b` when it has one: a
     control number is unique only within the agency that issued it. Of
     several 801s, the one of the last function (second indicator: 3 issuing,
     2 modifying, 1 transcribing, 0 original cataloguing)."
  [ns elem]
  (let [read-ark (fn [s] (when-let [[_ whole naan nm] (some->> s str/trim (re-find ark))]
                           {:naan naan :name nm :source whole}))
        bnf?     #(and (= "12148" (:naan %)) (re-matches #"[A-Za-z0-9]+" (:name %)))
        named    (fn [a] {:id     (if (bnf? a) (keyword "bnf" (:name a)) (record-id/from-identifier ns "a" (:source a)))
                          :source (:source a)})
        own      (read-ark (attr elem "id"))
        n001     (some-> (control-value elem "001") str/trim not-empty)
        n003     (read-ark (control-value elem "003"))]
    (cond
      own                                                               (named own)
      (and n001 n003 (bnf? n003) (str/starts-with? n001 "FRBNF"))       (named n003)
      n001 (let [agency (->> (:content elem)
                             (filter #(and (= "datafield" (local-name %)) (= "801" (attr % "tag"))))
                             (keep (fn [f] (when-let [b (some #(when (= "b" (attr % "code")) (some-> (text-of %) str/trim not-empty))
                                                              (filter map? (:content f)))]
                                             [(str (attr f "ind2")) b])))
                             (sort-by first) last second)]
             {:id     (if agency
                        (record-id/from-qualified-identifier ns "o" agency n001)
                        (record-id/from-identifier ns "r" n001))
              :source n001}))))

(defn mxc-policies
  "The `parse-records`/`stream-records` policies for a BnF MARCXChange spoke under
   predicate/kind namespace `ns` (a string): a record is an `<mxc:record>`, its
   id and its `:source` what its ARK or its 001 states (`identifier-of`), and
   its `:kind` `(keyword ns (lower-case type))` (or `opts`'s `:kind`).
   INTERMARC and UNIMARC differ only in `ns`."
  [ns opts]
  {:ns        ns
   :record?   mxc-record?
   :record-id (fn [e] (:id (identifier-of ns e)))
   :no-id     "no ARK in its id attribute, and no 001"
   :kind      (fn [e] (or (:kind opts)
                          (keyword ns (text/lower (or (attr e "type") "record")))))
   :source    (fn [e] (:source (identifier-of ns e)))})
