(ns palomar.fidelity.standard
  "What the audit knows of a MARC source by itself: small tables, written from
   the standards (MARC 21, UNIMARC, the BnF's INTERMARC (B) and UNIMARC (B),
   RDA's content types, ISBD's and the national rules' abbreviations), and the
   claims of an output held against them.

   An exporter and an audit that read a source with the same function are wrong
   together: a date taken for a copyright one is then expected as a copyright
   date. So the output is read here by its structure, as claims (`claims`,
   `rdf-claims`), and each claim is held against the fields of the source its
   text comes from (`errors`), by these tables and no function of an exporter.

   A claim whose text no field here holds is not judged: whether a text is in
   the source is another check's question. This is no second converter: it says
   when a field contradicts a claim, never what the output should say."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.plugins.coded-terms :as coded-terms]
            [palomar.xml :as rx]))

;; --- texts ---------------------------------------------------------------------

(defn- unaccented [s]
  (str/replace (java.text.Normalizer/normalize (.toLowerCase (str s) java.util.Locale/ROOT) java.text.Normalizer$Form/NFD) #"\p{M}" ""))

(defn- letters
  "The letters and digits of `s`, without case or accent."
  [s]
  (str/replace (unaccented s) #"[^\p{L}\p{N}]" ""))

;; --- dates ---------------------------------------------------------------------

(def date-marks
  "What is written by a year, as its letters -> what the year is of, when it is
   not the publication: ISBD's and AACR2's `cop.`, `c`, `p`, the signs © and ℗;
   AFNOR Z44-050's `impr.`, `achevé d'imprimer`, `DL`, `dépôt légal`; an
   `enr.` or a `prod.` of a recording."
  (into {} (for [[nature ms] {:copyright    ["cop" "copr" "copyright" "c" "p" "©" "℗" "copfilm"]
                              :manufacture  ["imp" "impr" "imprime" "impression" "dimprimer" "dimpr" "printed" "print" "printing"]
                              :distribution ["distrib"]
                              :other        ["dl" "dle" "legal" "enr" "enregistre" "enregistrement" "prod"]}
                 m ms]
             [m nature])))

(defn- mark-of
  "What word `w`, beside a year, says the year is of, or nil: a letter and a full
   stop are `circa` (`c. 1850`), no mark."
  [w]
  (when-not (re-matches #"(?i)[cp]\.\s*" w)
    (date-marks (str/replace (unaccented w) #"[^\p{L}©℗]" ""))))

(def ^:private between
  "What may stand between a mark and its year: a preposition, a day, a quarter or
   a month (`DL 4e trim. 1998`)."
  #"(?iu)(?<![\p{L}\d])(?:(?:en|in|le)\s|(?:\d(?:er|e|[eè]me)\s)?trim(?:\.|estre)?\s|(?:janv|f[eé]vr|mars|avr|mai|juin|juil|ao[uû]t|sept|oct|nov|d[eé]c)\p{L}{0,6}\.?\s|\d{1,2}\s(?=\p{L}))")

(defn date-nature
  "What the years of transcribed date `s` are of, by the marks beside them: a
   value of `date-marks` when every year has that mark, `:several` when each has
   one and they differ, nil when one has none."
  [s]
  (let [s     (-> (str s)
                  (str/replace #"[\[\]:]" " ")
                  (str/replace #"(?iu)(?<!\p{L})d\.\s?l\." "DL")
                  (str/replace #"(?u)(?<!\d)(\d{4}) printing\b" "printing $1")
                  (str/replace between "")
                  (str/replace #"\s{2,}" " "))
        ;; a second year may be its last two digits ("c1932, 29")
        ;; the word before the year, or the whole of the brackets after it
        found (for [[_ before after] (re-seq #"([\p{L}©℗(][\p{L}©℗.)']{0,20}\s{0,2})?(?:\d{4}|\d{2}(?:\.\.|\d[.?-])|(?<=\d{4},\s?)\d{2}(?![\d.]))(?:\s?[-/]\s?\d{2,4})?(?:\s?\(([^()]{1,20})\))?" s)]
                (or (some-> before mark-of) (some-> after mark-of)))]
    (when (and (seq found) (every? some? found))
      (if (apply = found) (first found) :several))))

(def ^:private imprint-fields
  "Format -> tag of a publication area -> the codes of its agents and dates, and
   by its second indicator the event it is of, which wins over the words of its names."
  {:marc21    {"260" {:agents #{"b" "f"} :dates #{"c" "g"}}
               "264" {:agents #{"b"} :dates #{"c"} :event {"0" :production "1" :publication "2" :distribution "3" :manufacture "4" :copyright}}}
   :unimarc   {"210" {:agents #{"c" "g"} :dates #{"d" "h"}}
               "214" {:agents #{"c"} :dates #{"d"} :event {"0" :publication "1" :production "2" :distribution "3" :manufacture "4" :copyright}}}
   :intermarc {"260" {:agents #{"c"} :dates #{"d"} :event {"1" :publication "2" :distribution "4" :distribution}}
               "261" {:agents #{"c"} :dates #{"d"}} "262" {:agents #{"c"} :dates #{"d"}} "263" {:agents #{"c"} :dates #{"d"}}}})

;; --- names ---------------------------------------------------------------------

(def ^:private nameless
  "The letters of what stands where no name is known: `s.n.`, `S.l. s.n.`,
   `publisher not identified`."
  #{"sn" "slsn" "slnd" "slsnd" "slnn" "sinenomine" "publishernotidentified" "publishernotidentifiedpublisher" "editeurnonidentifie"
    "editeurcommercialnonidentifie" "distributornotidentified" "manufacturernotidentified" "producernotidentified" "sansnom"
    "verlagnichtermittelbar" "editornoidentificado"})

(defn nameless?
  "Whether `s` says that no name is known. Initials count only with a full stop
   or in brackets (`s.n`, `[sn]`; `SN` may be a firm)."
  [s]
  (let [l (letters s)]
    (boolean (and (nameless l) (or (< 5 (count l)) (re-find #"[.\[]" (str s)))))))

(def ^:private distributes
  "A name given with the function of distributing, set before it, or after it in
   brackets that hold functions alone, or by its abbreviation; not a name that holds the word, nor one
   whose brackets name somebody else (`Edilivre (distrib. Hachette)`)."
  (let [function "(?:distrib|diff|vertrieb|[eé]d|prod|publ|d[eé]l[eé]g|ex[eé]c|assoc|et|and)\\p{L}*\\.?"]
    (re-pattern (str "(?iu)^[\\[(\\s]*(?:distrib(?:\\.|ut(?:ed|eur\\s*:)|u[eé]|u[ií][dt][oa]s?\\s|ution\\s*:|(?-i:ution)\\s(?-i:\\p{Lu}))|diff\\.|vertrieb|difundid[oa]s? |diffus(?:[eé]\\b|[oa] |ion\\s*:|(?-i:ion)\\s(?-i:\\p{Lu})))"
                     "|[\\p{L})\\]][^\\[\\]()]*[\\[(](?=[^\\[\\]()]*(?<!\\p{L})(?:distrib|diff|vertrieb))\\s*" function "(?:[\\s,;&/]+" function ")*\\s*[\\])]|\\sdistrib\\.?\\s?[:;,]?\\s*$"))))

(def ^:private publishes-too #"(?iu)[\[(](?:[^\[\]()]*(?<!\p{L}))?(?:[eé]d|prod|publ)")

(defn- distributor-only? [s] (boolean (and (re-find distributes (str s)) (not (re-find publishes-too (str s))))))

(defn- further-distributor?
  "Whether `v`, one of the agents `names` of a field of a publication, is said to distribute what the
   first of them publishes: by a formula of its own, before it or after it."
  [names v]
  (boolean (and (seq names) (not= v (first names)) (not (distributor-only? (first names)))
                (re-find #"(?iu)^[\[(\s]*(?:(?:distrib|diff)\.|(?:distribu|diffus)[^:]*\b(?:par|by|por|da)\b|(?:distribution|diffusion|distributeur)\s*:)|[\[(]\s*(?:distrib|diff)\p{L}*\.?\s*[\])]+\s*$|\sdistrib\.?\s*$" v))))

(def ^:private agent-fields
  "Format -> the tag of an agent's field -> whether the agent is a main one, who
   may have made the content; any other made it only as its translator."
  {:marc21    (into {} (concat (for [t ["100" "110" "111"]] [t true]) (for [t ["700" "710" "711" "720"]] [t false])))
   :unimarc   (into {} (concat (for [t ["700" "701" "710" "711" "720" "721" "716" "730"]] [t true]) (for [t ["702" "712" "722" "703" "713" "723"]] [t false])))
   ;; an INTERMARC added entry may share the main one's function
   :intermarc (into {} (for [t ["100" "101" "110" "700" "701" "702" "703" "710" "711" "712" "720" "721" "722" "730" "731" "732" "736" "737"]] [t true]))})

(def ^:private functions
  "Format -> function code or term -> what it is: a translation; one of those
   that make nothing of the content, before it or after (a publisher, a printer, a
   preface, an illustration, an engraving, an owner); of the last, a publisher's
   and a distributor's apart."
  {:marc21    (merge (zipmap ["trl" "translator" "tr" "joint tr" "jt tr"] (repeat :translator)) (zipmap ["pbl" "publisher"] (repeat :publisher)) (zipmap ["dst" "distributor"] (repeat :distributor))
                     (zipmap ["aui" "aft" "bnd" "bsl" "dnr" "edt" "egr" "fmo" "dte" "ill" "prt" "ths" "ed" "joint ed" "illus" "editor" "illustrator" "printer" "engraver" "former owner"] (repeat :other)))
   :unimarc   (merge {"730" :translator "650" :publisher "310" :distributor}
                     (zipmap ["075" "080" "110" "160" "280" "320" "340" "350" "390" "440" "610" "651" "727"] (repeat :other)))
   :intermarc (merge {"0680" :translator "3250" :publisher "3210" :distributor}
                     (zipmap ["0330" "0360" "0410" "0420" "0440" "0550" "3060"] (repeat :other)))})

;; --- numbers, subjects, contents --------------------------------------------------

(defn- number-kind
  "The kind of the numbers of the field at `locator` of a source of `fmt`, nil for
   a field of no one kind."
  [fmt {:keys [tag ind1]}]
  (case fmt
    :marc21    (if (= "024" tag) ({"0" :isrc "2" :ismn "3" :ean} ind1) ({"020" :isbn "022" :issn} tag))
    :unimarc   ({"010" :isbn "011" :issn "013" :ismn "016" :isrc "073" :ean} tag)
    :intermarc ({"020" :isbn "022" :issn "024" :ismn "030" :isrc "038" :ean} tag)))

(def ^:private subject-relations
  "Format -> subject tag -> whether the resource is about it, is of that form, or is only
   indexed by it."
  (let [table (fn [about form index] (merge (zipmap about (repeat :about)) (zipmap form (repeat :form)) (zipmap index (repeat :index))))]
    {:marc21    (table ["600" "610" "611" "630" "647" "648" "650" "651"] ["655"] ["653"])
     :unimarc   (table ["600" "601" "602" "604" "605" "606" "607" "615"] ["608"] ["610"])
     :intermarc (table ["600" "601" "602" "603" "604" "605" "606" "607" "610" "616" "617"] ["608" "640" "641" "645" "646" "647" "833"] ["619" "620" "649" "689"])}))

(def ^:private content-codes
  "RDA content type code, or the BnF's `mm9` (a multimedia program) -> what it is of."
  (into {} (for [[k cs] {:text ["txt" "tct"] :speech ["spw"] :image ["sti" "tci" "si3" "cri" "crm" "tdi" "tdm"] :data ["cop" "cod" "crd" "mm9"]
                         :score ["ntm" "tcm"] :other ["prm" "snd" "tdf" "tcf"]}
                 c cs] [c k])))

(def ^:private leader-contents
  "Format -> the position of the type of record in the leader -> what each is of."
  (let [types (fn [m] (into {} (for [[k cs] m c cs] [c k])))]
    {:marc21    [6 (types {:text "at" :speech "i" :image "efgk" :data "m" :score "cd" :other "jr"})]
     :unimarc   [6 (types {:text "ab" :speech "i" :image "efgk" :data "l" :score "cd" :other "jr"})]
     :intermarc [22 (types {:text "at" :image "ehi" :data "s" :score "c" :other "go"})]}))

;; --- the source ------------------------------------------------------------------

(defn- source-format [record]
  (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record)))

(defn- fields
  "The data fields of `record` `{:tag :ind1 :ind2 :subfields}`, a subfield that has no
   text left out."
  [record]
  (for [{l :locator} (:fragments record) :when (and (:tag l) (:subfields l))]
    (-> l (update :subfields (partial filterv second)) (update :ind1 str) (update :ind2 str))))

(defn- contents
  "What `record` says its resource is made of: its coded content types, else the
   type of record of its leader."
  [record fmt fs]
  (let [[tag code] ({:marc21 ["336" "b"] :unimarc ["181" "c"] :intermarc ["051" "a"]} fmt)
        coded (for [f fs :when (= tag (:tag f)) [c v] (:subfields f) :when (= code c) :let [k (content-codes (str/trim v))] :when k] k)
        [at types] (leader-contents fmt)
        ldr   (some #(when (= "leader" (name (:predicate %))) (str (:value %))) (filter #(keyword? (:predicate %)) (:assertions record)))]
    (or (not-empty (set coded)) (into #{} (keep identity) [(when (< at (count ldr)) (types (nth ldr at)))]))))

(defn- made-of?
  "Whether the letters `n` are those of some of the texts `vs`, in order."
  [n vs]
  (and (seq n)
       (contains? (reduce (fn [ends v] (into ends (keep #(when (str/starts-with? (subs n %) v) (+ % (count v)))) ends)) #{0} (remove empty? (map letters vs)))
                  (count n))))

(defn- imprints
  "`[event subfields text]` for each subfield of the publication areas `fs` that
   gives `what` (`:agents`, `:dates`) and holds the letters of `t`."
  [fmt fs what t]
  (let [l (letters t)]
    (for [{:keys [tag ind2 subfields]} fs
          :let [spec (get-in imprint-fields [fmt tag])] :when spec
          [c v] subfields :when (and (contains? (what spec) c) (seq l) (str/includes? (letters v) l))]
      [(get (:event spec) ind2) (for [[c v] subfields :when (contains? (:agents spec) c)] v) v])))

(defn imprint-name?
  "Whether the field at `locator`, a publication area of MARC `record`, names the
   agent `n`: one of its agents' subfields is that name, or that name with the
   function of distributing said of it."
  [record {:keys [tag subfields]} n]
  (let [codes (get-in imprint-fields [(source-format record) tag :agents]) l (letters n)]
    (boolean (and (seq l) (some (fn [[c v]] (and v (contains? codes c)
                                                 (or (= l (letters v)) (and (re-find distributes v) (str/includes? (letters v) l)))))
                                subfields)))))

(defn- named
  "`[main? functions]` for each agent's field of `fs` that gives the name `n`, its functions as
   `functions` knows them, `:unknown` for any other."
  [fmt fs n]
  (for [{:keys [tag subfields]} fs
        :let [main? (get-in agent-fields [fmt tag])]
        :when (and (some? main?) (made-of? (letters n) (map second subfields)))]
    [main? (for [[c v] subfields :when (or (= "4" c) (and (= :marc21 fmt) (= (if (#{"111" "711"} tag) "j" "e") c)))]
             (get-in functions [fmt (str/trim (str/replace (unaccented v) #"[.,;:]" ""))] :unknown))]))

;; --- what a source contradicts -------------------------------------------------------

(defn- date-denied? [fmt fs coded event t]
  (let [own (date-nature t) ins (imprints fmt fs :dates t)]
    (case event
      :publication  (contains? #{:copyright :manufacture :distribution :other} own)
      (:copyright :distribution)
      (not (or (= event own) (empty? ins) (and (= :copyright event) (= \t coded))
               (some (fn [[e names v]] (or (= event e (date-nature v) e) (= event e) (= event (date-nature v))
                                           (and (= :distribution event) (not= :publication e) (seq names) (every? distributor-only? names))))
                     ins)))
      false)))

(defn- agent-denied? [fmt fs event n]
  (let [ins (imprints fmt fs :agents n)
        as  (mapcat second (named fmt fs n))]
    (case event
      :distribution (and (seq ins) (not-any? (fn [[e names v]] (or (= :distribution e) (further-distributor? names v) (and (not= :publication e) (re-find distributes v)))) ins) (not (some #{:distributor} as)))
      :publication  (and (seq ins) (every? (fn [[e names v]] (or (= :distribution e) (further-distributor? names v) (and (not= :publication e) (distributor-only? v)))) ins) (not (some #{:publisher} as)))
      false)))

(defn- maker-denied? [fmt fs n]
  (let [as (named fmt fs n)]
    (and (seq as)
         (not-any? (fn [[main? fns]] (or (some #{:translator} fns) (and main? (or (empty? fns) (some #{:unknown} fns))))) as))))

(defn- words-only?
  "Whether `n` did no more, for a score of contents `cs`, than the words of it, and
   in an added entry: a musical work is its composer's."
  [fmt fs cs n]
  (let [words ({:intermarc #{"0070" "0470" "0510" "0110"} :unimarc #{"070" "480" "520"}} fmt)
        own   (filter (fn [{:keys [subfields]}] (made-of? (letters n) (map second subfields))) (filter #(get (agent-fields fmt) (:tag %)) fs))]
    (boolean (and words (cs :score) (not (cs :text)) (seq own)
                  (every? (fn [{:keys [tag subfields]}]
                            (and (not (#{["intermarc" "100"] ["intermarc" "110"] ["unimarc" "700"] ["unimarc" "710"]} [(name fmt) tag]))
                                 (when-let [ks (seq (for [[c v] subfields :when (= "4" c)] (str/trim v)))] (every? words ks))))
                          own)))))

(defn- number-denied? [fmt fs kind t]
  (let [l (letters t)
        ks (for [f fs [_ v] (:subfields f) :when (and (seq l) (str/includes? (letters v) l)) :let [k (number-kind fmt f)] :when k] k)]
    (and (seq ks) (not (some #{kind} ks)))))

(defn- subject-denied? [fmt fs relations t]
  (let [l  (letters t)
        ;; the fields whose heading it begins with, each with how much of it
        rs (for [{:keys [tag subfields]} fs
                 :let [r     (get-in subject-relations [fmt tag])
                       term  (fn [c v] (coded-terms/native-term (keyword (name fmt) (str "f" tag "_" c)) v))
                       heads (for [[c v] subfields :let [t (term c v)] :when (or t (= "a" c) (and (= "689" tag) (= "q" c)))] (letters (or t v)))
                       ;; a heading goes on with its subdivisions
                       whole (letters (str/join (for [[c v] subfields :when (re-matches #"[a-z]" c)] v)))
                       held  (filter #(and (seq %) (str/starts-with? l %)) heads)]
                 :when (and r (seq held))]
             [(apply max (count (take-while true? (map = l whole))) (map count held)) r])
        ;; `Jazz` is not what says `jazz, blues et gospel`
        most (when (seq rs) (apply max (map first rs)))]
    (and most (not-any? relations (for [[n r] rs :when (= most n)] r)))))

(defn- class-denied? [cs class]
  (not (case class
         "LinguisticObject" (some #{:text :speech} cs)
         "VisualItem"       (= #{:image} cs)
         "DigitalObject"    (= #{:data} cs)
         true)))

(defn errors
  "The errors of what an output says of MARC `record` (`claims`), each claim a
   field of the source contradicts (see the ns doc): `{:predicate :value
   :reason}`. None for a record of another format."
  [record claims]
  (when-let [fmt (source-format record)]
    (let [fs    (fields record)
          cs    (contents record fmt fs)
          coded (when (= :marc21 fmt) (some #(when (and (= :marc21/f008 (:predicate %)) (< 6 (count (str (:value %))))) (nth (:value %) 6)) (:assertions record)))]
      (distinct
       (for [[what detail t] claims
             :let [[p why] (case what
                             :date    (when (date-denied? fmt fs coded detail t) [:canon/date :event-of-date])
                             :agent   (when (agent-denied? fmt fs detail t) [:canon/agent :event-of-agent])
                             :name    (when (nameless? t) [:canon/agent :no-name])
                             :maker   (when (or (maker-denied? fmt fs t) (and (= :work detail) (words-only? fmt fs cs t))) [:canon/agent :no-maker])
                             :number  (when (number-denied? fmt fs detail t) [:canon/identifier :kind-of-number])
                             :subject (when (subject-denied? fmt fs detail t) [:canon/subject :relation-of-subject])
                             :class   (when (class-denied? cs t) [:rdf/type :resource-class]))]
             :when p]
         {:predicate p :value t :reason why})))))

;; --- what an output says -----------------------------------------------------------------

(defn- local [e] (some-> (:tag e) name))
(defn- kids ([e] (filter map? (:content e))) ([e n] (filter #(= n (local %)) (kids e))))
(defn- all [e] (tree-seq map? kids e))
(defn- attr [e k] (get-in e [:attrs k]))
(defn- text [e] (str/trim (apply str (filter string? (tree-seq map? :content e)))))

(defn- mods-claims [e]
  (case (local e)
    "originInfo" (let [ev ({nil :publication "publication" :publication "distribution" :distribution "copyright" :copyright} (attr e :eventType))]
                   (concat (for [k (kids e "publisher") c [[:name nil] [:agent ev]]] (conj c (text k)))
                           (for [k (kids e "copyrightDate")] [:date :copyright (text k)])
                           (for [k (kids e "dateIssued")] [:date :publication (text k)])
                           (for [k (kids e "dateOther") :when (= "distribution" (attr k :type))] [:date :distribution (text k)])))
    "name"       [[:name nil (str/join ", " (map text (remove #(attr % :type) (kids e "namePart"))))]]
    "identifier" (when-let [k (#{"isbn" "issn" "ismn" "isrc" "ean"} (attr e :type))] [[:number (keyword k) (text e)]])
    "subject"    (for [k (take 1 (kids e)) :when (not (#{"cartographics" "hierarchicalGeographic"} (local k)))] [:subject #{:about :index} (text k)])
    "genre"      [[:subject #{:form} (text e)]]
    nil))

(defn- dc-claims [e]
  (case (local e)
    ("creator" "contributor" "publisher") [[:name nil (text e)]]
    "subject" [[:subject #{:about :index} (text e)]]
    "type"    [[:subject #{:form} (text e)]]
    nil))

(defn- marc21-claims
  "What MARC 21 field `e` says, as `claims`. The date of a 264 of a publication is
   as it is transcribed, its mark with it (`DL 2015`), and says what it is of."
  [e]
  (when (= "datafield" (local e))
    (let [tag (attr e :tag) ind1 (attr e :ind1) ind2 (attr e :ind2)
          of  (fn [& cs] (for [s (kids e "subfield") :when ((set cs) (attr s :code))] (text s)))]
      (cond
        (= "264" tag) (let [ev ({"1" :publication "2" :distribution "4" :copyright} ind2)]
                        (concat (for [n (of "b")] [:agent ev n]) (for [d (of "c") :when (not= :publication ev)] [:date ev d])))
        (#{"020" "022" "024"} tag) (when-let [k ({"020" :isbn "022" :issn "0240" :isrc "0242" :ismn "0243" :ean} (if (= "024" tag) (str tag ind1) tag))]
                                     (for [n (of "a" "y" "z")] [:number k n]))
        (re-matches #"[17](?:00|10|11|20)" tag) (for [n (of "a")] [:name nil n])
        :else (when-let [r (get-in subject-relations [:marc21 tag])] (for [t (take 1 (of "a"))] [:subject #{r} t]))))))

(defn- labels [m k] (keep #(get % "_label") (get m k)))

(defn- linked-art-claims [d]
  (let [did (fn [m k] (concat (labels m k) (when (get m "referred_to_by") (keep #(when-not (some #{"Life Dates Statement"} (map (fn [t] (get t "_label")) (get % "classified_as"))) (get % "content")) (get m "referred_to_by")))))]
    (concat
     [[:class nil (get d "type")]]
     (for [e (get d "used_for") :let [ev ({"Publishing" :publication "Distributing" :distribution} (first (labels e "classified_as")))]
           c (concat (for [n (did e "carried_out_by") w [[:name nil] [:agent ev]]] (conj w n))
                     (for [n (get-in e ["timespan" "identified_by"])] [:date ev (get n "content")]))]
       c)
     (for [n (labels (get d "created_by") "carried_out_by") w [:name :maker]] [w nil n])
     (for [i (get d "identified_by") l (labels i "classified_as") :let [k ({"ISBN" :isbn "ISSN" :issn} l)] :when k] [:number k (get i "content")])
     (for [t (labels d "about")] [:subject #{:about} t])
     (for [t (get d "classified_as") :when (some #{"Genre"} (labels t "classified_as"))] [:subject #{:form} (get t "_label")])
     (for [s (get d "referred_to_by") l (labels s "classified_as") :when (= "Copyright Statement" l)] [:date :copyright (get s "content")]))))

(defn claims
  "What `output`, of target `to`, says of its resource that `errors` judges:
   `[what detail text]`. Nil for a target not read here; RDF is read by
   `rdf-claims`. MARC 21 written from MARC 21 (`same?`) keeps its imprint as its source has
   it, and claims nothing by it."
  [to output same?]
  (when-not (str/blank? output)
    (case to
      (:dc :mods :marc21)
      (let [root (try (rx/parse-str output) (catch Exception _ nil))]
        (for [e (if (= :mods to) (mapcat kids (filter #(= "mods" (local %)) (all root))) (all root))
              c ((case to :dc dc-claims :mods mods-claims :marc21 marc21-claims) e)
              :when (not (and same? (= :marc21 to) (#{:date :agent} (first c))))]
          c))
      :linked-art (mapcat #(linked-art-claims (json/read-str %)) (remove str/blank? (str/split-lines output)))
      nil)))

(def ^:private crm "http://www.cidoc-crm.org/cidoc-crm/")
(def ^:private lrmoo "http://iflastandards.info/ns/lrm/lrmoo/")

(defn rdf-claims
  "What an RDF output whose triples are `facts`, `[s p term]`, a term `[:iri i]` or `[:lit v ..]`,
   says of its resource that `errors` judges, as `claims`."
  [facts]
  (let [out   (reduce (fn [m [s p [_ o]]] (update m [s p] (fnil conj []) o)) {} facts)
        get*  (fn [s p] (get out [s p]))
        pairs (fn [p] (for [[[s q] os] out :when (= q p) o os] [s o]))
        names (fn [n] (mapcat #(get* % (str crm "P190_has_symbolic_content")) (get* n (str crm "P1_is_identified_by"))))
        did   (fn [e] (mapcat names (get* e (str crm "P14_carried_out_by"))))
        dated (fn [e] (mapcat #(get* % (str crm "P82_at_some_time_within")) (get* e (str crm "P4_has_time-span"))))
        event (fn [e ev] (concat (for [n (did e) w [[:name nil] [:agent ev]]] (conj w n)) (for [d (dated e)] [:date ev d])))]
    (distinct
     (concat
      (mapcat (fn [[e _]] (event e :publication)) (pairs (str lrmoo "R24_created")))
      (mapcat (fn [[e _]] (when (some #{"Distributing"} (mapcat names (get* e (str crm "P2_has_type")))) (event e :distribution))) (pairs (str crm "P16_used_specific_object")))
      (for [[p level] [["R17_created" nil] ["R16_created" :work]] [e _] (pairs (str lrmoo p)) n (did e) w [:name :maker]] [w level n])
      (for [[_ o] (pairs (str crm "P129_is_about")) n (take 1 (names o))] [:subject #{:about} n])
      (for [[s o] (pairs (str lrmoo "R3_is_realised_in")) x [s o] t (get* x (str crm "P2_has_type")) n (take 1 (names t))] [:subject #{:form} n])
      (for [[_ o] (pairs (str crm "P67i_is_referred_to_by"))
            :when (some #{"Copyright Statement"} (mapcat names (get* o (str crm "P2_has_type"))))
            t (get* o (str crm "P190_has_symbolic_content"))]
        [:date :copyright t])))))
