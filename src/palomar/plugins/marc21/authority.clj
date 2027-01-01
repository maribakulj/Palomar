(ns palomar.plugins.marc21.authority
  "MARC21 Authority for EAC-CPF (ADR 0051): an archival authority record — a
   person, a corporate body, a family — as a MARC21 authority record (Leader/06
   `z`), written from its EAC-CPF values.

   | EAC-CPF                      | MARC21 Authority                              |
   |------------------------------|-----------------------------------------------|
   | `recordId`, its agency       | `001`, `003`                                   |
   | `entityId` (an IRI)          | `024` 7# `$a`, `$2 uri`                        |
   | `existDates`                 | `046`: `$f`/`$g` birth and death of a person, `$s`/`$t` start and end of a body or family; `678` when not years |
   | the authorized name          | `100` ## (person), `100` 3# (family), `110` ## (corporate body): the form of a person's or a body's name, which EAC-CPF does not state, blank and declared (ADR 0159) |
   | every other name             | `400` / `410` see-from tracing                 |
   | `biogHist`                   | `678` 0# (biography) or 1# (administrative history) |

   Relations (their targets are file names in the samples, not authority
   records) and every description element the importer does not read are
   reported, as at import."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.marc21.source :as source]
            [palomar.plugins.record-id :as record-id]))

(defn- xml-escape [s]
  (-> (str s) (str/replace "&" "&amp;") (str/replace "<" "&lt;") (str/replace ">" "&gt;")))

(defn- strings [record p]
  (keep #(when (and (= p (:predicate %)) (model/in-force? %) (string? (:value %))) (:value %)) (:assertions record)))

(defn- datafield [tag ind1 ind2 subfields]
  (str "  <datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] subfields] (str "<subfield code=\"" c "\">" (xml-escape v) "</subfield>")))
       "</datafield>"))

(defn- heading
  "`[tag ind1]` of the heading for entity type `t`, `tracing?` for a see-from:
   a family's first indicator 3; a person's or a body's blank, since EAC-CPF
   does not state the form of the name (inverted, direct, under a
   jurisdiction) the first indicator says, and none is guessed (ADR 0159).
   An authority record has no uncontrolled name: its heading is a 1XX."
  [t tracing?]
  (let [[tag ind1] (case t
                     "corporateBody" ["110" " "]
                     "family"        ["100" "3"]
                     ["100" " "])]
    [(if tracing? (str "4" (subs tag 1)) tag) ind1]))

(def written
  "The EAC-CPF natives this profile writes."
  #{:eac/record-id :eac/agency-code :eac/entity-id :eac/entity-type :eac/exist-dates
    :eac/authorized-name :eac/name :eac/biog-hist})

(defn- dates-046
  "The `046` subfields of existence dates `d` of an entity of type `t`: the
   plain years of a range, a lone beginning (`1821-`) or a lone end
   (`-1885`) as what it is. Nil when `d` is anything else, one year of no
   stated nature included: it stays as written, in 678."
  [t d]
  (let [[a b]       (if (= "person" t) ["f" "g"] ["s" "t"])
        [_ from to] (re-matches #"(\d{4})?\s*[-–/]\s*(\d{4})?" (str/trim (str d)))]
    (not-empty (cond-> [] from (conj [a from]) to (conj [b to])))))

(defn ->marcxml
  "`record`, an EAC-CPF authority, as a MARC21slim authority `<record>`."
  [record]
  (let [t      (first (strings record :eac/entity-type))
        ctrl   (or (first (strings record :eac/record-id)) (record-id/source-identifier record))
        agency (first (strings record :eac/agency-code))
        eids   (remove nt/iri-problem (strings record :eac/entity-id))
        dates  (first (strings record :eac/exist-dates))
        ;; 046 codes plain years: a qualified date (\"vers 1800, après 1850\")
        ;; would lose what qualifies it, so it stays as written, in 678
        d046   (dates-046 t dates)
        fields (concat
                (for [eid eids] (datafield "024" "7" " " [["a" eid] ["2" "uri"]]))
                (when d046 [(datafield "046" " " " " d046)])
                (for [n (strings record :eac/authorized-name) :let [[tag i1] (heading t false)]] (datafield tag i1 " " [["a" n]]))
                (for [n (strings record :eac/name) :let [[tag i1] (heading t true)]] (datafield tag i1 " " [["a" n]]))
                (when (and dates (nil? d046)) [(datafield "678" "0" " " [["a" dates]])])
                (for [h (strings record :eac/biog-hist)]
                  (datafield "678" (if (= "person" t) "0" "1") " " [["a" h]])))]
    (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\">\n"
         "  <leader>00000nz  a2200000n  4500</leader>\n"
         (when ctrl (str "  <controlfield tag=\"001\">" (xml-escape ctrl) "</controlfield>\n"))
         (when agency (str "  <controlfield tag=\"003\">" (xml-escape agency) "</controlfield>\n"))
         (when-let [t (source/given-time)] (str "  <controlfield tag=\"005\">" t "</controlfield>\n"))
         (str/join "\n" fields)
         "\n</record>")))

(defn export-losses
  "Every EAC-CPF native of `record` this profile does not write (its relations),
   and an `entityId` that is no IRI."
  [record]
  (concat
   (source/time-losses record)
   (for [p (distinct (keep #(let [p (:predicate %)] (when (and (= "eac" (namespace p)) (not (written p))) p))
                           (:assertions record)))]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field p
               :message (str (pr-str p) " has no field in the MARC21 Authority profile (ADR 0051)")}))
   ;; the type is the heading's tag and indicator, not a value of its own
   (for [t (strings record :eac/entity-type)]
     (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :eac/entity-type
               :message (str "entity type " (pr-str t) " is written as the heading's tag (100/110) and indicator, not as text")}))
   ;; the form of the name is not stated: the first indicator is blank
   (when (and (seq (concat (strings record :eac/authorized-name) (strings record :eac/name)))
              (not= "family" (first (strings record :eac/entity-type))))
     [(dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :eac/authorized-name
                :aspect :qualifier :cause :inexpressible
                :message "the headings' first indicator is written blank, a value MARC 21 does not define: EAC-CPF does not state the form of the name (inverted, direct, under a jurisdiction), and no value is guessed"})])
   (for [e (strings record :eac/entity-id) :when (nt/iri-problem e)]
     (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :eac/entity-id
               :message (str "entityId " (pr-str e) " is no IRI: not written as a 024 URI")}))))
