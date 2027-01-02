(ns palomar.plugins.subjects
  "The subjects a MARC-family record states, lifted to the canonical floor
   (ADR 0075).

   A subject is an indexing assertion: the record says what the resource is
   about, or what form it has, in a vocabulary. Each subject field of the
   source (`fields`) becomes one canonical fragment, referenced from the
   record by `:canon/subject`, that carries the heading and its coords:

     record —:canon/subject→ frag
     frag —:canon/subject→ \"France -- History -- 1789-1799.\"
     frag —:canon/subject-kind→ :topic
     frag —:canon/subject-relation→ :about
     frag —:canon/subject-scheme→ \"lcsh\"
     frag —:canon/subject-id→ \"http://id.loc.gov/authorities/subjects/sh85051403\"
     frag —:canon/subject-subdivision→ {:order 1 :kind :topic :text \"History\"}
     frag —:canon/subject-subdivision→ {:order 2 :kind :period :text \"1789-1799.\"}

   A numbered authority is of what its subfield governs (`authority-ids`): of
   the whole heading (`:canon/subject-id`), or of one element of it
   (`:canon/subject-element-id` `{:order 2 :id \"11976947\"}`, the entry
   element's order 0, ADR 0230). The relation is `:about`, `:form`, or
   `:index-term`, a term indexed under which its source does not say to be
   what the resource is about (ADR 0230).

   The heading is the field's main part (its subfields that are neither a
   subdivision nor a control subfield, joined: in a well-formed field those
   before the first subdivision) and then each subdivision, joined by
   ` -- `. An uncontrolled term field (MARC 21 653, UNIMARC 610) states one
   subject per main subfield, never their join (ADR 0165). Every
   claim is asserted and evidenced by the field it was read in. A subject
   field is never an agent occurrence of the record (`palomar.mentions` reads
   no subject field)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.coded-terms :as coded-terms]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.transforms :as tx]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]))

(def marc21-schemes
  "MARC21 second indicator of a subject field -> the Subject Heading and
   Term Source Code it names; 7 is `$2`, 4 and blank name none."
  {"0" "lcsh" "1" "lcshac" "2" "mesh" "3" "nal" "5" "cash" "6" "rvm"})

(def ^:private marc21-653-kinds
  "MARC21 653 (an uncontrolled index term): the second indicator says what
   the term names; blank, or a value not here, says nothing: a `:term`
   (ADR 0084)."
  {"0" :topic "1" :person "2" :corporate "3" :meeting "4" :period "5" :place "6" :genre})

(defn- titled
  "`kind`, or a field's kind of its locator, unless the field states a title
   (`$t`): a name and a title name a work (a 600 `Shakespeare, William. $t
   Hamlet`), not the person or the body that wrote it (ADR 0148)."
  [kind]
  (fn [{:keys [subfields] :as locator}]
    (if (some (fn [[c v]] (and (= "t" c) (not (str/blank? v)))) subfields)
      :work
      (if (keyword? kind) kind (kind locator)))))

(def fields
  "Format -> subject tag -> how to read the field: `:kind` (a keyword, or a
   function of the field's locator), `:relation`, the subdivision codes and
   their kinds, the codes that are not part of the heading, the scheme (a
   function of the locator and its first `$2`), the id code, the source code,
   and the separator of the main part's subfields."
  (let [marc21-scheme (fn [{:keys [ind2]} s2] (if (= "7" ind2) s2 (marc21-schemes ind2)))
        marc21 {:subdivisions {"v" :form "x" :topic "y" :period "z" :place}
                ;; every numeric subfield is a control subfield: the DNB's
                ;; `$9 rswk-swf`, a `$7` provenance, are no part of the
                ;; heading (ADR 0100)
                :control      #{"0" "1" "2" "3" "4" "5" "6" "7" "8" "9" "e"}
                :scheme       marc21-scheme
                :id           "0"
                :source       "5"
                :join         " "}
        unimarc {:subdivisions {"j" :form "x" :topic "y" :place "z" :period}
                 :control      #{"2" "3" "5" "6" "7" "8" "9" "4"}
                 :scheme       (fn [_ s2] s2)
                 :id           "3"
                 :join         ", "}]
    {:marc21
     (into {}
           (map (fn [[tag m]] [tag (merge marc21 {:relation :about} m)]))
           {"600" {:kind (titled (fn [{:keys [ind1]}] (if (= "3" ind1) :family :person)))}
            "610" {:kind (titled :corporate)}
            "611" {:kind (titled :meeting)}
            "630" {:kind :work}
            "647" {:kind :event}
            "648" {:kind :period}
            "650" {:kind :topic}
            "651" {:kind :place}
            ;; each `$a` is an index term of its own (ADR 0165)
            "653" {:kind (fn [{:keys [ind2]}] (get marc21-653-kinds ind2 :term))
                   :relation :index-term
                   :scheme (constantly nil)
                   :each   true}
            "655" {:kind :genre :relation :form}})
     :unimarc
     (into {}
           (map (fn [[tag m]] [tag (merge unimarc {:relation :about} m)]))
           {"600" {:kind (titled :person)}
            "601" {:kind (titled (fn [{:keys [ind1]}] (if (= "1" ind1) :meeting :corporate)))}
            "602" {:kind :family}
            "604" {:kind :work}
            "605" {:kind :work}
            "606" {:kind :topic}
            "607" {:kind :place}
            ;; `$k` says who gives the term, not what it is
            "608" {:kind :genre :relation :form :control (conj (:control unimarc) "k")}
            ;; a category of subject of the system `$2` names (the BnF's
            ;; cartographic and audiovisual lists)
            "615" {:kind :topic}
            ;; an uncontrolled term: the BnF's, its INTERMARC 619 converted,
            ;; state no type (ADR 0084); each `$a` is a term of its own
            ;; (ADR 0165)
            "610" {:kind :term :relation :index-term :scheme (constantly nil) :each true}})}))

(defn- text
  "A source string as a part of a subject: without the white space of any kind
   at its edges, nil when it has nothing else (ADR 0096)."
  [s]
  (some-> s str tx/strip-space))

(defn- authority-ids
  "What the authority numbers among the subfields `marked` of a field are the
   numbers of: `{:id n}`, the whole heading's, and `:element-ids {order n}`, an
   element's (0 the main part, then the subdivisions). `marked` is `[code value
   element]`, `code` an authority's or the number of the element the subfield
   is a part of.

   A number governs the subfields after it up to the next number: no number of
   the BnF's records stands before two different runs of them, and the one of
   \"Adolescents -- Psychothérapie\" is that of the authority record of that
   whole heading (ADR 0230). So one number, before the heading or after it,
   is the heading's; of several, one that governs a whole element and nothing
   else is the element's. Any other (a number of two elements of three, one in
   the middle of a field with no other) is not attached: nothing says to what."
  [marked]
  (let [sized (frequencies (keep :element marked))
        runs  (reduce (fn [acc {:keys [id element]}]
                        (cond id                    (conj acc {:id id :of []})
                              (and element (seq acc)) (update-in acc [(dec (count acc)) :of] conj element)
                              :else                 acc))
                      [] marked)
        parts (filter #(or (:id %) (:element %)) marked)]
    (cond
      (empty? runs)      {}
      (= 1 (count runs)) (when (or (:id (first parts)) (:id (last parts))) {:id (:id (first runs))})
      (not (:id (first parts))) {}
      :else {:element-ids (into (sorted-map)
                                (for [{:keys [id of]} runs :let [e (first of)]
                                      :when (and e (apply = of) (= (count of) (sized e)))]
                                  [e id]))})))

(defn read-field
  "The subject the field at `locator` states, read by `spec` (an entry of
   `fields`): `{:heading :kind :relation :scheme :id :element-ids :source
   :subdivisions}`, or nil when it names nothing. A field whose spec says `:each` (an
   uncontrolled term field) states no single subject: see `read-subjects`."
  [spec {:keys [subfields] :as locator}]
  (let [{:keys [subdivisions control scheme id source join relation kind]} spec
        sfs   (keep (fn [[c v]] (when-let [t (text v)] [c t])) subfields)
        ;; the main part is every subfield that is neither a subdivision nor
        ;; a control subfield, in order: in a well-formed field those before
        ;; the first subdivision, and still the main part when a
        ;; subdivision comes first (a BnF 608 `$z $a`)
        main  (keep (fn [[c v]] (when-not (or (contains? control c) (contains? subdivisions c)) v)) sfs)
        subs  (map-indexed (fn [i [c v]] {:order (inc i) :kind (subdivisions c) :text v})
                           (filter (fn [[c _]] (contains? subdivisions c)) sfs))
        first-of (fn [code] (some (fn [[c v]] (when (= code c) v)) sfs))
        ;; a MARC 21 `$0` is the heading's
        ids      (if (= "3" id)
                   (authority-ids (second (reduce (fn [[n out] [c v]]
                                                    (cond (= id c)                    [n (conj out {:id v})]
                                                          (contains? subdivisions c)  [(inc n) (conj out {:element (inc n)})]
                                                          (contains? control c)       [n out]
                                                          :else                       [n (conj out {:element 0})]))
                                                  [0 []] sfs)))
                   {:id (when id (first-of id))})]
    (when (seq main)
      {:heading      (str/join " -- " (cons (str/join join main) (map :text subs)))
       :kind         (if (keyword? kind) kind (kind locator))
       :relation     relation
       :scheme       (scheme locator (first-of "2"))
       :id           (:id ids)
       :element-ids  (:element-ids ids)
       :source       (when source (first-of source))
       :subdivisions subs})))

(defn read-subjects
  "The subjects the field at `locator` states, read by `spec` (an entry of
   `fields`), in order: one, read by `read-field`, or, for a field whose spec
   says `:each` (MARC 21 653, UNIMARC 610: each `$a` is an index term of its
   own, ADR 0165), one per `$a`, never their join; no other subfield of it is a
   term."
  [spec {:keys [subfields] :as locator}]
  (if (:each spec)
    (let [{:keys [control]} spec
          ctl (filter (fn [[c _]] (contains? control c)) subfields)]
      (vec (for [[c v] subfields
                 :when (= "a" c)
                 :let  [s (read-field spec (assoc locator :subfields (cons [c v] ctl)))]
                 :when s]
             s)))
    (vec (keep identity [(read-field spec locator)]))))

;; --- INTERMARC ---------------------------------------------------------------

(def ^:private intermarc-619-kinds
  "INTERMARC 619 (an uncontrolled subject term): the second indicator says
   what the term names; blank, not stated: a `:term` (ADR 0084)."
  {"0" :person "1" :corporate "3" :work "4" :work "5" :work "6" :topic "7" :place})

(def ^:private intermarc-615-kinds
  "INTERMARC 615, a heading of another list of subjects than the BnF's (`$2
   lcsh`): what its second indicator says the heading names."
  {"0" :person "1" :corporate "3" :work "4" :work "5" :work "6" :topic "7" :place})

(def intermarc-fields
  "INTERMARC (B) subject tag -> how to read the field, as the BnF documents
   it (ADR 0078): `:kind` (a keyword, or a function of the field's locator),
   `:relation`, `:scheme` (the vocabulary the field implies, the one the
   BnF's own UNIMARC of the record names, which a `$2` of the field's own overrides:
   a 615 has one, and a 606 may), `:parts`, the subfields that are a part of an element of the
   heading, and `:subdivisions`, the codes that start a subdivision, with its
   kind. Every other subfield is not part of the heading; a `$3` is an
   authority number (`authority-ids`). `$yy` says where the place of the `$y`
   before it is. In 619, `$z` is a period when it is a date, and otherwise the
   mark of the former catalogue the term comes from (`:dated-only`), which
   follows the heading, as in the BnF's UNIMARC 610; `$2` is the term's source
   (`:sources`), as a 689's. A 640, a 645 or an 833 is `:codes`: each subfield a term
   of its own, by its code (`coded-terms/term`)."
  (let [subdivisions {"x" :topic "y" :place "z" :period}
        spec (fn [kind relation scheme parts & [subs]]
               {:kind kind :relation relation :scheme scheme :parts (cond-> (set (map str parts)) (contains? (or subs subdivisions) "y") (conj "yy"))
                :subdivisions (or subs subdivisions) :dated-only #{} :sources #{}})]
    {"600" (spec (fn [{:keys [ind2]}] (if (= "5" ind2) :family :person)) :about "rameau" "adeghmos7")
     "601" (spec :work :about "rameau" "adefghios7")
     "602" (spec :work :about "rameau" "agos7")
     "603" (spec :work :about "rameau" "abcdefghijknopqst7")
     "604" (spec :work :about "rameau" "abcdeghijklmopqst7")
     "605" (spec :work :about "rameau" "abcdefghijklmopqst7")
     "606" (spec :topic :about "rameau" "abgos7")
     "607" (spec :place :about "rameau" "agos7")
     "608" (spec :genre :form "rameau" "abgos7")
     "610" (spec :corporate :about "rameau" "abcdgijklopqs7")
     ;; a heading of another list, whole in `$a` ("Altars -- History.")
     "615" (spec (fn [{:keys [ind2]}] (get intermarc-615-kinds ind2 :topic)) :about ::named "a" {})
     "616" (spec :topic :about nil "adgo" {})
     "617" (spec :place :about nil "abcdgos7")
     "619" (assoc (spec (fn [{:keys [ind2]}] (get intermarc-619-kinds ind2 :term)) :index-term nil "abcdeghlmoqrstu"
                        {"x" :topic "y" :place "i" :period "z" :period})
                  :dated-only #{"z"} :sources #{"2"})
     ;; a term of no list, which the BnF converts to a UNIMARC 610; a 649 is
     ;; one of the recorded sound's older catalogues, its `$b` a precision of it
     "620" (spec :term :index-term nil "a" {})
     "649" (spec :term :index-term nil "ab" {})
     "641" (spec :genre :form "frTICO" "a" {"z" :period})
     ;; the codes of the audiovisual catalogue, each a term of its own
     "640" (assoc (spec :genre :form "frTAV" "ab" {}) :codes true)
     "645" (assoc (spec :genre :form "frTAV" "abcdefg" {}) :codes true)
     ;; the genre of a book for children, as its review has it
     "833" (assoc (spec :genre :form "CNLJ" "l" {}) :codes true)
     ;; the class a bookseller or a publisher puts the resource in, in words
     "689" (assoc (spec :term :index-term nil "aq" {}) :sources #{"2"})
     "646" (spec :genre :form "frTICO" "a" {})
     "647" (spec :genre :form "frTCP" "a" {})}))

(defn coded-label
  "The label of a BnF coded value, `v` itself when it is not one: a coded
   date `+* 1601......- 1700......+:XVIIe siècle:` gives `XVIIe siècle`, a
   coded number `:XIV:+14+` gives `XIV`."
  [v]
  (or (some-> (or (re-matches #"\+\*.*\+:(.*):" v) (re-matches #":(.+):\+.*\+" v)) second tx/strip-space)
      v))

(defn native-label
  "What a heading has for the value `v` of the native subfield `predicate`: the term
   of a code, else the label of a coded value."
  [predicate v]
  (or (coded-terms/native-term predicate v) (coded-label v)))

(defn- coded-data
  "What a BnF coded value says beside its label (`coded-label`): the bounds of
   a date (`1601......- 1700......`), the number in digits; nil for a value
   that is no coded one."
  [v]
  (some-> (or (re-matches #"\+\*(.*)\+:.*:" v) (re-matches #":.+:\+(.*)\+" v)) second tx/strip-space))

(defn- dated? [v]
  (or (not= v (coded-label v)) (boolean (re-find #"\d" v))))

(defn- add-part
  "Element `el` (`{:text :last}`, `:last` the code of its last part) with
   part `v` of code `c`: a precision (`$g`, `$yy`) in parentheses, the precisions
   that follow one another in one (`Tibre (Italie ; cours d'eau)`), the
   rest of the element (`$s`) after a space, any other part after a comma."
  [{:keys [text last] :as el} c v]
  (let [c (if (= "yy" c) "g" c)]
    (assoc el
           :last c
           :text (cond (str/blank? text) v
                       (and (= "g" c) (= "g" last) (str/ends-with? text ")")) (str (subs text 0 (dec (count text))) " ; " v ")")
                       (= "g" c) (str text " (" v ")")
                       (= "s" c) (str text " " v)
                       :else (str text ", " v)))))

(defn read-intermarc
  "The subject the INTERMARC field at `locator` states, read by `spec` (an
   entry of `intermarc-fields`), or nil when it names nothing. Its heading
   is built as the BnF displays it: an element is the main part or a
   subdivision (a subdivision code starts one); `$a` is the main part's
   wherever it stands, any other part belongs to the element it follows."
  [{:keys [kind relation scheme parts subdivisions dated-only sources]} {:keys [subfields] :as locator}]
  (let [sfs      (keep (fn [[c v]] (when-let [t (text v)] [c t])) subfields)
        sub-kind (fn [c v] (when-let [k (subdivisions c)] (when (or (not (contains? dated-only c)) (dated? v)) k)))
        els      (reduce (fn [els [c v]]
                           (if-let [k (sub-kind c v)]
                             (conj els {:kind k :text (coded-label v)})
                             (if (contains? parts c)
                               (update els (if (= "a" c) 0 (dec (count els))) add-part c (coded-label v))
                               els)))
                         [{:kind nil :text ""}]
                         sfs)
        ;; the mark of a former catalogue, after the whole heading; alone it is no term
        marks    (for [[c v] sfs :when (and (contains? dated-only c) (not (dated? v)))] (str " (" v ")"))
        els      (cond-> els (and (seq marks) (not (str/blank? (:text (first els))))) (update-in [(dec (count els)) :text] str (str/join marks)))
        main     (:text (first els))
        ids      (authority-ids
                  (second (reduce (fn [[n out] [c v]]
                                    (cond (= "3" c)           [n (conj out {:id v})]
                                          (sub-kind c v)      [(inc n) (conj out {:element (inc n)})]
                                          (contains? parts c) [n (conj out {:element (if (= "a" c) 0 n)})]
                                          :else               [n out]))
                                  [0 []] sfs)))
        subs     (map-indexed (fn [i {k :kind t :text}] {:order (inc i) :kind k :text t}) (rest els))]
    (when-not (str/blank? main)
      {:heading      (str/join " -- " (cons main (map :text subs)))
       :kind         (if (keyword? kind) kind (kind locator))
       :relation     relation
       :scheme       (or (when-not (contains? sources "2") (some (fn [[c v]] (when (= "2" c) v)) sfs)) (when-not (= ::named scheme) scheme))
       :id           (:id ids)
       :element-ids  (:element-ids ids)
       :source       (some (fn [[c v]] (when (contains? sources c) v)) sfs)
       :subdivisions subs})))

(def ^:private mods-kinds
  "MODS subject part element -> the kind it names as a subject's first part."
  {"topic" :topic "titleInfo" :work "geographic" :place "temporal" :period "genre" :genre})

(def ^:private mods-name-kinds
  {"personal" :person "corporate" :corporate "conference" :meeting "family" :family})

(def ^:private mods-subdivisions
  "MODS subject part element -> the kind it gives as a subdivision."
  {"topic" :topic "name" :topic "titleInfo" :topic "geographic" :place "temporal" :period "genre" :form})

(defn read-mods
  "The subject a MODS `subject` or top-level `genre` states, from the locator
   of its fragment (`palomar.plugins.mods`): its first part names what it is,
   the following are its subdivisions; a `genre` is a subject of relation
   `:form`."
  [{:keys [tag parts authority uri lang]}]
  (when-let [[[el t ty] & more] (seq parts)]
    (let [subs (map-indexed (fn [i [e x]] {:order (inc i) :kind (mods-subdivisions e) :text x}) more)]
      {:heading      (str/join " -- " (cons t (map :text subs)))
       :kind         (if (= "name" el) (get mods-name-kinds ty :person) (mods-kinds el))
       :relation     (if (= "genre" tag) :form :about)
       :scheme       (text authority)
       :id           (text uri)
       :lang         (text lang)
       :subdivisions subs})))

(defn read-dc
  "The subject a Dublin Core `subject` states, from the locator of its
   fragment (`palomar.plugins.dc`): a term it is about, its heading whole,
   with its language; DC says no kind (a `:term`, ADR 0084), scheme or
   subdivision (ADR 0077)."
  [{:keys [text lang]}]
  (when-let [t (tx/strip-space text)]
    {:heading t :kind :term :relation :about :lang (some-> lang str/trim not-empty) :subdivisions []}))

(defn bare-code?
  "Whether subject `s` is a code of the BnF's list of iconographic types (`scehi`), of which
   no record shows the meaning. The terms of that list are words, and begin with a
   capital."
  [{:keys [heading scheme]}]
  (and (= "frTICO" scheme) (boolean (re-matches #"[a-z]{5}" (str heading)))))

(defn- reader
  "Format `fmt` -> a function of a native fragment to the `[subject xpath]`
   of each subject it holds, in order."
  [fmt]
  (case fmt
    :mods
    (fn [{:keys [tag occurrence] :as loc}]
      (when (#{"subject" "genre"} tag)
        (when-let [s (read-mods loc)]
          [[s (str "*[local-name()='" tag "'][" (inc occurrence) "]")]])))
    :dc
    (fn [{:keys [tag ns occurrence] :as loc}]
      (when (= "subject" tag)
        (when-let [s (read-dc loc)]
          [[s (str "*[local-name()='subject' and namespace-uri()='" ns "'][" (inc occurrence) "]")]])))
    :intermarc
    (fn [{:keys [tag occurrence] :as loc}]
      (when-let [spec (get intermarc-fields tag)]
        (let [xp (str "*[local-name()='datafield'][@tag='" tag "'][" (inc occurrence) "]")]
          (if (:codes spec)
            (for [[c v] (:subfields loc) :when (contains? (:parts spec) c) :let [t (coded-terms/term tag v)] :when t]
              [{:heading t :kind (:kind spec) :relation (:relation spec) :scheme (:scheme spec) :subdivisions []} xp])
            (when-let [s (read-intermarc spec loc)] [[s xp]])))))
    (let [specs (get fields fmt)]
      (fn [{:keys [tag occurrence] :as loc}]
        (when-let [spec (get specs tag)]
          (let [xp (str "*[local-name()='datafield'][@tag='" tag "'][" (inc occurrence) "]")]
            (map (fn [s] [s xp]) (read-subjects spec loc))))))))

(defn- runner
  "One canonical subject fragment per subject the native fragments of
   `record` hold, read by `read-subject` (`reader`)."
  [read-subject record]
  (let [rid (:id record)
        found (mapcat (fn [{fid :id loc :locator}] (when loc (for [[s xp] (read-subject loc) :when (not (bare-code? s))] [fid s xp (:tag loc)])))
                      (:fragments record))
        ;; a code that several fields repeat is one term
        found (second (reduce (fn [[seen out] [_ s _ tag :as x]]
                                (if (:codes (get intermarc-fields tag))
                                  (if (seen (:heading s)) [seen out] [(conj seen (:heading s)) (conj out x)])
                                  [seen (conj out x)]))
                              [#{} []] found))]
    (vec
     (apply concat
            (map-indexed
             (fn [n [fid {:keys [heading kind relation scheme id element-ids source lang subdivisions]} xpath]]
               (let [sid   (model/mint-fragment-id rid [:canon/subject n])
                     ev    [{:fragment fid :selector {:type :xpath :value xpath}}]
                     claim (fn [s p v] {:kind  :assertion
                                        :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                                 :provenance (model/provenance {:pass :normalize :rule :rule.subjects/attested
                                                                                                :evidence ev})})})]
                 (concat
                  [{:kind :fragment :value (model/fragment {:id sid :source [:normalize :canon/subject n]})}
                   (claim rid :canon/subject (model/reference sid))
                   (claim sid :canon/subject heading)
                   (claim sid :canon/subject-kind kind)
                   (claim sid :canon/subject-relation relation)]
                  (when scheme [(claim sid :canon/subject-scheme scheme)])
                  (when id [(claim sid :canon/subject-id id)])
                  (for [[order n] element-ids] (claim sid :canon/subject-element-id (model/structured {:order order :id n})))
                  (when source [(claim sid :canon/subject-source source)])
                  (when lang [(claim sid :canon/lang lang)])
                  (for [s subdivisions] (claim sid :canon/subject-subdivision (model/structured s))))))
             found)))))

(defn rule
  "The compiled `:normalize` rule that lifts the subjects of a record of
   format `fmt` (`:marc21`, `:unimarc`, `:intermarc`, `:mods`, `:dc`) to the
   floor."
  [fmt]
  (rules/compiled-rule {:id :rule.subjects/attested :phase :normalize :runner (partial runner (reader fmt))}))

(def ^:private rules-by-format
  (into {} (map (fn [fmt] [fmt (rule fmt)])) (conj (keys fields) :intermarc :mods :dc)))

(defn- coded-losses
  "One import-edge loss per coded value of an INTERMARC subject field, which
   is read by its label: what its code says beside it, the two bounds of a
   period or a number in digits, is on no canonical field."
  [record]
  (for [{:keys [id locator]} (:fragments record)
        :let  [{:keys [parts subdivisions]} (get intermarc-fields (:tag locator))]
        [c v] (when parts (:subfields locator))
        :let  [t (text v) data (when (and t (or (contains? parts c) (contains? subdivisions c))) (coded-data t))
               p (keyword "intermarc" (str "f" (:tag locator) "_" c))]
        :when data]
    (dx/loss {:category     :dropped
              :subject      id
              :edge         :import
              :source-field p
              :value        data
              :aspect       :qualifier
              :cause        :unimplemented
              :message      (str "INTERMARC " (:tag locator) " $" c " codes " (pr-str data) " for " (pr-str (coded-label t))
                                 ": the label is read, the code is not")})))

(defn add-subjects
  "`record`, normalised, with the subjects of its format `fmt` on the floor
   (see the ns doc)."
  [fmt record]
  (let [r (:record (runtime/run-phase record [(rules-by-format fmt)] :normalize))]
    (if (= :intermarc fmt)
      (let [ls (coded-losses r)]
        (cond-> r (seq ls) (update :diagnostics (fnil into []) ls)))
      r)))

(def ^:private subfield-codes
  (map str (concat "abcdefghijklmnopqrstuvwxyz" "0123456789")))

(defn- native [fmt tag code] (keyword (name fmt) (str "f" tag "_" code)))

(def heading-natives
  "The native subfields a subject heading joins (`:marc21/f650_a`,
   `:unimarc/f606_x`, `:intermarc/f606_g`…): each value is written as a
   part of the heading."
  (into (set (for [[fmt specs] fields
                   [tag {:keys [control each]}] specs
                   ;; an index term is its `$a` alone
                   code (if each ["a"] subfield-codes)
                   :when (not (contains? control code))]
               (native fmt tag code)))
        (for [[tag {:keys [parts subdivisions]}] intermarc-fields
              code (concat parts (keys subdivisions))]
          (native :intermarc tag code))))

(def ^:private numbered
  "The canonical fields an authority number is lifted to (`authority-ids`)."
  #{:canon/subject-id :canon/subject-element-id})

(def native-targets
  "Native subject field -> the canonical fields the subject step lifts it
   to: a heading part (or a MODS subject's heading, a MODS genre) to
   `:canon/subject`, the scheme code (`$2`) to `:canon/subject-scheme`, the
   id to `:canon/subject-id`, the source to `:canon/subject-source`."
  (merge (into {:mods/subject #{:canon/subject} :mods/genre #{:canon/subject}
                :dc/subject #{:canon/subject} :dcterms/subject #{:canon/subject}}
               (map (fn [p] [p #{:canon/subject}])) heading-natives)
         (into {} (for [[fmt specs] fields
                        [tag {:keys [id source]}] specs
                        [code targets] (cond-> {"2" #{:canon/subject-scheme}}
                                         id     (assoc id (if (= "3" id) numbered #{:canon/subject-id}))
                                         source (assoc source #{:canon/subject-source}))]
                    [(native fmt tag code) targets]))
         (into {} (for [[tag {:keys [sources dated-only]}] intermarc-fields
                        [code targets] (merge {"3" numbered "2" #{:canon/subject-scheme}}
                                              (zipmap sources (repeat #{:canon/subject-source}))
                                              (zipmap dated-only (repeat #{:canon/subject})))]
                    [(native :intermarc tag code) targets]))))

;; --- reading the floor -------------------------------------------------------

(defn occurrences
  "The subjects on `record`'s floor, in order: `{:fragment :heading :kind
   :relation :scheme :id :element-ids :source :lang :subdivisions}`, its
   subdivisions `{:order :kind :text}` sorted by order, its `:element-ids`
   the authority number of each element that has one, by its order."
  [record]
  (let [live  (remove model/out-of-force? (:assertions record))
        by-s  (group-by :subject live)
        coord (fn [fid p] (some #(when (= p (:predicate %)) (:value %)) (by-s fid)))]
    (for [a live
          :when (and (= (:id record) (:subject a)) (= :canon/subject (:predicate a)) (model/reference-value? (:value a)))
          :let [fid (get-in a [:value :value/target])
                h   (coord fid :canon/subject)]
          :when (string? h)]
      {:fragment     fid
       :heading      h
       :kind         (coord fid :canon/subject-kind)
       :relation     (coord fid :canon/subject-relation)
       :scheme       (coord fid :canon/subject-scheme)
       :id           (coord fid :canon/subject-id)
       :element-ids  (into (sorted-map) (for [a (by-s fid) :when (= :canon/subject-element-id (:predicate a))
                                              :let [{:keys [order id]} (:value/fields (:value a))]] [order id]))
       :source       (coord fid :canon/subject-source)
       :lang         (coord fid :canon/lang)
       :subdivisions (->> (by-s fid)
                          (filter #(= :canon/subject-subdivision (:predicate %)))
                          (map #(:value/fields (:value %)))
                          (sort-by :order)
                          vec)})))

(defn name-title-losses
  "A loss for each subject of `record` that names a work by a name and a
   title (a 600, 610 or 611 with a `$t`, a UNIMARC 600 or 601 with one, ADR
   0148) and that `target` writes as one title: what is the name and what
   the title is not told apart."
  [record target]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))
        locs  (into {} (for [a (:assertions record)
                             :when (= :canon/subject (:predicate a))
                             :let [loc (some frags (keep :fragment (model/evidence-of a)))]
                             :when loc]
                         [(:subject a) loc]))]
    (for [s (occurrences record)
          :let [loc (locs (:fragment s))]
          :when (and (= :work (:kind s)) (contains? #{"600" "601" "610" "611"} (:tag loc)))]
      (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/subject
                :value (:heading s) :aspect :qualifier :cause :unimplemented
                :message (str "subject " (pr-str (:heading s)) ", a name and a title, is written by the " target " export as one title: its name and its title are not told apart")}))))

(defn main-part
  "The main part of subject `s`: its heading less the subdivisions that end
   it (the heading whole when they do not)."
  [{:keys [heading subdivisions]}]
  (let [suffix (apply str (map #(str " -- " (:text %)) subdivisions))]
    (if (and (seq subdivisions) (str/ends-with? heading suffix) (> (count heading) (count suffix)))
      (subs heading 0 (- (count heading) (count suffix)))
      heading)))

(def joined-fields
  "The fields whose value is a heading, its parts joined by ` -- `: a
   format writes each part in its own place."
  #{:canon/subject :mods/subject :mods/genre})

(defn heading-parts
  "The parts of a heading joined by ` -- ` (`joined-fields`)."
  [heading]
  (str/split heading #" -- "))

(def subject-coords
  "The coords only a subject has (ADR 0075). A target that writes the
   subject names those it cannot carry per subject (`unwritten-coords`)."
  #{:canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id :canon/subject-element-id
    :canon/subject-source :canon/subject-subdivision})

(def ^:private coord-preds
  {:kind :canon/subject-kind :relation :canon/subject-relation :scheme :canon/subject-scheme
   :id :canon/subject-id :element-ids :canon/subject-element-id :source :canon/subject-source :lang :canon/lang
   :subdivisions :canon/subject-subdivision})

(defn element-id-field
  "The field a loss of assertion `a` of `record`, the authority number of one
   element of a heading (ADR 0230), names: the native subfield it was read from
   (`:intermarc/f606_3`), by which a reader finds it in the source, or the
   canonical field when its source has none."
  [record {:keys [value] :as a}]
  (let [id   (get-in value [:value/fields :id])
        locs (into {} (map (juxt :id :locator)) (:fragments record))]
    (or (some (fn [{:keys [fragment]}]
                (let [{:keys [tag subfields]} (locs fragment)]
                  (when-let [code (some (fn [[c v]] (when (= id (some-> v str str/trim)) c)) subfields)]
                    (some #(when (and (contains? native-targets %) (= (name %) (str "f" tag "_" code))) %)
                          (map :predicate (:assertions record))))))
              (model/evidence-of a))
        :canon/subject-element-id)))

(defn unwritten-coords
  "One `:dropped` export loss per coord of a subject of `record` that
   `target`'s export does not carry: `written-as` gives the subject as a
   re-import of that export reads it back, each coord that differs is lost.
   A kind or a relation lost names the heading, a scheme, id, source or
   language its own value, a subdivision its text; an element's number names
   the field of the source it is in (`element-id-field`)."
  [record target written-as]
  (for [by [(into {} (comp (filter #(= :canon/subject-element-id (:predicate %)))
                           (map (fn [a] [[(:subject a) (:value/fields (:value a))] (element-id-field record a)])))
                  (:assertions record))]
        s (occurrences record)
        :let [w (written-as s)
              h (:heading s)
              f (:fragment s)]
        [k p] coord-preds
        ;; each value lost, and the fact it is of (a kind or a relation: its
        ;; heading's)
        [v fact] (cond (= :subdivisions k) (for [d (remove (set (:subdivisions w)) (:subdivisions s))]
                                             [(:text d) [f p {:value/kind :structured :value/fields d}]])
                       (= :element-ids k) (for [[n i] (:element-ids s) :when (not= i (get (:element-ids w) n))]
                                            [{:order n :id i} [f p {:value/kind :structured :value/fields {:order n :id i}}]])
                       (= (get s k) (get w k)) nil
                       (#{:kind :relation} k) [[h [f :canon/subject h]]]
                       :else (when-let [v (get s k)] [[v [f p v]]]))]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field (if (= :element-ids k) (by [f v] p) p)
               :value v :aspect :qualifier :cause :unimplemented
               :message (str "the " (name p) " of subject " (pr-str h) " is not carried by the " target " export")})
     [fact])))

(def first-only-natives
  "The native subfields of which the subject step lifts the first only: a
   subject field's scheme (`$2`), id and source, and the authority numbers of
   a UNIMARC or INTERMARC one, which it lifts where the field says what each
   is the number of (`authority-ids`). Any other is on no canonical field."
  (into #{} (keep (fn [[p ts]] (when-not (contains? ts :canon/subject) p))) native-targets))

;; --- the WEMI view: what the Expression is about -----------------------------

(def node-classes
  "Subject kind -> the CRM class of its node in the WEMI view. A person, a
   family, a body, a meeting or a work named as a subject is an
   `E1_CRM_Entity`: typed as an agent it would read as an identified agent
   of the record, which a subject is not (ADR 0075, decision 8); its kind is
   not said. A form is always an `E55_Type` (`P2_has_type`)."
  {:topic :crm/E55_Type :genre :crm/E55_Type :place :crm/E53_Place
   :period :crm/E4_Period :event :crm/E5_Event})

(defn node-class
  "The CRM class of subject `s`'s node in the WEMI view: a form's is an
   `E55_Type`, and so is a heading with subdivisions (\"Scotland -- History
   -- Sources\"), a concept that the place, person or period of its entry
   element is not (ADR 0123); any other by its kind (`node-classes`), an
   `E1_CRM_Entity` for a kind it does not list."
  [{:keys [kind relation subdivisions]}]
  (cond (= :form relation) :crm/E55_Type
        (seq subdivisions) :crm/E55_Type
        :else              (get node-classes kind :crm/E1_CRM_Entity)))

(def form-levels
  "Scheme of a form or genre term -> the level it describes, by what the
   scheme's own definition says its terms are (ADR 0230): `:expression`, the
   form or genre of the content; `:manifestation`, the carrier. A scheme not
   listed mixes the two, as the BnF's do (\"chanson\" and \"édition
   phonographique\", \"Carte\" and \"Atlas relié\"), or defines neither: of its
   terms nothing says of which level they are."
  {"lcgft"       :expression ; carriers are out of its scope (LoC, LCGFT manual)
   "rvmgf"       :expression ; Laval's translation and adaptation of LCGFT
   "gsafd"       :expression ; genres of fiction and drama
   "gatbeg"      :expression ; the DNB's genres of fiction
   "gnd-content" :expression ; nature of the content (RDA 7.2)
   "rdacontent"  :expression
   "gnd-carrier" :manifestation
   "rdacarrier"  :manifestation
   "rdamedia"    :manifestation})

(defn form-level
  "The level form subject `s` describes: `:expression`, `:manifestation`, or
   `:either`, when its scheme does not tell (`form-levels`)."
  [{:keys [scheme]}]
  (get form-levels (some-> scheme str/trim) :either))

(defn trade-code?
  "Whether index term `s` begins with the name of a code list in parentheses
   (`(BISAC Subject Heading)FIC027000`, `(Produktform)MP3`): what it says is
   that list's to say, an audience, a format or a class, and not a topic."
  [{:keys [relation heading]}]
  (and (= :index-term relation) (boolean (re-find #"^\((?:[^()]|\([^()]*\)){3,}\)\S" (str heading)))))

(defn- own-expression
  "`[expression status]`: the Expression the record's one Manifestation
   embodies, and how sure that link is (ADR 0070); nil when there is not
   exactly one of each."
  [record]
  (let [manifs (set (map :id (view/manifestations record)))
        r4     (filter #(and (= :lrmoo/R4_embodies (:predicate %)) (contains? manifs (:subject %))
                             (model/reference-value? (:value %)) (not (model/out-of-force? %)))
                       (:assertions record))
        exprs  (distinct (map #(get-in % [:value :value/target]) r4))]
    (when (and (= 1 (count manifs)) (= 1 (count exprs)))
      [(first exprs) (if (every? #(= :asserted (:status %)) r4) :asserted :proposed)])))

(defn iri-id
  "Subject `s`'s id when it is an IRI, the node it names."
  [{:keys [id]}]
  (when (and (string? id) (re-matches #"(?i)https?://\S+" id) (nil? (nt/iri-problem id))) id))

(defn scheme-node
  "The id of the node of subject scheme `scheme` in the WEMI view: the
   authority document that lists the subjects of that scheme (ADR 0107). One
   node per scheme's code, the same in every record."
  [scheme]
  (model/mint-entity-id :crm/E32_Authority_Document [::scheme scheme]))

(defn written-scheme
  "Subject `s`'s scheme when the view writes it: a code that is a string,
   not blank."
  [{:keys [scheme]}]
  (when (and (string? scheme) (not (str/blank? scheme))) scheme))

(defn- scheme-documents
  "The authority documents of `record`'s subject schemes (`occs`), one per
   scheme's code, each identified by its code and evidenced by the subjects
   of that scheme (ADR 0107)."
  [rid occs]
  (for [[sch ss] (group-by written-scheme occs)
        :when sch
        :let [d    (scheme-node sch)
              prov (model/provenance {:pass :infer :rule :rule.subjects/link :derivation [rid]
                                      :evidence (vec (distinct (map #(hash-map :fragment (:fragment %)) ss)))})]
        f [{:kind :entity :value (model/entity {:id d :kind :crm/E32_Authority_Document :key [::scheme sch] :provenance prov})}
           {:kind :assertion :value (model/assertion {:subject d :predicate :crm/P190_has_symbolic_content :value sch
                                                      :status :asserted :provenance prov})}]]
    f))

(defn- term-type
  "The E55 Type of the text of a term: `:index-term`, `:form-term` for a form or
   genre term of no stated level, or `:subject-heading` for what a performance or
   a made thing is indexed under."
  [k]
  (let [key ["statement" (name k)]]
    {:id (model/mint-entity-id :crm/E55_Type key) :key key
     :label (case k :index-term "Index Term" :form-term "Genre or Form Term" :subject-heading "Subject Heading")}))

(defn listed?
  "Whether the vocabulary subject `s` is of lists its heading: one with no
   subdivision, or that has an authority number as a whole. A heading built of
   elements is not said to be listed (ADR 0230)."
  [{:keys [id subdivisions]}]
  (or (empty? subdivisions) (some? id)))

(defn element-nodes
  "The elements of subject `s` that have their own authority number, as
   subjects of their own, of its list: `{:heading :kind :scheme :id :order}`."
  [{:keys [kind scheme subdivisions element-ids] :as s}]
  (for [[order id] element-ids
        :let [d (some #(when (= order (:order %)) %) subdivisions)]
        :when (or d (zero? order))]
    (if d
      {:heading (:text d) :scheme scheme :id id :order order :kind (if (= :form (:kind d)) :topic (:kind d))}
      {:heading (main-part s) :scheme scheme :id id :order order :kind kind})))

(defn- concept-key
  "What the node of subject or element `s` of record `rid` is minted from: its
   heading and its kind, and the list and the number it has. A concept is its
   place in a list: one label in two lists, or under two numbers, names two."
  [rid {:keys [heading kind id] :as s}]
  (let [of [(written-scheme s) id]]
    (cond-> [(str rid) heading (str (some-> kind name))] (some some? of) (conj of))))

(defn element-identifiers
  "`{:fragment :order :node :id}` for each element of `record`'s subjects
   the view gives a node of its own (`add-subject-links`): the fragment of its
   subject, its order in the heading, its node and its authority number."
  [record]
  (let [ents (set (map :id (:entities record)))]
    (for [s (occurrences record) {:keys [id order] :as e} (element-nodes s)
          :let [n (model/mint-entity-id (node-class e) (concept-key (:id record) e))]
          :when (ents n)]
      {:fragment (:fragment s) :order order :node n :id id})))

(defn- link-runner
  "The nodes of `record`'s subjects and what links them to the record's own
   Manifestation F3 and Expression F2:

     F2 —P129_is_about→ node                         what it is about
     F2 or F3 —P2_has_type→ node                     a form of that level
     F3 —P67i_is_referred_to_by→ E33 —P67_refers_to→ node   a form of no stated level
     F3 —P67i_is_referred_to_by→ E33                 an index term

   A record of a performance or of a made thing (`view/described`) has no
   Expression. Its E7 or E22 has the forms as its types, and a subject is a text
   applied to it: neither class is one that CIDOC CRM says is about something.

     E7 or E22 —P67i_is_referred_to_by→ E33 —P67_refers_to→ node   what it is indexed under

   An E33 is the term as it is applied to the resource, a text with its type;
   P67 says that it refers to the resource, and no more. The elements of a
   heading that have their own authority number are nodes too, and the heading
   a concept made from them: node —P94i_was_created_by→ E65
   —P15_was_influenced_by→ element, the pattern of Linked Art for a compound
   concept."
  [record]
  (let [ms (view/described record)]
    (if (not= 1 (count ms))
      []
      (let [other? (not= :lrmoo/F3_Manifestation (:kind (first ms)))
            rid  (:id record)
            manif (:id (first ms))
            [expr status] (own-expression record)
            expr (or expr (first (view/expression-of record manif)))
            subj (fn [{:keys [relation] :as s}]
                   (cond (= :index-term relation)           [:index manif :asserted]
                         (and other? (not= :form relation)) [:subject manif :asserted]
                         (and other? (not= :either (form-level s))) [:type manif :asserted]
                         (not= :form relation)              (when expr [:about expr (or status :proposed)])
                         (= :either (form-level s))         [:text manif :asserted]
                         (= :manifestation (form-level s))  [:type manif :asserted]
                         :else                              (when expr [:type expr (or status :proposed)])))
            ss   (filter subj (occurrences record))
            prov (fn [rule fragment] (model/provenance {:pass :infer :rule rule :derivation [rid] :evidence [{:fragment fragment}]}))
            entity (fn [pr id k key & [iri]] {:kind :entity :value (model/entity (cond-> {:id id :kind k :key key :provenance pr} iri (assoc :iri iri)))})
            claim  (fn [pr s p v & [st]] {:kind :assertion :value (model/assertion {:subject s :predicate p :value v :status (or st :asserted) :provenance pr})})
            refer  model/reference
            node-of (fn [pr {:keys [heading] :as s} iri]
                      (let [class (node-class s)
                            key   (or iri (concept-key rid s))
                            id    (model/mint-entity-id class key)]
                        [id [(entity pr id class key iri) (claim pr id :crm/P190_has_symbolic_content heading)]]))
            text-of (fn [pr {:keys [heading fragment]} k extra]
                      (let [key [manif (name k) fragment]
                            id  (model/mint-entity-id :crm/E33_Linguistic_Object key)
                            {t :id tk :key label :label} (term-type k)
                            px  (prov :rule.subjects/term fragment)]
                        [id (into [(entity pr id :crm/E33_Linguistic_Object key)
                                   (claim pr id :crm/P190_has_symbolic_content heading)
                                   (entity px t :crm/E55_Type tk)
                                   (claim px id :crm/P2_has_type (refer t))
                                   (claim px t :crm/P190_has_symbolic_content label)]
                                  extra)]))
            lists  (fn [pr s id] (when-let [sch (written-scheme s)] [(claim pr (scheme-node sch) :crm/P71_lists (refer id))]))]
        (vec
         (apply concat
                (scheme-documents rid (filter #(and (not= :index-term (:relation %)) (or (listed? %) (seq (:element-ids %)))) ss))
                (concat
                 (for [{:keys [fragment] :as s} ss
                       :let [[how on st] (subj s)
                             pr (prov :rule.subjects/link fragment)
                             px (prov :rule.subjects/term fragment)]]
                   (if (= :index how)
                     (let [[id ps] (text-of pr s :index-term nil)] (conj ps (claim pr on :crm/P67i_is_referred_to_by (refer id))))
                     (let [[node ps] (node-of pr s (iri-id s))]
                       (concat
                        ps
                        (case how
                          :about [(claim pr on :crm/P129_is_about (refer node) st)]
                          :type  [(claim pr on :crm/P2_has_type (refer node) st)]
                          (:text :subject)
                          (let [[id ps] (text-of px s (if (= :text how) :form-term :subject-heading) nil)]
                            (conj ps (claim px on :crm/P67i_is_referred_to_by (refer id)) (claim pr id :crm/P67_refers_to (refer node)))))
                       ;; listed by its scheme's authority document (ADR 0107)
                        (when (listed? s) (lists pr s node))))))
                ;; after the subjects: an element that is one of them too has
                ;; that subject's node
                 (for [{:keys [fragment] :as s} ss
                       :let [els (seq (element-nodes s))]
                       :when (and els (not= :index-term (:relation s)))]
                   (let [px   (prov :rule.subjects/term fragment)
                         node (first (node-of px s (iri-id s)))
                         key  (into [(str rid) "compound"] (rest (concept-key rid s)))
                         e65  (model/mint-entity-id :crm/E65_Creation key)]
                     (concat [(entity px e65 :crm/E65_Creation key) (claim px node :crm/P94i_was_created_by (refer e65))]
                             (mapcat (fn [e] (let [[id ps] (node-of px e nil)]
                                               (concat ps [(claim px e65 :crm/P15_was_influenced_by (refer id))]
                                                       (lists px e id))))
                                     els)))))))))))

(def ^:private link-rule
  (rules/compiled-rule {:id :rule.subjects/link :phase :infer :runner link-runner}))

(defn add-subject-links
  "`record`, projected to WEMI, with what its own Expression is about, its
   forms and the terms it is indexed under (`link-runner`): one node per
   subject, its authority IRI's or the record's own, labelled with its
   heading (ADR 0075, decisions 3 and 4), and listed by its scheme's
   authority document when the scheme lists it (ADR 0107, 0230)."
  [record]
  (:record (runtime/run-phase record [link-rule] :infer)))

(defn written-id
  "Subject `s`'s id when the view writes it as an identifier of its node: a
   string, not blank, that is no IRI the node is (ADR 0108)."
  [{:keys [id] :as s}]
  (when (and (string? id) (not (str/blank? id)) (nil? (iri-id s))) id))

(def ^:private link-predicates
  "The properties that link a subject's node to the resource, or to the text
   that applies it (`link-runner`)."
  #{:crm/P129_is_about :crm/P2_has_type :crm/P67_refers_to :crm/P67i_is_referred_to_by})

(defn links
  "`{:assertion :subject :node}` for each subject of `record` the WEMI view
   links: the claim that links it, the subject as `occurrences` reads it, the
   id of its node."
  [record]
  (let [occ (into {} (map (juxt :fragment identity)) (occurrences record))]
    (for [a (:assertions record)
          :when (and (link-predicates (:predicate a)) (= :rule.subjects/link (get-in a [:provenance :rule])) (not (model/out-of-force? a)))
          :let [s (some occ (keep :fragment (model/evidence-of a)))]
          :when s]
      {:assertion a :subject s :node (get-in a [:value :value/target])})))

(defn linked-nodes
  "Subject fragment -> the id of the node the WEMI view writes for it
   (`add-subject-links`): the one that links it to the resource points to."
  [record]
  (into {} (for [{:keys [assertion node]} (links record)
                 f (keep :fragment (model/evidence-of assertion))]
             [f node])))

(defn linked-fragments
  "The subject fragments of `record` the WEMI view links (`add-subject-links`)."
  [record]
  (into #{} (comp (filter #(and (link-predicates (:predicate %))
                                (= :rule.subjects/link (get-in % [:provenance :rule]))
                                (not (model/out-of-force? %))))
                  (mapcat model/evidence-of)
                  (keep :fragment))
        (:assertions record)))

(defn rdf-read-back
  "Subject `s` as the WEMI view says it: its heading, its relation, its kind
   when its node's class tells it (an `E55_Type` is a genre under `P2`, a
   topic under `P129`), its id (the node when it is an IRI, an identifier of
   the node else, ADR 0108), the numbers of its elements (an identifier of
   the element's node), its scheme when it lists the heading (the authority
   document that lists its node, ADR 0107); no source or subdivision. Of an
   index term, the text and that it is one. Its
   language is the one its heading's literal is tagged with, which the view
   decides (`palomar.plugins.lrmoo.export`): none here."
  [{:keys [kind relation] :as s}]
  (let [class (node-class s)]
    (assoc s
           :kind (cond (= :index-term relation) (when (= :term kind) kind)
                       (= :crm/E1_CRM_Entity class) nil
                       (= :crm/E55_Type class) (if (= :form relation) :genre :topic)
                       :else kind)
           :id (or (iri-id s) (written-id s)) :scheme (when (and (listed? s) (not= :index-term relation)) (written-scheme s)) :source nil :lang nil :subdivisions [])))
