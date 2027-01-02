(ns palomar.plugins.events
  "Publication and production events (ADR 0036): what a MARC 260/264, a
   UNIMARC 210/214 or an INTERMARC 260 states — that a Manifestation was
   published, or produced, at a place, by an agent, at a date — as CIDOC-CRM
   and LRMoo structure instead of three unrelated strings.

   One event per source field occurrence:

     F30_Manifestation_Creation —R24_created→ the record's Manifestation
       —P4_has_time-span→ E52_Time-Span —P82_at_some_time_within→ \"1994-\"
       —P7_took_place_at→ E53_Place (named)
       —P14_carried_out_by→ E39_Actor (named)

   The Place and the Actor are named, not identified: a field gives a name,
   and two records' \"Paris\" or \"Gallimard\" may be different places or
   publishers. So each is scoped to the Manifestation (keyed by it and the
   matching form of the name, ADR 0041); saying two are one is an alignment's
   job (ADR 0032), not a key's. The event and its time-span are keyed by the
   Manifestation and the field occurrence. A field states the kind of
   event by its tag, or by its second indicator (MARC 264: 0 production, 1
   publication; UNIMARC 214: 0 publication, 1 production; INTERMARC 260: 1 publication, 2 and 4
   distribution); a distribution, manufacture or copyright
   statement is not an F30 and makes no event. A field that gives several names
   and dates is read group by group (`part-events`): a name whose transcribed
   function says that it distributes (`distrib. Abeille musique`, `Belin
   [diff.]`) is no publisher, and a copyright, legal deposit or recording date
   is no date of publication; neither is a part of the event, and a field whose
   every name is a distributor's states none. The names and places left are of
   one event, as an edition shared by two publishers is created once (R24 is
   one to many). The claims are `:asserted`: the
   field states the event, and each claim is scoped to its record, so none
   guesses an identity (ADR 0042, amending ADR 0036, where they were
   `:proposed`). Each carries the source evidence of the subfield it came
   from (ADR 0031).

   The spoke's own mappings are untouched: the date still becomes `:canon/date`,
   the publisher a `:canon/agent`. The events are a view the projection adds,
   read from the native fields, so they need a spoke that keeps its field
   fragments (the MARC family). MODS, whose importer reads neither the place
   nor the event type, makes none yet."
  (:require [clojure.string :as str]
            [palomar.model :as model]
            [palomar.plugins.content :as content]
            [palomar.plugins.imprint-names :as imprint-names]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.transforms :as tx]
            [palomar.runtime :as runtime]
            [palomar.rules :as rules]
            [palomar.text :as text]))

(def field-events
  "Native namespace → field tag → how the field states an event: `:kind`, a
   keyword or a map from the second indicator to one (`:else`, any other
   indicator's; `field-kind`), of which only `event-kinds` make an event; `:unpublished`, the kind of the field of a
   record that types its resource as unpublished; and the subfield codes
   of the `:place`, `:agent` and `:date`, which `:transcribed` and `:misplaced`
   change for a field whose locator has that key."
  ;; the imprint of a resource MARC 21 types as unpublished records its
  ;; production (`:unpublished`, ADR 0136)
  {"marc21"    {"260" {:kind :publication :unpublished :production :place "a" :agent "b" :date "c"}
                "264" {:kind {"0" :production "1" :publication} :place "a" :agent "b" :date "c"}}
   ;; a 210 of second indicator 1 describes a resource not published (ADR 0128)
   "unimarc"   {"210" {:kind {"1" nil :else :publication} :unpublished nil :place "a" :agent "c" :date "d"}
                ;; not the values of a MARC 21 264, whose 0 is the production
                ;; and 1 the publication (the BnF's UNIMARC (B) manual, ADR 0181)
                "214" {:kind {"0" :publication "1" :production "2" :distribution "3" :manufacture}
                       :place "a" :agent "c" :date "d"}}
   ;; an INTERMARC 260 says its event by its second indicator: 1 a
   ;; publication, 2 and 4 a distribution; of none, the address, as a MARC
   ;; 21 260. 261 is a production, 263 a further address, as the BnF
   ;; converts each to UNIMARC (ADR 0190). The 260 of a manuscript or of a made
   ;; thing is of its production
   "intermarc" {"260" {:kind {"1" :publication "2" nil "4" nil :else :publication} :unpublished :production :place "a" :agent "c" :date "d"
                       ;; beside its own words, `$r`, the elements as the catalogue has
                       ;; them; a date and a place each in the other's place are neither
                       ;; (`intermarc/imprint-form`)
                       :transcribed {:place "e" :agent "f"} :misplaced {:place nil :agent nil :date nil}}
                "261" {:kind :production :place "a" :agent "c" :date "d"}
                "263" {:kind :publication :place "a" :agent "c" :date "d"}}})

(def event-kinds
  "The event kinds that make an F30 Manifestation Creation."
  #{:publication :production})

(defn clean
  "A transcribed value without its ISBD punctuation and brackets: `[Forbach ]`
   and `Washington, D.C. :` name the places Forbach and Washington, D.C. A
   parenthesis that wraps the whole value, or opens or closes it unmatched,
   goes too (`(S. l. n. d.)`, `(S. l.`, ADR 0114); one inside the value
   stays (`Washington (D.C.)`)."
  [s]
  (let [v (-> (str s) (str/replace #"[\[\]]" "") (str/replace #"(?<![\s:;,/=])[\s:;,/=]+$" "") str/trim)
        v (cond (and (str/starts-with? v "(") (str/ends-with? v ")")) (subs v 1 (dec (count v)))
                (and (str/starts-with? v "(") (not (str/includes? v ")"))) (subs v 1)
                (and (str/ends-with? v ")") (not (str/includes? v "("))) (subs v 0 (dec (count v)))
                :else v)
        v (str/trim (str/replace v #"(?<![\s:;,/=])[\s:;,/=]+$" ""))]
    (when-not (str/blank? v) v)))

(def unnamed?
  "`transforms/unnamed?`: whether a transcribed place or agent is none."
  tx/unnamed?)

(def ^:private undated-forms
  "The formulas a cataloguer transcribes for a date the resource does not
   give (ISBD, RDA, AACR2, RAK, in the corpora's languages), as their
   letters alone, lower-cased and unaccented: \"s.d.\", \"[n.d.]\", \"(s. d.)\",
   \"s.a.\", \"o.J.\", \"sine anno\", \"sans date\", \"date of publication not
   identified\", \"date de publication non identifiée\" (ADR 0150)."
  #{"sd" "nd" "sa" "oj" "snd" "sinedato" "sineanno" "sansdate" "nodate" "ohnejahr" "ohnejahresangabe"
    "dateofpublicationnotidentified" "dateofproductionnotidentified" "dateofdistributionnotidentified"
    "dateofmanufacturenotidentified" "datedepublicationnonidentifiee" "datedepublicationnonidentifie"
    "datedeproductionnonidentifiee" "datedediffusionnonidentifiee" "datedefabricationnonidentifiee"
    "undated" "datenotidentified" "dateunknown" "dateofpublicationunknown" "sf" "sinfecha" "sinano"
    "fechadepublicacionnoidentificada" "fechadeproduccionnoidentificada" "fechadedistribucionnoidentificada"
    "fechadefabricacionnoidentificada" "fechanoidentificada"
    "datenonidentifiee" "erscheinungsjahrnichtermittelbar" "erscheinungsdatumnichtermittelbar"})

(defn undated?
  "True when the transcribed date `s` says the resource gives no date
   (`undated-forms`): it bounds no time, and no time-span is made of it
   (ADR 0150). An abbreviation counts only with its full stops (`s.d.`,
   `n.d.`, not `sd`)."
  [s]
  (let [letters (-> (java.text.Normalizer/normalize (text/lower (str s)) java.text.Normalizer$Form/NFD)
                    (str/replace #"[^a-z]" ""))]
    (and (contains? undated-forms letters)
         (not (re-find #"\d" (str s)))
         (or (< 5 (count letters)) (str/includes? (str s) ".")))))

(def ^:private distributes #"(?iu)(?<!\p{L})(?:distrib(?:\.|u[eé]|ut(?:eur|or|ed|ion)|(?!\p{L}))|diff(?:us[eé]|\.)|vertrieb|auslieferung)")

(def ^:private publishes
  "What says that a name with a distributor's function publishes or produces too:
   `[éd., distrib.]`."
  #"(?iu)(?<!\p{L})(?:[eé]d(?:\.|it)|publ|pub\.|prod|verl)")

(def ^:private function-before
  "A distributor's function set before the name it says it of, as it opens a
   transcribed name: `distrib. X`, `distributed by X`, `distributed [...] by X`,
   `distribué en France par X`, `distribuido por X`, `vertrieb durch X`, `diff. X`,
   `diffusion : X`, `distribution X`."
  #"(?iu)^(?:(?-i:distribution)\s+(?=\p{Lu})|(?-i:diffusion)\s+(?=\p{Lu})|(?:distribu[ií][dt][oa]s?|difundid[oa]s?|diffus[oa])\s+(?:[^:;]{0,60}?\b)?(?:por|da|dal|dalla|pela|pelo|per)\b|vertrieb(?:en)?\s*(?::|(?:durch|von|bei)\b)|distrib\.(?:\s+(?:by|par)\b)?|distribu[eé]e?s?(?!\p{L})[^:;]{0,60}?\bpar\b|distributed\b(?:[^:;]{0,60}?\bby\b)?|distributeur\b\s*:|diff\.(?:\s+par\b)?|diffus[eé]e?s?(?!\p{L})[^:;]{0,60}?\bpar\b|diffusion\s*:|distribution\s*:)\s*")

(def ^:private function-after
  "A function set apart after the name it says it of: in brackets of its own
   that hold nothing but words of functions (`X [distrib.]`, `X [prod.
   délégué]`, `X (éd., diff.)`), or `X distrib.`."
  (let [word "(?:vertrieb|auslieferung|distrib(?:\\.|ut(?:eur|rice|or|ion)s?)?|diff(?:\\.|useur|usion)?|prod(?:\\.|uct(?:eur|rice|or)s?)?|[eé]d(?:\\.|it(?:\\.|eur|or)s?)?|publ(?:\\.|isher)?|d[eé]l[eé]gu[eé]e?s?|ex[eé]cuti(?:f|ve)s?|associ[eé]e?s?)"]
    (re-pattern (str "(?iu)(?<!\\s)\\s*(?:[\\[(]\\s*" word "(?:(?:\\s*[,;&/]\\s*|\\s+(?:et|and)\\s+|\\s+)" word ")*\\s*[\\])]|\\sdistrib\\.?)\\s*[:;,]?\\s*$"))))

(defn- unwrapped
  "`s` without the one pair of square brackets that encloses the whole of it,
   other brackets within (`[Arrow films [distrib.]]`)."
  [s]
  (let [[_ in] (re-matches #"(?s)\s*\[(.*)\]\s*" s)
        depths (reductions (fn [d c] (case c \[ (inc d) \] (dec d) d)) 0 in)]
    (if (and in (str/includes? in "[") (not-any? neg? depths)) in s)))

(defn distributor?
  "Whether the transcribed name `s` says of its agent that it distributes, and
   nothing more: a function set apart from the name, before it (`distrib. X`,
   `distributed by X`, `diff. X`) or after it (`X [distrib.]`, `X (diff.)`). A
   name that holds the word is a name (`Association pour la diffusion du
   patrimoine`), and one with two functions (`[éd., distrib.]`) is the
   publisher too."
  [s]
  (let [v     (str/trim (str/replace (str s) #"^[\s\[(]+" ""))
        ;; in brackets that hold nothing but functions: another name there is of the one
        ;; who distributes (`Edilivre (distrib. Hachette)`)
        after (re-find function-after (unwrapped (str s)))]
    (boolean
     (or (re-find function-before v)
         (re-find #"(?iu)\sdistrib\.?\s*$" v)
         (and after (re-find distributes after) (not (re-find publishes after)))))))

(defn- apart?
  "Whether the distributor's name `s` has its function as a formula set apart from it
   (`diff. X`, `distribué par X`, `X [distrib.]`), not as its first word (`Distributed Art
   Publishers`)."
  [s]
  (let [v (str/trim (str/replace (str s) #"^[\s\[(]+" "")) m (re-find function-before v)]
    (boolean (or (and m (re-find #"(?iu)[.:]|(?<!\p{L})(?:by|par|por|pela|pelo|da|dal|dalla|per|durch|von|bei)\s*$" m))
                 (re-find function-after (unwrapped (str s)))
                 (re-find #"(?iu)\sdistrib\.?\s*$" v)))))

(def ^:private second-agent
  "A distributor's function set after a name and before another one: `Le Seuil,
   diff. Belin`, `Le Seuil [distrib. Sodis]`."
  #"(?<![\s,;:/\[(])\s*[,;:/\[(][\s,;:/\[(]*(?iu:distrib(?:\.|u(?:[eé]|tion|teur))|distributed|diff(?:\.|us(?:[eé]|ion|eur)))(?iu:\s+(?:by|par))?[\s:]+\p{Lu}")

(def no-name
  "What opens, or is, a transcribed statement that is a phrase and not a name: a
   function (`imp. de L. Parent`, `typis Congregationis`), a relation (`chez
   l'auteur`, `apud C. Bilanconum`), someone whose name is not there
   (`l'auteur`, `éditeurs divers`). Words a firm's name begins with too (`Pour la
   science`, `Impr. Lussaud`) open a phrase in lower case only."
  (re-pattern (str "(?u)(?:impr?\\.|[Ii]mpr?\\. d[eu]s?\\b|(?i:imprim[eé]e?s? (?:par|chez)\\b|printed\\b|gedruckt\\b|t[yi]p\\.|typis\\b|litt?eris\\b|litt\\.|lith\\.|excud|ex (?:off|typ)|"
                   "apud\\b|(?:impensis|sump?tibus|expensis)\\b|ap?presso\\b|nak[łl]adem\\b|na tipogr|en casa de\\b|a costa de\\b|aux? d[eé]pens\\b|"
                   "se (?:vend|trouve)|chez\\b|per\\b|por\\b|par\\b|bei\\b|bey\\b|distribu(?:[eé]|ted)e?s?(?!\\p{L})|diffus[eé]e?s?(?!\\p{L}))|(?:for|by|to|pour)\\b).*|"
                   "(?i:(?:(?:l['’]|the |les? |der |el )?(?:auteurs?|authors?|artistes?|artists?|autor|verfasser)|(?:(?:noms|[eé]diteurs|libraires|publishers) )?divers|s\\.\\s?n\\.?\\s?,.*))")))

(defn agent-name
  "The name of the agent the transcribed publisher statement `s` names, clean
   (`clean`) and without the function it is given there (`distrib. Abeille
   musique` is Abeille musique, `Téléota [prod. délégué]` Téléota): the
   function is what the agent did, and no part of its name. A firm's name may
   hold the word (`Hachette diffusion`): it is kept whole. Nil when nothing is
   left, and for a statement of two agents (`Le Seuil, diff. Belin`), the name of
   neither, nor for what is no plain name (`no-name`, `imprint-names/agent?`): it is
   transcribed, and who it means is not said (`unidentified`)."
  [s]
  (let [v (str/replace (unwrapped (str s)) function-after "")
        [_ open body] (re-matches #"(?s)([\s\[(]*)(.*)" v)]
    (when-not (re-find second-agent body)
      (let [n (clean (str open (str/replace body function-before "")))]
        (when (and n (not (re-matches no-name n)) (imprint-names/agent? n)) n)))))

(defn place-name
  "The name of the place the transcribed statement `s` names, clean (`clean`). Nil
   when it is no plain name (`imprint-names/place?`): a phrase (`impr. en Espagne`), a
   street, a name with the rest of an imprint (`Paris : Diapofilm, 1979`). It is
   transcribed, and no place is identified by it (`unidentified`)."
  [s]
  (let [n (clean s)] (when (and n (imprint-names/place? n)) n)))

(defn unidentified
  "Why the transcribed text `s` of `kind` (`:place`, `:agent`, and those of a manufacture,
   `:theatre`) identifies no place or nobody, as a reason, or nil: it is no plain name
   (`place-name`, `agent-name`), and no formula that says there is none (`unnamed?`)."
  [kind s]
  (let [n (clean s)]
    (when (and n (not-empty (text/norm n)) (not (unnamed? n)))
      (case kind
        (:place :manufacture-place)
        (when-not (place-name s) (str (pr-str s) " is transcribed, and is no plain name of a place: no place is identified by it"))
        (:agent :manufacturer :theatre)
        (when-not (agent-name s) (str (pr-str s) " is transcribed, and is no plain name: nobody is identified by it"))
        nil))))

(def ^:private year
  "A year as a date statement transcribes it, in brackets or not, whole or not
   (`1998`, `[199?]`, `19..`), with the one that ends its period when it has one
   (`1998-1999`, `1998-`)."
  "\\[?\\d{2}(?:\\d{2}|\\d[.?-]|\\.\\.)\\]?(?:\\s?[-/]\\s?(?:\\[?\\d{2,4}\\]?)?)?")

(def ^:private day
  "What may stand between a mark and its year: `en`, `:`, a day, a month, a
   quarter (`D.L. 4e trim. 1998`)."
  (str "(?:(?:en|le|in|:)\\s?)?(?:\\d{1,2}(?:er|st|nd|rd|th)?\\s)?"
       "(?:(?:\\d(?:er|e|[eè]me)\\s)?trim(?:\\.|estre)?\\s|(?:janv|f[eé]vr?|mars|avr|mai|juin|juil|ao[uû]t|sept|oct|nov|d[eé]c|jan|feb|mar|apr|may|june?|july?|aug)\\p{L}{0,6}\\.?\\s)?"))

(def date-marks
  "What a date statement may write by a year to say that it is not a date of
   publication: `[nature mark ..]`, each mark a regular expression of the whole
   word, symbol or abbreviation (case aside). A mark stands before its year, or
   after it in brackets that hold nothing else. A single letter is a mark with
   no full stop: `c1998` is a copyright, `c. 1850` a date about 1850.

   - `:copyright`: `cop.`, `copyright`, `©`, `(c)`, `c`; of a recording, `℗`,
     `(p)`, `P`;
   - `:distribution`: `distrib.`;
   - `:manufacture`, the printing: `impr.`, `imp.`, `imprimé`, `achevé
     d'imprimer`, `printed`, `printing`;
   - `:unspecified`, which no target has a name for: a legal deposit (`DL`,
     `D.L.`, `DLE`, `dépôt légal`), a recording (`enr.`, `enregistré`), a
     production (`prod.`)."
  [[:copyright    "cop\\.?(?: film)?" "copr\\.?" "copyright" "©" "℗" "\\([cp]\\)" "[cp](?!\\.)"]
   [:distribution "distrib\\.?"]
   [:manufacture  "impr?\\.?" "imprim[eé]e?s?" "impression" "ach(?:\\.|ev[eé]e?) d['’]impr(?:\\.|imer)?" "print(?:ed|ing)"]
   [:unspecified  "d\\.? ?l\\.?(?: ?e\\.?)?" "d[eé]p[oô]t l[eé]gal" "enr\\.?" "enregistr(?:[eé]e?s?|ements?)" "prod\\.?"]])

(def ^:private marked-dates
  "`[nature pattern]` of each nature of `date-marks`: one of its marks with its
   year, before it, in brackets after it, or (`1998 printing`) alone after it."
  (for [[nature & marks] date-marks
        :let [m (str "(?:" (str/join "|" marks) ")")]]
    [nature (re-pattern (str "(?iu)(?<![\\p{L}\\p{N}.])(?:" m "(?![\\p{L}])\\s?-?" day year
                             "|" year "\\s?[\\[(]\\s?" m "(?![\\p{L}])\\s?" day "[\\])]"
                             (when (= :manufacture nature) (str "|" year "\\sprinting(?!\\p{L})")) ")"))]))

(defn date-nature
  "What the transcribed date `s` of a publication area dates, when every year
   in it has a mark (`date-marks`) that says it is not that of the publication:
   `:copyright`, `:distribution`, `:manufacture`, or `:unspecified`, which two
   marks of two natures are as well (`DL 1998, cop. 1997`). Nil for any other
   date: one with no mark, and one that gives a year of no mark too (`1999,
   cop. 1998`)."
  [s]
  (let [s     (str/replace (str s) #"\s+" " ")
        [bare found] (reduce (fn [[v ks] [k re]] (let [w (str/replace v re " ")] [w (cond-> ks (not= v w) (conj k))]))
                             [s []] marked-dates)]
    (when (and (seq found) (not (re-find #"\d{2}" bare)))
      (if (next found) :unspecified (first found)))))

(defn- groups
  "The indexes of the `parts` of a publication area (`part-events`), group by
   group: a place, or several, with the names that follow and their date (`Paris
   : A ; Lyon : B, 1998`)."
  [parts]
  (first
   (reduce (fn [[gs named?] i]
             (let [k (:kind (parts i))]
               (if (and (= :place k) named?)
                 [(conj gs [i]) false]
                 [(conj (pop gs) (conj (peek gs) i)) (boolean (or named? (#{:agent :date} k)))])))
           [[[]] false] (range (count parts)))))

(defn part-events
  "What each of the `parts` of a publication area (`{:kind :text}`, kinds `:place`,
   `:address`, `:agent`, `:date` and any other, in the source's order) is of,
   when its own words say so and it is not what its field states: one of
   `:distribution`, `:copyright`, `:manufacture`, `:unspecified`, or nil, by
   part, in order.

   `event` is what the field states of itself, by an indicator: of a field that says it is
   of a publication, a name is a publisher, whatever its words (`Distributed Art
   Publishers`, `Diff. CDE`); but one after a publisher's, with its function set apart
   (`apart?`), adds who distributes to it (`Freytag & Berndt`, `[diff. Cartothèque EGG]`).

   The parts are read by group (`groups`). A distributor is one by its own name
   (`distributor?`); its place is the distribution's when no other name of its
   group is there; a date is of what it says (`date-nature`), else of the
   distribution when every name of the field distributes."
  [parts event]
  (let [parts  (vec parts)
        agents (fn [is] (filter #(= :agent (:kind (parts %))) is))
        named  (fn [i] (distributor? (:text (parts i))))
        dist?  (fn [i] (and (named i)
                            (or (not= :publication event)
                                (and (apart? (:text (parts i))) (some (complement named) (agents (range i)))))))
        all?   (fn [is] (let [as (agents is)] (and (seq as) (every? dist? as))))
        whole? (all? (range (count parts)))]
    (into [] (for [g (groups parts) i g
                   :let [{:keys [kind text]} (parts i)]]
               (case kind
                 :agent            (when (dist? i) :distribution)
                 (:place :address) (when (all? g) :distribution)
                 :date             (or (date-nature text) (when whole? :distribution))
                 nil)))))

(defn part-groups
  "The `parts` of a publication area (`part-events`) in the groups that say who
   published where, `[[part ..] ..]`, when it tells several apart: each of two
   groups or more names a place and an agent of its own, and not all the same
   place (`Cambridge : A ; Mainz : B, 1997`). Nil when it does not. A date that closes the area is the last
   group's as the source writes it, and dates them all."
  [parts]
  (let [parts (vec parts)
        gs    (mapv #(mapv parts %) (groups parts))
        says  (fn [g k] (keep #(when (= k (:kind %)) (not-empty (text/norm (or (clean (:text %)) "")))) g))]
    (when (and (< 1 (count gs)) (every? #(and (seq (says % :place)) (seq (says % :agent))) gs)
               (not (apply = (map #(set (says % :place)) gs))))
      gs)))

(defn- occurrences
  "The event-stating field occurrences of `record`: `{:fragment id :tag t
   :locator loc :subfields {code [[value evidence]…]}}`, in fragment order."
  [record]
  (let [locs (into {} (map (juxt :id :locator)) (:fragments record))
        hits (for [a (:assertions record)
                   :let [p (:predicate a)
                         [_ tag code] (when (keyword? p) (re-matches #"f(\d{3})_(.)" (name p)))
                         spec (get-in field-events [(namespace p) tag])]
                   :when (and spec (string? (:value a)) (not (model/out-of-force? a)))
                   ev (model/evidence-of a)
                   :when (:fragment ev)]
               {:fragment (:fragment ev) :tag tag :ns (namespace p) :code code :value (:value a) :ev ev})]
    (for [[fid hs] (group-by :fragment hits)
          :let [{:keys [tag ns]} (first hs)]]
      {:fragment  fid
       :tag       tag
       :spec      (let [spec (get-in field-events [ns tag]) loc (locs fid)]
                    (merge spec (when (:transcribed loc) (:transcribed spec)) (when (:misplaced loc) (:misplaced spec))))
       :locator   (locs fid)
       ;; every occurrence of a code, in order: a 260 may name two places and
       ;; two publishers, and each is part of the event
       :subfields (reduce (fn [m {:keys [code value ev]}] (update m code (fnil conj []) [value ev]))
                          {} hs)})))

(defn- stated-event
  "The event the field of spec `spec` says it is of by its second indicator;
   nil for one that says none (a 210, a 260 of none), and for the 260 of what was made and
   not published."
  [spec {:keys [ind2 unpublished]}]
  (let [k (when-not (and unpublished (contains? spec :unpublished)) (:kind spec))] (when (map? k) (get k ind2))))

(defn- rank-of
  "The rank evidence `ev` gives its subfield among those of its code in the field,
   from 1: the last index of its XPath (`palomar.plugins.marcxml`)."
  [ev]
  (or (some->> ev :selector :value (re-find #"\[(\d+)\]$") second parse-long) 1))

(defn- ranked
  "`subfields`, `[[code value] ..]`, as `[code value rank]`, the rank `rank-of`
   reads: one that is not read has none."
  [subfields]
  (first (reduce (fn [[acc seen] [c v]]
                   (let [n (when (some? v) (inc (get seen c 0)))]
                     [(conj acc [c v n]) (cond-> seen n (assoc c n))]))
                 [[] {}] subfields)))

(defn- own-parts
  "Field occurrence `occ` with the subfields that are of the event its field
   states (`part-events`), each known by its place in the field and not by its
   text: the town of a publisher is often that of his distributor too; `:distributed?`, whether its every name is a
   distributor's; and `:groups`, those parts group by group when the field tells
   several publishers apart (`part-groups`)."
  [{:keys [spec locator] :as occ}]
  (let [event  (stated-event spec locator)
        kinds  (into {} (for [k [:place :agent :date] :when (get spec k)] [(get spec k) k]))
        parts  (for [[c v n] (ranked (:subfields locator)) :let [k (kinds c)] :when k] {:kind k :code c :rank n :text (str/trim (str v))})
        said   (map (fn [p e] (assoc p :of e)) parts (part-events parts event))
        others (into #{} (comp (filter :of) (map (juxt :code :rank))) said)]
    (-> occ
        (assoc :distributed? (let [as (filter #(= :agent (:kind %)) parts)] (boolean (and (not= :publication event) (seq as) (every? #(distributor? (:text %)) as))))
               :groups       (part-groups (remove :of said)))
        (update :subfields (fn [m] (into {} (for [[c vs] m] [c (vec (remove #(others [c (rank-of (second %))]) vs))])))))))

(defn field-kind
  "The event kind field spec `spec` (`field-events`) states for second
   indicator `ind2`: its `:kind`, or, a map, its entry for `ind2`, else its
   `:else`."
  [spec ind2]
  (let [k (:kind spec)] (if (map? k) (get k ind2 (:else k)) k)))

(defn- kind-of [{:keys [spec locator distributed?]}]
  (if distributed?
    :distribution
    (if (and (:unpublished locator) (contains? spec :unpublished))
      (:unpublished spec)
      (field-kind spec (:ind2 locator)))))

(defn- makers
  "The production makers of the rule over record `rid`: `:claim`, a claim
   `[s p v evidence]`, `:entity`, an entity `[id kind key]`, `:time`, the
   productions of the time-span of event `e` of the dates `[[text evidence] ..]`,
   and `:node`, those of the node of a name `[name evidence]` of `manif` linked
   from `e`."
  [rid manif]
  (let [prov   (fn [ev] (cond-> {:pass :infer :rule :rule.events/manifestation-creation :derivation [rid]}
                          ev (assoc :evidence [ev])))
        claim  (fn [s p v ev] {:kind  :assertion
                               :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                        :provenance (model/provenance (prov ev))})})
        entity (fn [id kind key] {:kind :entity :value (model/entity {:id id :kind kind :key key
                                                                      :provenance (model/provenance (prov nil))})})]
    {:claim claim :entity entity
     :time  (fn [e dates]
              (when (seq dates)
                (let [tkey [e (mapv first dates)] ts (model/mint-entity-id :crm/E52_Time-Span tkey)]
                  (into [(entity ts :crm/E52_Time-Span tkey)
                         (claim e :crm/P4_has_time-span (model/reference ts) (second (first dates)))]
                        (for [[d ev] dates] (claim ts :crm/P82_at_some_time_within d ev))))))
     :node  (fn [e kind link [n ev]]
              (let [k [manif (text/norm n)] id (model/mint-entity-id kind k)]
                [(entity id kind k)
                 (claim e link (model/reference id) ev)
                 (claim id :crm/P190_has_symbolic_content n ev)]))}))

(defn- named
  "The names of `kind` (`:place`, `:agent`) among the transcribed `[text
   evidence]` pairs, without the formulas that name none."
  [kind pairs]
  (distinct (for [[v ev] pairs
                  :let [c (if (= :agent kind) (agent-name v) (place-name v))]
                  :when (and c (not-empty (text/norm c)) (not (unnamed? c)))]
              [c ev])))

(defn- event-productions
  "The productions of one field occurrence `occ` about Manifestation `manif`:
   the event, one time-span carrying every date of the field, and a Place and
   an Actor for every place and agent it names. When the field tells several
   publishers apart (`:groups`), each one's place is in the part of the event
   it carried out (P9, an E7), and the event itself has no place: of two
   publishers and two places it would not say who was where."
  [rid manif {:keys [spec subfields fragment groups]}]
  (let [{:keys [claim entity time node]} (makers rid manif)
        ekey   [manif fragment]
        event  (model/mint-entity-id :lrmoo/F30_Manifestation_Creation ekey)
        of     (fn [k] (get subfields (get spec k)))
        ;; a formula for no date is no date (ADR 0150)
        dates  (distinct (for [[v ev] (of :date)
                               :let [d (some-> v str/trim not-empty)]
                               :when (and d (not (undated? d)))]
                           [d ev]))
        place  (fn [e pairs] (mapcat #(node e :crm/E53_Place :crm/P7_took_place_at %) (named :place pairs)))
        agent  (fn [e pairs] (mapcat #(node e :crm/E39_Actor :crm/P14_carried_out_by %) (named :agent pairs)))]
    (concat
     [(entity event :lrmoo/F30_Manifestation_Creation ekey)
      (claim event :lrmoo/R24_created (model/reference manif) nil)]
     (time event dates)
     (when-not groups (place event (of :place)))
     (agent event (of :agent))
     (mapcat (fn [n g]
               (let [pkey  [event "publisher" n]
                     part  (model/mint-entity-id :crm/E7_Activity pkey)
                     pairs (fn [k] (for [p g :when (= k (:kind p))
                                         [v ev] (of k) :when (= (:rank p) (rank-of ev))] [v ev]))]
                 (concat [(entity part :crm/E7_Activity pkey)
                          (claim event :crm/P9_consists_of (model/reference part) nil)]
                         (place part (pairs :place))
                         (agent part (pairs :agent)))))
             (range) groups))))

(defn coded-date
  "The period the coded date statement `s` of `record` says its resource was
   published or made in (`statements/coded-period`), `{:text ..}` or `{:why
   ..}`. When a field transcribes a date that is not that of the publication (a
   legal deposit, a copyright, a printing, a distribution), the year coded may
   be that one, and the code does not say: it dates no creation."
  [record s]
  (let [dated? (some (fn [{:keys [kind text]}] (and (#{:date :manufacture-date} kind) (not (undated? text))))
                     (mapcat :parts (filter #(= :publication (:area %)) (statements/occurrences record))))
        {:keys [text] :as p} (statements/coded-period s)]
    (if (and text dated?)
      {:why "the record transcribes a date, the one stated; when it is not that of the publication, the coded year may be the same one"}
      p)))

(defn- coded-event
  "What `record`'s coded data say of the creation of its Manifestation when none
   of its fields states one: `{:dates [[text evidence]] :country? :kind}`, or
   nil. `:dates` is the coded date (`coded-date`), `:country?`
   whether a country is coded, and `:kind` the event's: a manuscript's
   production; the publication of a text in print, by the codes' own
   definition; nil for anything else, of which they do not say which."
  [record]
  (let [ss   (statements/occurrences record)
        ev   (into {} (for [a (:assertions record) :when (and (= :canon/statement (:predicate a)) (model/reference-value? (:value a)))]
                        [(get-in a [:value :value/target]) (first (model/evidence-of a))]))
        area (fn [a] (filter #(= a (:area %)) ss))
        date (some (fn [s] (when-let [t (:text (coded-date record s))] [t (ev (:fragment s))])) (area :coded-date))
        ctry (boolean (seq (area :country)))]
    (when (or date ctry)
      {:dates (when date [date]) :country? ctry
       :kind  (cond (content/manuscript? record)       :production
                    (= :txt (content/leader-type record)) :publication)})))

(defn- coded-key [manif] [manif :coded])

(defn- created?
  "Whether a field of `record` states the creation of its Manifestation."
  [occs]
  (boolean (some #(contains? event-kinds (kind-of %)) occs)))

(defn- coded-productions
  "The productions of a creation of `manif` the coded data alone state
   (`coded-event`); its country is stated with the description's
   (`palomar.plugins.lrmoo.description`)."
  [rid manif {:keys [dates]}]
  (let [{:keys [claim entity time]} (makers rid manif)
        k (coded-key manif) id (model/mint-entity-id :lrmoo/F30_Manifestation_Creation k)]
    (concat [(entity id :lrmoo/F30_Manifestation_Creation k)
             (claim id :lrmoo/R24_created (model/reference manif) nil)]
            (time id dates))))

(defn- runner
  "The events of `record`, when it has exactly one Manifestation to hang them on."
  [record]
  (let [ms (view/manifestations record)]
    (if (= 1 (count ms))
      (let [occs  (map own-parts (occurrences record))
            manif (:id (first ms))]
        (vec (if (created? occs)
               (mapcat #(event-productions (:id record) manif %) (filter #(contains? event-kinds (kind-of %)) occs))
               (when-let [c (coded-event record)] (coded-productions (:id record) manif c)))))
      [])))

(defn kinds
  "Event id → the kind stated of it (`:publication`, `:production`), by its
   field or by the record's codes (`coded-event`), for the events `record` has
   or would have: the id is minted from the Manifestation and the field
   occurrence, as `event-productions` mints it (ADR 0120). An event of no
   stated kind has no entry."
  [record]
  (let [ms (view/manifestations record)]
    (if (= 1 (count ms))
      (let [occs  (map own-parts (occurrences record))
            manif (:id (first ms))
            id    (fn [k] (model/mint-entity-id :lrmoo/F30_Manifestation_Creation k))]
        (if (created? occs)
          (into {} (for [o occs :let [k (kind-of o)] :when (contains? event-kinds k)] [(id [manif (:fragment o)]) k]))
          (if-let [k (:kind (coded-event record))] {(id (coded-key manif)) k} {})))
      {})))

(def rule
  "The compiled `:infer` rule that adds the events (ADR 0036)."
  (rules/compiled-rule {:id :rule.events/manifestation-creation :phase :infer :runner runner}))

(defn add-events
  "`record` with its publication and production events (see the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
