(ns palomar.fidelity.wording
  "Whether an output says a value as what its source says it is, where the value
   itself is the same and its standing is not: a title the cataloguer made
   given as one the resource bears; a formula that says that there is no number
   given as a number.

   The output is read by its structure, and the source by its own fields. The
   tables here are written from the cataloguing rules, and call no exporter.
   Every error is `{:predicate :value :reason}`."
  (:require [clojure.data.json :as json]
            [clojure.data.xml :as xml]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.agent-equivalence :as eq]
            [palomar.model :as model]
            [palomar.plugins.content :as content]
            [palomar.plugins.marc21.source :as source]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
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
      :marc21     (for [f (elements (document output)) :when (and (#{"245" "246"} (get-in f [:attrs :tag])) (seq (subfields f "a")))
                        :let [t (str/join " " (for [s (:content f) :when (and (map? s) (#{"a" "b" "n" "p"} (get-in s [:attrs :code])))] (text s)))]]
                    [t (own? t)])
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

(defn- other-titles
  "What the other fields of `record` than a 243 may give as a title, as letters
   alone: the texts of each, any of them and those that follow."
  [record]
  (into #{} (for [{:keys [locator]} (:fragments record) :when (not= "243" (:tag locator))
                  ls (take-while seq (iterate rest (for [[c v] (:subfields locator) :when (re-matches #"[a-z]" (str c))] (letters v))))
                  t  (reductions str ls)]
              t)))

(defn- outside-brackets [t] (letters (str/replace (str t) #"(?s)\[.*\]" "")))

(defn- supplied-errors
  "The titles MODS `output` marks as supplied that `record` gives no sign of: not
   its cataloguer's, nor in square brackets."
  [record output]
  (let [made  (into #{} (map letters) (made-titles record))
        given (into #{} (comp (filter string?) (filter #(str/starts-with? % "[")) (map letters))
                    (concat (map :value (:assertions record)) (mapcat #(map second (:subfields (:locator %))) (:fragments record))))]
    (for [[t said?] (titles :mods output) :let [l (letters t)]
          :when (and said? (not-any? #(or (str/starts-with? l %) (str/starts-with? % l)) made) (not-any? #(str/starts-with? % l) given))]
      {:predicate :canon/title :value t :reason :supplied-title})))

(defn- types-of-content
  "The Leader/06 a MARC 21 record of the RDA content type `code` may have (MARC 21
   bibliographic, Leader, 06): what it is of, and its manuscript."
  [code]
  (condp re-matches (str/trim code)
    #"cr.|crd"   #{\e \f}
    #"txt|tct"   #{\a \t}
    #"ntm|tcm"   #{\c \d}
    #"cop|cod"   #{\m}
    #"prm"       #{\j}
    #"spw|snd"   #{\i}
    #"tdi|tdm"   #{\g}
    #"sti|tci"   #{\k}
    nil))

(defn- level-errors
  "What the 008 of the MARC 21 `output` of a BnF record says of its dates that
   the level of its leader denies: a continuing resource's type (`c`, `d`, `u`) in a
   record of no serial. Also the level of a serial (`s`) given to a Web site that is
   updated, as its INTERMARC 008 says (position 35, `w`): an integrating resource.
   Dates said unknown (`n`) beside a year, in a record of a BnF source. And the type of
   record that no content type of a UNIMARC source whose label leaves its own blank
   allows (`types-of-content`)."
  [record output]
  (let [native (into #{} (keep #(some-> (:predicate %) namespace)) (:assertions record))
        blank? (some #(and (= :unimarc/leader (:predicate %)) (= " " (subs (str (:value %) "       ") 6 7))) (:assertions record))
        kinds  (when blank? (keep types-of-content (for [{l :locator} (:fragments record) :when (= "181" (:tag l)) [c v] (:subfields l) :when (and (= "c" c) v)] v)))
        site? (some (fn [{:keys [locator]}] (and (= "008" (:tag locator)) (re-find #"^.{35}w" (str (:value locator))))) (when (some #(= "intermarc" (some-> (:predicate %) namespace)) (:assertions record)) (:fragments record)))]
    (for [d [(document output)] r (elements d) :when (= "record" (local r))
          :let [raw  (fn [n t] (str (some #(when (and (map? %) (= n (local %)) (or (nil? t) (= t (get-in % [:attrs :tag])))) (apply str (:content %))) (:content r))))
                ldr  (raw "leader" nil)
                f008 (raw "controlfield" "008")]
          fault (when (< 7 (count ldr))
                  [(when (and (< 6 (count f008)) (#{\c \d \u} (nth f008 6)) (not (#{\s \b \i} (nth ldr 7))))
                     {:predicate :marc21/f008 :value (subs f008 6 7) :reason :type-of-date})
                   (when (and (not (native "marc21")) (< 15 (count f008)) (= \n (nth f008 6)) (re-find #"\d" (subs f008 7 15)))
                     {:predicate :marc21/f008 :value (subs f008 6 15) :reason :type-of-date})
                   (when (and (seq kinds) (not-any? #(% (nth ldr 6)) kinds)) {:predicate :marc21/leader :value (subs ldr 6 7) :reason :type-of-record})
                   (when (and site? (= \s (nth ldr 7))) {:predicate :marc21/leader :value (subs ldr 7 8) :reason :level})])
          :when fault]
      fault)))

(defn- time-errors
  "The 005 of the MARC 21 `output` of `record` that is not the time its source
   gives, nor, when it gives none, the one the export was given; and one of these
   that is not written."
  [record output]
  (let [own   (some (fn [{:keys [locator]}] (when (= "005" (:tag locator)) (:value locator)))
                    (when (some #(and (keyword? (:predicate %)) (#{"marc21" "unimarc"} (namespace (:predicate %)))) (:assertions record)) (:fragments record)))
        given (when-let [[_ t f] (re-matches #"(\d{4}-\d\d-\d\dT\d\d:\d\d(?::\d\d)?)(?:\.(\d)\d*)?" (str source/*transaction-time*))]
                (let [d (str/replace t #"\D" "")] (str d (when (= 12 (count d)) "00") "." (or f "0"))))
        due   (or own given)]
    (for [d [(document output)] r (elements d) :when (= "record" (local r))
          :let [v (some #(when (and (map? %) (= "controlfield" (local %)) (= "005" (get-in % [:attrs :tag]))) (text %)) (:content r))]
          :when (not= (some-> due str/trim) v)]
      {:predicate :marc21/f005 :value (or v due) :reason :transaction-time})))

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

(def ^:private lists (delay (:labels (edn/read-string (slurp (io/resource "palomar/vocab/functions.edn"))))))

(defn function-name
  "The name the list of its scheme gives the function `v`, `unimarc:090`, or the
   words a MARC 21 source names it in, `marc21:verfasser`; nil for a MARC relator
   code or one its list does not name."
  [v]
  (let [[_ scheme code] (re-matches #"(unimarc|intermarc|marc21):(.+)" (str v))]
    (when code (if (= "marc21" scheme) code (get-in @lists [(keyword scheme) code])))))

(defn- plain-number
  "A number of the BnF's authority file without the code of that file."
  [v]
  (str/replace (str v) #"^\(FrPBN\)" ""))

(defn- unended
  "A name without the punctuation that ends its subfield before the next."
  [s]
  (str/replace (str/trim (str s)) #"[\s,;:/=]+$" ""))

(defn- own-code
  "`v` when it is a function code of the BnF's own lists, `intermarc:3200`."
  [v]
  (re-matches #"(?:intermarc|unimarc):\d+" (str v)))

(defn- ark-number
  "The number of the BnF's authority record the catalogue ARK `uri` names, when
   the check character of the ARK is that number's; nil for any other URI."
  [uri]
  (when-let [[_ n] (re-matches #"http://catalogue\.bnf\.fr/ark:/12148/cb(\d{8})." (str uri))] (when (= uri (eq/bnf-ark n)) n)))

(defn- subject-numbers
  "What the `@valueURI` of `e`, a MODS `subject` or `genre`, and of its children
   say of the subject of `record` with that heading: `{:held :errors}`, the
   facts of its authority numbers, and the ARKs that are none of its."
  [subjects native e]
  (let [kids  (filter map? (:content e))
        said  (concat (when-let [n (ark-number (get-in e [:attrs :valueURI]))] [[:whole n]])
                      (for [[i k] (map-indexed vector kids) :let [n (ark-number (get-in k [:attrs :valueURI]))] :when n] [i n]))
        heads (filter (fn [s] (= (letters (text e)) (letters (apply str (if (seq (:subdivisions s)) (subjects/main-part s) (:heading s)) (map :text (:subdivisions s)))))) subjects)
        facts (fn [s [i n]]
                (let [f (:fragment s)]
                  (if (= :whole i)
                    (when (= n (:id s)) (cons [f :canon/subject-id n] (native f n)))
                    (let [order (if (zero? i) 0 (:order (nth (vec (:subdivisions s)) (dec i) nil)))]
                      (when (and order (= n (get (:element-ids s) order)))
                        (list* [f :canon/subject-element-id {:value/kind :structured :value/fields {:order order :id n}}]
                               ;; the number alone, as a part of it is judged
                               [f :canon/subject-element-id n] (native f n)))))))]
    (when (seq said)
      (if (some (fn [s] (every? #(seq (facts s %)) said)) heads)
        {:held (mapcat (fn [s] (mapcat #(facts s %) said)) heads)}
        {:errors (for [[_ n] said] {:predicate :canon/subject-id :value n :reason :authority-number})}))))

(defn- credited
  "The agents of `record` as its own fields give them: `{:name :dates :functions
   :numbers}`, `:functions` from what an output may say to the fact it is,
   `:numbers` to the facts, `:dates` the text and its native fact."
  [record]
  (let [frag   (fn [a] (some :fragment (model/evidence-of a)))
        live   (remove model/out-of-force? (:assertions record))
        tags   (into {} (map (juxt :id (comp :tag :locator))) (:fragments record))
        by-s   (group-by :subject live)
        by-f   (group-by frag live)
        fact   (juxt :subject :predicate :value)]
    (for [a live :when (and (= :canon/agent (:predicate a)) (string? (:value a)))
          :let [f    (frag a) own (by-s (:subject a))
                life (fn [b] (let [[ns n] ((juxt namespace name) (:predicate b)) [_ tag code] (re-matches #"f(\d{3})_([df])" n)]
                               (and tag (= tag (tags f))
                                    (case ns "intermarc" (and (= "d" code) (re-find #"^[17](0[0-3]|2[0-25-7])$" tag))
                                          "unimarc" (and (= "f" code) (re-find #"^7[02][0-2]$" tag)) "marc21" (and (= "d" code) (re-find #"^[17]00$" tag)) false))))]]
      {:name  (:value a)
       :dates (when f (when-let [b (first (filter life (by-f f)))] [(letters (:value b)) (fact b)]))
       :functions (into {} (for [b own :when (= :canon/relator (:predicate b)) :let [n (or (function-name (:value b)) (own-code (:value b)))] :when n] [n (fact b)]))
       ;; with the field's own subfield, read into the number
       :numbers   (into {} (for [b own :when (= :canon/agent-authority (:predicate b))]
                             [(plain-number (:value b)) (into #{(fact b)} (comp (filter #(and (= (:value b) (:value %)) (re-find #"_[03]$" (name (:predicate %))))) (map fact)) (when f (by-f f)))]))})))

(defn agent-details
  "What `output`, a MODS or a Dublin Core document, says of each agent beside its
   name, held against the field of `record` the agent was read from:
   `{:output :held :errors}`. `:held` are the facts it says, the dates of a life,
   the function no MARC relator is known for, the number of an authority record;
   `:output` is the document without them, for an audit that reads names; and
   `:errors` are the ones no agent of that name has."
  [to record output]
  (let [doc    (when (#{:dc :mods} to) (document output))
        agents (when doc (credited record))
        held   (atom #{}) errors (atom [])
        error! (fn [p v why] (swap! errors conj {:predicate p :value v :reason why}))
        check  (fn [nm dates functions numbers]
                 (let [fits (filter (fn [a] (and (= (unended (:name a)) (unended nm)) (or (nil? dates) (= (letters dates) (first (:dates a))))
                                                 (every? (:functions a) functions) (every? (:numbers a) numbers))) agents)]
                   (if (seq fits)
                     (do (doseq [a fits] (swap! held into (concat (when dates [(second (:dates a))]) (map (:functions a) functions) (mapcat (:numbers a) numbers)))) true)
                     (do (when dates (error! :canon/agent (str nm ", " dates) :life-dates))
                         (doseq [v functions] (error! :canon/relator (str nm ", " v) :function))
                         (doseq [v numbers] (error! :canon/agent-authority (str nm ", " v) :authority-number))
                         nil))))
        dated  (into {} (for [{nm :name [_ [_ _ v]] :dates} agents :when v] [(str (unended nm) " (" (letters v) ")") nm]))
        mods   (fn [e]
                 (let [kids  (filter map? (:content e))
                       life? (fn [k] (and (= "namePart" (local k)) (= "date" (get-in k [:attrs :type]))))
                       term  (fn [k] (when (= "role" (local k))
                                       (some (fn [t] (when (and (map? t) (= "roleTerm" (local t)))
                                                       (let [{:keys [type authority]} (:attrs t)]
                                                         (cond (and (= "text" type) (nil? authority)) (text t)
                                                               ;; a code, of the list it says it is of
                                                               (and (= "code" type) (#{"intermarc" "unimarc"} authority)) (str authority ":" (text t))))))
                                             (:content k))))
                       uri   (ark-number (get-in e [:attrs :valueURI]))
                       local-id (fn [k] (when (and (= "nameIdentifier" (local k)) (= "local" (get-in k [:attrs :type]))) (plain-number (text k))))
                       nm    (str/join " " (for [k kids :when (and (= "namePart" (local k)) (not (life? k)))] (text k)))
                       dates (some #(when (life? %) (text %)) kids) fs (remove #{"creator"} (keep term kids)) ns (distinct (concat (keep local-id kids) (when uri [uri])))]
                   (if (or dates (seq fs) (seq ns))
                     (do (check nm dates fs ns) (assoc (cond-> e uri (update :attrs dissoc :valueURI)) :content (remove #(and (map? %) (or (life? %) (when-let [t (term %)] (not= "creator" t)) (local-id %))) (:content e))))
                     e)))
        dc     (fn [e]
                 (let [v (text e) [_ nm dates] (re-matches #"(?s)(.*) \(([^()]*)\)" v)]
                   (if-let [own (when nm (dated (str (unended nm) " (" (letters dates) ")")))]
                     (do (check nm dates nil nil)
                         ;; the comma before a date has no date in parentheses after it
                         (when (re-find #",\s*$" nm) (error! :canon/agent v :dangling-mark))
                         (assoc e :content [own]))
                     e)))
        native (when doc
                 (let [live (remove model/out-of-force? (:assertions record))
                       ev   (fn [a] (into #{} (keep :fragment) (model/evidence-of a)))
                       of   (reduce (fn [m a] (if (= :canon/subject (:predicate a)) (update m (:subject a) (fnil into #{}) (ev a)) m)) {} live)]
                   (fn [f n] (for [a live :when (and (= n (:value a)) (re-find #"_3$" (name (:predicate a))) (some (of f #{}) (ev a)))] [(:subject a) (:predicate a) (:value a)]))))
        topics (when (= :mods to) (subjects/occurrences record))
        subject (fn [e]
                  (let [{facts :held wrong :errors :as r} (subject-numbers topics native e)
                        bare (fn [x] (if (and (map? x) (ark-number (get-in x [:attrs :valueURI]))) (update x :attrs dissoc :valueURI) x))]
                    (swap! held into facts)
                    (swap! errors into wrong)
                    (cond-> e r (-> bare (update :content (partial map bare))))))
        walk   (fn walk [e] (if-not (map? e) e
                                    (case (local e)
                                      ("modsCollection" "mods" "metadata") (update e :content (partial mapv walk))
                                      "name" (if (= :mods to) (mods e) e)
                                      ("subject" "genre") (if (= :mods to) (subject e) e)
                                      ("creator" "contributor") (if (= :dc to) (dc e) e)
                                      e)))
        out    (when doc (walk doc))]
    (if (or (seq @held) (seq @errors))
      {:output (xml/emit-str out) :held @held :errors @errors}
      {:output output :held #{} :errors []})))

(def ^:private contents-of-type
  "MODS's `typeOfResource` -> the content it says."
  {"text" :txt "cartographic" :cri "notated music" :ntm "sound recording-musical" :prm "sound recording-nonmusical" :spw "sound recording" :snd
   "still image" :sti "moving image" :tdi "three dimensional object" :tdf "software, multimedia" :software})

(defn content-name?
  "Whether `v` is the name of a content in that list."
  [v]
  (contains? contents-of-type v))

(defn content-names
  "The names MODS has for the contents `record` codes."
  [record]
  (let [ts (content/types record)] (for [[n t] contents-of-type :when (contains? ts t)] n)))

(defn- resource-type-errors
  "A MODS `typeOfResource` of a content the record does not code, and a content it
   codes that no such element says."
  [record output]
  (when-let [doc (document output)]
    (let [said  (into #{} (comp (filter #(= "typeOfResource" (local %))) (map #(contents-of-type (text %) :unknown))) (elements doc))
          coded (into #{} (filter (set (vals contents-of-type))) (content/types record))]
      (for [t (distinct (concat (remove coded said) (remove said coded)))] {:predicate :mods/type-of-resource :value t :reason :resource-type}))))

(defn- content-type-errors
  "A content `record` codes, and gives no designation of, that `output`, of `to`
   `:dc`, `:ntriples` or `:linked-art`, does not name."
  [to record output]
  (when (and (not (str/blank? output)) (every? #(empty? (statements/texts % :medium)) (statements/of-area record :title)))
    (let [said (case to
                 :dc         (into #{} (comp (filter #(= "type" (local %))) (map text)) (elements (document output)))
                 :ntriples   (into #{} (map second) (rdf-strings output))
                 :linked-art (into #{} (comp (mapcat #(tree-seq coll? seq %)) (filter map?) (keep #(get % "_label"))) (documents output)))]
      (for [n (content-names record) :when (not (said n))] {:predicate :canon/content :value n :reason :resource-type}))))

(defn- dc-type-errors
  "A `dc:type` of Dublin Core `output` that is the name of a content `record` does not
   code, and no form or designation of a medium it gives."
  [record output]
  (let [given (into (into #{} (map letters) (content-names record))
                    (map letters)
                    (concat (keep #(when (= :form (:relation %)) (:heading %)) (subjects/occurrences record))
                            (mapcat #(statements/texts % :medium) (statements/of-area record :title))))]
    (for [e (elements (document output)) :when (and (= "type" (local e)) (contents-of-type (text e)) (not (given (letters (text e)))))]
      {:predicate :canon/content :value (text e) :reason :resource-type})))

(defn errors
  "The errors (see the ns doc) of the `output` of `record` to `to`."
  [to record output]
  (concat
   (:errors (agent-details to record output))
   (when (and (= :marc21 to) (bnf? record)) (level-errors record output))
   (when (= :marc21 to) (time-errors record output))
   (when (= :dc to) (dc-type-errors record output))
   (when (= :mods to) (supplied-errors record output))
   (when (= :mods to) (language-errors output))
   (when (= :mods to) (resource-type-errors record output))
   (when (#{:dc :ntriples :linked-art} to) (content-type-errors to record output))
   (when (intermarc? record)
     (let [made  (into #{} (map letters) (made-titles record))
           made? (fn [t] (some #(str/starts-with? (letters t) %) made))]
       (when (seq made)
         (concat
          ;; another field may give a title that begins as the cataloguer's, or is
          ;; it: that one is written too then, in its brackets
          (for [ts [(titles to output)] :let [others (other-titles record) shown? (some (fn [[t said?]] (and said? (made? t))) ts)]
                [t said?] ts
                :when (and (made? t) (not said?) (not (and shown? (others (letters t)))))]
            {:predicate :canon/title :value t :reason :title-of-the-cataloguer})
          ;; what follows it is the cataloguer's too
          (when (#{:dc :marc21} to)
            (for [[t said?] (titles to output) :when (and said? (made? t) (seq (outside-brackets t)))]
              {:predicate :canon/title :value t :reason :title-of-the-cataloguer}))
          ;; the Work has that title too, and it is no transcription there
          (when (#{:ntriples :linked-art} to)
            (let [ts (case to :ntriples (map second (rdf-strings output)) :linked-art (identified output "Name"))]
              (when (and (some #(made (letters %)) ts) (not-any? #(and (str/starts-with? % "[") (some (fn [m] (str/starts-with? (letters %) m)) made)) ts))
                [{:predicate :canon/title :value (first (made-titles record)) :reason :title-of-the-cataloguer}])))))))
   (for [v (numbers to output) :when (no-number? v)]
     {:predicate :canon/identifier :value v :reason :no-number})))
