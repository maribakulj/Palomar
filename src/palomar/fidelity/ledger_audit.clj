(ns palomar.fidelity.ledger-audit
  "The audit of an export that keeps a ledger (`palomar.ledger`, ADR 0168),
   here MARC 21's.

   The ledger says, for each fact of the record, the subfields it was
   written in, or the losses that say why it was not. None of it is taken
   for true. For each fact the audit:

   1. goes to each place the ledger names, and checks that the document
      holds there the subfield the ledger says;
   2. takes what Palomar's own MARC 21 reader makes of that very field (each
      fact of a re-import names the field it was read from), and looks there
      for the fact: the same predicate, the same value;
   3. compares their coords (`context`: a role, a note's or a subject's kind,
      a relation, a scope). One that differs must be a loss of that fact, and
      never says more than the record (a contributor read as a creator);
   4. compares them too with what MARC 21 says of that subfield
      (`standard`), a short table written from the format's definitions: a
      fault the exporter and Palomar's reader share would pass 2 and 3.

   It also checks that a coord is in the field of the value it qualifies
   (an agent's function in that agent's field), that a part of a title, name
   or subject keeps the code its MARC 21 source gives it (`own-code?`), and
   the indicators (`expected-indicators`).

   A fact with no place is reported when a loss names it, and a silent loss
   otherwise. The other way round, a subfield no fact claims, or a fact read
   at a place that no fact claimed there states, is invented.

   So no field or string is compared to guess which loss is about which
   value: a loss accounts for the facts it names, and for no other."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.record-id :as record-id]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.transforms :as tx]))

(defn- norm
  "A value as it is compared: white space trimmed and its runs collapsed."
  [v]
  (if (string? v) (str/replace (or (tx/strip-space v) "") #"\s+" " ") v))

(def ^:private context-coords
  "The coords whose value is a keyword, which say how a value is to be
   taken, and the predicates each qualifies."
  (select-keys cov/coord-bases [:canon/role :canon/note-kind :canon/subject-kind :canon/subject-relation :canon/rights-scope]))

(defn- contexts
  "Function of a fact of assertions `as` to its context: `{coord keyword}`,
   the coords stated on its subject that qualify its predicate."
  [as]
  (let [by (reduce (fn [m {:keys [subject predicate value]}]
                     (if (and (contains? context-coords predicate) (keyword? value)) (assoc-in m [subject predicate] value) m))
                   {} as)]
    (fn [[subject predicate _]]
      (into {} (filter (fn [[c _]] (contains? (context-coords c) predicate))) (by subject)))))

(defn- said
  "What a fact says apart from its subject, as it is compared: its predicate
   and value; of a subdivision, its text (its kind is its context)."
  [[_ predicate value]]
  [predicate (norm (if (model/structured-value? value) (get-in value [:value/fields :text]) value))])

(defn- full-context
  "`context` of a fact, with a subdivision's kind."
  [context [_ predicate value :as f]]
  (cond-> (context f)
    (= :canon/subject-subdivision predicate) (assoc :canon/subject-subdivision (get-in value [:value/fields :kind]))))

;; --- what MARC 21 says ---------------------------------------------------------

(def ^:private heading-kinds
  "Subject field -> the kinds of subject it holds (a 600 of a person or a
   family; a name with a title, a work)."
  {"600" #{:person :family :work} "610" #{:corporate :work} "611" #{:meeting :work} "630" #{:work}
   "647" #{:event} "648" #{:period} "650" #{:topic} "651" #{:place} "653" #{:term} "655" #{:genre}})

(def ^:private thesauri
  "A subject field's second indicator -> the source code of the thesaurus it
   names."
  {"0" "lcsh" "1" "lcshac" "2" "mesh" "3" "nal" "5" "cash" "6" "rvm"})

(defn standard
  "What MARC 21 Bibliographic says of the subfield at `place` (its `:tag` and
   `:code`), in a field of locator `l`, for a fact of `predicate`: a map of
   coord to the set of its values there, `{}` when it says none; nil when
   that subfield holds no such fact. Written from the format, and calling
   neither the exporter nor the reader."
  [{:keys [tag code]} l predicate]
  (let [in?  (fn [codes] (contains? codes code))
        ind2 (str (:ind2 l))
        name-field (cond (#{"100" "110" "111"} tag) :creator (#{"700" "710" "711" "720"} tag) :contributor)
        imprint?   (contains? #{"260" "264"} tag)]
    (case predicate
      ;; of which code, `own-code?` says
      :canon/title          (when (and (= "245" tag) (in? #{"a" "n" "p"})) {})
      :canon/uniform-title  (when (= "240" tag) {})
      :canon/agent          (cond (and name-field (not (in? #{"0" "1" "4"}))) {:canon/role #{name-field}}
                                  (and imprint? (in? #{"b"}))                 {:canon/role #{:publisher}})
      :canon/relator        (when (and name-field (in? #{"4" "e"})) {})
      :canon/agent-authority (when (and name-field (in? #{"0"})) {})
      :canon/agent-id       (when (and name-field (in? #{"1"})) {})
      :canon/date           (when (and imprint? (in? #{"c"}))
                              (if (= "264" tag)
                                {:canon/role (case ind2 "0" #{:production} "2" #{:distribution} "3" #{:manufacture} #{nil})}
                                ;; of an unpublished resource, its creation
                                {:canon/role #{nil :creation}}))
      :canon/identifier     (when (and (= "024" tag) (in? #{"a"})) {})
      :canon/digital-object (when (and (= "856" tag) (in? #{"u"})) {})
      :canon/note           (when (in? #{"a"})
                              (case tag "500" {:canon/note-kind #{nil}} "505" {:canon/note-kind #{:contents}}
                                    "511" {:canon/note-kind #{:credits}} "520" {:canon/note-kind #{:abstract}} nil))
      :canon/rights         (when (and (= "540" tag) (in? #{"a" "u"}))
                              {:canon/rights-scope #{(when (some #(= "3" (first %)) (:subfields l)) :digital-surrogate)}})
      :canon/subject        (when-let [ks (heading-kinds tag)]
                              (when-not (in? #{"0" "2" "5"})
                                {:canon/subject-kind ks :canon/subject-relation #{(if (= "655" tag) :form :about)}}))
      :canon/subject-subdivision (when (heading-kinds tag)
                                   (some->> (case code "v" :form "x" :topic "y" :period "z" :place nil) hash-set
                                            (hash-map :canon/subject-subdivision)))
      :canon/subject-scheme (when (heading-kinds tag)
                              (if (= "7" ind2) (when (in? #{"2"}) {}) {::value #{(thesauri ind2)}}))
      :canon/subject-id     (when (and (heading-kinds tag) (in? #{"0"})) {})
      :canon/subject-source (when (and (heading-kinds tag) (in? #{"5"})) {})
      nil)))

;; --- what the record's own MARC 21 field says ----------------------------------

(defn- same-field?
  "True when a source field `from` and a field written `to` (tags) hold the
   same subfields by the format: one tag, or a name's main and added entry."
  [from to]
  (or (= from to)
      (and (re-matches #"[17](00|10|11)" (str from)) (re-matches #"[17](00|10|11)" (str to)) (= (subs from 1) (subs to 1)))))

(defn- sources
  "Function of a fact of `record` to the locators of the fields it was read
   from."
  [record]
  (let [at (into {} (map (juxt :id :locator)) (:fragments record))
        by (reduce (fn [m a] (update m (ledger/fact a) (fnil into []) (keep #(at (:fragment %)) (model/evidence-of a)))) {} (:assertions record))]
    (fn [f] (by f))))

(def ^:private entry-codes
  "The subfields that hold a title or a subject whose source does not say
   otherwise: its entry element, and a subject's subdivisions."
  {:canon/title #{"a"} :canon/uniform-title #{"a"} :canon/subject #{"a" "v" "x" "y" "z"}})

(defn- own-code?
  "False when fact `f`, written at `place`, is under another code than the one
   that says it: where its MARC 21 source field (of `locs`) has that very
   value, the code it has there; else one of the source field's codes, or an
   entry element (`entry-codes`): a part number (`$n`) is no part's name
   (`$p`), nor a language (`$l`) a form (`$k`)."
  [[_ predicate _] {:keys [tag code value]} locs]
  (let [own  (mapcat :subfields (filter #(same-field? (:tag %) tag) locs))
        here (into #{} (keep (fn [[c v]] (when (= (norm value) (norm v)) c))) own)
        free (entry-codes predicate)]
    (cond (not (contains? #{:canon/title :canon/uniform-title :canon/subject :canon/subject-subdivision :canon/agent} predicate)) true
          (seq here) (contains? here code)
          free       (or (contains? free code) (boolean (some #(= code (first %)) own)))
          :else      true)))

(defn- expected-indicators
  "What the indicators of a field `tag` written for `facts` may be, `[set
   set]`, nil for one not checked: those MARC 21 fixes for what the field
   says, or those of the source field the facts were read from (`locs`), a
   MARC 21 one (`marc21?`). `main?`: the document has a main entry."
  [tag facts locs marc21? main?]
  (let [blank  #{" "}
        digit  #(if (re-matches #"[0-9]" (str %)) (str %) " ")
        own    (when marc21? (filter #(same-field? (:tag %) tag) locs))
        of     (fn [k] (not-empty (into #{} (map (comp digit k)) own)))
        scheme (some (fn [[_ p v]] (when (= :canon/subject-scheme p) v)) facts)]
    (case tag
      "024"                          [#{"8"} blank]
      "505"                          [#{"8"} blank]
      "511"                          [#{"0"} blank]
      ("260" "500" "520" "540" "856" "653") [blank blank]
      "264"                          [blank nil]
      "245"                          [(or (of :ind1) #{(if main? "1" "0")}) (or (of :ind2) #{" " "0"})]
      "240"                          [(or (of :ind1) #{"1"}) (or (of :ind2) #{" " "0"})]
      ("100" "110" "111" "700" "710" "711")
      [(or (of :ind1)
           ;; UNIMARC's form of name, its second indicator, in the same codes
           (when-not marc21?
             (not-empty (into #{} (keep (fn [{t :tag i :ind2}] (when (and (re-matches #"70[0-2]|71[0-2]" (str t)) (re-matches #"[01]" (str i))) (str i)))) locs))))
       blank]
      "720"                          [nil blank]
      (if (heading-kinds tag)
        [(of :ind1) (if scheme nil #{"4"})]
        [nil nil]))))

;; --- what the document says, field by field ----------------------------------

(defn- fields-of
  "`{[tag occurrence] locator}`: the fields of re-imported `record`."
  [record]
  (into {} (keep (fn [{l :locator}] (when (:tag l) [[(:tag l) (:occurrence l)] l]))) (:fragments record)))

(defn- readings
  "`{[tag occurrence] [{:said :context} …]}`: the canonical facts the reader
   made of each field of re-imported `record`."
  [record]
  (let [at      (into {} (keep (fn [{:keys [id locator]}] (when (:tag locator) [id [(:tag locator) (:occurrence locator)]]))) (:fragments record))
        context (contexts (:assertions record))]
    (reduce (fn [m [place r]] (update m place (fnil conj []) r))
            {}
            (for [a (:assertions record)
                  :when (and (= "canon" (namespace (:predicate a)))
                             (or (string? (:value a)) (model/structured-value? (:value a))))
                  place (distinct (keep #(at (:fragment %)) (model/evidence-of a)))
                  :let [f (ledger/fact a)]]
              [place {:said (said f) :context (full-context context f)}]))))

(defn- align
  "Where the document holds each field of the ledger: `{[tag occurrence]
   occurrence}`, from the ledger's fields to the document's of that tag. A
   field is first the one that says exactly what the ledger wrote there,
   else the next one no field took: a field dropped from the document is
   then missing itself, not each field that came after it."
  [entries fields]
  (let [wrote (->> (for [{:keys [at]} (vals entries) p at :when (:index p)] p)
                   (reduce (fn [m {:keys [tag occurrence index code value]}]
                             (assoc-in m [tag occurrence index] [code (norm value)]))
                           {}))]
    (into {}
          (mapcat (fn [[tag ws]]
                    (let [holds (into {} (for [[[t n] l] fields :when (= t tag)]
                                           [n (into {} (map-indexed (fn [i [c v]] [i [c (norm v)]])) (:subfields l))]))
                          [same left] (reduce (fn [[m left] [n w]]
                                                (if-let [d (some #(when (= w (holds %)) %) left)]
                                                  [(assoc m n d) (remove #{d} left)]
                                                  [m left]))
                                              [{} (sort (keys holds))] (sort-by key ws))]
                      (for [[n d] (merge (zipmap (remove same (sort (keys ws))) left) same)] [[tag n] d]))))
          wrote)))

(defn- aligned
  "`entries` with each place where the document holds it (`align`); a place
   it does not hold is at no occurrence."
  [entries fields]
  (let [to (align entries fields)]
    (update-vals entries
                 (fn [e] (cond-> e
                           (:at e) (update :at (partial mapv #(cond-> % (:index %) (assoc :occurrence (to [(:tag %) (:occurrence %)]))))))))))

(defn- holds?
  "True when `fields` hold what the ledger says it wrote at `place`: that
   value, under that code, at that index of that field."
  [fields {:keys [tag occurrence index code value]}]
  (let [l (fields [tag occurrence])]
    (if index
      (let [[c v] (get (vec (:subfields l)) index)] (and (= code c) (= (norm value) (norm v))))
      (and l (= (norm value) (norm (:value l)))))))

(def ^:private role-rank
  "The agent roles ranked by how much they say (ADR 0142)."
  {:contributor 1 :creator 2})

(defn- overstates?
  "True when coord `c`, `stated` by the record, is `read`, in the context
   `r`, as one that says another thing or more, which the loss of what the
   record states does not account for: a contributor as a creator; a subject of
   a kind the format does not have as one of another kind it has. Such a
   subject is a topic or a term, which say no more than that it is a subject,
   or a genre where it is a form."
  [c stated read r]
  (case c
    ;; any role read that ranks with none (a publisher's) is another one
    :canon/role         (boolean (and read (or (not (role-rank read)) (< (get role-rank stated 0) (role-rank read)))))
    :canon/subject-kind (not (or (contains? #{nil :topic :term} read)
                                 (and (= :genre read) (= :form (:canon/subject-relation r)))))
    false))

(defn- context-loss
  "The loss among `losses` that says coord `c` of a fact of `predicate` is
   not carried, or nil."
  [losses predicate c]
  (some #(when (and (= :qualifier (dx/loss-aspect %)) (contains? #{c predicate} (dx/loss-source-field %))) %) losses))

(def ^:private written-aspects
  "Loss aspects that say the value itself is written: only its qualifier,
   granularity or provenance is lost."
  #{:qualifier :granularity :provenance})

(defn- absence-loss
  "The loss among `losses` that says a fact of `predicate` is not written,
   or nil: one of its value, or, for a coord, of the coord. A loss of a
   value's role says the value is written, and accounts for no absence."
  [losses predicate]
  (some #(when (or (not (written-aspects (dx/loss-aspect %))) (= predicate (dx/loss-source-field %) (cov/coord predicate))) %) losses))

(defn- text-at
  "The text of `fields` at `places`: their subfields, joined."
  [fields places]
  (str/join " " (for [p (distinct (map (juxt :tag :occurrence) places)) [_ v] (:subfields (fields p))] v)))

(defn- word-in? [text v]
  (let [v (cov/twin-text v)]
    (or (= v (cov/twin-text text))
        (boolean (and (seq v) (re-find (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote v) "(?![\\p{L}\\p{N}])"))
                                       (norm (str/replace text #"[\[\]]" ""))))))))

(defn judge
  "Judge an export: `entries` is its ledger, `record` what it exports (the
   assertions it states) and `back` the record its document reads back as,
   nil when nothing was written. Returns `{:of :invented}`:

   - `:of`, a function of a fact to `{:class :loss :read}`: `:present`;
     `:weakened`, written with a coord lost, `:loss` saying so; `:reported`,
     not written, `:loss` saying why (`absence-loss`); `:misread`, at its place but read there
     in another context, `:read`, that no loss declares; `:misplaced`, not
     what the document says at the place the ledger names; `:silent`,
     neither written nor said to be lost;
   - `:invented`, what the document says that no fact claims."
  [entries record back]
  (let [fields  (if back (fields-of back) {})
        entries (aligned entries fields)
        read-at (if back (readings back) {})
        context (contexts (:assertions record))
        source  (sources record)
        marc21? (boolean (some #(= "marc21" (namespace (:predicate %))) (:assertions record)))
        ;; the fields each value is written in, by its subject: a coord is
        ;; written in the field of the value it qualifies, or it qualifies another
        homes   (reduce (fn [m [[s p _] {:keys [at]}]] (update m [s p] (fnil into #{}) (map (juxt :tag :occurrence)) at)) {} entries)
        at-home? (fn [[s p _] at]
                   (if-let [bases (cov/coord-bases p)]
                     (let [hs (into #{} (mapcat #(homes [s %])) bases)] (every? #(contains? hs [(:tag %) (:occurrence %)]) at))
                     true))
        written
        (memoize
         (fn [[_ predicate _ :as f] {:keys [at losses]}]
           (if-not (and (every? #(holds? fields %) at) (at-home? f at)
                        (or (not marc21?) (every? #(own-code? f % (source f)) at))
                        (or marc21? (every? #(own-code? f % nil) at)))
             {:class :misplaced}
             (if-not (= "canon" (namespace predicate))
               {:class :present}
               (let [mine (full-context context f)
                     here (for [p (distinct (map (juxt :tag :occurrence) at)) r (read-at p) :when (= (said f) (:said r))] (:context r))
                     diff (fn [theirs] (for [c (distinct (concat (keys mine) (keys theirs))) :when (not= (mine c) (theirs c))] c))
                     ;; the reading closest to the fact
                     r    (when (seq here) (apply min-key (comp count diff) here))
                     ;; what the format says there, and where it says another
                     ;; thing than the reader's context, that
                     norms (for [p at] (standard p (fields [(:tag p) (:occurrence p)]) predicate))
                     theirs (when (and r (every? some? norms))
                              (reduce (fn [r [c vs]]
                                        (cond (= ::value c)                 (cond-> r (not (vs (norm (nth f 2)))) (assoc ::value (first vs)))
                                              (contains? vs (r c))          r
                                              :else                         (assoc r c (first vs))))
                                      r (mapcat seq norms)))
                     r    theirs]
                 (if-not r
                   {:class (if (seq here) :misread :misplaced)}
                   (let [ds (diff r) ls (map #(context-loss losses predicate %) ds)]
                     (cond (empty? ds)                                                   {:class :present}
                           (and (every? some? ls)
                                (not-any? #(overstates? % (mine %) (r %) r) ds))           {:class :weakened :loss (first ls)}
                           :else                                                         {:class :misread :read r}))))))))
        of
        (fn of [[_ predicate value :as f]]
          (let [{:keys [at through losses] :as e} (entries f)]
            (cond
              (nil? e)     {:class :silent}
              (seq at)     (written f e)
              (seq through)
              (let [js (map (juxt entries of) through)
                    on (filter #(contains? #{:present :weakened} (:class (second %))) js)
                    v  (cond-> value (contains? subjects/heading-natives predicate) subjects/coded-label)]
                (cond (some (fn [[{:keys [at]} _]] (word-in? (text-at fields at) v)) on) {:class :present}
                      ;; a thesaurus named in `$2` may be one the second indicator names
                      (and (some #(= :canon/subject-scheme (second %)) through)
                           (some (fn [[{:keys [at]} _]] (some #(= v (thesauri (str (:ind2 (fields [(:tag %) (:occurrence %)]))))) at)) on))
                      {:class :present}
                      (some #(= :reported (:class (second %))) js) (some #(when (= :reported (:class %)) %) (map second js))
                      :else {:class :misplaced}))
              :else        (if-let [l (absence-loss losses predicate)] {:class :reported :loss l} {:class :silent}))))
        claims  (for [[f {:keys [at]}] entries p at] [p f])
        claimed (into #{} (map (fn [[p _]] [(:tag p) (:occurrence p) (:index p)])) claims)
        stated  (reduce (fn [m [p f]] (update m [(:tag p) (:occurrence p)] (fnil conj #{}) (said f))) {} claims)
        writes  (reduce (fn [m [p f]] (update m [(:tag p) (:occurrence p)] (fnil conj #{}) f)) {} claims)
        main?   (boolean (some (fn [[[t _] _]] (contains? #{"100" "110" "111"} t)) fields))
        id      (record-id/source-identifier record)]
    {:of of
     :invented
     (vec (distinct
           (concat
            (for [[[tag n] l] (sort-by key fields) :when (:subfields l)
                  [i [c v]] (map-indexed vector (:subfields l))
                  :when (and (not (contains? claimed [tag n i])) (not (str/blank? v)))]
              {:predicate (keyword "marc21" (str "f" tag "_" c)) :value (norm v)})
            ;; a control field the ledger does not claim, but the 001 that
            ;; gives the source's own identifier
            (for [[[tag n] l] (sort-by key fields)
                  :when (and (re-matches #"00\d" (str tag)) (not (contains? claimed [tag n nil]))
                             (not (and (= ["001" 0] [tag n]) (= id (:value l)))))]
              {:predicate (keyword "marc21" (str "f" tag)) :value (norm (:value l))})
            (for [[[tag n] l] (sort-by key fields)
                  :let [fs (writes [tag n])] :when (and fs (:subfields l))
                  [k ok] (map vector [:ind1 :ind2] (expected-indicators tag fs (mapcat source fs) marc21? main?))
                  :let [v (if (str/blank? (str (k l))) " " (str (k l)))]
                  :when (and ok (not (contains? ok v)))]
              {:predicate (keyword "marc21" (str "f" tag "_" (name k))) :value v})
            (for [[place rs] (sort-by key read-at) {[p v :as s] :said c :context} rs
                  :when (not (contains? (get stated place) s))]
              (cond-> {:predicate p :value v} (:canon/role c) (assoc :role (:canon/role c)))))))}))
