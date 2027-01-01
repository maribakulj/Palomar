(ns palomar.plugins.ead
  "Encoded Archival Description importer spoke (ADR 0039): EAD 2002 and EAD3
   finding aids, one record per unit of description.

   A finding aid describes a fonds and, nested in its `<dsc>`, its series,
   files and items (`<c>` or `<c01>`…`<c12>`). Each unit — the `<archdesc>` and
   every component — becomes a record, so each can be converted, curated and
   linked on its own:

   | EAD                                         | native            | canonical            |
   |---------------------------------------------|-------------------|----------------------|
   | `did/unittitle`                             | `:ead/unittitle`  | `:canon/title`       |
   | `did/unitdate`, `did/unitdatestructured`    | `:ead/unitdate`   | `:canon/date`        |
   | `did/unitid`                                | `:ead/unitid`     | `:canon/identifier`  |
   | `did/origination` (its names)               | `:ead/origination`| `:canon/agent`, role `:creator` |
   | the same, said to be another's (a collector) | `:ead/contributor`| `:canon/agent`, role `:contributor` |
   | `did/abstract`, `scopecontent`              | `:ead/abstract`, `:ead/scopecontent` | `:canon/note`, kind `:abstract` |
   | `did/dao/@href`, `dao/@xlink:href`          | `:ead/dao`        | `:canon/digital-object` |
   | `@level`                                    | `:ead/level`      | —                    |
   | the enclosing unit                          | `:ead/parent`     | —                    |

   `bioghist`, `accessrestrict` and `physdesc` are natives of the archival
   views. Every other value of the document, text or attribute
   (`controlaccess`, `container`, `unitdate/@normal`, a `head`, the header of
   the finding aid), is an import loss (`palomar.plugins.unread`, ADR 0205). The namespaces of EAD 2002 and EAD3 are both read,
   and so is a document with none.

   A unit's id comes from the source's own identifiers (ADR 0044): the
   finding aid's maintenance agency and `recordid`/`eadid`, and the unit's
   `unitid` — with its rank from the second unit sharing it on, so adding a
   duplicate moves no existing id — else its position (`0` the archdesc,
   `0-2-1` its second component's first child). So editing a note changes no
   id. A finding aid with no identifier at all is named by its content's
   digest instead. Every id that is not durable is reported (ADR 0047).

   Archival units are not editions: `project` gives each unit a Manifestation
   that `P106i_forms_part_of` its parent's, and mints no Expression or Work
   (ADR 0039)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.unread :as unread]
            [palomar.runtime :as runtime]
            [palomar.rules :as rules]
            [palomar.xml :as rx]))

(defn- local [tag] (when tag (name tag)))

(defn- children
  ([el] (filter map? (:content el)))
  ([el nm] (filter #(= nm (local (:tag %))) (children el))))

(defn- child [el nm] (first (children el nm)))

(defn- text
  "The text of `el` and its descendants, whitespace collapsed, its blocks
   separated, without the headings (`head`) of the document's layout: each is
   reported."
  [el]
  (letfn [(walk [n] (cond (string? n) [n]
                          (= "head" (local (:tag n))) []
                          (map? n)    (cond-> (vec (mapcat walk (:content n)))
                                        (#{"part" "lb" "p" "item" "label" "defitem" "entry" "row" "date" "event" "chronitem"
                                           "datesingle" "addressline"}
                                         (local (:tag n))) (conj " "))
                          :else       []))]
    (some-> (str/join (walk el)) (str/replace #"\s+" " ") str/trim not-empty)))

(defn- attr [el nm] (some (fn [[k v]] (when (= nm (name k)) v)) (:attrs el)))

(def ^:private component?
  (let [cs (into #{"c"} (map #(format "c%02d" %) (range 1 13)))]
    #(contains? cs (local (:tag %)))))

(defn- components
  "The components directly under unit `el`, each as `[component xpath-suffix]`:
   in its `<dsc>` (archdesc) or among its own children (a component); the
   suffix locates the component from `el`."
  [el]
  (let [indexed (fn [parent prefix]
                  (let [cs (filter component? (children parent))]
                    (for [c cs
                          :let [same (filter #(= (:tag c) (:tag %)) cs)
                                i    (count (take-while #(not (identical? c %)) same))]]
                      [c (str prefix "/*[local-name()='" (local (:tag c)) "'][" (inc i) "]")])))]
    (if (= "archdesc" (local (:tag el)))
      (mapcat (fn [[i dsc]] (indexed dsc (str "/*[local-name()='dsc'][" (inc i) "]")))
              (map-indexed vector (children el "dsc")))
      (indexed el ""))))

(def ^:private ignored
  "What this reader does not report, and why (`palomar.plugins.unread`)."
  (merge {"@schemaLocation" "where the schema is, not the unit"
          "@id"             "an anchor of the document itself"
          "eadid"           "in every unit's id"
          "recordid"        "the same, in EAD3"
          "@mainagencycode" "in every unit's id"
          "agencycode"      "the same, in EAD3"
          "unitdate.type"   "whether the date is the bulk one, which is reported as such"
          "unitdate.unitdatetype" "the same, in EAD3"
          "unitdatestructured.unitdatetype" "the same, in EAD3"}
         (zipmap ["@show" "@actuate"] (repeat "how a viewer opens a link"))
         (zipmap ["@countryencoding" "@dateencoding" "@langencoding" "@repositoryencoding" "@scriptencoding" "@relatedencoding"]
                 (repeat "the code list of the document's own codes, not a value of a unit"))))

(defn- step [nm i] (str "/*[local-name()='" nm "'][" (inc i) "]"))

(defn- texts
  "`[text path]` for each child `nm` of `did` that has a text."
  [did nm]
  (keep-indexed (fn [i el] (when-let [t (text el)] [t (step nm i)])) (children did nm)))

(defn- structured-dates
  "`[text path type]` for each date of a `unitdatestructured`, alone or in
   its `dateset`: a range (`from/to`) or a single date, with the
   `unitdatetype` it states; its whole text when it holds neither."
  [did]
  (apply concat
         (map-indexed
          (fn [i s]
            (let [sx     (step "unitdatestructured" i)
                  ty     (attr s "unitdatetype")
                  ranges (fn [el x] (keep-indexed (fn [j r] (when-let [v (not-empty (str/join "/" (keep #(text (child r %)) ["fromdate" "todate"])))]
                                                              [v (str x (step "daterange" j)) ty]))
                                                  (children el "daterange")))
                  single (fn [el x] (keep-indexed (fn [j d] (when-let [v (text d)] [v (str x (step "datesingle" j)) ty]))
                                                  (children el "datesingle")))
                  in     (fn [el x] (concat (ranges el x) (single el x)))]
              (or (seq (concat (in s sx)
                               (apply concat (map-indexed (fn [j ds] (in ds (str sx (step "dateset" j)))) (children s "dateset")))))
                  (when-let [v (text s)] [[v sx ty]]))))
          (children did "unitdatestructured"))))

(defn- unit-dates
  "`[text path type]` for each date the unit states: its `unitdate`s, each
   with its `type` (EAD 2002) or `unitdatetype` (EAD3), else its
   `unitdatestructured`s, else the `unitdate`s EAD 2002 lets a `unittitle`
   hold. A unit that has both of the first states its dates twice, in words
   and in structure: the words are read (`date-losses`)."
  [did]
  (let [in-words (fn [el prefix] (keep-indexed (fn [i d] (when-let [t (text d)]
                                                           [t (str prefix (step "unitdate" i)) (or (attr d "type") (attr d "unitdatetype"))]))
                                               (children el "unitdate")))]
    (or (seq (in-words did ""))
        (seq (structured-dates did))
        (apply concat (map-indexed (fn [i t] (in-words t (step "unittitle" i))) (children did "unittitle"))))))

(defn- date-losses
  "What the dates of unit `rid` lose at import: that one is a bulk date (the
   floor has no such date), and the structured form of dates also given in
   words."
  [rid did]
  (concat
   (for [[v _ ty] (unit-dates did) :when (= "bulk" ty)]
     (dx/loss {:category :under-specified :subject rid :edge :import :source-field :ead/unitdate :value v :aspect :qualifier
               :message (str "the date " (pr-str v) " is the unit's bulk date; it is carried as a date, not as the bulk one")}))
   (when (some text (children did "unitdate"))
     (for [[v] (structured-dates did)]
       (dx/loss {:category :dropped :subject rid :edge :import :source-field :ead/unitdatestructured :value v
                 :message (str "the structured date " (pr-str v) " is not carried: the unit also states its dates in words, which are")})))))

(defn- dao-hrefs
  "`[href path]` for each digital object of `did`, the path to its `@href`."
  [did]
  (concat (keep-indexed (fn [i d] (when-let [h (attr d "href")] [h (str (step "dao" i) "/@href")])) (children did "dao"))
          (apply concat (map-indexed (fn [j set]
                                       (keep-indexed (fn [i d] (when-let [h (attr d "href")]
                                                                 [h (str (step "daoset" j) (step "dao" i) "/@href")]))
                                                     (children set "dao")))
                                     (children did "daoset")))))

(defn- physdesc
  "`[text path]` for each physical description of `did`: an EAD 2002 or EAD3
   `physdesc`, or an EAD3 `physdescstructured` (its quantity and unit type),
   alone or in a `physdescset`."
  [did]
  (let [structured (fn [el] (some->> (keep #(text (child el %)) ["quantity" "unittype"]) seq (str/join " ")))]
    (concat
     (keep-indexed (fn [i el] (when-let [t (text el)] [t (step "physdesc" i)])) (children did "physdesc"))
     (keep-indexed (fn [i el] (when-let [t (structured el)] [t (step "physdescstructured" i)])) (children did "physdescstructured"))
     (apply concat (map-indexed (fn [j set]
                                  (keep-indexed (fn [i el] (when-let [t (structured el)]
                                                             [t (str (step "physdescset" j) (step "physdescstructured" i))]))
                                                (children set "physdescstructured")))
                                (children did "physdescset"))))))

(defn- origination-role
  "What the name element `n` of the origination `o` is to the unit, `[role
   attribute]`, by the name's `role` or `relator`, or else a label that says
   a collector. An origination names who created, accumulated or collected
   the unit: the role is nil when it is said a creator's, or not said, and
   the name is then read as the creator's."
  [o n]
  (let [[at said] (some (fn [a] (when-let [v (some-> (attr n a) str/trim not-empty)] [a v])) ["role" "relator"])
        label     (attr o "label")
        collector #"(?iu)^(?:col|coll?ect\p{L}*|sammler\p{L}*)$"]
    (cond
      said  (let [w (str/replace said #"^.*/" "")]
              (cond (re-find #"(?iu)^(?:cre|aut|creators?|créat\p{L}*|authors?|auteure?|produ\p{L}*|origin\p{L}*|urheber|provenienz\p{L}*)$" w) [nil at]
                    (re-find collector w) ["collector" at]
                    :else                 [w at]))
      (some #(re-find collector %) (re-seq #"\p{L}+" (or label ""))) ["collector" nil])))

(defn- unit-record
  "The record `rid` of unit `el`, at `xpath` in the document, under parent
   record `parent`, `in-item?` when an item holds it, and what it read,
   `:read`."
  [rid el xpath parent in-item?]
  (let [did    (child el "did")
        ev     (fn [sub] [{:selector {:type :xpath :value (str xpath sub)}}])
        nat    (fn [p v sub] (when v (model/assertion {:subject rid :predicate p :value v
                                                       :provenance (model/provenance {:pass :ingest :evidence (ev sub)})})))
        did-x  "/*[local-name()='did'][1]"
        ;; a name of an origination with its element, its role, the path to
        ;; it, and the paths it is read at
        named  (fn [o n x nx ox]
                 (when-let [t (text n)]
                   (let [[role at] (origination-role o n)
                         path      (str did-x ox nx)]
                     {:name t :element (local (:tag n)) :role role :path (str did-x ox x)
                      :read (cond-> [path]
                              at   (conj (str path "/@" at))
                              ;; the label said the role
                              (and role (nil? at)) (conj (str did-x ox "/@label")))})))
        typed  (apply concat
                      (map-indexed (fn [i o]
                                     (let [ns (children o)]
                                       ;; a name is found by its rank among the children, and
                                       ;; read, as the accounting sees it, by its name's
                                       (if (seq ns)
                                         (keep-indexed (fn [k n]
                                                         (let [tag (local (:tag n))]
                                                           (named o n (str "/*[" (inc k) "]")
                                                                  (step tag (count (filter #(= tag (local (:tag %))) (take k ns))))
                                                                  (step "origination" i))))
                                                       ns)
                                         (when-let [x (named o o "" "" (step "origination" i))] [x]))))
                                   (children did "origination")))
        ;; the first occurrence of each distinct value, in document order
        first-at (fn [k xs] (let [seen (volatile! #{})]
                              (filter #(let [v (k %)] (when-not (@seen v) (vswap! seen conj v))) xs)))
        as     (remove nil?
                       (concat
                        ;; each occurrence: every one of these may be repeated
                        (for [[v sub] (texts did "unittitle")] (nat :ead/unittitle v (str did-x sub)))
                        (for [[v sub] (unit-dates did)] (nat :ead/unitdate v (str did-x sub)))
                        (for [[v sub] (texts did "unitid")] (nat :ead/unitid v (str did-x sub)))
                        (for [[v sub] (texts did "abstract")] (nat :ead/abstract v (str did-x sub)))
                        [(nat :ead/level (attr el "level") "/@level")
                         (when parent (model/assertion {:subject rid :predicate :ead/parent :value parent
                                                        :provenance (model/provenance {:pass :ingest})}))
                         (when in-item? (model/assertion {:subject rid :predicate :ead/in-item :value true
                                                          :provenance (model/provenance {:pass :ingest})}))]
                        (for [{:keys [name role path]} (first-at (juxt :name :role) typed)]
                          (nat (if role :ead/contributor :ead/origination) name path))
                        ;; the creator with the kind its element states (persname,
                        ;; corpname, famname), for the RiC-O view (ADR 0045)
                        (for [{:keys [name element role path]} (first-at (juxt :name :element :role) typed)]
                          (nat :ead/creator (model/structured (cond-> {:name name :element element} role (assoc :role role))) path))
                        (keep-indexed (fn [i n] (when-let [t (text n)] (nat :ead/scopecontent t (step "scopecontent" i))))
                                      (children el "scopecontent"))
                        (map (fn [[h x]] (nat :ead/dao h (str did-x x))) (first-at first (dao-hrefs did)))
                        ;; notes on the unit
                        (for [nm ["bioghist" "accessrestrict"]
                              [i n] (map-indexed vector (children el nm))
                              :let [t (text n)]
                              :when t]
                          (nat (keyword "ead" nm) t (step nm i)))
                        (for [[v x] (physdesc did)] (nat :ead/physdesc v (str did-x x)))))
        ;; a structured extent is its quantity and its unit
        parts  (fn [path] (if (re-find #"'physdescstructured'\]\[\d+\]$" path)
                            [(str path (step "quantity" 0)) (str path (step "unittype" 0))]
                            [path]))]
    {:record (model/record {:id rid :kind :archival-unit :source (name rid)
                            :assertions (vec as)})
     :read   (concat (mapcat parts (keep #(get-in % [:provenance :evidence 0 :selector :value]) as))
                     (map #(str xpath %) (mapcat :read typed))
                     ;; reported whole, by `date-losses`
                     (map #(str xpath did-x (second %)) (structured-dates did)))
     :losses (date-losses rid did)}))

(defn- unread-losses
  "An import loss for each value of the document `root` no unit of `us`
   (`{:record :read :xpath}`) read (ADR 0205), on the unit it is in, or on
   the first for what describes the finding aid itself, and named by the
   element of the unit it is in."
  [root us]
  (let [read   (into #{} (mapcat :read) us)
        by-x   (into {} (map (juxt :xpath (comp :id :record))) us)
        fonds  (:id (:record (first us)))
        ;; the nearest enclosing unit: a path without its last steps
        owner  (fn [path] (loop [p path]
                            (cond (by-x p)      p
                                  (str/blank? p) nil
                                  :else         (recur (subs p 0 (or (str/last-index-of p "/") 0))))))]
    (for [[x leaves] (group-by (comp owner :path) (unread/xml-leaves [root "/*[local-name()='ead'][1]"] read #{"head"}))
          l          (unread/losses {:subject (get by-x x fonds) :format "ead" :label "EAD" :read read :ignored ignored}
                                    (map #(unread/part-of % (or x "/*[local-name()='ead'][1]") #{"did" "dsc"}) leaves))]
      l)))

(defn- finding-aid-id
  "The finding aid's own identity, `[agency id]`: its maintenance agency code
   and its `recordid` (EAD3) or `eadid` (EAD 2002), else nil."
  [root]
  (let [control (or (child root "control") (child root "eadheader"))
        eadid   (child control "eadid")
        id      (or (text (child control "recordid")) (text eadid))
        agency  (or (text (child (child control "maintenanceagency") "agencycode"))
                    (attr eadid "mainagencycode") (attr eadid "countrycode") "")]
    (when id [agency id])))

(defn- unit-id
  "A unit's record id (ADR 0044, ADR 0047): the finding aid's identity and the
   unit's `unitid` — never a digest of the document, so editing a note changes
   no id. A `unitid` the document gives `rank` (1-based,
   in document order) units carries that rank from the second on, so the
   first keeps the id it had before a duplicate was added. A unit with no
   `unitid` is named by its position. Each part is `model/encode-name`d and
   joined by `_-`, which no encoded part holds."
  [doc uid rank path]
  (let [unit (cond (nil? uid) [(str "p" (str/join "-" path))]
                   (= 1 rank) [(str "u" (model/encode-name uid))]
                   :else      [(str "u" (model/encode-name uid)) (str rank)])]
    (keyword "ead" (str/join "_-" (concat (map model/encode-name doc) unit)))))

(defn- unit-id-losses
  "An `:under-specified` loss for each unit whose id is not durable (ADR 0047):
   one with no `unitid`, named by its position, and every unit of a `unitid`
   several share, the first included: its id holds only while no unit with the
   same `unitid` is inserted before it."
  [units]
  (let [shared (set (keep #(when (< 1 (:rank %)) (:uid %)) units))]
    (for [{:keys [id uid rank]} units
          :when (or (nil? uid) (shared uid))]
      (dx/loss {:category :under-specified :subject id :edge :import :source-field :ead/unitid
                :message (cond
                           (nil? uid) "the unit states no unitid: it is named by its position and changes if the units are reordered"
                           (= 1 rank) (str "unitid " (pr-str uid) " is not unique in the finding aid: this unit, the first with it,"
                                           " keeps its id only while no unit with the same unitid is inserted before it")
                           :else (str "unitid " (pr-str uid) " is not unique in the finding aid: this unit is named by its rank ("
                                      rank ") among the units sharing it, and changes if they are reordered"))}))))

(defn importer
  "ADR 0007 importer: `(fn [opts source] -> {:records [...] :diagnostics [...]})`,
   one record per unit of the finding aid `source` (see the ns doc)."
  [_opts source]
  (let [s       (if (string? source) source (input/text source))
        root    (rx/parse-str s)
        _       (when-not (= "ead" (local (:tag root)))
                  (throw (ex-info "ead: not an EAD document" {:root (local (:tag root))})))
        arch    (child root "archdesc")
        _       (when-not arch (throw (ex-info "ead: no archdesc" {})))
        walk    (fn walk [el path xpath parent-path]
                  (cons {:el el :path path :xpath xpath :parent parent-path}
                        (apply concat (map-indexed (fn [i [c suffix]] (walk c (conj path i) (str xpath suffix) path))
                                                   (components el)))))
        units   (vec (walk arch [0] "/*[local-name()='ead'][1]/*[local-name()='archdesc'][1]" nil))
        fa-id   (finding-aid-id root)
        ;; with no identifier of its own, the finding aid is named by its
        ;; content: its unit ids then change whenever it does, and it says so
        doc     (or fa-id ["" (str "h" (model/sha256-hex s 12))])
        ranked  (second (reduce (fn [[seen out] u]
                                  (let [uid  (text (child (child (:el u) "did") "unitid"))
                                        rank (inc (get seen uid 0))]
                                    [(if uid (assoc seen uid rank) seen)
                                     (conj out (assoc u :uid uid :rank rank :id (unit-id doc uid rank (:path u))))]))
                                [{} []] units))
        ids     (into {} (map (juxt :path :id)) ranked)
        ;; what an item holds is part of it, whatever its level (ADR 0207)
        items   (reduce (fn [s {:keys [el path parent]}]
                          (cond-> s (or (s parent) (= "item" (attr el "level"))) (conj path)))
                        #{} units)
        us      (mapv (fn [u] (assoc (unit-record (ids (:path u)) (:el u) (:xpath u) (some-> (:parent u) ids) (contains? items (:parent u)))
                                     :xpath (:xpath u)))
                      units)]
    {:records     (mapv :record us)
     :diagnostics (cond-> (-> (vec (mapcat :losses us)) (into (unread-losses root us)) (into (unit-id-losses ranked)))
                    (nil? fa-id)
                    (conj (dx/loss {:category :under-specified :subject (ids [0]) :edge :import
                                    :source-field :ead/recordid
                                    :message (str "the finding aid states no recordid or eadid: its units are named by"
                                                  " the document's digest, and change whenever it does")})))}))

(def mapping
  "EAD natives → the canonical floor (see the ns doc)."
  [{:mapping/id :map/ead-title :mapping/from :ead/unittitle :mapping/to :canon/title}
   {:mapping/id :map/ead-date :mapping/from :ead/unitdate :mapping/to :canon/date}
   {:mapping/id :map/ead-unitid :mapping/from :ead/unitid :mapping/to :canon/identifier}
   {:mapping/id :map/ead-origination :mapping/from :ead/origination :mapping/to :canon/agent
    :mapping/qualifier {:value :creator :as :canon/role}}
   {:mapping/id :map/ead-contributor :mapping/from :ead/contributor :mapping/to :canon/agent
    :mapping/qualifier {:value :contributor :as :canon/role}}
   {:mapping/id :map/ead-abstract :mapping/from :ead/abstract :mapping/to :canon/note
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}
   {:mapping/id :map/ead-scopecontent :mapping/from :ead/scopecontent :mapping/to :canon/note
    :mapping/qualifier {:value :abstract :as :canon/note-kind}}
   {:mapping/id :map/ead-dao :mapping/from :ead/dao :mapping/to :canon/digital-object}])

(def plugin
  "The EAD importer plugin (ADR 0007)."
  {:plugin/spec-version 1
   :id                  :palomar/ead
   :input-format        :xml
   :mapping             mapping
   :importer            importer
   :doc                 "EAD 2002 / EAD3 finding aids — one record per unit of description."})

;; --- projection: RiC-O (ADR 0045) ----------------------------------------------

(def rico-base "https://www.ica.org/standards/RiC/ontology#")
(def ^:private rst-base "https://www.ica.org/standards/RiC/vocabularies/recordSetTypes#")

(def record-set-types
  "EAD `@level` → the RiC-O record set type (`ric-rst:`); `item` is a Record,
   any other level a RecordSet of no stated type."
  {"fonds" "Fonds" "subfonds" "Fonds" "recordgrp" "Fonds" "subgrp" "Fonds"
   "series" "Series" "subseries" "Series" "file" "File" "collection" "Collection"})

(def ^:private agent-kinds
  {"persname" :rico/Person "corpname" :rico/CorporateBody "famname" :rico/Family})

(defn- unit-of
  "The RiC-O node of unit record `rid`, `[id kind key]`: a Record for an item
   and for what an item holds, else a RecordSet."
  [rid item?]
  (let [kind (if item? :rico/Record :rico/RecordSet)
        key  [(str rid)]]
    [(model/mint-entity-id kind key) kind key]))

(defn- runner
  "A unit's RiC-O view (ADR 0045): its Record or RecordSet, with its title,
   identifier, date and scope as transcribed, its record set type, the agents
   that created it, and its inclusion in its parent's RecordSet — all
   `:asserted`, the finding aid's own statements; and a `:projection` loss for
   each canonical field the view leaves out."
  [record]
  (let [rid    (:id record)
        as     (:assertions record)
        firsts (fn [p] (filter #(and (= p (:predicate %)) (not (model/out-of-force? %))) as))
        level  (some :value (firsts :ead/level))
        in-item? (boolean (some :value (firsts :ead/in-item)))
        [u k uk] (unit-of rid (or in-item? (= "item" level)))
        parent (some :value (firsts :ead/parent))
        prov   (fn [a] (cond-> {:pass :infer :rule :rule.ead/project :derivation [rid]}
                         (seq (model/evidence-of a)) (assoc :evidence (model/evidence-of a))))
        claim  (fn [s p v a] {:kind :assertion :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                                        :provenance (model/provenance (prov a))})})
        entity (fn [id kind key & [iri]] {:kind :entity :value (model/entity (cond-> {:id id :kind kind :key key
                                                                                      :provenance (model/provenance (prov nil))}
                                                                               iri (assoc :iri iri)))})
        copy   (fn [from to] (for [a (firsts from) :when (string? (:value a))] (claim u to (:value a) a)))
        rst    (get record-set-types level)]
    (concat
     [(entity u k uk)]
     (copy :ead/unittitle :rico/title)
     (copy :ead/unitid :rico/identifier)
     (copy :ead/unitdate :rico/date)
     (copy :ead/abstract :rico/scopeAndContent)
     (copy :ead/scopecontent :rico/scopeAndContent)
     (copy :ead/bioghist :rico/history)
     (copy :ead/accessrestrict :rico/conditionsOfAccess)
     (copy :ead/physdesc :rico/recordResourceExtent)
     (when (and rst (= k :rico/RecordSet))
       (let [t (model/mint-entity-id :rico/RecordSetType [rst])]
         [(entity t :rico/RecordSetType [rst] (str rst-base rst))
          (claim u :rico/hasRecordSetType (model/reference t) nil)]))
     (when parent
       (let [[pu pk pkey] (unit-of parent in-item?)]
         [(entity pu pk pkey)
          ;; a RecordSet includes its Records; a Record has constituents
          (claim u (if in-item? :rico/isOrWasConstituentOf :rico/isOrWasIncludedIn) (model/reference pu) (first (firsts :ead/parent)))]))
     ;; a creator is named, not identified: scoped to the unit (ADR 0041)
     (mapcat (fn [a]
               (let [{:keys [name element role]} (:value/fields (:value a))
                     kind (get agent-kinds element :rico/Agent)
                     akey [(str rid) name]
                     ag   (model/mint-entity-id kind akey)]
                 [(entity ag kind akey)
                  (claim ag :rico/name name a)
                  (claim u (case role
                             nil         :rico/hasCreator
                             "collector" :rico/hasCollector
                             :rico/hasOrganicOrFunctionalProvenance)
                         (model/reference ag) a)]))
             (filter #(model/structured-value? (:value %)) (firsts :ead/creator)))
     (for [p (distinct (keep #(when (= "canon" (namespace (:predicate %))) (:predicate %)) as))
           :when (not (#{:canon/title :canon/date :canon/identifier :canon/agent :canon/note
                         :canon/role :canon/note-kind :canon/lang} p))]
       {:kind  :diagnostic
        :value (dx/loss {:category :dropped :subject rid :edge :projection :source-field p
                         :message (str (name p) " not represented in the RiC-O view (ADR 0045)")})}))))

(def rule
  "The compiled `:infer` projection of an archival unit (ADR 0045)."
  (rules/compiled-rule {:id :rule.ead/project :phase :infer :runner (comp vec runner)}))

(defn project
  "`record` with its RiC-O view: a Record or RecordSet, included in its parent's."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
