(ns palomar.fidelity.statement-audit
  "Whether a Dublin Core or MODS output says what the record's statements say
   (`palomar.plugins.statements`, ADR 0190, 0192).

   A string found somewhere in the output does not say that it is the publisher,
   nor of which place. So the output is read by its structure: each top-level
   element that can hold a statement is a list of leaves, `[place text]` in
   order (an `originInfo` its places, publishers and dates; a `titleInfo` its
   title, subtitle and parts). An element is **explained** by one statement of
   the record when each leaf holds, in order, parts of that statement of a kind
   the place is for, whole, with nothing between them but punctuation. The
   table of what each place is for (`meanings`) is written from DCMI's and the
   Library of Congress's definitions, and calls no exporter.

   A part an explained element holds is `:present`; one that none holds is
   `:reported` when a loss names that very part, and `:unaccounted` otherwise.
   The elements no statement explains stay in `:rest`, the output without the
   explained ones: the audit reads that back as it reads any other output, and
   what it says there that the record does not is invented."
  (:require [clojure.data.xml :as xml]
            [clojure.string :as str]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.asides :as asides]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.statements :as statements]
            [palomar.xml :as rx]))

(defn- norm [s] (str/trim (str/replace (str s) #"\s+" " ")))

;; --- what the output says ------------------------------------------------------

(defn- local [e] (some-> (:tag e) name))
(defn- children [e] (filter map? (:content e)))
(defn- text [e] (apply str (filter string? (:content e))))
(defn- attribute [e k] (get-in e [:attrs k]))

(defn mods-leaves
  "The leaves of MODS element `e`: `[[place text] …]`, a place a vector of the
   names and the types that give it its meaning."
  [e]
  (let [n    (local e)
        type (attribute e :type)
        titles (fn [base ti]
                 (let [kids (children ti)
                       ns   (some #(when (= "nonSort" (local %)) (text %)) kids)
                       ;; a title the cataloguer gives beside the resource's own is one all the same
                       t    (let [t (attribute ti :type)] (when-not (= "alternative" t) t))]
                   (for [k kids :when (not= "nonSort" (local k))]
                     [(conj base (local k) t) (if (and ns (= "title" (local k))) (str ns (text k)) (text k))])))]
    (case n
      "titleInfo"           (if (or (attribute e :otherType) (= "abbreviated" type))
                              (concat (when-let [l (attribute e :displayLabel)] [[[:mods "variant" "displayLabel"] l]])
                                      (for [k (children e)] [[:mods "variant" (local k)] (text k)]))
                              (concat (when-let [l (attribute e :displayLabel)] [[[:mods "variant" "displayLabel"] l]]) (titles [:mods] e)))
      "classification"      (concat [[[:mods "classification" (attribute e :authority)] (text e)]]
                                    (when-let [v (attribute e :edition)] [[[:mods "classification" "edition"] v]])
                                    (when-let [v (attribute e :displayLabel)] [[[:mods "classification" "scheme"] v]]))
      "note"                [[[:mods "note" (or type (when (= "Country of publication or production" (attribute e :displayLabel)) "country"))] (cond-> (text e) (= "venue" type) (str/replace #"^Représentation : " ""))]]
      "physicalDescription" (for [k (children e)] [[:mods "physicalDescription" (local k)] (text k)])
      "language"            (for [k (children e)] [[:mods "language" (attribute e :objectPart)] (text k)])
      "originInfo"          (for [k (children e) l (if (= "place" (local k)) (children k) [k])]
                              [(if (= "placeTerm" (local l))
                                 [:mods "originInfo" "place" (attribute l :type) (attribute l :authority)]
                                 [:mods "originInfo" (local l) (attribute l :type)])
                               (text l)])
      "subject"             (when (= ["cartographics"] (map local (children e)))
                              (for [c (children e) k (children c)] [[:mods "cartographics" (local k)] (text k)]))
      "relatedItem"         (cond
                              ;; the text it is a translation of, by its language alone
                              (and (children e) (every? #(= "language" (local %)) (children e)))
                              (for [k (children e) l (children k)] [[:mods "language of" (or type (attribute e :otherType))] (text l)])
                              (and (attribute e :displayLabel) (not= "host" type))
                              (for [k (children e) l (if (#{"titleInfo" "originInfo" "part" "location"} (local k)) (children k) [k])]
                                [[:mods "related" (local l) (attribute l :type)] (text l)])
                              (= "host" type)
                              (for [k (children e) l (if (#{"titleInfo" "part"} (local k)) (children k) [k])]
                                [[:mods "host" (local l) (attribute l :type)] (text l)])
                              (= "series" type)
                              (mapcat (fn [k] (if (= "titleInfo" (local k)) (titles [:mods "series"] k) [[[:mods "series" (local k) (attribute k :type)] (text k)]]))
                                      (children e)))
      nil)))

(def ^:private words
  "The words a Dublin Core description starts with -> what the statement it holds
   is: the BnF's own of its UNIMARC notes, or what the UNIMARC manual calls the
   field."
  {"Document relatif au spectacle" :show "Autre représentation du même spectacle" :same-show "Titre de forme" :form
   "Titre de regroupement" :collective "Vedette de série" :cartographic-series})

(def ^:private language-words
  "The words a Dublin Core description starts with -> the text whose language it
   gives, in French or in English."
  {"Langue de l'original" :original "Langue de la traduction intermédiaire" :intermediate "Langue du résumé" :summary
   "Langue de la table des matières" :contents "Langue de la page de titre" :title-page "Langue du titre propre" :title-proper
   "Langue du livret" :libretto "Langue du matériel d'accompagnement" :accompanying "Langue des sous-titres" :subtitles
   "Language of the original" :original "Language of the intermediate translation" :intermediate "Language of the summary" :summary
   "Language of the table of contents" :contents "Language of the title page" :title-page "Language of the title proper" :title-proper
   "Language of the libretto" :libretto "Language of the accompanying material" :accompanying "Language of the subtitles" :subtitles})

(defn- dc-leaves
  "The leaf of Dublin Core element `e`, the description of a series or of a
   performance without its label; a class mark and its scheme, two."
  [e]
  (if (= "subject" (local e))
    (when-let [[_ scheme mark] (re-matches #"(?s)(.+?) : (.+)" (text e))]
      [[[:dc "classification" "scheme"] scheme] [[:dc "classification" "number"] mark]])
    (when-let [n (#{"title" "publisher" "date" "language" "format" "description" "type" "relation"} (local e))]
      (let [[_ label said] (when (= "description" n) (re-matches #"(?s)(Collection : |Series: |Représentation : )(.*)" (text e)))
            [_ w what] (when (= "description" n) (re-matches #"(?s)([^:]+?) : (.*)" (text e)))]
        [(if-let [event (words w)]
           [[:dc "described" event] what]
           (case (or label (when-let [k (language-words w)] k))
             nil                 [[:dc n] (text e)]
             "Représentation : " [[:dc "performance"] said]
             ("Collection : " "Series: ") [[:dc "series"] said]
             [[:dc "language of" (language-words w)] what]))]))))

;; --- what each place is for ------------------------------------------------------

(def meanings
  "A place -> the area it is for and the kinds of part it may hold."
  (let [title    #{:proper :further :other-author :remainder}
        physical #{:extent :details :dimensions :accompanying}
        shown    #{:place :country :theatre :director :date}
        objects  {nil #{:text} "sung or spoken text" #{:sung} "summary" #{:summary} "table of contents" #{:contents} "libretto" #{:libretto}
                  "accompanying material" #{:accompanying} "subtitle or caption" #{:subtitles} "title page" #{:title-page} "title proper" #{:title-proper}}]
    (merge
     {[:dc "performance"] [:performance shown]
      [:mods "note" "venue"] [:performance shown]
      [:mods "originInfo" "dateOther" "performance"] [:coded-date #{:first :second}]
      [:mods "note" "version identification"] [:edition #{:edition :additional :parallel :responsibility}]
      [:dc "title"]       [#{:title :variant} (into title [:parallel :other :part-number :part-name :qualifier :date])]
      [:dc "type"]        [:title #{:medium}]
      [:dc "publisher"]   [:publication #{:agent}]
      [:dc "date"]        [#{:publication :coded-date} #{:date :first :second}]
      [:dc "classification" "scheme"] [:classification #{:scheme}]
      [:dc "classification" "number"] [:classification #{:number}]
      [:mods "note" "country"] [:country #{:iso-3166 :marc}]
      [:mods "language of" "original"] [:language #{:original}]
      [:mods "language of" "intermediate translation"] [:language #{:intermediate}]
      [:dc "language"]    [:language #{:text :sung}]
      [:dc "format"]      [:physical physical]
      [:dc "relation"]    [#{:host :related} #{:title :other :url}]
      [:dc "series"]      [#{:series :series-entry} #{:title :parallel :other :responsibility :part-number :part-name :number}]
      [:mods "title" nil]            [:title title]
      [:mods "title" "translated"]   [#{:title :variant} #{:parallel :remainder :proper :qualifier}]
      [:mods "variant" "displayLabel"] [:variant #{:label}]
      [:mods "variant" "title"]      [:variant #{:proper :qualifier :other :date :part-number :part-name}]
      [:mods "variant" "subTitle"]   [:variant #{:other}]
      [:mods "variant" "partNumber"] [:variant #{:part-number}]
      [:mods "variant" "partName"]   [:variant #{:part-name}]
      [:mods "related" "title" nil]  [:related #{:title}]
      [:mods "related" "subTitle" nil] [:related #{:other}]
      [:mods "related" "note" "venue"] [:related #{:imprint :date}]
      [:mods "related" "identifier" "issn"] [:related #{:issn}]
      [:mods "related" "identifier" "isbn"] [:related #{:isbn}]
      [:mods "related" "identifier" nil] [:related #{:reference :issn}]
      [:mods "related" "text" nil]   [:related #{:number}]
      [:mods "related" "dateIssued" nil] [:related #{:date}]
      [:mods "related" "url" nil]    [:related #{:url}]
      [:mods "related" "physicalLocation" nil] [:related #{:holder}]
      [:mods "classification" "ddc"] [:classification #{:number}]
      [:mods "classification" "udc"] [:classification #{:number}]
      [:mods "classification" nil]   [:classification #{:number}]
      [:mods "classification" "edition"] [:classification #{:edition}]
      [:mods "classification" "scheme"]  [:classification #{:scheme}]
      [:mods "note" "statement of responsibility"] [:title #{:responsibility}]
      [:mods "note" "date/sequential designation"] [:numbering #{:numbering :first :last}]
      [:mods "physicalDescription" "extent"] [:physical physical]
      [:mods "physicalDescription" "form"]   [#{:title :material} #{:medium :resource-type}]
      [:mods "physicalDescription" "note"]   [:material #{:music-format}]
      [:mods "cartographics" "scale"]        [:material #{:scale}]
      [:mods "cartographics" "projection"]   [:material #{:projection}]
      [:mods "cartographics" "coordinates"]  [:material #{:coordinates}]
      [:mods "originInfo" "edition" nil]     [:edition #{:edition :additional :parallel :responsibility}]
      [:mods "originInfo" "place" "text" nil] [:publication #{:place :manufacture-place}]
      [:mods "originInfo" "place" "code" "iso3166"]     [:country #{:iso-3166}]
      [:mods "originInfo" "place" "code" "marccountry"] [:country #{:marc}]
      [:mods "originInfo" "publisher" nil]   [:publication #{:agent :manufacturer}]
      [:mods "originInfo" "dateIssued" nil]  [:publication #{:date}]
      [:mods "originInfo" "dateCreated" nil] [:publication #{:date}]
      [:mods "originInfo" "copyrightDate" nil] [:publication #{:date}]
      [:mods "originInfo" "dateOther" nil]   [#{:publication :coded-date} #{:date :first :second}]
      [:mods "originInfo" "dateOther" "production"]   [:publication #{:date}]
      [:mods "originInfo" "dateOther" "distribution"] [:publication #{:date}]
      [:mods "originInfo" "dateOther" "manufacture"]  [:publication #{:date :manufacture-date}]
      [:mods "host" "title" nil]             [:host #{:title}]
      [:mods "host" "text" nil]              [:host #{:number}]
      [:mods "host" "identifier" "issn"]     [:host #{:issn}]
      [:mods "host" "identifier" nil]        [:host #{:issn}]
      [:mods "series" "title" nil]           [#{:series :series-entry} #{:title}]
      [:mods "series" "title" "translated"]  [:series #{:parallel}]
      [:mods "series" "note" "statement of responsibility"] [:series #{:responsibility}]
      [:mods "series" "identifier" "issn"]   [#{:series :series-entry} #{:issn}]
      [:mods "series" "identifier" nil]      [#{:series :series-entry} #{:issn}]}
     (into {} (for [event [:form :collective :cartographic-series]] [[:dc "described" event] [:variant #{:proper :qualifier :other :date :part-number :part-name}]]))
     (into {} (for [kind (distinct (vals language-words))] [[:dc "language of" kind] [:language #{kind}]]))
     (into {} (for [event [:show :same-show]] [[:dc "described" event] [:related #{:title :other :imprint :date}]]))
     (into {} (for [[part kinds] objects] [[:mods "language" part] [:language kinds]]))
     (into {} (for [t [nil "translated"]
                    [n kinds] {"subTitle" #{:other :remainder} "partNumber" #{:part-number} "partName" #{:part-name}}]
                [[:mods n t] [(if t #{:title :variant} :title) kinds]]))
     (into {} (for [t [nil "translated"]
                    [n kinds] {"subTitle" #{:other} "partNumber" #{:part-number :number} "partName" #{:part-name}}]
                [[:mods "series" n t] [#{:series :series-entry} kinds]])))))

(def ^:private one-part
  "The places that hold one part each: a name, a place, a code."
  #{"publisher" "place" "language" "language of" "type" "dateIssued" "dateCreated" "copyrightDate" "dateOther" "scale" "projection"
    "coordinates" "partNumber" "partName" "form" "identifier" "text" "url" "physicalLocation" "classification" "displayLabel" "country"})

(def ^:private item-types
  "`relatedItem/@type` -> what MODS defines it to say of the related resource."
  {"preceding" #{:continues :continues-in-part :supersedes :supersedes-in-part :absorbed :absorbed-in-part :merger-of :separated-from}
   "succeeding" #{:continued-by :continued-in-part-by :superseded-by :superseded-in-part-by :absorbed-by :absorbed-in-part-by :split-into :merged-to-form
                  :changed-back-to}
   "otherVersion" #{:other-edition :translated-as} "otherFormat" #{:other-medium :reproduced-as} "original" #{:translation-of :reproduction-of}
   "reviewOf" #{:reviewed} "constituent" #{:part :contained-title}})

(defn- named-event?
  "Whether element `e` says that statement `s`, a variant title, a related
   resource or a class mark, is what it is: nothing there denies it, and what
   MODS has a place for is said."
  [e place {:keys [area event]}]
  (let [label (statements/event-label area event) type (attribute e :type)]
    (case [(first place) area]
      [:dc :variant]          (if (= "described" (second place)) (= event (get place 2)) (not (#{:form :collective :cartographic-series} event)))
      [:dc :related]          (if (= "described" (second place)) (= event (get place 2)) (not (#{:show :same-show} event)))
      [:mods :variant]        (if (= "translated" type) (= :parallel event)
                                  (and (= label (attribute e :otherType)) (= (= "abbreviated" type) (= :abbreviated event))))
      [:mods :related]        (and (= label (attribute e :displayLabel))
                                   (if type (contains? (item-types type) event)
                                       (and (= label (attribute e :otherType)) (not-any? #(contains? % event) (vals item-types)))))
      [:mods :classification] (= event ({"ddc" :dewey "udc" :udc} (attribute e :authority)
                                                                  (when (= "Cadre de classement de la Bibliographie nationale française" (attribute e :displayLabel)) :bnf)))
      true)))

(def ^:private origin-events
  "What a MODS `originInfo` states, by its `eventType` and the element of its
   date, as `statement-export/nature` says it of a statement."
  {"publication" #{:publication} "distribution" #{:distribution} "manufacture" #{:manufacture} "copyright" #{:copyright}
   "production"  #{:production :creation} nil #{nil :unspecified}})

(defn- fits-event?
  "Whether element `e` may hold part `p` of statement `s` by the event both
   state: a MODS `originInfo` is of its `eventType`, a creation is dated by a
   `dateCreated`, an imprint by a `dateIssued`; a Dublin Core publisher
   publishes or distributes."
  [e place s p]
  (if (not= :publication (:area s))
    (and (or (not= "originInfo" (local e)) (nil? (attribute e :eventType))) (named-event? e place s))
    (let [ev (se/nature s p) el (get place 2)]
      (cond
        (= [:dc "publisher"] place) (contains? #{nil :publication :distribution} ev)
        ;; a copyright's, when its own words say so
        (= [:dc "date"] place)      (or (not= :copyright ev) (= :copyright (events/date-nature (:text p))))
        :else (and (contains? (origin-events (attribute e :eventType)) ev)
                   (case el
                     "dateIssued"    (contains? #{nil :publication} ev)
                     "dateCreated"   (= :creation ev)
                     "copyrightDate" (= :copyright ev)
                     "dateOther"     (and ev (= (get place 3) (when-not (= :unspecified ev) (name ev))))
                     "publisher"     (not (contains? #{:unspecified :copyright} ev))
                     true))))))

;; --- one element against one statement ---------------------------------------------

(def ^:private ends #"^[\s/:;=,+.\-–—|]+|(?<![\s/:;=,+])[\s/:;=,+]+$")

(defn- needle
  "The text of a part as an output holds it: without the marks that set it off
   from its neighbours."
  [s]
  (let [n (norm (str/replace (norm s) ends ""))] (if (str/blank? n) (norm s) n)))

(def ^:private between #"[\s/:;=,+.()\-–—|]*")

(defn- take-parts
  "The parts among `ps`, in order, whose texts, with nothing but punctuation
   between, make the whole of `t`; nil when they do not. One part only when
   `one?`. A part of punctuation only (a BnF date of `-`) is the whole of `t`."
  [t ps one?]
  (loop [t (norm t) ps ps acc [] whole (norm t)]
    (let [t (str/replace-first t (re-pattern (str "^" between)) "")]
      (cond
        (str/blank? t)                (if (seq acc) acc (some->> ps (filter #(= whole (norm (:text %)))) first vector))
        (or (empty? ps) (and one? (seq acc))) nil
        :else
        (let [n (needle (:text (first ps)))
              ;; the marks a leaf starts with may be the part's own
              n (str/replace-first n (re-pattern (str "^" between)) "")]
          (if (and (seq n) (str/starts-with? t n) (re-find #"^($|[^\p{L}\p{N}])" (subs t (count n))))
            (recur (subs t (count n)) (rest ps) (conj acc (first ps)) whole)
            (recur t (rest ps) acc whole)))))))

(defn- in-area? [area s] (if (set? area) (contains? area (:area s)) (= area (:area s))))

(defn explain
  "The orders of the parts of statement `s`, but those `used`, that element `e`
   of `leaves` holds, or nil when one of its leaves is not explained. What a code
   stands for is said by its name in `lang`, the language of the catalogue."
  [lang e leaves s used]
  (loop [leaves leaves from 0 acc []]
    (if-let [[place t] (first leaves)]
      (let [[area kinds] (meanings place)
            ps    (when (and area (in-area? area s))
                    ;; the date that closes a field of several publishers dates
                    ;; the originInfo of each
                    (filter #(and (contains? kinds (:kind %)) (or (not (used (:order %))) (and (= :date (:kind %)) (= "originInfo" (local e)))) (not (some #{(:order %)} acc))
                                  (fits-event? e place s %)) (:parts s)))
            ;; the language of another text is said by its name, in that of the label
            ps    (if (= [:dc "language of"] (take 2 place))
                    (keep (fn [p] (when-let [n (code-names/language (:text p) lang)] (assoc p :text n))) ps)
                    (if (= [:mods "note" "country"] place) (for [p ps] (update p :text #(or (code-names/country % lang) %))) ps))
            ;; a cartographics has its elements in the schema's order, and a
            ;; series its responsibility and number after its title; the date of a
            ;; variant title is in its `title`, before the `subTitle`
            free? (or (= "subject" (local e)) (= "variant" (second place)) (and (= "relatedItem" (local e)) (or (= "related" (second place)) (#{"note" "identifier"} (get place 2)))))
            ps    (if free? ps (filter #(< from (:order %)) ps))
            ;; a title the cataloguer made is in the brackets ISBD has for it
            made? (and (= [:dc "title"] place) (= "243" (get-in s [:locator :tag])))
            bare  (fn [v] (cond-> v made? (-> norm (str/replace #"[\[\]]" ""))))
            t     (bare t)
            ps    (map #(update % :text bare) ps)
            got   (if (and (#{[:mods "classification" "scheme"] [:dc "classification" "scheme"]} place) (not-any? #(= :scheme (:kind %)) (:parts s)))
                    ;; a scheme its field implies
                    (when (= t (statements/event-label :classification (:event s))) [{:order from}])
                    (take-parts t ps (boolean (some one-part place))))]
        (when got (recur (rest leaves) (if free? from (long (:order (peek got)))) (into acc (map :order) got))))
      (seq acc))))

(def ^:private part-codes
  "Field of a uniform title -> the codes of the number and of the name of a part,
   and of its other elements (UNIMARC 500; INTERMARC 141, 741, 144 and 145, as the BnF
   converts them to it)."
  {"500" ["h" "i" #{"a" "k" "l" "m" "n" "q" "r" "s" "u" "w"}] "141" ["h" "i" #{"a" "j" "l" "m" "q"}] "741" ["h" "i" #{"a" "j" "l" "m" "q"}] "144" [nil nil #{"a" "b" "k" "l" "n" "p" "q"}] "145" ["h" "i" #{"a" "d" "e" "f" "l" "m" "q"}]})

(defn uniform-titles
  "`record`'s uniform titles of a BnF field: `{:number :name :rest}`, the texts of
   each, with the facts they are (`:fact`, `:qualifies`)."
  [record]
  (let [locs (into {} (map (juxt :id :locator)) (:fragments record))]
    (for [{:keys [subject predicate value] :as a} (:assertions record) :when (= :canon/uniform-title predicate)
          :let [loc (some locs (keep :fragment (model/evidence-of a))) [n p others] (part-codes (:tag loc))
                of  (fn [pred] (for [[c v] (:subfields loc) :when (pred c) :let [t (norm v)] :when (seq t)] t))]
          :when others]
      {:number (of #{n}) :name (of #{p}) :rest (of others) :fact [subject predicate value]
       :qualifies (let [fr (set (keep :fragment (model/evidence-of a))) native (re-pattern (str "f" (:tag loc) "_."))]
                    (for [b (:assertions record) :when (and (keyword? (:predicate b)) (re-matches native (name (:predicate b))) (some (comp fr :fragment) (model/evidence-of b)))]
                      [(:subject b) (:predicate b) (:value b)]))})))

(defn uniform-said?
  "Whether the `titleInfo` `e` is uniform title `u`: its number and its name in
   their own elements, the rest in order in the title."
  [e {:keys [number rest] nm :name}]
  (let [of (fn [tag] (for [k (children e) :when (= tag (local k))] (norm (text k))))]
    (and (= number (of "partNumber")) (= nm (of "partName"))
         (= [(norm (str/join ". " rest))] (of "title")))))

(defn- apart-numbers
  "`{:held :rest}` of the top-level elements `es` of `record`: the facts
   of the identifiers, and of what qualifies them, that an `identifier` of `@invalid`, or the part of a
   `relatedItem` of type `constituent`, holds as the source gives them (one
   without the form of its kind, a part's under that part's name); those of what the record says in words
   (`palomar.plugins.asides`), where `to` says it: a trade mark in a `note` of that type, the agent of a
   copy in a note of the copy, each text in a `description`; and the elements that are none of
   these."
  [record to es]
  (let [ids (identifiers/occurrences record)
        words (for [{:keys [kind text note facts number]} (asides/occurrences record to)] {:kind kind :number number :text (norm text) :note (norm note) :qualifies facts})
        hit (fn [e]
              (case (local e)
                ;; Dublin Core says in words what it is
                "description" (some #(when (= (:note %) (norm (text e))) %) words)
                ;; who did something to a copy, in a note of the copy alone
                "location" (when-let [n (reduce (fn [x tag] (let [[c & more] (children x)] (when (and (nil? more) (= tag (local c))) c))) e ["holdingSimple" "copyInformation" "note"])]
                             (some #(when (and (= :provenance (:kind %)) (= (:text %) (norm (text n)))) %) words))
                "identifier" (when (= "yes" (attribute e :invalid))
                               (or (some #(when (and (:misfit %) (not (:part? %)) (= (norm (:value %)) (norm (text e)))) %) ids)
                                   ;; one its source says is wrong, and of what
                                   (some #(when (let [n (:number %)] (and n (= (norm (:value n)) (norm (text e))) (= (name (:kind n)) (attribute e :type)) (= (:qualifier n) (attribute e :displayLabel)))) %) words)))
                "relatedItem" (when (= "constituent" (attribute e :type))
                                (let [[part id & more] (children e) t (first (children part))]
                                  (when (and (empty? more) (= ["part" "identifier" "text"] (map local [part id t])))
                                    (some #(when (and (:part? %) (= (norm (:value %)) (norm (text id))) (= (norm (:qualifier %)) (norm (text t)))
                                                      (= (some? (:misfit %)) (= "yes" (attribute id :invalid))))
                                             %)
                                          ids))))
                "titleInfo" (when (= "uniform" (attribute e :type)) (some #(when (uniform-said? e %) %) (uniform-titles record)))
                "note" (when (= "trade mark" (attribute e :type))
                         (some #(when (and (#{:trade-mark :label} (:kind %)) (= (:text %) (norm (text e)))) %) words))
                nil))
        ;; what an identifier at its own place is the number of
        label (fn [e] (when-let [l (when (and (map? e) (= "identifier" (local e))) (attribute e :displayLabel))]
                        (mapcat :qualifies (filter #(and (= (norm (:value %)) (norm (text e))) (= (norm (:qualifier %)) (norm l))) ids))))]
    (reduce (fn [m e] (if-let [v (when (map? e) (hit e))] (update m :held into (cond->> (:qualifies v) (:fact v) (cons (:fact v)))) (-> m (update :held into (label e)) (update :rest conj e)))) {:held #{} :rest []} es)))

(defn audit
  "`{:part :fact :rest}` for the `output` of `record` to `to` (`:dc` or
   `:mods`), `losses` those its export declared; nil when the record has no
   statement and nothing said in words, or the output is no XML document.

   `:judge` gives an assertion's fact, `{:subject :predicate :value}` or a part
   of a statement (its `:whole`), its `{:class :loss}`: of a statement's part;
   of the native subfields it was read from; of the canonical title, date
   or agent read from the same field, which the parts say; and of an
   identifier or a text the target keeps apart (`apart-numbers`). Nil for any other
   fact. `:said?` says whether an assertion is such a canonical value, and
   `:rest` is the output without the elements the statements explain."
  [to record output losses]
  (when-let [ss (or (seq (statements/occurrences record)) (when (seq (asides/occurrences record to)) []))]
    (let [doc    (when-not (str/blank? output) (try (rx/parse-str output) (catch Exception _ nil)))
          ;; a document of one record in a collection
          coll?  (= "modsCollection" (local doc))
          root   (if coll? (first (children doc)) doc)
          leaves (case to :dc dc-leaves :mods mods-leaves)
          lang   (code-names/catalogue-language record)
          lost   (reduce (fn [m l] (reduce #(assoc %1 %2 l) m (ledger/facts-of l))) {} losses)
          ;; two statements may say the same (a coded year and a transcribed
          ;; one): the one the export does not say it left out comes first
          ;; a title is the title proper before it is another one of the same words
          ss     (sort-by #(not= :title (:area %)) ss)
          unlost (map (fn [s] (update s :parts (fn [ps] (remove #(lost (se/part-fact s %)) ps)))) ss)
          {:keys [held] es :rest} (apart-numbers record to (:content root))
          apart? (fn [{:keys [subject predicate value]}] (or (contains? held [subject predicate value])
                       ;; the native subfield the identifier was read from
                                                             (and (contains? (cov/native-targets predicate) :canon/identifier) (contains? held [subject :canon/identifier value]))))
          ;; a title beside the resource's own, where no title is the resource's own
          beside? (fn [e] (and (map? e) (= "titleInfo" (local e)) (= "alternative" (attribute e :type)) (nil? (attribute e :otherType))))
          orphan? (and (= :mods to) (not-any? #(and (map? %) (= "titleInfo" (local %)) (nil? (attribute % :type))) es))
          [used kept]
          (reduce (fn [[used kept] e]
                    (let [ls  (when (and (map? e) (not (and orphan? (beside? e)))) (seq (leaves e)))
                          ;; of two fields of one date, each has its own element
                          hits (when ls (keep (fn [s] (when-let [os (explain lang e ls s (get used (:fragment s) #{}))] [(:fragment s) os]))
                                              (concat unlost ss)))
                          hit  (or (some (fn [[f os :as h]] (when (not-every? (get used f #{}) os) h)) hits) (first hits))]
                      (if hit
                        [(update used (first hit) (fnil into #{}) (second hit)) kept]
                        [used (conj kept e)])))
                  [{} []] es)
          ;; an element is written once (ADR 0313): it says each statement of its words
          used   (reduce (fn [used s]
                           (reduce (fn [used e] (if-let [os (when (and (map? e) (not (and orphan? (beside? e)))) (when-let [ls (seq (leaves e))] (explain lang e ls s #{})))]
                                                  (let [words (fn [p] [(get {:other-author :proper} (:kind p) (:kind p)) (norm (:text p))]) told (into #{} (comp (filter #(some #{(:order %)} os)) (map words)) (:parts s))]
                                                    (update used (:fragment s) (fnil into #{}) (comp (filter (comp told words)) (map :order)) (:parts s)))
                                                  used))
                                   used es))
                         used (filter (fn [s] (some #(not (contains? (get used (:fragment s)) (:order %))) (:parts s))) unlost))
          judge  (fn [s p]
                   (cond (contains? (get used (:fragment s)) (:order p)) {:class :present}
                         ;; said in words, apart from its statement
                         (contains? held (se/part-fact s p))             {:class :present}
                         (lost (se/part-fact s p))                       {:class :reported :loss (lost (se/part-fact s p))}
                         :else                                           {:class :unaccounted}))
          ;; of several parts: a fault is one, and one written is written
          worst  (fn [js] (or (some #(when (= :unaccounted (:class %)) %) js)
                              (some #(when (= :present (:class %)) %) js)
                              (first js)))
          by-id  (into {} (map (juxt :fragment identity)) ss)
          locs   (into {} (map (juxt :id :locator)) (:fragments record))
          by-loc (group-by :locator ss)
          of-fact (group-by (juxt :subject :predicate :value) (:assertions record))
          said   (se/covered record)
          native (fn [{:keys [subject predicate value]}]
                   (when (contains? statements/native-targets predicate)
                     (for [a (of-fact [subject predicate value])
                           l (keep locs (keep :fragment (model/evidence-of a)))
                           s (by-loc l)
                           :let [v (norm value)
                                 same (filter #(= v (norm (:text %))) (:parts s))]
                           p (if (or (seq same) (not= :language (:area s))) same
                                 ;; several codes run together in one subfield
                                 (filter #(str/includes? v (:text %)) (:parts s)))]
                       (judge s p))))]
      {:judge (fn [{:keys [subject predicate value whole] :as c}]
                (cond
                  (= :canon/statement-part predicate) (judge (by-id subject) whole)
                  (apart? c) {:class :present}
                  :else
                  (or (when-let [js (seq (native c))] (worst js))
                      (some (fn [a] (when-let [[s ps] (said a)] (worst (map #(judge s %) ps)))) (of-fact [subject predicate value])))))
       :said? (fn [a] (boolean (or (said a) (apart? a))))
       :rest  (if root (xml/emit-str (cond->> (assoc root :content kept) coll? vector coll? (assoc doc :content))) output)})))
