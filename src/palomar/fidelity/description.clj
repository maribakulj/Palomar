(ns palomar.fidelity.description
  "Whether an output says of the resource what its record describes, in the
   role the record gives it: the language of the text, the statements of the
   description, the functions of the agents and their dates.

   The output is read by its structure alone and compared with the record's
   floor and its source fields, not with the claims the projection made: a
   claim the projection got wrong is an error here too. Every error is
   `{:predicate :value :reason}`."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.mentions :as mentions]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.content :as content]
            [palomar.plugins.events :as events]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.statement-export :as statement-export]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.asides :as asides]
            [palomar.text :as text]))

(defn- letters
  "The letters and digits of `s`, its case and its accents, nothing else: what
   a statement must keep of its source whatever punctuation it is given."
  [s]
  (str/replace (str s) #"[^\p{L}\p{N}]" ""))

(defn- composed-of?
  "Whether text `t` is some of the texts `ps`, in their order, and nothing
   else, punctuation aside."
  [t ps]
  (let [t (letters t)]
    (loop [ends #{0} ps (map letters ps)]
      (cond (contains? ends (count t)) true
            (empty? ps)                false
            :else (recur (into ends (keep #(when (str/starts-with? (subs t %) (first ps)) (+ % (count (first ps))))) ends)
                         (rest ps))))))

(def ^:private statement-areas
  "Label of a statement's type -> the area of the floor it states, and the
   event it names."
  (into
   {"Edition Statement" [:edition] "Physical Statement" [:physical] "Statement of Responsibility" [:title]
    "Material Specific Statement" [:material] "Numbering Statement" [:numbering] "Series Statement" [:series]
    "Publication Statement" [:publication #{nil :publication}] "Production Statement" [:publication #{:production :creation}]
    "Imprint Statement" [:publication #{:unspecified}]
    "Distribution Statement" [:publication #{:distribution}] "Manufacture Statement" [:publication #{:manufacture}]
    "Country of Publication or Production" [:country] "Date of Publication or Production" [:coded-date]
    "Copyright Statement" [:publication #{:copyright}] "Series Entry" [:series-entry] "Host Publication Statement" [:host]
    "Classification" [:classification #{nil}] "Performance Statement" [:performance] "Version Statement" [:edition]}
   (for [[area names] {:variant statements/variant-titles :related statements/relations :classification statements/classifications}
         [event label] names]
     [label [area #{event}]])))

(def ^:private other-languages
  "Label of the type of a statement of the language of another text -> the kind
   of the part that gives it."
  {"Language of the Intermediate Translation" :intermediate "Language of the Original" :original "Language of the Summary" :summary
   "Language of the Table of Contents" :contents "Language of the Title Page" :title-page "Language of the Title Proper" :title-proper
   "Language of the Libretto" :libretto "Language of the Accompanying Material" :accompanying "Language of the Subtitles" :subtitles})

(def ^:private term-labels
  "Label of the type of a term applied to a resource -> the relation its
   source gives the term."
  {"Index Term" :index-term "Genre or Form Term" :form "Subject Heading" :about})

(defn- unlabelled
  "Text `t` without the names of the numbers it gives: `ISSN 1240-831X`."
  [t]
  (str/replace (str t) #"\bIS[SB]N (?=\d)" ""))

(defn- stated?
  "Whether a floor statement of `ss`, or a term of `terms`, `[relation
   heading]`, or a text of `marks`, each under the label of its type, says the text `t` of a statement of
   type `label`, a language and a country by its name in `lang`. A statement of responsibility is made of its own parts only."
  [ss terms marks lang label t]
  (if-let [relation (term-labels label)]
    (contains? terms [relation (text/norm t)])
    (let [named #(code-names/language % lang)] (case label
                                                 ("Trade Mark" "Provenance Statement" "Number of a Part" "Canceled or Invalid Number" "Uniform Title") (contains? marks [label (text/norm t)])
                                                 "Electronic Location" (contains? marks [label t])
                                                 "Language Statement" (boolean (some #(and (= :language (:area %)) (some #{t} (map named (statements/texts % :text :sung)))) ss))
                                                 "Country of Publication or Production" (boolean (some #(and (= :country (:area %)) (some #{t} (map (fn [c] (code-names/country c lang)) (statements/texts % :iso-3166 :marc)))) ss))
                                                 (if-let [kind (other-languages label)]
                                                   (boolean (some #(and (= :language (:area %)) (some #{t} (map named (statements/texts % kind)))) ss))
                                                   (when-let [[area evs] (statement-areas label)]
                                                     (some (fn [s] (and (= area (:area s)) (or (nil? evs) (contains? evs (statement-export/nature s)))
                                                                        (composed-of? (if (= :related area) (unlabelled t) t) (if (= :title area) (statements/texts s :responsibility) (map :text (:parts s))))))
                                                           ss)))))))

(defn- text-languages
  "The codes `record`'s floor gives the language of its text."
  [record]
  (into #{} (mapcat #(statements/texts % :text :sung)) (statements/of-area record :language)))

(defn- plain [s] (text/norm (or (events/clean s) (str s))))

(defn- spaced
  "`s` with its runs of white space collapsed."
  [s]
  (str/trim (str/replace (str s) #"\s+" " ")))

(def ^:private labels
  "Format -> function code -> the label its list gives it."
  (delay (:labels (edn/read-string (slurp (io/resource "palomar/vocab/functions.edn"))))))

(def ^:private equivalents
  "Format -> function code of no label -> the MARC relator that says the same, and
   its term."
  (delay (:equivalents (edn/read-string (slurp (io/resource "palomar/vocab/functions.edn"))))))

(defn- function-words
  "What an output may say of function `c` of format `fmt`: the code, its label, or
   the term of its relator."
  [fmt c]
  (remove nil? [c (get-in @labels [fmt c]) (when-not (get-in @labels [fmt c]) (second (get-in @equivalents [fmt c])))]))

(defn- of-a-copy
  "Whether function code `c` is of a copy: a former owner, a donor (UNIMARC), or any of
   INTERMARC's fourth series."
  [c]
  (boolean (re-matches #"390|320|4\d{3}" (str c))))

(defn- functions
  "`#{[name function]}`: the functions `record`'s source gives each agent it
   names, each by its code and by its name, nil for one it gives none, or none but of a copy; and
   `#{[name dates]}`."
  [record]
  (let [ms     (filter #(= :agent (:type %)) (mentions/mentions record))
        fmt    (mentions/source-format record)]
    {:functions (into #{} (for [m ms
                                :let [cs (map str/trim (concat (:relators m) (:roles m) (mentions/attested-relators m)))]
                                f (distinct (concat (when (every? of-a-copy cs) [nil]) (mapcat (partial function-words fmt) cs)))]
                            [(plain (mentions/full-name record m)) (some-> f text/norm)]))
     :dates     (into #{} (for [m ms :when (:dates m)] [(plain (mentions/full-name record m)) (spaced (get-in m [:dates :text]))]))}))

(defn- error [p v reason] {:predicate p :value v :reason reason})

(defn- check
  "The errors of what an output says, as `{:languages [[own? code]..]
   :statements [[label text]..] :functions [[name code]..] :dates [[name
   text]..]}`: a language that is not of the record's own Expression
   (`own?`) or not the record's; a statement no area of the record says; an
   agent in a function its source does not give it; dates of another person. The
   languages are codes, or names when `named?`."
  [record {:keys [languages dates named?] ss :statements fs :functions}]
  (let [floor (cond->> (statements/occurrences record)
                ;; the imprint of a made thing states that it was made
                (content/object? record)
                (map #(cond-> % (and (= :publication (:area %)) (contains? #{nil :publication} (statement-export/nature %))) (assoc :event :production))))
        terms (into #{} (map (juxt :relation (comp text/norm :heading))) (subjects/occurrences record))
        marks (into #{} (map (fn [a] [(case (:kind a) :provenance "Provenance Statement" :part-number "Number of a Part" :wrong-number "Canceled or Invalid Number" :uniform-title "Uniform Title" "Trade Mark") (text/norm (:text a))]))
                    (asides/occurrences record :graph))
        marks (into marks (keep #(when (= :canon/digital-object (:predicate %)) ["Electronic Location" (:value %)])) (:assertions record))
        lang  (code-names/catalogue-language record)
        langs (cond->> (text-languages record) named? (into #{} (map #(or (code-names/language % lang) %))))
        src   (functions record)]
    (distinct
     (concat
      (for [[own? c] languages :when (not (and own? (langs c)))] (error :crm/P72_has_language c :language-of-text))
      (for [[label t] ss :when (not (stated? floor terms marks lang label t))] (error :crm/P67i_is_referred_to_by t :statement))
      (for [[n c] fs :when (not ((:functions src) [(plain n) (some-> c text/norm)]))]
        (error :crm/P14_carried_out_by (str n (when c (str " (" c ")"))) :function))
      (for [[n d] dates :when (not ((:dates src) [(plain n) (spaced d)]))] (error :crm/P98i_was_born (str n ", " d) :life-dates))))))

(defn- making-errors
  "The errors of the production an output gives the made thing of `record`, `said`,
   `{:dates :places :agents}`: a date its imprint transcribes and the production
   lacks; and a date, a place or a maker that is none of its imprint's."
  [record said]
  (when (content/object? record)
    (let [ss    (remove #(#{:distribution :copyright :manufacture} (statement-export/nature %)) (statements/of-area record :publication))
          texts (fn [& ks] (mapcat #(apply statements/texts % ks) ss))
          known (fn [ks] (let [ts (map letters (apply texts ks))] (fn [v] (some #(str/includes? % (letters v)) ts))))]
      (concat
       (for [d (distinct (texts :date)) :when (not (or (events/undated? d) (some #(= (letters d) (letters %)) (:dates said))))]
         (error :crm/P4_has_time-span d :date-of-making))
       (for [[k ks p] [[:dates [:date] :crm/P4_has_time-span] [:places [:place] :crm/P7_took_place_at] [:agents [:agent] :crm/P14_carried_out_by]]
             v (distinct (k said)) :when (not ((known ks) v))]
         (error p v :of-making))))))

(defn- crm [p] (str export/crm-base p))

(defn- concept-errors
  "The concepts of an RDF output that are two of `record`'s source: a node that more
   than one list holds or more than one number identifies, or whose list and number no
   one subject of the record, nor an element of one, has under its label. A concept is
   its list and its number, and its label alone names none. `lists` are the `[list
   node]` pairs; `names` and `ids` give the texts of a node."
  [record lists names ids]
  (when (#{:intermarc :unimarc :marc21} (mentions/source-format record))
    (let [stated (into #{} (for [s (subjects/occurrences record)
                                 e (cons s (subjects/element-nodes s))]
                             [(text/norm (str (:heading e))) (some-> (:scheme s) str/trim) (:id e)]))
          listed (reduce (fn [m [l n]] (update m n (fnil into #{}) (names l))) {} lists)]
      (for [[n ls] listed
            :when (not (str/starts-with? (str n) "http"))
            :let  [ns (into #{} (ids n)) heads (names n)
                   fits? (fn [[h scheme id]] (and (some #(= h (text/norm (str %))) heads)
                                                  (every? #(= scheme (str/trim %)) ls)
                                                  (every? #(= id %) ns)))]
            :when (and (seq heads) (not-any? fits? stated))]
        (error :crm/P71_lists (str (first heads)) :two-concepts)))))

(defn rdf-errors
  "The errors (see the ns doc) of the RDF output of `record` whose triples are
   `facts`, `[s p term]`, a term `[:iri i]` or `[:lit v ..]`; `iri` gives the
   IRI an entity is written by."
  [record facts iri]
  (let [out    (reduce (fn [m [s p [_ o]]] (update m [s p] (fnil conj []) o)) {} facts)
        get*   (fn [s p] (get out [s (crm p)]))
        typed  (fn [s] (set (get out [s export/rdf-type])))
        ids    (fn [n] (for [i (get* n "P1_is_identified_by") :when ((typed i) export/identifier-class) v (get* i "P190_has_symbolic_content")] v))
        names  (fn [n] (for [i (get* n "P1_is_identified_by") :when (not ((typed i) export/identifier-class)) v (get* i "P190_has_symbolic_content")] v))
        exprs  (into #{} (map iri) (mapcat #(view/expression-of record (:id %)) (view/manifestations record)))
        manifs (into #{} (map (comp iri :id)) (view/described record))
        subjects-of (fn [p] (distinct (for [[s q] (keys out) :when (= q (crm p))] s)))
        functions-of (fn [e p] (for [t (get* e p) :when (not (contains? #{"Distributing"} (first (names t))))] (or (first (ids t)) (first (names t)))))
        parts  (into #{} (mapcat #(get* % "P9_consists_of")) (subjects-of "P9_consists_of"))
        ;; a LIDO event is typed by its own type, no function of its actor
        marc?  (contains? #{:intermarc :unimarc :marc21} (mentions/source-format record))
        lone   (for [e (when marc? (subjects-of "P2_has_type")) :when (and (not (parts e)) (seq (get* e "P14_carried_out_by")))] e)
        texts  (for [s (subjects-of "P67i_is_referred_to_by") n (get* s "P67i_is_referred_to_by")]
                 [s (first (mapcat names (get* n "P2_has_type"))) (first (get* n "P190_has_symbolic_content"))])
        lists  (for [l (subjects-of "P71_lists") n (get* l "P71_lists")] [l n])]
    (concat
     (concept-errors record lists names ids)
     (making-errors record
                    (let [es (mapcat #(get* % "P108i_was_produced_by") manifs)]
                      {:dates  (mapcat (fn [e] (mapcat #(get* % "P82_at_some_time_within") (get* e "P4_has_time-span"))) es)
                       :places (mapcat names (mapcat #(get* % "P7_took_place_at") es))
                       :agents (mapcat names (mapcat #(get* % "P14_carried_out_by") es))}))
     (check record
            {:languages  (for [s (subjects-of "P72_has_language") l (get* s "P72_has_language")
                               c (distinct (cond->> (ids l) (str/starts-with? l "http") (cons (last (str/split l #"/")))))]
                           [(contains? exprs s) c])
             :statements (for [[s label t] texts :when (not= "Life Dates Statement" label)] [(when (manifs s) label) t])
             :dates      (for [[s label t] texts :when (= "Life Dates Statement" label) n (names s)] [n t])
             :functions  (concat (for [e (concat parts lone) a (get* e "P14_carried_out_by") n (names a) c (functions-of e "P2_has_type")] [n c])
                                 (for [e (subjects-of "P141_assigned") a (get* e "P141_assigned") n (names a)
                                       c (or (seq (functions-of e "P177_assigned_property_of_type")) [nil])]
                                   [n c]))}))))

;; --- Linked Art --------------------------------------------------------------

(defn resource-docs
  "The documents of Linked Art `output` that describe the resource of `record`, not
   a copy of it: a HumanMadeObject is one unless the record is of a made thing."
  [record output]
  (for [l (str/split-lines (str output)) :when (not (str/blank? l))
        :let [d (json/read-str l)] :when (or (content/object? record) (not= "HumanMadeObject" (get d "type")))]
    d))

(defn- class-fits?
  "Whether Linked Art class `t` is true of a resource made of `contents`
   (`content/types`): a text is made of text or speech, an image of images and
   maps, a digital object of programs or data. A performance is an Activity, a
   made thing a HumanMadeObject, and every other resource is a
   PropositionalObject (`content/described-class` of `record`)."
  [record t contents]
  (case (or (content/described-class record) t)
    :crm/E7_Activity           (= "Activity" t)
    :crm/E22_Human-Made_Object (= "HumanMadeObject" t)
    "LinguisticObject"    (boolean (some contents [:txt :spw]))
    "VisualItem"          (and (seq contents) (every? #{:sti :cri :tdi} contents))
    "DigitalObject"       (= #{:software} contents)
    "PropositionalObject" true
    false))

(def ^:private activity-kinds
  "The labels of an Activity's own kinds, which are no agent's function."
  #{"Publishing" "Production" "Distributing"})

(defn- type-labels [m] (keep #(get % "_label") (get m "classified_as")))

(defn- type-names
  "The labels of the types of `m`, or what identifies one of no label."
  [m]
  (mapcat #(if-let [l (get % "_label")] [l] (map (fn [i] (get i "content")) (get % "identified_by"))) (get m "classified_as")))

(defn- actor-names
  "The agents `m` says, by property `k` or as statements of it, but the one that gives
   the dates of a life."
  [m k]
  (concat (keep #(get % "_label") (get m k))
          (keep #(when-not (some #{"Life Dates Statement"} (type-labels %)) (get % "content")) (get m "referred_to_by"))))

(defn- relation?
  "Whether assignment `a` relates the resource to what it is about or to its
   work, by that property of the model, and assigns no agent."
  [a]
  (contains? #{"about" "conceptually_part_of"} (get a "assigned_property")))

(defn linked-art-claims
  "What Linked Art document `d` says of its resource, as `check` reads it."
  [d]
  (let [stmts (get d "referred_to_by")]
    {:languages  (concat (for [l (get d "language")] [(= "LinguisticObject" (get d "type")) (last (str/split (str (get l "id")) #"/|\\."))])
                         (for [s stmts :when (some #{"Language Statement"} (type-labels s))] [true (get s "content")]))
     :statements (for [s stmts l (type-labels s) :when (or (statement-areas l) (term-labels l) (other-languages l) (#{"Trade Mark" "Provenance Statement" "Number of a Part" "Uniform Title" "Electronic Location"} l))] [l (get s "content")])
     :dates      (for [x (tree-seq coll? seq (select-keys d ["created_by" "used_for" "attributed_by" "produced_by"]))
                       :when (map? x) s (get x "referred_to_by") :when (some #{"Life Dates Statement"} (type-labels s))]
                   (or (next (re-matches #"(?s)(.*) \(([^()]*)\)" (str (get s "content")))) [(get s "content") nil]))
     :functions  (concat (for [p (get-in d ["created_by" "part"]) n (actor-names p "carried_out_by") l (or (seq (type-names p)) [nil])] [n l])
                         (for [e (get d "used_for") l (remove activity-kinds (type-labels e)) n (actor-names e "carried_out_by")] [n l])
                         (for [a (get d "attributed_by") :when (not (relation? a)) n (actor-names a "assigned") l (or (seq (type-names a)) [nil])] [n l]))}))

(defn- displaced
  "The agents and places an activity of document `d` puts together, of which
   the record's publication area says that they are of two groups: `[name
   place]`. `groups` are its groups, each the set of its names and places."
  [groups d]
  (let [known (reduce into #{} groups)]
    (for [e (get d "used_for")
          n (actor-names e "carried_out_by") p (keep #(get % "_label") (get e "took_place_at"))
          :let [n* (plain n) p* (plain p)]
          :when (and (known n*) (known p*) (not-any? #(and (% n*) (% p*)) groups))]
      [n p])))

(defn- publication-groups
  "The names and the places of each group of `record`'s publication area
   (`events/part-groups`), or of a whole statement that tells no groups apart."
  [record]
  (for [s (statements/of-area record :publication)
        g (or (events/part-groups (:parts s)) [(:parts s)])]
    (into #{} (mapcat (fn [{:keys [kind text]}] (cond-> [(plain text)] (= :agent kind) (into (keep #(some-> % plain)) [(events/agent-name text)])))) g)))

(defn- performance-errors
  "The errors of document `d` of the performance `record` describes: one it says
   carried the performance out, whom the source gives no function of the
   INTERMARC list of performers (1010 to 1990); a date of it that its time-span
   does not hold."
  [record d]
  (when (content/performance? record)
    (let [fs   (:functions (functions record))
          span (into #{} (comp (filter string?) (map letters)) (tree-seq coll? seq (get d "timespan")))]
      (concat
       (for [n (keep #(get % "_label") (get d "carried_out_by"))
             :when (not-any? (fn [[a f]] (and (= a (plain n)) (re-matches #"1\d{3}" (str f)))) fs)]
         (error :crm/P14_carried_out_by n :function))
       (for [t (distinct (mapcat #(statements/texts % :date) (statements/of-area record :performance)))
             :when (not (or (events/undated? t) (span (letters t))))]
         (error :crm/P4_has_time-span t :date-of-performance))))))

(defn- code-errors
  "The codes of a language or of a country that `record` has and Linked Art document
   `d` gives a reader for a name."
  [record d]
  (let [codes (into #{} (mapcat (fn [{:keys [area parts]}] (when (#{:language :country} area) (map :text parts)))) (statements/occurrences record))]
    (for [m (tree-seq coll? seq d) :when (and (map? m) (not= "Identifier" (get m "type")))
          t (distinct (keep #(get m %) ["_label" "content"])) :when (codes t)]
      (error :canon/statement-part t :code-for-a-name))))

(defn- function-code-errors
  "The codes of a function that Linked Art document `d` gives a reader for its name, and
   the terms it gives a MARC relator that is another's."
  [d]
  (let [terms (into (get @labels :marc21) (mapcat vals) (vals @equivalents))]
    (for [m (tree-seq coll? seq (select-keys d ["created_by" "attributed_by" "used_for"])) :when (and (map? m) (#{"Type" "AttributeAssignment"} (get m "type")))
          :let [t (get m "_label") [_ relator] (re-matches #"http://id\.loc\.gov/vocabulary/relators/(.*)" (str (get m "id")))]
          :when (or (and t (re-matches #"[0-4][0-9A-Z]\d{2}" t)) (and relator (not= t (terms relator))))]
      (error :canon/relator (str (or t relator)) :code-for-a-name))))

(defn linked-art-errors
  "The errors (see the ns doc) of the Linked Art `output` of MARC-family
   `record`: those `check` finds; a class its contents do not fit
   (`class-fits?`); a performer or a date of a performance (`performance-errors`);
   a name that is an internal IRI; a publisher at the place of
   another (`displaced`)."
  [record output]
  (when-let [contents (content/types record)]
    (distinct
     (for [d (resource-docs record output)
           e (concat (check record (update (assoc (linked-art-claims d) :named? true) :languages
                                           (partial map (fn [[own? c]] [own? (or (some->> (get d "language") (some #(when (str/ends-with? (str (get % "id")) (str c)) (get % "_label")))) c)]))))
                     (when-not (class-fits? record (get d "type") contents)
                       [(error :rdf/type (get d "type") :resource-class)])
                     (for [[n p] (displaced (publication-groups record) d)]
                       (error :crm/P7_took_place_at (str n ", " p) :place-of-another))
                     (performance-errors record d)
                     (code-errors record d)
                     (function-code-errors d)
                     (let [es (when-let [p (get d "produced_by")] (cons p (get p "part")))]
                       (making-errors record
                                      {:dates  (mapcat #(map (fn [n] (get n "content")) (get-in % ["timespan" "identified_by"])) es)
                                       :places (mapcat #(map (fn [n] (get n "_label")) (get % "took_place_at")) es)
                                       :agents (mapcat #(actor-names % "carried_out_by") es)}))
                     (when (re-find #"^urn:" (str (get d "_label")))
                       [(error :rdfs/label (get d "_label") :label)]))]
       e))))

(defn- words-in
  "A predicate on a string: whether one of `strs` holds it as words of its own."
  [strs]
  (let [words (mapv text/norm strs)]
    (fn [v]
      (let [v  (text/norm (str v))
            re (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote v) "(?![\\p{L}\\p{N}])"))]
        (and (not (str/blank? v)) (boolean (some #(re-find re %) words)))))))

(defn linked-art-published?
  "A predicate on a date or on the name of who published: true when a document
   of the Linked Art `output` of `record`, of a class that has no events states it in a
   statement of publication, production, distribution or manufacture, or of the
   date of one."
  [record output]
  (words-in (for [d (resource-docs record output) :when (#{"PropositionalObject" "HumanMadeObject" "Activity"} (get d "type"))
                  s (get d "referred_to_by")
                  :when (some #(contains? #{:publication :coded-date} (first (statement-areas %))) (type-labels s))]
              (get s "content"))))

(defn linked-art-holds?
  "A predicate on `record`'s facts: true when a document of the Linked Art
   `output` says the value of a part of a statement within a statement, a
   name or a label, as words of their own, or of an agent's function by the
   label of that function on an agent that has it."
  [record output]
  (let [docs   (resource-docs record output)
        strs   (into #{} (comp (mapcat #(tree-seq coll? seq %)) (filter map?) (mapcat #(vals (select-keys % ["content" "_label"])))
                               (filter string?)) docs)
        holds? (words-in strs)
        said   (into #{} (comp (mapcat (comp :functions linked-art-claims)) (map (fn [[n f]] [(plain n) (some-> f text/norm)]))) docs)
        fmt    (mentions/source-format record)
        ;; function, by code, term or relator -> the labels that say it of an
        ;; agent that has it
        by-fn  (reduce (fn [m [k v]] (update m k (fnil conj #{}) v)) {}
                       (for [m (mentions/mentions record) :when (= :agent (:type m))
                             :let [n (plain (mentions/full-name record m))]
                             [k cs] [[:relators (:relators m)] [:roles (remove (set (:relators m)) (:roles m))]]
                             c      (map str/trim cs)
                             ;; the relators this one function attests, not its agent's others
                             :let [fs (cons c (mentions/attested-relators (assoc (assoc m :relators [] :roles []) k [c])))]
                             f fs l (let [ws (distinct (mapcat #(rest (function-words fmt %)) fs))] (or (seq ws) [c]))]
                         [(text/norm f) [n (text/norm l)]]))]
    (fn [{:keys [value]}]
      (let [v (text/norm (str value))]
        (or (boolean (some said (by-fn v)))
            ;; one of no letter or digit (\"??\") is looked for as it is
            (and (str/blank? v) (boolean (some #(str/includes? % (str/trim (str value))) strs)))
            (holds? v))))))
