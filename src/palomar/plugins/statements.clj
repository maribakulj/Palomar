(ns palomar.plugins.statements
  "What a MARC record says of its resource area by area, on the floor (ADR
   0190): the title and responsibility, edition, material, numbering,
   publication, physical description and series areas of ISBD, the coded
   languages, the coded country and the coded dates.

   A **statement** is one field of one area: a fragment the record references
   by `:canon/statement`, with its `:canon/statement-area` (`areas`), for a
   publication area what it states (`:canon/statement-event`, `events`), and
   one structured `:canon/statement-part` `{:order :kind :text}` per subfield
   read, in the source's order (`part-kinds`). The order and the repetition
   are the source's: `$a Paris $c A $a Lyon $c B` says which publisher is at
   which place, which two flat lists would not.

   A statement is what the source transcribes or codes. It names no entity
   (a publisher here is a string, brackets and all) and it is not joined into
   one string: a target composes its own with `compose`, or writes each part
   in its own element. `fields` is the one table of what each format's fields
   mean; a subfield it does not name is on no statement, and stays a declared
   loss.

   `:canon/title`, `:canon/date` and the publisher among the agents stay what
   they were: the values Palomar compares, keys and types. A target that
   writes a statement writes them by it."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.model :as model]
            [palomar.plugins.transforms :as tx]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.text :as text]))

(def areas
  "The values of `:canon/statement-area`. A `:series` is what the resource
   says of its series, a `:series-entry` the heading the catalogue gives that
   series, a `:host` the publication the resource is a part of; a
   `:performance`, where and when the performance a record describes was given."
  #{:title :edition :material :numbering :publication :performance :physical :series :series-entry :host :language :country :coded-date})

(def events
  "The values of `:canon/statement-event`: what a publication area states. A
   statement whose field does not tell has none."
  #{:publication :production :distribution :manufacture :copyright})

(def part-kinds
  "Area -> the kinds its parts take.
   A language's part is its code (ISO 639-2/B), its kind what is in that
   language. A country's is its code, its kind the code list. A coded date's
   are the type of date as the format codes it and the years."
  {:title       #{:proper :medium :other :parallel :further :other-author :remainder :responsibility :part-number :part-name}
   :edition     #{:edition :additional :parallel :responsibility}
   :material    #{:scale :projection :coordinates :resource-type :music-format}
   :numbering   #{:numbering :first :last}
   :publication #{:place :address :agent :date :manufacture-place :manufacture-address :manufacturer :manufacture-date}
   :performance #{:place :country :theatre :director :date}
   :physical    #{:extent :details :dimensions :accompanying}
   :series      #{:title :parallel :other :responsibility :part-number :part-name :number :issn}
   :series-entry #{:title :part-number :part-name :number :issn}
   :host        #{:title :number :issn}
   :language    #{:text :intermediate :original :summary :contents :title-page :title-proper :libretto :accompanying :subtitles :sung}
   :country     #{:iso-3166 :marc}
   :coded-date  #{:type :first :second}})

(def ^:private title-200
  {"a" :proper "b" :medium "c" :other-author "d" :parallel "e" :other "f" :responsibility "g" :responsibility
   "h" :part-number "i" :part-name})

(def ^:private title-245
  "INTERMARC's: `$b` a further title of a resource without a collective one,
   `$j` the performers, which the BnF converts to UNIMARC 200 `$f` or `$g`."
  {"a" :proper "b" :further "c" :other-author "d" :medium "e" :other "f" :responsibility "g" :responsibility
   "j" :responsibility "h" :part-number "i" :part-name
   ;; the end of a title cut before its author's name, as it stands
   "r" :remainder})

(def ^:private title-243
  "The title a cataloguer gives a resource that has none: a 245's subfields,
   but that `$c` says what the thing is (`accessoire de mode`), another
   author's title having no place in it."
  (assoc (dissoc title-245 "r") "c" :other))

(def ^:private physical-acde {"a" :extent "c" :details "d" :dimensions "e" :accompanying})

(def ^:private link-tvx {"t" :title "v" :number "x" :issn})

(def fields
  "Format -> field tag -> what the field states: its `:area`, its `:parts`
   (subfield code -> kind) and, for a publication area, its `:event`, one or
   a map from the second indicator; with a `:where`, only a field whose
   locator has one of the values it lists. MARC 21 and UNIMARC as their manuals
   define them; INTERMARC as the BnF itself converts it to UNIMARC, field by
   field (`docs/eval/intermarc-unimarc-2026-12.md`)."
  {:marc21
   {"245" {:area :title :parts {"a" :proper "b" :remainder "c" :responsibility "h" :medium "n" :part-number "p" :part-name}}
    "250" {:area :edition :parts {"a" :edition "b" :additional}}
    "254" {:area :material :parts {"a" :music-format}}
    "255" {:area :material :parts {"a" :scale "b" :projection "c" :coordinates}}
    "256" {:area :material :parts {"a" :resource-type}}
    "260" {:area :publication :parts {"a" :place "b" :agent "c" :date "e" :manufacture-place "f" :manufacturer "g" :manufacture-date}}
    "264" {:area :publication :parts {"a" :place "b" :agent "c" :date}
           :event {"0" :production "1" :publication "2" :distribution "3" :manufacture "4" :copyright}}
    "300" {:area :physical :parts {"a" :extent "b" :details "c" :dimensions "e" :accompanying}}
    "362" {:area :numbering :parts {"a" :numbering}}
    "490" {:area :series :parts {"a" :title "v" :number "x" :issn}}
    "773" {:area :host :parts {"t" :title "g" :number "x" :issn}}
    "830" {:area :series-entry :parts {"a" :title "n" :part-number "p" :part-name "v" :number "x" :issn}}}
   :unimarc
   {"200" {:area :title :parts title-200}
    "205" {:area :edition :parts {"a" :edition "b" :additional "d" :parallel "f" :responsibility "g" :responsibility}}
    "540" {:area :title :parts {"a" :proper} :where {:untitled #{"540"}}}
    "206" {:area :material :parts {"b" :scale "c" :projection "d" :coordinates}}
    "207" {:area :numbering :parts {"a" :numbering}}
    "208" {:area :material :parts {"a" :music-format}}
    "210" {:area :publication :parts {"a" :place "b" :address "c" :agent "d" :date "e" :manufacture-place
                                      "f" :manufacture-address "g" :manufacturer "h" :manufacture-date}}
    "214" {:area :publication :parts {"a" :place "b" :address "c" :agent "d" :date}
           :event {"0" :publication "1" :production "2" :distribution "3" :manufacture "4" :copyright}}
    "215" {:area :physical :parts physical-acde}
    "225" {:area :series :parts {"a" :title "d" :parallel "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    "230" {:area :material :parts {"a" :resource-type}}
    "410" {:area :series-entry :parts link-tvx}
    ;; the set a record of a part links up to; a 462 or a 463 links a set to
    ;; its parts as well, and nothing in it says which
    "461" {:area :host :parts link-tvx}}
   :intermarc
   {;; the key title of a serial, of a record that has no other (ADR 0242)
    "222" {:area :title :parts {"a" :proper} :where {:untitled #{"222"}}}
    "243" {:area :title :parts title-243}
    "245" {:area :title :parts title-245}
    "250" {:area :edition :parts {"a" :edition "m" :edition "b" :additional}}
    "255" {:area :numbering :parts {"a" :first "b" :last "r" :numbering}}
    "256" {:area :material :parts {"a" :scale "b" :projection "c" :coordinates}}
    "257" {:area :material :parts {"a" :resource-type}}
    "258" {:area :material :parts {"f" :music-format}}
    ;; a second indicator 2 or 4 is a distribution (UNIMARC 214 #2)
    "260" {:area :publication :parts {"a" :place "b" :address "c" :agent "d" :date}
           :event {"1" :publication "2" :distribution "4" :distribution}}
    "261" {:area :publication :parts {"a" :place "c" :agent "d" :date} :event :production}
    "263" {:area :publication :parts {"a" :place "c" :agent "d" :date}}
    ;; of a performance: the town, its country, the theatre, who directs the
    ;; theatre, the day (ADR 0240)
    "265" {:area :performance :parts {"a" :place "p" :country "c" :theatre "e" :theatre "n" :director "d" :date}}
    "270" {:area :publication :parts {"a" :manufacture-place "c" :manufacturer} :event :manufacture}
    "280" {:area :physical :parts physical-acde}
    ;; the statement of a set (290) and of a series (295), both a UNIMARC 225
    "290" {:area :series :parts {"a" :title "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    "295" {:area :series :parts {"a" :title "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    "410" {:area :series-entry :parts link-tvx}
    ;; the links up to a set or a host, which the BnF converts to a UNIMARC
    ;; 461; a 455 is one when its first indicator is 1 (2: down to a part)
    "450" {:area :host :parts link-tvx}
    "455" {:area :host :parts link-tvx :where {:ind1 #{"1"}}}
    "460" {:area :host :parts link-tvx}
    "470" {:area :host :parts link-tvx}}})

(def ^:private language-fields
  "Format -> the language field's tag and what is in each language."
  {:marc21    ["041" {"a" :text "b" :summary "d" :sung "e" :libretto "f" :contents "g" :accompanying "h" :original "j" :subtitles "k" :intermediate}]
   :unimarc   ["101" {"a" :text "b" :intermediate "c" :original "d" :summary "e" :contents "f" :title-page "g" :title-proper "h" :libretto
                      "i" :accompanying "j" :subtitles}]
   :intermarc ["041" {"a" :text "c" :original "f" :accompanying}]})

(defn- text
  "`s` trimmed, or nil when it says nothing: blank, or ISBD's marks alone."
  [s]
  (when-let [t (some-> s str tx/strip-space)] (when-not (re-matches #"[\s/:;=,+]+" t) t)))

(defn- event-of [event ind2] (if (map? event) (get event (str ind2)) event))

(defn- field-statement
  "The statement of the data field at `locator`, read by `spec` (an entry of
   `fields`), or nil when it has none of its parts."
  [{:keys [area parts event where]} {:keys [subfields ind2] :as locator}]
  (when-let [ps (seq (for [[c v] subfields :let [k (parts c) t (text v)]
                           :when (and k t (every? (fn [[i vs]] (contains? vs (str (i locator)))) where))] [k t]))]
    {:area area :event (event-of event ind2) :parts ps}))

(def ^:private language-code #"[a-z]{3}")

(def ^:private iso-639-2
  "The codes of ISO 639-2/B for one language or one group (`vocab/iso639-2b.edn`)."
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/iso639-2b.edn")))))

(defn one-language?
  "Whether ISO 639-2/B has `code` for one language, or one group of them."
  [code]
  (contains? @iso-639-2 code))

(defn iso-639-2?
  "Whether `code` is one of ISO 639-2/B: a language's, one of the four of no one
   language, one of the range left for local use, or one withdrawn since."
  [code]
  (boolean (or (one-language? code) (#{"mis" "mul" "und" "zxx" "scc" "scr" "mol"} code) (re-matches #"q[a-t][a-z]" code))))

(defn- language-statement
  "The languages of the field at `locator`. MARC 21 once ran several codes
   together in one subfield (`engfre`). A value that is no code is not read."
  [codes {:keys [subfields]}]
  (when-let [ps (seq (for [[c v] subfields
                           :let [k (codes c) t (text v)]
                           :when (and k t (re-matches #"([a-z]{3})+" t))
                           code (re-seq language-code t)]
                       [k code]))]
    {:area :language :parts ps}))

(defn- at [s from to] (when (<= to (count s)) (subs s from to)))

(def ^:private coded-positions
  "Format -> field -> where its coded data stand: the type of date, the two
   dates, the country (its code list and positions) and the language. In
   INTERMARC the type is the 008's position 6, as MARC 21's; its language
   and country are at 31 and 29."
  {:marc21    {"008" {:type [6 7] :first [7 11] :second [11 15] :country [:marc 15 18] :language [35 38]}}
   :unimarc   {"100" {:type [8 9] :first [9 13] :second [13 17]}}
   :intermarc {"008" {:type [6 7] :first [8 12] :second [13 17] :country [:iso-3166 29 31] :language [31 34]}}})

(def ^:private no-language
  "Codes of a coded field that say nothing of the resource's language:
   undetermined, none coded. `mul`, several languages, and `zxx`, no
   linguistic content, say something, and are kept."
  #{"mmm" "und" "|||" "   "})

(defn- coded-statements
  "The statements of the coded field `s`, read by `spec` (`coded-positions`);
   `own-language?` says a language field states the languages."
  [{:keys [type first second country language]} s own-language?]
  (let [part  (fn [k [a b]] (when-let [v (some-> (at s a b) text)] (when-not (re-matches #"[|#^]+" v) [k v])))
        dates (keep identity [(when type (part :type type)) (when first (part :first first)) (when second (part :second second))])
        [list from to] country
        ctry  (when country (some-> (at s from to) text text/lower))
        lang  (when (and language (not own-language?)) (apply at s language))]
    (cond-> []
      (some #(#{:first :second} (clojure.core/first %)) dates) (conj {:area :coded-date :parts dates})
      (and ctry (re-matches (if (= :marc list) #"[a-z]{2,3}" #"[a-z]{2}") ctry)
           ;; codes for no country: unknown, several, none (INTERMARC), MARC 21's xx and vp
           (not (contains? #{"xx" "vp" "oo" "yy" "aa" "zz"} ctry)))
      (conj {:area :country :parts [[list (if (= :marc list) ctry (text/upper ctry))]]})
      (and lang (re-matches language-code lang) (not (no-language lang)))
      (conj {:area :language :parts [[:text lang]]}))))

(defn read-statements
  "`[[fragment-id statement] …]`: the statements the native fragments of
   `record`, of format `fmt`, hold, in order."
  [fmt record]
  (let [specs (fields fmt)
        [ltag lcodes] (language-fields fmt)
        coded (coded-positions fmt)
        frags (:fragments record)
        langs (into {} (for [{:keys [id locator]} frags :when (= ltag (:tag locator))
                             :let [s (language-statement lcodes locator)] :when s] [id s]))
        own?  (boolean (some (fn [s] (some #(= :text (first %)) (:parts s))) (vals langs)))]
    (for [{:keys [id locator]} frags
          :let [{:keys [tag value subfields]} locator]
          :when tag
          s (concat (when-let [spec (specs tag)] (keep identity [(field-statement spec locator)]))
                    (keep identity [(langs id)])
                    (when-let [spec (coded tag)]
                      (coded-statements spec (or value (some (fn [[c v]] (when (= "a" c) v)) subfields) "") own?))
                    ;; UNIMARC's country field
                    (when (and (= :unimarc fmt) (= "102" tag))
                      (when-let [ps (seq (for [[c v] subfields :let [t (text v)]
                                               :when (and (= "a" c) t (re-matches #"[A-Z]{2}" t) (not (#{"XX" "ZZ"} t)))]
                                           [:iso-3166 t]))]
                        [{:area :country :parts ps}])))]
      [id s])))

(defn- runner [fmt record]
  (let [rid (:id record)
        locs (into {} (map (juxt :id :locator)) (:fragments record))]
    (vec
     (mapcat
      (fn [n [fid {:keys [area event parts]}]]
        (let [sid   (model/mint-fragment-id rid [:canon/statement n])
              {:keys [tag occurrence value]} (locs fid)
              ev    [{:fragment fid
                      :selector {:type :xpath
                                 :value (str "*[local-name()='" (if value "controlfield" "datafield") "'][@tag='" tag "']["
                                             (inc occurrence) "]")}}]
              claim (fn [s p v] {:kind  :assertion
                                 :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                          :provenance (model/provenance {:pass :normalize :rule :rule.statements/attested
                                                                                         :evidence ev})})})]
          (concat
           [{:kind :fragment :value (model/fragment {:id sid :source [:normalize :canon/statement n]})}
            (claim rid :canon/statement (model/reference sid))
            (claim sid :canon/statement-area area)]
           (when event [(claim sid :canon/statement-event event)])
           (map-indexed (fn [i [k t]] (claim sid :canon/statement-part (model/structured {:order (inc i) :kind k :text t})))
                        parts))))
      (range) (read-statements fmt record)))))

(def ^:private rules-by-format
  (into {} (for [fmt (keys fields)]
             [fmt (rules/compiled-rule {:id :rule.statements/attested :phase :normalize :runner (partial runner fmt)})])))

(defn add-statements
  "`record`, normalised, with the statements of its format `fmt` on the floor
   (see the ns doc)."
  [fmt record]
  (:record (runtime/run-phase record [(rules-by-format fmt)] :normalize)))

;; --- reading the floor -------------------------------------------------------

(defn occurrences
  "The statements on `record`'s floor, in order: `{:fragment :area :event
   :parts :locator}`, its parts `{:order :kind :text}` by order, its locator
   the source field's it was read from."
  [record]
  (let [live  (remove model/out-of-force? (:assertions record))
        by-s  (group-by :subject live)
        locs  (into {} (map (juxt :id :locator)) (:fragments record))
        one   (fn [fid p] (some #(when (= p (:predicate %)) (:value %)) (by-s fid)))]
    (for [a live
          :when (and (= (:id record) (:subject a)) (= :canon/statement (:predicate a)) (model/reference-value? (:value a)))
          :let [fid (get-in a [:value :value/target])]]
      {:fragment fid
       :area     (one fid :canon/statement-area)
       :event    (one fid :canon/statement-event)
       :locator  (some locs (keep :fragment (model/evidence-of a)))
       :parts    (->> (by-s fid)
                      (filter #(= :canon/statement-part (:predicate %)))
                      (map #(:value/fields (:value %)))
                      (sort-by :order)
                      vec)})))

(defn of-area
  "`record`'s statements of `area`."
  [record area]
  (filter #(= area (:area %)) (occurrences record)))

(defn texts
  "The texts of statement `s`'s parts of the `kinds`."
  [s & kinds]
  (for [p (:parts s) :when (some #{(:kind p)} kinds)] (:text p)))

(def ^:private date-types
  "Coded field -> what its types of date say of the two years: `:one`, the first
   is the publication's (a single date, a detailed one, a reprint's, one with a
   copyright year); `:range`, they bound it (a resource in several parts,
   inclusive dates, a date in doubt, a serial that has ceased); `:open`, the first
   begins it and no end is known (a current serial). MARC 21's and INTERMARC's 008
   share their letters, the UNIMARC 100 has its own. A type not here (a
   distribution, an unknown status, no date) dates no publication."
  {"008" {"s" :one "e" :one "r" :one "t" :one "m" :range "q" :range "i" :range "k" :range "d" :range "c" :open}
   "100" {"d" :one "e" :one "h" :one "i" :one "j" :one "b" :range "f" :range "g" :range "a" :open}})

(defn coded-period
  "When the coded date statement `s` says that its resource was published, or
   made: `{:text \"1884-1886\"}`, one year, two that bound it, or a first one
   and no end, and otherwise `{:why reason}`. Two years of a single date bound
   it too, as a collection of papers codes its own; a year that is not known
   whole (`18??`) dates nothing here."
  [{:keys [parts locator]}]
  (let [of    (fn [k] (some #(when (= k (:kind %)) (:text %)) parts))
        year? (fn [v] (boolean (re-matches #"\d{4}" (str v))))
        a     (of :first)
        b     (let [v (of :second)] (when-not (= "9999" v) v))
        kind  (get-in date-types [(:tag locator) (of :type)])
        later? (and (year? a) (year? b) (neg? (compare a b)))]
    (cond
      (nil? kind)                          {:why "its type of date says that the years date no publication"}
      (not (year? a))                      {:why "its first year is not known whole"}
      (= :open kind)                       {:text (str a "-")}
      later?                               {:text (str a "-" b)}
      (or (= :one kind) (= a b))           {:text a}
      (nil? b)                             {:text (str a "-")}
      :else                                {:why "its second year is not known whole"})))

(defn period-years
  "The kinds of the parts of coded date statement `s` its period
   (`coded-period`) is made of."
  [s]
  (let [{:keys [text]} (coded-period s)
        years (when text (set (re-seq #"\d{4}" text)))]
    (into #{} (comp (filter #(and (#{:first :second} (:kind %)) (contains? years (:text %)))) (map :kind)) (:parts s))))

(def ^:private punctuation
  "ISBD's prescribed punctuation before a part, by area and kind. A second
   statement of responsibility takes ` ; `, a second place too (`compose`)."
  {:title       {:proper " ; " :further " ; " :other-author ". " :other " : " :remainder " : " :parallel " = "
                 :responsibility " / " :part-number ". " :part-name ". "}
   :edition     {:edition " ; " :additional ", " :parallel " = " :responsibility " / "}
   :material    {:scale " ; " :projection " ; " :coordinates " ; " :resource-type " ; " :music-format " ; "}
   :numbering   {:numbering " ; " :first " ; " :last "-"}
   :publication {:place " ; " :address ", " :agent " : " :date ", "
                 :manufacture-place " ; " :manufacture-address ", " :manufacturer " : " :manufacture-date ", "}
   :performance {:place " ; " :theatre ", " :date ", "}
   :physical    {:extent " ; " :details " : " :dimensions " ; " :accompanying " + "}
   :series      {:title ". " :parallel " = " :other " : " :responsibility " / " :part-number ". " :part-name ". "
                 :number " ; " :issn ", "}
   :series-entry {:title ". " :part-number ". " :part-name ". " :number " ; " :issn ", "}
   :host        {:title ". " :number " ; " :issn ", "}})

(defn compose
  "Statement `s`, or its parts of the `kinds`, as one ISBD string, each part
   after its prescribed punctuation: one the source gives at the start of the
   part or at the end of the one before, as MARC 21 does, is not doubled, and
   the ` + ` a MARC 21 300 ends with goes when nothing follows it. Nil when
   it has none of them."
  ([s] (compose s nil))
  ([{:keys [area parts]} kinds]
   (let [ps (if kinds (filter #(contains? kinds (:kind %)) parts) parts)]
     (when (seq ps)
       (str/replace
        (first
         (reduce (fn [[acc seen] {:keys [kind text]}]
                   (let [mark (cond (and (= :responsibility kind) (seen :responsibility)) " ; "
                                    (and (= :part-name kind) (= :part-number (:last seen))) ", "
                                    :else (get-in punctuation [area kind] " "))
                         own? (or (str/starts-with? text (str/triml mark))
                                  ;; the end of a title brings its own mark
                                  (and (= :remainder kind) (boolean (re-find #"^[.,;:=/]" text))))
                         base (str/replace acc (if (= :accompanying kind) #"\s*[/:;=,]\s*$|\s+\+\s*$" #"\s*[/:;=,]\s*$") "")]
                     [(cond (str/blank? acc) text
                            own?             (str base " " text)
                           ;; no full stop after one
                            (and (str/starts-with? mark ".") (re-find #"[.…]$" base)) (str base " " text)
                            :else            (str base mark text))
                      (assoc seen kind true :last kind)]))
                 ["" {}] ps))
        (if (= :physical area) #"\s+\+\s*$" #"\z") "")))))

(defn supplied?
  "Whether title statement `s` is one the cataloguer made, which the resource
   does not bear: an INTERMARC 243."
  [{:keys [area locator]}]
  (and (= :title area) (= "243" (:tag locator))))

(defn bracketed
  "`t` in the square brackets ISBD puts what the cataloguer supplies in, once."
  [t]
  (if (re-matches #"(?s)\[[^\[\]]*\]" (str t)) t (str "[" t "]")))

(def ^:private native-ns {:marc21 "marc21" :unimarc "unimarc" :intermarc "intermarc"})

(def native-targets
  "Native subfield -> `#{:canon/statement-part}` for each one a statement
   reads. The coded fields (`008`, `100 $a`) are read in part only, and are
   not here: what is not read of them is lost."
  (into {}
        (for [[fmt tags] (merge-with merge
                                     (into {} (map (fn [[f m]] [f (update-vals m :parts)])) fields)
                                     (into {} (map (fn [[f [t codes]]] [f {t codes}])) language-fields)
                                     {:unimarc {"102" {"a" :iso-3166}}})
              [tag parts] tags
              code (keys parts)]
          [(keyword (native-ns fmt) (str "f" tag "_" code)) #{:canon/statement-part}])))

(def coords
  "The coords only a statement has."
  #{:canon/statement-area :canon/statement-event :canon/statement-part})

(defn kind-of
  "The kind of the part native subfield `code` of field `tag` of format `fmt`
   is, or nil when no statement reads it."
  [fmt tag code]
  (or (get-in fields [fmt tag :parts code])
      (let [[t codes] (language-fields fmt)] (when (= t tag) (codes code)))
      (when (and (= :unimarc fmt) (= ["102" "a"] [tag code])) :iso-3166)))
