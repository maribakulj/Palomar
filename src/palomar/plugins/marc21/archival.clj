(ns palomar.plugins.marc21.archival
  "MARC21 for archives (ADR 0050): an EAD unit as a MARC21 bibliographic
   record under archival control, written from the unit's own EAD values, not
   from the generic canonical floor, so each value lands in the field that
   means what it means.

   | EAD                         | MARC21                                        |
   |-----------------------------|-----------------------------------------------|
   | the unit                    | Leader/06 `p` mixed materials, /07 `c` collection (the fonds) or `d` subunit, /08 `a` archival control |
   | its stable id               | `001`                                         |
   | `unitid` (the *cote*)       | `099 $a` local call number (not `010`, an LCCN) |
   | `unittitle`                 | `245 $a`                                      |
   | `unitdate`                  | `245 $f` inclusive dates (not `260 $c`, a publication date) |
   | `origination` (persname, corpname / famname) | `720` 1# / 2# `$a`, `$e` its role, `creator` when it states no other (EAD does not state the form of the name, ADR 0159); a family `100` 3#, later ones `700` 3# |
   | `@level`                    | `351 $c` hierarchical level                   |
   | `physdesc` (extent)         | `300 $a`                                      |
   | `abstract`                  | `520` 3# (abstract)                           |
   | `scopecontent`              | `520` 2# (scope and content)                  |
   | `accessrestrict`            | `506 $a`                                      |
   | `bioghist`                  | `545 $a`                                      |
   | the parent unit             | `773` 0# `$w` its control number             |
   | `dao`                       | `856` 4# `$u`                                 |

   Two modes: `:marc21-archival` writes every unit, the hierarchy carried by
   `773 $w`; `:marc21-fonds` writes the fonds alone, a discovery record for a
   library catalogue, and reports each component as summarized by it.
   Anything of a unit the profile does not write is reported."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins.marc21.source :as source]
            [palomar.plugins.record-id :as record-id]))

(defn- xml-escape [s]
  (-> (str s) (str/replace "&" "&amp;") (str/replace "<" "&lt;") (str/replace ">" "&gt;")))

(defn- values [record p]
  (keep #(when (and (= p (:predicate %)) (model/in-force? %)) (:value %)) (:assertions record)))

(defn- strings [record p] (filter string? (values record p)))

(defn- parent [record] (first (filter keyword? (values record :ead/parent))))

(defn- creators
  "`[name element role]` for each name of the origination, in document
   order: its EAD element (persname, corpname, famname, or origination itself)
   says what kind of name it is, and its role what it is to the unit when
   that is not its creator (a collector)."
  [record]
  (distinct (for [v (values record :ead/creator)
                  :when (model/structured-value? v)
                  :let [{:keys [name element role]} (:value/fields v)]
                  :when name]
              [name element role])))

(defn- name-field
  "`[tag ind1]` for a creator named in EAD `element`, main entry or added: a
   family's name a 100 or 700 of first indicator 3; a person's or a body's
   an uncontrolled name, a 720 of first indicator 1 or 2, since EAD does not
   state the form of the name (inverted, direct, under a jurisdiction) that
   the first indicator of a 1XX or 7XX says, and none is guessed (ADR
   0159); a name of no stated kind (the origination itself) a 720 of blank
   first indicator."
  [element main?]
  (case element
    "famname"  [(if main? "100" "700") "3"]
    "persname" ["720" "1"]
    "corpname" ["720" "2"]
    ["720" " "]))

(def written
  "The EAD natives this profile writes."
  #{:ead/unitid :ead/unittitle :ead/unitdate :ead/creator :ead/origination :ead/level
    :ead/contributor :ead/abstract :ead/scopecontent :ead/parent :ead/in-item :ead/dao :ead/physdesc :ead/accessrestrict :ead/bioghist})

(defn- datafield [tag ind1 ind2 subfields]
  (str "  <datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] subfields] (str "<subfield code=\"" c "\">" (xml-escape v) "</subfield>")))
       "</datafield>"))

(defn- leader [record]
  (str "00000np" (if (parent record) "d" "c") "aa2200000   4500"))

(defn ->marcxml
  "`record`, an EAD unit, as a MARC21slim `<record>` under archival control."
  [record]
  (let [ctrl   (record-id/source-identifier record)
        title  (first (strings record :ead/unittitle))
        date   (first (strings record :ead/unitdate))
        cs     (creators record)
        fields (concat
                (for [v (strings record :ead/unitid)] (datafield "099" " " "9" [["a" v]]))
                (map-indexed (fn [i [n el role]] (let [[tag ind1] (name-field el (zero? i))]
                                                   (datafield tag ind1 " " [["a" n] ["e" (or role "creator")]])))
                             cs)
                ;; the first indicator says whether a main entry is written
                (when (or title date)
                  [(datafield "245" (if (= "famname" (second (first cs))) "1" "0") "0"
                              (cond-> [] title (conj ["a" title]) date (conj ["f" date])))])
                (for [v (strings record :ead/physdesc)] (datafield "300" " " " " [["a" v]]))
                (for [v (strings record :ead/level)] (datafield "351" " " " " [["c" v]]))
                (for [v (strings record :ead/accessrestrict)] (datafield "506" " " " " [["a" v]]))
                (for [v (strings record :ead/abstract)] (datafield "520" "3" " " [["a" v]]))
                (for [v (strings record :ead/scopecontent)] (datafield "520" "2" " " [["a" v]]))
                (for [v (strings record :ead/bioghist)] (datafield "545" " " " " [["a" v]]))
                (when-let [p (parent record)] [(datafield "773" "0" " " [["w" (name p)]])])
                (for [v (strings record :ead/dao)] (datafield "856" "4" " " [["u" v]])))]
    (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\">\n"
         "  <leader>" (leader record) "</leader>\n"
         (when ctrl (str "  <controlfield tag=\"001\">" (xml-escape ctrl) "</controlfield>\n"))
         (when-let [t (source/given-time)] (str "  <controlfield tag=\"005\">" t "</controlfield>\n"))
         (str/join "\n" fields)
         "\n</record>")))

(defn export-losses
  "Every EAD native of `record` this profile does not write, and each
   creator written as an uncontrolled name (`name-field`)."
  [record]
  (concat
   (source/time-losses record)
   (for [p (distinct (keep #(let [p (:predicate %)] (when (and (= "ead" (namespace p)) (not (written p))) p))
                           (:assertions record)))]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
               :message (str (pr-str p) " has no field in the MARC21 archival profile (ADR 0050)")}))
   ;; one 245, with one $a and one $f. The loss names the floor's field, and
   ;; the value: it accounts for the EAD one lifted to it too
   (for [[p field what] [[:ead/unittitle :canon/title "title"] [:ead/unitdate :canon/date "date"]]
         v        (rest (strings record p))]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field field :value v
               :message (str "the unit's further " what " " (pr-str v) " is not written: its 245 has one")}))
   (for [[n el] (creators record) :when (= "720" (first (name-field el false)))]
     (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :ead/creator
               :aspect :qualifier :cause :inexpressible :value n
               :message (str "creator " (pr-str n) " is written as a 720 uncontrolled name: EAD does not state the form of the name, which the first indicator of a 1XX or 7XX says and which is not guessed; a 720 is no main entry")}))))

(defn ->fonds-marcxml
  "The fonds-mode record: the fonds itself, or nothing for a component."
  [record]
  (when-not (parent record) (->marcxml record)))

(defn fonds-losses
  "The fonds mode's losses: a component is summarized by its fonds record, so
   each of its values is reported, under the predicate it was read as."
  [record]
  (if (parent record)
    (for [p (distinct (map :predicate (:assertions record)))]
      (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
                :message "a component is summarized by its fonds record in the MARC21 fonds mode (ADR 0050)"}))
    (export-losses record)))
