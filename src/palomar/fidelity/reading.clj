(ns palomar.fidelity.reading
  "Whether an output says of a value what its source field says of it, where that
   is said by the order of the field's subfields or by the words of the value: a
   subtitle is that of the title before it; a qualifier, of the number before it; a phrase names nobody, and
   a distributor is no publisher; the sign a title ends with is its own; a title is in brackets
   when its source has it so; a field says a thing once; a heading is whole.

   The source is read by its own fields and the output by its structure. The
   tables here are written from the formats' definitions, and call no exporter.
   Every error is `{:predicate :value :reason}`."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.xml :as rx]))

(defn- local [e] (some-> (:tag e) name))
(defn- elements [e] (when (map? e) (tree-seq map? #(filter map? (:content %)) e)))
(defn- text [e] (str/trim (apply str (filter string? (tree-seq map? :content e)))))
(defn- letters [s] (str/replace (str s) #"[^\p{L}\p{N}]" ""))
(defn- attribute [e k] (get-in e [:attrs k]))
(defn- subfields [e] (for [s (:content e) :when (and (map? s) (= "subfield" (local s)))] [(attribute s :code) (text s)]))

(defn- document [output] (when-not (str/blank? output) (try (rx/parse-str output) (catch Exception _ nil))))
(defn- documents [output] (for [l (str/split-lines (str output)) :when (not (str/blank? l))] (json/read-str l)))

(defn- source-format [record]
  (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record)))

(defn- fields [record] (for [{l :locator} (:fragments record) :when (and (:tag l) (:subfields l))] l))

;; --- a title and what follows it ------------------------------------------------

(def ^:private titles
  "Format -> the title fields that may give several titles -> the subfields of a
   title, and those of what is said of the title before it."
  (let [u [#{"a" "c" "d"} #{"e"}] v [#{"a"} #{"e"}]]
    {:unimarc   (into {"200" u} (map #(vector % v)) ["510" "512" "517" "518" "520" "540"])
     :intermarc {"245" [#{"a" "b" "c"} #{"e"}] "247" [#{"a" "b"} #{"e"}] "750" v "753" v}}))

(defn- titled
  "`[[title [what follows ..]] ..]` of the field at `locator`, as letters alone."
  [[title? after?] {:keys [subfields]}]
  (reduce (fn [acc [c v]]
            (let [l (letters v)]
              (cond (str/blank? l)               acc
                    (title? c)                   (conj acc [l []])
                    (and (after? c) (seq acc))   (update-in acc [(dec (count acc)) 1] conj l)
                    :else                        acc)))
          [] subfields))

(defn- title-texts
  "The texts by which `output` may give a title, each whole."
  [to output]
  (case to
    :dc         (for [e (elements (document output)) :when (= "title" (local e))] (text e))
    :mods       (for [e (elements (document output)) :when (= "titleInfo" (local e))] (str/join " " (map text (filter map? (:content e)))))
    :marc21     (for [e (elements (document output)) :when (#{"245" "246"} (attribute e :tag))]
                  (str/join " " (for [[c v] (subfields e) :when (#{"a" "b" "n" "p"} c)] v)))
    :ntriples   (for [[_ v] (re-seq #"(?m)^\S+ <[^>]*(?:P190_has_symbolic_content|R33_has_string)> \"((?:[^\"\\]|\\.)*)\"" output)] (str/replace v #"\\(.)" "$1"))
    :linked-art (for [d (documents output) k ["identified_by" "referred_to_by"] i (get d k) :when (string? (get i "content"))] (get i "content"))
    nil))

(defn- title-errors
  "The subtitles `output` gives with a title that is not the one its field gives
   them after."
  [fmt record to output]
  (let [fs    (for [l (fields record) :let [spec (get-in titles [fmt (:tag l)])] :when spec] (titled spec l))
        pairs (into #{} (for [f fs [t after] f s after] (str t s)))]
    (when (some #(< 1 (count %)) fs)
      (distinct
       (for [out (title-texts to output) :let [o (letters out)]
             f fs :when (< 1 (count f))
             [t own] f :when (and (< 2 (count t)) (str/starts-with? o t))
             [t2 after] f :when (and (not= t t2) (not (str/includes? o t2)))
             s after
             :when (and (< 2 (count s)) (str/includes? (subs o (count t)) s) (not-any? #(str/includes? % s) (cons t own)) (not (pairs (str t s))))]
         {:predicate :canon/title :value out :reason :subtitle-of-another})))))

;; --- a number and what it is the number of ----------------------------------------

(def ^:private numbers
  "Format -> number field -> the subfields of a number, right or wrong, and those
   that say what the number is of."
  {:unimarc   (assoc (zipmap ["010" "013" "073"] (repeat [#{"a" "z"} #{"b"}])) "071" [#{"a"} #{"c"}])
   :intermarc (assoc (zipmap ["020" "024" "038"] (repeat [#{"a" "z"} #{"b"}])) "028" [#{"a"} #{"b" "c" "t"}])})

(defn- digits [s] (str/replace (str s) #"(?i)[^\dX]" ""))

(defn- bound-after
  "`sfs` with the binding said after a wrong number put after the right one before
   it, where that one has none: it is the binding of the one book."
  [sfs]
  (let [bound? (fn [[c v]] (and (= "b" c) (re-matches #"(?i)(br|broché|rel|relié|cart|cartonné)\.?" (str/trim (str v)))))]
    (second
     (reduce (fn [[at out] [c _ :as sf]]
               (cond (= "a" c) [(inc (count out)) (conj out sf)]
                     (and at (bound? sf) (some #(= "z" (first %)) (drop at out)) (not-any? bound? (take-while #(= "b" (first %)) (drop at out))))
                     [at (into (conj (subvec out 0 at) sf) (subvec out at))]
                     :else [at (conj out sf)]))
             [nil []] sfs))))

(defn- qualified
  "`#{[number qualifier]}` of the fields of `record`: the digits of a number, and
   the letters of each word said after it, or, in a field that begins with
   one and ends with a number, before it; a binding as `bound-after` says."
  [fmt record]
  (into #{} (for [l (fields record) :let [[number? said?] (get-in numbers [fmt (:tag l)])] :when number?
                  :let [sfs (filter (fn [[c v]] (and (or (number? c) (said? c)) (not (str/blank? (str v))))) (:subfields l))
                        sfs (if (and (said? (ffirst sfs)) (number? (first (last sfs)))) (reverse sfs) (bound-after sfs))]
                  p (second (reduce (fn [[n acc] [c v]] (cond (number? c) [(digits v) acc] n [n (conj acc [n (letters v)])] :else [n acc])) [nil []] sfs))]
              p)))

(defn- numbered
  "`[[number [qualifier ..] kind wrong?] ..]` of `output`, the numbers it types."
  [to output]
  (case to
    :marc21 (for [e (elements (document output)) :when (and (= "datafield" (local e)) (#{"020" "024"} (attribute e :tag))) [c v] (subfields e) :when (#{"a" "z"} c)]
              [v (for [[c q] (subfields e) :when (= "q" c)] q) (when (= "020" (attribute e :tag)) :isbn) (= "z" c)])
    :mods   (for [e (elements (document output)) :when (and (= "identifier" (local e)) (#{"isbn" "ean" "ismn"} (attribute e :type)))]
              [(text e) (when-let [l (attribute e :displayLabel)] [l]) (keyword (attribute e :type)) (= "yes" (attribute e :invalid))])
    nil))

(defn- isbn-form? [v] (boolean (re-matches #"\d{9}[\dXx]|97[89]\d{10}" (str/replace (str v) #"(?i)^ISBN:?|[\s\p{Pd}]" ""))))

(defn- number-errors
  "The qualifiers `output` gives a number that its source gives another, and the
   numbers it gives as an ISBN that have not the form of one."
  [fmt record to output]
  (let [said (qualified fmt record)]
    (distinct
     (for [[v qs kind wrong?] (numbered to output)
           e (concat (for [q qs w (str/split q #", ") :when (and (seq (letters w)) (not (some (fn [[n t]] (and (= n (digits v)) (str/includes? t (letters w)))) said)))]
                       {:predicate :canon/identifier :value (str v " (" w ")") :reason :qualifier-of-another})
                     (when (and (= :isbn kind) (not wrong?) (not (isbn-form? v)) (not (re-find #"[()]" v)))
                       [{:predicate :canon/identifier :value v :reason :no-isbn}]))]
       e))))

;; --- who a phrase names ------------------------------------------------------------

(def ^:private phrase
  "What opens a statement that words a function or a relation: no name begins so."
  #"(?u)impr?\..*|[Ii]mpr?\. d[eu]s? .*|(?i:typis |literis |t[iy]p\. |apud |impensis |sumptibus |sumtibus |excud|chez |par |per |por |distribu(?:é|ted) |diffusé |se vend|l['’]auteur$|l['’]artiste$|the author$).*|(?:to|for|by|pour) .*")

(def ^:private distributes
  "What opens, or stands in brackets after, the name of a distributor."
  #"(?iu)[\[(\s]*(?:distrib(?:\.|ué |uted )|diff\. ).*|[^\[(]+[\[(](?:distrib|diff)\.?[\])]+")

(defn- actors
  "The names of those who did something, in a graph or in Linked Art."
  [to output]
  (case to
    :ntriples   (let [hits  (fn [re] (re-seq re output))
                      actor (into #{} (map second) (hits #"(?m)^\S+ <[^>]*P14_carried_out_by> (\S+) \."))
                      names (into #{} (for [[_ s n] (hits #"(?m)^(\S+) <[^>]*P1_is_identified_by> (\S+) \.") :when (actor s)] n))]
                  (for [[_ s v] (hits #"(?m)^(\S+) <[^>]*P190_has_symbolic_content> \"((?:[^\"\\]|\\.)*)\"") :when (or (names s) (actor s))] (str/replace v #"\\(.)" "$1")))
    :linked-art (for [d (documents output) m (tree-seq coll? seq d) :when (map? m) a (get m "carried_out_by") :when (get a "_label")] (get a "_label"))
    nil))

(defn- places
  "The names of the places where something was done, in a graph or in Linked Art."
  [to output]
  (case to
    :ntriples   (let [hits  (fn [re] (re-seq re output))
                      place (into #{} (map second) (hits #"(?m)^\S+ <[^>]*P7_took_place_at> (\S+) \."))
                      names (into #{} (for [[_ s n] (hits #"(?m)^(\S+) <[^>]*P1_is_identified_by> (\S+) \.") :when (place s)] n))]
                  (for [[_ s v] (hits #"(?m)^(\S+) <[^>]*P190_has_symbolic_content> \"((?:[^\"\\]|\\.)*)\"") :when (names s)] (str/replace v #"\\(.)" "$1")))
    :linked-art (for [d (documents output) m (tree-seq coll? seq d) :when (map? m) p (get m "took_place_at") :when (get p "_label")] (get p "_label"))
    nil))

(defn- publishers
  "The names MARC 21 or MODS `output` gives under the event of a publication."
  [to output]
  (case to
    :marc21 (for [e (elements (document output)) :when (and (= "264" (attribute e :tag)) (= "1" (attribute e :ind2))) [c v] (subfields e) :when (= "b" c)] v)
    :mods   (for [e (elements (document output)) :when (and (= "originInfo" (local e)) (= "publication" (attribute e :eventType))) k (:content e) :when (and (map? k) (= "publisher" (local k)))] (text k))
    nil))

(defn- name-errors
  "The phrases `output` gives as the name of someone who did something, and the
   distributors it gives as publishers."
  [to output]
  (distinct
   (concat (for [n (actors to output) :when (re-matches phrase n)] {:predicate :crm/P14_carried_out_by :value n :reason :no-name})
           (for [n (places to output) :when (re-find #"\s:\s|\b(?:1\d|20)\d\d\b" n)] {:predicate :crm/P7_took_place_at :value n :reason :no-name})
           (for [n (publishers to output) :when (re-matches distributes n)] {:predicate :canon/statement-part :value n :reason :distributor}))))

;; --- the sign a value ends with -----------------------------------------------------

(defn- strings
  "Every text `output` gives."
  [to output]
  (case to
    (:dc :mods :marc21) (map text (elements (document output)))
    :linked-art         (for [d (documents output) m (tree-seq coll? seq d) :when (map? m) k ["content" "_label"] :let [v (get m k)] :when (string? v)] v)
    :ntriples           (for [[_ v] (re-seq #" \"((?:[^\"\\]|\\.)*)\"(?:@\S+|\^\^\S+)? \.(?=\n|$)" output)] (str/replace v #"\\(.)" "$1"))
    nil))

(defn- sign-errors
  "The titles of `record` that end with a sign of their own (`Dokeo +`, `C #`) that
   `output` gives without it, and nowhere with it."
  [record to output]
  (let [flat  (fn [s] (str/replace (str s) #"\s+" ""))
        whole (distinct (for [l (fields record) :when (re-matches #"[1245]\d\d" (str (:tag l))) [c v] (:subfields l)
                              :when (and (re-matches #"[abti]" c) (re-find #"[\p{L}\p{N}]\s*[+#]+\s*$" (str v)) (not (re-matches #"3\d\d|280|215|300" (str (:tag l)))))]
                          v))]
    (when (seq whole)
      (let [out (delay (distinct (map flat (strings to output))))]
        (for [v whole :let [f (flat v) bare (str/replace f #"[+#]+$" "")]
              :when (and (some #(or (= % bare) (re-find (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote bare) "[:;./=,]")) %)) @out)
                         (not-any? #(str/includes? % f) @out))]
          {:predicate :canon/statement-part :value v :reason :sign-dropped})))))

(defn- bracket-errors
  "The transcribed titles of `record` that a graph or Linked Art gives in brackets,
   which say that the cataloguer made them."
  [record to output]
  (when (#{:ntriples :linked-art} to)
    (let [own (into #{} (for [l (fields record) :when (#{"200" "245"} (:tag l)) [c v] (:subfields l) :when (and (= "a" c) (not (str/includes? (str v) "[")))] (letters v)))]
      (distinct (for [t (title-texts to output) :when (and (re-matches #"(?s)\[[^\[\]]*\].*" t) (own (letters (re-find #"^\[[^\]]*\]" t))))]
                  {:predicate :canon/title :value t :reason :supplied-title})))))

(defn- times [s part] (count (re-seq (re-pattern (java.util.regex.Pattern/quote part)) s)))

(defn- repetition-errors
  "What `output` says more often in one value than the note of `record` it is read from."
  [record to output]
  (let [notes (for [l (fields record) :when (and (re-matches #"3\d\d" (str (:tag l))) (< 1 (count (:subfields l))))]
                (map (comp letters second) (:subfields l)))]
    (when (seq notes)
      (let [out (delay (map letters (strings to output)))]
        (distinct
         (for [n notes :let [whole (str/join n) lead (first n)] part (distinct n) :when (< 9 (count part))
               :let [said (times whole part)] o @out
               :when (and (str/includes? o lead) (< said (times o part)) (< (count o) (* 2 (count whole))))]
           {:predicate :canon/note :value part :reason :said-twice}))))))

(defn- heading-errors
  "The headings of the INTERMARC `record` `output` gives without a part of them."
  [fmt record to output]
  (when (= :intermarc fmt)
    (let [cut (for [l (fields record) :when (re-matches #"60[678]|6[12][0-9]|649" (str (:tag l)))
                    :let [part (fn [cs] (for [[c v] (:subfields l) :when (and (cs c) (not (str/starts-with? (str v) "+*")) (not (str/starts-with? (str v) ":")))] (letters v)))
                          head (str/join (part #{"a"}))
                          ;; `$yy` says where the place of a `$y` is, and is none of a heading with none
                          place? (some #(= "y" (first %)) (:subfields l))
                          more (remove str/blank? (part (cond-> #{"b" "x" "y" "g"} place? (conj "yy"))))]
                    :when (and (seq more) (not (str/blank? head)))]
                [head more])]
      (when (seq cut)
        (let [out (delay (map letters (strings to output)))]
          (distinct
           (for [[head more] cut :when (some #(str/starts-with? % head) @out) m more
                 :when (not-any? #(and (str/starts-with? % head) (str/includes? % m)) @out)]
             {:predicate :canon/subject :value (str head " " m) :reason :heading-cut})))))))

(defn- address-errors
  "An 856 `$u`, or the `url` of a MODS location, that is no URI."
  [to output]
  (for [e (when (#{:marc21 :mods} to) (elements (document output)))
        v (case to
            :marc21 (when (= "856" (attribute e :tag)) (for [s (:content e) :when (and (map? s) (= "u" (attribute s :code)))] (str/join (filter string? (:content s)))))
            :mods   (when (= "url" (name (:tag e))) [(str/join (filter string? (:content e)))]))
        :when (not (re-find #"^[A-Za-z][A-Za-z0-9+.\-]*:\S" (str/trim v)))]
    {:predicate :canon/digital-object :value v :reason :no-address}))

(defn errors
  "The errors (see the ns doc) of the `output` of `record` to `to`: of a record of
   the BnF's formats."
  [to record output]
  (when-let [fmt (#{:unimarc :intermarc} (source-format record))]
    (when-not (str/blank? output)
      (concat (title-errors fmt record to output)
              (number-errors fmt record to output)
              (name-errors to output)
              (address-errors to output)
              (bracket-errors record to output)
              (repetition-errors record to output)
              (heading-errors fmt record to output)
              (sign-errors record to output)))))
