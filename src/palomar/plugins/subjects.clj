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
   ` -- `. Every
   claim is asserted and evidenced by the field it was read in. A subject
   field is never an agent occurrence of the record (`palomar.mentions` reads
   no subject field)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]))

(def marc21-schemes
  "MARC21 second indicator of a subject field -> the Subject Heading and
   Term Source Code it names; 7 is `$2`, 4 and blank name none."
  {"0" "lcsh" "1" "lcshac" "2" "mesh" "3" "nal" "5" "cash" "6" "rvm"})

(def ^:private marc21-653-kinds
  "MARC21 653 (an uncontrolled index term): the second indicator says what
   the term names."
  {"0" :topic "1" :person "2" :corporate "3" :meeting "4" :period "5" :place "6" :genre})

(def fields
  "Format -> subject tag -> how to read the field: `:kind` (a keyword, or a
   function of the field's locator), `:relation`, the subdivision codes and
   their kinds, the codes that are not part of the heading, the scheme (a
   function of the locator and its first `$2`), the id code, the source code,
   and the separator of the main part's subfields."
  (let [marc21-scheme (fn [{:keys [ind2]} s2] (if (= "7" ind2) s2 (marc21-schemes ind2)))
        marc21 {:subdivisions {"v" :form "x" :topic "y" :period "z" :place}
                :control      #{"0" "1" "2" "3" "4" "5" "6" "8" "e"}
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
           {"600" {:kind (fn [{:keys [ind1]}] (if (= "3" ind1) :family :person))}
            "610" {:kind :corporate}
            "611" {:kind :meeting}
            "630" {:kind :work}
            "647" {:kind :event}
            "648" {:kind :period}
            "650" {:kind :topic}
            "651" {:kind :place}
            "653" {:kind (fn [{:keys [ind2]}] (get marc21-653-kinds ind2 :topic))
                   :scheme (constantly nil)}
            "655" {:kind :genre :relation :form}})
     :unimarc
     (into {}
           (map (fn [[tag m]] [tag (merge unimarc {:relation :about} m)]))
           {"600" {:kind :person}
            "601" {:kind (fn [{:keys [ind1]}] (if (= "1" ind1) :meeting :corporate))}
            "602" {:kind :family}
            "604" {:kind :work}
            "605" {:kind :work}
            "606" {:kind :topic}
            "607" {:kind :place}
            "608" {:kind :genre :relation :form}
            "610" {:kind :topic :scheme (constantly nil)}})}))

(defn- text [s] (some-> s str/trim not-empty))

(defn read-field
  "The subject the field at `locator` states, read by `spec` (an entry of
   `fields`): `{:heading :kind :relation :scheme :id :source :subdivisions}`,
   or nil when it names nothing."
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
   fragment (`palomar.plugins.dc`): a topic it is about, its heading whole,
   with its language; DC says no kind, scheme or subdivision (ADR 0077)."
  [{:keys [text lang]}]
  (when-let [t (some-> text str/trim not-empty)]
    {:heading t :kind :topic :relation :about :lang (some-> lang str/trim not-empty) :subdivisions []}))

(defn- reader
  "Format `fmt` -> a function of a native fragment to `[subject xpath]`, or
   nil when the fragment holds no subject."
  [fmt]
  (case fmt
    :mods
    (fn [{:keys [tag occurrence] :as loc}]
      (when (#{"subject" "genre"} tag)
        (when-let [s (read-mods loc)]
          [s (str "*[local-name()='" tag "'][" (inc occurrence) "]")])))
    :dc
    (fn [{:keys [tag ns occurrence] :as loc}]
      (when (= "subject" tag)
        (when-let [s (read-dc loc)]
          [s (str "*[local-name()='subject' and namespace-uri()='" ns "'][" (inc occurrence) "]")])))
    (let [specs (get fields fmt)]
      (fn [{:keys [tag occurrence] :as loc}]
        (when-let [spec (get specs tag)]
          (when-let [s (read-field spec loc)]
            [s (str "*[local-name()='datafield'][@tag='" tag "'][" (inc occurrence) "]")]))))))

(defn- runner
  "One canonical subject fragment per subject the native fragments of
   `record` hold, read by `read-subject` (`reader`)."
  [read-subject record]
  (let [rid (:id record)
        found (keep (fn [{fid :id loc :locator}] (when loc (when-let [[s xp] (read-subject loc)] [fid s xp])))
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
   format `fmt` (`:marc21`, `:unimarc`, `:mods`, `:dc`) to the floor."
  [fmt]
  (rules/compiled-rule {:id :rule.subjects/attested :phase :normalize :runner (partial runner (reader fmt))}))

(def ^:private rules-by-format
  (into {} (map (fn [fmt] [fmt (rule fmt)])) (conj (keys fields) :mods :dc)))

(defn add-subjects
  "`record`, normalised, with the subjects of its format `fmt` on the floor
   (see the ns doc)."
  [fmt record]
  (:record (runtime/run-phase record [(rules-by-format fmt)] :normalize)))

(def ^:private subfield-codes
  (map str (concat "abcdefghijklmnopqrstuvwxyz" "0123456789")))

(defn- native [fmt tag code] (keyword (name fmt) (str "f" tag "_" code)))

(def heading-natives
  "The native subfields a subject heading joins (`:marc21/f650_a`,
   `:unimarc/f606_x`…): each value is written as a part of the heading."
  (set (for [[fmt specs] fields
             [tag {:keys [control]}] specs
             code subfield-codes
             :when (not (contains? control code))]
         (native fmt tag code))))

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
                    [(native fmt tag code) #{target}]))))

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
              h (:heading s)]
        [k p] coord-preds
        v (cond (= :subdivisions k) (map :text (remove (set (:subdivisions w)) (:subdivisions s)))
                (= (get s k) (get w k)) nil
                (#{:kind :relation} k) [h]
                :else (when (get s k) [(get s k)]))]
    (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
              :value v :aspect :qualifier :cause :unimplemented
              :message (str "the " (name p) " of subject " (pr-str h) " is not carried by the " target " export")})))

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

(defn- link-runner
  [record]
  (if-let [[expr status] (own-expression record)]
    (let [rid (:id record)]
      (vec
       (apply concat
              (for [{:keys [fragment heading kind relation] :as s} (occurrences record)
                    :let [form?  (= :form relation)
                          class  (if form? :crm/E55_Type (get node-classes kind :crm/E1_CRM_Entity))
                          iri    (iri-id s)
                          key    (or iri [(str rid) heading (str (some-> kind name))])
                          node   (model/mint-entity-id class key)
                          prov   (model/provenance {:pass :infer :rule :rule.subjects/link :derivation [rid]
                                                    :evidence [{:fragment fragment}]})]]
                [{:kind :entity :value (model/entity (cond-> {:id node :kind class :key key :provenance prov} iri (assoc :iri iri)))}
                 {:kind :assertion :value (model/assertion {:subject node :predicate :crm/P190_has_symbolic_content :value heading
                                                            :status :asserted :provenance prov})}
                 {:kind :assertion :value (model/assertion {:subject expr :predicate (if form? :crm/P2_has_type :crm/P129_is_about)
                                                            :value (model/reference node) :status status :provenance prov})}]))))
    []))

(def ^:private link-rule
  (rules/compiled-rule {:id :rule.subjects/link :phase :infer :runner link-runner}))

(defn add-subject-links
  "`record`, projected to WEMI, with what its own Expression is about
   (`P129_is_about`) or has as its form (`P2_has_type`): one node per
   subject, its authority IRI's or the record's own, labelled with its
   heading (ADR 0075, decisions 3 and 4)."
  [record]
  (:record (runtime/run-phase record [link-rule] :infer)))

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
   topic under `P129`), its id when it is an IRI; no scheme, source or
   subdivision. Its language is the one its heading's literal is tagged
   with, which the view decides (`palomar.plugins.lrmoo.export`): none
   here."
  [{:keys [kind relation] :as s}]
  (let [class (if (= :form relation) :crm/E55_Type (get node-classes kind))]
    (assoc s
           :kind (cond (nil? class) nil
                       (= :crm/E55_Type class) (if (= :form relation) :genre :topic)
                       :else kind)
           :id (iri-id s) :scheme nil :source nil :lang nil :subdivisions [])))
