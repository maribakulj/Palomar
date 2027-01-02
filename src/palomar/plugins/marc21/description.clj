(ns palomar.plugins.marc21.description
  "The descriptive areas of a MARC 21 record (245, 250, 254 to 256, 260, 264,
   300, 362, 490), of its other titles (210, 222, 243, 246, 247), of its links
   (765 to 787) and of its classifications (080 to 084), from the statements of its source (`:canon/statement`, ADR
   0190, 0197).

   A MARC 21 source's field is written as it is: its tag, its indicators and
   the subfields the floor reads. A UNIMARC or an INTERMARC one is written in
   the MARC 21 field of its area, following the LoC's UNIMARC to MARC 21
   specifications: its parts keep their order; each goes to its own subfield;
   ISBD's mark for a part ends the subfield before it, where MARC 21 puts it.
   A part whose subfield may not be repeated, or which MARC 21 keeps in the
   subfield already open (a second title after `$b`, what follows a first
   statement of responsibility), is joined to it after its mark.

   What a source field states is written once: the title, the date and the
   publisher read from it (`:canon/title`, `:canon/date`, `:canon/agent`) are
   facts of the same subfields."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.events :as events]
            [palomar.plugins.marc21 :as marc21]
            [palomar.plugins.marc21.coded :as coded]
            [palomar.plugins.marc21.fields :as f :refer [field piece]]
            [palomar.plugins.marc21.indicators :as ind]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.transforms :as tx]
            [palomar.text :as text]))

;; --- subfields, laid one after the other -------------------------------------
;;
;; A laid subfield is `{:code :value :facts :end}`, `:end` the mark that ends
;; it, given by the part that follows.

(defn- ended
  "`value` with `mark` at its end, not doubled: a mark the source gives there
   is left; a full stop follows neither another nor `…`, `?` or `!`."
  [value mark]
  (cond
    (str/blank? mark) value
    (= "." mark) (if (re-find #"[.…?!]\s*$" value) value (str value "."))
    (str/ends-with? value (str/trim mark)) value
    :else (str value mark)))

(defn- join-to
  "The last of `laid` with `text` joined to it after `mark`."
  [laid mark text facts]
  (conj (pop laid) (-> (peek laid)
                       (update :value #(str (ended % mark) " " text))
                       (update :facts into facts))))

(defn- open-new
  "`laid` with a new subfield `code`, the one before it ended by `mark`."
  [laid code mark text facts]
  (conj (cond-> laid (seq laid) (assoc-in [(dec (count laid)) :end] mark)) {:code code :value text :facts (vec facts)}))

(defn- pieces-of [laid] (mapv (fn [{:keys [code value facts end]}] (piece code (ended value end) (distinct facts))) laid))

(defn- mark-for
  "`mark`, or none when `text` begins with it already (a volume number given
   as `; 12`) or the part has none."
  [mark text]
  (when-not (or (nil? mark) (str/starts-with? text (str/trim mark))) mark))

;; --- the facts of a statement ----------------------------------------------------

(defn- part-fact [s p] [(:fragment s) :canon/statement-part (model/structured p)])

(defn- same-text? [a b] (= (tx/strip-space (str a)) (tx/strip-space (str b))))

(defn- twin-facts
  "Function of a part of statement `s` to the facts it writes: its own, and
   the title, date and publisher its source field was read into (`read`, the
   assertions of that field). A title that names a part is the facts of its
   first title, of its part's number and of its name; any other title, of the
   part of its text."
  [s read]
  (let [ps      (:parts s)
        titles  (filter #(= :canon/title (:predicate %)) read)
        whole?  (fn [a] (some #(and (#{:proper :further} (:kind %)) (same-text? (:text %) (:value a))) ps))
        others  (fn [kinds pred] (for [a read :when (= pred (:predicate a))] [kinds a]))
        by-kind (concat (others #{:date} :canon/date) (others #{:agent} :canon/agent))
        first-p (some #(when (= :proper (:kind %)) %) ps)]
    (fn [p]
      (distinct
       (concat (coded/area-facts s) [(part-fact s p)]
               (for [a titles
                     :when (if (whole? a)
                             (and (#{:proper :further} (:kind p)) (same-text? (:text p) (:value a)))
                             (or (= p first-p)
                                 (and (#{:part-number :part-name} (:kind p)) (str/includes? (:value a) (:text p)))))]
                 (ledger/fact a))
               (for [[kinds a] by-kind :when (and (kinds (:kind p)) (same-text? (:text p) (:value a)))] (ledger/fact a)))))))

;; --- 245, 246, 880 ----------------------------------------------------------------

(def ^:private title-marks
  {:proper " ;" :further " ;" :other-author "." :other " :" :remainder " :" :parallel " =" :responsibility " /" :part-number "." :part-name "."})

(defn- title-mark
  "The mark before a part of `kind` in a title, after one of kind `prev`,
   `after-resp?` once a statement of responsibility is given: another title
   then begins a new sentence."
  [kind prev after-resp?]
  (cond
    (and (= :responsibility kind) (= :responsibility prev))            " ;"
    (and (= :part-name kind) (= :part-number prev))                    ","
    (and after-resp? (contains? #{:proper :further} kind))             "."
    :else                                                              (title-marks kind)))

(defn- title-subfields
  "`{:laid :lost}` of the parts `ps` of a title statement, `of` giving the
   facts of each, in a 245: the title proper is `$a`; the number and the name
   of a part, `$n` and `$p`; the first of anything else that is title opens
   `$b`, and the next ones go on in the subfield open; the first statement of
   responsibility opens `$c`, where the rest stays: MARC 21 codes nothing
   after it. The medium is `$h`, in brackets, after `$a $n $p`. A second
   medium, which `$h` cannot hold, is lost."
  [ps of]
  (let [mediums (filter #(= :medium (:kind %)) ps)
        [same other] ((juxt filter remove) #(= (:text (first mediums)) (:text %)) mediums)
        [laid]
        (reduce
         (fn [[laid prev] {:keys [kind text] :as p}]
           (let [codes (set (map :code laid))
                 c?    (codes "c")
                 mark  (when-not (and (= :remainder kind) (re-find #"^[.,;:=/]" text)) (mark-for (title-mark kind prev c?) text))
                 facts (of p)
                 code  (case kind :part-number "n" :part-name "p" :responsibility "c" "b")]
             [(cond
                (empty? laid)                                  (open-new laid (if (= :proper kind) "a" code) nil text facts)
                (or c? (and (= "b" code) (codes "b")))         (join-to laid mark text facts)
                :else                                          (open-new laid code mark text facts))
              kind]))
         [[] nil] (remove #(= :medium (:kind %)) ps))
        lead    (count (take-while #(#{"a" "n" "p"} (:code %)) laid))]
    {:laid (if-not (seq same)
             laid
             (let [end (when (pos? lead) (:end (laid (dec lead))))]
               (-> (cond-> laid (pos? lead) (update (dec lead) dissoc :end))
                   (as-> l (into (subvec l 0 lead) (cons {:code "h" :value (statements/bracketed (:text (first same))) :facts (vec (mapcat of same)) :end end}
                                                         (subvec l lead)))))))
     :lost other}))

(defn- loss-of
  "The loss of the facts of `s`'s part `p`, which no subfield writes: `why`."
  [record s p why]
  ;; of the part as its source has it, whatever marks it was to be shown in
  (let [p (or (::of p) p)]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/statement-part
               :value (:text p) :cause :inexpressible :message (str (pr-str (:text p)) " " why)})
     [(part-fact s p)])))

(defn- latin?
  "Whether statement `s` is in Latin script: most of its letters, its medium apart,
   for a title in Cyrillic may count in Roman numerals."
  [s]
  (let [t (str/join " " (map :text (remove #(= :medium (:kind %)) (:parts s))))]
    (> (* 2 (count (re-seq #"\p{IsLatin}" t))) (count (re-seq #"\p{L}" t)))))

(defn- shown
  "`[parts of]`: the parts of title statement `s` as a 245 gives them, those of
   the title, one after the other, in one pair of square brackets when the
   cataloguer made it, and the function of each to its facts."
  [s of]
  (let [title?  (fn [p] (not (#{:responsibility :medium} (:kind p))))
        ;; its `$h`, which has its own brackets, comes after the number and the name
        lead?   (comp boolean #{:proper :part-number :part-name} :kind)
        medium? (some #(= :medium (:kind %)) (:parts s))
        run-of  (fn [p] [(title? p) (statements/own-brackets? (:text p)) (when medium? (lead? p))])
        shown   (fn [ps]
                  (if (or (not (title? (first ps))) (statements/own-brackets? (:text (first ps))))
                    ps
                    (let [n (dec (count ps)) whole? (statements/balanced? (apply str (map :text ps)))]
                      (map-indexed (fn [i {:keys [text] :as p}]
                                     (let [t (if whole? text (str/replace text #"[\[\]]" ""))]
                                       (assoc p :text (str (when (zero? i) "[") t (when (= i n) "]")) ::of p)))
                                   ps))))]
    [(if (statements/supplied? s) (mapcat shown (partition-by run-of (:parts s))) (:parts s))
     (fn [p] (of (or (::of p) p)))]))

(defn- responsibility-note
  "A 500 that says who made the title of statement `s`, given beside the 245 or
   parallel to it, as the BnF words such a note: a 246 has no statement of
   responsibility. Its facts, by `of`, are the statement of responsibility alone. Nil
   for a statement with no title or no such part, and for a MARC 21 source, whose
   fields are written as they are."
  [s of]
  (let [made  (filter #(= :responsibility (:kind %)) (:parts s))
        text  (se/compose (:area s) (remove #(#{:label :medium} (:kind %)) (:parts s)))]
    (when (and (seq made) (some #(= :proper (:kind %)) (:parts s)) (#{:unimarc :intermarc} (:fmt s)) (not (str/blank? text)))
      (field "500" [(piece "a" (str (if (= :parallel (:event s)) "Mention parallèle de titre ou de responsabilité : " "Autre titre et mention de responsabilité : ") text)
                           (mapcat of made))]))))

(defn- varying-title
  "`{:fields :losses}` of title statement `s`, given beside the 245: a 246, a
   varying form of title, which has no statement of responsibility, and the note
   that gives it (`responsibility-note`); `of` gives the facts of a part. A statement with no title proper names no other title:
   it is not written."
  [record s of]
  (let [kinds (into #{} (map :kind) (:parts s))
        title? (if (kinds :proper) #{:proper :other :remainder :parallel :further :part-number :part-name :medium} #{})
        {:keys [laid lost]} (title-subfields (filter (comp title? :kind) (:parts s)) of)
        ;; the mark that introduced what the 246 leaves out
        laid  (if (seq laid) (update-in laid [(dec (count laid)) :value] #(str/replace % #"(?<!\s)\s*[/:;=,]\s*$" "")) laid)
        why   (if (kinds :proper)
                "is part of a title given beside the 245: the 246 it is written in has no place for it"
                "is in a title field with no title proper, beside the 245: a 246 is another title, which it does not give")
        note  (responsibility-note s of)]
    {:fields (concat (when (seq laid) [(field "246" (pieces-of laid) ["3" " "])]) (when note [note]))
     :losses (concat (for [p (:parts s) :when (not (or (title? (:kind p)) (and note (= :responsibility (:kind p)))))] (loss-of record s p why))
                     (for [p lost] (loss-of record s p "is a second medium designation: the 246 $h is not repeatable")))}))

(defn- title-fields
  "`{:fields :losses}` of the title statements `ss`. The first that has a title
   proper is the 245, the one field of its tag. A title field its source repeats for another
   script is the alternate graphic representation of the 245 (880, linked by
   `$6`); any other title the record gives (an INTERMARC 243 beside a 245) is
   a 246 (`varying-title`), unless it is the title of the 245 again."
  [record ss of main?]
  (let [own    (remove #(= "243" (:tag (:locator %))) ss)
        main   (or (some #(when (some (comp #{:proper} :kind) (:parts %)) %) own) (first own) (first ss))
        others (remove #(identical? main %) ss)
        script? (fn [s] (and (= (:tag (:locator s)) (:tag (:locator main))) (not= (latin? s) (latin? main))))
        alts   (filter script? others)
        lay    (fn [s] (apply title-subfields (shown s (of s))))
        sfs    (pieces-of (:laid (lay main)))
        first-a (fn [sfs] (some #(when (= "a" (:code %)) (:value %)) sfs))
        filing (fn [s] (when-let [n (get-in s [:locator :filing])]
                         ;; the bracket before an article does not file either
                         (cond-> n (and (pos? n) (statements/supplied? s)
                                        (not-any? #(and (= :proper (:kind %)) (str/starts-with? (:text %) "[")) (:parts s))) inc)))
        digit  (fn [s sfs] (:digit (ind/filing (or (first-a sfs) (:value (first sfs))) (filing s))))
        filed  (fn [s tag] (let [sfs (pieces-of (:laid (lay s)))] (ind/filing-loss (:id record) tag (or (first-a sfs) (:value (first sfs))) (filing s))))
        ind1   (if main? "1" "0")
        link   (fn [s to] (piece "6" to (take 1 (coded/area-facts s))))
        num    (fn [i] (text/fmt "%02d" (inc i)))
        letters (fn [pieces] (str/replace (str/join (map :value pieces)) #"[^\p{L}\p{N}]" ""))
        again?  (fn [f] (and (= "246" (:tag f)) (= (letters (:subfields f)) (letters (remove #(#{"c" "h" "6"} (:code %)) sfs)))))
        varying (for [s others :when (not (script? s)) :let [[ps of'] (shown s (of s))]]
                  (varying-title record (assoc s :parts ps) of'))
        repeated (filter again? (mapcat :fields varying))
        ;; what the 245 says for a second field of its title too
        sfs     (for [sf sfs] (update sf :facts into (mapcat :facts (filter #(= (:code sf) (:code %)) (mapcat :subfields repeated)))))]
    {:fields (concat
              [(field "245" (concat (map-indexed (fn [i _] (link main (str "880-" (num i)))) alts) sfs) [ind1 (digit main sfs)])]
              (map-indexed (fn [i s] (let [sfs (pieces-of (:laid (lay s)))]
                                       (field "880" (cons (link s (str "245-" (num i))) sfs) [ind1 (digit s sfs)]))) alts)
              (remove again? (mapcat :fields varying)))
     :losses (concat
              (keep identity (cons (filed main "a 245") (map #(filed % "an 880") alts)))
              (for [s (cons main alts) p (:lost (lay s))] (loss-of record s p "is a second medium designation: the 245 $h is not repeatable"))
              (mapcat :losses varying))}))

;; --- the other areas ----------------------------------------------------------------

(defn- simple
  "The laid subfields of the parts `ps`, by `spec`: kind -> `[code mark
   mark-again]`, the mark before the part and before one that follows another
   of its kind. A part of a code open in the field and not in `repeats` is
   joined to the subfield open."
  [spec repeats ps of]
  (first
   (reduce (fn [[laid prev] {:keys [kind text] :as p}]
             (let [[code mark again] (spec kind)
                   mark (mark-for (if (= prev kind) (or again mark) mark) text)]
               [(if (and (seq laid) (some #(= code (:code %)) laid) (not (repeats code)))
                  (join-to laid mark text (of p))
                  (open-new laid code mark text (of p)))
                kind]))
           [[] nil] ps)))

(defn- runs
  "The parts `ps` cut where a part of a code of `single` (one that may not be
   repeated) comes again and is not the one just given, or where the area's
   first code comes after others: each run is a field."
  [spec first-code single ps]
  (reduce (fn [acc p]
            (let [run   (peek acc)
                  codes (map (comp first spec :kind) run)
                  code  (first (spec (:kind p)))]
              (if (and (seq run) (not= code (last codes))
                       (or (= code first-code) (and (single code) (some #{code} codes))))
                (conj acc [p])
                (conj (pop acc) (conj run p)))))
          [[]] ps))

(def ^:private edition-spec
  {:edition ["a" "," ","] :additional ["a" "," ","] :parallel ["b" " ="] :responsibility ["b" " /" " ;"]})

(def ^:private math-spec {:scale ["a" " ;"] :projection ["b" " ;"] :coordinates ["c" ""]})

(def ^:private physical-spec {:extent ["a" " ;"] :details ["b" " :" ","] :dimensions ["c" " ;"] :accompanying ["e" " +"]})

(def ^:private series-spec
  {:title ["a" "."] :parallel ["a" " ="] :other ["a" " :"] :responsibility ["a" " /" " ;"] :part-number ["a" "."] :part-name ["a" "."]
   :number ["v" " ;"] :issn ["x" ","]})

(def ^:private entry-spec {:title ["a" "."] :part-number ["n" "."] :part-name ["p" "."] :number ["v" " ;"] :issn ["x" ","]})

(def ^:private host-spec {:title ["t" "."] :number ["g" ""] :issn ["x" ""]})

(defn- traced?
  "Whether an added entry of the series statement `s` names is among
   `entries`: one of its ISSN or of its title, one of its number whose title goes on
   from its own (`Posebna izdanja (Akademija …) ; 4`), or the one entry of the one
   statement of `all`."
  [s all entries]
  (let [key (fn [t] (not-empty (str/replace (text/norm t) #"[^\p{L}\p{N}]" "")))
        ids (fn [x] (set (keep key (cons (statements/compose x #{:title :other}) (statements/texts x :title :issn)))))]
    (boolean (or (some #(some (ids s) (ids %)) entries)
                 (let [numbers (fn [x] (set (keep key (statements/texts x :number)))) own (first (keep key (statements/texts s :title)))]
                   (and own (some (fn [e] (and (some (numbers s) (numbers e)) (some #(some-> (key %) (str/starts-with? own)) (statements/texts e :title)))) entries)))
                 (and (= 1 (count all)) (= 1 (count entries)))))))

(defn- series-subfields
  "The laid subfields of a series statement: its title and what goes with it
   in `$a`, its number `$v`, its ISSN `$x`."
  [ps of]
  (first
   (reduce (fn [[laid prev] {:keys [kind text] :as p}]
             (let [[code mark again] (series-spec kind)
                   mark (mark-for (cond (and (= :part-name kind) (= :part-number prev)) "," (= prev kind) (or again mark) :else mark) text)]
               [(if (and (= "a" code) (= "a" (:code (peek laid))))
                  (join-to laid mark text (of p))
                  (open-new laid code mark text (of p)))
                kind]))
           [[] nil] ps)))

(def ^:private event-ind2
  "What a publication area states -> the 264's second indicator."
  {:production "0" :publication "1" :distribution "2" :manufacture "3" :copyright "4"})

(def ^:private sequence-ind1
  "The first indicator of a UNIMARC 210 or 214 -> a 260's or 264's: an
   intervening publisher, the current or latest one."
  {"0" "2" "1" "3"})

(defn- publication-subfields
  "The laid subfields of a publication statement: place `$a`, name `$b`, date
   `$c`, each repeated as the source repeats it, an address in parentheses
   after what it is of; of the manufacture in a statement of no event, `$e $f
   $g`, together in parentheses."
  [event ps of]
  (let [made?  #(contains? #{:manufacture-place :manufacture-address :manufacturer :manufacture-date} (:kind %))
        codes  (if event
                 {:place "a" :agent "b" :date "c" :manufacture-place "a" :manufacturer "b" :manufacture-date "c"}
                 {:place "a" :agent "b" :date "c" :manufacture-place "e" :manufacturer "f" :manufacture-date "g"})
        marks  {"a" " ;" "b" " :" "c" "," "e" "" "f" " :" "g" ","}
        paren? (fn [p] (and (nil? event) (made? p)))]
    (first
     (reduce (fn [[laid prev] [p nxt]]
               (let [{:keys [kind text]} p
                     code  (codes kind)
                     open  (when (and (paren? p) (not (and prev (paren? prev)))) "(")
                     close (when (and (paren? p) (not (and nxt (paren? nxt)))) ")")]
                 [(cond
                    (contains? #{:address :manufacture-address} kind)
                    ;; one after a name is that of the next name, whose place is not repeated
                    (if (and (seq laid) (not (#{:agent :manufacturer} (:kind prev))))
                      (cond-> (join-to laid nil (statements/in-parentheses text) (of p)) close (update-in [(dec (count laid)) :value] str close))
                      (open-new laid (if (or event (= :address kind)) "a" "e") (if open "" " ;") (str open (statements/in-parentheses text) close) (of p)))
                    :else
                    (open-new laid code (mark-for (if open "" (marks code)) text) (str open text close) (of p)))
                  p]))
             [[] nil] (map vector ps (concat (rest ps) [nil]))))))

(defn- publication-fields
  "The fields of publication statement `s`: a 260, which says no event; or a 264 of
   the event the source's field states, and another of a distribution for the
   names and places whose own words say so (`events/part-events`)."
  [s of]
  (let [ev   (:event s)
        ps   (:parts s)
        runs (if (and ev (not= :distribution ev))
               (partition-by second (map (fn [p e] [p (if (= :distribution e) e ev)]) ps (events/part-events ps ev)))
               [(map #(vector % ev) ps)])
        ;; the date that closes the field stays with the event it is of
        [main others] ((juxt filter remove) #(= ev (second (first %))) runs)]
    (for [[ev ps] (remove (comp empty? second) (cons [ev (mapcat #(map first %) main)] (map (fn [r] [(second (first r)) (map first r)]) others)))]
      (field (if ev "264" "260") (pieces-of (publication-subfields ev ps (of s)))
             [(if (contains? #{"210" "214"} (:tag (:locator s))) (sequence-ind1 (str (:ind1 (:locator s))) " ") " ")
              (if ev (event-ind2 ev) " ")]))))

(defn- numbering-field
  "The 362 of a numbering statement: a first and a last issue joined by a
   hyphen, formatted (0), or a designation as its source gives it, whose
   indicator says so (a UNIMARC 207's second: 0 formatted, 1 not; an
   INTERMARC 255 `$r`, a note: 1, its `$e` 0)."
  [fmt s of]
  (let [ps (:parts s)
        i1 (case fmt
             :unimarc (let [i (str (:ind2 (:locator s)))] (when (#{"0" "1"} i) i))
             (if (and (some #(= :numbering (:kind %)) ps) (not (some #(= "e" (first %)) (:subfields (:locator s))))) "1" "0"))]
    (field "362"
           [(piece "a" (reduce (fn [acc {:keys [kind text]}] (cond (nil? acc) text (= :last kind) (str acc "-" text) :else (str acc " ; " text))) nil ps)
                   (distinct (mapcat of ps)))]
           [i1 " "])))

(defn- one-field
  "The one field `tag` of the parts of `kind` in the material statements
   `ss`, a tag MARC 21 does not repeat, or nil."
  [tag kind ss of]
  (when-let [ps (seq (for [s ss p (:parts s) :when (= kind (:kind p))] [s p]))]
    [(field tag [(piece "a" (str/join " ; " (map (comp :text second) ps)) (distinct (mapcat (fn [[s p]] ((of s) p)) ps)))])]))

(defn- wrapped
  "`ps` with each coordinates part in parentheses, as ISBD gives it; its
   facts are the part's."
  [ps of]
  [(for [p ps] (if (= :coordinates (:kind p)) (assoc p :text (statements/in-parentheses (:text p)) ::of p) p))
   (fn [p] (of (or (::of p) p)))])

(def ^:private variant-fields
  "The title of the resource a `:variant` is -> its field and indicators, by the
   Library of Congress's table of the UNIMARC 5XX; one that no second indicator
   of a 246 names is introduced by its `$i` (`statement-export/note-words`)."
  {:parallel ["246" "3" "1"] :cover ["246" "1" "4"] :other ["246" "3" " "] :former ["247" "1" "0"] :key ["222" " " "0"]
   :abbreviated ["210" "0" " "] :collective ["243" "1" "0"]})

(defn- variant-field
  "The field of variant title `s`. Its title is `$a`, what follows it `$b`, the
   number and the name of a part `$n` and `$p`, its dates `$f`, the ISSN of a
   former title `$x`; of a key title, its qualifier is `$b`, in parentheses; of a
   collective title, what follows is its language, `$l` (the `$m` of an INTERMARC
   140 and of a UNIMARC 501), or its form, `$k` (the `$e` of a 501). Words that
   come before the title are in its `$a`. `again?` says that the one field MARC
   21 has for that title, a 243, is another statement's: it is a 246 then, whose
   `$i` says what it is."
  [s of again?]
  (let [ev     (:event s)
        [tag i1 i2] (if again? ["246" "1" " "] (variant-fields ev ["246" "1" " "]))
        under  (fn [code p] (some #(and (= code (first %)) (same-text? (second %) (:text p))) (:subfields (:locator s))))
        source (some #(when (= :label (:kind %)) %) (:parts s))
        words  (when (and (= "246" tag) (nil? source)) (se/note-words ev))
        key?   (#{"222" "210"} tag)
        ps     (remove #(#{:label :responsibility} (:kind %)) (:parts s))
        laid   (first
                (reduce (fn [[laid prev] {:keys [kind text] :as p}]
                          (let [codes (set (map :code laid))
                                code  (case kind :proper "a" :qualifier (if key? "b" "a") :part-number (if (= "243" tag) "a" "n") :part-name (if (= "243" tag) "a" "p")
                                            :date (case tag ("222" "210") "b" "f")
                                            :issn "x"
                                            ;; what follows its dates is its miscellaneous information
                                            (cond (= "243" tag) (if (under "e" p) "k" "l") (codes "f") "g" :else "b"))
                                mark  (mark-for (case kind :proper "." :other (if (= :collective ev) "." " :") :part-number "." :part-name (if (= :part-number prev) "," ".") :date "," nil) text)
                                text  (if (and (= :qualifier kind) (not key?)) (statements/in-parentheses text) text)]
                            [(cond
                               (empty? laid)                                 (open-new laid "a" nil text (of p))
                               ;; a title after the words that say what it is
                               (and (= :proper kind) (= #{"a"} codes))       (join-to laid mark text (of p))
                               (= :qualifier kind)                           (if (and key? (not (codes "b"))) (open-new laid "b" nil text (of p)) (join-to laid (when key? ".") text (of p)))
                               (and (codes code) (not (#{"n" "p"} code)))    (join-to laid mark text (of p))
                               :else                                         (open-new laid code mark text (of p)))
                             kind]))
                        [[] nil] ps))
        ;; MARC 21 has the qualifier of a key title in parentheses
        laid   (if key? (mapv #(cond-> % (= "b" (:code %)) (update :value statements/in-parentheses)) laid) laid)]
    (field tag (concat (cond source [(piece "i" (str (:text source) " :") (of source))]
                             words  [(piece "i" (str words " :") (take 1 (coded/area-facts s)))])
                       (pieces-of laid))
           [(if (and source (= "246" tag)) "1" i1) i2])))

(def ^:private related-fields
  "What a related resource is -> its field and its second indicator, by the
   Library of Congress's table of the UNIMARC 4XX; any other relation is an
   787, which its `$i` introduces (`statement-export/note-words`)."
  {:supplement ["770" " "] :parent ["772" " "] :issued-with ["777" " "]
   :continues ["780" "0"] :continues-in-part ["780" "1"] :supersedes ["780" "2"] :supersedes-in-part ["780" "3"] :merger-of ["780" "4"]
   :absorbed ["780" "5"] :absorbed-in-part ["780" "6"] :separated-from ["780" "7"]
   :continued-by ["785" "0"] :continued-in-part-by ["785" "1"] :superseded-by ["785" "2"] :superseded-in-part-by ["785" "3"]
   :absorbed-by ["785" "4"] :absorbed-in-part-by ["785" "5"] :split-into ["785" "6"] :merged-to-form ["785" "7"] :changed-back-to ["785" "8"]
   :other-edition ["775" " "] :other-medium ["776" " "] :translated-as ["767" " "] :translation-of ["765" " "]
   :part ["774" " "] :contained-title ["774" " "] :other ["787" " "]})

(def ^:private related-codes
  {:title "t" :other "t" :imprint "n" :date "d" :number "g" :reference "o" :issn "x" :isbn "z" :holder "n"})

(defn- unnoted
  "The first indicator of a linking entry, `1` when its source says that no note
   is made of it, else `0`, one is: a UNIMARC field's second indicator, by the
   Library of Congress's table of the 4XX; of an INTERMARC field, which has none,
   what the BnF writes there when it converts it to UNIMARC."
  [{:keys [locator fmt]}]
  (let [{:keys [tag ind2]} locator]
    (if (case fmt
          :unimarc   (= "0" (str ind2))
          :intermarc (contains? #{"422" "450" "455" "460" "470" "490" "748" "790"} tag)
          false)
      "1" "0")))

(defn- related-field-of
  "The fields of related resource `s`: its linking entry, and, for the address
   of a reproduction, an 856 of a version of the resource. A show's place and
   date are a note (`$n`) of its entry, its day being no date of publication."
  [s of]
  (let [ev       (:event s)
        show?    (#{:show :same-show} ev)
        [tag i2] (related-fields ev ["787" "8"])
        unnamed? (nil? (related-fields ev))
        {urls true ps false} (group-by #(= :url (:kind %)) (:parts s))
        ;; the rest of one title is in its subfield, whatever stands between
        ps       (if (= 1 (count (filter #(= :title (:kind %)) ps))) (sort-by #(not= "t" (related-codes (:kind %))) ps) ps)
        laid     (reduce (fn [laid {:keys [kind text] :as p}]
                           (let [code (if (and show? (= :date kind)) "n" (related-codes kind))]
                             (if (and (seq laid) (= code (:code (peek laid))) (or (= "t" code) show?))
                               (join-to laid (mark-for (case kind :other " :" :date "," ".") text) text (of p))
                               (open-new laid code nil text (of p)))))
                         [] ps)
        words    (when unnamed? (se/note-words ev))]
    (concat
     (when (seq ps)
       [(field tag (concat (when words [(piece "i" (str words " :") (take 1 (coded/area-facts s)))]) (pieces-of laid)) [(unnoted s) (if (and unnamed? (nil? words)) " " i2)])])
     (for [p urls] (field "856" [(piece "u" (:text p) (of p))] [(if (re-find #"(?i)^https?:" (:text p)) "4" " ") "1"])))))

(defn- class-field
  "The field of class mark `s`: an 082, assigned by another agency than the
   Library of Congress, a full edition's, with its edition; an 080; an 084; or,
   of the BnF's own scheme, a 500 that names it: an 084 takes the code of its
   scheme in `$2`, is not for a number whose scheme has none, and the list of MARC
   has none for this one (ADR 0255)."
  [s of]
  (if (= :bnf (:event s))
    (field "500" [(let [ps (filter #(= :number (:kind %)) (:parts s))]
                    (piece "a" (str (statements/event-label :classification :bnf) " : " (str/join " ; " (map :text ps))) (mapcat of ps)))])
    (let [[tag inds ed] (case (:event s) :dewey ["082" ["0" "4"] "2"] :udc ["080" [" " " "] "2"] ["084" [" " " "] nil])]
      (field tag (for [{:keys [kind text] :as p} (:parts s) :let [code (case kind :number "a" :edition ed nil)] :when code]
                   (piece code text (of p)))
             inds))))

(defn- unplaced-losses
  "The losses of the variant titles, the related resources and the class marks of
   `record`: the parts MARC 21 has no subfield for, and a scheme no code names."
  [record fmt]
  (for [s (statements/occurrences record) p (:parts s)
        :let [why (case [(:area s) (:kind p)]
                    [:variant :responsibility]  (when-not (responsibility-note (assoc s :fmt fmt) (constantly nil)) "is part of a title given beside the 245: the field it is written in has no place for it")
                    [:classification :caption]  "is the caption of a class: a class number field has no place for it"
                    [:classification :scheme]   "is the name of a scheme: the $2 of an 084 takes its code in the list of MARC, which has none for it"
                    [:classification :edition]  (when-not (#{:dewey :udc} (:event s)) "is the edition of a scheme an 084 has no subfield for")
                    nil)]
        :when why]
    (loss-of record s p why)))

(defn- bnf-fields
  "`{:fields :losses}` of `record`'s statements, from a UNIMARC or INTERMARC
   source `fmt`."
  [record fmt of main?]
  (let [area   (fn [a] (statements/of-area record a))
        titles (seq (map #(assoc % :fmt fmt) (area :title)))
        {title-fs :fields losses :losses} (when titles (title-fields record titles of main?))
        fields (fn [tag spec repeats cut ss]
                 (for [s ss run (cut (:parts s)) :when (seq run)
                       :let [[ps of'] (wrapped run (of s))]]
                   (field tag (pieces-of (simple spec repeats ps of')))))
        math   (for [s (area :material) :let [ps (filter #(math-spec (:kind %)) (:parts s))] :when (seq ps)] (assoc s :parts ps))]
    {:losses (concat losses (unplaced-losses record fmt)
                     (for [s (area :performance) p (:parts s)]
                       (loss-of record s p "is of a performance, where and when it was given: no field is written for it"))
                     (for [s (area :series-entry) :let [l (ind/filing-loss (:id record) "an 830" (or (first (statements/texts s :title)) ""))] :when l] l))
     :fields
     (concat
      title-fs
      (fields "250" edition-spec #{} vector (area :edition))
      (one-field "254" :music-format (area :material) of)
      (fields "255" math-spec #{} (partial runs math-spec "a" #{"a" "b" "c"}) math)
      (one-field "256" :resource-type (area :material) of)
      (mapcat #(publication-fields % of) (area :publication))
      (fields "300" physical-spec #{"a" "c"} (partial runs physical-spec "a" #{"b" "e"}) (area :physical))
      (for [s (area :numbering)] (numbering-field fmt s (of s)))
      ;; the first indicator of a 490 says whether its series has an entry
      (let [all (area :series) entries (area :series-entry)]
        (for [s all] (field "490" (pieces-of (series-subfields (:parts s) (of s))) [(if (traced? s all entries) "1" "0") " "])))
      (let [ss (area :variant) one (some #(when (= :collective (:event %)) %) ss)]
        (concat (for [s ss] (variant-field s (of s) (and (= :collective (:event s)) (not (identical? s one)))))
                (keep #(responsibility-note (assoc % :fmt fmt) (of %)) ss)))
      (mapcat #(related-field-of (assoc % :fmt fmt) (of %)) (area :related))
      (for [s (area :classification) :when (some #(= :number (:kind %)) (:parts s))] (class-field s (of s)))
      (for [s (area :host)] (field "773" (pieces-of (simple host-spec #{"x" "g"} (:parts s) (of s))) [(unnoted (assoc s :fmt fmt)) " "]))
      (for [s (area :series-entry)] (field "830" (pieces-of (simple entry-spec #{"x" "n" "p"} (:parts s) (of s))) [" " (:digit (ind/filing (first (statements/texts s :title))))])))}))

;; --- a MARC 21 source --------------------------------------------------------------

(def ^:private single-tags
  "The descriptive tags MARC 21 does not repeat."
  #{"245" "254" "256"})

(defn- own-field
  "The field of statement `s` of a MARC 21 source, as the source has it: each
   subfield the floor reads, with the parts read from it, in order, and its
   native fact. A subfield that is no fact of the record (a corrupt value,
   withheld at import) is not written. A 041 of codes of another list keeps
   its `$2`."
  [s read of]
  (let [{:keys [tag ind1 ind2 subfields]} (:locator s)
        native (fn [c v] (for [a read :when (and (= (keyword "marc21" (str "f" tag "_" c)) (:predicate a)) (= v (:value a)))] (ledger/fact a)))
        code?  (if (= "041" tag)
                 (into (if (= "7" (str ind2)) #{"2"} #{}) #{"a" "b" "d" "e" "f" "g" "h" "j" "k"})
                 (set (keys (get-in statements/fields [:marc21 tag :parts]))))
        [pieces]
        (reduce (fn [[out ps] [c v]]
                  (let [t (tx/strip-space (str v))]
                    (if-not (and (code? c) t)
                      [out ps]
                      (let [n    (cond (and (= "041" tag) (= "2" c)) 0
                                       (= "041" tag) (if (re-matches #"([a-z]{3})+" t) (/ (count t) 3) 0)
                                       (same-text? t (:text (first ps))) 1
                                       :else 0)
                            facts (concat (mapcat of (take n ps)) (native c v))]
                        [(cond-> out (seq facts) (conj (piece c t facts))) (drop n ps)]))))
                [[] (:parts s)] subfields)]
    (field tag pieces [(str (or ind1 " ")) (str (or ind2 " "))])))

(defn- own-fields
  "`{:fields :losses}` of `record`'s statements, from a MARC 21 source: each its
   own field (`own-field`), but a field MARC 21 does not repeat, once; a second
   title is a 246 (`varying-title`)."
  [record by-place of]
  (let [ss     (remove #(= "008" (:tag (:locator %))) (statements/occurrences record))
        again? (fn [s] (and (single-tags (:tag (:locator s))) (pos? (:occurrence (:locator s)))
                            (some #(and (= (:tag (:locator s)) (:tag (:locator %))) (< (:occurrence (:locator %)) (:occurrence (:locator s)))) ss)))
        ;; a second 245 is another title
        second-titles (for [s ss :when (and (again? s) (= :title (:area s)))] (varying-title record s (of s)))]
    {:fields (concat (for [s ss :when (not (again? s))] (own-field s (by-place (f/place (:locator s))) (of s)))
                     (mapcat :fields second-titles))
     :losses (concat (mapcat :losses second-titles)
                     (for [s ss :when (and (again? s) (not= :title (:area s))) p (:parts s)]
                       (loss-of record s p (str "is in a second " (:tag (:locator s)) ", a field MARC 21 does not repeat: not written"))))}))

;; --- all of them -------------------------------------------------------------------

(defn- read-role
  "The event a reader takes a date in `field` to be of, as `:canon/role` says
   it (nil, a publication): of a 264, by its second indicator; of a 260, the
   creation of a resource typed as unpublished, else a publication."
  [record {:keys [tag] [_ ind2] :inds}]
  (if (= "264" tag)
    (case (str ind2) "0" :production "1" nil "2" :distribution "3" :manufacture "4" ::copyright :unspecified)
    (when (some-> (coded/record-type record) second marc21/unpublished-types) :creation)))

(defn- date-role-losses
  "A loss for each date written in a field that says it of another event
   than the floor does, or of one the floor does not state."
  [record fields]
  (let [role (into {} (for [a (:assertions record) :when (and (= :canon/role (:predicate a)) (not (model/out-of-force? a)))] [(:subject a) (:value a)]))]
    (distinct
     (for [f fields :when (contains? #{"260" "264"} (:tag f))
           [subject predicate value :as fact] (distinct (mapcat :facts (:subfields f)))
           :when (and (= :canon/date predicate) (not= (role subject) (read-role record f)))]
       (ledger/about
        (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/date
                  :value value :aspect :qualifier :cause :inexpressible
                  :message (str (pr-str value) " dates " (case (role subject) nil "a publication" :unspecified "no stated event" (str "a " (name (role subject))))
                                ": the " (:tag f) " it is written in does not say so")})
        [fact])))))

(defn fields
  "`{:fields :losses}`: the fields of `record`'s descriptive areas, and the
   losses of what they do not say. `main?` says that a 1XX is written, which a
   245's first indicator repeats."
  [record main?]
  (let [by-place (f/facts-by-place record)
        fmt      (f/source-format record)
        of       (fn [s] (twin-facts s (by-place (f/place (:locator s)))))
        {fs :fields ls :losses} (if (= :marc21 fmt) (own-fields record by-place of) (bnf-fields record fmt of main?))
        fs       (vec (remove (comp empty? :subfields) fs))]
    {:fields fs :losses (concat ls (date-role-losses record fs))}))

(defn native-facts
  "`[native-fact [part-fact …]]` for each native subfield fact of `record`
   that statement parts were read from: it is written, or lost, with them."
  [record]
  (let [by-place (f/facts-by-place record)
        ss       (group-by (comp f/place :locator) (statements/occurrences record))]
    (for [[place as] by-place
          a as
          :let [ps (when (contains? statements/native-targets (:predicate a))
                     (for [s (ss place) p (:parts s)
                           :when (same-text? (:text p) (:value a))]
                       (part-fact s p)))]
          :when (seq ps)]
      [(ledger/fact a) ps])))
