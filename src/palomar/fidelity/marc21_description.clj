(ns palomar.fidelity.marc21-description
  "What MARC 21 Bibliographic says of the descriptive and coded fields a
   ledger names (ADR 0197): 008, 020 to 044, 245 to 264, 300, 362, 490 and
   880. The tables here are written from the format's definitions and from
   ISBD's prescribed punctuation; they call neither the exporter nor
   Palomar's reader, so that a fault those two share is found.

   Three questions are asked of a document's fields:

   - does the subfield a part of a statement was written in mean what the part
     is (`part-ok?`): its area, its kind, its event, the mark that says a
     second title from another title information;
   - are the parts of one statement in one field, in their source's order
     (`in-order?`);
   - does the field say something no fact claims (`invented`): words between
     the parts, a coded position, an indicator."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def ^:private title-words #{:proper :further :other :parallel :other-author :remainder})

(def ^:private title-fields
  {:area :title
   :begins {"a" #{:proper} "n" #{:part-number} "p" #{:part-name} "b" title-words "c" #{:responsibility} "h" #{:medium}}
   :holds  {"n" title-words "p" title-words "b" title-words "c" (into title-words #{:responsibility :part-number :part-name})}})

(def ^:private meanings
  "Descriptive tag -> its `:area`, the kinds of part that may begin each of
   its subfields, and the ones that may follow another in it (`:holds`).
   MARC 21 codes nothing after a first `$c` of a 245, nor another title apart
   once `$b` is open."
  {"245" title-fields
   "880" title-fields
   "246" (assoc title-fields :begins {"a" #{:proper} "n" #{:part-number} "p" #{:part-name} "b" title-words "h" #{:medium}} :holds {"n" title-words "p" title-words "b" title-words})
   "250" {:area :edition :begins {"a" #{:edition :additional} "b" #{:additional :parallel :responsibility}}
          :holds {"a" #{:edition :additional} "b" #{:edition :additional :parallel :responsibility}}}
   "254" {:area :material :begins {"a" #{:music-format}} :holds {"a" #{:music-format}}}
   "255" {:area :material :begins {"a" #{:scale} "b" #{:projection} "c" #{:coordinates}} :holds {"a" #{:scale} "b" #{:projection} "c" #{:coordinates}}}
   "256" {:area :material :begins {"a" #{:resource-type}} :holds {"a" #{:resource-type}}}
   "260" {:area :publication
          :begins {"a" #{:place :address} "b" #{:agent} "c" #{:date} "e" #{:manufacture-place :manufacture-address} "f" #{:manufacturer} "g" #{:manufacture-date}}
          :holds {"a" #{:address} "b" #{:address} "c" #{:address} "e" #{:manufacture-address} "f" #{:manufacture-address} "g" #{:manufacture-address}}}
   "264" {:area :publication
          :begins {"a" #{:place :address :manufacture-place :manufacture-address} "b" #{:agent :manufacturer} "c" #{:date :manufacture-date}}
          :holds {"a" #{:address :manufacture-address} "b" #{:address :manufacture-address} "c" #{:address :manufacture-address}}}
   "300" {:area :physical :begins {"a" #{:extent} "b" #{:details} "c" #{:dimensions} "e" #{:accompanying}} :holds {"b" #{:details} "e" #{:accompanying}}}
   "362" {:area :numbering :begins {"a" #{:numbering :first :last}} :holds {"a" #{:numbering :first :last}}}
   "490" {:area :series :begins {"a" #{:title :parallel :other :responsibility :part-number :part-name} "v" #{:number} "x" #{:issn}}
          :holds {"a" #{:title :parallel :other :responsibility :part-number :part-name}}}
   "773" {:area :host :begins {"t" #{:title} "g" #{:number} "x" #{:issn}} :holds {"t" #{:title} "g" #{:number}}}
   "830" {:area :series-entry :begins {"a" #{:title} "n" #{:part-number} "p" #{:part-name} "v" #{:number} "x" #{:issn}}
          :holds {"a" #{:title} "v" #{:number}}}
   "041" {:area :language
          :begins {"a" #{:text} "b" #{:summary} "d" #{:sung} "e" #{:libretto} "f" #{:contents} "g" #{:accompanying} "h" #{:original}
                   "j" #{:subtitles} "k" #{:intermediate}}
          ;; several codes run together, as MARC 21 once had them
          :holds {"a" #{:text} "b" #{:summary} "d" #{:sung} "e" #{:libretto} "f" #{:contents} "g" #{:accompanying} "h" #{:original}
                  "j" #{:subtitles} "k" #{:intermediate}}}
   "044" {:area :country :begins {"a" #{:marc :iso-3166}}}})

(def ^:private marks
  "ISBD's prescribed punctuation before a part that begins no field."
  {:title       {:further ";." :proper ";." :other ":" :parallel "=" :other-author "." :responsibility "/;" :part-number "." :part-name ".,"}
   :edition     {:edition "," :additional "," :parallel "=" :responsibility "/;"}
   :material    {:scale ";" :projection ";" :resource-type ";" :music-format ";"}
   :publication {:place ";" :agent ":" :date "," :manufacturer ":" :manufacture-date ","}
   :physical    {:extent ";" :details ":," :dimensions ";" :accompanying "+"}
   :numbering   {:last "-" :first ";" :numbering ";"}
   :series      {:title "." :parallel "=" :other ":" :responsibility "/;" :part-number "." :part-name ".," :number ";" :issn ","}
   :series-entry {:title "." :part-number "." :part-name ".," :number ";" :issn ","}})

(def ^:private term-codes
  "The Subject Heading and Term Source Codes of the schemes the BnF names
   otherwise."
  {"rameau" "ram" "AFNOR NF Z 44-081" "cdcng"})

(defn term-source?
  "Whether `code`, what a 6XX `$2` holds, names `scheme`, as a source names it."
  [scheme code]
  (= code (get term-codes scheme scheme)))

(def ^:private events {"0" :production "1" :publication "2" :distribution "3" :manufacture "4" :copyright})

(def ^:private codes (delay (edn/read-string (slurp (io/resource "palomar/vocab/loc/marc-codes.edn")))))

;; --- the 008 --------------------------------------------------------------------

(def ^:private date-types
  "The MARC 21 008/06 codes that say what a type of date of each source format
   says. MARC 21's own are its own."
  {:unimarc   {"a" "c" "b" "d" "c" "u" "d" "s" "e" "r" "f" "q" "g" "m" "h" "t" "i" "p" "j" "e" "u" "n"}
   ;; its `c`, still published: a serial's; of any other, dates that go on
   :intermarc {"s" "s" "q" "q" "m" "m" "d" "d" "c" "cm" "p" "q" "n" "u"}})

(defn- same-year?
  "Whether the four characters `v` say the coded date `text`: its digits, `u`
   for a digit it does not know."
  [v text]
  (let [t (str/replace (str text) #"[^\d]" "u")]
    (or (= v (str text))
        (= v (str t (apply str (repeat (- 4 (count t)) "u"))))
        (and (re-matches #"\d+" t) (= v (str (apply str (repeat (- 4 (count t)) "0")) t)))
        (and (= 2 (count t)) (= v (str t "  "))))))

(defn- coded-ok?
  "Whether `s`, a 008, says the coded `part` of a source of format `fmt`."
  [fmt s {:keys [kind text]}]
  (let [at (fn [a b] (when (<= b (count s)) (subs s a b)))]
    (case kind
      :type     (if (= :marc21 fmt) (= text (at 6 7)) (str/includes? (get-in date-types [fmt text] "") (str (at 6 7))))
      :first    (same-year? (at 7 11) text)
      :second   (same-year? (at 11 15) text)
      :iso-3166 (= (some-> (at 15 18) str/trim) (get-in @codes [:countries text]))
      :marc     (= (some-> (at 15 18) str/trim) text)
      :text     (= text (at 35 38))
      false)))

(defn- invented-codes
  "What `s`, the 008 of an export of a source of format `fmt`, codes that no
   part of `parts`, the ones claimed there, nor the source's own coded field
   states: the date `entered` on file, its code for the `language`."
  [fmt s parts {:keys [entered language]}]
  (let [kinds (set (map :kind parts))
        at    (fn [a b] (subs s a b))
        blank? (fn [v] (re-matches #"\|+" v))]
    (cond
      (not= 40 (count s)) [["008" s]]
      (= :marc21 fmt)     nil
      :else
      (concat
       (when-not (or (= "      " (at 0 6)) (= entered (at 0 6)))              [["008/00-05" (at 0 6)]])
       (when-not (or (blank? (at 6 7)) (kinds :type))                         [["008/06" (at 6 7)]])
       (when-not (or (blank? (at 7 11)) (kinds :first) (= "uuuu" (at 7 11)))  [["008/07-10" (at 7 11)]])
       ;; a type of date may give its second: none (s), 9999 (c), unknown (u)
       (when-not (or (blank? (at 11 15)) (kinds :second) (contains? #{"s    " "c9999" "uuuuu"} (str (at 6 7) (at 11 15))))
         [["008/11-14" (at 11 15)]])
       (when-not (or (blank? (at 15 18)) (kinds :iso-3166) (kinds :marc))     [["008/15-17" (at 15 18)]])
       (when-not (blank? (at 18 35))                                          [["008/18-34" (at 18 35)]])
       (when-not (or (blank? (at 35 38)) (kinds :text) (= language (at 35 38)))                       [["008/35-37" (at 35 38)]])
       (when-not (blank? (at 38 40))                                          [["008/38-39" (at 38 40)]])))))

;; --- numbers ---------------------------------------------------------------------

(def ^:private number-fields
  "Source format and field of a number -> the MARC 21 field of that kind of
   number, with the first indicator that types an 024."
  {[:unimarc "010"] ["020"] [:unimarc "011"] ["022"] [:unimarc "013"] ["024" "2"] [:unimarc "071"] ["028"] [:unimarc "073"] ["024" "3"]
   [:unimarc "001"] ["035"] [:unimarc "003"] ["035"]
   [:intermarc "020"] ["020"] [:intermarc "022"] ["022"] [:intermarc "023"] ["028"] [:intermarc "024"] ["024" "2"] [:intermarc "027"] ["028"]
   [:intermarc "028"] ["028"] [:intermarc "038"] ["024" "3"]
   [:intermarc "001"] ["035"] [:intermarc "003"] ["035"]})

(defn number-ok?
  "Whether an identifier `v` read from the source field `loc` of format `fmt`
   is, in the subfield `code` of `field` of the output, in the field of its
   kind: in `$a` when it has the form of its kind (an ISBN of ten or thirteen
   digits), and in the subfield of a malformed one when it has not."
  [fmt loc v code {:keys [tag ind1]}]
  (let [[want i1] (if (= :marc21 fmt) [(:tag loc)] (number-fields [fmt (:tag loc)]))
        digits    (str/replace (str v) #"[\s\p{Pd}]" "")
        formed?   (case (str want i1)
                    "020"  (re-matches #"(\d{9}|\d{12})[\dXx]" digits)
                    "022"  (re-matches #"\d{7}[\dXx]" digits)
                    ;; twelve digits are a UPC, or an EAN that lacks one: their sum says
                    "0243" (or (re-matches #"\d{8}|\d{13}" digits)
                               (and (re-matches #"\d{12}" digits)
                                    (let [[odd even] (apply map + (partition 2 (map #(- (int %) 48) digits)))]
                                      (zero? (rem (+ (* 3 odd) even) 10)))))
                    true)]
    (cond
      (nil? want)      (= [tag ind1] ["024" "8"])
      (= :marc21 fmt)  (= tag want)
      :else            (and (= tag want) (or (nil? i1) (= i1 ind1))
                            (= code (if formed? "a" (if (= "022" tag) "y" "z")))))))

;; --- a part in its subfield ----------------------------------------------------------

(defn- find-from
  "Where `text` begins as whole words in `s` from `i`, or nil."
  [s text i]
  (loop [i i]
    (let [n (str/index-of s text i)]
      (when n
        (let [b (when (pos? n) (.charAt ^String s (dec n))) e (+ n (count text)) a (when (< e (count s)) (.charAt ^String s e))
              word? (fn [c] (and c (Character/isLetterOrDigit (char c))))]
          (if (or (and (word? b) (word? (first text))) (and (word? a) (word? (last text))))
            (recur (inc n))
            n))))))

(defn- find-code
  "Where the language code `text` stands in `s`, an 041 subfield of one code
   or of several run together, from `i`, or nil."
  [s text i]
  (some #(when (= text (subs s % (+ % 3))) %) (range i (- (count s) 2) 3)))

(defn- part-ok?
  "Whether the subfield `code` of value `v` of a field `loc` (its `:tag` and
   indicators), where `text`, a part of `kind`, begins at `pos`, says that
   kind of `area` and `event`; `mark` is the text before it, in that subfield or
   at the end of the one before, nil when it begins the field. `marked?` says
   that its marks are the exporter's."
  [{:keys [tag ind2]} code v pos mark {:keys [area event kind text]} marked?]
  (let [{want :area :keys [begins holds]} (meanings tag)
        lead    (subs v 0 pos)
        begins? (boolean (re-matches #"[\s\[(]*" lead))]
    (boolean
     (and (= area want)
          (contains? (get (if begins? begins holds) code) kind)
          (case tag "264" (= event (events (str ind2))) "260" (nil? event) true)
          (or (not marked?) (nil? mark)
              (let [ms (get-in marks [area kind])
                    m  (last (str/replace mark #"[\s\[(]+$" ""))]
                (or (nil? ms)
                    (str/includes? ms (str m))
                    (str/includes? ms (subs text 0 1))
                    ;; no full stop after a mark that ends a sentence
                    (and (str/includes? ms ".") (contains? #{\. \… \? \!} m)))))))))

(def ^:private split-areas
  "The areas one source field may be written in several MARC 21 fields of: a
   300 or a 255 for each run of its subfields, a 254 or a 256 beside it."
  #{:physical :material})

(def ^:private free-areas
  "The areas of no order between their kinds: those whose parts are codes,
   and a link to a host, whose number and ISSN are each in a subfield that
   says what it is."
  #{:language :country :coded-date :host})

(defn statement-verdicts
  "`{part-fact true|false}` for each part of `statements` the ledger gives a
   place: whether the document says it there, in the order of its statement.
   `statements` are `{:area :event :parts [{:kind :text :fact}] :fmt}`,
   `places` a function of a fact to its places, `fields` the document's, by
   `[tag occurrence]`."
  [statements places fields]
  (into {}
        (for [{:keys [area event parts fmt]} statements
              [f ok?]
              (loop [ps parts from nil out []]
                (if-let [{:keys [kind text fact] :as p} (first ps)]
                  (let [here (places fact)
                        coded (filter #(= "008" (:tag %)) here)
                        {:keys [tag occurrence index code]} (first (remove #(= "008" (:tag %)) here))
                        l   (when tag (fields [tag occurrence]))
                        v   (when index (second (get (vec (:subfields l)) index)))
                        i0  (if (= [tag occurrence index] (first from)) (second from) 0)
                        text* (if (= :country area) (if (= :iso-3166 kind) (get-in @codes [:countries text]) text) text)
                        pos (when (and v text*) ((if (= "041" tag) find-code find-from) v text* i0))
                        mark (when pos (cond (= "041" tag) nil
                                             (re-find #"[^\s\[(]" (subs v 0 pos)) (subs v 0 pos)
                                             (= :medium kind) nil
                                             (pos? index) (let [[c0 v0] (get (vec (:subfields l)) (dec index))] (when-not (= "6" c0) v0))))
                        ordered? (or (nil? from) (= :medium kind) (free-areas area)
                                     (let [[t0 o0 n0] (first from)]
                                       (if (and (= t0 tag) (= o0 occurrence))
                                         (<= n0 index)
                                         (and (split-areas area) (or (not= t0 tag) (< o0 occurrence))))))
                        ok  (and (every? #(coded-ok? fmt (:value (fields ["008" (:occurrence %)])) p) coded)
                                 (or (nil? tag)
                                     (and pos ordered? (part-ok? l code v pos mark (assoc p :area area :event event :text text*) (not= :marc21 fmt)))))]
                    (recur (rest ps)
                           (if (and pos (not= :medium kind)) [[tag occurrence index] (+ pos (count text*))] from)
                           (if (seq here) (conj out [fact (boolean ok)]) out)))
                  out))]
          [f ok?])))

;; --- what no fact states ---------------------------------------------------------------

(defn- residue
  "`v` without the `texts`, taken out in order, the longest first where one
   holds another."
  [v texts]
  (reduce (fn [s t] (if-let [n (find-from s t 0)] (str (subs s 0 n) " " (subs s (+ n (count t)))) s))
          v (sort-by (comp - count) texts)))

(defn- indicator-faults
  "`[name value]` of each indicator of `fields` that says what the source, of
   format `fmt`, does not: `src` gives the source fields a field was written
   from, `main?` that a 1XX is written."
  [fmt fields src main?]
  (when-not (= :marc21 fmt)
    (for [[[tag n] {:keys [ind1 ind2]}] (sort-by key fields)
          :let [from (src [tag n]) l (first from) i1 (str ind1) i2 (str ind2)
                filing (:filing l)]
          [nm v ok]
          (case tag
            "245" [["f245_ind1" i1 (= i1 (if main? "1" "0"))]
                   ["f245_ind2" i2 (if filing (contains? #{(str filing) " "} i2) (contains? #{" " "0"} i2))]]
            "041" [["f041_ind1" i1 (= i1 (get (if (= :unimarc fmt) {"0" "0" "1" "1" "2" "1"} {"0" "0" "1" "1"}) (str (:ind1 l)) " "))]
                   ["f041_ind2" i2 (= " " i2)]]
            ;; traced (1) only beside a series added entry
            "490" [["f490_ind1" i1 (contains? (if (some (comp #{"830"} first key) fields) #{"0" "1"} #{"0"}) i1)]]
            "362" [["f362_ind1" i1 (= i1 (if (= :unimarc fmt)
                                           (if (contains? #{"0" "1"} (str (:ind2 l))) (str (:ind2 l)) " ")
                                           (if (some #(= "r" (first %)) (:subfields l)) "1" "0")))]]
            ("260" "264") [[(str "f" tag "_ind1") i1
                            (= i1 (get (if (#{"210" "214"} (:tag l)) {"0" "2" "1" "3"} {}) (str (:ind1 l)) " "))]]
            "028" (when (= :unimarc fmt)
                    [["f028_ind1" i1 (some #(= i1 (get {"0" "0" "1" "1" "2" "2" "3" "3" "4" "4"} (str (:ind1 %)) "5")) from)]])
            nil)
          :when (not ok)]
      [nm v])))

(defn invented
  "`[{:predicate :value}]`: what the `fields` of the document say in the
   fields of this namespace that no part claims. `claims` is `{[tag occurrence
   index] [part …]}`, the parts the ledger places in each subfield (index nil
   for the 008), `coded` what the source's own coded field states
   (`invented-codes`), `src` and `main?` as `indicator-faults` takes them."
  [fmt fields claims {:keys [coded src main?]}]
  (vec
   (concat
    (for [[[tag n] {:keys [subfields]}] (sort-by key fields)
          :when (and (contains? meanings tag) subfields)
          [i [c v]] (map-indexed vector subfields)
          :let [ps (claims [tag n i])]
          :when (seq ps)
          :let [left (if (= "041" tag)
                       (str/join (remove (set (map :text ps)) (map str/join (partition-all 3 (str v)))))
                       (residue (str v) (map #(if (= :iso-3166 (:kind %)) (get-in @codes [:countries (:text %)] "") (:text %)) ps)))]
          :when (re-find #"[\p{L}\p{N}]" left)]
      {:predicate (keyword "marc21" (str "f" tag "_" c)) :value (str/trim left)})
    (for [[[tag n] {:keys [value]}] fields :when (= "008" tag)
          [nm v] (invented-codes fmt (str value) (claims [tag n nil]) coded)]
      {:predicate (keyword "marc21" (str "f" nm)) :value v})
    (for [[nm v] (indicator-faults fmt fields src main?)]
      {:predicate (keyword "marc21" nm) :value v}))))
