(ns palomar.fidelity.mods-ledger
  "The audit of a MODS export by its ledger (ADR 0300), as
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
  (:require [clojure.data.xml :as xml]
            [clojure.set :as set]
            [clojure.string :as str]
            [palomar.agent-equivalence :as eq]
            [palomar.diagnostics :as dx]
            [palomar.fidelity.ledger-audit :as la]
            [palomar.fidelity.marc21-description :as md]
            [palomar.fidelity.statement-audit :as sa]
            [palomar.fidelity.wording :as wording]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.content :as content]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.record-id :as record-id]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.statements :as statements]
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
    "classification"    ["edition" "displayLabel"]
    "titleInfo"         (if (= top tag) ["displayLabel"] ["valueURI"])
    ("name" "topic" "geographic" "temporal") ["valueURI"]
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
  [[_ {:keys [tag attrs]} {leaf :tag}]]
  (case tag
    "topic" :topic "geographic" :place "temporal" :period "genre" :genre
    "titleInfo" (when (= "title" leaf) :work)
    "name" (when (= "namePart" leaf) (name-kinds (attrs "type"))) nil))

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
   ["note" "bibliography"] :bibliography ["note" "system details"] :system-requirements ["note" "thesis"] :thesis
   ["accessCondition" "restriction on access"] :access})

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
                                  (and (in? "name" #{"namePart"}) (nil? (at "type"))) {}
                                  (and (in? "name" #{"role/roleTerm"}) (= ["text" "marcrelator" "creator"] [(at "type") (at "authority") value]))
                                  {:canon/role #{:creator}})
      :canon/relator        (when (and (in? "name" #{"role/roleTerm"}) (= ["code" "marcrelator"] [(at "type") (at "authority")])) {})
      :canon/agent-authority (when (or (in? "name" #{"@valueURI"}) (and (in? "name" #{"nameIdentifier"}) (= "local" (at "type")))) {})
      :canon/agent-id       (when (and (in? "name" #{"nameIdentifier"}) (nil? (at "type"))) {})
      :canon/date           (let [k [code (at "type") eventType]]
                              (when (and (= "originInfo" top) (contains? date-roles k)) {:canon/role #{(date-roles k)}}))
      :canon/identifier     (when (or (in? "identifier" #{"."}) (and (in? "relatedItem" #{"identifier"}) (= "constituent" type))) {})
      :canon/digital-object (when (in? "location" #{"url"}) {})
      :canon/note           (cond (in? "originInfo" #{"frequency"}) {:canon/note-kind #{:frequency}}
                                  (and (in? "location" #{"holdingSimple/copyInformation/note"}) (nil? (at "type"))) {:canon/note-kind #{:holding}}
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
  [l {:keys [area parts]} {:keys [kind order]}]
  (if (not= :remainder kind)
    ;; a title is marked as a translation when its field says it is parallel
    (or (not= :title area) (not= "title" (:tag (peek (:chain l))))
        (= (= :parallel kind) (= "translated" (get-in (first (:chain l)) [:attrs "type"]))))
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

(defn- part-words
  "The text the leaf `l` has for the part `p` of statement `s`: in a note, the
   name in `lang` of the country `p` codes; elsewhere that of `p` as it is."
  [lang {:keys [chain]} {:keys [area]} {:keys [text]}]
  (or (when (= [:country "note"] [area (:tag (first chain))]) (code-names/country text lang)) text))

(defn- title-starts
  "The orders of the parts of a title or series statement that start a title."
  [{:keys [area parts]}]
  (case area
    :title (into #{} (keep (fn [{:keys [kind order] :as p}]
                             (when (or (#{:proper :further :other-author :parallel} kind)
                                       (and (= :remainder kind)
                                            (not (title-told? {:chain [{:tag "titleInfo" :attrs {}} {:tag "subTitle" :attrs {}}]} {:area area :parts parts} p))))
                               order)))
                 parts)
    (:series :series-entry) (into #{} (keep #(when (#{:title :parallel} (:kind %)) (:order %))) parts)
    nil))

(defn- one-title-each?
  "Whether the title parts of each element (`told`, `[leaf part]`, parts of
   statement `s`) are of one title: its first and those that follow it up to
   the next. In a series, each `titleInfo` has one."
  [{:keys [area] :as s} told]
  (let [starts (title-starts s)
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
     [:unimarc "010"] "isbn" [:unimarc "011"] "issn" [:unimarc "013"] "ismn" [:unimarc "071"] by-ind1 [:unimarc "016"] "isrc" [:unimarc "073"] "ean"
     [:intermarc "030"] "isrc" [:intermarc "020"] "isbn" [:intermarc "022"] "issn" [:intermarc "024"] "ismn" [:intermarc "038"] "ean"
     [:intermarc "027"] "matrix number" [:intermarc "023"] {"1" "music publisher" "2" "music plate"}}))

(def ^:private name-types
  "Source format and field of a name -> the MODS `name/@type`s it may have; a
   field not here, or one of no stated kind, is not checked. A body of a BnF
   format may be a meeting (`kinds-of`)."
  {[:marc21 "100"] #{"personal" "family"} [:marc21 "700"] #{"personal" "family"}
   [:marc21 "110"] #{"corporate"} [:marc21 "710"] #{"corporate"} [:marc21 "111"] #{"conference"} [:marc21 "711"] #{"conference"}
   [:unimarc "700"] #{"personal"} [:unimarc "701"] #{"personal"} [:unimarc "702"] #{"personal"}
   [:unimarc "710"] #{"corporate"} [:unimarc "711"] #{"corporate"} [:unimarc "712"] #{"corporate"}
   [:unimarc "720"] #{"family"} [:unimarc "721"] #{"family"} [:unimarc "722"] #{"family"}
   [:intermarc "100"] #{"personal" "family"} [:intermarc "700"] #{"personal" "family"}
   [:intermarc "110"] #{"corporate"} [:intermarc "710"] #{"corporate"}})

(defn- kinds-of
  "The `types` of a name read from the source field `loc` of format `fmt`: a body
   of a BnF format with the number of a meeting, or its date and its place, and no
   unit, is a conference; a UNIMARC name whose `$c` says so is a family's."
  [types fmt {:keys [subfields]}]
  (let [family? (and (= :unimarc fmt) (= #{"personal"} types) (some (fn [[c v]] (and (= "c" c) (re-find #"(?iu)\bfamille\b" (str v)))) subfields))
        [number date place] ({:intermarc ["i" "d" "l"] :unimarc ["d" "f" "e"]} fmt)
        has (into #{} (keep (fn [[c v]] (when-not (str/blank? (str v)) c))) subfields)]
    (if family? #{"family"} (if (and number (= #{"corporate"} types) (not (has "b")) (or (has number) (and (has date) (has place)))) #{"conference"} types))))

(defn- name-type-ok?
  "Whether the `@type` of the leaf `l` of a `name` is one a source field of
   `ls` states (`name-types`, a MODS name's own)."
  [fmt ls l]
  (let [{:keys [tag attrs]} (first (:chain l)) type (attrs "type")
        of    (fn [loc] (or (some-> (name-types [fmt (:tag loc)]) (kinds-of fmt loc)) (when (:name-type loc) #{(:name-type loc)})))
        wants (keep of ls)]
    (or (not= "name" tag) (empty? wants) (boolean (some #(contains? % type) wants)))))

(defn- formed?
  "Whether `v`, or the number before what it says in parentheses, has the form
   of an identifier of `type`."
  [type v]
  (let [ok? (fn [v]
              (let [ds  (str/replace (str v) #"[\s\p{Pd}]" "")
                    sum (fn [weights s] (reduce + (map * weights (map #(if (#{\X \x} %) 10 (- (int %) 48)) s))))]
                (case type
                  ;; its last digit is the check of the others
                  "isbn" (let [n (str/replace ds #"(?i)^ISBN:?" "")]
                           (or (and (re-matches #"\d{9}[\dXx]" n) (zero? (rem (sum [10 9 8 7 6 5 4 3 2 1] n) 11)))
                               (and (re-matches #"97[89]\d{10}" n) (zero? (rem (sum (cycle [1 3]) n) 10)))))
                  "isrc" (re-matches #"[A-Za-z]{2}[A-Za-z\d]{3}\d{7}" ds)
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

(defn- known-attributes
  "The attributes the last element of `chain` may have, in the top-level element
   the chain starts with, for what that one holds: a part of a statement of
   `area`, or none; `leaf` is the element its text is in. What they say is judged with the fact the element holds
   (`standard`, `statement-audit/meanings`) or below; any other is one the record
   says nothing of."
  [chain area leaf]
  (let [[{top :tag {:strs [type]} :attrs} & inner] chain
        tag  (:tag (peek chain))
        item (when (= "relatedItem" top) (case area (:host :series :series-entry :related) area (if (= "constituent" type) :constituent :translation)))]
    (if (empty? inner)
      (case top
        "titleInfo"       (cond (= :variant area) #{"type" "otherType" "displayLabel"} (= "uniform" type) #{"type"} :else #{"type" "supplied"})
        "note"            (if (= :country area) #{"displayLabel"} #{"type"})
        "originInfo"      (if (and (contains? #{:publication nil} area) (not= "frequency" leaf)) #{"eventType"} #{})
        "relatedItem"     (case item :related #{"type" "otherType" "displayLabel"} :translation (if type #{"type"} #{"otherType"}) #{"type"})
        "identifier"      #{"type" "invalid" "displayLabel"}
        "language"        #{"objectPart"}
        "classification"  #{"authority" "edition" "displayLabel"}
        "name"            #{"type" "valueURI"}
        "abstract"        #{"displayLabel"}
        "accessCondition" (if (= "use and reproduction" type) #{"type" "displayLabel"} #{"type"})
        ("subject" "genre") #{"lang" "authority" "valueURI"}
        #{})
      (case [top tag]
        ["originInfo" "placeTerm"]     #{"type" "authority"}
        ["originInfo" "dateOther"]     #{"type" "encoding" "point"}
        ["physicalDescription" "form"] #{"authority"}
        ["location" "note"]            #{"type"}
        ["name" "namePart"]            #{"type"}
        ["name" "nameIdentifier"]      #{"type"}
        ["name" "roleTerm"]            #{"type" "authority" "authorityURI"}
        ["relatedItem" "titleInfo"]    (if (= :series item) #{"type"} #{})
        ["relatedItem" "note"]         #{"type"}
        ["relatedItem" "identifier"]   (if (= :constituent item) #{"type" "invalid"} #{"type"})
        (["language" "languageTerm"] ["relatedItem" "languageTerm"]) #{"type" "authority"}
        ["subject" "name"]             #{"type" "valueURI"}
        (["subject" "titleInfo"] ["subject" "topic"] ["subject" "geographic"] ["subject" "temporal"] ["subject" "genre"]) #{"valueURI"}
        #{}))))

(defn- attribute-faults
  "`[name value]` for each attribute of the leaves of `field` that says what
   no fact does: one the element may not have; a machine form that is none, or
   the wrong bound of a period, of a coded date; the code list of a language,
   another than the one its source field names; a term of the cataloguing
   rules that the source does not give as one; a non-filing prefix its source
   does not count; a title marked as the cataloguer's, or as an alternative to
   the resource's own, where its source field says otherwise. `held` gives the
   `[statement part]` a leaf holds, by its index; `show?` says that the record is
   of a performance, and `own-title?` that it gives a title the resource bears."
  [{:keys [leaves]} held {:keys [show? own-title?]}]
  (concat
   (let [area (:area (first (some first (map held (range (count leaves))))))]
     (for [{:keys [chain]} leaves n (range 1 (inc (count chain)))
           :let [upto (subvec chain 0 n) {t :tag as :attrs} (peek upto) known (known-attributes upto area (:tag (peek chain)))]
           [k v] as :when (not (contains? known k))]
       [(str t ".@" k) v]))
   (for [[i {:keys [value chain]}] (map-indexed vector leaves)
         :let [[s p] (first (held i))
               {t :tag as :attrs} (peek chain)
               locator (:locator s)
               codes  (fn [c] (into #{} (keep (fn [[k v]] (when (= c k) v))) (:subfields locator)))
               bounds (count (filter #(= "dateOther" (:tag (peek (:chain %)))) leaves))
               want   (case t
                        "dateOther"    (if (= :coded-date (:area s))
                                         {"type"     (when show? "performance")
                                          "encoding" (when (re-matches #"\d{4}" (str value)) "w3cdtf")
                                          "point"    (when (< 1 bounds) ({:first "start" :second "end"} (:kind p)))}
                                         {"encoding" nil "point" nil})
                        "languageTerm" {"type" "code" "authority" (when-not (and (= "7" (:ind2 locator)) (seq (codes "2"))) "iso639-2b")}
                        "form"         {"authority" (when (and (= "245" (:tag locator)) (contains? (codes "h") (:text p))) "gmd")}
                        ;; only a country that says it is none of a publication's
                        "note"         {"displayLabel" (when (= :country (:area s)) "Country of publication or production")}
                        "roleTerm"     {"authorityURI" (when (= "intermarc" (as "authority")) "http://data.bnf.fr/vocabulary/roles/")}
                        ;; the number of another resource, of the type its form has
                        "identifier"   (when (= :issn (:kind p)) {"type" (when (re-matches #"\d{4}-?\d{3}[\dXx]" (str value)) "issn")})
                        nil)]
         [k v] want
         :when (not= v (as k))]
     [(str t ".@" k) (str (as k))])
   ;; what is once in an element: a name, its dates, its numbers; the part a
   ;; number is of, and that number
   (let [{t :tag as :attrs} (ffirst (map :chain leaves))]
     (when (or (= "name" t) (= ["relatedItem" "constituent"] [t (as "type")]))
       (let [once (fn [{:keys [code value chain]}] (if (= "nameIdentifier" code) [code value] [code (when (= "namePart" code) (get-in (peek chain) [:attrs "type"]))]))]
         (for [[[code _] n] (frequencies (map once (remove #(= "role/roleTerm" (:code %)) leaves))) :when (< 1 n)]
           [(str t "." (str/replace code "/" ".")) "repeated"]))))
   ;; another title is one, in MODS's own terms
   (when-let [[s _] (some first (map held (range (count leaves))))]
     (when (= :variant (:area s))
       (let [type (get (:attrs (ffirst (map :chain leaves))) "type")]
         (when (not= type (case (:event s) :parallel "translated" :abbreviated "abbreviated" "alternative"))
           [["titleInfo.@type" (str type)]]))))
   (when-let [[s p] (first (held 0))]
     (when (and (= :title (:area s)) (= "titleInfo" (:tag (ffirst (map :chain leaves)))))
       (let [as    (:attrs (ffirst (map :chain leaves)))
             made? (= "243" (:tag (:locator s)))
             want  {"supplied" (when (or made? (re-matches #"\[[^\[\]]*\]" (str (:text p)))) "yes")
                    "type"     (if (and made? own-title? (not= "translated" (as "type"))) "alternative" (when (= "translated" (as "type")) "translated"))}]
         (for [[k v] want :when (not= v (as k))] [(str "titleInfo.@" k) (str (as k))]))))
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

(def ^:private mods-namespace
  "The namespace of an element of MODS, as `clojure.data.xml` names it."
  (namespace (xml/qname "http://www.loc.gov/mods/v3" "mods")))

(defn- outside
  "`[name value]` for what MODS `document` says around its elements: a text
   beside them, an attribute of the record or of the collection but the
   version the export writes."
  [document]
  (let [root  (rx/parse-str document)
        coll? (= "modsCollection" (local root))
        odd   (fn odd [e] (if (= (namespace (:tag e)) mods-namespace) (mapcat odd (children e)) [e]))]
    (concat
     (for [e (odd root)] [(local e) (str "of the namespace " (pr-str (namespace (:tag e))))])
     (for [e (if coll? (cons (first (children root)) (rest (children root))) [root]) :when (or (not= "mods" (local e)) (and coll? (not (identical? e (first (children root))))))]
       [(local e) "beside the record"])
     (for [[e as] (if coll? [[root {}] [(first (children root)) {"version" "3.7"}]] [[root {"version" "3.7"}]])
           :when e
           [nm v] (concat (when-not (str/blank? (text e)) [[(local e) (str/trim (text e))]])
                          (for [k (distinct (concat (keys as) (keys (attributes e)))) :let [v ((attributes e) k)] :when (not= v (as k))]
                            [(str (local e) ".@" k) (str v)]))]
       [nm v]))))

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
                        :else (= (la/norm said) (la/norm (if fs (or (:text fs) (:id fs)) v))))))]
    (cond
      (= field p)                                 (same? v)
      ;; under the field of the source it was read from
      (and (= :canon/statement-part p) (map? said)) (same? v)
      (contains? (cov/native-targets field) p)    (same? v)
      (contains? (cov/coord-bases p) field)       (boolean (some (fn [[_ q w]] (and (= q field) (same? w))) (stated s)))
      (contains? (cov/coord-bases field #{}) p)   (same? v)
      :else                                       false)))

(defn- link?
  "Whether the authority `v` is a URI, which an output gives as it is."
  [v]
  (boolean (re-find #"(?i)^https?://\S+$" (str v))))

(defn- life-field?
  "Whether the native field `p` is that of the dates of a person or a family."
  [p]
  (boolean (case (namespace p)
             "intermarc" (re-matches #"f[17](0[0-3]|2[0-25-7])_d" (name p))
             "unimarc"   (re-matches #"f7[02][0-2]_f" (name p))
             "marc21"    (re-matches #"f[17]00_d" (name p))
             false)))

(defn- bare
  "The text `v` without what ends a subfield before the next."
  [v]
  (str/replace (la/norm (str v)) #"[\s.,;:]+$" ""))

(defn- doubts
  "What the dates `v` leave open, each with the digits before it: `16..`, `17..?`."
  [v]
  (re-seq #"\d+(?:\.{2,}\??|\?)" (str v)))

;; --- what the record says in words -----------------------------------------------

(def ^:private copy-functions
  "What a function code of the agent of a copy is called, and the `note/@type` of
   the Library of Congress for it."
  {"intermarc:4010" ["Ancien possesseur" "ownership"] "intermarc:4030" ["Ancien possesseur" "ownership"] "unimarc:390" ["Ancien possesseur" "ownership"]
   "intermarc:4040" ["Donateur" "acquisition"] "unimarc:320" ["Donateur" "acquisition"] "intermarc:4140" ["Relieur" nil] "unimarc:110" ["Relieur" nil]
   "marc21:fmo" ["Former owner" "ownership"] "marc21:dnr" ["Donor" "acquisition"] "marc21:bnd" ["Binder" nil]})

(defn- words-told?
  "Whether the text `t` says each of the facts `fs`, sign for sign but what ends
   its subfield, and no word more, nor one more often than they do."
  [t fs]
  (let [ws    (fn [v] (frequencies (map la/norm (la/words v))))
        [t n] [(la/norm (str t)) (ws t)]
        ;; a canonical fact says what its field's own subfields do
        sum   (fn [pred] (apply merge-with + {} (map (comp ws last) (filter (comp pred namespace second) fs))))
        told  (merge-with max (sum #{"canon"}) (sum (complement #{"canon"})))]
    (and (seq fs) (not (str/blank? t))
         (every? (fn [[_ _ v]] (and (str/includes? t (bare v)) (every? (set (doubts t)) (doubts v)))) fs)
         (every? (fn [[w k]] (<= k (told w 0))) n))))

(defn- function-code
  "`[words type]` of the function a native fact of an agent of a copy codes, nil for
   a fact that is no function."
  [fmt [_ p v]]
  (when (or (re-find #"_4$" (name p)) (and (= :marc21 fmt) (re-find #"_e$" (name p))))
    (let [v (str/trim (str v)) k (if (str/includes? v ":") v (str (name fmt) ":" v))]
      (or (copy-functions k) (when-let [n (wording/function-name k)] [(str/replace n #"[\s.,]+$" "") nil])))))

(defn- copy-note-ok?
  "Whether the note `l` of a copy says what the facts `fs` of its agent do: each
   function they code by its name, and no other, of the type that has; then the
   name, in the order of its field (one of `locs`), and the dates, in parentheses."
  [fmt {:keys [value chain]} fs locs]
  (when-let [[_ label who] (re-matches #"(?s)(.+?)(?: : |: )(.+)" (str value))]
    (let [fns   (distinct (keep #(function-code fmt %) fs))
          said  (set (str/split label #", "))
          type  (get-in (peek chain) [:attrs "type"])
          names (or (not-empty (into #{} (map first) fns)) #{"Intervenant sur l'exemplaire" "Agent of the copy"})]
      (and (if (seq fns) (= said names) (and (= 1 (count said)) (every? names said)))
           (contains? (or (not-empty (into #{} (map second) fns)) #{nil}) type)
           ;; the MARC relator its function was read into is that function
           (every? (fn [[_ p v]] (or (not= :canon/relator p) (not (#{"fmo" "dnr" "bnd"} v)) (= type (second (copy-functions (str "marc21:" v)))))) fs)
           (let [fs     (remove #(or (function-code fmt %) (#{:canon/role :canon/relator} (second %))) fs)
                 code   (fn [[_ p _]] (second (re-matches #"f\d{3}_(.)" (name p))))
                 dates? (comp #{(if (= :unimarc fmt) "f" "d")} code)
                 at     (fn [[_ _ v]] (str/index-of (la/norm who) (bare v)))
                 place  (fn [f] (some (fn [{:keys [subfields]}] (first (keep-indexed (fn [i [c v]] (when (and (= c (code f)) (= (la/norm v) (la/norm (last f)))) i)) subfields))) locs))]
             (and (words-told? who fs)
                  (every? (fn [f] (or (str/ends-with? (la/norm who) (str "(" (la/norm (last f)) ")")) (not (life-field? (second f))))) (filter dates? fs))
                  (let [name-parts (sort-by place (filter #(and (not (dates? %)) (place %)) fs))]
                    (apply <= 0 (map at name-parts)))))))))

(def ^:private mark-fields
  "The fields of a trade mark, or of the label a publisher's number is of."
  #{"intermarc/f723" "intermarc/f028" "unimarc/f716" "unimarc/f071"})

(defn- field-name [p] (when-let [[_ f] (re-matches #"(f\d{3})_." (name p))] (str (namespace p) "/" f)))

(defn- aside-ok?
  "Whether the element of `leaves`, whose leaves the facts `held` (by index) are
   said in, says them as MODS does: a trade mark in a `note` of that type, an
   agent of a copy in a note of the copy, a number its source says is wrong in an
   `identifier` of its type and `@invalid`, and what it is the number of in its
   `@displayLabel`. They are read from one field, but for a label several name.
   Nil for an element of none of these."
  [fmt source frags leaves held]
  (let [{t :tag as :attrs} (ffirst (map :chain leaves))
        fs   (distinct (mapcat val held))
        l    (first leaves)
        wrong? (fn [[_ p _]] (boolean (re-find #"_[yz]$" (name p))))
        one?   (or (seq (apply set/intersection (or (seq (keep #(not-empty (set (frags %))) fs)) [nil]))) (apply = (map #(la/norm (nth % 2)) fs)))]
    (cond
      (= ["note" "trade mark"] [t (as "type")])
      (boolean (and (every? #(mark-fields (field-name (second %))) fs) one? (words-told? (:value l) fs)))

      (and (= "location" t) (= "holdingSimple/copyInformation/note" (:code l)) (not-any? #(= :canon/note (second %)) fs))
      (boolean (and one? (copy-note-ok? fmt l fs (mapcat source fs))))

      (and (= "identifier" t) (seq fs) (not-any? #(= :canon/identifier (second %)) fs))
      (let [{value "." label "@displayLabel"} (into {} (map (juxt :code :value)) leaves)
            [n & more] (filter wrong? fs) quals (remove wrong? fs)]
        (boolean (and n (empty? more) one? (= (la/norm (nth n 2)) (la/norm value)) (= "yes" (as "invalid"))
                      (some #(= (as "type") (number-type fmt %)) (source n))
                      (if label (words-told? label quals) (empty? quals))))))))

(defn- authority-said?
  "Whether the leaf `l` names the authority record of number `v`, of
   organization `org`: by its URI, which the number gives for the BnF's, or by the
   number after the code of the organization, in a `nameIdentifier` of type
   `local`."
  [fmt org v {:keys [code value]}]
  (if (str/ends-with? code "@valueURI")
    (and (= "FrPBN" org) (some? (eq/bnf-ark v)) (= (eq/bnf-ark v) value))
    (= (md/qualified fmt org v) value)))

(defn- function-said?
  "Whether the `roleTerm` `l` names the function `v` of another list than MARC's:
   by the name that list gives it, or, when it gives none, by its code, of that
   list."
  [v {:keys [code value chain]}]
  (let [{:strs [type authority]} (:attrs (peek chain))
        [_ scheme c] (re-matches #"(intermarc|unimarc):(\d+)" (str v))]
    (and (= "role/roleTerm" code)
         (if-let [n (wording/function-name v)]
           (and (= ["text" nil] [type authority]) (= (la/norm n) (la/norm value)))
           (and scheme (= ["code" scheme c] [type authority value]))))))

(defn- review-field?
  "Whether the source field `loc` of format `fmt` holds a review: INTERMARC 833,
   UNIMARC 329, and MARC 21 520 of first indicator 1."
  [fmt {:keys [tag ind1]}]
  (contains? #{[:intermarc "833"] [:unimarc "329"] [:marc21 "520" "1"]} (cond-> [fmt tag] (= "520" tag) (conj (str ind1)))))

;; --- what belongs together ---------------------------------------------------------

(defn- publishers-apart?
  "Whether the parts `ws` (`[part places]`, in order) of a publication statement,
   all of one event, are in an `originInfo` for each publisher: each holds
   parts that follow one another, a place and the agent after it in the same one; the
   date that closes the field is in each; and none holds two publishers of two
   places (`[Paris]` is `Paris`)."
  [ws]
  (let [ws     (vec ws)
        dates  (filter #(= :date (:kind (first %))) ws)
        els    (into #{} (mapcat second) ws)
        close? (fn [[p]] (and (= 1 (count dates)) (= :date (:kind p)) (= p (first (peek ws)))))
        kind   (fn [[p]] (case (:kind p) (:place :manufacture-place) :place (:agent :manufacturer) :agent :other))
        runs   (fn [ks] (->> ks (remove #(= :other (kind %))) (partition-by kind) (partition-all 2)
                             (filter (fn [[a b]] (and b (= :place (kind (first a))))))
                             (map (fn [[a _]] (set (map #(la/norm (str/replace (bare (:text (first %))) #"[\[\]]" "")) a))))))]
    (and (every? (fn [[_ es :as w]] (if (close? w) (= es els) (= 1 (count es)))) ws)
         (every? (fn [[a b]] (or (not= [:place :agent] [(kind a) (kind b)]) (not= (inc (:order (first a))) (:order (first b))) (= (second a) (second b)))) (partition 2 1 ws))
         (every? (fn [el]
                   (let [is (keep-indexed (fn [i [_ es :as w]] (when (and (contains? es el) (not (close? w))) i)) ws)]
                     (and (if (empty? is) (= 1 (count els)) (= (count is) (inc (- (last is) (first is)))))
                          (let [rs (remove #(every? (fn [t] (re-find #"(?iu)^\W*s\.? ?[ln]\b|^\W*$" t)) %) (runs (map ws is)))] (or (empty? rs) (apply = rs))))))
                 els))))

(defn- class-pairs-ok?
  "Whether each class mark has the edition and the scheme its field gives it: the
   one that follows it before the next mark; the only one of the field for all."
  [ps]
  (every? (fn [[marks k]]
            (let [qs (filter #(= k (:kind (first %))) ps)]
              (every? (fn [[q es]]
                        (= es (into #{} (mapcat second)
                                    (if (next qs)
                                      (take-last 1 (filter #(< (:order (first %)) (:order q)) marks))
                                      marks))))
                      qs)))
          (for [k [:edition :scheme]] [(sort-by (comp :order first) (filter #(= :number (:kind (first %))) ps)) k])))

(defn- units-ok?
  "Whether the parts `ps` (`[part places]`) of statement `s` that belong together are
   in one element of a tag: those of one title, of one publisher, of one
   related resource."
  [{:keys [area] :as s} ps]
  (let [ps   (sort-by (comp :order first) ps)
        one? (fn [ps] (every? #(= 1 (count %)) (vals (update-vals (group-by ffirst (mapcat second ps)) distinct))))]
    (case area
      :title          (let [starts (title-starts s)] (every? one? (vals (group-by (fn [[p]] (if (= :medium (:kind p)) [:medium (:order p)] (count (filter #(<= % (:order p)) starts)))) ps))))
      :publication    (every? publishers-apart? (partition-by #(se/nature s (first %)) ps))
      :classification (class-pairs-ok? ps)
      (:edition :performance :numbering :physical :coded-date :series :series-entry :host :variant :related) (one? ps)
      true)))

;; --- the judgement --------------------------------------------------------------------

(defn judge
  "Judge a MODS export: `entries` is its ledger, `record` what it exports,
   `output` its document and `back` the record that reads back as, nil when
   nothing was written, as the dates, functions and numbers its names carry leave
   it (`wording/agent-details`). Returns what `ledger-audit/judge` does."
  [entries record output back]
  (let [fields  (if back (fields-of output) {})
        stated  (group-by first (map ledger/fact (:assertions record)))
        times   (frequencies (map ledger/fact (:assertions record)))
        entries (into {} (map (fn [[f e]] [f (cond-> e (:losses e) (update :losses (partial filterv #(tells? stated f %))))])) (la/aligned entries fields))
        read-at (if back (readings back) {})
        context (la/contexts (:assertions record))
        fmt     (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record))
        locs    (into {} (map (juxt :id :locator)) (:fragments record))
        lang    (code-names/catalogue-language record)
        org     (md/organization fmt (vals locs) (record-id/source-identifier record))
        asked   {:show? (content/performance? record)
                 :own-title? (some (fn [s] (and (= :title (:area s)) (not= "243" (:tag (:locator s))) (some (comp #{:proper} :kind) (:parts s)))) (statements/occurrences record))}
        uniform (into {} (map (juxt :fact identity)) (sa/uniform-titles record))
        source  (reduce (fn [m a] (update m (ledger/fact a) (fnil into #{}) (keep :fragment (model/evidence-of a)))) {} (:assertions record))
        ;; each part of a statement, with the statement it is of
        parts   (into {} (for [s (statements/occurrences record) p (:parts s)]
                           [[(:fragment s) :canon/statement-part (model/structured p)] [s p]]))
        el-of   (juxt :tag :occurrence)
        leaf    (fn [p] (get-in fields [(el-of p) :leaves (:index p)]))
        claims  (for [[f {:keys [at]}] entries p at] [p f])
        by-leaf (reduce (fn [m [p f]] (update-in m [(el-of p) (:index p)] (fnil conj []) f)) {} claims)
        facts-in (fn [place] (distinct (mapcat val (by-leaf place))))
        placed   (reduce (fn [m [f {:keys [at]}]] (if-let [[s p] (when (seq at) (parts f))] (update m (:fragment s) (fnil conj []) [s p (set (map el-of at))]) m)) {} entries)
        ;; the parts of one unit are in one element (`apart?`)
        whole?   (memoize (fn [fragment] (let [ps (placed fragment)] (units-ok? (ffirst ps) (map (comp vec rest) ps)))))
        ;; whether the parts `fs` of one statement explain every leaf of the
        ;; element at `place`; a field that says it several times does each time
        explains?
        (fn [place fs]
          (let [s     (first (parts (first fs)))
                e     (get-in fields [place :element])
                ls    (get-in fields [place :leaves])
                order (comp :order second parts)
                held  (for [[i gs] (by-leaf place) f (filter (set fs) gs)] [i f])
                told? (fn [left]
                        (let [got (sa/explain lang e (sa/mods-leaves e) s (into #{} (comp (map :order) (remove left)) (:parts s)))]
                          (when (and got (some left got) (every? (set (map order fs)) got)) (set got))))]
            (and (whole? (:fragment s))
                 (loop [left (set (map order fs))]
                   (or (empty? left)
                       (when-let [got (told? left)]
                         (and (one-title-each? s (for [[i f] held :when (got (order f))] [(nth ls i) (second (parts f))]))
                              (recur (reduce disj left got))))))
                 (every? (fn [[i f]] (and (apply title-told? (nth ls i) (parts f)) (whole-in? ls i (part-words lang (nth ls i) s (second (parts f)))))) held))))
        ;; an element is written once: each statement with parts in it explains
        ;; the whole of it
        explained?
        (memoize
         (fn [place]
           (let [by (vals (group-by (comp :fragment first parts) (filter parts (facts-in place))))]
             (boolean (and (seq by) (every? (partial explains? place) by))))))
        ;; what an element of no statement says in words (`aside-ok?`)
        aside   (memoize (fn [place] (let [held (by-leaf place)] (when (seq held) (aside-ok? fmt #(keep locs (source %)) source (get-in fields [place :leaves]) held)))))
        ;; a uniform title whose field tells its elements apart, each in its own
        uniform? (memoize (fn [place] (some (fn [f] (when-let [u (uniform f)] (when (and (= "uniform" ((attributes (get-in fields [place :element])) "type")) (sa/uniform-said? (get-in fields [place :element]) u)) f))) (facts-in place))))
        ;; a part that several elements of its field may repeat: the date that
        ;; closes it, for each publisher; the edition and the scheme of each mark
        again-ok? (fn [f] (when-let [[s p] (parts f)]
                            (or (and (= [:publication :date] [(:area s) (:kind p)])
                                     (let [own (filter #(= (se/nature s p) (se/nature s %)) (:parts s))]
                                       (and (= (:order p) (apply max (map :order own))) (= 1 (count (filter #(= :date (:kind %)) own))))))
                                (and (= :classification (:area s)) (contains? #{:edition :scheme} (:kind p))))))
        ;; the source fields an element is written from: those its identifier or its
        ;; agent was read from, else those every native value it says is in
        from-of (memoize (fn [place]
                           (let [fs (facts-in place) mine (filter #(contains? #{:canon/identifier :canon/agent} (second %)) fs)]
                             (if (seq mine) (into #{} (mapcat source) mine) (apply set/intersection (or (seq (map #(set (source %)) fs)) [#{}]))))))
        canon-of (reduce (fn [m [f frs]] (if (= "canon" (namespace (second f))) (reduce #(update %1 %2 (fnil conj []) f) m frs) m)) {} source)
        ;; the elements each value is written in, by its subject
        homes   (reduce (fn [m [[s p _] {:keys [at]}]] (update m [s p] (fnil into #{}) (map el-of) at)) {} entries)
        at-home? (fn [[s p _ :as f] at]
                   (if (= "canon" (namespace p))
                     (if-let [bases (when-not (= :canon/statement-part p) (cov/coord-bases p))]
                       (let [hs (into #{} (mapcat #(homes [s %])) bases)] (every? #(contains? hs (el-of %)) at))
                       true)
                     ;; a native written as it is qualifies an identifier, or a name, of its field
                     (every? (fn [pl] (some #(and (contains? #{:canon/identifier :canon/agent} (second %)) (some (source f) (source %))) (facts-in (el-of pl)))) at)))
        ;; the agents whose functions make them no author
        no-author (into #{} (for [o (agents/occurrences record) :when (and (= :creator (:role o)) (not= :creator (agents/written-role o)))]
                              [(agents/subject o) (:name o)]))
        ;; each `identifier` says what one of the fields the number was read
        ;; from says it is, and each of those fields is said, where the number
        ;; is written as often; written less often, it has a type if one gives
        ;; it, and that of each publisher's number a field says it is
        publisher-types (fn [f] (into #{} (comp (map #(number-type fmt %)) (filter #{"issue number" "matrix number" "music plate" "music publisher" "videorecording identifier"})) (keep locs (source f))))
        numbers? (fn [f at]
                   (let [at  (remove #(= "part/text" (:code %)) at)
                         as  (map (comp :attrs peek :chain leaf) at)
                         ls  (keep locs (source f))
                         ok? (fn [l a] (number-ok? fmt l (nth f 2) a))]
                     (if (seq ls)
                       (and (every? (fn [a] (some #(ok? % a) ls)) as)
                            (every? #(contains? (into #{} (map (fn [a] (a "type"))) as) %) (publisher-types f))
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
        ;; what a fact says as a text: a part's, an authority number, a string
        text-of (fn [[_ _ v :as f]] (if-let [[_ p] (parts f)] (:text p) (if (model/structured-value? v) (or (get-in v [:value/fields :text]) (get-in v [:value/fields :id])) v)))
        written*
        (fn [[_ predicate value :as f] {:keys [at losses]}]
          (let [ls    (map leaf at)
                norms (delay (map #(standard % predicate) ls))]
            (cond
              (not (and (every? #(la/holds? fields %) at) (at-home? f at) (every? #(numbered-right? f %) ls)))
              {:class :misplaced}

              ;; the dates of a life, with the name its field gives
              (and (not= "canon" (namespace predicate)) (every? #(= ["name" "namePart" "date"] [(:tag (first (:chain %))) (:code %) (get-in (peek (:chain %)) [:attrs "type"])]) ls))
              {:class (if (and (life-field? predicate) (every? #(= [(bare value) (doubts value)] [(bare (:value %)) (doubts (:value %))]) ls)) :present :misplaced)}

              (not= "canon" (namespace predicate))
              {:class (if (every? (fn [[p l]] (and (contains? #{"identifier" "relatedItem"} (:tag p)) (la/word-in? (:value l) value) (qualifier? p l))) (map vector at ls)) :present :misplaced)}

              ;; written more often than the record states it
              (and (< (max (times f 1) (if (= :canon/identifier predicate) (count (distinct (map #(number-type fmt %) (keep locs (source f))))) 1)) (count (distinct (map el-of at)))) (not (again-ok? f)))
              {:class :misread}

              ;; written, and said not to be
              (some #(and (= predicate (dx/loss-source-field %)) (= :value (dx/loss-aspect %))) losses)
              {:class :misread}

              (and (= :canon/agent predicate) (not-every? #(name-type-ok? fmt (keep locs (source f)) %) ls))
              {:class :misread}

              (parts f)
              {:class (if (every? (comp explained? el-of) at) :present :misread)}

              (and (uniform f) (every? #(= f (uniform? (el-of %))) at))
              {:class :present}

              ;; a function of another list than MARC's
              (and (= :canon/relator predicate) (not (re-matches #"[a-z]{3}" (str value))))
              {:class (if (every? #(and (= "name" (:tag (first (:chain %)))) (function-said? value %)) ls) :present :misread)}

              ;; the number of an authority record, by the address it gives
              (and (contains? #{:canon/agent-authority :canon/subject-id :canon/subject-element-id} predicate)
                   (not (link? (text-of f))))
              {:class (if (and (every? some? @norms) (every? #(authority-said? fmt org (text-of f) %) ls)
                               ;; the only number of an agent is there by its address too
                               (or (not= [:canon/agent-authority "FrPBN"] [predicate org]) (nil? (eq/bnf-ark (text-of f)))
                                   (< 1 (count (filter #(= :canon/agent-authority (second %)) (stated (first f)))))
                                   (every? #(= #{"@valueURI" "nameIdentifier"} (set (map :code %))) (vals (group-by el-of at))))) :present :misread)}

              ;; a code of a trade list, a note that is no subject
              (and (= :canon/subject predicate) (every? #(= ["note" "index term"] [(:tag (first (:chain %))) (get-in (first (:chain %)) [:attrs "type"])]) ls))
              (if-let [l (when (every? #(= (la/norm value) (la/norm (:value %))) ls) (la/context-loss losses predicate :canon/subject-relation))]
                {:class :weakened :loss l}
                {:class :misread})

              ;; what a critic says of it, in an abstract labelled so, and no other
              (and (= :canon/note predicate)
                   (some #(and (= "abstract" (:tag (first (:chain %)))) (not= (get-in (first (:chain %)) [:attrs "displayLabel"]) (when (some (partial review-field? fmt) (keep locs (source f))) "Review"))) ls))
              {:class :misread}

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

        written
        (fn [f {:keys [at] :as e}]
          (let [;; said in words, with the other facts of its field
                {words true own false} (group-by #(and (la/holds? fields %) (some? (aside (el-of %)))) at)]
            (cond
              ;; once for each field that says it
              (not (and (every? #(aside (el-of %)) words)
                        (<= (count (distinct (map el-of words))) (max 1 (count (source f))))))
              ;; a native value written otherwise is not written
              {:class (if (= "canon" (namespace (second f))) :misread :misplaced)}
              :else
              (if (seq own) (written* f (assoc e :at (vec own))) {:class :present}))))
        of
        (fn of [[_ predicate value :as f]]
          (let [{:keys [at through losses] :as e} (entries f)]
            (cond
              (nil? e)      {:class :silent}
              (seq at)      (let [v (written f e)]
                              ;; a native value is said for each field that gives it, or is
                              ;; said to be lost
                              (if (or (= "canon" (namespace predicate)) (not= :present (:class v)) (la/absence-loss losses predicate)
                                      (every? (fn [fr] (or (some #(contains? (from-of (el-of %)) fr) at)
                                                           (some #(and (or (contains? (cov/native-targets predicate) (second %)) (and (= :canon/relator (second %)) (re-find #"_4$" (name predicate))))
                                                                       (or (= :canon/relator (second %)) (la/word-in? (str (text-of %)) value))
                                                                       (contains? #{:present :weakened} (:class (of %))))
                                                                 (canon-of fr))))
                                              (source f)))
                                v
                                {:class :misplaced}))
              (seq through)
              (let [js   (map (juxt identity of) through)
                    done (filter (comp #{:present :weakened} :class second) js)
                    v    (cov/native-text predicate value)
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
                  :when (and (empty? (get-in by-leaf [place i])) (not (own? place l)) (not (again? place l))
                             ;; judged against the codes by `wording/errors`, once each
                             (not (and (= "typeOfResource" tag) (wording/content-name? (:value l))
                                       (not-any? (fn [n] (= (:value l) (get-in fields [[tag n] :leaves 0 :value]))) (range (second place)))))
                             ;; the scheme its field implies (`statement-audit/explain`)
                             (not (and (= ["classification" "@displayLabel"] [tag (:code l)]) (explained? place))))]
              {:predicate (named tag (:code l)) :value (la/norm (:value l))})
            ;; the record's own identifier, when it is not there
            (when (and back id (not-any? (fn [[place {:keys [leaves]}]] (some #(own? place %) leaves)) fields))
              [{:predicate :mods/recordInfo.recordIdentifier :value ""}])
            (for [[nm v] (when back (outside output))] {:predicate (keyword "mods" nm) :value v})
            (for [[place field] (sort-by key fields)
                  [nm v] (attribute-faults field (fn [i] (keep parts (get-in by-leaf [place i]))) asked)]
              {:predicate (keyword "mods" nm) :value v})
            (for [[place rs] (sort-by key read-at)
                  :let [fs (facts-in place) said (into #{} (map la/said) fs)]
                  ;; a statement's element is judged by its parts, and a
                  ;; trade code's note is read as a note
                  :when (not (or (some parts fs) (aside place) (uniform? place)))
                  {[p v :as s] :said c :context} rs
                  :when (not (or (contains? said s)
                                 (and (= :canon/note p) (= "index term" (get-in fields [place :leaves 0 :chain 0 :attrs "type"])) (contains? said [:canon/subject v]))))]
              (cond-> {:predicate p :value v} (:canon/role c) (assoc :role (:canon/role c)))))))}))
