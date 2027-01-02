(ns palomar.plugins.content
  "What a MARC-family record says its resource is made of: text, notated
   music, a map, a still or a moving image, music, speech, another sound, an
   object, a program or data.

   It is read from the coded content type (INTERMARC 051 `$a`; UNIMARC 181
   `$c` and MARC 21 336 `$b`, whose `$2` is `rdacontent`), and only when the
   record codes none, from the leader's type of record (INTERMARC position
   22, UNIMARC and MARC 21 position 6). A leader that names a mixture (a kit,
   a mixed archive), or a performance, names no content here."
  (:require [clojure.string :as str]
            [palomar.model :as model]))

(def ^:private codes
  "A coded content type -> the content it names. `cop`, `cod` and the BnF's
   `mm9` (a multimedia program) are programs and data; `tct` and `tcm` are
   text and notated music for touch; `si3` is the BnF's three-dimensional
   still image."
  {"txt" :txt "tct" :txt "ntm" :ntm "tcm" :ntm "cri" :cri "crm" :cri "sti" :sti "si3" :sti "tci" :sti
   "tdi" :tdi "tdm" :tdi "prm" :prm "spw" :spw "snd" :snd "tdf" :tdf "tcf" :tdf
   "cop" :software "cod" :software "crd" :software "mm9" :software})

(def ^:private leader-types
  "Format -> the leader's position of the type of record, and the content
   each type names."
  {:intermarc [22 {\a :txt \t :txt \c :ntm \e :cri \g :snd \h :tdi \i :sti \o :tdf \s :software}]
   :unimarc   [6  {\a :txt \b :txt \c :ntm \d :ntm \e :cri \f :cri \g :tdi \i :spw \j :prm \k :sti \l :software \r :tdf}]
   :marc21    [6  {\a :txt \t :txt \c :ntm \d :ntm \e :cri \f :cri \g :tdi \i :spw \j :prm \k :sti \m :software \r :tdf}]})

(defn- format-of [record]
  (some #(#{:intermarc :unimarc :marc21} (some-> (:predicate %) namespace keyword)) (:assertions record)))

(defn- leader-char [record position]
  (let [l (some #(when (and (= "leader" (some-> (:predicate %) name)) (string? (:value %))) (:value %)) (:assertions record))]
    (when (and l position (< position (count l))) (nth l position))))

(defn- coded
  "The content types `record`, of format `fmt`, codes, in order."
  [fmt record]
  (if (= :intermarc fmt)
    (keep #(when (and (= :intermarc/f051_a (:predicate %)) (string? (:value %)) (not (model/out-of-force? %)))
             (codes (str/trim (:value %))))
          (:assertions record))
    (let [[tag code] ({:unimarc ["181" "c"] :marc21 ["336" "b"]} fmt)]
      (for [{{t :tag sfs :subfields} :locator} (:fragments record)
            :when (and (= tag t) (some #(= ["2" "rdacontent"] (update % 1 str/trim)) sfs))
            [c v] sfs :when (= code c)
            :let [k (codes (str/trim v))] :when k]
        k))))

(defn- still-projection?
  "Whether `record`, a MARC 21 record of a projected medium (type of record `g`),
   codes in its 008/33 that it is a filmstrip, slides or transparencies: images
   that do not move."
  [record]
  (boolean (some #(when (and (= :marc21/f008 (:predicate %)) (string? (:value %)) (< 33 (count (:value %))))
                    (#{\f \s \t} (nth (:value %) 33)))
                 (:assertions record))))

(defn leader-type
  "The content the leader's type of record names, or nil. A MARC 21 projected
   medium is moving images but what its 008 says is still (`still-projection?`)."
  [record]
  (when-let [[position types] (leader-types (format-of record))]
    (let [t (leader-char record position)]
      (if (and (= :marc21 (format-of record)) (= \g t) (still-projection? record))
        :sti
        (types t)))))

(defn manuscript?
  "Whether `record` says that its resource is a manuscript: one that was made,
   and not published. Its leader's type of record says it; an INTERMARC one of
   music (`c`) or of maps (`e`), which does not tell, by the form of its 009
   (position 1, `d`)."
  [record]
  (let [fmt (format-of record)
        ty  (leader-char record (first (leader-types fmt [0])))]
    (or (contains? ({:intermarc #{\t} :unimarc #{\b \d \f} :marc21 #{\d \f \t}} fmt #{}) ty)
        (boolean (and (= :intermarc fmt) (#{\c \e} ty)
                      (some #(and (= :intermarc/f009 (:predicate %)) (string? (:value %)) (< 1 (count (:value %)))
                                  (not (model/out-of-force? %)) (= \d (nth (:value %) 1)))
                            (:assertions record)))))))

(defn performance?
  "Whether `record` is an INTERMARC record of a performance (\"Spectacle\", type of
   record `v`): of an event, not of a publication."
  [record]
  (and (= :intermarc (format-of record)) (= \v (leader-char record 22))))

(declare types)

(def ^:private number-fields
  "The fields of the number a publisher or a book trade gives an edition."
  #{:intermarc/f020_a :intermarc/f028_a :intermarc/f038_a :unimarc/f010_a :unimarc/f071_a :unimarc/f073_a})

(defn- designated-object?
  "Whether the general material designation of `record` is \"Objet\"."
  [record]
  (boolean (some #(and (#{:intermarc/f243_d :intermarc/f245_d :unimarc/f200_b} (:predicate %)) (string? (:value %))
                       (re-matches #"(?iu)[\s\[]*objet[\s\].:/]*" (:value %)))
                 (:assertions record))))

(defn object?
  "Whether the resource of BnF `record` is a made thing, and no edition of a
   content: a three-dimensional form (`tdf`: a prop, a costume, a model, a
   medal), alone, or with the images and the text it bears when the record calls
   it an object (a painted fan), of a type of record for objects, which no
   edition number says was published in many copies."
  [record]
  (let [fmt (format-of record)]
    (boolean (and (contains? ({:intermarc #{\o \p} :unimarc #{\r}} fmt #{}) (leader-char record (first (leader-types fmt [nil]))))
                  (let [ts (types record)]
                    (or (= #{:tdf} ts) (and (contains? ts :tdf) (every? #{:tdf :sti :txt} ts) (designated-object? record))))
                  (not-any? #(number-fields (:predicate %)) (:assertions record))))))

(defn described-class
  "The CIDOC CRM class of what `record` describes when that is no publication, and
   so no Manifestation: a performance, an E7 Activity; a made thing, an E22
   Human-Made Object. Nil for any other."
  [record]
  (cond (performance? record) :crm/E7_Activity
        (object? record)      :crm/E22_Human-Made_Object))

(def ^:private names
  "Content -> its name, the value of MODS's `typeOfResource`."
  [[:txt "text"] [:cri "cartographic"] [:ntm "notated music"] [:prm "sound recording-musical"] [:spw "sound recording-nonmusical"] [:snd "sound recording"]
   [:sti "still image"] [:tdi "moving image"] [:tdf "three dimensional object"] [:software "software, multimedia"]])

(defn type-names
  "The names of the contents of `record`'s resource (`types`), by MODS's list."
  [record]
  (let [ts (types record)] (for [[t n] names :when (contains? ts t)] n)))

(defn types
  "The set of contents of `record`'s resource (see the ns doc), empty when it
   states none, nil for a record of no MARC-family format."
  [record]
  (when-let [fmt (format-of record)]
    (into #{} (or (seq (coded fmt record)) (keep identity [(leader-type record)])))))
