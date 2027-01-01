(ns palomar.fidelity.wording
  "Whether an output says a value as what its source says it is, where the value
   itself is the same and its standing is not: a title the cataloguer made
   given as one the resource bears; a formula that says that there is no number
   given as a number.

   The output is read by its structure, and the source by its own fields. The
   tables here are written from the cataloguing rules, and call no exporter.
   Every error is `{:predicate :value :reason}`."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.plugins.statements :as statements]
            [palomar.xml :as rx]))

(defn- local [e] (some-> (:tag e) name))
(defn- elements [e] (when (map? e) (tree-seq map? #(filter map? (:content %)) e)))
(defn- text [e] (str/trim (apply str (filter string? (tree-seq #(or (map? %) (sequential? %)) #(if (map? %) (:content %) %) e)))))
(defn- letters [s] (str/replace (str s) #"[^\p{L}\p{N}]" ""))

(defn- document [output] (when-not (str/blank? output) (try (rx/parse-str output) (catch Exception _ nil))))

(defn- subfields [field code] (for [s (:content field) :when (and (map? s) (= code (get-in s [:attrs :code])))] (text s)))

(defn- literal-of [s] (str/replace (str s) #"\\(.)" "$1"))

(defn- rdf-strings
  "`[[identifies? text] …]`: the strings N-Triples `output` gives the nodes that
   name or identify something, and whether the node is an identifier."
  [output]
  (let [ids (into #{} (map second) (re-seq #"(?m)^(\S+) <[^>]*#type> <[^>]*E42_Identifier> \." output))]
    (for [[_ s v] (re-seq #"(?m)^(\S+) <[^>]*P190_has_symbolic_content> \"((?:[^\"\\]|\\.)*)\"" output)]
      [(contains? ids s) (literal-of v)])))

(defn- documents [output] (for [l (str/split-lines (str output)) :when (not (str/blank? l))] (json/read-str l)))

(defn- identified
  "The names or the identifiers (`type`) Linked Art `output` gives a resource."
  [output type]
  (for [d (documents output) i (get d "identified_by") :when (= type (get i "type"))] (get i "content")))

(defn- titles
  "The titles of the resource in `output`, `[text supplied?]`, by the structure
   of target `to`; nil for a target not read here."
  [to output]
  (let [own? (fn [t] (boolean (re-matches #"(?s)\[.*\].*" t)))]
    (case to
      :dc         (for [e (elements (document output)) :when (= "title" (local e))] [(text e) (own? (text e))])
      :mods       (for [m (elements (document output)) :when (= "mods" (local m))
                        e (:content m) :when (and (map? e) (= "titleInfo" (local e))) t (:content e)
                        :when (and (map? t) (= "title" (local t)))]
                    [(text t) (= "yes" (get-in e [:attrs :supplied]))])
      :marc21     (for [f (elements (document output)) :when (= "245" (get-in f [:attrs :tag])) a (subfields f "a")] [a (own? a)])
      nil)))

(defn- numbers
  "What `output` gives as an identifier of the resource."
  [to output]
  (case to
    (:dc :mods)  (for [e (elements (document output)) :when (= "identifier" (local e))] (text e))
    :ntriples    (for [[id? v] (rdf-strings output) :when id?] v)
    :linked-art  (identified output "Identifier")
    nil))

(defn- made-titles
  "The titles `record`'s cataloguer made: the title proper of an INTERMARC 243."
  [record]
  (for [{:keys [locator]} (:fragments record) :when (= "243" (:tag locator))
        [c v] (:subfields locator) :when (= "a" c)]
    v))

(defn- level-errors
  "What the 008 of the MARC 21 `output` of a BnF record says of its dates that
   the level of its leader denies: a continuing resource's type (`c`, `d`) in a
   record of no serial."
  [output]
  (for [d [(document output)] r (elements d) :when (= "record" (local r))
        :let [raw  (fn [n t] (str (some #(when (and (map? %) (= n (local %)) (or (nil? t) (= t (get-in % [:attrs :tag])))) (apply str (:content %))) (:content r))))
              ldr  (raw "leader" nil)
              f008 (raw "controlfield" "008")]
        :when (and (< 7 (count ldr)) (< 6 (count f008)) (#{\c \d} (nth f008 6)) (not (#{\s \b \i} (nth ldr 7))))]
    {:predicate :marc21/f008 :value (subs f008 6 7) :reason :type-of-date}))

(defn- bnf? [record] (some #(and (keyword? (:predicate %)) (#{"intermarc" "unimarc"} (namespace (:predicate %)))) (:assertions record)))

(defn- language-errors
  "The languages MODS `output` codes as ISO 639-2/B that are no code of it."
  [output]
  (for [e (elements (document output)) :when (and (= "languageTerm" (local e)) (= "iso639-2b" (get-in e [:attrs :authority])) (not (statements/iso-639-2? (text e))))]
    {:predicate :canon/statement-part :value (text e) :reason :no-code}))

(defn- intermarc? [record] (some #(and (keyword? (:predicate %)) (= "intermarc" (namespace (:predicate %)))) (:assertions record)))

(def ^:private no-number
  "What says that there is no number: `sans réf.`, `sans numéro`, `[no number]`."
  #"(?iu)[\[(\s]*(?:sans\s+(?:r[ée]f(?:\.|[ée]rence)?|n(?:um[ée]ro|°|o\.?))|no\s+number|ohne\s+nummer)[\])\s.]*")

(defn no-number?
  "Whether `v` says that there is no number, and so identifies nothing."
  [v]
  (boolean (re-matches no-number (str v))))

(defn errors
  "The errors (see the ns doc) of the `output` of `record` to `to`."
  [to record output]
  (concat
   (when (and (= :marc21 to) (bnf? record)) (level-errors output))
   (when (= :mods to) (language-errors output))
   (when (intermarc? record)
     (let [made (into #{} (map letters) (made-titles record))]
       (when (seq made)
         (concat
          (for [[t said?] (titles to output) :when (and (not said?) (some #(str/starts-with? (letters t) %) made))]
            {:predicate :canon/title :value t :reason :title-of-the-cataloguer})
          ;; the Work has that title too, and it is no transcription there
          (when (#{:ntriples :linked-art} to)
            (let [ts (case to :ntriples (map second (rdf-strings output)) :linked-art (identified output "Name"))]
              (when (and (some #(made (letters %)) ts) (not-any? #(and (str/starts-with? % "[") (some (fn [m] (str/starts-with? (letters %) m)) made)) ts))
                [{:predicate :canon/title :value (first (made-titles record)) :reason :title-of-the-cataloguer}])))))))
   (for [v (numbers to output) :when (no-number? v)]
     {:predicate :canon/identifier :value v :reason :no-number})))
