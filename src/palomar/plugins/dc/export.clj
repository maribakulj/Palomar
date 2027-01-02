(ns palomar.plugins.dc.export
  "Canonical → Dublin Core (DCMES 1.1) XML exporter (WP-4) — the reverse of
   `palomar.plugins.dc`, closing the DC round-trip that ADR 0015 marked as future.

   With the importer this is the first spoke that goes *source → pivot → same
   source*, so the loss model can finally be exercised as a real round-trip: a DC
   record imported to the canonical floor and exported back, with the report
   accounting exactly what did not survive the trip.

   Agents keep their DC element: the importer qualifies each `:canon/agent` with
   its `:canon/role` (creator / contributor / publisher), and export emits the
   matching element back. Two losses remain, surfaced at the export edge (ADR 0015):
   - an agent with no role (from a spoke whose source did not state one) is
     emitted as `dc:contributor`, as the Library of Congress MODS → DC
     stylesheet does: `dc:creator` would state a responsibility the source
     does not (ADR 0082); one with a role DC has no element for is a
     `dc:contributor` too, reported as `:under-specified`;
   - `dc:relation` and `dc:source` both import to `:canon/relation`, so export
     cannot tell them apart and emits `dc:relation`.
   A subject is a `dc:subject` with its `xml:lang`, a form a `dc:type`: DCMI
   defines `dc:subject` as the resource's topic and `dc:type` as its nature or
   genre, and a genre written as a topic would say what the resource is about
   (ADR 0087). What DC cannot say of a subject (kind, relation, scheme, id,
   source, subdivisions) is reported per subject (ADR 0077); a form, which a
   DC re-import does not read as a subject, is reported as such. The DCMES
   elements a Dublin Core source has and the floor does not (type, format, …)
   were already dropped at import; they do not reappear — the round-trip's hard
   loss.

   A record of a MARC family states its description area by area
   (`palomar.plugins.statements`): its title with its subtitle and part, its
   publishers and dates, languages, extent and series are written from those
   statements, and a part with no element is declared lost, by value, both by
   `statement-table` (ADR 0192).

   Output is built as a string (correct XML escaping, a stable `dc:` prefix, the
   predefined `xml:` prefix for `xml:lang`) rather than via `data.xml/emit`, for
   the same reason `palomar.plugins.lrmoo.export` renders N-Triples directly: full
   control over the surface form. The result re-imports through
   `palomar.plugins.dc` (whose `rewrite-tags` keys on the namespace URI, not the
   prefix). Like the LRMoo exporter, this is kept out of the plugin map's
   `:exporter` slot to avoid a require cycle — wiring is a later assembly step."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.mentions :as mentions]
            [palomar.plugins.dc :as dc]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.asides :as asides]
            [palomar.plugins.code-names :as code-names]
            [palomar.plugins.content :as content]
            [palomar.plugins.credits :as credits]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.links :as links]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.retention :as retention]))

(def ^:private no-edition "DCMES has no element for an edition, and a date or a title that carried it would be read as another")
(def ^:private no-maker "it names who made the resource, not who makes it available, which is what dc:publisher says")
(def ^:private no-material "DCMES has no element for it")

(def ^:private no-related "dc:relation names a related resource, and does not describe it")
(def ^:private no-number "a dc:relation would not say what the number is")
(def ^:private described-title {:proper "description" :qualifier "description" :other "description" :part-number "description" :part-name "description" :date "description"})
(def ^:private described-show {:title "description" :other "description" :imprint "description" :date "description"})

(def statement-table
  "Where the parts of a record's statements go in Dublin Core
   (`palomar.plugins.statement-export`, ADR 0192). `dc:publisher` is, by
   DCMI, an entity responsible for making the resource available: who
   publishes it, and who distributes it, as the BnF writes it too. A series is
   in a `dc:description`, where the BnF writes it."
  {:title       {:proper "title" :further "title" :other-author "title" :parallel "title" :other "title" :remainder "title"
                 :part-number "title" :part-name "title" :medium "type"
                 :responsibility (se/none "DCMES has no element for a statement of responsibility; the agents it names are written from their headings")}
   :edition     {:edition (se/none no-edition) :additional (se/none no-edition) :parallel (se/none no-edition) :responsibility (se/none no-edition)}
   :material    {:scale (se/none no-material) :projection (se/none no-material) :coordinates (se/none no-material)
                 :resource-type (se/none no-material) :music-format (se/none no-material)}
   :numbering   {:numbering (se/none no-material) :first (se/none no-material) :last (se/none no-material)}
   :publication {:place (se/none "DCMES has no element for a place of publication (dc:coverage is what the resource is about)")
                 :address (se/none "DCMES has no element for an address")
                 :agent "publisher" :date "date"
                 :manufacture-place (se/none "DCMES has no element for a place of manufacture")
                 :manufacture-address (se/none "DCMES has no element for an address")
                 :manufacturer (se/none no-maker)
                 :manufacture-date (se/none "dc:date does not say of what event it is, and this one is of a manufacture")}
   [:publication :production]  {:agent (se/none no-maker)}
   [:publication :creation]    {:agent (se/none no-maker)}
   [:publication :manufacture] {:agent (se/none no-maker)}
   [:publication :unspecified] {:agent (se/none "its field does not say that it published the resource")}
   [:publication :copyright]   {:agent (se/none "it names who holds the copyright, not who makes the resource available")
                                ;; when its own words say so (`unsayable`)
                                :date "date"}
   ;; where and when a performance was given, in an account of the resource, as
   ;; the BnF writes it
   :performance {:place "description" :country "description" :theatre "description" :director "description" :date "description"}
   :physical    {:extent "format" :details "format" :dimensions "format" :accompanying "format"}
   :series      {:title "description" :parallel "description" :other "description" :responsibility "description"
                 :part-number "description" :part-name "description" :number "description"
                 :issn (se/none "a dc:description would not say it is the series' number, not the resource's")}
   :series-entry {:title "description" :part-number "description" :part-name "description" :number "description"
                  :issn (se/none "a dc:description would not say it is the series' number, not the resource's")}
   :host        {:title "relation"
                 :number (se/none "dc:relation names a related resource, and not the place of the resource in it")
                 :issn (se/none "a dc:relation would not say what the number is")}
   ;; a title of the resource, as the BnF writes a parallel title; what the
   ;; catalogue groups publications under is no title of theirs, and is described
   :variant     {:label (se/none "DCMES has no element for what a title is") :proper "title" :qualifier "title" :other "title" :part-number "title"
                 :part-name "title" :date "title"
                 :responsibility (se/none "DCMES has no element for a statement of responsibility; the agents it names are written from their headings")}
   [:variant :form]       described-title
   [:variant :collective] described-title
   [:variant :cartographic-series] described-title
   :related     {:title "relation" :other "relation" :url "relation"
                 :imprint (se/none no-related) :date (se/none no-related) :number (se/none no-related) :reference (se/none no-related)
                 :holder (se/none no-related) :issn (se/none no-number) :isbn (se/none no-number)}
   [:related :show]      described-show
   [:related :same-show] described-show
   ;; what the resource is about, as DCMI has it: keywords, key phrases or classification codes; each after its scheme's name
   :classification {:number "subject" :scheme "subject"
                    :edition (se/none "DCMES has no element for the edition of a scheme")
                    :caption (se/none "DCMES has no element for the caption of a class")}
   :language    {:text "language" :sung "language"
                 ;; of another text than the resource's, in an account of it (`language-words`)
                 :intermediate "description" :original "description" :summary "description" :contents "description" :title-page "description"
                 :title-proper "description" :libretto "description" :accompanying "description" :subtitles "description"}
   :country     {:iso-3166 (se/none "DCMES has no element for a country of publication") :marc (se/none "DCMES has no element for a country of publication")}
   :coded-date  {:type (se/none "DCMES has no element for a type of date") :first "date" :second "date"}})

(defn- unsayable
  "Why a part of statement `s` would be read as what it is not, or nil: the code
   of an undetermined language, or of one whose name no list has where a reader
   expects a name, the number of a series whose title the field
   does not give."
  [{:keys [area event parts] :as s} {:keys [kind text] :as p}]
  (cond
    (and (= :publication area) (= :date kind) (= :copyright (se/nature s p)) (not= :copyright (events/date-nature text)))
    {:cause :inexpressible :why "it is the date of a copyright, and its text, which is all a dc:date has, does not say so"}
    (and (= :classification area) (nil? event) (not-any? #(= :scheme (:kind %)) parts))
    {:cause :inexpressible :why "its field names no scheme, without which a dc:subject would be read as a term"}
    (and (= :language area) (= "und" text))
    {:cause :inexpressible :why "it codes that the language is not known, and names none"}
    (and (= :language area) (not (#{:text :sung} kind)) (nil? (code-names/language text :fr)))
    {:cause :inexpressible :why "the list of languages has no name for its code, which is no word"}
    (and (#{:series :series-entry} area) (not-any? #(#{:title :parallel} (:kind %)) parts))
    {:cause :inexpressible :why "its field gives no title of the series, whose name it would be read as"}))

(defn- placed
  "The statements of `record`, each part where Dublin Core has it
   (`statement-export/placed`)."
  [record]
  (se/placed statement-table record unsayable))

(defn- series-label
  "What a `dc:description` of a series starts with: the BnF's own label, in
   the language of its records, or the English one for a MARC 21 record."
  [s]
  (if (#{"490" "830"} (get-in s [:locator :tag])) "Series: " "Collection : "))

(def language-words
  "Language of the catalogue -> what the language of another text than the
   resource's own is called, by the kind of its part."
  {:fr {:intermediate "Langue de la traduction intermédiaire" :original "Langue de l'original" :summary "Langue du résumé"
        :contents "Langue de la table des matières" :title-page "Langue de la page de titre" :title-proper "Langue du titre propre"
        :libretto "Langue du livret" :accompanying "Langue du matériel d'accompagnement" :subtitles "Langue des sous-titres"}
   :en {:intermediate "Language of the intermediate translation" :original "Language of the original" :summary "Language of the summary"
        :contents "Language of the table of contents" :title-page "Language of the title page" :title-proper "Language of the title proper"
        :libretto "Language of the libretto" :accompanying "Language of the accompanying material" :subtitles "Language of the subtitles"}})

(defn- group-titles
  "The titles of placed title statement `s`, as `[\"title\" text]`: its own,
   each with its other title information and its parts, joined as ISBD does, in
   square brackets when the cataloguer made it (`statements/supplied?`), as the
   BnF writes it; a parallel title is a title of its own."
  [s]
  (let [parallel? (fn [g] (= :parallel (:as (first g))))
        gs        (map (fn [g] (filter #(= "title" (:at %)) g)) (se/title-groups s))]
    (for [ps (cons (mapcat identity (remove parallel? gs)) (filter parallel? gs))
          :let [t (se/compose :title ps)]]
      ["title" (cond-> t (and t (statements/supplied? s)) statements/bracketed)])))

(defn- statement-values
  "Element -> the values the statements `ss` (`placed`) of a source of format
   `fmt` give it, in order, the language of another text by its name in `lang`."
  [ss fmt lang]
  (let [lang-words (language-words lang)
        year-range (fn [s] (str/join "-" (map :text (se/written s "date"))))]
    (reduce (fn [m [el v]] (if (str/blank? v) m (update m el (fnil conj []) v)))
            {}
            (for [{:keys [area] :as s} ss
                  x (case area
                      :title       (concat (group-titles s) (for [p (se/written s "type")] ["type" (se/unmarked (:text p))]))
                      :publication (for [p (se/written s)] [(:at p) (if (= "publisher" (:at p)) (se/unmarked (:text p)) (:text p))])
                      :coded-date  [["date" (year-range s)]]
                      :performance (when-let [v (se/performance-text s)] [["description" v]])
                      :variant     (let [t (se/compose area (remove #(= :label (:kind %)) (se/written s)))]
                                     [(if-let [w (and (seq (se/written s "description")) (se/note-words (:event s)))] ["description" (str w " : " t)] ["title" t])])
                      :related     (if (seq (se/written s "description"))
                                     [["description" (str (se/note-words (:event s)) " : " (se/show-text s))]]
                                     (cons ["relation" (se/compose area (remove #(= :url (:kind %)) (se/written s)))]
                                           (for [p (se/written s) :when (= :url (:kind p))] ["relation" (:text p)])))
                      :classification (let [scheme (or (some #(when (= :scheme (:kind %)) (:text %)) (:parts s)) (statements/event-label area (:event s)))]
                                        (for [p (se/written s) :when (= :number (:kind p))] ["subject" (str scheme " : " (:text p))]))
                      :language    (for [{:keys [at kind text]} (se/written s)] [at (if (= "description" at) (str (lang-words kind) " : " (code-names/language text lang)) text)])
                      :physical    [["format" (se/compose area (se/written s))]]
                      (:series :series-entry) (when-let [v (se/compose area (se/written s))] [["description" (str (series-label s) v)]])
                      (for [p (se/written s)] [(:at p) (:text p)]))]
              x))))

(def canon->dc
  "Ordered canonical→DC element map. Several DC elements collapsed onto one
   canonical predicate at import; export picks one DC element back and reports the
   collapse as loss (see ns doc). Ordered so the serialisation is deterministic."
  [[:canon/title      "title"]
   [:canon/agent      "contributor"]    ; per :canon/role, see `role->dc`; no role -> contributor
   [:canon/subject    "subject"]        ; a form is a dc:type (ADR 0087); its kind, scheme… reported (ADR 0077)
   [:canon/date       "date"]
   [:canon/identifier "identifier"]
   [:canon/relation   "relation"]       ; source also -> relation (lossy)
   [:canon/digital-object "relation"]   ; the address of a copy, or of the site that offers it
   [:canon/note       "description"]
   [:canon/rights     "rights"]])

(def ^:private role->dc
  "DC element for an agent with a stated `:canon/role`. A IIIF provider (of the
   digital surrogate) has none: every DC agent element states a role in the
   resource described, so it is not written (`export-coverage/provider-losses`)."
  {:creator "creator" :contributor "contributor" :publisher "publisher"})

(defn- occurrences
  "`{:value :canon/lang :canon/role …}` for each `p` literal of `record`; the
   providers among the agents are left out (`role->dc`)."
  [record p]
  (let [occs (qualified/occurrences record p [:canon/lang :canon/role :canon/rights-scope :canon/subject-relation])]
    (if (= :canon/agent p)
      ;; each agent in the role DC writes it in (`agents/written-role`):
      ;; `agents/occurrences` reads the same literals, in the same order
      (->> (map vector occs (agents/occurrences record))
           (filter (fn [[_ o]] (agents/written? o)))
           (map (let [dates (credits/life-dates record)]
                  (fn [[q o]] (cond-> (assoc q ::dates (dates o)) (:canon/role q) (assoc :canon/role (agents/written-role o))))))
           (remove #(= :provider (:canon/role %))))
      (cond->> occs
        (= :canon/digital-object p) (filter (let [urls (into #{} (map :value) (links/addresses record))] (comp urls :value)))
        ;; the number of a part would identify the whole
        (= :canon/identifier p) (filter (comp (identifiers/of-resource? record) :value))))))

(defn- element
  "The DC element of occurrence `occ` of `p`, written by default as `local`:
   an agent's per its role, a form's `type` (ADR 0087)."
  [p local occ]
  (cond (= :canon/agent p)                         (get role->dc (:canon/role occ) local)
        (= :form (:canon/subject-relation occ))    "type"
        ;; a code of a trade list is an account of the resource, no topic
        (and (= :canon/subject p) (subjects/trade-code? {:relation (:canon/subject-relation occ) :heading (:value occ)})) "description"
        :else                                      local))

(def ^:private dated-elements #{"creator" "contributor"})

(defn- xml-escape [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")))

(defn- attr-escape [s]
  (str/replace (xml-escape s) "\"" "&quot;"))

(defn- dc-line
  "The element `local` of an occurrence: its value, and for a creator or a
   contributor the dates of its life after the name, as the BnF's own Dublin Core
   writes them, `Boll, André (1896-1983)`."
  [local {value :value lang :canon/lang dates ::dates}]
  (str "  <dc:" local
       (when lang (str " xml:lang=\"" (attr-escape lang) "\""))
       ">" (xml-escape (if (and dates (dated-elements local))
                          ;; the comma of a MARC 21 heading ends the name before its dates
                         (str (str/replace value #"\s*,\s*$" "") " (" (:text dates) ")")
                         value)) "</dc:" local ">"))

(defn ->dc-xml
  "Render `record`'s canonical content as a Dublin Core XML `<metadata>` document,
   or `nil` if it carries no exportable canonical field. An element is written once (ADR
   0313): two fields of one value are one element."
  [record]
  (let [stated (statement-values (sort-by #(not= :title (:area %)) (placed record)) (mentions/source-format record) (code-names/catalogue-language record))
        rest-  (se/uncovered record)
        line   (fn [el] (for [v (stated el)] (dc-line el {:value v})))
        lines  (concat
                (for [[p local] canon->dc
                      l         (concat (case p :canon/title (line "title") :canon/agent nil :canon/date (line "date") :canon/note (line "description")
                                              :canon/relation (line "relation") :canon/subject (line "subject") nil)
                                        (for [occ (occurrences rest- p) :when (some? (:value occ))] (dc-line (element p local occ) occ))
                                        (when (= :canon/agent p) (line "publisher")))]
                  l)
                (for [{:keys [note]} (asides/occurrences record :dc)] (dc-line "description" {:value note}))
                (mapcat line ["language" "format" "type"])
                ;; what its codes say it is, when no designation of its medium does
                (when (empty? (stated "type")) (for [n (content/type-names record)] (dc-line "type" {:value n}))))]
    (when (seq lines)
      (str "<metadata xmlns:dc=\"" dc/dc-uri "\">\n"
           (str/join "\n" (distinct lines))
           "\n</metadata>"))))

(defn- subject-read-back
  "Subject `s` as a DC re-import reads its `dc:subject` back: a term of no
   stated type it is about (ADR 0084), its heading whole, its language; no
   scheme, id, source or subdivision (ADR 0077). A form is no `dc:subject`:
   it is reported whole (`export-losses`), its kind and relation with it, so
   none is reported as written in another role (ADR 0087). Nor is a code of a
   trade list, written in a `dc:description`."
  [s]
  (cond-> (assoc s :scheme nil :id nil :element-ids {} :source nil :subdivisions [])
    (not= :form (:relation s)) (assoc :kind :term :relation :about)))

(def ^:private written
  "The canonical fields and coords the DC export writes (a rights scope is
   reported: `dc:rights` cannot say it; a subject's coords, per subject, by
   `subject-read-back`)."
  (-> #{:canon/role :canon/lang :canon/rights-scope}
      (into subjects/subject-coords)
      (into se/coords)
      (into (map first) canon->dc)))

(defn- distribution-losses
  "One `:under-specified` loss per distributor written as a `dc:publisher`,
   which does not say that it distributes."
  [record ss]
  (for [s ss :when (= :distribution (se/nature s))
        p (se/written s "publisher")]
    (dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field :canon/statement-event
              :value (:text p) :aspect :qualifier :cause :inexpressible
              :message (str (pr-str (:text p)) " distributes the resource: Dublin Core writes it as its publisher, who makes it available")})))

(defn export-losses
  "Export-edge loss (ADR 0015) for the canonical→DC projection: agents whose role
   DC has no element for, and the relation/source collapse (one
   `:under-specified` per affected predicate), plus one `:dropped` per predicate
   the DC export does not write at all (`export-coverage/unexpressed`: e.g. a
   digital object, a uniform title, another spoke's native fields; one
   about the record or a copy is `:inexpressible`, ADR 0091)."
  [record]
  (-> (cond-> []
        (some #(and (:canon/role %) (not (contains? role->dc (:canon/role %)))) (occurrences record :canon/agent))
        (conj (dx/loss {:category     :under-specified
                        :subject      (:id record)
                        :edge         :export
                        :source-field :canon/agent
                        :cause        :inexpressible
                        :message      "agent role with no DC element — emitted as dc:contributor"}))

        (seq (occurrences record :canon/relation))
        (conj (dx/loss {:category     :under-specified
                        :subject      (:id record)
                        :edge         :export
                        :source-field :canon/relation
                        :cause        :unimplemented
                        :message      "relation/source distinction not recoverable — emitted as dc:relation"})))
      (into (concat (for [s (subjects/occurrences record) :when (= :form (:relation s))]
                      (dx/loss {:category :under-specified :subject (:id record) :edge :export
                                :source-field :canon/subject :value (:heading s) :cause :inexpressible
                                :message (str "form " (pr-str (:heading s)) " written as dc:type, which a Dublin Core reading takes for no subject")}))
                    (let [urls (into #{} (map :value) (links/addresses record))]
                      (for [v (distinct (keep #(when (= :canon/digital-object (:predicate %)) (:value %)) (:assertions record))) :when (not (urls v))]
                        (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field :canon/digital-object :value v
                                  :message (str "digital object " (pr-str v) " is not written by the Dublin Core export")})))
                    (for [v (distinct (map :value (links/addresses record)))]
                      (dx/loss {:category :under-specified :subject (:id record) :edge :export
                                :source-field :canon/digital-object :value v :cause :inexpressible
                                :message (str (pr-str v) " is the address of the resource or of a copy of it: written as dc:relation, which does not say so")}))
                    (for [s (subjects/occurrences record) :when (subjects/trade-code? s)]
                      (dx/loss {:category :under-specified :subject (:id record) :edge :export
                                :source-field :canon/subject :value (:heading s) :cause :inexpressible
                                :message (str "index term " (pr-str (:heading s)) " is a code of a trade list, no topic: written as dc:description, which a Dublin Core reading takes for no subject")}))
                ;; DC describes the resource: a field about the record or a
                ;; copy has no element (ADR 0091)
                    (map #(cond-> % (retention/record-field? (dx/loss-source-field %)) (assoc-in [:detail :loss/cause] :inexpressible))
                         (credits/without-told
                          (cov/unexpressed record written "Dublin Core")
                          (for [o (occurrences record :canon/agent) :when (dated-elements (element :canon/agent "contributor" o)) f (:facts (::dates o))] f)))
                    (subjects/unwritten-coords record "Dublin Core" subject-read-back)
                    (let [ss (placed record)]
                      (concat (se/losses record ss "Dublin Core") (distribution-losses record ss)
                              (se/event-losses record ss "Dublin Core" #(empty? (se/written % "description")))))
                    (identifiers/part-losses record "Dublin Core")
                    (cov/provider-losses record "Dublin Core")
                    (cov/occurrence-losses record "Dublin Core")
                    (cov/scope-losses record "dc:rights")
                    (cov/role-losses record "Dublin Core")
                    (cov/copy-agent-losses record "Dublin Core")
                    (cov/date-event-losses record "Dublin Core")))
        ;; what is said in words
      (asides/without-said record :dc)))
(defn exporter
  "ADR 0007 exporter: render the canonical view of `records` as Dublin Core XML
   and report the canonical→DC under-specifications (ADR 0015).
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep ->dc-xml) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
