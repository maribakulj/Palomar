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
  #{:title :variant :edition :material :numbering :publication :performance :physical :series :series-entry :host :related :classification
    :language :country :coded-date})

(def variant-titles
  "The events of a `:variant` title, what title of the resource it is, each with
   its name in English."
  {:parallel "Parallel title" :cover "Cover title" :expanded "Expanded title" :modernized "Modernized title" :former "Former title"
   :cataloguer "Title added by the cataloguer" :cartographic-series "Heading of a cartographic series" :key "Key title"
   :abbreviated "Abbreviated key title" :other "Variant title" :form "Form title" :collective "Collective uniform title"})

(def relations
  "The events of a `:related` resource, what it is to the one described, each
   with its name in English, which says it of the related resource."
  {:supplement "Supplement" :parent "Parent of the supplement" :issued-with "Issued with"
   :continues "Continues" :continues-in-part "Continues in part" :supersedes "Supersedes" :supersedes-in-part "Supersedes in part"
   :absorbed "Absorbed" :absorbed-in-part "Absorbed in part" :merger-of "Formed by the merger of" :separated-from "Separated from"
   :continued-by "Continued by" :continued-in-part-by "Continued in part by" :superseded-by "Superseded by"
   :superseded-in-part-by "Superseded in part by" :absorbed-by "Absorbed by" :absorbed-in-part-by "Absorbed in part by"
   :split-into "Split into" :merged-to-form "Merged with or to form" :changed-back-to "Changed back to"
   :other-edition "Other edition in the same medium" :other-medium "Other edition in another medium"
   :translated-as "Translated as" :translation-of "Translation of" :reproduction-of "Reproduction of" :reproduced-as "Reproduced as"
   :part "Part" :contained-title "Contained title" :other "Related resource" :reviewed "Item reviewed"
   :show "Show the document is about" :same-show "Other performance of the same show" :performed-work "Work performed"})

(def classifications
  "The events of a `:classification`, its scheme, each with its name."
  {:dewey "Dewey Decimal Classification" :udc "Universal Decimal Classification"
   :bnf "Cadre de classement de la Bibliographie nationale française"})

(def events
  "The values of `:canon/statement-event`: what a publication area states, which
   title a variant one is, what a related resource is to this one, the scheme
   of a classification. A statement whose field does not tell has none."
  (into #{:publication :production :distribution :manufacture :copyright} (mapcat keys) [variant-titles relations classifications]))

(defn event-label
  "The name in English of the `event` of a statement of `area`, or nil."
  [area event]
  (get (case area :variant variant-titles :related relations :classification classifications nil) event))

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
   :variant     #{:label :proper :qualifier :other :responsibility :part-number :part-name :date}
   :related     #{:title :other :imprint :date :number :reference :issn :isbn :url :holder}
   :classification #{:number :edition :caption :scheme}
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

(defn- variant [event parts] {:area :variant :event event :parts parts})

(defn- related [event parts] {:area :related :event event :parts parts})

(def ^:private cartographic-series
  "The heading of a series of maps: its area, its subject, its scale, its dates
   and its sheets, under the words that say that it is one."
  {"a" :proper "e" :other "j" :date "n" :other})

(def ^:private serial-links
  "UNIMARC 4XX -> what the resource it names is to the one described, by the
   UNIMARC manual."
  {"421" :supplement "422" :parent "423" :issued-with "430" :continues "431" :continues-in-part "432" :supersedes "433" :supersedes-in-part
   "434" :absorbed "435" :absorbed-in-part "436" :merger-of "437" :separated-from "440" :continued-by "441" :continued-in-part-by
   "442" :superseded-by "443" :superseded-in-part-by "444" :absorbed-by "445" :absorbed-in-part-by "446" :split-into "447" :merged-to-form
   "448" :changed-back-to "451" :other-edition "453" :translated-as "455" :reproduction-of
   "470" :reviewed})

(def ^:private link-parts
  {"t" :title "o" :other "x" :issn "y" :isbn "v" :number "d" :date})

(defn- varying
  "What the title of an INTERMARC 750 is, by its indicators, as the BnF converts
   it to its own UNIMARC field: 510, 532, 518 or 540; any other, whose 517 tells
   no more, a variant title."
  [{:keys [ind1 ind2]}]
  (cond (= ["1" "3"] [(str ind1) (str ind2)]) :cataloguer
        :else (get {"0" :expanded "1" :parallel "2" :modernized} (str ind2) :other)))

(defn- framework
  "The scheme of a UNIMARC 686, which its `$2` names, when it is one Palomar knows."
  [{:keys [subfields]}]
  (when (some #(and (= "2" (first %)) (str/starts-with? (str (second %)) "Cadre de classement de la Bibliographie nationale")) subfields) :bnf))

(defn- imprint-event
  "The event of an INTERMARC 260, by its second indicator; what was made and not
   published was produced there."
  [{:keys [ind2 unpublished]}]
  (let [e (get {"1" :publication "2" :distribution "4" :distribution} (str ind2))]
    (if (and unpublished (not= :distribution e)) :production e)))

(def ^:private form-title
  "The subfields of a BnF form title (`Factum`): of whom, where and when it is."
  {"a" :proper "i" :qualifier "b" :other "l" :other "e" :other "f" :other "g" :other "m" :other "n" :other "d" :date "j" :date})

(def fields
  "Format -> field tag -> what the field states: its `:area`, its `:parts`
   (subfield code -> kind) and, for an area that has several, its `:event`, one,
   a map from the second indicator or a function of the field's locator; with a
   `:where`, only a field whose locator has one of the values it lists, any other
   being what `:else` says, when it says something. MARC 21 and UNIMARC as their manuals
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
    "540" {:area :title :parts {"a" :proper} :where {:untitled #{"540"}}
           :else (variant (fn [{:keys [subfields]}] (if (some #(= ["e" "Série cartographique"] (vec %)) subfields) :cartographic-series :cataloguer))
                          cartographic-series)}
    "501" (variant :collective {"a" :proper "e" :other "m" :other "k" :date})
    "503" (variant :form {"a" :proper "b" :other "e" :other "f" :other "h" :other "i" :part-name "m" :other "n" :other "d" :date "j" :date})
    "510" (variant :parallel {"a" :proper "e" :other "h" :part-number "i" :part-name "j" :date})
    "512" (variant :cover {"a" :proper "e" :other "h" :part-number "i" :part-name})
    "517" (variant :other {"a" :proper "e" :other "h" :part-number "i" :part-name})
    "518" (variant :modernized {"a" :proper "e" :other "h" :part-number "i" :part-name})
    "520" (variant :former {"a" :proper "e" :other "h" :part-number "i" :part-name "j" :date "x" :issn})
    "530" (variant :key {"a" :proper "b" :qualifier})
    "531" (variant :abbreviated {"a" :proper "b" :qualifier})
    "532" (variant :expanded {"a" :proper})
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
    ;; its parts as well, and the level of the record says which (`:level`); when
    ;; it does not, the resource is a related one
    "461" {:area :host :parts link-tvx}
    "462" {:area :related :event :part :parts link-tvx :where {:level #{"down"}} :else (related :other link-tvx)}
    "463" {:area :host :parts link-tvx :where {:level #{"up"}}
           :else {:area :related :event :part :parts link-tvx :where {:level #{"down"}} :else (related :other link-tvx)}}
    ;; the reproduction, where it is held and its address
    ;; `$b`, what kind of document the other one is (`Texte électronique`), `$p`, of
    ;; what kind of image
    "452" (related :other-medium (assoc link-parts "b" :other "p" :other))
    "488" (related :other (assoc link-parts "b" :other))
    ;; the work it was translated from, and the volume of it
    "454" (related :translation-of (assoc link-parts "h" :number))
    "325" (related :reproduced-as {"t" :title "x" :issn "u" :url "d" :holder})
    "456" (related :reproduced-as (assoc link-parts "u" :url "n" :holder))
    "675" {:area :classification :event :udc :parts {"a" :number "v" :edition}}
    "676" {:area :classification :event :dewey :parts {"a" :number "v" :edition}}
    "686" {:area :classification :event framework :parts {"a" :number "v" :edition "2" :scheme}}}
   :intermarc
   {;; the key title of a serial, of a record that has no other (ADR 0242)
    "222" {:area :title :parts {"a" :proper} :where {:untitled #{"222"}} :else (variant :key {"a" :proper "b" :qualifier})}
    "210" (variant :abbreviated {"a" :proper "b" :qualifier})
    "217" (variant :cartographic-series {"a" :proper "o" :other "b" :other "e" :other "n" :other "d" :date "f" :other})
    ;; `$b`, a further title of a resource that has several, as in a 245
    "247" (variant :parallel {"a" :proper "b" :proper "e" :other "f" :responsibility "g" :responsibility "h" :part-number "i" :part-name})
    ;; another title of a serial
    "248" (variant :other {"a" :proper "e" :other "f" :responsibility "g" :responsibility "d" :date})
    ;; the title under which the catalogue groups the publications of one form
    "140" (variant :collective {"a" :proper "m" :other "j" :date})
    "143" (variant :form form-title)
    "743" (variant :form form-title)
    "750" (variant varying {"k" :label "a" :proper "b" :qualifier "e" :other "h" :part-number "i" :part-name})
    "751" (variant {"1" :cataloguer} {"k" :label "a" :proper "b" :qualifier "e" :other "h" :part-number "i" :part-name})
    "753" (variant :former {"a" :proper "e" :other "h" :part-number "i" :part-name "d" :date})
    "243" {:area :title :parts title-243}
    "245" {:area :title :parts title-245}
    "250" {:area :edition :parts {"a" :edition "m" :edition "s" :edition "b" :additional "f" :responsibility "g" :responsibility}}
    ;; `$c` and `$d`, the same numbering in another system
    "255" {:area :numbering :parts {"a" :first "b" :last "c" :first "d" :last "e" :numbering "r" :numbering}}
    "256" {:area :material :parts {"a" :scale "b" :projection "c" :coordinates}}
    "257" {:area :material :parts {"a" :resource-type}}
    "258" {:area :material :parts {"f" :music-format}}
    ;; a second indicator 2 or 4 is a distribution (UNIMARC 214 #2)
    ;; beside the words of an old address, `$e` and `$f` are its place and publisher;
    ;; of a date and a place each in the other's place, neither is read
    "260" {:area :publication :event imprint-event :parts {"e" :place "f" :agent "d" :date} :where {:transcribed #{"r"}}
           :else {:area :publication :parts {} :where {:misplaced #{"d"}}
                  ;; `$i`, the year of the copyright, is a statement of its own (`apart`)
                  :else {:area :publication :event imprint-event :parts {"a" :place "b" :address "c" :agent "d" :date "i" :copyright}}}}
    "261" {:area :publication :parts {"a" :place "c" :agent "d" :date} :event :production}
    "263" {:area :publication :parts {"a" :place "c" :agent "d" :date}}
    ;; of a performance: the town, its country, the theatre, who directs the
    ;; theatre, the day (ADR 0240)
    "265" {:area :performance :parts {"a" :place "p" :country "c" :theatre "e" :theatre "n" :director "d" :date}}
    "270" {:area :publication :parts {"a" :place "c" :agent "d" :date} :event :manufacture}
    "280" {:area :physical :parts physical-acde}
    ;; the statement of a set (290) and of a series (295), both a UNIMARC 225
    "290" {:area :series :parts {"a" :title "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    ;; the same in another language, which the BnF makes another 225
    "292" {:area :series :parts {"a" :title "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    "297" {:area :series :parts {"a" :title "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    "295" {:area :series :parts {"a" :title "e" :other "f" :responsibility "h" :part-number "i" :part-name
                                 "v" :number "x" :issn}}
    "410" {:area :series-entry :parts link-tvx}
    ;; the links up to a set or a host, which the BnF converts to a UNIMARC
    ;; 461; a 455 is one when its first indicator is 1 (2: down to a part)
    "450" {:area :host :parts link-tvx}
    "455" {:area :host :parts link-tvx :where {:ind1 #{"1"}} :else {:area :related :event :part :parts link-tvx :where {:ind1 #{"2"}}}}
    "460" {:area :host :parts link-tvx}
    "470" {:area :host :parts link-tvx}
    ;; the piece (an album) the resource is in, a UNIMARC 463
    "490" {:area :host :parts link-tvx}
    "376" (related :reproduced-as {"t" :title "x" :issn "u" :url "a" :holder "n" :number})
    ;; the work it was translated from (UNIMARC 454), and, `$m`, into what
    "142" (related :translation-of {"a" :title "e" :other "h" :number})
    "421" (related :supplement link-parts)
    "422" (related :parent link-parts)
    "430" (related :other-edition {"t" :title "x" :issn "s" :reference "d" :date})
    "432" (related :other-medium {"t" :title "x" :issn "s" :reference "d" :other "f" :other "y" :isbn "1" :isbn})
    "480" (related :other {"t" :title "x" :issn "d" :other "y" :isbn})
    ;; the show a document is about, and another performance of the same show
    "440" (related :show {"t" :title "l" :imprint "d" :date})
    "443" (related :same-show {"t" :title "l" :imprint "d" :date})
    "448" (related :same-show {"t" :title "l" :imprint "d" :date})
    "744" (related :performed-work {"a" :title "b" :other "e" :other "k" :reference "t" :other "l" :other "m" :other})
    "745" (related :performed-work {"a" :title "b" :other "e" :other "k" :reference "t" :other "l" :other "m" :other})
    "748" (related :issued-with {"a" :title "t" :title "e" :other "o" :other})
    "749" (related :contained-title {"a" :title "e" :other})
    "761" (related :parent link-parts)
    "763" (related :parent link-parts)
    "766" (related :supplement link-parts)
    "768" (related :supplement link-parts)
    "770" (related :other-edition link-parts)
    "775" (related :other-edition link-parts)
    "776" (related :other-medium link-parts)
    "780" (related {"0" :continues "2" :supersedes} link-parts)
    "784" (related :merged-to-form link-parts)
    "785" (related {"0" :continued-by "2" :superseded-by "8" :merged-to-form} link-parts)
    "787" (related :other link-parts)
    "790" (related :other link-parts)
    "675" {:area :classification :event :udc :parts {"a" :number "v" :edition}}
    "676" {:area :classification :event :dewey :parts {"i" :number "v" :edition "a" :caption}}
    ;; its other subfields give the same number divided
    "680" {:area :classification :event :bnf :parts {"a" :number}}}})

(def ^:private all-fields
  "`fields` with the UNIMARC links of one pattern, those of `serial-links`."
  (update fields :unimarc into (map (fn [[tag event]] [tag (related event link-parts)])) serial-links))

(defn- spec-parts
  "The parts of `spec`, those of what it is `:else` among them."
  [{:keys [parts else]}]
  (merge (when else (spec-parts else)) parts))

(def ^:private language-fields
  "Format -> the language field's tag and what is in each language."
  {:marc21    ["041" {"a" :text "b" :summary "d" :sung "e" :libretto "f" :contents "g" :accompanying "h" :original "j" :subtitles "k" :intermediate}]
   :unimarc   ["101" {"a" :text "b" :intermediate "c" :original "d" :summary "e" :contents "f" :title-page "g" :title-proper "h" :libretto
                      "i" :accompanying "j" :subtitles}]
   :intermarc ["041" {"a" :text "c" :original "d" :summary "e" :subtitles "f" :accompanying "h" :accompanying "i" :accompanying}]})

(defn- text
  "`s` trimmed, or nil when it says nothing: blank, or ISBD's marks alone."
  [s]
  (when-let [t (some-> s str tx/strip-space)] (when-not (re-matches #"[\s/:;=,+]+" t) t)))

(defn- event-of
  "The event of the field at `locator`: an area of which every field has one
   has no statement where its indicator gives none."
  [event {:keys [ind2] :as locator}]
  (cond (map? event) (get event (str ind2)) (fn? event) (event locator) :else event))

(def ^:private heads
  "Area -> the kinds of part of which it has one at least. The date or the
   number of another title names none, nor does the edition of a class mark:
   alone in its field, it states nothing, and stays the source's own."
  {:variant        #{:proper}
   :related        #{:title :issn :isbn :url :reference}
   :classification #{:number}})

(defn- field-statement
  "The statement of the data field at `locator`, read by `spec` (an entry of
   `fields`), or nil when it has none of its parts, or none of its `heads`."
  [{:keys [area parts event where else]} {:keys [subfields] :as locator}]
  (if (every? (fn [[i vs]] (contains? vs (str (i locator)))) where)
    (when-let [ps (seq (for [[c v] subfields :let [k (parts c) t (text v)] :when (and k t)] [k t]))]
      (when (or (nil? (heads area)) (some (comp (heads area) first) ps))
        (let [ev (or (event-of event locator) (case area :variant :other :related :other nil))]
          (cond-> {:area area :parts ps} ev (assoc :event ev)))))
    (when else (recur else locator))))

(defn- apart
  "The statement `s` as one per title it gives, when it is a variant title's, and one
   per numbering, when it is a serial's: a field of several (`$a Kleine Suite $e op.
   13 $b Improvisation $e op. 29b`) states each with what follows it. The year of
   the copyright of an imprint is a statement of it, apart."
  [{:keys [area parts] :as s}]
  (if-let [head (case area :variant :proper :numbering :first :publication :copyright nil)]
    (if (= :copyright head)
      (let [year? #(= head (first %))]
        (concat (when-let [ps (seq (remove year? parts))] [(assoc s :parts ps)])
                (for [[_ v] (filter year? parts)] (assoc s :event :copyright :parts [[:date v]]))))
      (let [titled? (fn [ps] (some #(= head (first %)) ps))]
        (map #(assoc s :parts (seq %))
             (reduce (fn [acc p] (if (and (= head (first p)) (titled? (peek acc))) (conj acc [p]) (conj (pop acc) (conj (peek acc) p))))
                     [[]] parts))))
    [s]))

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
   and country are at 31 and 29, and a minus sign before a date, at 7 and 12, says
   that it is of before our era (`:eras`)."
  {:marc21    {"008" {:type [6 7] :first [7 11] :second [11 15] :country [:marc 15 18] :language [35 38]}}
   :unimarc   {"100" {:type [8 9] :first [9 13] :second [13 17]}}
   :intermarc {"008" {:type [6 7] :eras [7 12] :first [8 12] :second [13 17] :country [:iso-3166 29 31] :language [31 34]}}})

(def ^:private no-language
  "Codes of a coded field that say nothing of the resource's language:
   undetermined, none coded. `mul`, several languages, and `zxx`, no
   linguistic content, say something, and are kept."
  #{"mmm" "und" "|||" "   "})

(defn- coded-statements
  "The statements of the coded field `s`, read by `spec` (`coded-positions`);
   `own-language?` says a language field states the languages. Years before our era
   (`:eras`) are not read: their four digits, without the sign, would be years of ours."
  [{:keys [type eras first second country language]} s own-language?]
  (let [[type first second] (when-not (some #(= "-" (at s % (inc %))) eras) [type first second])
        part  (fn [k [a b]] (when-let [v (some-> (at s a b) text)] (when-not (re-matches #"[|#^]+" v) [k v])))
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

(def ^:private map-fields
  "Format -> the coded scale and coordinates of a map, and the field that gives them in
   words, its scale and its coordinates."
  {:intermarc ["042" "256" "a" "c"] :unimarc ["123" "206" "b" "d"]})

(defn- degrees
  "The coordinate `W1202230` as it is written: `W 120°22'30\"`; nil of any other text."
  [v]
  (when-let [[_ h d m s] (re-matches #"([NSEW])(\d{3})(\d{2})(\d{2})" (str v))]
    (str h " " (parse-long d) "°" (when (or (not= "00" m) (not= "00" s)) (str (parse-long m) "'")) (when (not= "00" s) (str (parse-long s) "\"")))))

(defn map-box
  "The four coordinates of the coded field at `locator`, west, east, north and south,
   each as the source codes it, or nil when it does not give each of them once."
  [{:keys [subfields]}]
  (let [vs (for [c ["d" "e" "f" "g"]] (keep (fn [[k v]] (when (= c k) (str/trim (str v)))) subfields))]
    (when (every? #(and (= 1 (count %)) (degrees (first %))) vs) (mapv first vs))))

(defn- map-statement
  "The scale and the coordinates the coded field at `locator` gives a map, in words,
   each when no field of `frags` gives it so; or nil."
  [[_ tag a c] frags {:keys [subfields] :as locator}]
  (let [said? (fn [code] (some (fn [{l :locator}] (and (= tag (:tag l)) (some (fn [[k v]] (and (= k code) (text v))) (:subfields l)))) frags))
        grouped (fn [n] (str/replace n #"\B(?=(\d{3})+$)" " "))
        side  (fn [x y] (if (= x y) (degrees x) (str (degrees x) " - " (degrees y))))
        ps    (concat (when-not (said? a)
                        (for [[k v] subfields :when (and (= "b" k) (re-matches #"\s*\d+\s*" (str v)))] [:scale (str "1:" (grouped (str/trim v)))]))
                      (when-not (said? c)
                        (when-let [[w e n s] (map-box locator)] [[:coordinates (str (side w e) " / " (side n s))]])))]
    (when (seq ps) {:area :material :parts ps})))

(defn read-statements
  "`[[fragment-id statement] …]`: the statements the native fragments of
   `record`, of format `fmt`, hold, in order."
  [fmt record]
  (let [specs (all-fields fmt)
        [ltag lcodes] (language-fields fmt)
        coded (coded-positions fmt)
        frags (:fragments record)
        langs (into {} (for [{:keys [id locator]} frags :when (= ltag (:tag locator))
                             :let [s (language-statement lcodes locator)] :when s] [id s]))
        own?  (boolean (some (fn [s] (some #(= :text (first %)) (:parts s))) (vals langs)))]
    (for [{:keys [id locator]} frags
          :let [{:keys [tag value subfields]} locator]
          :when tag
          s (concat (when-let [spec (specs tag)] (some-> (field-statement spec locator) apart))
                    (keep identity [(langs id)])
                    (when-let [spec (map-fields fmt)]
                      (when (= tag (first spec)) (keep identity [(map-statement spec frags locator)])))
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

(defn partial-year?
  "Whether `v` is a year the BnF codes in part: `18??`, `192?`, `16..`."
  [v]
  (boolean (and (= 4 (count (str v))) (re-matches #"\d{1,3}(\?+|\.+)" (str v)))))

(defn- coded-words
  "What the coded date statement `s` of a `record` of the BnF's formats says where
   it gives no period (`coded-period`), its years as they are coded, and no more:
   `18??`, `1928-192?`, the one year of a serial whose end is not known. The
   second year is said where the type of date makes it an end."
  [record {:keys [parts locator]}]
  (when (some #(and (keyword? (:predicate %)) (#{"intermarc" "unimarc"} (namespace (:predicate %)))) (:assertions record))
    (let [of    (fn [k] (some #(when (= k (:kind %)) (:text %)) parts))
          said? (fn [v] (and v (not= "9999" v) (or (re-matches #"\d{4}" v) (partial-year? v))))
          [a b] [(of :first) (of :second)]]
      (when (said? a)
        (str a (when (and (said? b) (= :range (get-in date-types [(:tag locator) (of :type)]))) (str "-" b)))))))

(defn- coded-text [record s] (or (:text (coded-period s)) (coded-words record s)))

(defn coded-apart
  "What the coded date statement `s` of `record` says: the period it gives
   (`coded-period`), or its years as they are coded when it gives none, when no
   date a field of the record transcribes holds them: `1875-1895` beside
   `[1894]`. Nil when one does, or when no year is coded."
  [record s]
  (when-let [t (coded-text record s)]
    (let [said (for [x (occurrences record) :when (#{:publication :performance} (:area x)) d (texts x :date :manufacture-date)] d)]
      (when-not (some (fn [d] (every? #(str/includes? d %) (re-seq #"\d+" t))) said) t))))

(defn period-years
  "The kinds of the parts of the coded date statement `s` of `record` that what it
   says (`coded-apart`) is made of."
  [record s]
  (let [text  (coded-text record s)
        years (when text (set (re-seq #"[\d?.]{4}" text)))]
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
   :performance {:place " ; " :theatre " : " :date ", "}
   :physical    {:extent " ; " :details " : " :dimensions " ; " :accompanying " + "}
   :series      {:title ". " :parallel " = " :other " : " :responsibility " / " :part-number ". " :part-name ". "
                 :number " ; " :issn ", "}
   :series-entry {:title ". " :part-number ". " :part-name ". " :number " ; " :issn ", "}
   :host        {:title ". " :number " ; " :issn ", "}
   :variant     {:proper ". " :other " : " :responsibility " / " :part-number ". " :part-name ". " :date ", " :label " ; "}
   :related     {:title ". " :other " : " :imprint ". - " :date ", " :number ". " :reference ". " :issn ". ISSN " :isbn ". ISBN " :url ". " :holder ". "}
   :classification {:number " ; " :edition " ; " :caption " : " :scheme " ; "}})

(defn- depths
  "How many of the pair `open` `close` are open after each character of `t`."
  [open close t]
  (rest (reductions (fn [n c] (cond (= open c) (inc n) (= close c) (dec n) :else n)) 0 t)))

(defn- closed? [ds] (and (not-any? neg? ds) (zero? (or (last ds) 0))))

(defn- enclosed?
  "Whether the whole of `t` is in one pair `open` `close`."
  [open close t]
  (let [ds (depths open close t)] (and (= open (first t)) (closed? ds) (every? pos? (butlast ds)))))

(defn in-parentheses
  "`t` in parentheses, its own when it has them."
  [t]
  (if (enclosed? \( \) (str t)) t (str "(" t ")")))

(defn compose
  "Statement `s`, or its parts of the `kinds`, as one ISBD string, each part
   after its prescribed punctuation (an address after a name is the next one's): one the source gives at the start of the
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
                                    ;; the address of the next name, its place not repeated
                                    (and (#{:address :manufacture-address} kind) (#{:agent :manufacturer} (:last seen))) " ; "
                                    (and (= :part-name kind) (= :part-number (:last seen))) ", "
                                    :else (get-in punctuation [area kind] " "))
                         own? (or (str/starts-with? text (str/triml mark))
                                  ;; the end of a title brings its own mark
                                  (and (= :remainder kind) (boolean (re-find #"^[.,;:=/]" text))))
                         base (str/replace acc (if (= :accompanying kind) #"(?<!\s)\s*[/:;=,]\s*$|(?<!\s)\s+\+\s*$" #"(?<!\s)\s*[/:;=,]\s*$") "")]
                     [(cond (str/blank? acc) text
                            (#{:qualifier :country :director} kind) (str base " " (in-parentheses text))
                            own?             (str base " " text)
                           ;; no full stop after one
                            (and (str/starts-with? mark ".") (re-find #"[.…]$" base)) (str base " " text)
                            :else            (str base mark text))
                      (assoc seen kind true :last kind)]))
                 ["" {}] ps))
        (if (= :physical area) #"(?<!\s)\s+\+\s*$" #"\z") "")))))

(defn supplied?
  "Whether title statement `s` is one the cataloguer made, which the resource
   does not bear: an INTERMARC 243."
  [{:keys [area locator]}]
  (and (= :title area) (= "243" (:tag locator))))

(defn supplied-only?
  "Whether the cataloguer made the title `record` has: no statement gives one the
   resource bears."
  [record]
  (let [ss (filter (fn [s] (some (comp #{:proper} :kind) (:parts s))) (of-area record :title))]
    (boolean (and (seq ss) (every? supplied? ss)))))

(defn balanced?
  "Whether each square bracket of `t` has its other half."
  [t]
  (closed? (depths \[ \] (str t))))

(defn own-brackets?
  "Whether the whole of `t` is in one pair of square brackets."
  [t]
  (enclosed? \[ \] (str t)))

(defn bracketed
  "`t` in the square brackets ISBD puts what the cataloguer supplies in, once: a
   part of it that the source brackets, set off by ISBD's mark, keeps its own
   beside those of the rest; words it brackets within a part keep theirs
   (`[Gala [suite]]`). A bracket with no other half goes."
  [t]
  (let [t (str t)]
    (if-let [[_ head tail] (re-matches #"(?s)([^\[\]]+?)(\s[:=/;]\s\[.*)" t)]
      (str "[" head "]" tail)
      (cond
        (not (balanced? t)) (str "[" (str/replace t #"[\[\]]" "") "]")
        (own-brackets? t)   t
        :else               (str "[" t "]")))))

(def ^:private native-ns {:marc21 "marc21" :unimarc "unimarc" :intermarc "intermarc"})

(def native-targets
  "Native subfield -> `#{:canon/statement-part}` for each one a statement
   reads. The coded fields (`008`, `100 $a`) are read in part only, and are
   not here: what is not read of them is lost."
  (into {}
        (for [[fmt tags] (merge-with merge
                                     (into {} (map (fn [[f m]] [f (update-vals m spec-parts)])) all-fields)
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
  (or (get (spec-parts (get-in all-fields [fmt tag])) code)
      (let [[t codes] (language-fields fmt)] (when (= t tag) (codes code)))
      (when (and (= :unimarc fmt) (= ["102" "a"] [tag code])) :iso-3166)))
