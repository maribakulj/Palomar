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
   statement is not an F30 and makes no event. The claims are `:asserted`: the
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
            [palomar.plugins.lrmoo.view :as view]
            [palomar.runtime :as runtime]
            [palomar.rules :as rules]
            [palomar.text :as text]))

(def field-events
  "Native namespace → field tag → how the field states an event: `:kind`, a
   keyword or a map from the second indicator to one (`:else`, any other
   indicator's; `field-kind`), of which only `event-kinds` make an event; `:unpublished`, the kind of the field of a
   record that types its resource as unpublished; and the subfield codes
   of the `:place`, `:agent` and `:date`."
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
   ;; converts each to UNIMARC (ADR 0190)
   "intermarc" {"260" {:kind {"2" nil "4" nil :else :publication} :place "a" :agent "c" :date "d"}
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
  (let [v (-> (str s) (str/replace #"[\[\]]" "") (str/replace #"[\s:;,/=]+$" "") str/trim)
        v (cond (and (str/starts-with? v "(") (str/ends-with? v ")")) (subs v 1 (dec (count v)))
                (and (str/starts-with? v "(") (not (str/includes? v ")"))) (subs v 1)
                (and (str/ends-with? v ")") (not (str/includes? v "("))) (subs v 0 (dec (count v)))
                :else v)
        v (str/trim (str/replace v #"[\s:;,/=]+$" ""))]
    (when-not (str/blank? v) v)))

(def ^:private unnamed-forms
  "The formulas a cataloguer transcribes for a place or an agent the
   resource does not name (ISBD, RDA, AACR2, RAK, in the corpora's
   languages), as their letters alone, lower-cased and unaccented: \"[S.l.]\",
   \"(S. l. n. d.)\", \"s. n.\", \"n. p.\", \"o. O.\", \"o. V.\", \"Place of
   publication not identified\", \"publisher not identified\", \"Lieu de
   publication non identifié\", \"éditeur non identifié\" (ADR 0114)."
  #{"sl" "sln" "slnd" "slsn" "slsnd" "slnn" "sn" "snd" "sineloco" "sinenomine" "sinelocoetanno" "sinelocoetnomine"
    "np" "npnd" "nplace" "npub" "oo" "ov" "ooov" "oooj" "ohneort" "ohneverlag"
    "placeofpublicationnotidentified" "placeofproductionnotidentified" "placeofdistributionnotidentified"
    "placeofmanufacturenotidentified" "publishernotidentified" "producernotidentified"
    "distributornotidentified" "manufacturernotidentified" "nameofpublishernotidentified"
    "lieudepublicationnonidentifie" "lieudeproductionnonidentifie" "lieudediffusionnonidentifie"
    "lieudefabricationnonidentifie" "lieunonidentifie" "editeurnonidentifie" "nomdelediteurnonidentifie"
    "producteurnonidentifie" "diffuseurnonidentifie" "fabricantnonidentifie" "sansnom" "sanslieu"
    "verlagsortnichtermittelbar" "verlagnichtermittelbar" "erscheinungsortnichtermittelbar"
    "placenotidentified" "placeofpublicationunknown" "placeunknown" "noplaceofpublication" "nopublisher"
    "publisherunknown" "nopublishernamed"
    "lugardepublicacionnoidentificado" "lugardeproduccionnoidentificado" "lugardedistribucionnoidentificado"
    "lugardefabricacionnoidentificado" "lugarnoidentificado" "sinlugar" "editornoidentificado"
    "editorialnoidentificada" "nombredeleditornoidentificado" "productornoidentificado"
    "distribuidornoidentificado" "fabricantenoidentificado" "sineditor" "sineditorial" "sinnombre"})

(defn unnamed?
  "True when the transcribed value `s` says the resource names no place or
   agent there (`unnamed-forms`): it names no entity, and none is made of
   it (ADR 0114). An abbreviation counts only with its full stops (`S.l.`,
   not `Sl`)."
  [s]
  (let [letters (-> (java.text.Normalizer/normalize (text/lower (str s)) java.text.Normalizer$Form/NFD)
                    (str/replace #"[^a-z]" ""))]
    (and (contains? unnamed-forms letters)
         (or (< 5 (count letters)) (str/includes? (str s) ".")))))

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
       :spec      (get-in field-events [ns tag])
       :locator   (locs fid)
       ;; every occurrence of a code, in order: a 260 may name two places and
       ;; two publishers, and each is part of the event
       :subfields (reduce (fn [m {:keys [code value ev]}] (update m code (fnil conj []) [value ev]))
                          {} hs)})))

(defn field-kind
  "The event kind field spec `spec` (`field-events`) states for second
   indicator `ind2`: its `:kind`, or, a map, its entry for `ind2`, else its
   `:else`."
  [spec ind2]
  (let [k (:kind spec)] (if (map? k) (get k ind2 (:else k)) k)))

(defn- kind-of [{:keys [spec locator]}]
  (if (and (:unpublished locator) (contains? spec :unpublished))
    (:unpublished spec)
    (field-kind spec (:ind2 locator))))

(defn- event-productions
  "The productions of one field occurrence `occ` about Manifestation `manif`:
   the event, one time-span carrying every date of the field, and a Place and
   an Actor for every place and agent it names."
  [rid manif occ]
  (let [{:keys [spec subfields fragment]} occ
        prov   (fn [ev] (cond-> {:pass :infer :rule :rule.events/manifestation-creation :derivation [rid]}
                          ev (assoc :evidence [ev])))
        claim  (fn [s p v ev] {:kind  :assertion
                               :value (model/assertion {:subject s :predicate p :value v :status :asserted
                                                        :provenance (model/provenance (prov ev))})})
        entity (fn [id kind key] {:kind :entity :value (model/entity {:id id :kind kind :key key
                                                                      :provenance (model/provenance (prov nil))})})
        ekey   [manif fragment]
        event  (model/mint-entity-id :lrmoo/F30_Manifestation_Creation ekey)
        named  (fn [k] (distinct (for [[v ev] (get subfields (get spec k))
                                       :let [c (clean v)]
                                       :when (and c (not-empty (text/norm c)) (not (unnamed? c)))]
                                   [c ev])))
        ;; a formula for no date is no date (ADR 0150)
        dates  (distinct (for [[v ev] (get subfields (:date spec))
                               :let [d (some-> v str/trim not-empty)]
                               :when (and d (not (undated? d)))]
                           [d ev]))
        tkey   [event (mapv first dates)]
        ts     (when (seq dates) (model/mint-entity-id :crm/E52_Time-Span tkey))
        node   (fn [kind link [n ev]]
                 (let [k  [manif (text/norm n)]
                       id (model/mint-entity-id kind k)]
                   [(entity id kind k)
                    (claim event link (model/reference id) ev)
                    (claim id :crm/P190_has_symbolic_content n ev)]))]
    (concat
     [(entity event :lrmoo/F30_Manifestation_Creation ekey)
      (claim event :lrmoo/R24_created (model/reference manif) nil)]
     (when ts
       (into [(entity ts :crm/E52_Time-Span tkey)
              (claim event :crm/P4_has_time-span (model/reference ts) (second (first dates)))]
             (for [[d ev] dates] (claim ts :crm/P82_at_some_time_within d ev))))
     (mapcat #(node :crm/E53_Place :crm/P7_took_place_at %) (named :place))
     (mapcat #(node :crm/E39_Actor :crm/P14_carried_out_by %) (named :agent)))))

(defn- runner
  "The events of `record`, when it has exactly one Manifestation to hang them on."
  [record]
  (let [ms (view/manifestations record)]
    (if (= 1 (count ms))
      (vec (mapcat #(event-productions (:id record) (:id (first ms)) %)
                   (filter #(contains? event-kinds (kind-of %)) (occurrences record))))
      [])))

(defn kinds
  "Event id → the kind its field states (`:publication`, `:production`) for
   the events `record` has or would have: the id is minted from the
   Manifestation and the field occurrence, as `event-productions` mints it
   (ADR 0120)."
  [record]
  (let [ms (view/manifestations record)]
    (if (= 1 (count ms))
      (into {} (for [o (occurrences record)
                     :let [k (kind-of o)]
                     :when (contains? event-kinds k)]
                 [(model/mint-entity-id :lrmoo/F30_Manifestation_Creation [(:id (first ms)) (:fragment o)]) k]))
      {})))

(def rule
  "The compiled `:infer` rule that adds the events (ADR 0036)."
  (rules/compiled-rule {:id :rule.events/manifestation-creation :phase :infer :runner runner}))

(defn add-events
  "`record` with its publication and production events (see the ns doc)."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
