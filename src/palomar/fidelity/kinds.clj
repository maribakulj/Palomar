(ns palomar.fidelity.kinds
  "Whether an output says what kind of thing each value is, as its source does: a thesis
   note is one, a congress is no corporate body, a title in its own script is no
   translation, a review is no summary, a year a map was surveyed is not one it was
   drawn, and what a property of Linked Art leads to is of the class it asks for.

   Like `palomar.fidelity.reading`: the source is read by its own fields, the output by
   its structure, the tables are written from the formats' definitions, and no exporter is
   called. Every error is `{:predicate :value :reason}`."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.fidelity.wording :as wording]
            [palomar.model :as model]
            [palomar.xml :as rx]))

(defn- local [e] (some-> (:tag e) name))
(defn- kids [e] (filter map? (:content e)))
(defn- elements [e] (when (map? e) (tree-seq map? kids e)))
(defn- attribute [e k] (get-in e [:attrs k]))
(defn- text [e] (str/trim (apply str (filter string? (tree-seq map? :content e)))))
(defn- letters [s] (str/replace (str s) #"[^\p{L}\p{N}]" ""))
(defn- subfields [e] (for [s (:content e) :when (and (map? s) (= "subfield" (local s)))] [(attribute s :code) (text s)]))
(defn- document [output] (when-not (str/blank? output) (try (rx/parse-str output) (catch Exception _ nil))))

(defn- source-format [record]
  (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record)))

(defn- fields [record] (for [{l :locator} (:fragments record) :when (and (:tag l) (:subfields l))] l))

(defn- valued
  "The letters of the `codes` of the fields of `record` whose tag is one of `tags`."
  [record tags codes]
  (into #{} (comp (filter #(contains? tags (:tag %))) (mapcat :subfields) (filter #(contains? codes (first %))) (map (comp letters second)) (remove empty?)) (fields record)))

;; --- notes -------------------------------------------------------------------------

(defn- note-kind
  "`[kind]` of the note MODS element `e` gives, under its `parent`; nil when it is no note, or
   is the responsibility of a title."
  [parent e]
  (case (local e)
    "abstract"        [:abstract]
    "tableOfContents" [:contents]
    "targetAudience"  [:audience]
    "frequency"       [:frequency]
    "accessCondition" (when (= "restriction on access" (attribute e :type)) [:access])
    "note"            (if (= "copyInformation" (local parent))
                        [:holding]
                        (when (not= "statement of responsibility" (attribute e :type))
                          [({"thesis" :thesis "performers" :credits "creation/production credits" :production-credits "bibliography" :bibliography
                             "system details" :system-requirements} (attribute e :type))]))
    nil))

(defn- note-errors
  "The notes the MODS `output` of `record` gives as of another kind than the record's: an
   element for a summary that holds a general note, a general note that is a summary."
  [record output]
  (let [by   (group-by :subject (filter model/in-force? (:assertions record)))
        said (reduce (fn [m [_ as]]
                       (let [kind (some #(when (= :canon/note-kind (:predicate %)) (:value %)) as)]
                         (reduce #(update %1 (letters (:value %2)) (fnil conj #{}) kind) m (filter #(and (= :canon/note (:predicate %)) (string? (:value %))) as))))
                     {} by)]
    (for [p (elements (document output)) e (kids p) :let [k (note-kind p e)] :when k
          :let [kinds (said (letters (text e)))]
          :when (and kinds (not (contains? kinds (first k))))]
      {:predicate :canon/note-kind :value (text e) :reason :kind-of-note})))

(def ^:private reviews
  "Format -> the field of what a critic says of the resource."
  {:unimarc "329" :intermarc "833"})

(defn- review-errors
  "The summaries `output` gives as reviews, and the reviews it gives as summaries: the first
   indicator of a MARC 21 520 (1, a review), and the label of a MODS abstract."
  [fmt record to output]
  (let [tag     (reviews fmt)
        review  (valued record #{tag} #{"a"})
        other   (valued record (into #{} (comp (map :tag) (remove #{tag})) (fields record)) #{"a"})]
    (for [e (elements (document output))
          :let [[v review?] (case to
                              :marc21 (when (= "520" (attribute e :tag)) [(some (fn [[c v]] (when (= "a" c) v)) (subfields e)) (= "1" (attribute e :ind1))])
                              :mods   (when (= "abstract" (local e)) [(text e) (= "Review" (attribute e :displayLabel))])
                              nil)
                l (letters v)]
          :when (and v (seq l) (if review? (not (review l)) (and (review l) (not (other l)))))]
      {:predicate :canon/note-kind :value v :reason :review})))

(def ^:private surveys
  "What the BnF says was done the year a letter of a map's 044 stands before."
  [["Lever topographique" "a" "a"] ["Minute" "b" "a"] ["Dessin cartographique" "b" "b"]
   ["Photographie aérienne verticale" "a" "c"] ["Lever photogrammétrique ou stéréographique" "a" "d"]])

(defn- survey-errors
  "The years `output` says a map was surveyed or drawn that no 044 of INTERMARC `record` says so."
  [record output]
  (let [said (into #{} (for [{:keys [tag subfields]} (fields record) :when (= "044" tag) [c v] subfields [_ l y] (re-seq #"([a-z])(\d{4})" (str v))] [c l y]))]
    (when (seq said)
      (let [output (str/replace output #"\\u([0-9a-fA-F]{4})" #(str (char (Integer/parseInt (second %) 16))))]
        (distinct
         (for [[w c l] surveys [v y] (re-seq (re-pattern (str w " : (\\d{4})")) output) :when (not (said [c l y]))]
           {:predicate :canon/note :value v :reason :survey}))))))

;; --- names and titles ------------------------------------------------------------------

(defn- name-types
  "The MODS types of a name that the field `l` of format `fmt` may hold, or nil when it holds
   none or does not say."
  [fmt {:keys [tag ind1 subfields]}]
  (let [has (into #{} (map first) subfields)]
    (case fmt
      :unimarc   (condp re-matches tag
                   #"70\d" #{"personal" "family"}
                   #"71[0-3]" (cond (and (has "d") (some has ["e" "f"]) (not (has "b"))) #{"conference"}
                                     ;; no first indicator tells them apart in the BnF's
                                    (some has ["d" "e" "f"])                                              #{"corporate" "conference"}
                                    :else                                                                 #{"corporate"})
                   #"72\d" #{"family"}
                   nil)
      :intermarc (condp re-matches tag
                   #"[17]00|70[1-3]" #{"personal" "family"}
                   ;; a 711 is a body that performs, as a 701 is a person
                   #"[17]1[0-3]"     (if (some has ["d" "i"]) #{"corporate" "conference"} #{"corporate"})
                   nil)
      :marc21    (condp re-matches tag
                   #"[17]00" (if (= "3" (str ind1)) #{"family"} #{"personal"})
                   #"[17]10" (if (some has ["n" "d" "c"]) #{"corporate" "conference"} #{"corporate"})
                   #"[17]11" #{"conference"}
                   nil))))

(defn- name-errors
  "The names of the MODS `output` of a type that no field of `record` which holds the name says."
  [fmt record output]
  (let [named (for [l (fields record) :let [types (name-types fmt l) a (letters (some (fn [[c v]] (when (= "a" c) v)) (:subfields l)))] :when (and types (< 2 (count a)))]
                [a types])]
    (for [m (elements (document output)) :when (= "mods" (local m))
          e (kids m) :let [type (attribute e :type)] :when (and (= "name" (local e)) type)
          :let [n      (letters (str/join " " (map text (remove #(attribute % :type) (filter #(= "namePart" (local %)) (kids e))))))
                hold   (filter #(str/starts-with? n (first %)) named)
                most   (when (seq hold) (apply max (map (comp count first) hold)))
                types  (into #{} (comp (filter #(= most (count (first %)))) (mapcat second)) hold)]
          :when (and (seq types) (not (types type)))]
      {:predicate :canon/agent :value (str (text e) " (" type ")") :reason :type-of-name})))

(defn- main-errors
  "The names of those of the main responsibility of `record` that its Dublin Core `output` gives
   as contributors: the BnF's main headings, and the bodies that drew a map none heads,
   which are its UNIMARC 710 and 711 of function 180. One whose function is presumed or
   alleged is none (`wording/function-name`)."
  [fmt record output]
  (let [fs    (fields record)
        of    (fn [l c] (into #{} (for [[k v] (:subfields l) :when (= c k)] (str/trim (str v)))))
        heads (if (= :unimarc fmt) #{"700" "710" "720"} #{"100" "110"})
        sure? (fn [l] (not-any? #(re-find #"(?i)présum|prétend" (str (wording/function-name (str (name fmt) ":" %)))) (of l "4")))
        drawn (if (= :unimarc fmt) ["710" "711" "180"] ["710" "710" "0150"])
        maps? (if (= :unimarc fmt)
                (some #(and (= "710" (:tag %)) ((of % "4") "180")) fs)
                (not-any? #(heads (:tag %)) fs))
        main  (for [l fs :when (or (heads (:tag l)) (and maps? ((set (take 2 drawn)) (:tag l)) ((of l "4") (peek drawn))))
                    :when (sure? l)
                    :let [a (letters (first (of l "a")))] :when (< 2 (count a))]
                a)
        es    (elements (document output))
        named (fn [n] (for [e es :when (= n (local e))] (letters (text e))))
        makes (named "creator")]
    (distinct
     (for [e es :when (= "contributor" (local e))
           :let [n (letters (text e))]
           :when (and (some #(str/starts-with? n %) main) (not-any? #(str/starts-with? % n) makes)
                      ;; the same name may head another field, of a further function
                      (not-any? (fn [a] (some #(str/starts-with? % a) makes)) (filter #(str/starts-with? n %) main)))]
       {:predicate :canon/role :value (text e) :reason :main-responsibility}))))

(defn- own-titles
  "The letters of the titles of `record` in its own fields of the title, and of those it gives
   anywhere else or as parallel ones."
  [fmt record]
  (let [tag (if (= :unimarc fmt) "200" "245")]
    [(valued record #{tag} #{"a"})
     (into (valued record (into #{} (comp (map :tag) (remove #{tag})) (fields record)) #{"a" "b" "d" "t"}) (valued record #{tag} #{"d"}))]))

(defn- title-errors
  "The titles proper of `record`, in whatever script, that the MODS `output` gives as
   translated, abbreviated or alternative ones."
  [fmt record output]
  (let [[own other] (own-titles fmt record)]
    (for [m (elements (document output)) :when (= "mods" (local m))
          e (kids m) :when (and (= "titleInfo" (local e)) (#{"translated" "abbreviated" "alternative"} (attribute e :type)))
          :let [v (some #(when (= "title" (local %)) (text %)) (kids e)) l (letters v)]
          :when (and (own l) (not (other l)))]
      {:predicate :canon/title :value v :reason :type-of-title})))

(defn- linkage-errors
  "The `$6` of the 880s of the MARC 21 `output` of a record of the BnF's that link to no field:
   an 880 of `245-01` stands for the 245 whose own `$6` is `880-01`; one of `245-00`, which
   stands alone, for a title proper of the source, as `245` says."
  [fmt record output]
  (let [fs    (for [e (elements (document output)) :when (= "datafield" (local e))] [(attribute e :tag) (subfields e)])
        links (into #{} (for [[tag sfs] fs [c v] sfs :when (= "6" c)] [tag (second (re-matches #"(\d{3}-\d\d).*" v))]))
        [own other] (own-titles fmt record)]
    (for [[tag sfs] fs :when (= "880" tag)
          [c v] sfs :when (= "6" c)
          :let [[_ to n] (re-matches #"(\d{3})-(\d\d).*" v)
                a        (letters (some (fn [[c v]] (when (= "a" c) v)) sfs))]
          :when (cond (nil? to)  true
                      (= "00" n) (and (own a) (not (other a)) (not= "245" to))
                      :else      (not (links [to (str "880-" n)])))]
      {:predicate :marc21/f880_6 :value v :reason :linkage})))

(defn- heading-list-errors
  "The subjects of the MARC 21 or MODS `output` of INTERMARC `record` given as RAMEAU's, of a
   field whose own `$2` names another list."
  [record to output]
  (let [fs    (for [l (fields record) :when (re-matches #"6\d\d" (:tag l))
                    :let [of (fn [c] (some (fn [[k v]] (when (= c k) v)) (:subfields l))) a (letters (of "a"))] :when (seq a)]
                [a (some-> (of "2") (.toLowerCase java.util.Locale/ROOT))])
        other (into #{} (for [[a l] fs :when (and l (not (#{"rameau" "ram"} l)))] a))
        own   (into #{} (for [[a l] fs :when (or (nil? l) (#{"rameau" "ram"} l))] a))]
    (when (seq other)
      (for [e (elements (document output))
            :let [v (case to
                      :marc21 (when (and (re-matches #"6\d\d" (str (attribute e :tag))) (some #{["2" "ram"]} (subfields e))) (some (fn [[c v]] (when (= "a" c) v)) (subfields e)))
                      :mods   (when (and (= "subject" (local e)) (= "rameau" (attribute e :authority))) (text (first (kids e))))
                      nil)
                  l (letters v)]
            :when (and v (other l) (not-any? #(str/starts-with? l %) own))]
        {:predicate :canon/subject-scheme :value v :reason :list-of-another}))))

(def ^:private sounds
  "The contents of a field 051 that are of sound."
  #{"prm" "spw" "snd"})

(defn- number-type-errors
  "The numbers the MARC 21 `output` of INTERMARC `record` gives as those of a sound
   recording (028, first indicator 0) where its source has no sound: neither its leader nor
   a 051 says so."
  [record output]
  (let [fs    (fields record)
        sound (or (= \g (get (str (some #(when (= :intermarc/leader (:predicate %)) (:value %)) (:assertions record))) 22))
                  (some sounds (for [l fs :when (= "051" (:tag l)) [c v] (:subfields l) :when (= "a" c)] (str/trim (str v)))))
        said  (some #(= "051" (:tag %)) fs)]
    (when (and said (not sound))
      (for [e (elements (document output)) :when (and (= "028" (attribute e :tag)) (= "0" (attribute e :ind1)))]
        {:predicate :marc21/f028_ind1 :value "0" :reason :kind-of-number}))))

(defn- tracing-errors
  "The series statements of the MARC 21 `output` that say they have no added entry
   (490, first indicator 0) though an 830 of their number has a title that begins with theirs."
  [output]
  (let [of (fn [e c] (letters (some (fn [[k v]] (when (= c k) v)) (subfields e))))
        es (elements (document output))
        entries (for [e es :when (= "830" (attribute e :tag))] [(of e "a") (of e "v")])]
    (for [e es :when (and (= "490" (attribute e :tag)) (= "0" (attribute e :ind1)))
          :let [v (of e "v")
                a (letters (some->> (some (fn [[k v]] (when (= "a" k) v)) (subfields e)) (re-find #"^[^/.:;]*")))]
          :when (and (seq a) (seq v) (some (fn [[t n]] (and (= v n) (str/starts-with? t a))) entries))]
      {:predicate :marc21/f490_ind1 :value "0" :reason :traced})))

(def ^:private codes (delay (edn/read-string (slurp (io/resource "palomar/vocab/loc/marc-codes.edn")))))

(defn- genre-list-errors
  "The sources of a 655 in the MARC 21 `output` of a record of the BnF's that are lists of
   classifications: bd655 `$2` takes a list of genres, or one of subject headings."
  [output]
  (for [e (elements (document output)) :when (= "655" (attribute e :tag))
        [c v] (subfields e) :when (and (= "2" c) (contains? (:class-sources @codes) v))]
    {:predicate :canon/subject-scheme :value v :reason :no-list-of-genres}))

;; --- Linked Art -----------------------------------------------------------------------

(def ^:private ranges
  "Property of Linked Art -> the classes of what it leads to (linked.art/api, the model's
   own pages)."
  {"produced_by" #{"Production"} "created_by" #{"Creation"} "destroyed_by" #{"Destruction"} "modified_by" #{"Modification"} "encountered_by" #{"Encounter"}
   "used_for" #{"Activity" "Exhibition"} "carried_out_by" #{"Person" "Group"} "took_place_at" #{"Place"} "timespan" #{"TimeSpan"}
   "language" #{"Language"} "classified_as" #{"Type" "Language" "Material" "Currency" "MeasurementUnit"} "identified_by" #{"Name" "Identifier"} "referred_to_by" #{"LinguisticObject"}
   "born" #{"Birth"} "died" #{"Death"} "formed_by" #{"Formation"} "dissolved_by" #{"Dissolution"}
   "made_of" #{"Material"} "dimension" #{"Dimension"} "unit" #{"MeasurementUnit" "Currency"} "digitally_carried_by" #{"DigitalObject"}})

(def ^:private relationships
  "The properties of the Linked Art context that an `assigned_property` may name of a
   resource."
  #{"about" "conceptually_part_of" "part_of" "member_of" "carried_out_by" "created_by" "produced_by" "influenced_by" "referred_to_by" "subject_of"
    "classified_as" "identified_by" "made_of" "represents" "shows" "used_for"})

(defn- range-errors
  "What the Linked Art `output` leads to by a property that asks for another class."
  [output]
  (distinct
   (for [l (str/split-lines output) :when (not (str/blank? l))
         m (tree-seq coll? seq (json/read-str l)) :when (map? m)
         [p v] m :let [classes (ranges p)] :when classes
         x (if (sequential? v) v [v]) :when (and (map? x) (get x "type") (not (classes (get x "type"))))]
     {:predicate (keyword "linked-art" p) :value (get x "type") :reason :class})))

(defn- relationship-errors
  "The `assigned_property` of the Linked Art `output` that is no property of it."
  [output]
  (distinct
   (for [l (str/split-lines output) :when (not (str/blank? l))
         m (tree-seq coll? seq (json/read-str l)) :when (map? m)
         :let [p (get m "assigned_property")] :when (and p (not (relationships p)))]
     {:predicate :linked-art/assigned_property :value p :reason :no-relationship})))

(defn- entry-errors
  "The uniform titles that the MARC 21 `output` gives as that of the work of a main entry
   (240) where no name is that entry (100, 110, 111): it is the entry itself (130)."
  [output]
  (let [tags (into #{} (map #(attribute % :tag)) (elements (document output)))]
    (when (and (tags "240") (not-any? tags ["100" "110" "111"])) [{:predicate :marc21/f240 :value "240" :reason :main-entry}])))

(defn- address-errors
  "The addresses of a digital object that the Linked Art `output` gives, and that are no URI."
  [output]
  (distinct
   (for [l (str/split-lines output) :when (not (str/blank? l))
         m (tree-seq coll? seq (json/read-str l)) :when (map? m)
         a (get m "access_point") :let [id (get a "id")] :when (not (re-find #"^[A-Za-z][A-Za-z0-9+.-]*:\S" (str id)))]
     {:predicate :linked-art/access_point :value id :reason :no-uri})))

(defn- object-errors
  "The class the Linked Art `output` gives to the resource of an INTERMARC `record` of objects
   (leader, position 22) that its title field calls `Objet`, when it is not that of a made
   thing and no number says that it was published."
  [record output]
  (let [ls (fields record)
        ty (some (fn [a] (when (and (= :intermarc/leader (:predicate a)) (< 22 (count (str (:value a))))) (nth (:value a) 22))) (:assertions record))]
    (when (and (#{\o \p} ty)
               (some (fn [l] (and (#{"243" "245"} (:tag l)) (some (fn [[c v]] (and (= "d" c) (re-matches #"(?iu)objet" (str/trim (str v))))) (:subfields l)))) ls)
               (some (fn [l] (and (= "051" (:tag l)) (some (fn [[c v]] (and (= "a" c) (= "tdf" (str/trim (str v))))) (:subfields l)))) ls)
               (not-any? #(#{"020" "028" "038"} (:tag %)) ls))
      (for [l (str/split-lines output) :when (not (str/blank? l))
            :let [t (get (json/read-str l) "type")] :when (#{"LinguisticObject" "VisualItem" "PropositionalObject" "DigitalObject"} t)]
        {:predicate :rdf/type :value t :reason :made-thing}))))

(defn- repeated
  "The members of `xs` that are there twice."
  [xs]
  (for [[x n] (frequencies xs) :when (< 1 n)] x))

(defn- repetition-errors
  "The elements the `output` `to` says twice in the same words: the children of its
   records, the instruments of a 048 apart, and the statements and events of a document
   of Linked Art (ADR 0313)."
  [to output]
  (if (= :linked-art to)
    (for [l (str/split-lines output) :when (not (str/blank? l))
          :let [d (json/read-str l)]
          p ["referred_to_by" "used_for"] x (repeated (get d p))]
      {:predicate (keyword "linked-art" p) :value (or (get x "content") (get x "_label")) :reason :twice})
    (for [e (elements (document output)) :when (#{"metadata" "mods" "record"} (name (:tag e)))
          x (repeated (remove #(or (string? %) (= "048" (attribute % :tag))) (:content e)))]
      {:predicate (keyword (name to) (name (:tag x))) :value (str/join " " (remove str/blank? (map str (filter string? (tree-seq :content :content x))))) :reason :twice})))

(defn errors
  "The errors (see the ns doc) of the `output` of `record` to `to`: of its classes whatever the
   source, and of its kinds when the source is of a MARC format."
  [to record output]
  (when-not (str/blank? output)
    (let [fmt (source-format record) bnf? (#{:unimarc :intermarc} fmt)]
      (concat
       (when (#{:dc :mods :marc21 :linked-art} to) (repetition-errors to output))
       (when (= :linked-art to) (concat (range-errors output) (relationship-errors output) (address-errors output)))
       (when (and fmt (= :mods to))
         (concat (note-errors record output) (name-errors fmt record output) (title-errors fmt record output)))
       (when (and bnf? (#{:marc21 :mods} to)) (review-errors fmt record to output))
       (when (and bnf? (= :marc21 to)) (concat (linkage-errors fmt record output) (genre-list-errors output) (tracing-errors output) (entry-errors output) (when (= :intermarc fmt) (number-type-errors record output))))
       (when (and bnf? (= :dc to)) (main-errors fmt record output))
       (when (and (= :intermarc fmt) (= :linked-art to)) (object-errors record output))
       (when (= :intermarc fmt) (concat (survey-errors record output) (heading-list-errors record to output)))))))
