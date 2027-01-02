(ns palomar.convert
  "End-to-end conversion assembly (the institution-facing keystone): a source
   document in any supported spoke format → the WEMI/LRMoo pivot → a chosen target
   serialisation, with the ADR 0015 loss report over every edge.

   This is the namespace that wires the parts the rest of the system built and the
   convergence capstone proved compose: the five importers, the two projection
   rungs (INTERMARC's enriched `derive-wemi`, the floor `project` for the others), and
   the ten exporters. `convert` returns the output string plus the conversion
   loss report, in one call.

   Loss is collected at three points and merged: import-edge (a spoke's
   report-at-ingest, e.g. Dublin Core / MODS / IIIF unmodelled elements), the
   projection edge (canonical fields with no WEMI home, WEMI-derivation loss), and the
   export edge (what the chosen target cannot express). The per-edge, per-field
   account is exactly `palomar.loss-report`'s artifact."
  (:require [clojure.java.io :as io]
            [clojure.walk :as walk]
            [clojure.string :as str]
            [palomar.curate :as curate]
            [palomar.diagnostics :as dx]
            [palomar.digest-set :as digest-set]
            [palomar.plugins.eac :as eac]
            [palomar.plugins.ead :as ead]
            [palomar.plugins.lido :as lido]
            [palomar.plugins.contributions :as contributions]
            [palomar.plugins.creation :as creation]
            [palomar.plugins.relators :as relators]
            [palomar.plugins.agent-ids :as agent-ids]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.subjects :as subjects]
            [palomar.plugins.events :as events]
            [palomar.plugins.export-coverage :as export-coverage]
            [palomar.plugins.oai :as oai]
            [palomar.perimeter :as perimeter]
            [palomar.identity :as identity]
            [palomar.identity-check :as identity-check]
            [palomar.input :as input]
            [palomar.ir :as ir]
            [palomar.loss-report :as lr]
            [palomar.ledger :as ledger]
            [palomar.text :as text]
            [palomar.model :as model]
            [palomar.plugins :as plug]
            [palomar.plugins.dc.export :as dc-export]
            [palomar.plugins.iiif.export :as iiif-export]
            [palomar.plugins.intermarc.wemi :as wemi]
            [palomar.plugins.lrmoo.crm :as crm]
            [palomar.plugins.lrmoo.dataset :as dataset]
            [palomar.plugins.lrmoo.description :as description]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.linked-art :as linked-art]
            [palomar.plugins.lrmoo.project :as project]
            [palomar.plugins.lrmoo.prov :as prov]
            [palomar.plugins.mapping :as mapping]
            [palomar.plugins.marc21.archival :as marc21-archival]
            [palomar.plugins.marc21.authority :as marc21-authority]
            [palomar.plugins.marc21.object :as marc21-object]
            [palomar.plugins.marc21.export :as marc21-export]
            [palomar.plugins.marc21.source :as source]
            [palomar.plugins.mods.export :as mods-export]
            [palomar.runtime :as runtime]
            [palomar.spokes :as spokes]))

;; ---------------------------------------------------------------------------
;; Registries — the source spokes live in `palomar.spokes` (shared with
;; `palomar.validate`); convert owns the projection rung per spoke and the
;; target serialisations.
;; ---------------------------------------------------------------------------

(def ^:private to-pivots
  "Source format -> the projection that lifts a normalised record to WEMI.
   INTERMARC takes the *enriched* `derive-wemi` rung (the 145 $3 authority link) and
   then mints its authority-identified agent; INTERMARC-NG is already an entity-
   relation graph, so its importer builds the WEMI view and the projection is
   `identity` (ADR 0019); the floor spokes take `project`. The MARC family then
   adds its publication and production events (`events/add-events`, ADR 0036)
   and the creation of what each record carries (`creation/add-creation`,
   ADR 0069), after keeping the relators each agent occurrence attests
   (`relators/add-relators`, ADR 0071) and lifting the subjects the record
   states (`subjects/add-subjects`, ADR 0075) and its descriptive areas
   (`statements/add-statements`, ADR 0190), which the projection then
   links to the record's own Expression (`subjects/add-subject-links`). Last
   come what those areas describe (`description/add-description`, ADR 0198)
   and every agent with its function (`contributions/add-contributions`,
   ADR 0199).
   Every spoke normalises to `:canon/*` first (in `to-wemi`)."
  {:intermarc    (comp contributions/add-contributions description/add-description creation/add-creation events/add-events subjects/add-subject-links wemi/with-identified-agent wemi/derive-wemi relators/add-relators agent-ids/add-agent-ids (partial subjects/add-subjects :intermarc) (partial statements/add-statements :intermarc))
   :intermarc-ng identity        ; the WEMI graph is read by the importer, not projected
   :unimarc      (comp contributions/add-contributions description/add-description creation/add-creation events/add-events subjects/add-subject-links project/project relators/add-relators agent-ids/add-agent-ids (partial subjects/add-subjects :unimarc) (partial statements/add-statements :unimarc))
   :dc           (comp subjects/add-subject-links project/project (partial subjects/add-subjects :dc))
   :marc21       (comp contributions/add-contributions description/add-description creation/add-creation events/add-events subjects/add-subject-links project/project relators/add-relators agent-ids/add-agent-ids (partial subjects/add-subjects :marc21) (partial statements/add-statements :marc21))
   :mods         (comp subjects/add-subject-links project/project (partial subjects/add-subjects :mods))
   :iiif         project/project
   :ead          ead/project
   :eac-cpf      eac/project
   :lido         lido/project})       ; a museum object: a CIDOC CRM E22 (ADR 0052)       ; an authority record: a RiC-O agent (ADR 0045)       ; archival units: no edition, so no Work (ADR 0039)

(defn- crm-only-losses [record]
  (concat (crm/crm-only-losses record) (export/export-losses record)))

(def exporters
  "Target format -> {:render <record -> string> :losses <record -> [loss]>}.
   Every renderer takes a projected WEMI record (which retains its canonical and
   native assertions, so the round-trip exporters read `:canon/*` off it).
   `:history? true` marks a target that records assertions rather than states
   them, and so receives the out-of-force ones too (ADR 0025): PROV-O, and the
   N-Quads/TriG datasets, which keep each status class in its own named graph
   (ADR 0029). `:facts-graph? true` marks a dataset among them: its facts
   graph states facts, and is held to their provenance."
  {:ntriples   {:render export/->ntriples            :losses export/export-losses}
   :turtle     {:render export/->turtle              :losses export/export-losses}
   :jsonld     {:render export/->jsonld              :losses export/export-losses}
   :crm        {:render crm/->ntriples               :losses export/export-losses}
   :crm-only   {:render crm/->crm-only-ntriples      :losses crm-only-losses}
   :linked-art {:render linked-art/->jsonld          :losses linked-art/export-losses :scopes linked-art/event-scopes
                :accepts #{:bibliographic :digital :object}}
   :dc         {:render dc-export/->dc-xml           :losses dc-export/export-losses
                :accepts #{:bibliographic :digital :archival-unit :object}
                ;; DC has no collection element of its own: one record stays a
                ;; DC document, several are wrapped to stay one XML document
                :collection ["<collection>" "</collection>"] :wrap-one? false}
   :marc21     {:render marc21-export/->marcxml      :losses marc21-export/export-losses
                ;; what the export says of each fact, for the audit (ADR 0168)
                :ledger marc21-export/export-ledger
                :accepts #{:bibliographic :digital}
                :collection ["<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" "</collection>"]}
   ;; archives (ADR 0050): every unit with its hierarchy, or the fonds alone
   :marc21-archival {:render marc21-archival/->marcxml :losses marc21-archival/export-losses
                     :accepts #{:archival-unit}
                     :collection ["<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" "</collection>"]}
   :marc21-fonds    {:render marc21-archival/->fonds-marcxml :losses marc21-archival/fonds-losses
                     :accepts #{:archival-unit}
                     :collection ["<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" "</collection>"]}
   ;; authorities (ADR 0051): EAC-CPF as MARC21 authority records
   :marc21-authority {:render marc21-authority/->marcxml :losses marc21-authority/export-losses
                      :accepts #{:authority}
                      :collection ["<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" "</collection>"]}
   ;; museum objects (ADR 0053): a discovery record of the object
   :marc21-object {:render marc21-object/->marcxml :losses marc21-object/export-losses
                   :accepts #{:object}
                   :collection ["<collection xmlns=\"http://www.loc.gov/MARC21/slim\">" "</collection>"]}
   :mods       {:render mods-export/->mods-xml       :losses mods-export/export-losses
                ;; what the export says of each fact, for the audit (ADR 0168, 0260)
                :ledger mods-export/export-ledger
                :accepts #{:bibliographic :digital}
                :collection ["<modsCollection xmlns=\"http://www.loc.gov/mods/v3\">" "</modsCollection>"]}
   :iiif       {:render iiif-export/->json           :losses iiif-export/export-losses
                :accepts #{:bibliographic :digital :archival-unit}}
   :prov       {:render prov/->ntriples              :losses prov/export-losses :history? true}
   ;; datasets: every claim, each status class in its own named graph (ADR 0029)
   :nquads     {:render dataset/->nquads             :losses export/export-losses :history? true :facts-graph? true}
   :trig       {:render dataset/->trig               :losses export/export-losses :history? true :facts-graph? true}
   ;; the pivot itself, as EDN (ADR 0034): every record whole, nothing lost
   :edn        {:render ir/->edn-line                :losses (constantly [])      :history? true}})

(defn resource-type
  "What kind of resource `record` describes, as the targets see it: an
   archival unit (EAD), an archival authority — a person, a corporate body, a
   family (EAC-CPF) —, a MARC authority record (no target describes it, ADR
   0088, 0172), a MARC 21 holdings, classification or community record
   (likewise), a digital presentation (a IIIF manifest)
   or, for every other spoke, a bibliographic description."
  [record]
  (case (:kind record)
    :archival-unit      :archival-unit
    :archival-authority :authority
    (:intermarc/authority :unimarc/authority :marc21/authority) :marc-authority
    (:marc21/holdings :marc21/classification :marc21/community) :marc-other
    :iiif/manifest      :digital
    :lido/object        :object
    :bibliographic))

(defn source-resource-type
  "The `resource-type` spoke `from`'s records have (an OAI-PMH response, whose
   records have their format's, and EDN, which may hold any, are nil)."
  [from]
  (case from
    :ead     :archival-unit
    :eac-cpf :authority
    :iiif    :digital
    :lido    :object
    (:oai :edn) nil
    :bibliographic))

(def ^:private resource-names
  {:archival-unit "archival units (EAD)" :authority "authority records (EAC-CPF)"
   :marc-authority "MARC authority records"
   :marc-other "MARC 21 holdings, classification or community information records"
   :digital "digital presentations (IIIF)" :object "museum objects (LIDO)"
   :bibliographic "bibliographic records"})

(defn accepts?
  "True when target `to` describes resources of `type` (`resource-type`). A
   record target (MARC21, MODS, DC, Linked Art, IIIF) states what it can say;
   an RDF, PROV-O or EDN target writes any resource's graph."
  [to type]
  (let [a (get-in exporters [to :accepts])]
    (or (nil? a) (contains? a type))))

(defn- check-accepts!
  "Throw when target `to` cannot describe one of `records`' resource types: a
   field-by-field projection of an archival unit or an authority onto a
   bibliographic format would give its fields a meaning they do not have."
  [to records]
  (when-let [bad (seq (distinct (remove #(accepts? to %) (map resource-type records))))]
    (throw (ex-info (str (name to) " cannot describe " (str/join ", " (map resource-names bad))
                         ": its fields would say what the source does not (a cote is no LCCN, a date of"
                         " the documents no publication date). Targets that can: "
                         (str/join ", " (map name (sort (filter (fn [t] (every? #(accepts? t %) bad)) (keys exporters))))))
                    {:to to :resource-types (set bad)
                     :supported (set (filter (fn [t] (every? #(accepts? t %) bad)) (keys exporters)))}))))

(defn collection
  "`[open close]`, the element that makes several of target `to`'s XML
   documents one document (MARCXML `<collection>`, `<modsCollection>`), or nil
   for a target whose records are lines (N-Triples, JSON lines) or none
   (concatenated XML roots are no XML document)."
  [to]
  (get-in exporters [to :collection]))

(defn- wrap
  "`docs` (rendered, non-blank) as target `to`'s output: one XML document,
   in its collection element when it has one (a single DC record stays bare,
   `:wrap-one? false`), else one document per line."
  [to docs]
  (let [[open close] (collection to)]
    (if (and open (seq docs) (or (< 1 (count docs)) (get-in exporters [to :wrap-one?] true)))
      (str open "\n" (str/join "\n" docs) "\n" close)
      (str/join "\n" docs))))

(defn keeps-history?
  "True when target `to` receives every assertion whatever its status: it
   records them (PROV-O reifies each as a statement carrying its status) rather
   than stating them as facts (ADR 0025)."
  [to]
  (boolean (get-in exporters [to :history?])))

(defn source-formats
  "The source formats: the spokes, `:edn` (the pivot itself, ADR 0034) and
   `:oai`, an OAI-PMH response read through the spoke of its metadata format
   (ADR 0037)."
  []
  (conj (spokes/source-formats) :edn :oai))
(defn target-formats [] (set (keys exporters)))

(defn- spoke-streamer [from]
  (and (contains? spokes/plugins from) (:stream-importer (spokes/plugin from))))

(defn streamable? [from] (boolean (spoke-streamer from)))

(defn streamable-sources
  "Source spokes whose importer can stream from a Reader (WP-7) — the MARC family
   and LIDO."
  []
  (into (sorted-set) (filter streamable?) (source-formats)))

(defn stream-source
  "A **lazy** record seq for streamable spoke `from`, read from `readable` (a
   Reader) — the WP-7 bounded-memory input. The caller must keep `readable` open
   during consumption (e.g. `with-open`) and feed the seq to `convert-stream`
   (which `reduce`s it without retaining the head). Throws if `from` cannot stream."
  [from opts readable]
  (if-let [si (spoke-streamer from)]
    (si opts readable)
    (throw (ex-info "Spoke has no streaming importer"
                    {:from from :streamable (streamable-sources)}))))

;; ---------------------------------------------------------------------------
;; Pipeline
;; ---------------------------------------------------------------------------

(defn- compiled-mappings
  "The compiled normalize mappings for spoke `from` (the spoke's own mappings +
   transforms). Pure of the source — compile once, reuse per record."
  [from]
  (let [reg (plug/register plug/empty-registry (spokes/plugin from))]
    (mapping/compile-mappings (plug/all-mappings reg)
                              (plug/effective-transforms reg))))

(defn- with-digest
  "`record` with `sha`, the SHA-256 of the document it was read from, on its
   provenance (`[:provenance :source :sha256]`, ADR 0031), unless it names
   another source or a digest already: every attestation inside it points
   into that exact document."
  [record sha]
  (let [src (get-in record [:provenance :source])]
    (if (and sha (or (nil? src) (and (map? src) (not (contains? src :sha256)))))
      (assoc-in record [:provenance :source :sha256] sha)
      record)))

(defn source-digest
  "The SHA-256 a batch conversion gives the document at `path` (the digest
   of its text's UTF-8 bytes, as `palomar.input` decodes it), read in constant
   memory:
   what a stream passes as `:source-sha256` so that its provenance names the
   same document as the batch's."
  [path]
  (let [md (java.security.MessageDigest/getInstance "SHA-256")]
    (with-open [r (input/reader (io/file path))
                w (java.io.OutputStreamWriter. (java.security.DigestOutputStream. (java.io.OutputStream/nullOutputStream) md) "UTF-8")]
      (io/copy r w))
    (.formatHex (java.util.HexFormat/of) (.digest md))))

(def ^:private control-character
  "A control character that no format gives a meaning to in a value's text:
   C0 but tab, line feed and carriage return, DEL, and C1. The MARC family's
   non-sorting marks, which do mean something, are read before this."
  #"[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F]")

(defn- corrupt? [v]
  (boolean (some #(and (string? %) (re-find control-character %))
                 (tree-seq coll? seq v))))

(defn- withhold-corrupt
  "`record` with each assertion whose value holds a control character
   (`control-character`) withheld for review (ADR 0079): its status
   `:needs-review`, so no fact target states it, and the character replaced
   by U+FFFD, so that no output, a history included, carries it; and one
   import-edge loss per such value read from the source. Written as is, or
   without the character, the value would say what the source does not.
   The character is replaced wherever else the record holds it too: a
   rule's provenance keeps the values it bound (ADR 0081)."
  [record]
  (let [bad  (filter #(corrupt? (:value %)) (:assertions record))
        mark (fn [v] (walk/postwalk #(if (string? %) (str/replace % control-character "\uFFFD") %) v))]
    (if (and (empty? bad) (not (corrupt? record)))
      record
      (mark
       (-> record
           (update :assertions (partial mapv #(if (corrupt? (:value %))
                                                (assoc % :value (mark (:value %)) :status :needs-review)
                                                %)))
           (update :diagnostics (fnil into [])
                   (for [a bad :when (not (export-coverage/derived? a))]
                     (dx/loss {:category     :dropped
                               :subject      (:id record)
                               :edge         :import
                               :source-field (:predicate a)
                               :value        (mark (:value a))
                               :message      (str (pr-str (:predicate a)) " holds a control character, which no format "
                                                  "gives a meaning to: the source value is corrupt, and is withheld for review")}))))))))

(defn- in-nfc
  "`record` with its text in Unicode NFC (ADR 0081): a letter and its
   combining accent (NFD, as MARC-8 conversions write it) and the precomposed
   letter are one text, which the mappings, the tables and the outputs see
   in one form. Canonically equivalent, so nothing is lost. A record already
   in NFC is returned as is."
  [record]
  (let [nfc? #(java.text.Normalizer/isNormalized ^String % java.text.Normalizer$Form/NFC)]
    (if (every? nfc? (filter string? (tree-seq coll? seq record)))
      record
      (walk/postwalk #(if (and (string? %) (not (nfc? %)))
                        (java.text.Normalizer/normalize ^String % java.text.Normalizer$Form/NFC)
                        %)
                     record))))

(def authority-kinds
  "The record kinds of a MARC authority record (`type=\"Authority\"` in a BnF
   MARCXChange, Leader/06 `z` in MARC 21): it describes an agent or a heading, not a resource, and its
   fields have the authority format's meaning, not the bibliographic one (an
   INTERMARC authority 600 is a note, its 605 an address). Its floor is not
   projected as a description, and no bibliographic target writes it
   (ADR 0088, 0172)."
  #{:intermarc/authority :unimarc/authority :marc21/authority})

(def ^:private other-marc-kinds
  "The record kinds of the other MARC 21 formats, which describe no resource
   either: a holdings, a classification, a community information record
   (ADR 0172)."
  #{:marc21/holdings :marc21/classification :marc21/community})

(defn- no-description?
  "Whether `record` is a MARC record of a format that describes no resource:
   it is kept on its floor."
  [record]
  (contains? (into authority-kinds other-marc-kinds) (:kind record)))

(defn- pivot-of
  "The projection of spoke `from`'s records (`to-pivots`), but for an
   authority record or one of another MARC format that describes no
   resource, kept on its floor (`no-description?`)."
  [from]
  (let [to-pivot (to-pivots from)]
    (fn [r] (if (no-description? r) r (to-pivot r)))))

(defn- pivot-imported
  "Normalise and project the `records` spoke `from` imported from `source`,
   each naming the document by its digest, taken once for the batch."
  [from source records]
  (let [to-pivot (pivot-of from)
        compiled (compiled-mappings from)
        sha      (when (and (string? source) (seq records)) (model/sha256-hex source 64))]
    (mapv #(withhold-corrupt (to-pivot (:record (runtime/run-phase (with-digest (in-nfc %) sha) compiled :normalize))))
          records)))

(defn- to-wemi*
  [from opts source]
  (let [{:keys [records diagnostics]} ((:importer (spokes/plugin from)) opts source)]
    {:ingest  diagnostics
     :records (pivot-imported from source records)}))

(defn- oai-to-wemi
  "An OAI-PMH response (ADR 0037): each record through the spoke of its
   metadata format (`:metadata-prefix` in `opts`, default `oai_dc`)."
  [opts source]
  (let [prefix (get opts :metadata-prefix "oai_dc")
        {:keys [records diagnostics deleted no-metadata resumption-token]} (oai/import-response prefix source)]
    (cond-> {:ingest  diagnostics
             :records (pivot-imported (oai/formats prefix) source records)
             :deleted deleted}
      (seq no-metadata) (assoc :no-metadata no-metadata)
      resumption-token  (assoc :resumption-token resumption-token))))

(def withheld-fates
  "The fates, in an `account`, of a record the document holds and the
   conversion did not write."
  [:unidentified :collided :no-metadata :quarantined :refused])

(defn account
  "What became of every record of the document (ADR 0214), from a result of
   `convert` or `convert-stream`: `{:read n :written n}` and, for each other
   fate that befell any, how many: `:repeated` (written once already),
   `:deleted` (at the source) and the `withheld-fates`. `:read` is their sum."
  [{:keys [records deleted repeats unidentified collisions no-metadata quarantine quarantined refused]}]
  (let [fates {:repeated     (count repeats)
               :deleted      (count deleted)
               :unidentified (count unidentified)
               :collided     (reduce + (map (comp count :at) collisions))
               :no-metadata  (count no-metadata)
               :quarantined  (or quarantined (count quarantine))
               :refused      (or refused 0)}]
    (into {:read (reduce + records (vals fates)) :written records} (remove (comp zero? val)) fates)))

(defn withheld
  "How many records of an `account` were withheld: the document holds them,
   the output does not."
  [account]
  (reduce + (keep account withheld-fates)))

(defn- check-request!
  "Throws on a key of `request` that `known` does not hold: an option ignored
   is one the caller believes in (`:guard` for `:guard?`)."
  [request known]
  (when-let [unknown (seq (remove known (keys request)))]
    (throw (ex-info (str "unknown option " (str/join ", " (sort (map str unknown)))
                         " (known: " (str/join " " (sort (map str known))) ")")
                    {:unknown (set unknown) :known known}))))

(defn unidentified?
  "True when `record` states no identifier (`:record/no-id`, ADR 0122): its
   id is valid only within its conversion, and it is not converted."
  [record]
  (boolean (some #(= :record/no-id (:code %)) (:diagnostics record))))

(defn- unidentified-entry
  "Where an unidentified record stands in its document, and why: `{:at n
   :message …}`."
  [record]
  (let [d (first (filter #(= :record/no-id (:code %)) (:diagnostics record)))]
    {:at (get-in d [:detail :at]) :message (:message d)}))

(defn content-digest
  "A digest of what `record` states: its assertions (subject, predicate,
   value, and status), its annotations (the decisions taken on them) and its
   entities (id, kind), in no order and without their
   provenance, which names where in the document each was read. Two
   records with one digest state the same (ADR 0127): two copies of one
   record a curator decided otherwise do not (ADR 0203)."
  [record]
  (let [facts (sort (map model/printed (concat (map (juxt :subject :predicate :value #(or (:status %) :asserted)) (:assertions record))
                                               (map (juxt :about :predicate :value) (:annotations record))
                                               (map (juxt :id :kind) (:entities record)))))
        md    (java.security.MessageDigest/getInstance "SHA-256")]
    (doseq [f facts] (.update md (.getBytes ^String f "UTF-8")) (.update md (byte-array [10])))
    (.getLong (java.nio.ByteBuffer/wrap (.digest md)))))

(defn- sort-identities
  "`records` (each `[place record]`, its 1-based place in the document)
   sorted by identity (ADR 0127): `{:records kept :collisions [{:id :at
   [place…]}] :repeats [{:id :at place :of place}]}`. Two different
   records of one id would merge into one resource: neither is kept, and
   their places are a collision. A record that states what an earlier
   record of its id states is a repeat: the first is kept, once."
  [records]
  (let [by-id (group-by (comp :id second) records)
        fate  (into {} (for [[id rs] by-id :when (next rs)]
                         [id (if (apply = (map (comp content-digest second) rs)) :repeat :collision)]))
        firsts (into {} (for [[id rs] by-id] [id (ffirst rs)]))]
    {:records    (vec (keep (fn [[at r]] (case (fate (:id r))
                                           :collision nil
                                           :repeat    (when (= at (firsts (:id r))) r)
                                           r))
                            records))
     :collisions (vec (for [[id rs] by-id :when (= :collision (fate id))] {:id id :at (mapv first rs)}))
     :repeats    (vec (for [[id rs] by-id :when (= :repeat (fate id)) [at _] (rest rs)]
                        {:id id :at at :of (ffirst rs)}))}))

(defn to-wemi
  "Import `source` through `spoke`, normalise to the canonical floor, then project
   each record to WEMI by the appropriate rung — INTERMARC's enriched `derive-wemi`
   (via the 145 $3 link) or the floor `project`. Both run normalize first, so
   `:canon/*` is populated for every spoke (the round-trip exporters read it).
   From `:edn` the source is already the pivot (`palomar.ir`, ADR 0034): its
   records are read, validated, and returned as they were written.
   Returns `{:records [wemi…] :ingest [loss…]}`, and `:unidentified`, the
   place and the reason of each record that states no identifier, when there
   is one: such a record is not among the `:records`, nor are its losses
   among the `:ingest`. Records of one id are sorted by identity
   (`sort-identities`, ADR 0127): `:collisions`, the places of different
   records of one id, none of them among the `:records`; `:repeats`, a
   record that repeats an earlier one, kept once."
  [from opts source]
  (let [res  (case from
               :edn {:ingest [] :records (ir/read-records source)}     ; already the pivot (ADR 0034)
               :oai (oai-to-wemi opts source)
               (to-wemi* from opts source))
        none (filterv unidentified? (:records res))
        ids  (into #{} (map :id) none)
        {kept :records cs :collisions rs :repeats}
        (sort-identities (keep-indexed (fn [i r] (when-not (unidentified? r) [(inc i) r])) (:records res)))
        gone (into #{} (map :id) cs)]
    (cond-> (assoc res :records kept)
      (seq cs)   (-> (assoc :collisions cs)
                     (update :ingest #(vec (remove (fn [l] (contains? gone (:subject l))) %))))
      (seq rs)   (assoc :repeats rs)
      (seq none) (-> (assoc :unidentified (mapv unidentified-entry none))
                     (update :ingest #(vec (remove (fn [l] (contains? ids (:subject l))) %)))))))

(defn- in-force-or-unstated? [a]
  (model/in-force? a))

(defn- provenance-losses
  "The provenance a stating target does not carry (ADR 0033): where a record's
   values are anchored in its source (ADR 0031), only a history target writes
   that evidence; any other states the values without it — one `:dropped` loss
   of aspect `:provenance` per such record."
  [to record]
  (when (and (not (keeps-history? to)) (some #(seq (model/evidence-of %)) (:assertions record)))
    [(dx/loss {:category     :dropped
               :subject      (:id record)
               :edge         :export
               :aspect       :provenance
               :source-field :palomar/evidence
               :message      (str "where each value was read in the source is not written by the "
                                  (name to) " export (see --to prov, nquads or trig)")})]))

(def unsourced-code
  "The code of the diagnostic a fact export gives a record whose facts carry
   no provenance (`model/sourced?`): a warning, no loss."
  :export/unsourced-fact)

(defn- stated-facts
  "The assertions of `record` that target `to` states as facts: all it
   writes for a fact target; the in-force ones for a dataset, whose facts
   graph states them while its other graphs quote claims (ADR 0029); none
   for a target that only records assertions (PROV-O, EDN)."
  [to record]
  (cond
    (not (keeps-history? to))           (:assertions record)
    (get-in exporters [to :facts-graph?]) (filter model/in-force? (:assertions record))))

(defn- unsourced-facts
  "One `unsourced-code` diagnostic per record of `records` (as `to` states
   them) holding a fact with no provenance (`stated-facts`), naming how many
   and the first five."
  [to records]
  (for [r records
        :let [bad (remove model/sourced? (stated-facts to r))]
        :when (seq bad)]
    (model/diagnostic
     {:severity :warning :code unsourced-code :subject (:id r)
      :message  (str (count bad) " fact" (when (not= 1 (count bad)) "s") " stated by the " (name to)
                     " export with no provenance")
      :detail   {:count (count bad) :facts (vec (for [a (take 5 bad)] (select-keys a [:subject :predicate])))}})))

(defn- refuse-unsourced!
  "Throws when `found` (`unsourced-facts`) is not empty: under
   `:require-provenance?` a fact with no provenance refuses the export, and
   nothing is written."
  [found]
  (when (seq found)
    (let [n (reduce + (map (comp :count :detail) found))]
      (throw (ex-info (str n " fact" (when (not= 1 n) "s") " with no provenance in " (count found) " record"
                           (when (not= 1 (count found)) "s") ": the export is refused (:require-provenance?)")
                      {:unsourced n :records (count found)
                       :facts (vec (take 10 (mapcat (comp :facts :detail) found)))})))))

(defn ledger-of
  "The `:ledger` function of exporter `to` (`(fn [record] ledger)`: for each
   fact of a record, where the export writes it or why not,
   `palomar.ledger`), or nil for an exporter that keeps none."
  [to]
  (get-in exporters [to :ledger]))

(defn scopes-of
  "The `:scopes` function of exporter `to` (`(fn [record output] …)`: where,
   in its output, each event of a record is written), or nil."
  [to]
  (get-in exporters [to :scopes]))

(defn- joined-in
  "The facts of `record` read from its source that the text of claim `a` joins
   (an extent and its illustrations): what is lost with it where it is all that
   says them."
  [record {:keys [value] :as a}]
  (when (string? value)
    (let [frags (into #{} (keep :fragment) (model/evidence-of a))]
      (for [{v :value :as n} (:assertions record)
            :when (and (zero? (model/stage n)) (string? v) (not (model/out-of-force? n)) (not (str/blank? v))
                       (str/includes? value (str/trim v)) (some (comp frags :fragment) (model/evidence-of n)))]
        (ledger/fact n)))))

(defn- withhold-dependants
  "`records` as target `to` may state them, each claim that rests only on one
   taken out of force held for review (`curate/withhold-dependants`, ADR
   0201), its source fields as the curator left them (`curate/as-decided`), and a
   loss naming each claim withheld: `[records losses]`. The pivot itself is
   written as it is."
  [to records]
  (if (= :edn to)
    [records []]
    (let [facts? (not (keeps-history? to))
          rs     (mapv #(-> (curate/withhold-dependants % facts?) (cond-> facts? (update :record curate/as-decided))) records)]
      [(mapv :record rs)
       (vec (for [{:keys [record withheld]} rs a withheld]
              (ledger/about
               (dx/loss {:category :dropped :subject (:id record) :edge :export :source-field (:predicate a)
                         :value (or (get-in a [:value :value/fields :text]) (:value a))
                         :message (str (pr-str (:predicate a)) " rests on a claim taken out of force: withheld for review")})
               (cons (ledger/fact a) (joined-in record a)))))])))

(def ^:private identity-profiles
  "The targets that write an identity claim as `owl:sameAs` or Linked Art's
   `equivalent` (`identity/export-rule`), and so check its conflicts over
   the records they export (`identity-check`)."
  #{:ntriples :turtle :jsonld :crm :crm-only :nquads :trig :linked-art})

(defn- with-native-fields
  "`losses` of the export of `record`, each that names a canonical field also naming,
   under `:loss/native`, the fields of the source its value was read from: the
   subfields, of the field each fact it is about cites, that hold that value or a
   part of it. An institution looks for a loss under its own field."
  [record losses]
  (let [canon? (fn [f] (and (keyword? f) (= "canon" (namespace f))))]
    (if-not (some #(canon? (dx/loss-source-field %)) losses)
      losses
      (let [family (some #(#{"marc21" "intermarc" "unimarc"} (some-> (:predicate %) namespace)) (:assertions record))
            locs   (when family (into {} (map (juxt :id :locator)) (:fragments record)))
            facts  (delay (group-by ledger/fact (:assertions record)))
            by-val (delay (group-by (juxt :predicate :value) (:assertions record)))
            letters (fn [s] (str/replace (text/norm (str s)) #"[^\p{L}\p{N}]" ""))
            fields (fn [{:keys [value] :as a}]
                     (let [v (letters (if (model/structured-value? value) (get-in value [:value/fields :text]) value))]
                       (for [f (keep :fragment (model/evidence-of a)) :let [{:keys [tag subfields] x :value} (locs f)]
                             :when (and tag (seq v))
                             [c t] (if subfields subfields [[nil x]])
                             :let [w (letters (if (= "intermarc" family) (subjects/coded-label (str t)) t))]
                             :when (and (seq w) (or (nil? c) (= w v) (str/includes? v w)))]
                         (keyword family (str "f" tag (when c (str "_" c)))))))]
        (if-not family
          losses
          (for [l losses :let [f (dx/loss-source-field l) v (get-in l [:detail :loss/value])
                               ns (when (canon? f)
                                    (into (sorted-set) (mapcat fields) (or (seq (mapcat #(@facts %) (filter #(= f (second %)) (ledger/facts-of l)))) (when v (@by-val [f v])))))]]
            (cond-> l (seq ns) (assoc-in [:detail :loss/native] ns))))))))

(defn export-records
  "Render WEMI `records` (from `to-wemi`, possibly curated) to target `to`. Returns
   `{:output String :loss [export-loss…] :withheld n}`.

   A target of `identity-profiles` first checks the in-force identity claims
   of `records` against each other (`identity-check/with-conflicts`, ADR
   0061): a claim in conflict is no `owl:sameAs` (no `equivalent`), and its
   diagnostic (`:reconcile/export-identity-conflict`, a warning, no loss) is
   returned with the export's diagnostics under `:loss`. The records given
   are not changed. `:written` counts the documents written: a record the
   target renders to nothing is not (ADR 0131).

   The status policy is applied here, once, for every target. An
   out-of-force assertion (`:rejected`, `:superseded`, `:retracted`) is never
   emitted. A target that states facts emits only facts by default (ADR 0042):
   `:asserted`/`:accepted` (or status-less) assertions. A pending claim
   (`:proposed`, `:needs-review`) — the string-keyed Work, an event, an
   alignment — has no way to say it is one in a plain RDF triple, so it is
   withheld, and `:withheld` counts them; `:with-proposals? true` emits them
   too. An entity that existed only through dropped claims is dropped with
   them (`model/filter-assertions`): an unconfirmed Work is not typed either.
   (`:in-force-only?`, which once asked for facts only, is now the default.)

   A history target (`keeps-history?`, the PROV-O record of provenance) is the
   exception: it states no fact, it records each assertion with its status, so
   it receives them all (ADR 0025).

   A fact stated with no provenance (`model/sourced?`; for a dataset, a fact
   of its facts graph, `stated-facts`) is diagnosed, one
   `unsourced-code` warning per record under `:loss`; with
   `:require-provenance? true` it refuses the export: it throws, and nothing
   is rendered.

   A claim derived from one a curator took out of force is withheld too, with
   a loss naming it, unless a curator accepted it (`withhold-dependants`,
   ADR 0201).

   `:base-iri` names the nodes Palomar mints (entities, records, their
   appellations) under an institution's IRI prefix instead of `urn:palomar:`,
   in every RDF writer and in Linked Art (`export/*base-iri*`);
   one that is no IRI prefix ending in `/` or `#` is refused.

   `:transaction-time`, a local date and time in ISO 8601, is when the records
   are loaded: it is the 005 of a MARC 21 record whose source has none
   (`source/*transaction-time*`, ADR 0246); any other value is refused."
  ([to records] (export-records to records {}))
  ([to records {:keys [with-proposals? bare? require-provenance? base-iri transaction-time]}]
   (when-not (contains? exporters to)
     (throw (ex-info "Unknown target format" {:to to :supported (target-formats)})))
   (when-let [problem (and base-iri (export/base-iri-problem base-iri))]
     (throw (ex-info (str "--base-iri " (pr-str base-iri) " cannot prefix an IRI: " problem)
                     {:base-iri base-iri :problem problem})))
   (when-let [problem (and transaction-time (source/transaction-time-problem transaction-time))]
     (throw (ex-info (str "--transaction-time " (pr-str transaction-time) " cannot be a 005: " problem)
                     {:transaction-time transaction-time :problem problem})))
   (check-accepts! to records)
   (let [{checked :records found :diagnostics} (if (identity-profiles to)
                                                 (identity-check/with-conflicts records)
                                                 {:records records :diagnostics []})
         [records held] (withhold-dependants to checked)
         {:keys [render losses]} (exporters to)
         facts?   (not (or (keeps-history? to) with-proposals?))
         withheld (if facts? (count (filter model/pending? (mapcat :assertions records))) 0)
         records  (mapv (cond
                          (keeps-history? to) identity
                          with-proposals?     model/without-out-of-force
                          :else               #(model/filter-assertions % in-force-or-unstated?))
                        records)
         unsourced (vec (unsourced-facts to records))]
     (when require-provenance? (refuse-unsourced! unsourced))
     (let [[docs lost] (binding [export/*base-iri* base-iri source/*transaction-time* transaction-time]
                         [(into [] (comp (map render) (remove str/blank?)) records)
                          (into [] (mapcat #(with-native-fields % (concat (losses %) (provenance-losses to %)))) records)])]
       {:output   (if bare? (str/join "\n" docs) (wrap to docs)) ; a stream wraps once (`collection`)
        ;; a record the target renders to nothing is refused, its loss
        ;; declared (ADR 0131)
        :written  (count docs)
        :loss     (-> (into (vec found) held)
                      (into unsourced)
                      (into lost))
        :withheld withheld}))))

(defn- invalid-records
  "The records among `records` that carry an `:error` diagnostic (a LIDO
   record that is not valid against its schema, …): validity, not loss."
  [records]
  (filter #(seq (dx/errors (:diagnostics %))) records))

(defn guard-record
  "Why a guarded conversion (ADR 0090) quarantines `record` instead of
   writing it to `to`, or nil when it writes it: `{:record id :reasons
   [...] :detail {...}}`. A record is quarantined when the conversion is
   outside the V1 perimeter (`:outside-perimeter`), when `to` describes no
   resource of its type (`:not-described`), when it is not valid
   (`:invalid`), or when the fidelity audit of the very output `convert`
   writes (`export-opts`) does not find it faithful (`:flagged`, or
   `:unchecked`: what cannot be checked is not vouched for). `ingest` is
   the import's losses, which the audit counts as reported."
  [from to opts record ingest export-opts]
  (let [reasons (cond-> []
                  (not= :guaranteed (perimeter/status from to opts)) (conj :outside-perimeter)
                  (not (accepts? to (resource-type record)))         (conj :not-described)
                  (seq (dx/errors (:diagnostics record)))            (conj :invalid))]
    (if (seq reasons)
      {:record (:id record) :reasons reasons}
      (let [a ((requiring-resolve 'palomar.fidelity/audit-record) to record ingest export-opts)
            v ((requiring-resolve 'palomar.fidelity/verdict) a)]
        (when-not (= :faithful v)
          {:record  (:id record)
           :reasons [v]
           :detail  (into {} (remove (comp empty? val))
                          {:unaccounted   (vec (take 5 (:unaccounted a)))
                           :invented      (vec (take 5 (:invented a)))
                           :roles         (vec (take 5 (get-in a [:roles :unaccounted])))
                           :relations     (vec (take 5 (get-in a [:relations :unaccounted])))
                           :misattributed (vec (take 5 (:misattributed a)))})})))))

(defn- invalid-report [bad]
  {:records (count bad)
   :errors  (vec (take 20 (for [r bad e (dx/errors (:diagnostics r))] (select-keys e [:subject :code :message]))))})

(defn- refuse-invalid!
  "Throws when `bad` holds a record. A stream stops at the first, record
   number `at`, before it is written: it reads no further, and so counts one."
  ([bad] (refuse-invalid! bad nil))
  ([bad at]
   (when (seq bad)
     (throw (ex-info (if at
                       (str "record " at " not valid: the streamed conversion is refused there (:fail-on-invalid?)")
                       (str (count bad) " record(s) not valid: the conversion is refused (:fail-on-invalid?)"))
                     (cond-> (invalid-report bad) at (assoc :at at)))))))

(defn- refuse-unchecked-identity!
  "Throws when the streamed `record`, number `at`, holds an in-force identity
   claim (`identity/relation?`). Whether such a claim may be `owl:sameAs` is
   checked across the records an export writes (`identity-check`, ADR 0061);
   a stream sees one at a time and could find no conflict, so it refuses the
   record rather than write the claim unchecked. No
   streamable source states one: identity claims come from reconciliation,
   over the IR, which converts in batch."
  [record at]
  (when-let [a (first (filter #(and (identity/relation? (:predicate %)) (model/in-force? %)) (:assertions record)))]
    (throw (ex-info (str "record " at " holds an in-force identity claim, which only a batch conversion can check"
                         " against the others: the streamed conversion is refused there")
                    {:at at :record (:id record) :claim (select-keys a [:subject :predicate :value :status])}))))

(defn- with-account [result] (assoc result :account (account result)))

(defn convert
  "Convert `source` from spoke `from` to serialisation `to`. Returns
   `{:output String :loss <conversion-report> :records N :deleted [id…] :invalid {…}}`,
   `:deleted` the identifiers an OAI-PMH response marks deleted (else empty).
   `:records` counts the records written; `:refused`, the records the target
   renders to nothing (a MODS record to MARC 21, ADR 0131), whose loss the
   report declares.

   `opts` is threaded to the importer (e.g. `:record-id` for the single-record
   spokes). A target that states facts gets only facts unless
   `:with-proposals? true` (`export-records`, ADR 0042); the report's
   `:withheld-proposals` says how many claims that left out. A dataset target
   keeps them, each status in its graph. Throws with the supported sets on an
   unknown `from`/`to`.

   Validity is told apart from loss: `:invalid` says how
   many records carry an `:error` diagnostic (a LIDO record not valid against
   its schema), with the first errors. With `:fail-on-invalid? true` such a
   record refuses the whole conversion: it throws, and writes nothing. So
   does a fact with no provenance under `:require-provenance? true`; without
   it, the report's `:unsourced-facts` counts them.

   With `:guard? true` (ADR 0090) every record is audited as written, and
   one the audit does not find faithful, or outside the perimeter, is not
   written: `:quarantine` lists each with its reasons (`guard-record`), and
   `:records` counts those written.

   A record that states no identifier is never written, guarded or not:
   `:unidentified` gives the place of each in its document (ADR 0122).

   `:account` says what became of every record read (`account`, ADR 0214);
   `:no-metadata` names an OAI-PMH response's live records it gives no
   metadata for, and `:resumption-token` says the response is one page of a
   longer list. A key `request` does not take is refused."
  [{:keys [from to source opts with-proposals? fail-on-invalid? require-provenance? base-iri transaction-time guard?] :or {opts {}} :as request}]
  (check-request! request #{:from :to :source :opts :with-proposals? :fail-on-invalid? :require-provenance? :base-iri :transaction-time :guard?})
  (when-not (contains? (source-formats) from)
    (throw (ex-info "Unknown source format" {:from from :supported (source-formats)})))
  (when-not (contains? exporters to)
    (throw (ex-info "Unknown target format" {:to to :supported (target-formats)})))
  (let [{all :records ingest :ingest deleted :deleted none :unidentified cs :collisions rs :repeats
         bare :no-metadata token :resumption-token} (to-wemi from opts source)
        ;; guarded (ADR 0090): a record the audit does not vouch for is
        ;; quarantined, not written
        ;; record by record, not by id
        checked         (when guard?
                          (mapv #(vector % (guard-record from to opts % ingest {:with-proposals? (boolean with-proposals?) :base-iri base-iri :transaction-time transaction-time}))
                                all))
        quarantine      (when guard? (vec (keep second checked)))
        records         (if guard? (vec (keep (fn [[r q]] (when-not q r)) checked)) all)
        bad             (invalid-records records)
        _               (when fail-on-invalid? (refuse-invalid! bad))
        projection-loss (dx/collect-many records)
        {output :output export-loss :loss withheld :withheld written :written}
        (export-records to records {:with-proposals? with-proposals? :require-provenance? require-provenance?
                                    :base-iri base-iri :transaction-time transaction-time})
        found           (filter #(= identity-check/code (:code %)) export-loss)
        unsourced       (filter #(= unsourced-code (:code %)) export-loss)]
    (with-account
      (cond->
       {:output  output
        :records written
     ;; an OAI response's deleted records: a synchroniser
     ;; must remove them, so they are part of the result, not dropped
        :deleted (vec deleted)
        :invalid (invalid-report bad)
        :loss    (cond-> (assoc (lr/conversion-report (concat ingest projection-loss export-loss)
                                                      {:records (count records)})
                                :withheld-proposals withheld)
                ;; identity claims the export found in conflict: no owl:sameAs (ADR 0061)
                   (seq found) (assoc :identity-conflicts (vec found))
                ;; facts stated with no provenance: said, not lost
                   (seq unsourced) (assoc :unsourced-facts {:records (count unsourced)
                                                            :facts   (reduce + (map (comp :count :detail) unsourced))}))}
        guard? (assoc :quarantine quarantine)
      ;; records the target cannot write (ADR 0131)
        (< written (count records)) (assoc :refused (- (count records) written))
      ;; records that state no identifier: not converted, in any mode (ADR 0122)
        (seq none) (assoc :unidentified none)
      ;; different records of one identifier: none written; a repeat, once (ADR 0127)
        (seq cs) (assoc :collisions cs)
        (seq rs) (assoc :repeats rs)
        (seq bare) (assoc :no-metadata bare)
        token      (assoc :resumption-token token)))))

(defn convert-report
  "Convenience: `convert` plus the human-readable loss report appended, for CLI /
   audit display."
  [request]
  (let [{:keys [loss] :as result} (convert request)]
    (assoc result :report (lr/format-conversion-report loss))))

(defn identity-census
  "A first reading of a stream's `records` (`stream-source`), for
   `convert-stream`'s `:census` (ADR 0127): the digests of the ids that
   different records share, as a set. A record that states no identifier
   is not counted."
  [records]
  (let [seen (java.util.HashMap.) many (java.util.HashSet.)]
    (doseq [r records :when (not (unidentified? r))]
      (let [d (digest-set/digest (:id r)) c (content-digest r)
            was (.putIfAbsent seen d c)]
        (when (and was (not= was c)) (.add many d))))
    many))

(defn convert-stream
  "Streaming conversion (WP-7 / DoD #6): convert a reducible/seq `records` source —
   raw imported records of spoke `from` — to target `to`, calling `(emit doc)` with
   each rendered non-blank document and folding a **bounded** loss report. Returns
   `{:records N :loss <conversion-report>}`.

   Constant memory in the corpus size: unlike `convert`/`to-wemi` (which `mapv` the
   whole corpus into a vector), this `reduce`s the record stream, holding one record
   at a time plus a loss accumulator bounded by the distinct fields/categories/edges
   (`palomar.loss-report/accumulate`), never by N. It is sound to stream because the
   Work-id convergence across records is carried by the content-derived ids
   (ADR 0008), not by a global clustering pass (roadmap §10, 'converter →
   store': Palomar streams the triples, a store deduplicates by id). One check
   is across records and so batch-only: the identity check an RDF or Linked Art
   export runs (`identity-check`); a streamed record holding an in-force
   identity claim is refused (`refuse-unchecked-identity!`). No streamable
   source states one.

   Each document is emitted bare: for an XML target with a collection element,
   the caller writes `(collection to)` around the stream, once.

   Edge scope: folds the per-record **projection** and **export** edges. Import-edge
   (report-at-ingest) loss is the importer's separate output, which a record stream
   does not carry; so the streamed report's per-edge / per-category / per-field
   counts equal the batch report's **iff the importer emits no ingest loss** — which
   holds for every streamable spoke (the MARC family importers report none, and the
   LIDO stream carries its import-edge losses on its records; pinned by
   `convert-stream-test`). For a hypothetical streamable spoke with report-at-ingest
   loss the streamed report would under-count the import edge — fold the importer's
   `:diagnostics` into the same accumulator then. `:distinct-losses` (O(N)) is always
   batch-only. Throws on an unknown `from`/`to`.

   `:source-sha256` is the digest of the document streamed (`source-digest`):
   each record carries it as batch does, so the provenance names the same
   document. Without it no record names its document.

   With `:guard? true` (ADR 0090) each record is audited before it is
   written; one the audit does not vouch for is not written but handed to
   `(quarantine held)` (`guard-record`'s map, the record's 1-based place
   as `:at`), and `:quarantined` counts them. `:records` counts the
   records written, and `:refused` those the target renders to nothing
   (ADR 0131).

   A record that states no identifier is not written (`:unidentified`, its
   place and reason, ADR 0122). Records of one id are sorted as in batch
   (ADR 0127): with `:census` (`identity-census`, a first reading of the
   same document), the different records of one id are none of them
   written (`:collisions`); without it, the stream cannot withhold a
   record it has written, and a record that differs from an earlier one
   of its id refuses the conversion. A record that repeats an earlier one
   is written once (`:repeats`). Each id is kept as a 64-bit digest, with
   the digest of its record's content and its place.

   `:account` and an unknown key of `request` are as in `convert`."
  [{:keys [from to records with-proposals? fail-on-invalid? require-provenance? base-iri transaction-time source-sha256 guard? quarantine census] :as request} emit]
  (check-request! request #{:from :to :records :with-proposals? :fail-on-invalid? :require-provenance? :base-iri :transaction-time
                            :source-sha256 :guard? :quarantine :census})
  (when-not (contains? spokes/plugins from)
    (throw (ex-info "Unknown source format" {:from from :supported (source-formats)})))
  (when-not (contains? exporters to)
    (throw (ex-info "Unknown target format" {:to to :supported (target-formats)})))
  (let [to-pivot (pivot-of from)
        compiled (compiled-mappings from)
        ;; id digest -> [content digest, first place]
        seen     (java.util.HashMap.)
        clashes  (volatile! (sorted-map))
        repeats  (volatile! [])
        result   (reduce
                  (fn [{:keys [n pos acc withheld invalid errors] [ur uf] :unsourced held-n :held :as state} raw0]
                    (if (unidentified? raw0)
                      ;; no identifier: not converted (ADR 0122)
                      (-> state (update :pos inc) (update :unidentified conj (unidentified-entry raw0)))
                    ;; validity is read after normalisation, as in batch; an
                    ;; invalid record stops the stream before it is written
                    ;; when asked to; else it is counted
                      (let [at   (inc pos)
                            d    (digest-set/digest (:id raw0))
                            c    (content-digest raw0)
                            [c0 at0] (.get seen d)
                            fate (cond (and census (.contains ^java.util.Set census d)) :collision
                                       (nil? c0) (do (.put seen d [c at]) :first)
                                       (= c0 c)  :repeat
                                       :else     (throw (ex-info (str "record " at " of the document has the same identifier "
                                                                      (pr-str (:id raw0)) " as record " at0 " but states otherwise:"
                                                                      " the two would merge into one resource, and record " at0
                                                                      " is written; the streamed conversion is refused (read it from a file)")
                                                                 {:at at :of at0 :id (:id raw0)})))]
                        (if (not= :first fate)
                          (do (if (= :collision fate)
                                (vswap! clashes update (:id raw0) (fnil conj []) at)
                                (vswap! repeats conj {:id (:id raw0) :at at :of at0}))
                              (assoc state :pos at))
                          (let [raw  raw0
                                norm (:record (runtime/run-phase (with-digest (in-nfc raw) source-sha256) compiled :normalize))
                                bad  (invalid-records [norm])
                                _    (when fail-on-invalid? (refuse-invalid! bad at))
                                wemi (withhold-corrupt (to-pivot norm))
                                _    (refuse-unchecked-identity! wemi at)
                          ;; guarded (ADR 0090): a record the audit does not
                          ;; vouch for is handed to `quarantine`, not written
                                held (when guard? (guard-record from to {} wemi [] {:with-proposals? (boolean with-proposals?) :base-iri base-iri :transaction-time transaction-time}))
                                _    (when (and held quarantine) (quarantine (assoc held :at at)))
                                {doc :output loss :loss w :withheld}
                                (if held
                                  {:output "" :loss [] :withheld 0}
                                  (try (export-records to [wemi] {:with-proposals? with-proposals? :bare? true
                                                                  :require-provenance? require-provenance?
                                                                  :base-iri base-iri :transaction-time transaction-time})
                                       (catch clojure.lang.ExceptionInfo e
                                         (if (:unsourced (ex-data e))
                                           (throw (ex-info (str "record " at ": " (ex-message e) "; the streamed conversion is refused there")
                                                           (assoc (ex-data e) :at at)))
                                           (throw e)))))
                                found (filter #(= unsourced-code (:code %)) loss)]
                            (when-not (str/blank? doc) (emit doc))
                            {:n        (inc n)
                             :refused  (cond-> (:refused state 0) (and (not held) (str/blank? doc)) inc)
                             :pos      at
                             :unidentified (:unidentified state)
                             :held     (cond-> held-n held inc)
                             :unsourced [(+ ur (count found)) (+ uf (reduce + (map (comp :count :detail) found)))]
                             :invalid  (+ invalid (count bad))
                             :errors   (into errors (take (max 0 (- 20 (count errors))))
                                             (:errors (invalid-report bad)))
                             :withheld (+ withheld w)
                             :acc      (if held acc (lr/accumulate acc (concat (dx/collect wemi) loss)))})))))
                  {:n 0 :pos 0 :unidentified [] :held 0 :acc lr/empty-acc :withheld 0 :invalid 0 :errors [] :unsourced [0 0]}
                  records)
        [ur uf]  (:unsourced result)
        refused  (:refused result 0)
        written  (- (:n result) (:held result) refused)]
    (with-account
      (cond-> {:records written
               :invalid {:records (:invalid result) :errors (:errors result)}
               :loss    (cond-> (assoc (lr/finalize (:acc result) {:records written})
                                       :withheld-proposals (:withheld result))
                          (pos? ur) (assoc :unsourced-facts {:records ur :facts uf}))}
        guard? (assoc :quarantined (:held result))
        (pos? refused) (assoc :refused refused)
        (seq (:unidentified result)) (assoc :unidentified (:unidentified result))
        (seq @clashes) (assoc :collisions (vec (for [[id ats] @clashes] {:id id :at ats})))
        (seq @repeats) (assoc :repeats @repeats)))))
