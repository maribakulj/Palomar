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

   A part of a statement (a place, an extent) is written with ISBD's marks, in
   a subfield that may hold others: `palomar.fidelity.marc21-description`
   judges it, its order, its indicators and the 008.

   A fact with no place is reported when a loss names it, and a silent loss
   otherwise. The other way round, a subfield no fact claims, or a fact read
   at a place that no fact claimed there states, is invented.

   So no field or string is compared to guess which loss is about which
   value: a loss accounts for the facts it names, and for no other."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.fidelity.marc21-description :as md]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.transforms :as tx]))

(defn- norm
  "A value as it is compared: white space trimmed and its runs collapsed."
  [v]
  (if (string? v) (str/replace (or (tx/strip-space v) "") #"\s+" " ") v))

(def ^:private context-coords
  "The coords whose value is a keyword, which say how a value is to be
   taken, and the predicates each qualifies."
  (assoc (select-keys cov/coord-bases [:canon/role :canon/note-kind :canon/subject-kind :canon/subject-relation :canon/rights-scope])
         :canon/statement-area  #{:canon/statement-part}
         :canon/statement-event #{:canon/statement-part}))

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

(defn- says?
  "Whether the reading `r` of a subfield (`said`) says what the fact `f`
   does: the same value; a title, a name or a date, before the mark ISBD ends
   its subfield with too."
  [f r]
  (let [[p v :as s] (said f) [q w] r]
    (or (= s r)
        (and (= :canon/subject-scheme p q) (md/term-source? v w))
        (and (= p q) (contains? #{:canon/title :canon/agent :canon/date} p) (string? v) (string? w)
             (str/starts-with? w v) (boolean (re-matches #"\s?[/:;,.=]" (subs w (count v))))))))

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

(def ^:private index-terms
  "A 653's second indicator -> the kind of thing its uncontrolled term names;
   a blank one does not say."
  {"0" :topic "1" :person "2" :corporate "3" :meeting "4" :period "5" :place "6" :genre})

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
      ;; a further title is in $b, or after a responsibility in $c; a varying
      ;; one in 246, one in another script in 880
      :canon/title          (when (and (contains? #{"245" "246" "880"} tag) (in? #{"a" "b" "c" "n" "p"})) {})
      :canon/uniform-title  (when (= "240" tag) {})
      :canon/agent          (cond (and name-field (not (in? #{"0" "1" "4"}))) {:canon/role #{name-field}}
                                  (and imprint? (in? #{"b"}))                 {:canon/role #{:publisher}})
      :canon/relator        (when (and name-field (in? #{"4" "e"})) {})
      :canon/agent-authority (when (and name-field (in? #{"0"})) {})
      :canon/agent-id       (when (and name-field (in? #{"1"})) {})
      :canon/date           (when (and imprint? (in? #{"c"}))
                              (if (= "264" tag)
                                {:canon/role (case ind2 "0" #{:production} "2" #{:distribution} "3" #{:manufacture} "1" #{nil} #{:unspecified})}
                                ;; of an unpublished resource, its creation
                                {:canon/role #{nil :creation}}))
      :canon/identifier     (when (and (contains? #{"010" "015" "016" "017" "020" "022" "024" "025" "028" "030" "032" "035" "037"} tag) (or (in? #{"a"}) (and (contains? #{"020" "024"} tag) (in? #{"z"})) (and (= "022" tag) (in? #{"y"})))) {})
      :canon/digital-object (when (and (= "856" tag) (in? #{"u"})) {})
      :canon/note           (when (in? #{"a"})
                              (case tag "500" {:canon/note-kind #{nil}} "505" {:canon/note-kind #{:contents}}
                                    "511" {:canon/note-kind #{:credits}} "520" {:canon/note-kind #{:abstract}}
                                    "504" {:canon/note-kind #{:bibliography}} "508" {:canon/note-kind #{:production-credits}}
                                    "310" {:canon/note-kind #{:frequency}} "521" {:canon/note-kind #{:audience}}
                                    "538" {:canon/note-kind #{:system-requirements}} nil))
      :canon/rights         (when (and (= "540" tag) (in? #{"a" "u"}))
                              {:canon/rights-scope #{(when (some #(= "3" (first %)) (:subfields l)) :digital-surrogate)}})
      :canon/subject        (when-let [ks (if (= "653" tag) #{(get index-terms ind2 :term)} (heading-kinds tag))]
                              (when-not (in? #{"0" "2" "5"})
                                {:canon/subject-kind ks :canon/subject-relation #{(case tag "655" :form "653" :index-term :about)}}))
      :canon/subject-subdivision (when (heading-kinds tag)
                                   (some->> (case code "v" :form "x" :topic "y" :period "z" :place nil) hash-set
                                            (hash-map :canon/subject-subdivision)))
      :canon/subject-scheme (when (heading-kinds tag)
                              (if (= "7" ind2) (when (in? #{"2"}) {}) {::value #{(thesauri ind2)}}))
      :canon/subject-id     (when (and (heading-kinds tag) (in? #{"0"})) {})
      :canon/subject-source (when (and (heading-kinds tag) (in? #{"5"})) {})
      nil)))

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
    (cond
      index
      (let [[c v] (get (vec (:subfields l)) index)] (and (= code c) (= (norm value) (norm v))))
      ;; the positions of a coded field count
      (= "008" tag) (= value (:value l))
      :else         (and l (= (norm value) (norm (:value l)))))))

(def ^:private role-rank
  "The agent roles ranked by how much they say (ADR 0142)."
  {:contributor 1 :creator 2})

(defn- overstates?
  "True when coord `c`, `stated` by the record, is `read` as one that says
   more: a contributor as a creator."
  [c stated read]
  (and (= :canon/role c) (role-rank read) (< (get role-rank stated 0) (role-rank read))))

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

(defn- words [s] (re-seq #"[\p{L}\p{M}\p{N}]+" (str s)))

(defn- in-order? [xs ys]
  (empty? (reduce (fn [xs y] (if (= (first xs) y) (rest xs) xs)) xs ys)))

(defn- title-said?
  "Whether the subfields at `places` say the title `v`: where MARC 21 holds a
   title (`standard`), in one field, its words in their order. What else those
   subfields say is their parts' to answer for."
  [places v]
  (and (= 1 (count (distinct (map (juxt :tag :occurrence) places))))
       (every? #(standard % nil :canon/title) places)
       (in-order? (words v) (mapcat (comp words :value) (sort-by :index places)))))

(defn- described
  "What `palomar.fidelity.marc21-description` is asked: of `record`, its
   `:fmt`, its `:statements`, each part with the fact it is, and the locators
   of the fields each fact was read from (`:source`)."
  [record]
  (let [locs (into {} (map (juxt :id :locator)) (:fragments record))]
    {:fmt        (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record))
     :statements (for [{:keys [fragment] :as s} (statements/occurrences record)]
                   (assoc s :parts (vec (for [p (:parts s)] (assoc p :fact [fragment :canon/statement-part (model/structured p)] :source (:locator s))))))
     :source     (reduce (fn [m a] (update m (ledger/fact a) (fnil into []) (keep locs (keep :fragment (model/evidence-of a))))) {} (:assertions record))
     ;; the source's own coded field: its date entered on file, yymmdd, and
     ;; the language an INTERMARC 008 codes
     :language   (some (fn [{:keys [tag value]}] (when (and (= "008" tag) (<= 34 (count value))) (subs value 31 34))) (vals locs))
     :entered    (some (fn [{:keys [tag value subfields]}]
                         (case tag
                           "008" (when (<= 6 (count value)) (subs value 0 6))
                           "100" (some (fn [[c v]] (when (and (= "a" c) (re-find #"^\d{8}" (str v))) (subs v 2 8))) subfields)
                           nil))
                       (vals locs))}))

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
        {:keys [fmt source] stmts :statements :as d} (described record)
        parts   (into {} (for [s stmts p (:parts s)] [(:fact p) p]))
        part?   (md/statement-verdicts (map #(assoc % :fmt fmt) stmts) (comp :at entries) fields)
        written
        (memoize
         (fn [[_ predicate _ :as f] {:keys [at losses]}]
           (if-not (every? #(holds? fields %) at)
             {:class :misplaced}
             (cond
               (not= "canon" (namespace predicate)) {:class :present}
               ;; a part: what MARC 21 says of its subfield, and the area and
               ;; event Palomar's reader takes the field for, where it reads it
               (contains? parts f)
               (let [mine  (context f)
                     same? (fn [p] (some #(and (= predicate (first (:said %))) (= mine (:context %))) (read-at [(:tag p) (:occurrence p)])))]
                 {:class (if (and (part? f) (every? same? (remove #(contains? #{"008" "044" "246" "880"} (:tag %)) at))) :present :misread)})
               (= :canon/title predicate)
               {:class (if (title-said? at (nth f 2)) :present :misread)}
               (and (= :canon/identifier predicate) (seq (source f))
                    (not-every? (fn [p] (some #(md/number-ok? fmt % (nth f 2) (:code p) (fields [(:tag p) (:occurrence p)])) (source f))) at))
               {:class :misread}
               ;; one that has not the form of its kind, which the reader of
               ;; its \"invalid\" subfield takes for no identifier
               (and (= :canon/identifier predicate) (every? #(and (#{"z" "y"} (:code %)) (standard % nil predicate)) at))
               {:class :present}
               :else
               (let [mine (full-context context f)
                     here (for [p (distinct (map (juxt :tag :occurrence) at)) r (read-at p) :when (says? f (:said r))] (:context r))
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
                                (not-any? #(overstates? % (mine %) (r %)) ds))           {:class :weakened :loss (first ls)}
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
                (cond ;; a scheme is written as its LoC code, judged where it is
                  (some (fn [[[_ p w] j]] (and (= :canon/subject-scheme p) (= :present (:class j)) (= (norm w) (norm value))))
                        (map vector through (map second js))) {:class :present}
                      ;; a part says its text, judged where it is
                  (some (fn [[o j]] (and (= :present (:class j)) (= (norm (:text (parts o))) (norm value)))) (map vector through (map second js))) {:class :present}
                  (some (fn [[{:keys [at]} _]] (word-in? (text-at fields at) v)) on) {:class :present}
                  (some #(= :reported (:class (second %))) js) (some #(when (= :reported (:class %)) %) (map second js))
                  :else {:class :misplaced}))
              :else        (if-let [l (absence-loss losses predicate)] {:class :reported :loss l} {:class :silent}))))
        claims  (for [[f {:keys [at]}] entries p at] [p f])
        claimed (into #{} (map (fn [[p _]] [(:tag p) (:occurrence p) (:index p)])) claims)
        stated  (reduce (fn [m [p f]] (update m [(:tag p) (:occurrence p)] (fnil conj #{}) f)) {} claims)
        by-place (reduce (fn [m [p f]] (cond-> m (parts f) (update [(:tag p) (:occurrence p) (:index p)] (fnil conj []) (parts f)))) {} claims)
        ;; the publisher or the date a reader makes of a part claimed there
        named?   (fn [place p v]
                   (some #(and (= (if (= :canon/agent p) :agent :date) (:kind %)) (says? [nil p (:text %)] [p v]))
                         (keep parts (get stated place))))
        ;; the title a reader makes of the subfields its parts claim
        title-of (fn [place] (words (str/join " " (for [[i [c v]] (map-indexed vector (:subfields (fields place)))
                                                        :when (and (contains? #{"a" "n" "p"} c) (by-place (conj place i)))] v))))]
    {:of of
     :invented
     (vec (distinct
           (concat
            (for [[[tag n] l] (sort-by key fields) :when (:subfields l)
                  [i [c v]] (map-indexed vector (:subfields l))
                  :when (and (not (contains? claimed [tag n i])) (not (str/blank? v)))]
              {:predicate (keyword "marc21" (str "f" tag "_" c)) :value (norm v)})
            (for [[place rs] (sort-by key read-at) {[p v :as s] :said c :context} rs
                  :when (not (or (some #(says? % s) (get stated place))
                                 ;; judged by the parts it is made of
                                 (= :canon/statement-part p)
                                 (and (= :canon/title p) (= (words v) (title-of place)))
                                 (and (contains? #{:canon/agent :canon/date} p) (named? place p v))))]
              (cond-> {:predicate p :value v} (:canon/role c) (assoc :role (:canon/role c))))
            (md/invented fmt fields by-place
                         {:coded   (select-keys d [:entered :language])
                          :main?   (boolean (some #(contains? #{"100" "110" "111"} (first %)) (keys fields)))
                          :src     (fn [place] (distinct (mapcat #(if-let [p (parts %)] [(:source p)] (when (= "canon" (namespace (second %))) (source %))) (get stated place))))}))))}))
