(ns palomar.plugins.marc21.description
  "The descriptive areas of a MARC 21 record (245, 250, 254 to 256, 260, 264,
   300, 362, 490) from the statements of its source (`:canon/statement`, ADR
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
            [palomar.plugins.marc21 :as marc21]
            [palomar.plugins.marc21.coded :as coded]
            [palomar.plugins.marc21.fields :as f :refer [field piece]]
            [palomar.plugins.marc21.indicators :as ind]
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
   as `; 12`)."
  [mark text]
  (when-not (str/starts-with? text (str/trim mark)) mark))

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

(defn- bracketed [t] (if (re-matches #"\[.*\]" t) t (str "[" t "]")))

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
                 mark  (mark-for (title-mark kind prev c?) text)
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
                   (as-> l (into (subvec l 0 lead) (cons {:code "h" :value (bracketed (:text (first same))) :facts (vec (mapcat of same)) :end end}
                                                         (subvec l lead)))))))
     :lost other}))

(defn- loss-of
  "The loss of the facts of `s`'s part `p`, which no subfield writes: `why`."
  [record s p why]
  (ledger/about
   (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/statement-part
             :value (:text p) :cause :inexpressible :message (str (pr-str (:text p)) " " why)})
   [(part-fact s p)]))

(defn- latin? [s] (boolean (re-find #"\p{IsLatin}" (str/join " " (map :text (remove #(= :medium (:kind %)) (:parts s)))))))

(defn- varying-title
  "`{:fields :losses}` of title statement `s`, given beside the 245: a 246, a
   varying form of title, which has no statement of responsibility; `of` gives
   the facts of a part. A statement with no title proper names no other title:
   it is not written."
  [record s of]
  (let [kinds (into #{} (map :kind) (:parts s))
        title? (if (kinds :proper) #{:proper :other :remainder :parallel :further :part-number :part-name :medium} #{})
        {:keys [laid lost]} (title-subfields (filter (comp title? :kind) (:parts s)) of)
        why   (if (kinds :proper)
                "is part of a title given beside the 245: the 246 it is written in has no place for it"
                "is in a title field with no title proper, beside the 245: a 246 is another title, which it does not give")]
    {:fields (when (seq laid) [(field "246" (pieces-of laid) ["3" " "])])
     :losses (concat (for [p (:parts s) :when (not (title? (:kind p)))] (loss-of record s p why))
                     (for [p lost] (loss-of record s p "is a second medium designation: the 246 $h is not repeatable")))}))

(defn- title-fields
  "`{:fields :losses}` of the title statements `ss`. The first that has a title
   proper is the 245, the one field of its tag. A title field its source repeats for another
   script is the alternate graphic representation of the 245 (880, linked by
   `$6`); any other title the record gives (an INTERMARC 243 beside a 245) is
   a 246 (`varying-title`)."
  [record ss of main?]
  (let [own    (remove #(= "243" (:tag (:locator %))) ss)
        main   (or (some #(when (some (comp #{:proper} :kind) (:parts %)) %) own) (first own) (first ss))
        others (remove #(identical? main %) ss)
        script? (fn [s] (and (= (:tag (:locator s)) (:tag (:locator main))) (not= (latin? s) (latin? main))))
        alts   (filter script? others)
        lay    (fn [s] (title-subfields (:parts s) (of s)))
        sfs    (pieces-of (:laid (lay main)))
        first-a (fn [sfs] (some #(when (= "a" (:code %)) (:value %)) sfs))
        filing (fn [s] (get-in s [:locator :filing]))
        digit  (fn [s sfs] (:digit (ind/filing (or (first-a sfs) (:value (first sfs))) (filing s))))
        filed  (fn [s tag] (let [sfs (pieces-of (:laid (lay s)))] (ind/filing-loss (:id record) tag (or (first-a sfs) (:value (first sfs))) (filing s))))
        ind1   (if main? "1" "0")
        link   (fn [s to] (piece "6" to (take 1 (coded/area-facts s))))
        num    (fn [i] (text/fmt "%02d" (inc i)))
        varying (for [s others :when (not (script? s))] (varying-title record s (of s)))]
    {:fields (concat
              [(field "245" (concat (map-indexed (fn [i _] (link main (str "880-" (num i)))) alts) sfs) [ind1 (digit main sfs)])]
              (map-indexed (fn [i s] (let [sfs (pieces-of (:laid (lay s)))]
                                       (field "880" (cons (link s (str "245-" (num i))) sfs) [ind1 (digit s sfs)]))) alts)
              (mapcat :fields varying))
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
   `entries`: one of its ISSN or of its title, or the one entry of the one
   statement of `all`."
  [s all entries]
  (let [key (fn [t] (not-empty (str/replace (text/norm t) #"[^\p{L}\p{N}]" "")))
        ids (fn [x] (set (keep key (cons (statements/compose x #{:title :other}) (statements/texts x :title :issn)))))]
    (boolean (or (some #(some (ids s) (ids %)) entries)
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

(defn- in-parentheses [t] (if (re-matches #"\(.*\)" t) t (str "(" t ")")))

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
                    (if (seq laid)
                      (cond-> (join-to laid nil (in-parentheses text) (of p)) close (update-in [(dec (count laid)) :value] str close))
                      (open-new laid (if (or event (= :address kind)) "a" "e") nil (str open (in-parentheses text) close) (of p)))
                    :else
                    (open-new laid code (mark-for (if open "" (marks code)) text) (str open text close) (of p)))
                  p]))
             [[] nil] (map vector ps (concat (rest ps) [nil]))))))

(defn- publication-field [s of]
  (let [ev (:event s)]
    (field (if ev "264" "260") (pieces-of (publication-subfields ev (:parts s) (of s)))
           [(if (contains? #{"210" "214"} (:tag (:locator s))) (sequence-ind1 (str (:ind1 (:locator s))) " ") " ")
            (if ev (event-ind2 ev) " ")])))

(defn- numbering-field
  "The 362 of a numbering statement: a first and a last issue joined by a
   hyphen, formatted (0), or a designation as its source gives it, whose
   indicator says so (a UNIMARC 207's second: 0 formatted, 1 not; an
   INTERMARC 255 `$r`, a note: 1)."
  [fmt s of]
  (let [ps (:parts s)
        i1 (case fmt
             :unimarc (let [i (str (:ind2 (:locator s)))] (when (#{"0" "1"} i) i))
             (if (some #(= :numbering (:kind %)) ps) "1" "0"))]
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
  [(for [p ps] (if (= :coordinates (:kind p)) (assoc p :text (in-parentheses (:text p)) ::of p) p))
   (fn [p] (of (or (::of p) p)))])

(defn- bnf-fields
  "`{:fields :losses}` of `record`'s statements, from a UNIMARC or INTERMARC
   source `fmt`."
  [record fmt of main?]
  (let [area   (fn [a] (statements/of-area record a))
        titles (seq (area :title))
        {title-fs :fields losses :losses} (when titles (title-fields record titles of main?))
        fields (fn [tag spec repeats cut ss]
                 (for [s ss run (cut (:parts s)) :when (seq run)
                       :let [[ps of'] (wrapped run (of s))]]
                   (field tag (pieces-of (simple spec repeats ps of')))))
        math   (for [s (area :material) :let [ps (filter #(math-spec (:kind %)) (:parts s))] :when (seq ps)] (assoc s :parts ps))]
    {:losses (concat losses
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
      (for [s (area :publication)] (publication-field s of))
      (fields "300" physical-spec #{"a" "c"} (partial runs physical-spec "a" #{"b" "e"}) (area :physical))
      (for [s (area :numbering)] (numbering-field fmt s (of s)))
      ;; the first indicator of a 490 says whether its series has an entry
      (let [all (area :series) entries (area :series-entry)]
        (for [s all] (field "490" (pieces-of (series-subfields (:parts s) (of s))) [(if (traced? s all entries) "1" "0") " "])))
      (for [s (area :host)] (field "773" (pieces-of (simple host-spec #{"x" "g"} (:parts s) (of s))) ["0" " "]))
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
