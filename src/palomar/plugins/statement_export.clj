(ns palomar.plugins.statement-export
  "What an export writes of a record's statements (`palomar.plugins.statements`,
   ADR 0190), and what it does not, both read from one table (ADR 0192).

   A target's **table** maps each area to its parts' kinds, and each kind to the
   element that holds it (a string the target's writer knows) or to a `none`:
   the target has no element for it, and why. An entry keyed `[area event]`
   says what differs for an area of that event (a publication's, `nature`).

   `placed` gives each part its element (`:at`) or its reason not to be written
   (`:lost`): the table's, or what the part itself says (a formula that names no
   place, publisher or date; a coded date beside a transcribed one). A writer
   renders the parts that have an `:at`; `losses` declares every other, by its
   value. Neither has a list of its own, so no part is left out in silence.

   A statement also says what `:canon/title`, `:canon/date` and a publisher's
   `:canon/agent` say, which are read from the same field: a target that writes
   the statement leaves those out (`covered`)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.events :as events]
            [palomar.plugins.statements :as statements]))

(defn none
  "A table entry for a part a target has no element for, and why."
  [why]
  {:cause :inexpressible :why why})

(defn nature
  "What the publication statement `s` states: the event its field says; for
   one that says none, `:creation` for the MARC 21 or the INTERMARC 260 of a
   resource typed as unpublished (ADR 0136), `:unspecified` for a UNIMARC 210 of an unpublished
   resource and for a 214 or 264 of no known indicator (ADR 0128, 0137), and nil
   for an imprint, which is a publication's. A part `p` of a kind
   `manufacture-*` is of a manufacture, whatever its field; and one whose own
   words say that it is a distributor, a copyright date or another date than the
   publication's (`events/part-events`) is of that."
  ([s] (nature s nil))
  ([{:keys [event locator parts]} p]
   (let [{:keys [tag ind2 unpublished]} locator
         own (when p (some (fn [[q e]] (when (= (:order p) (:order q)) e)) (map vector parts (events/part-events parts event))))]
     (cond
       (and p (str/starts-with? (name (:kind p)) "manufacture"))        :manufacture
       own                                                              own
       (and unpublished (= "260" tag) (contains? #{nil :production} event)) :creation
       event                                                            event
       (or (#{"214" "264"} tag) (and (= "210" tag) (or unpublished (= "1" ind2)))) :unspecified
       :else                                                            nil))))

(defn- as-kind
  "Title part `p` after the parts `before`: a MARC 21 245 `$b` after a title
   that ends with the mark of a parallel title (`=`) or of a further one (`;`)
   is that title, by the prescribed punctuation; anything else keeps its kind."
  [before p]
  (let [mark (when (= :remainder (:kind p)) (some->> before (filter #(= :proper (:kind %))) last :text (re-find #"[=;]\s*$") str/trim))]
    (case mark "=" (assoc p :as :parallel) ";" (assoc p :as :further) (assoc p :as (:kind p)))))

(def ^:private no-date "the resource gives no date there: the field holds a formula that says so")

(defn- unsaid
  "Why the part `p` of a publication statement names nothing: a formula for no
   place, no publisher or no date (`events/unnamed?`, `events/undated?`)."
  [{:keys [kind text]}]
  (case kind
    (:place :agent :manufacture-place :manufacturer)
    (when (events/unnamed? text) "it is a formula that says no name is known, and is no name")
    (:date :manufacture-date)
    (when (or (events/undated? text) (events/unnamed? text)) no-date)
    nil))

(defn- year? [s] (boolean (re-matches #"\d{4}" (str s))))

(def ^:private range-types
  "The types of date whose two years bound one period, in an 008 of MARC 21 or
   INTERMARC (inclusive and multiple dates, a questionable date's range, a
   ceased serial) and in a UNIMARC 100 (a ceased serial, an uncertain date's
   range, a monograph published over more than a year)."
  {"008" #{"m" "q" "d" "k" "i"} "100" #{"b" "f" "g"}})

(defn- coded-date-loss
  "Why the part `p` of coded-date statement `s` is not written, or nil:
   `dated?` when a date the record transcribes is, which holds its years
   (`statements/coded-apart`)."
  [{:keys [parts locator]} dated? {:keys [kind text]}]
  (let [type (some #(when (= :type (:kind %)) (:text %)) parts)
        year (some #(when (= :first (:kind %)) (:text %)) parts)]
    (cond
      dated?                                       {:cause :unimplemented :why "the date the record transcribes is written instead"}
      (= :type kind)                               nil
      (and (statements/partial-year? text)
           (or (= :first kind) (contains? (get range-types (:tag locator)) type))) nil
      (not (year? text))                           {:cause :inexpressible :why "it is no year"}
      (= "9999" text)                              {:cause :inexpressible :why "it codes that no end is known"}
      (and (= :second kind)
           (not (and (year? year) (contains? (get range-types (:tag locator)) type))))
      {:cause :unimplemented :why "its type of date makes it no end of a period"})))

(defn- entry
  "What `table` says of the part `p` of statement `s`, a title part by the kind
   it is (`:as`)."
  [table {:keys [area] :as s} p]
  (or (get-in table [[area (if (= :publication area) (nature s p) (:event s))] (:kind p)])
      (get-in table [area (:as p (:kind p))])
      {:cause :unimplemented :why "it has no place in the export's table"}))

(defn placed
  "The statements of `record`, each part with where `table` puts it, `:at`, or
   `:lost`, `{:cause :why}`, why it is not written. `refuse`, when given, is a
   function of a statement and a part to a reason of the target's own, or nil."
  ([table record] (placed table record (constantly nil)))
  ([table record refuse]
   (let [ss     (statements/occurrences record)
         ;; a year it may date the publication by: that of a copyright need not
         dated? (boolean (some (fn [s] (and (= :publication (:area s))
                                            (some #(and (#{:date :manufacture-date} (:kind %)) (not= :copyright (nature s %))
                                                        (not (unsaid %)) (not (map? (entry table s %))))
                                                  (:parts s))))
                               ss))]
     (for [{:keys [area] :as s} ss
           :let [parts (reduce (fn [acc p] (conj acc (if (= :title area) (as-kind acc p) p))) [] (:parts s))]]
       (assoc s :parts
              (vec (for [p parts
                         :let [to    (entry table s p)
                               said  (or (when-let [w (unsaid p)] {:cause :inexpressible :why w})
                                         (when (= :coded-date area) (coded-date-loss s (and dated? (not (statements/coded-apart record s))) p))
                                         (refuse s p))]]
                     (cond (map? to) (assoc p :lost to)
                           said      (assoc p :lost said)
                           :else     (assoc p :at to)))))))))

(defn written
  "The parts of placed statement `s` (`placed`) that are written, or those
   written in one of the elements `ats`."
  ([s] (filter :at (:parts s)))
  ([s & ats] (filter #(some #{(:at %)} ats) (:parts s))))

(defn- source-part [p] (select-keys p [:order :kind :text]))

(defn part-fact
  "The fact of the floor part `p` of statement `s` is
   (`palomar.ledger/fact`)."
  [s p]
  [(:fragment s) :canon/statement-part (model/structured (source-part p))])

(defn source-field
  "The native field part `p` of statement `s` was read from, in format `fmt`:
   the subfield of that kind which holds its text (`:intermarc/f245_f`), or the
   coded field itself (`:intermarc/f008`), what a reader of a loss looks up in
   the source. `:canon/statement-part` when the statement does not say where it
   was read."
  [fmt {:keys [locator]} {:keys [kind text]}]
  (let [{:keys [tag subfields]} locator
        squash (fn [v] (str/replace (str v) #"\s+" " "))
        of?    (fn [c] (= kind (statements/kind-of fmt tag c)))
        is?    (fn [v] (= (str/trim (squash v)) (str/trim (squash text))))
        holds? (fn [v] (and (not (str/blank? text)) (str/includes? (squash v) (squash text))))
        code   (some (fn [[code? text?]] (some (fn [[c v]] (when (and (code? c) (text? v)) c)) subfields))
                     ;; the one that is it, before one that names it among others; then a subfield read
                     ;; for more than one thing (INTERMARC 260 `$i`, a date of copyright)
                     [[of? is?] [of? holds?] [any? is?] [any? holds?]])]
    (cond
      (or (nil? fmt) (nil? tag)) :canon/statement-part
      code                       (keyword (name fmt) (str "f" tag "_" code))
      ;; a coded field: UNIMARC's 100 is a subfield, the 008 is the field
      (seq subfields)            (keyword (name fmt) (str "f" tag "_" (ffirst subfields)))
      :else                      (keyword (name fmt) (str "f" tag)))))

(defn- part-losses
  "One loss per part of the statements `ss` that has a reason not to be written,
   under the field of the source it was read from (`source-field`)."
  [record ss target]
  (for [fmt [(mentions/source-format record)] s ss {:keys [kind text lost] :as p} (:parts s) :when lost]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field (source-field fmt s p)
               :value (source-part p) :cause (:cause lost)
               :message (str "the " (name kind) " " (pr-str text) " of the " (name (:area s))
                             " area is not written in " target ": " (:why lost))})
     [(part-fact s p)])))

(defn- native-parts
  "`[assertion [[statement part] …]]` for each native value of `record` in a
   subfield a statement reads (`statements/native-targets`): the parts of the
   statements `ss` of its field that hold it."
  [record ss]
  (let [locs (into {} (map (juxt :id :locator)) (:fragments record))
        by   (group-by :locator ss)
        norm (fn [s] (str/trim (str/replace (str s) #"\s+" " ")))]
    (for [{:keys [predicate value] :as a} (remove model/out-of-force? (:assertions record))
          :when (and (string? value) (not (str/blank? value)) (contains? statements/native-targets predicate))
          :let [v  (norm value)
                fs (distinct (keep locs (keep :fragment (model/evidence-of a))))]]
      [a (for [{:keys [area parts] :as s} (mapcat by fs)
               :let [same (filter #(= v (norm (:text %))) parts)]
               p (if (or (seq same) (not= :language area)) same
                     ;; several codes run together in one subfield
                     (filter #(str/includes? v (:text %)) parts))]
           [s p])])))

(defn- unread
  "The native facts of `record` in a subfield a statement reads whose value is
   on none of the statements `ss`: a code of no country, a language that is no
   code. Their predicate has a canonical field, so nothing else says that they
   are not written."
  [record ss]
  (for [[a sps] (native-parts record ss) :when (empty? sps)] a))

(defn losses
  "One `:dropped` export loss per part of the statements `ss` of `record`
   (`placed`) that `target` does not write, each of that part alone, and one per
   value of their fields that no statement holds (`unread`)."
  [record ss target]
  (concat
   (part-losses record ss target)
   (for [{:keys [predicate value] :as a} (unread record ss)]
     (ledger/about
      (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field predicate :value value :cause :inexpressible
                :message (str (pr-str predicate) " " (pr-str value) " is no value an area of the description states: not written in " target)})
      [(ledger/fact a)]))))

(declare unmarked)

(def coords
  "The floor's predicates of a statement, all of which an export that uses
   `losses` accounts for."
  (conj statements/coords :canon/statement))

(def ^:private twins
  "Canonical field -> the area whose statement says the same, and the kinds of
   its parts."
  {:canon/title [:title #{:proper :part-number :part-name}]
   :canon/date  [:publication #{:date}]
   :canon/agent [:publication #{:agent}]})

(defn covered
  "A function of a canonical title, date or agent, an assertion of `record`, to
   the statement read from the same field and the parts of it that value is made
   of, `[statement parts]`; nil when no statement says it."
  [record]
  (let [locs (into {} (map (juxt :id :locator)) (:fragments record))
        by   (group-by (juxt :area :locator) (statements/occurrences record))]
    (fn [{:keys [predicate value] :as a}]
      (when-let [[area kinds] (and (string? value) (twins predicate))]
        (some (fn [loc]
                (some (fn [s]
                        (let [v  (str/replace value #"\s+" " ")
                              ps (filter #(and (kinds (:kind %)) (let [t (str/replace (:text %) #"\s+" " ") u (unmarked t)]
                                                                ;; joined with the next part, it loses the mark before that
                                                                   (str/includes? v (if (str/blank? u) t u)))) (:parts s))]
                          (when (seq ps) [s ps])))
                      (by [area loc])))
              (keep locs (keep :fragment (model/evidence-of a))))))))

(defn through
  "`[fact [part-fact …]]` for each fact of `record` that an export of its
   statements writes, or loses, with their parts: a canonical title, date or
   agent a statement says (`covered`), and a native value one was read from
   (`palomar.ledger/ledger`)."
  [record]
  (let [c (covered record)]
    (concat (for [a (:assertions record) :let [[s ps] (c a)] :when s] [(ledger/fact a) (map #(part-fact s %) ps)])
            (for [[a sps] (native-parts record (statements/occurrences record)) :when (seq sps)]
              [(ledger/fact a) (map #(apply part-fact %) sps)]))))

(defn uncovered
  "`record` without the canonical titles, dates and agents a statement of it
   says (`covered`): what is left for an export to write beside its
   statements."
  [record]
  (if (seq (statements/occurrences record))
    (let [c (covered record)] (update record :assertions (fn [as] (vec (remove c as)))))
    record))

(defn unmarked
  "Text `s` without the ISBD mark that introduces the next area or part, which
   MARC 21 records at the end of a subfield (`Paris :`, `Hetzel,`). The `+`
   of an accompanying item is `statements/compose`'s to read: a title may end
   with one (`C++`)."
  [s]
  (str/replace (str s) #"(?<!\s)\s*[/:;=,]\s*$" ""))

(defn performance-text
  "The performance placed statement `s` describes, as the BnF writes it in its
   own Dublin Core: `Représentation : Paris (fr) : Théâtre Marigny (Léon
   Volterra), 19461212`. Nil when no part of it is written."
  [s]
  (let [ps (seq (written s))]
    (when ps
      (str "Représentation : "
           (:text (reduce (fn [{:keys [text]} {:keys [kind] t :text}]
                            {:text (cond (#{:country :director} kind) (str text (when (seq text) " ") "(" t ")")
                                         (empty? text)                t
                                         (= :date kind)               (str text ", " t)
                                         (= :place kind)              (str text " ; " t)
                                         :else                        (str text " : " t))})
                          {:text ""} ps))))))

(def note-words
  "The event of a statement that a target writes in words, as a note or after an
   explanatory label -> the words, those of the BnF's own records where it has
   them (its UNIMARC 300 for an INTERMARC 440)."
  {:show "Document relatif au spectacle" :same-show "Autre représentation du même spectacle" :performed-work "Œuvre représentée"
   :reproduced-as "Reproduit comme" :reproduction-of "Reproduction de" :reviewed "Document analysé"
   :form "Titre de forme" :collective "Titre de regroupement" :expanded "Titre développé" :modernized "Titre en forme moderne"
   :cataloguer "Titre ajouté par le catalogueur" :cartographic-series "Vedette de série"})

(defn event-losses
  "One `:under-specified` loss per statement of `ss` (`placed`) written in
   `target` where nothing says what its event is (`unsaid?`, a predicate on the
   statement): that a title is the cover's, that a resource is the continuation."
  [record ss target unsaid?]
  (for [{:keys [area event fragment] :as s} ss :when (and event (statements/event-label area event) (seq (written s)) (unsaid? s))]
    (ledger/about
     (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/statement-event
               :value event :aspect :qualifier :cause :inexpressible
               :message (str (pr-str (:text (first (written s)))) " is written in " target " without what it is: "
                             (statements/event-label area event))})
     [[fragment :canon/statement-event event]])))

(defn publisher-groups
  "The written parts of publication statement `s`, in the runs a target writes
   apart: those of one event (`nature`), and, when the field tells several
   publishers apart (`events/part-groups`), those of one publisher; a date that
   closes the field dates each of them. A place that is not written, a formula
   for none (`[S.l.]`), still tells its publisher from the next. The printers of
   a field are told apart in the same way."
  [s]
  (mapcat (fn [ps]
            (let [n     (nature s (first ps))
                  here  (into #{} (keep :order) ps)
                  gs    (when-let [gs (events/part-groups (for [p (:parts s) :when (and (:order p) (= n (nature s p)))]
                                                            ;; printers are told apart as publishers are
                                                            (update p :kind #(case % :manufacture-place :place :manufacturer :agent :manufacture-date :date %))))]
                          (seq (keep (fn [g] (not-empty (filterv #(and (here (:order %)) (some #{(:order %)} (map :order g))) ps))) gs)))
                  close (when gs (let [date? (comp #{:date :manufacture-date} :kind) d (last (last gs))] (when (and (date? d) (not-any? date? (mapcat identity (butlast gs)))) d)))]
              (if gs (map #(if (and close (not (identical? % (last gs)))) (conj (vec %) close) %) gs) [ps])))
          (partition-by #(nature s %) (written s))))

(defn title-groups
  "The written title parts of placed statement `s` in runs, one per title: each
   title (a proper, a further, another author's, a parallel one) with the parts
   that follow it."
  [s]
  (let [starts? (comp boolean #{:proper :further :other-author :parallel} :as)]
    (reduce (fn [acc p] (if (or (empty? acc) (and (starts? p) (some starts? (peek acc))))
                          (conj acc [p])
                          (conj (pop acc) (conj (peek acc) p))))
            [] (:parts s))))

(defn compose
  "`parts` of an area as one ISBD string (`statements/compose`), a part under
   the kind it is (`:as`), each without the mark the source ends it with, which
   introduces the next."
  [area parts]
  (statements/compose {:area area :parts (for [{:keys [kind as text]} parts :let [t (unmarked text)] :when (not (str/blank? t))]
                                           {:kind (or as kind) :text t})}))

(defn show-text
  "The performance that the related resource of placed statement `s` is, as the
   BnF's own UNIMARC note gives it: `Coriolan : drame. - Lyon : Théâtre
   romain de Fourvière, 19530704`."
  [s]
  (compose :related (written s)))
