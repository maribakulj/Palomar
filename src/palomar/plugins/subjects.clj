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
            "608" {:kind :genre :relation :form}
            ;; an uncontrolled term: the BnF's, its INTERMARC 619 converted,
            ;; state no type (ADR 0084); each `$a` is a term of its own
            ;; (ADR 0165)
            "610" {:kind :term :scheme (constantly nil) :each true}})}))

(defn- text
  "A source string as a part of a subject: without the white space of any kind
   at its edges, nil when it has nothing else (ADR 0096)."
  [s]
  (some-> s str tx/strip-space))

(defn read-field
  "The subject the field at `locator` states, read by `spec` (an entry of
   `fields`): `{:heading :kind :relation :scheme :id :source :subdivisions}`,
   or nil when it names nothing. A field whose spec says `:each` (an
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
        first-of (fn [code] (some (fn [[c v]] (when (= code c) v)) sfs))]
    (when (seq main)
      {:heading      (str/join " -- " (cons (str/join join main) (map :text subs)))
       :kind         (if (keyword? kind) kind (kind locator))
       :relation     relation
       :scheme       (scheme locator (first-of "2"))
       :id           (when id (first-of id))
       :source       (when source (first-of source))
       :subdivisions subs})))

(defn read-subjects
  "The subjects the field at `locator` states, read by `spec` (an entry of
   `fields`), in order: one, read by `read-field`, or, for a field whose spec
   says `:each` (MARC 21 653, UNIMARC 610: each `$a` is an index term of its
   own, ADR 0165), one per main subfield, never their join."
  [spec {:keys [subfields] :as locator}]
  (if (:each spec)
    (let [{:keys [control subdivisions]} spec
          ctl (filter (fn [[c _]] (contains? control c)) subfields)]
      (vec (for [[c v] subfields
                 :when (not (or (contains? control c) (contains? subdivisions c)))
                 :let  [s (read-field spec (assoc locator :subfields (cons [c v] ctl)))]
                 :when s]
             s)))
    (vec (keep identity [(read-field spec locator)]))))

;; --- INTERMARC ---------------------------------------------------------------

(def ^:private intermarc-619-kinds
  "INTERMARC 619 (an uncontrolled subject term): the second indicator says
   what the term names; blank, not stated: a `:term` (ADR 0084)."
  {"0" :person "1" :corporate "3" :work "4" :work "5" :work "6" :topic "7" :place})

(def intermarc-fields
  "INTERMARC (B) subject tag -> how to read the field, as the BnF documents
   it (ADR 0078): `:kind` (a keyword, or a function of the field's locator),
   `:relation`, `:scheme` (the vocabulary the field implies, the one the
   BnF's own UNIMARC of the record names: an INTERMARC subject field carries
   no `$2`), `:parts`, the subfields that are a part of an element of the
   heading, and `:subdivisions`, the codes that start a subdivision, with its
   kind. Every other subfield is not part of the heading; the first `$3` is
   the authority number. In 619, `$z` is a period when it is a date, and
   otherwise not read (`:dated-only`, ADR 0080); `$2` is the term's source
   (`:sources`)."
  (let [subdivisions {"x" :topic "y" :place "z" :period}
        spec (fn [kind relation scheme parts & [subs]]
               {:kind kind :relation relation :scheme scheme :parts (set (map str parts))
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
     "616" (spec :topic :about nil "adgo" {})
     "617" (spec :place :about nil "abcdgos7")
     "619" (assoc (spec (fn [{:keys [ind2]}] (get intermarc-619-kinds ind2 :term)) :about nil "abcdeghlmoqrstu"
                        {"x" :topic "y" :place "i" :period "z" :period})
                  :dated-only #{"z"} :sources #{"2"})
     "641" (spec :genre :form "frTICO" "a" {"z" :period})
     "646" (spec :genre :form "frTICO" "a" {})
     "647" (spec :genre :form nil "a" {})}))

(defn coded-label
  "The label of a BnF coded value, `v` itself when it is not one: a coded
   date `+* 1601......- 1700......+:XVIIe siècle:` gives `XVIIe siècle`, a
   coded number `:XIV:+14+` gives `XIV`."
  [v]
  (or (some-> (or (re-matches #"\+\*.*\+:(.*):" v) (re-matches #":(.+):\+.*\+" v)) second tx/strip-space)
      v))

(defn- dated? [v]
  (or (not= v (coded-label v)) (boolean (re-find #"\d" v))))

(defn- add-part
  "Element `el` (`{:text :last}`, `:last` the code of its last part) with
   part `v` of code `c`: a precision (`$g`) in parentheses, the precisions
   that follow one another in one (`Tibre (Italie ; cours d'eau)`), the
   rest of the element (`$s`) after a space, any other part after a comma."
  [{:keys [text last] :as el} c v]
  (assoc el
         :last c
         :text (cond (str/blank? text) v
                     (and (= "g" c) (= "g" last) (str/ends-with? text ")")) (str (subs text 0 (dec (count text))) " ; " v ")")
                     (= "g" c) (str text " (" v ")")
                     (= "s" c) (str text " " v)
                     :else (str text ", " v))))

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
        main     (:text (first els))
        subs     (map-indexed (fn [i {k :kind t :text}] {:order (inc i) :kind k :text t}) (rest els))]
    (when-not (str/blank? main)
      {:heading      (str/join " -- " (cons main (map :text subs)))
       :kind         (if (keyword? kind) kind (kind locator))
       :relation     relation
       :scheme       scheme
       :id           (some (fn [[c v]] (when (= "3" c) v)) sfs)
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
        (when-let [s (read-intermarc spec loc)]
          [[s (str "*[local-name()='datafield'][@tag='" tag "'][" (inc occurrence) "]")]])))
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
        found (mapcat (fn [{fid :id loc :locator}] (when loc (for [[s xp] (read-subject loc)] [fid s xp])))
                      (:fragments record))]
    (vec
     (apply concat
            (map-indexed
             (fn [n [fid {:keys [heading kind relation scheme id source lang subdivisions]} xpath]]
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

(defn- undated-losses
  "One import-edge loss per undated value of an INTERMARC subfield read only
   when it is a date (`:dated-only`, a 619 `$z`): the BnF documents it as the
   term's source or a chronological subdivision, and undated nothing tells
   which, so it is not read (ADR 0080)."
  [record]
  (for [{:keys [locator]} (:fragments record)
        :let  [{:keys [dated-only]} (get intermarc-fields (:tag locator))]
        :when (seq dated-only)
        [c v] (:subfields locator)
        :let  [t (text v)]
        :when (and t (contains? dated-only c) (not (dated? t)))]
    (dx/loss {:category     :dropped
              :subject      (:id record)
              :edge         :import
              :source-field (keyword "intermarc" (str "f" (:tag locator) "_" c))
              :value        t
              :message      (str "INTERMARC " (:tag locator) " $" c " " (pr-str t)
                                 " is the term's source or a period, and undated nothing tells which: not read")})))

(defn add-subjects
  "`record`, normalised, with the subjects of its format `fmt` on the floor
   (see the ns doc)."
  [fmt record]
  (let [r (:record (runtime/run-phase record [(rules-by-format fmt)] :normalize))]
    (if (= :intermarc fmt)
      (let [ls (undated-losses r)]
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
                   [tag {:keys [control]}] specs
                   code subfield-codes
                   :when (not (contains? control code))]
               (native fmt tag code)))
        (for [[tag {:keys [parts subdivisions]}] intermarc-fields
              code (concat parts (keys subdivisions))]
          (native :intermarc tag code))))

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
                        [code target] (cond-> {"2" :canon/subject-scheme}
                                        id     (assoc id :canon/subject-id)
                                        source (assoc source :canon/subject-source))]
                    [(native fmt tag code) #{target}]))
         (into {} (for [[tag {:keys [sources dated-only]}] intermarc-fields
                        [code targets] (merge {"3" #{:canon/subject-id}}
                                              (zipmap sources (repeat #{:canon/subject-source}))
                                              (zipmap dated-only (repeat #{:canon/subject})))]
                    [(native :intermarc tag code) targets]))))

;; --- reading the floor -------------------------------------------------------

(defn occurrences
  "The subjects on `record`'s floor, in order: `{:fragment :heading :kind
   :relation :scheme :id :source :lang :subdivisions}`, its subdivisions
   `{:order :kind :text}` sorted by order."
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
  #{:canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id
    :canon/subject-source :canon/subject-subdivision})

(def ^:private coord-preds
  {:kind :canon/subject-kind :relation :canon/subject-relation :scheme :canon/subject-scheme
   :id :canon/subject-id :source :canon/subject-source :lang :canon/lang
   :subdivisions :canon/subject-subdivision})

(defn unwritten-coords
  "One `:dropped` export loss per coord of a subject of `record` that
   `target`'s export does not carry: `written-as` gives the subject as a
   re-import of that export reads it back, each coord that differs is lost.
   A kind or a relation lost names the heading, a scheme, id, source or
   language its own value, a subdivision its text."
  [record target written-as]
  (for [s (occurrences record)
        :let [w (written-as s)
              h (:heading s)
              f (:fragment s)]
        [k p] coord-preds
        ;; each value lost, and the fact it is of (a kind or a relation: its
        ;; heading's)
        [v fact] (cond (= :subdivisions k) (for [d (remove (set (:subdivisions w)) (:subdivisions s))]
                                             [(:text d) [f p {:value/kind :structured :value/fields d}]])
                       (= (get s k) (get w k)) nil
                       (#{:kind :relation} k) [[h [f :canon/subject h]]]
                       :else (when-let [v (get s k)] [[v [f p v]]]))]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
               :value v :aspect :qualifier :cause :unimplemented
               :message (str "the " (name p) " of subject " (pr-str h) " is not carried by the " target " export")})
     [fact])))

(def first-only-natives
  "The native subfields of which the subject step lifts the first only: a
   subject field's scheme (`$2`), id and source. A later one (a UNIMARC
   subdivision's own `$3`) is on no canonical field."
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

(defn- link-runner
  [record]
  (if-let [[expr status] (own-expression record)]
    (let [rid (:id record)]
      (vec
       (apply concat
              (scheme-documents rid (occurrences record))
              (for [{:keys [fragment heading kind relation] :as s} (occurrences record)
                    :let [form?  (= :form relation)
                          class  (node-class s)
                          iri    (iri-id s)
                          key    (or iri [(str rid) heading (str (some-> kind name))])
                          node   (model/mint-entity-id class key)
                          prov   (model/provenance {:pass :infer :rule :rule.subjects/link :derivation [rid]
                                                    :evidence [{:fragment fragment}]})]]
                (concat
                 [{:kind :entity :value (model/entity (cond-> {:id node :kind class :key key :provenance prov} iri (assoc :iri iri)))}
                  {:kind :assertion :value (model/assertion {:subject node :predicate :crm/P190_has_symbolic_content :value heading
                                                             :status :asserted :provenance prov})}
                  {:kind :assertion :value (model/assertion {:subject expr :predicate (if form? :crm/P2_has_type :crm/P129_is_about)
                                                             :value (model/reference node) :status status :provenance prov})}]
                 ;; listed by its scheme's authority document (ADR 0107)
                 (when-let [sch (written-scheme s)]
                   [{:kind :assertion :value (model/assertion {:subject (scheme-node sch) :predicate :crm/P71_lists
                                                               :value (model/reference node) :status :asserted :provenance prov})}]))))))
    []))

(def ^:private link-rule
  (rules/compiled-rule {:id :rule.subjects/link :phase :infer :runner link-runner}))

(defn add-subject-links
  "`record`, projected to WEMI, with what its own Expression is about
   (`P129_is_about`) or has as its form (`P2_has_type`): one node per
   subject, its authority IRI's or the record's own, labelled with its
   heading (ADR 0075, decisions 3 and 4), and listed by its scheme's
   authority document (ADR 0107)."
  [record]
  (:record (runtime/run-phase record [link-rule] :infer)))

(defn linked-nodes
  "Subject fragment -> the id of the node the WEMI view writes for it
   (`add-subject-links`): the node its heading labels, not its scheme's
   authority document (ADR 0107)."
  [record]
  (let [docs (into #{} (keep #(when (= :crm/E32_Authority_Document (:kind %)) (:id %))) (:entities record))]
    (into {} (for [a (:assertions record)
                   :when (and (= :crm/P190_has_symbolic_content (:predicate a))
                              (= :rule.subjects/link (get-in a [:provenance :rule]))
                              (not (docs (:subject a))))
                   ev (model/evidence-of a) :when (:fragment ev)]
               [(:fragment ev) (:subject a)]))))

(defn written-id
  "Subject `s`'s id when the view writes it as an identifier of its node: a
   string, not blank, that is no IRI the node is (ADR 0108)."
  [{:keys [id] :as s}]
  (when (and (string? id) (not (str/blank? id)) (nil? (iri-id s))) id))

(defn linked-fragments
  "The subject fragments of `record` the WEMI view links (`add-subject-links`)."
  [record]
  (into #{} (comp (filter #(and (#{:crm/P129_is_about :crm/P2_has_type} (:predicate %))
                                (= :rule.subjects/link (get-in % [:provenance :rule]))
                                (not (model/out-of-force? %))))
                  (mapcat model/evidence-of)
                  (keep :fragment))
        (:assertions record)))

(defn rdf-read-back
  "Subject `s` as the WEMI view says it: its heading, its relation, its kind
   when its node's class tells it (an `E55_Type` is a genre under `P2`, a
   topic under `P129`), its id (the node when it is an IRI, an identifier of
   the node else, ADR 0108), its scheme (the authority document that lists
   its node, ADR 0107); no source or subdivision. Its
   language is the one its heading's literal is tagged with, which the view
   decides (`palomar.plugins.lrmoo.export`): none here."
  [{:keys [kind relation] :as s}]
  (let [class (node-class s)]
    (assoc s
           :kind (cond (= :crm/E1_CRM_Entity class) nil
                       (= :crm/E55_Type class) (if (= :form relation) :genre :topic)
                       :else kind)
           :id (or (iri-id s) (written-id s)) :scheme (written-scheme s) :source nil :lang nil :subdivisions [])))
