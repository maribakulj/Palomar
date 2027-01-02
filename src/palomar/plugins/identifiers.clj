(ns palomar.plugins.identifiers
  "What kind of identifier a `:canon/identifier` is, by the source field it
   was read from and by nothing else (ADR 0152), whether it has the form of
   that kind, what its source says it is the number of, and whether that is
   the resource or a part of it (ADR 0231): the one table every target types
   an identifier with."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.transforms :as tx]
            [palomar.text :as text]))

(def kinds
  "Family -> source field (a MARC tag, a MODS `@type`) -> the kind it states:
   `:isbn`, `:issn`, `:ismn`, `:isrc`, `:ean`, `:lccn`, `:publisher-number` (a
   publisher's, a label's, a matrix or a plate number), `:record-number` (a
   record's in a system). A field absent here states no kind a target can
   type. INTERMARC's as the BnF converts them to UNIMARC: 023 and 027 to an
   071, 024 to an 013, 030, the code of a recording, to an 016."
  {"marc21"    {"010" :lccn "020" :isbn "022" :issn "028" :publisher-number "035" :record-number}
   "unimarc"   {"001" :record-number "003" :record-number "010" :isbn "011" :issn "013" :ismn "016" :isrc "071" :publisher-number "073" :ean}
   "intermarc" {"001" :record-number "003" :record-number "020" :isbn "022" :issn "023" :publisher-number "024" :ismn
                "027" :publisher-number "028" :publisher-number "030" :isrc "038" :ean}
   "mods"      {"isbn" :isbn "issn" :issn}})

(defn- upc?
  "Whether `ds` is a Universal Product Code: twelve digits, the last the check
   digit of the others."
  [ds]
  (and (re-matches #"\d{12}" ds)
       (zero? (mod (reduce + (map * (cycle [3 1]) (map #(Character/digit (char %) 10) ds))) 10))))

(defn isbn?
  "Whether `ds`, without hyphens, is an ISBN: ten digits, or thirteen that begin
   with 978 or 979, the last the check digit of the others."
  [ds]
  (let [n (fn [c] (if (#{\X \x} c) 10 (Character/digit (char c) 10)))]
    (boolean (cond (re-matches #"\d{9}[\dXx]" ds) (zero? (mod (reduce + (map * (range 10 0 -1) (map n ds))) 11))
                   (re-matches #"97[89]\d{10}" ds) (zero? (mod (reduce + (map * (cycle [1 3]) (map n ds))) 10))))))

(defn- well-formed?
  "Whether `v` has the form of its `kind`: an ISBN (`isbn?`), after that word or not,
   an ISSN of eight (the last of ten or eight an X), an EAN of eight or
   thirteen, an ISRC of two letters, three letters or digits and seven digits, or the twelve of a UPC, an EAN whose leading zero is not written
   (twelve that are no UPC lack a digit), with hyphens or spaces between; any
   other kind, any content."
  [kind v]
  (let [ds (str/replace (str v) #"[\s\p{Pd}]" "")]
    (case kind
      :isbn (isbn? (str/replace ds #"(?i)^ISBN:?" ""))
      :issn (boolean (re-matches #"\d{7}[\dXx]" ds))
      :isrc (boolean (re-matches #"(?i)[A-Z]{2}[A-Z\d]{3}\d{7}" ds))
      :ean  (boolean (or (re-matches #"\d{8}|\d{13}" ds) (upc? ds)))
      true)))

(def ^:private no-number-forms
  "The formulas a cataloguer writes where the resource bears no number (a
   recording's `[sans réf.]`), as their letters alone, lower-cased and
   unaccented."
  #{"sansref" "sansreference" "sansnumero" "sansnum" "sansno"})

(defn no-number?
  "Whether `v` says that there is no number: a formula of `no-number-forms`,
   which identifies nothing."
  [v]
  (let [plain (str/replace (java.text.Normalizer/normalize (text/lower (str v)) java.text.Normalizer$Form/NFD) #"\p{M}" "")]
    (and (not (re-find #"\d" plain)) (contains? no-number-forms (str/replace plain #"[^a-z]" "")))))

(def value-codes
  "Family -> tag -> the subfields that hold a number; `$a` for a tag not
   listed (an INTERMARC 027 has its matrix numbers in `$m`)."
  {"intermarc" {"027" #{"m"}}})

(def wrong-codes
  "Family -> tag -> the subfields that hold a number the source says is wrong or
   canceled: the one a resource bears by mistake (an INTERMARC 020 or a UNIMARC
   010 `$z`). It identifies nothing, and is not among the floor's identifiers."
  {"marc21"    {"020" #{"z"} "022" #{"y" "z"} "024" #{"z"}}
   "unimarc"   {"010" #{"z"} "011" #{"y" "z"} "013" #{"z"} "016" #{"z"} "073" #{"z"}}
   "intermarc" {"020" #{"z"} "022" #{"y" "z"} "024" #{"z"} "038" #{"z"}}})

(def qualifier-codes
  "Family -> tag -> the subfields that say what the number beside them is the
   number of (`qualifiers`): a binding, a container, a volume."
  {"marc21"    {"020" #{"q"} "024" #{"q"} "028" #{"q"}}
   "unimarc"   {"010" #{"b"} "013" #{"b"} "071" #{"c"} "073" #{"b"}}
   "intermarc" {"020" #{"b"} "024" #{"b"} "028" #{"b" "c" "t"} "038" #{"b"}}})

(defn- native-facts
  "The native facts of `record` the qualifiers `qs`, `[code text]`, of the
   field at `loc` are."
  [record fam loc qs]
  (for [[c v] qs] [(:id record) (keyword fam (str "f" (:tag loc) "_" c)) v]))

(def ^:private binding-words
  "How a book is bound, as the BnF's records say it beside its number."
  #"(?iu)(?:br|broch[ée]|rel|reli[ée]|cart|cartonn[ée])\.?")

(defn- qualifiers
  "Value -> the `[code text]` that qualify it, of the field of family `fam` at
   `loc`: those after it and before the next value, right or wrong (`$a X $b
   vol. $z Y $b coffret`). A binding said after a wrong number that
   follows a right one is that of the right one, which has none of its own (`$a X
   $b rectifié $z Y $b br.`): both are given for the one book, and the formats
   define a qualifier as the right number's. A field that begins with a qualifier and ends with a value (`$b chapitre 1 $a 4008 $b chapitre 2 $a
   4009`) says what each number is of before it: those between it and the value
   before."
  [fam {:keys [tag subfields]}]
  (let [value? (into (get-in value-codes [fam tag] #{"a"}) (get-in wrong-codes [fam tag]))
        q?     (get-in qualifier-codes [fam tag] #{})
        sfs    (filter (fn [[c x]] (or (value? c) (and (q? c) (tx/strip-space (str x))))) subfields)
        first? (and (q? (ffirst sfs)) (value? (first (last sfs))))
        right? (get-in value-codes [fam tag] #{"a"})
        bound? (fn [[_ x]] (boolean (re-matches binding-words (tx/strip-space (str x)))))
        by     (nth (reduce (fn [[v of m] [c x :as sf]]
                              (cond (value? c) (let [n (tx/strip-space (str x))] [n (if (or first? (right? c)) n of) m])
                                    (and of (not= v of) (bound? sf) (not-any? bound? (m of))) [v of (update m of (fnil conj []) sf)]
                                    v          [v of (update m v (fnil conj []) sf)]
                                    :else      [v of m]))
                            [nil nil {}] (if first? (reverse sfs) sfs))
                    2)]
    (if first? (update-vals by (comp vec reverse)) by)))

(def ^:private part-number
  "A qualifier that numbers a part: `vol. 1`, `Volume 6 rel.`, `(v. 2)`,
   `chapitre 3`, `CD 1`. Its group is the number."
  #"(?iu)(?:^|[^\p{L}])(?:volumes?|vols?|v|tomes?|t|bde?|band|parts?|parties?|pt|chapitres?|chap|fasc|fascicules?|livres?|disques?|discs?|disks?|cds?|cd-rom|dvds?|cass|cassettes?|sides?)[\s.]*(\p{Nd}+|[ivxl]+(?![\p{L}]))")

(defn- digits [s] (into #{} (map #(str/replace % #"^0+(?=.)" "")) (re-seq #"\p{Nd}+|[ivxl]+(?![\p{L}])" (text/lower (str s)))))

(defn- own-parts
  "The numbers of the part `record` describes, when it describes one: of its
   title's part number, and of its place in its host or its series."
  [record]
  (into #{} (mapcat (fn [{:keys [predicate value]}]
                      (when (and (= :canon/statement-part predicate) (#{:part-number :number} (get-in value [:value/fields :kind])))
                        (digits (get-in value [:value/fields :text])))))
        (:assertions record)))

(declare number-type)

(defn- stated-number?
  "Whether the field of `loc` says which of a publisher's numbers it gives (a
   matrix number, a plate number)."
  [fam loc]
  (contains? #{"0" "1" "2" "3" "4"} (number-type (keyword fam) loc)))

(defn- no-isbn?
  "Whether `v`, given as an ISBN, begins with none (`isbn?`): one digit of it is wrong, or it
   is a number of another kind."
  [v]
  (let [[_ n] (re-find #"(?i)^\s*(?:ISBN:?\s*)?(\d[\dXx\s\p{Pd}]*)" (str v))]
    (not (and n (isbn? (str/replace n #"[\s\p{Pd}]" ""))))))

(defn occurrences
  "`record`'s identifiers, in order: `{:value :kind :leading :misfit :wrong? :qualifier :part?
   :none? :locator}`. `:kind` is nil when the field states none or the value has not
   its form; `:misfit` is then the kind whose form it lacks, unless a number of
   that form begins it (a MARC 21 020 `$a` with its qualifier in
   parentheses), and `:leading` the kind of that number; `:wrong?`, when it is
   an ISBN that is none (`no-isbn?`): the resource bears it, and it identifies
   nothing. `:published` are the other fields that give it as a publisher's
   number, of another kind than `:locator` says. `:qualifier` is what the source says the number is of, in its
   words, and `:qualifies` the facts that say it; `:part?` is true when that is
   a numbered part and the record does not describe the part of that number;
   `:none?`, when the value says that there is no number (`no-number?`)."
  [record]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))
        fam   (some #(let [ns (some-> (:predicate %) namespace)] (when (kinds ns) ns)) (:assertions record))
        own   (delay (own-parts record))
        quals (memoize (fn [loc] (qualifiers fam loc)))]
    (for [a (:assertions record)
          :when (and (= :canon/identifier (:predicate a)) (string? (:value a)) (not (model/out-of-force? a)))
          :let [v   (:value a)
                locs (keep frags (keep :fragment (model/evidence-of a)))
                of  (fn [loc] (get-in kinds [fam (or (:type loc) (:tag loc))]))
                ;; of the fields that give one number, one whose kind it has
                ;; the form of says the most; a publisher's of no stated kind, the least
                loc (or (some #(when (and (some-> (of %) (well-formed? v)) (or (not= :publisher-number (of %)) (stated-number? fam %))) %) locs)
                        (some #(when (some-> (of %) (well-formed? v)) %) locs) (first locs))
                k   (of loc)
                fit (and k (well-formed? k v))
                [_ lead told] (re-matches #"([^(]*[^(\s])\s*\((.*)\)\s*" v)
                lead? (boolean (and k lead (well-formed? k lead)))
                ;; what another of those fields says it is the number of, when this one
                ;; does not
                from (or (some #(when (and (:subfields %) (seq ((quals %) v))) %) (cons loc locs)) loc)
                qs  (when (:subfields from) ((quals from) v))
                q   (not-empty (str/join ", " (concat (when lead? [told]) (map (comp tx/strip-space second) qs))))
                n   (some->> q (re-find part-number) second text/lower)]]
      {:value v :kind (when fit k) :leading (when (and (not fit) lead?) k) :misfit (when (and k (not fit) (not lead?)) k)
       :wrong? (boolean (and (= :isbn k) (not lead?) (no-isbn? v)))
       :qualifier q :qualifies (vec (native-facts record fam from qs))
       :none? (no-number? v)
       :part? (boolean (and n (not (contains? @own (first (digits n))))))
       :fact (ledger/fact a) :locator loc
       :published (remove #(or (not= :publisher-number (of %)) (and (= :publisher-number k) (= (number-type (keyword fam) loc) (number-type (keyword fam) %)))) locs)})))

(defn wrong-numbers
  "The numbers `record` gives as wrong ones (`wrong-codes`), in order: `{:value
   :kind :qualifier :facts :locator :fragment}`, `:qualifier` what its source says
   it is the number of, and `:facts` the native facts that say both."
  [record]
  (let [fam (some #(let [ns (some-> (:predicate %) namespace)] (when (kinds ns) ns)) (:assertions record))]
    (for [{loc :locator id :id} (:fragments record)
          :let [{:keys [tag subfields]} loc wrong? (get-in wrong-codes [fam tag])] :when wrong?
          :let [quals (qualifiers fam loc)]
          [c v] subfields :when (wrong? c)
          :let [value (tx/strip-space (str v))] :when (and value (not (no-number? value)))
          :let [qs (quals value)]]
      {:value value :kind (get-in kinds [fam tag]) :qualifier (not-empty (str/join ", " (map (comp tx/strip-space second) qs)))
       :facts (vec (native-facts record fam loc (cons [c v] qs))) :locator loc :fragment id})))

(defn of-resource?
  "A predicate on the identifier values of `record`: false for one its source
   gives for a numbered part of the resource only, for a wrong ISBN, and for one that says
   that there is no number."
  [record]
  (let [by (group-by :value (occurrences record))]
    (fn [v] (and (not (no-number? v)) (or (empty? (by v)) (boolean (some #(not (or (:part? %) (:wrong? %))) (by v))))))))

(defn unnumbered-losses
  "One `:dropped` loss per value of `record` that says that there is no number,
   where `target` would read an identifier."
  [record target]
  (for [{:keys [value none? fact]} (occurrences record) :when none?]
    (ledger/about
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/identifier :value value :cause :inexpressible
               :message (str (pr-str value) " says that the resource bears no number: no identifier in " target)})
     [fact])))

(defn part-losses
  "One `:dropped` loss per identifier of `record` its source gives for a part
   of the resource (a wrong number is said to be one, in words), which `target` has no place for: written, it would say
   that it identifies the whole; and per value that is no identifier
   (`unnumbered-losses`)."
  [record target]
  (let [own? (of-resource? record)]
    (concat
     (unnumbered-losses record target)
     (for [{:keys [value qualifier none? fact part?]} (occurrences record) :when (and part? (not (or none? (own? value))))]
       (ledger/about
        (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/identifier :value value :cause :inexpressible
                  :message (str (pr-str value) " is the number of a part (" qualifier "), and " target
                                " would say that it identifies the whole resource: not written")})
        [fact])))))

(defn number-type
  "What a publisher's number of source format `fmt` read at `loc` is, in the
   codes of MARC 21's 028 first indicator: `0` an issue number, `1` a matrix
   number, `2` a plate number, `3` another number of printed music, `4` a
   video's, `5` another; nil when the field does not say."
  [fmt {:keys [tag ind1]}]
  (let [i (str ind1)]
    (case [fmt tag]
      [:marc21 "028"]    (when (re-matches #"[0-6]" i) i)
      [:unimarc "071"]   (cond (#{"0" "1" "2" "3" "4"} i) i :else "5")
      ;; as the BnF converts them: an 071 of first indicator 2 or 3, and of 1
      [:intermarc "023"] (case i "2" "2" "1" "3" nil)
      [:intermarc "027"] "1"
      nil)))
