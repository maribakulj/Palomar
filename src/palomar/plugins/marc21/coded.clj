(ns palomar.plugins.marc21.coded
  "The coded data of a MARC 21 record: its type and level (Leader/06, 07),
   its 008, its languages (041) and its countries (044), from what a MARC 21,
   UNIMARC or INTERMARC source codes (ADR 0195, 0196).

   Nothing here is guessed. A type no source code tells is nil, and no record
   is written; a position of the 008 the source does not state holds the fill
   character `|`, which MARC 21 defines as \"no attempt to code\", or, for the
   date entered on file, where a fill is not allowed, blanks."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.content :as content]
            [palomar.plugins.marc21.fields :as f :refer [field piece]]
            [palomar.plugins.statements :as statements]
            [palomar.text :as text]))

(def ^:private codes
  "The LoC's code lists (`resources/palomar/vocab/loc/marc-codes.edn`)."
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/loc/marc-codes.edn")))))

;; --- the source of a term -----------------------------------------------------

(def ^:private term-names
  "The name of a list of terms, in lower case, as a UNIMARC or INTERMARC source
   gives it -> its code: the title the LoC's Source Codes print, or the BnF's own
   name of it (`marc-codes.edn`, `:term-names`, `:bnf-names`)."
  (delay (into {} (for [m [(:term-names @codes) (:bnf-names @codes)] [n c] m] [(text/lower n) c]))))

(defn term-source
  "What a 6XX `$2` holds for `scheme`, of a source of format `fmt`: a MARC 21
   one's own; else its code in the LoC's lists (`term-names`, or the code it
   is), or nil when they have none: `$2` holds no other value. The code of a
   classification (`:class-sources`) serves for the source of a subject heading, as
   the LoC's list of them says, and not for that of a `genre?` (655, bd655 `$2`: its
   own list, and that of subject headings)."
  [fmt scheme genre?]
  (if (= :marc21 fmt)
    scheme
    (let [s (str/trim (str scheme)) c (get @term-names (text/lower s) s)]
      (when (or (contains? (:term-sources @codes) c) (and (not genre?) (contains? (:class-sources @codes) c))) c))))

;; --- the type of record ------------------------------------------------------

(def ^:private marc21-types
  "MARC 21 Leader/06, type of record."
  #{"a" "c" "d" "e" "f" "g" "i" "j" "k" "m" "o" "p" "r" "t"})

(def ^:private marc21-levels
  "MARC 21 Leader/07, bibliographic level."
  #{"a" "b" "c" "d" "i" "m" "s"})

(def ^:private recorded
  "INTERMARC 640 `$b`, the genre of a recording -> the content type a record with that
   genre codes in its 051: 10300 is \"enregistrement parlé\", the others kinds of music,
   as the BnF's UNIMARC of the same records says in words (608) and codes (record
   label 6)."
  (into {"10300" "spw"} (map #(vector % "prm")) ["10200" "10700" "10800" "10900" "11000" "11300" "11500" "11700" "12200"]))

(defn- intermarc-type
  "The MARC 21 Leader/06 of an INTERMARC (B) record of guide position 22
   `code`, as the BnF converts the record to UNIMARC and the LoC UNIMARC to
   MARC 21 (ADR 0195), or nil. Music (`c`) and maps (`e`) are manuscript or
   not (`content/manuscript?`). A sound recording (`g`)
   is told by its content types (051 `$a`): performed music, alone or beside
   speech, is `j`; speech or other sounds, `i`; with none, by the genre of the
   recording (640 `$b`, `recorded`); with neither, nothing says which, and it has no
   type."
  [record code]
  (let [manuscript? (content/manuscript? record)
        kinds       (or (not-empty (set (f/subfield-values record "051" "a")))
                        (set (keep recorded (f/subfield-values record "640" "b"))))]
    (case code
      "a" "a"
      "c" (if manuscript? "d" "c")
      "e" (if manuscript? "f" "e")
      "g" (cond (kinds "prm") "j" (some kinds ["spw" "snd"]) "i")
      "h" "g"
      "i" "k"
      ("o" "p") "r"
      "r" "o"
      "s" "m"
      "t" "t"
      nil)))

(def ^:private intermarc-levels
  "INTERMARC (B) guide position 08, type of record -> MARC 21 Leader/07: a
   monograph, a serial, a collection of pieces gathered (`c`, a made-up
   collection). An analytic (`d`) is a part of a monograph or of a serial."
  {"m" "m" "s" "s" "c" "c"})

(defn- site?
  "Whether an INTERMARC record of leader `l`, a serial's, is of a Web site that is
   updated (008 position 35, `w`): an integrating resource, whose parts do not stay apart."
  [record l]
  (and (= "s" (subs l 8 9))
       (boolean (some #(when-let [{:keys [tag value]} (:locator %)] (and (= "008" tag) (< 35 (count (str value))) (= \w (nth value 35)))) (:fragments record)))))

(def ^:private unimarc-types
  "UNIMARC record label position 6, type of record -> MARC 21 Leader/06: the
   LoC's UNIMARC to MARC 21 specifications, record label 6."
  {"a" "a" "b" "t" "c" "c" "d" "d" "e" "e" "f" "f" "g" "g" "i" "i" "j" "j" "k" "k" "l" "m" "m" "o" "r" "r"})

(def ^:private unimarc-contents
  "UNIMARC 181 `$c`, an RDA content type code -> the type of record of a resource of
   that content, in MARC 21: for a record label that leaves its position 6 blank. A
   cartographic data set (`crd`) is cartographic material (`e`), not a computer file
   (`m`) for being data."
  (into {} (for [[ty cs] {"a" ["txt" "tct"] "c" ["ntm" "tcm"] "e" ["cri" "crm" "crt" "crn" "crf" "crc" "crd"] "g" ["tdi" "tdm"] "k" ["sti" "tci"]
                          "j" ["prm"] "i" ["spw" "snd"] "m" ["cop" "cod"] "r" ["tdf" "tcf"]}
                 c cs]
             [c ty])))

(defn- unimarc-type
  "The MARC 21 Leader/06 of a UNIMARC record of label position 6 `code`; of a blank
   one, that of its content types (181 `$c`) when they are all of one, and nil when
   a 200 `$b` says it is a manuscript."
  [record code]
  (or (unimarc-types code)
      (when (= " " code)
        (let [tys (into #{} (map unimarc-contents) (f/subfield-values record "181" "c"))]
          (when (and (= 1 (count tys)) (not-any? #(re-find #"(?i)manuscri" %) (f/subfield-values record "200" "b")))
            (first tys))))))

(def ^:private unimarc-levels
  "UNIMARC record label position 7 -> MARC 21 Leader/07. An analytic (`a`)
   is a part of a monograph or of a serial, which MARC 21 tells apart."
  {"m" "m" "s" "s" "i" "i" "c" "c"})

(defn- unimarc-level
  "The MARC 21 Leader/07 of a UNIMARC record of label position 7 `code`; of a blank
   one, a monograph's when its type of date (100 `$a` 8) is one that UNIMARC keeps for
   monographs (`d` to `i`), which a continuing resource never has."
  [record code]
  (or (unimarc-levels code)
      (when (and (= " " code) (some #(and (< 8 (count %)) (re-find #"[dfghi]" (subs % 8 9))) (for [{l :locator} (:fragments record) :when (= "100" (:tag l)) [c v] (:subfields l) :when (= "a" c)] (str v))))
        "m")))

(defn- native-leader [record ns]
  (some #(when (and (= (keyword ns "leader") (:predicate %)) (string? (:value %)) (model/in-force? %)
                    (= 24 (count (:value %))))
           (:value %))
        (:assertions record)))

(defn record-type
  "The record's status, type of record and bibliographic level as MARC 21's
   Leader/05, 06 and 07 (`[status type level]`), from its source's leader
   and coded fields (ADR 0081, 0195), or nil when the source states no type or
   level MARC 21 has a code for: MARC 21 has no code for \"unknown\" there."
  [record]
  (or (when-let [l (native-leader record "marc21")]
        (let [[st ty lv] (map str (subs l 5 8))]
          (when (and (marc21-types ty) (marc21-levels lv))
            [(if (#{"a" "c" "d" "n" "p"} st) st "n") ty lv])))
      (when-let [l (native-leader record "unimarc")]
        (let [st (subs l 5 6) ty (unimarc-type record (subs l 6 7)) lv (unimarc-level record (subs l 7 8))]
          (when (and ty lv) [(if (#{"c" "d" "n" "p"} st) st "n") ty lv])))
      (when-let [l (native-leader record "intermarc")]
        (let [st (subs l 5 6) ty (intermarc-type record (subs l 22 23)) lv (if (site? record l) "i" (intermarc-levels (subs l 8 9)))]
          (when (and ty lv) [(if (#{"c" "d" "n"} st) st "n") ty lv])))))

(defn leader
  "The leader written for `record`, of `[status type level]`: lengths and base
   address left at zero, which a MARC tool computes; Unicode (09 `a`) and two
   indicators and subfield code characters, as the output is; the encoding
   level unknown (`u`), the floor carrying none; the descriptive cataloguing
   form a MARC 21 source's own, its description being written as it is, and
   `i`, ISBD punctuation included, for a UNIMARC or INTERMARC one, whose
   description is written with it (`palomar.plugins.marc21.description`)."
  [record [status type level]]
  (let [form (if-let [l (native-leader record "marc21")]
               (let [c (subs l 18 19)] (if (#{" " "a" "c" "i" "n" "u"} c) c "u"))
               "i")]
    (str "00000" status type level " a22" "00000" "u" form " " "4500")))

;; --- the 008 -------------------------------------------------------------------

(def ^:private unimarc-date-types
  "UNIMARC 100 `$a` position 8, type of date -> MARC 21 008/06: the LoC's
   specifications, field 100."
  {"a" "c" "b" "d" "c" "u" "d" "s" "e" "r" "f" "q" "g" "m" "h" "t" "i" "p" "j" "e" "u" "n"})

(defn- date-type
  "The MARC 21 008/06 of a date type `code` of format `fmt`, in a record of
   bibliographic `level`, or nil. INTERMARC's are read as the BnF converts
   them to UNIMARC: its `c`, a resource still published, is a serial's
   continuing or a monograph's multiple dates, and its `p`, a date of
   uncertain year, a questionable one. The `d` of a resource that is no serial
   nor an integrating resource (a map in sheets, issued from 1874 to 1968), is a
   monograph's multiple dates too: MARC 21 keeps `c`, `d` and `u` for continuing
   resources, its levels `s` and `i`. An unknown
   date or status is `:unknown`, which its dates decide (`undecided`)."
  [fmt level code]
  (case fmt
    :marc21    (when (re-matches #"[bcdeikmnpqrstu]" code) code)
    :unimarc   (let [t (unimarc-date-types code)] (cond (#{"n" "u"} t) :unknown (#{"s" "i"} level) t (= "d" t) "m" :else t))
    :intermarc (case code
                 ("s" "q" "m") code
                 "d" (if (#{"s" "i"} level) "d" "m")
                 "c" (if (#{"s" "i"} level) "c" "m")
                 "p" "q"
                 "n" :unknown
                 nil)
    nil))

(defn- undecided
  "The 008/06 of a resource of bibliographic `level` whose date or status is unknown,
   by its first and second years `y1` and `y2`: no year at all is unknown dates (`n`),
   which a known year denies; one year is the start of a continuing resource of unknown
   status (`u`, whose second date is `uuuu`), and the single date (`s`) of any other;
   of two, nothing says what they are, and it is nil."
  [level y1 y2]
  (let [known? #(and % (not= "uuuu" %))]
    (cond (known? y2) nil
          (known? y1) (if (#{"s" "i"} level) "u" "s")
          :else       "n")))

(defn- year
  "A coded date `s`, its four positions, as MARC 21 writes it: its digits, and
   `u` for each the source leaves unknown (`.`, `?`, `#`, a blank after a
   digit); a year before 1000 right-justified, after blanks or zeros; nil
   when it is no year."
  [s]
  (let [s (str s)]
    (cond
      (re-matches #" *\d{1,4}" s) (str (apply str (repeat (- 4 (count s)) "0")) (str/replace s #" " "0"))
      (re-matches #"\d[\d.?#u ]{0,3}" s) (let [d (str/replace s #"[^\d]" "u")] (str d (apply str (repeat (- 4 (count d)) "u"))))
      (re-matches #"[.?#u]{4}" s) "uuuu")))

(defn- put-at [s from v] (str (subs s 0 from) v (subs s (+ from (count v)))))

(def ^:private no-code "||||||||||||||||||||||||||||||||||||||||")

(defn- entered-on-file
  "The six digits yymmdd of the date the source record was entered on file
   (INTERMARC 008/0-5; UNIMARC 100 `$a` 2-7 of its yyyymmdd), or nil."
  [record fmt]
  (let [d (case fmt
            :intermarc (some-> (f/control-value record "008") (as-> v (when (<= 6 (count v)) (subs v 0 6))))
            :unimarc   (some-> (first (f/subfield-values record "100" "a")) (as-> v (when (<= 8 (count v)) (subs v 2 8))))
            nil)]
    (when (and d (re-matches #"\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])" d)) d)))

(defn- part-fact [s p] [(:fragment s) :canon/statement-part (model/structured p)])

(defn area-facts
  "The facts that say which area statement `s` is of, and which event."
  [s]
  (cond-> [[(:fragment s) :canon/statement-area (:area s)]]
    (:event s) (conj [(:fragment s) :canon/statement-event (:event s)])))

(defn- country-code
  "The MARC country code of country part `p`, or nil."
  [{:keys [kind text]}]
  (case kind :marc text :iso-3166 (get-in @codes [:countries (text/upper text)]) nil))

(defn- lost
  "The loss of the facts of `predicate` `facts`, whose value is `v`: `why`."
  [record facts v why]
  (ledger/about
   (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/statement-part
             :value v :cause :inexpressible :message (str (pr-str v) " " why)})
   facts))

(defn- coded-008
  "The 008 of a UNIMARC or INTERMARC `record`, of format `fmt` and
   bibliographic `level`: `{:value :facts}`."
  [record fmt level]
  (let [dates   (first (statements/of-area record :coded-date))
        dpart   (fn [k] (some #(when (= k (:kind %)) %) (:parts dates)))
        [ty d1 d2] (map dpart [:type :first :second])
        ;; a questionable date is one between two (q); with one date alone it
        ;; is a single probable one (s), and MARC 21 says so (008/06)
        typed   (when ty (let [t (date-type fmt level (:text ty))] (if (and (= "q" t) (nil? d2)) "s" t)))
        ;; the four positions as coded: a blank says more there than no digit
        raw     (fn [[a b]] (let [v (str (case fmt :unimarc (first (for [{l :locator} (:fragments record) :when (= "100" (:tag l)) [c v] (:subfields l) :when (= "a" c)] v))
                                               (f/control-value record "008")))]
                              (when (<= b (count v)) (subs v a b))))
        at      (case fmt :unimarc {:first [9 13] :second [13 17]} :intermarc {:first [8 12] :second [13 17]} {:first [7 11] :second [11 15]})
        coded   (fn [d k] (some-> d :text (as-> v (year (or (raw (k at)) v)))))
        dtype   (if (= :unknown typed) (undecided level (coded d1 :first) (coded d2 :second)) typed)
        y1      (or (coded d1 :first) (when (= "n" dtype) "uuuu"))
        ;; of a type whose definition gives its second date, that one
        ;; a single date (s) has no second
        y2      (cond (= "s" dtype)       "    "
                      (= "e" dtype)       (some-> d2 :text (as-> v (when (re-matches #"\d{4}|\d{2}" v) (subs (str v "  ") 0 4))))
                      d2                  (coded d2 :second)
                      (= "c" dtype)       "9999"
                      (#{"u" "n"} dtype)  "uuuu")
        country (first (statements/of-area record :country))
        cp      (first (:parts country))
        cc      (some-> cp country-code)
        lang    (first (statements/of-area record :language))
        lp      (some #(when (= :text (:kind %)) %) (:parts lang))
        lc      (when (contains? (:languages @codes) (:text lp)) (:text lp))
        ;; several or undetermined, said by the 008 when no language is
        none    (when (and (nil? lp) (= :intermarc fmt))
                  (let [v (str (f/control-value record "008"))] (when (<= 34 (count v)) (#{"mul" "und"} (subs v 31 34)))))
        claim   (fn [ok s p] (when (and ok p) [(part-fact s p)]))]
    {:value (cond-> (put-at no-code 0 (or (entered-on-file record fmt) "      "))
              dtype (put-at 6 dtype)
              y1    (put-at 7 y1)
              y2    (put-at 11 y2)
              cc    (put-at 15 (subs (str cc "  ") 0 3))
              (or lc none) (put-at 35 (or lc none)))
     :facts (vec (concat (when dates (area-facts dates)) (claim dtype dates ty) (claim y1 dates d1) (claim (when (and d2 (not= "s" dtype)) y2) dates d2)
                         (when cc (area-facts country)) (claim cc country cp)
                         (when lc (area-facts lang)) (claim lc lang lp)))}))

(defn- own-008
  "The 008 of a MARC 21 source, as it is, when it has its 40 characters."
  [record]
  (when-let [v (f/control-value record "008")]
    (when (= 40 (count v))
      (let [ps (for [s (statements/occurrences record) :when (= "008" (:tag (:locator s))) p (:parts s)] [s p])]
        {:value v
         :facts (vec (concat [[(:id record) :marc21/f008 v]] (mapcat (comp area-facts first) ps) (map (partial apply part-fact) ps)))}))))

(defn field-008
  "`{:tag \"008\" :value :facts}` of `record`: a MARC 21 source's own, else one
   made of the dates, the country and the language the source codes."
  [record]
  (assoc (let [fmt (f/source-format record)]
           (or (when (= :marc21 fmt) (own-008 record))
               (coded-008 record fmt (nth (record-type record) 2 nil))))
         :tag "008"))

;; --- 034 -----------------------------------------------------------------------

(defn- map-data
  "The 034 of the coded scale and coordinates of a map, an INTERMARC 042 or a UNIMARC
   123, which code them as it does: a field for each scale, as the Library of Congress
   has two, the coordinates in the first, and the first indicator, whether a scale is
   given (1) or not (0)."
  [record fmt]
  (when-let [tag ({:intermarc "042" :unimarc "123"} fmt)]
    (apply concat
           (for [{loc :locator} (:fragments record) :when (= tag (:tag loc))
                 :let [fact (fn [c v] [(:id record) (keyword (name fmt) (str "f" tag "_" c)) v])
                       of   (fn [c] (for [[k v] (:subfields loc) :when (and (= c k) (not (str/blank? v)))] (piece c (str/trim v) [(fact c v)])))
                       kind (filter #(#{"a" "b" "z"} (:value %)) (take 1 (of "a")))
                       [b & more] (filter #(re-matches #"\d+" (:value %)) (of "b"))
                       box  (when (statements/map-box loc) (mapcat of ["d" "e" "f" "g"]))]
                 :when (and (seq kind) (or b box))]
             (cons (field "034" (concat kind (when b [b]) box) [(if b "1" "0") " "])
                   (for [b more] (field "034" (concat kind [b]) ["1" " "])))))))

(defn instrument?
  "Whether `v` is the code of an instrument or a voice, with its number of parts
   (`va02`) or without, of the MARC list."
  [v]
  (boolean (when-let [[_ c] (re-matches #"([a-z]{2})(\d{2})?" (str v))] (contains? (:instruments @codes) c))))

(defn- instruments
  "The 048 of the coded instruments and voices of a piece of music: an INTERMARC 048,
   which has MARC 21's subfields, or a UNIMARC 128, whose `$b` are the performers of an
   ensemble and `$c` the soloists, as the Library of Congress converts them. INTERMARC's
   `vz`, another voice, is the unspecified voice `vu`, as the BnF converts it. A code of
   another list is not written."
  [record fmt]
  (when-let [[tag cs] ({:intermarc ["048" {"a" "a" "b" "b"}] :unimarc ["128" {"b" "a" "c" "b"}]} fmt)]
    (for [{loc :locator} (:fragments record) :when (= tag (:tag loc))
          :let [ps (for [[c v] (:subfields loc) :let [v (str/trim (str v)) w (cond-> v (= :intermarc fmt) (str/replace #"^vz" "vu"))] :when (and (cs c) (instrument? w))]
                     (piece (cs c) w [[(:id record) (keyword (name fmt) (str "f" tag "_" c)) v]]))]
          :when (seq ps)]
      (field "048" ps))))

;; --- 041 and 044 ---------------------------------------------------------------

(def ^:private language-codes
  "What is in a language -> the 041 subfield that says so. The languages of a
   title page and of a title proper that is not the text's have none."
  {:text "a" :summary "b" :sung "d" :libretto "e" :contents "f" :accompanying "g" :original "h" :subtitles "j" :intermediate "k"})

(defn- translation-indicator
  "The 041 first indicator of a language statement: 0, no translation, 1, a
   translation or one included, as the source's own indicator says (UNIMARC
   101: 0 the original, 1 a translation, 2 with translations; INTERMARC 041:
   0, 1); blank, no information, when it says neither."
  [fmt {:keys [ind1]}]
  (get (case fmt :unimarc {"0" "0" "1" "1" "2" "1"} :intermarc {"0" "0" "1" "1"} {}) (str ind1) " "))

(defn- language-field
  "The 041 of language statement `s` from a UNIMARC or INTERMARC source, or
   nil when it says no more than the 008 does: one language, of the text. A
   code that is not in the MARC list is not written."
  [fmt s]
  (let [ps   (filter #(and (language-codes (:kind %)) (contains? (:languages @codes) (:text %))) (:parts s))
        ind1 (translation-indicator fmt (:locator s))]
    (when (and (seq ps) (or (< 1 (count ps)) (not= :text (:kind (first ps))) (= "1" ind1)))
      [(field "041"
              (for [p (sort-by (comp language-codes :kind) ps)]
                (piece (language-codes (:kind p)) (:text p) (conj (area-facts s) (part-fact s p))))
              [ind1 " "])])))

(defn fields
  "`{:fields :losses}` of `record`'s languages, countries, map data and instruments: the
   041, 044, 034 and 048
   of a UNIMARC or INTERMARC source (a MARC 21 one's 041 is written as it is,
   `palomar.plugins.marc21.description`), and a loss for each code no field
   nor the 008 writes."
  [record]
  (let [fmt    (f/source-format record)
        langs  (when (not= :marc21 fmt) (statements/of-area record :language))
        ctries (statements/of-area record :country)
        all    (for [s ctries p (:parts s)] [s p])
        f044   (when (< 1 (count all))
                 (let [ps (for [[s p] all :let [c (country-code p)] :when c] (piece "a" c (conj (area-facts s) (part-fact s p))))]
                   (when (seq ps) [(field "044" ps)])))
        out    (concat (mapcat (partial language-field fmt) langs) f044 (map-data record fmt) (instruments record fmt))
        said   (into (set (:facts (field-008 record))) (comp (mapcat :subfields) (mapcat :facts)) out)
        lost?  (fn [s p] (not (said (part-fact s p))))]
    {:fields out
     :losses (concat
              (for [s langs p (:parts s) :when (lost? s p)]
                (lost record [(part-fact s p)] (:text p) (if (language-codes (:kind p))
                                                           "is a language code that is not in the MARC Code List for Languages: not written"
                                                           (str "is the language of the " (name (:kind p)) ": MARC 21's 041 has no subfield for it"))))
              (for [[s p] all :when (lost? s p)]
                (lost record [(part-fact s p)] (:text p) "is a country code with no one equivalent in the MARC Code List for Countries: not written"))
              (for [s (statements/of-area record :coded-date) p (:parts s) :when (lost? s p)]
                (lost record [(part-fact s p)] (:text p) (if (= :second (:kind p))
                                                           "is the second date of a resource its source types as of a single one: the 008 has no place for it"
                                                           "is a coded date the 008 has no code for: not written"))))}))

