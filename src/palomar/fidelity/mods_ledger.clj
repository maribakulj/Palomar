(ns palomar.fidelity.mods-ledger
  "The audit of a MODS export by its ledger (ADR 0240), as
   `palomar.fidelity.ledger-audit` audits MARC 21's.

   The ledger says, for each fact of the record, the elements it was written
   in, or the losses that say why it was not. None of it is taken for true.
   The document is read from its XML: each top-level element is the list of
   its leaves (`leaves`), a text or an attribute that holds a value, with the
   elements around it. For each fact the audit goes to the leaves the ledger
   names, checks that the document holds them, and then that they say the
   fact:

   - a part of a statement, by the elements' own definitions: every leaf of
     its element is explained by the parts the ledger claims there, in their
     statement's order, with nothing but punctuation between
     (`statement-audit/explain`);
   - any other, by what Palomar's MODS reader makes of that very element, and
     by what MODS says of it (`standard`), a table written from the Library of
     Congress's guidelines, which calls neither the exporter nor the reader.

   A coord must be in the element of the value it qualifies. The attributes
   that say how an element is to be taken are checked too (`attribute-faults`).
   What the document says that no fact claims is invented."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.fidelity.ledger-audit :as la]
            [palomar.fidelity.statement-audit :as sa]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.record-id :as record-id]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.xml :as rx]))

;; --- the document ----------------------------------------------------------------

(defn- local [e] (name (:tag e)))
(defn- children [e] (filter map? (:content e)))
(defn- text [e] (str/join (filter string? (:content e))))
(defn- attributes [e] (into {} (map (fn [[k v]] [(name k) v])) (:attrs e)))

(defn- value-attributes
  "The attributes of the element `tag`, in the top-level element `top`, that
   hold a value of the record, in the order the export writes them; any other
   says how to take the element (`attribute-faults`)."
  [top tag]
  (case tag
    ("subject" "genre") (if (= top tag) ["lang" "authority" "valueURI"] ["valueURI"])
    "identifier"        ["displayLabel"]
    ("name" "titleInfo" "topic" "geographic" "temporal") ["valueURI"]
    nil))

(defn- leaves
  "The leaves of top-level element `e`, in document order: `{:code :value
   :chain}`, the code the path from it (`role/roleTerm`, `@valueURI`, `.` its
   own text), the chain the elements from it down to the leaf's, each `{:tag
   :n :attrs}`, `n` its position among its siblings."
  [e]
  (let [top  (local e)
        walk (fn walk [path chain n e]
               (let [as    (attributes e)
                     chain (conj chain {:tag (local e) :n n :attrs as})
                     at    (fn [x] (if path (str path "/" x) x))
                     t     (text e)]
                 (concat (for [k (value-attributes top (local e)) :when (as k)] {:code (at (str "@" k)) :value (as k) :chain chain})
                         ;; an element with nothing in it is one too
                         (when (or (not (str/blank? t)) (empty? (children e))) [{:code (or path ".") :value t :chain chain}])
                         (mapcat (fn [i c] (walk (at (local c)) chain i c)) (range) (children e)))))]
    (vec (walk nil [] 0 e))))

(defn- fields-of
  "`{[tag occurrence] {:tag :element :leaves :subfields}}`: the top-level
   elements of the first record of MODS `document`; the subfields are the
   leaves as `ledger-audit` compares a field's, `[code value]`."
  [document]
  (let [root (rx/parse-str document)
        mods (if (= "modsCollection" (local root)) (first (children root)) root)]
    (into {}
          (mapcat (fn [[tag es]]
                    (map-indexed (fn [n e] (let [ls (leaves e)] [[tag n] {:tag tag :element e :leaves ls :subfields (mapv (juxt :code :value) ls)}])) es)))
          (group-by local (children mods)))))

(defn- place-of
  "The top-level element an evidence `e` of a re-import names, `[tag
   occurrence]`: the first step of its XPath."
  [e]
  (when-let [[_ tag n] (some->> (get-in e [:selector :value]) str (re-find #"^\*\[local-name\(\)='([^']+)'\]\[(\d+)\]"))]
    [tag (dec (parse-long n))]))

(defn- readings
  "`{[tag occurrence] [{:said :context} …]}`: the canonical facts the reader
   made of each top-level element of re-imported `record`."
  [record]
  (let [context (la/contexts (:assertions record))]
    (reduce (fn [m [place r]] (update m place (fnil conj []) r))
            {}
            (for [a (:assertions record)
                  :when (and (= "canon" (namespace (:predicate a)))
                             (or (string? (:value a)) (model/structured-value? (:value a))))
                  place (distinct (keep place-of (model/evidence-of a)))
                  :let [f (ledger/fact a)]]
              [place {:said (la/said f) :context (la/full-context context f)}]))))

;; --- what MODS says ---------------------------------------------------------------

(def ^:private name-kinds
  "The kind of subject a `name` of a `@type` is."
  {"personal" :person "family" :family "corporate" :corporate "conference" :meeting})

(defn- part-kind
  "What the part of a `subject` whose chain is `chain` names."
  [[_ {:keys [tag attrs]}]]
  (case tag
    "topic" :topic "geographic" :place "temporal" :period "genre" :genre "titleInfo" :work
    "name" (name-kinds (attrs "type")) nil))

(def ^:private date-roles
  "`[date element, its type, its originInfo's eventType]` -> the event of the
   date. An `originInfo` of no `@eventType` is a publication's."
  {["dateIssued" nil nil] nil, ["dateIssued" nil "publication"] nil
   ["dateCreated" nil nil] :creation, ["dateCreated" nil "production"] :creation
   ["dateOther" nil nil] :unspecified
   ["dateOther" "production" "production"] :production
   ["dateOther" "distribution" "distribution"] :distribution
   ["dateOther" "manufacture" "manufacture"] :manufacture})

(def ^:private note-kinds
  {["abstract" nil] :abstract ["tableOfContents" nil] :contents ["targetAudience" nil] :audience
   ["note" nil] nil ["note" "performers"] :credits ["note" "creation/production credits"] :production-credits
   ["note" "bibliography"] :bibliography ["note" "system details"] :system-requirements})

(defn standard
  "What the MODS 3.7 guidelines say of the leaf `l` (`leaves`) for a fact of
   `predicate`: a map of coord to the set of its values there, `{}` when it
   says none; nil when that leaf holds no such fact."
  [{:keys [code value chain]} predicate]
  (let [{top :tag {:strs [type eventType displayLabel]} :attrs} (first chain)
        at    (get (peek chain) :attrs)
        in?   (fn [t codes] (and (= t top) (contains? codes code)))
        child (:n (second chain))
        topic? (contains? #{"subject" "genre"} top)]
    (case predicate
      :canon/title          (when (and (in? "titleInfo" #{"title"}) (nil? type)) {})
      :canon/uniform-title  (when (and (in? "titleInfo" #{"title"}) (= "uniform" type)) {})
      :canon/agent          (cond (and (in? "originInfo" #{"publisher"}) (contains? #{nil "publication"} eventType)) {:canon/role #{:publisher}}
                                  (in? "name" #{"namePart"}) {}
                                  (and (in? "name" #{"role/roleTerm"}) (= ["text" "marcrelator" "creator"] [(at "type") (at "authority") value]))
                                  {:canon/role #{:creator}})
      :canon/relator        (when (and (in? "name" #{"role/roleTerm"}) (= ["code" "marcrelator"] [(at "type") (at "authority")])) {})
      :canon/agent-authority (when (in? "name" #{"@valueURI"}) {})
      :canon/agent-id       (when (in? "name" #{"nameIdentifier"}) {})
      :canon/date           (let [k [code (at "type") eventType]]
                              (when (and (= "originInfo" top) (contains? date-roles k)) {:canon/role #{(date-roles k)}}))
      :canon/identifier     (when (or (in? "identifier" #{"."}) (and (in? "relatedItem" #{"identifier"}) (= "constituent" type))) {})
      :canon/digital-object (when (in? "location" #{"url"}) {})
      :canon/note           (cond (in? "originInfo" #{"frequency"}) {:canon/note-kind #{:frequency}}
                                  (and (= "." code) (contains? note-kinds [top type])) {:canon/note-kind #{(note-kinds [top type])}})
      :canon/rights         (when (and (in? "accessCondition" #{"."}) (= "use and reproduction" type))
                              (case displayLabel
                                nil {:canon/rights-scope #{nil}} "digital reproduction" {:canon/rights-scope #{:digital-surrogate}} nil))
      :canon/subject        (cond (in? "genre" #{"."}) {:canon/subject-kind #{:genre} :canon/subject-relation #{:form}}
                                  (and (= "subject" top) (not (str/includes? code "@")))
                                  (when-let [k (part-kind chain)]
                                    ;; the first child names it, the following subdivide it
                                    (if (= 0 child) {:canon/subject-kind #{k} :canon/subject-relation #{:about}} {})))
      :canon/subject-subdivision (when (and (= "subject" top) (pos? (or child 0)))
                                   (when-let [k ({"topic" :topic "geographic" :place "temporal" :period "genre" :form} code)]
                                     {:canon/subject-subdivision #{k}}))
      :canon/subject-scheme (when (and topic? (= "@authority" code)) {})
      :canon/subject-id     (when (and topic? (= "@valueURI" code)) {})
      :canon/subject-element-id (when (and (= "subject" top) (= 2 (count chain)) (str/ends-with? code "/@valueURI")) {})
      :canon/lang           (when (and topic? (= "@lang" code)) {})
      nil)))

(defn- title-told?
  "Whether the leaf `l` says what the title part `p` of statement `s` is where
   its source subfield does not (the `$b` of a MARC 21 245): by the mark the
   title before it ends with, a parallel title after `=`, another one after
   `;`, and other title information after any other."
  [l {:keys [parts]} {:keys [kind order]}]
  (or (not= :remainder kind)
      (let [before (last (filter #(and (= :proper (:kind %)) (< (:order %) order)) parts))
            mark   (second (re-find #"([=;])\s*$" (str (:text before))))
            [info] (:chain l)]
        (= (case mark "=" ["title" "translated"] ";" ["title" nil] ["subTitle" nil])
           (let [el (:tag (peek (:chain l)))] [el (when (= "title" el) (get-in info [:attrs "type"]))])))))

(defn- whole-in?
  "Whether the leaf at `i` of `leaves` holds `t`, the text of a part, with
   every sign of it but the mark that introduces its neighbour: `C++` is not
   `C`. A title may have its first characters in the `nonSort` before it."
  [leaves i t]
  (let [{:keys [value chain]} (nth leaves i)
        text (if (= "nonSort" (:tag (peek chain)))
               (str value (:value (get leaves (inc i))))
               (str (when (and (pos? i) (= "nonSort" (:tag (peek (:chain (nth leaves (dec i))))))) (:value (nth leaves (dec i)))) value))
        bare (fn [s] (-> (la/norm (str s)) (str/replace #"^[\s/:;=,+.\-–—|]+" "") (str/replace #"(\s*[/:;=,]|\s+\+)\s*$" "") str/trim))]
    (str/includes? (la/norm text) (bare t))))

(defn- one-title-each?
  "Whether the title parts of each element (`told`, `[leaf part]`, parts of
   statement `s`) are of one title: its first and those that follow it up to
   the next. In a series, each `titleInfo` has one."
  [{:keys [area parts]} told]
  (let [starts (case area
                 :title  (into #{} (keep (fn [{:keys [kind order] :as p}]
                                           (when (or (#{:proper :further :other-author :parallel} kind)
                                                     (and (= :remainder kind)
                                                          (not (title-told? {:chain [{:tag "titleInfo" :attrs {}} {:tag "subTitle" :attrs {}}]} {:parts parts} p))))
                                             order)))
                               parts)
                 (:series :series-entry) (into #{} (keep #(when (#{:title :parallel} (:kind %)) (:order %))) parts)
                 nil)
        title  (fn [p] (max 1 (count (filter #(<= % (:order p)) starts))))]
    (or (nil? starts)
        (every? (fn [ps] (>= 1 (count (distinct (map title ps)))))
                (vals (update-vals (group-by (fn [[l _]] (let [t (second (:chain l))] (when (and (not= :title area) (= "titleInfo" (:tag t))) (:n t))))
                                             (filter (fn [[l _]] (or (= :title area) (= "titleInfo" (:tag (second (:chain l)))))) told))
                                   (partial map second)))))))

(defn- numbered-right?
  "Whether the fact `[_ predicate value]`, one of an element of a heading,
   is at the child of its `subject` that is that element: the entry element
   first, then the subdivisions in order."
  [[_ predicate value] {:keys [chain]}]
  (or (not (contains? #{:canon/subject-subdivision :canon/subject-element-id} predicate))
      (= (get-in value [:value/fields :order]) (:n (second chain)))))

;; --- identifiers -------------------------------------------------------------------

(def ^:private number-types
  "Source format and field of a number -> the MODS `identifier/@type` of that
   kind of number, one or by the field's first indicator."
  (let [by-ind1 {"0" "issue number" "1" "matrix number" "2" "music plate" "3" "music publisher" "4" "videorecording identifier"}]
    {[:marc21 "010"] "lccn" [:marc21 "020"] "isbn" [:marc21 "022"] "issn" [:marc21 "028"] by-ind1
     [:unimarc "010"] "isbn" [:unimarc "011"] "issn" [:unimarc "013"] "ismn" [:unimarc "071"] by-ind1 [:unimarc "073"] "ean"
     [:intermarc "020"] "isbn" [:intermarc "022"] "issn" [:intermarc "024"] "ismn" [:intermarc "038"] "ean"
     [:intermarc "027"] "matrix number" [:intermarc "023"] {"1" "music publisher" "2" "music plate"}}))

(def ^:private name-types
  "Source format and field of a name -> the MODS `name/@type`s it may have; a
   field not here, or one of no stated kind, is not checked. A UNIMARC 71X
   tells no meeting from a body in the BnF's records, and is a body."
  {[:marc21 "100"] #{"personal" "family"} [:marc21 "700"] #{"personal" "family"}
   [:marc21 "110"] #{"corporate"} [:marc21 "710"] #{"corporate"} [:marc21 "111"] #{"conference"} [:marc21 "711"] #{"conference"}
   [:unimarc "700"] #{"personal"} [:unimarc "701"] #{"personal"} [:unimarc "702"] #{"personal"}
   [:unimarc "710"] #{"corporate"} [:unimarc "711"] #{"corporate"} [:unimarc "712"] #{"corporate"}
   [:unimarc "720"] #{"family"} [:unimarc "721"] #{"family"} [:unimarc "722"] #{"family"}
   [:intermarc "100"] #{"personal" "family"} [:intermarc "700"] #{"personal" "family"}
   [:intermarc "110"] #{"corporate"} [:intermarc "710"] #{"corporate"}})

(defn- name-type-ok?
  "Whether the `@type` of the leaf `l` of a `name` is one a source field of
   `ls` states (`name-types`, a MODS name's own)."
  [fmt ls l]
  (let [{:keys [tag attrs]} (first (:chain l)) type (attrs "type")
        of    (fn [loc] (or (name-types [fmt (:tag loc)]) (when (:name-type loc) #{(:name-type loc)})))
        wants (keep of ls)]
    (or (not= "name" tag) (empty? wants) (boolean (some #(contains? % type) wants)))))

(defn- formed?
  "Whether `v`, or the number before what it says in parentheses, has the form
   of an identifier of `type`."
  [type v]
  (let [ok? (fn [v]
              (let [ds (str/replace (str v) #"[\s\p{Pd}]" "")]
                (case type
                  "isbn" (re-matches #"(\d{9}|\d{12})[\dXx]" ds)
                  "issn" (re-matches #"\d{7}[\dXx]" ds)
                  "ean"  (or (re-matches #"\d{8}|\d{13}" ds)
                             (and (re-matches #"\d{12}" ds)
                                  (let [[odd even] (apply map + (partition 2 (map #(- (int %) 48) ds)))] (zero? (rem (+ (* 3 odd) even) 10)))))
                  true)))]
    (boolean (or (ok? v) (some-> (re-matches #"([^(]+?)\s*\(.*\)\s*" (str v)) second ok?)))))

(defn- number-type
  "The `identifier/@type` of a number read from the source field `loc` of
   format `fmt`, or nil."
  [fmt loc]
  (let [t (number-types [fmt (:tag loc)])] (if (map? t) (t (str (:ind1 loc))) t)))

(defn- number-ok?
  "Whether the `identifier` of attributes `as` says what the number `v` read
   from the source field `loc` of format `fmt` is: its type, and that it is
   invalid when it has not that type's form."
  [fmt loc v as]
  (let [type (number-type fmt loc)]
    (and (= type (as "type"))
         (= (as "invalid") (when-not (formed? type v) "yes")))))

;; --- attributes ---------------------------------------------------------------------

(def ^:private known-attributes
  "The attributes each element may have; what most of them say is judged with
   the fact the element holds (`standard`, `statement-audit/meanings`)."
  {"titleInfo" #{"type" "valueURI"} "note" #{"type"} "form" #{"authority"} "originInfo" #{"eventType"}
   "placeTerm" #{"type" "authority"} "dateOther" #{"type" "encoding" "point"} "relatedItem" #{"type"}
   "identifier" #{"type" "invalid" "displayLabel"} "language" #{"objectPart"} "languageTerm" #{"type" "authority"}
   "name" #{"type" "valueURI"} "roleTerm" #{"type" "authority"} "accessCondition" #{"type" "displayLabel"}
   "subject" #{"lang" "authority" "valueURI"} "genre" #{"lang" "authority" "valueURI"}
   "topic" #{"valueURI"} "geographic" #{"valueURI"} "temporal" #{"valueURI"}})

(defn- attribute-faults
  "`[name value]` for each attribute of the leaves of `field` that says what
   no fact does: one the element may not have; a machine form that is none, or
   the wrong bound of a period, of a coded date; the code list of a language,
   another than the one its source field names; a term of the cataloguing
   rules that the source does not give as one; a non-filing prefix its source
   does not count. `held` gives the `[statement part]` a leaf holds, by its
   index."
  [{:keys [leaves]} held]
  (concat
   (for [{:keys [chain]} leaves {t :tag as :attrs} chain [k v] as
         :when (not (contains? (known-attributes t) k))]
     [(str t ".@" k) v])
   (for [[i {:keys [value chain]}] (map-indexed vector leaves)
         :let [[s p] (first (held i))
               {t :tag as :attrs} (peek chain)
               locator (:locator s)
               codes  (fn [c] (into #{} (keep (fn [[k v]] (when (= c k) v))) (:subfields locator)))
               bounds (count (filter #(= "dateOther" (:tag (peek (:chain %)))) leaves))
               want   (case t
                        "dateOther"    (if (= :coded-date (:area s))
                                         {"encoding" (if (re-matches #"\d{4}" (str value)) "w3cdtf" "none")
                                          "point"    (when (< 1 bounds) ({:first "start" :second "end"} (:kind p)))}
                                         {"encoding" nil "point" nil})
                        "languageTerm" {"type" "code" "authority" (when-not (and (= "7" (:ind2 locator)) (seq (codes "2"))) "iso639-2b")}
                        "form"         {"authority" (when (and (= "245" (:tag locator)) (contains? (codes "h") (:text p))) "gmd")}
                        nil)]
         [k v] want
         :when (not= v (as k))]
     [(str t ".@" k) (str (as k))])
   (when-let [[i l] (some (fn [[i l]] (when (= "nonSort" (:tag (peek (:chain l)))) [i l])) (map-indexed vector leaves))]
     (let [{{:keys [filing tag ind2]} :locator parts :parts} (ffirst (held i))
           n (or filing (when (= "245" tag) (parse-long (str/replace (str ind2) #"\D" "0"))))]
       (when-not (and (= (:order (second (first (held i)))) (:order (first parts))) (= n (count (:value l))))
         [["titleInfo.nonSort" (:value l)]])))
   ;; nor is a prefix its source counts left unsaid, where it ends a word
   (when-let [[s p] (when (= "titleInfo" (:tag (first (:chain (first leaves))))) (first (held 0)))]
     (let [{:keys [filing tag ind2]} (:locator s)
           t (str (:text p))
           n (or filing (when (= "245" tag) (parse-long (str/replace (str ind2) #"\D" "0"))) 0)]
       (when (and (= :title (:area s)) (= (:order p) (:order (first (:parts s)))) (= "title" (:code (first leaves)))
                  (< 0 n (count (str/replace t #"\s*[/:;=,]\s*$" ""))) (re-find #"[\s'’\-\[(\"«]$" (subs t 0 n)))
         [["titleInfo.nonSort" ""]])))))

(defn- outside
  "`[name value]` for what MODS `document` says around its elements: a text
   beside them, an attribute of the record or of the collection but the
   version the export writes."
  [document]
  (let [root (rx/parse-str document)
        coll? (= "modsCollection" (local root))]
    (for [[e as] (if coll? [[root {}] [(first (children root)) {"version" "3.7"}]] [[root {"version" "3.7"}]])
          :when e
          [nm v] (concat (when-not (str/blank? (text e)) [[(local e) (str/trim (text e))]])
                         (for [k (distinct (concat (keys as) (keys (attributes e)))) :let [v ((attributes e) k)] :when (not= v (as k))]
                           [(str (local e) ".@" k) (str v)]))]
      [nm v])))

;; --- what a loss says ---------------------------------------------------------------

(defn- tells?
  "Whether `loss` is about the fact `f`: of its field and, when it gives a
   value, of that value; of the value a coord qualifies, which `stated` (the
   facts of the record) has on the same subject; or of a coord of `f`. A loss
   that names a fact and says another is no account of it."
  [stated [s p v] loss]
  (let [field (dx/loss-source-field loss)
        said  (get-in loss [:detail :loss/value])
        same? (fn [v]
                (let [fs (:value/fields v)]
                  (cond (not (or (string? said) (map? said))) true
                        (map? said) (= said (select-keys fs (keys said)))
                        :else (= (la/norm said) (la/norm (if fs (:text fs) v))))))]
    (cond
      (= field p)                                 (same? v)
      (contains? (cov/coord-bases p) field)       (boolean (some (fn [[_ q w]] (and (= q field) (same? w))) (stated s)))
      (contains? (cov/coord-bases field #{}) p)   (same? v)
      :else                                       false)))

;; --- the judgement --------------------------------------------------------------------

(defn judge
  "Judge a MODS export: `entries` is its ledger, `record` what it exports,
   `output` its document and `back` the record that reads back as, nil when
   nothing was written. Returns what `ledger-audit/judge` does."
  [entries record output back]
  (let [fields  (if back (fields-of output) {})
        stated  (group-by first (map ledger/fact (:assertions record)))
        times   (frequencies (map ledger/fact (:assertions record)))
        entries (into {} (map (fn [[f e]] [f (cond-> e (:losses e) (update :losses (partial filterv #(tells? stated f %))))])) (la/aligned entries fields))
        read-at (if back (readings back) {})
        context (la/contexts (:assertions record))
        fmt     (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record))
        locs    (into {} (map (juxt :id :locator)) (:fragments record))
        source  (reduce (fn [m a] (update m (ledger/fact a) (fnil into #{}) (keep :fragment (model/evidence-of a)))) {} (:assertions record))
        ;; each part of a statement, with the statement it is of
        parts   (into {} (for [s (statements/occurrences record) p (:parts s)]
                           [[(:fragment s) :canon/statement-part (model/structured p)] [s p]]))
        el-of   (juxt :tag :occurrence)
        leaf    (fn [p] (get-in fields [(el-of p) :leaves (:index p)]))
        claims  (for [[f {:keys [at]}] entries p at] [p f])
        by-leaf (reduce (fn [m [p f]] (update-in m [(el-of p) (:index p)] (fnil conj []) f)) {} claims)
        facts-in (fn [place] (distinct (mapcat val (by-leaf place))))
        ;; an element that holds a statement holds one, and its claimed parts
        ;; explain every leaf of it
        explained?
        (memoize
         (fn [place]
           (let [fs (facts-in place) sps (map parts fs)]
             (boolean
              (and (every? some? sps) (= 1 (count (distinct (map (comp :fragment first) sps))))
                   (let [s    (ffirst sps)
                         mine (into #{} (map (comp :order second)) sps)
                         e    (get-in fields [place :element])
                         got  (sa/explain e (sa/mods-leaves e) s (into #{} (comp (map :order) (remove mine)) (:parts s)))]
                     (and got (= mine (set got))))
                   (every? (fn [[i fs]]
                             (let [l (get-in fields [place :leaves i])]
                               (and (every? #(apply title-told? l (parts %)) fs)
                                    (every? #(whole-in? (get-in fields [place :leaves]) i (:text (second (parts %)))) fs))))
                           (by-leaf place))
                   (one-title-each? (ffirst sps) (for [[i fs] (by-leaf place) f fs] [(get-in fields [place :leaves i]) (second (parts f))])))))))
        ;; the elements each value is written in, by its subject
        homes   (reduce (fn [m [[s p _] {:keys [at]}]] (update m [s p] (fnil into #{}) (map el-of) at)) {} entries)
        at-home? (fn [[s p _ :as f] at]
                   (if (= "canon" (namespace p))
                     (if-let [bases (when-not (= :canon/statement-part p) (cov/coord-bases p))]
                       (let [hs (into #{} (mapcat #(homes [s %])) bases)] (every? #(contains? hs (el-of %)) at))
                       true)
                     ;; a native written as it is qualifies an identifier of its field
                     (every? (fn [pl] (some #(and (= :canon/identifier (second %)) (some (source f) (source %))) (facts-in (el-of pl)))) at)))
        ;; the agents whose functions make them no author
        no-author (into #{} (for [o (agents/occurrences record) :when (and (= :creator (:role o)) (not= :creator (agents/written-role o)))]
                              [(agents/subject o) (:name o)]))
        ;; each `identifier` says what one of the fields the number was read
        ;; from says it is, and each of those fields is said, where the number
        ;; is written as often; written once, it has a type if one gives it
        numbers? (fn [f at]
                   (let [at  (remove #(= "part/text" (:code %)) at)
                         as  (map (comp :attrs peek :chain leaf) at)
                         ls  (keep locs (source f))
                         ok? (fn [l a] (number-ok? fmt l (nth f 2) a))]
                     (if (seq ls)
                       (and (every? (fn [a] (some #(ok? % a) ls)) as)
                            (if (< (count at) (count ls))
                              (or (some #(% "type") as) (not-any? (fn [l] (some-> (number-type fmt l) (formed? (nth f 2)))) ls))
                              (every? (fn [l] (some #(ok? l %) as)) ls)))
                       (every? #(= {} (dissoc % "displayLabel")) as))))
        ;; whether the leaf `l` at `p`, what a number is the number of, says
        ;; nothing but the qualifiers claimed there and what the number itself
        ;; says in parentheses
        qualifier?
        (fn [p l]
          (let [fs   (get-in by-leaf [(el-of p) (:index p)])
                told (mapcat (fn [[_ q v]] (if (= :canon/identifier q) (la/words (second (re-find #"\((.*)\)" v))) (la/words v)))
                             (concat fs (filter #(= :canon/identifier (second %)) (facts-in (el-of p)))))]
            (and (seq fs) (every? (fn [[w n]] (<= n (get (frequencies told) w 0))) (frequencies (la/words (:value l)))))))
        ;; what the fact `f` is at the place `p`, of norm `n` (`standard`), alone
        written-at
        (fn [[_ predicate value :as f] losses p n]
          (let [mine (la/full-context context f)
                here (for [r (read-at (el-of p)) :when (= (la/said f) (:said r))] (:context r))
                diff (fn [theirs] (for [c (distinct (concat (keys mine) (keys theirs))) :when (not= (mine c) (theirs c))] c))
                r    (when (and n (seq here)) (apply min-key (comp count diff) here))
                ;; where MODS says another thing than the reader's context, that
                r    (when r (reduce (fn [r [c vs]] (if (contains? vs (r c)) r (assoc r c (first vs)))) r n))]
            (if-not r
              {:class (if (seq here) :misread :misplaced)}
              (let [ds (diff r) cs (map #(la/context-loss losses predicate %) ds)]
                (cond (and (= :canon/agent predicate) (= :creator (:canon/role r)) (no-author [(first f) value])) {:class :misread :read r}
                      (empty? ds)                                                                                {:class :present}
                      (and (every? some? cs) (not-any? #(la/overstates? % (mine %) (r %) r) ds))                   {:class :weakened :loss (first cs)}
                      :else                                                                                      {:class :misread :read r})))))
        written
        (fn [[_ predicate value :as f] {:keys [at losses]}]
          (let [ls    (map leaf at)
                norms (delay (map #(standard % predicate) ls))]
            (cond
              (not (and (every? #(la/holds? fields %) at) (at-home? f at) (every? #(numbered-right? f %) ls)))
              {:class :misplaced}

              (not= "canon" (namespace predicate))
              {:class (if (every? (fn [[p l]] (and (la/word-in? (:value l) value) (qualifier? p l))) (map vector at ls)) :present :misplaced)}

              ;; written more often than the record states it
              (< (times f 1) (count (distinct (map el-of at))))
              {:class :misread}

              ;; written, and said not to be
              (some #(and (= predicate (dx/loss-source-field %)) (= :value (dx/loss-aspect %))) losses)
              {:class :misread}

              (and (= :canon/agent predicate) (not-every? #(name-type-ok? fmt (keep locs (source f)) %) ls))
              {:class :misread}

              (parts f)
              {:class (if (every? (comp explained? el-of) at) :present :misread)}

              ;; a code of a trade list, a note that is no subject
              (and (= :canon/subject predicate) (every? #(= ["note" "index term"] [(:tag (first (:chain %))) (get-in (first (:chain %)) [:attrs "type"])]) ls))
              (if-let [l (when (every? #(= (la/norm value) (la/norm (:value %))) ls) (la/context-loss losses predicate :canon/subject-relation))]
                {:class :weakened :loss l}
                {:class :misread})

              (and (= :canon/identifier predicate) (not (numbers? f at)))
              {:class :misread}

              ;; a number the reader leaves out: an invalid one, a part's
              (and (= :canon/identifier predicate)
                   (every? #(or (= "relatedItem" (:tag (first (:chain %)))) (= "yes" (get-in (peek (:chain %)) [:attrs "invalid"]))) ls))
              {:class (if (every? (fn [[p n l]] (if (= "part/text" (:code l))
                                                  (qualifier? p l)
                                                  (and n (= (la/norm value) (la/norm (:value l))))))
                                  (map vector at @norms ls))
                        :present :misread)}

              ;; each place says it, and none hides what another says
              :else (apply max-key (comp {:present 0 :weakened 1 :misplaced 2 :misread 3} :class)
                           (map (fn [p n] (written-at f losses p n)) at @norms)))))

        ;; what a fact says as a text: a part's, an authority number, a string
        text-of (fn [[_ _ v :as f]] (if-let [[_ p] (parts f)] (:text p) (if (model/structured-value? v) (or (get-in v [:value/fields :text]) (get-in v [:value/fields :id])) v)))
        of
        (fn of [[_ predicate value :as f]]
          (let [{:keys [at through losses] :as e} (entries f)]
            (cond
              (nil? e)      {:class :silent}
              (seq at)      (written f e)
              (seq through)
              (let [js   (map (juxt identity of) through)
                    done (filter (comp #{:present :weakened} :class second) js)
                    v    (cond-> value (contains? subjects/heading-natives predicate) subjects/coded-label)
                    ;; a title, a date or a publisher its statement's parts say: what they say is what it is
                    said? (if (= "canon" (namespace predicate))
                            (let [ws (mapcat (comp la/words text-of) through)]
                              (and (every? parts through)
                                   (if (seq (la/words v)) (every? (set ws) (la/words v)) (= (la/norm v) (la/norm (str/join " " (map text-of through)))))))
                            (some (fn [o] (let [t (text-of o)] (or (= (la/norm v) (la/norm t)) (la/word-in? t v) (and (parts o) (la/word-in? v t))
                                                                   ;; several codes run together
                                                                   (and (parts o) (= :language (:area (first (parts o)))) (str/includes? v t))
                                                                   (la/word-in? (la/text-at fields (:at (entries o))) v))))
                                  (map first js)))]
                (cond (not said?)                                                 {:class :misplaced}
                      (some (comp #{:misread :misplaced :silent} :class second) js) {:class (if (seq done) :misread :misplaced)}
                      (seq done)                                                  {:class :present}
                      :else                                                       (second (first js))))
              :else         (if-let [l (la/absence-loss losses predicate)] {:class :reported :loss l} {:class :silent}))))
        id      (record-id/source-identifier record)
        own?    (fn [[tag n] {:keys [code value chain]}]
                  (and (= ["recordInfo" 0 "recordIdentifier" 0] [tag n code (:n (peek chain))]) (= (la/norm value) (la/norm id))))
        ;; a role term that repeats its name's own adds nothing
        again?  (fn [place {:keys [code value]}]
                  (and (= "name" (first place)) (= "role/roleTerm" code)
                       (some (fn [[i fs]] (let [l (get-in fields [place :leaves i])] (and (seq fs) (= [code value] [(:code l) (:value l)])))) (by-leaf place))))
        named   (fn [tag code] (keyword "mods" (cond-> tag (not= "." code) (str "." (str/replace code "/" ".")))))]
    {:of of
     :invented
     (vec (distinct
           (concat
            (for [[place {:keys [tag leaves]}] (sort-by key fields) [i l] (map-indexed vector leaves)
                  :when (and (empty? (get-in by-leaf [place i])) (not (own? place l)) (not (again? place l)))]
              {:predicate (named tag (:code l)) :value (la/norm (:value l))})
            ;; the record's own identifier, when it is not there
            (when (and back id (not-any? (fn [[place {:keys [leaves]}]] (some #(own? place %) leaves)) fields))
              [{:predicate :mods/recordInfo.recordIdentifier :value ""}])
            (for [[nm v] (when back (outside output))] {:predicate (keyword "mods" nm) :value v})
            (for [[place field] (sort-by key fields)
                  [nm v] (attribute-faults field (fn [i] (keep parts (get-in by-leaf [place i]))))]
              {:predicate (keyword "mods" nm) :value v})
            (for [[place rs] (sort-by key read-at)
                  :let [fs (facts-in place) said (into #{} (map la/said) fs)]
                  ;; a statement's element is judged by its parts, and a
                  ;; trade code's note is read as a note
                  :when (not (some parts fs))
                  {[p v :as s] :said c :context} rs
                  :when (not (or (contains? said s)
                                 (and (= :canon/note p) (= "index term" (get-in fields [place :leaves 0 :chain 0 :attrs "type"])) (contains? said [:canon/subject v]))))]
              (cond-> {:predicate p :value v} (:canon/role c) (assoc :role (:canon/role c)))))))}))
