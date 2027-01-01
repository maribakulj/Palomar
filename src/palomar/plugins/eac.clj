(ns palomar.plugins.eac
  "EAC-CPF importer spoke (ADR 0045): an archival authority record — a person,
   a corporate body or a family — read as a RiC-O agent.

   An EAC-CPF record describes an agent, not a resource, so it does not go
   through the canonical floor or the WEMI projection: it keeps its natives
   (`:eac/*`) and projects to a `rico:Person`, `rico:CorporateBody` or
   `rico:Family` (`entityType`), with:
   - its names (`rico:name`), the authorized one first;
   - its existence dates (`rico:date`, as transcribed; a range is
     `from/to`, a lone end `/1885`);
   - its history (`rico:history`, the `biogHist` text);
   - its record id (`rico:identifier`).

   Its `entityId`, when it is an IRI, is the agent's IRI: identity by an
   authority identifier (ADR 0041). A local `recordId` names the record, not
   the agent. Its `otherRecordId`s are kept as natives
   (`:eac/other-record-id`), not projected. Its relations are kept as natives and reported as loss: their
   targets in the samples are file names, not IRIs, and RiC-O's relation
   types need their own mapping. Every other value of the document is reported
   too (`palomar.plugins.unread`, ADR 0205). EAC-CPF 1.x and 2.0 are both read, by local name.

   The record's id comes from its maintenance agency and `recordId`, encoded
   as the EAD ids are (`model/encode-name`, ADR 0044)."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.plugins.unread :as unread]
            [palomar.rules :as rules]
            [palomar.runtime :as runtime]
            [palomar.xml :as rx]))

(defn- local [tag] (when tag (name tag)))

(defn- children
  ([el] (filter map? (:content el)))
  ([el nm] (filter #(= nm (local (:tag %))) (children el))))

(defn- child [el nm] (first (children el nm)))

(defn- text [el]
  (some-> (str/join " " (map str/trim (filter string? (tree-seq map? :content el))))
          (str/replace #"\s+" " ") str/trim not-empty))

(defn- attr [el nm] (some (fn [[k v]] (when (= nm (name k)) v)) (:attrs el)))

(defn- exist-dates
  "The existence dates `el` states, as transcribed: a range is `from/to`,
   so a lone end (`/1885`) is not read as a beginning, and the dates of a
   `dateSet` stay apart."
  [el]
  (let [one (fn [d] (if (= "dateRange" (local (:tag d)))
                      (let [[from to] (map #(text (child d %)) ["fromDate" "toDate"])]
                        (when (or from to) (str from "/" to)))
                      (text d)))
        ds  (child el "dateSet")]
    (if (seq (children el))
      (not-empty (str/join "; " (keep one (if ds (concat (children ds) (remove #{ds} (children el))) (children el)))))
      (text el))))

(def ^:private ignored
  "What this reader does not report, and why (`palomar.plugins.unread`)."
  (merge {"@schemaLocation" "where the schema is, not the agent"
          "nameEntry.status" "whether the name is the authorized one: it is read first"
          "authorizedForm"   "the same, in EAC-CPF 1.x"}
         (zipmap ["control.countryEncoding" "control.dateEncoding" "control.languageEncoding"
                  "control.repositoryEncoding" "control.scriptEncoding"]
                 (repeat "the code list of the document's own codes, not a value of the agent"))))

(defn- leaves
  "The leaves of the document `root`, each named by the part of its section
   it is in (`functions`, `sources`), and not in `read`."
  [root read]
  (let [top (str "/*[local-name()='" (local (:tag root)) "'][1]")]
    (map #(unread/part-of % top #{"control" "cpfDescription" "identity" "description" "relations"})
         (unread/xml-leaves [root top] read))))

(defn importer
  "ADR 0007 importer: one record per EAC-CPF document (see the ns doc)."
  [_opts source]
  (let [s       (if (string? source) source (input/text source))
        root    (rx/parse-str s)
        _       (when-not (#{"eac" "eac-cpf"} (local (:tag root)))
                  (throw (ex-info "eac: not an EAC-CPF document" {:root (local (:tag root))})))
        control (child root "control")
        agency  (or (text (child (child control "maintenanceAgency") "agencyCode")) "")
        rec-id  (text (child control "recordId"))
        rid     (keyword "eac" (str/join "_-" (map model/encode-name
                                                   (if rec-id [agency rec-id] ["" (str "h" (model/sha256-hex s 12))]))))
        cpf     (child root "cpfDescription")
        ident   (child cpf "identity")
        desc    (child cpf "description")
        ;; an absolute XPath from the root element read (`eac` in 2.0,
        ;; `eac-cpf` in 1.x); a step is a name (its first occurrence) or
        ;; [name n] (its n-th, 1-based)
        x       (fn [& steps] [{:selector {:type  :xpath
                                           :value (apply str (for [st (cons (local (:tag root)) steps)
                                                                   :let [[nm i] (if (vector? st) st [st 1])]]
                                                               (str "/*[local-name()='" nm "'][" i "]")))}}])
        nat     (fn [p v ev] (when v (model/assertion {:subject rid :predicate p :value v
                                                       :provenance (model/provenance {:pass :ingest :evidence ev})})))
        ;; each name entry with the path to it, a parallel one's inside its group
        entries (concat (map-indexed (fn [i n] [n ["cpfDescription" "identity" ["nameEntry" (inc i)]]])
                                     (children ident "nameEntry"))
                        (apply concat (map-indexed (fn [j par]
                                                     (map-indexed (fn [k n] [n ["cpfDescription" "identity" ["nameEntryParallel" (inc j)]
                                                                                ["nameEntry" (inc k)]]])
                                                                  (children par "nameEntry")))
                                                   (children ident "nameEntryParallel"))))
        named   (for [[n path] entries
                      :let [parts (children n "part")
                            t     (if (seq parts) (str/join ", " (keep text parts)) (text n))]
                      :when t]
                  {:name t :path path
                   ;; what of the entry the name is: its parts, when it has some
                   :read (if (seq parts) (for [i (range (count parts))] (conj path ["part" (inc i)])) [path])
                   :authorized (or (= "authorized" (attr n "status")) (seq (children n "authorizedForm")))})
        ;; the authorized names first; a name given twice is attested where it first is
        names   (let [ordered (concat (filter :authorized named) (remove :authorized named))
                      firsts  (reduce (fn [m e] (if (contains? m (:name e)) m (assoc m (:name e) e))) {} ordered)]
                  (map firsts (distinct (map :name ordered))))
        rel-els (children (child cpf "relations"))
        ;; each relation element's rank among its same-named siblings, for its XPath
        rel-nth (map (fn [i r] (inc (count (filter #(= (local (:tag r)) (local (:tag %))) (take i rel-els)))))
                     (range) rel-els)
        rels    (for [r rel-els
                      :let [target (or (child r "targetEntity") r)]]
                  (model/structured (cond-> {:element (local (:tag r))}
                                      (attr target "valueURI")            (assoc :target (attr target "valueURI"))
                                      (text target)                       (assoc :label (text target))
                                      (attr (child r "relationType") "valueURI") (assoc :type (attr (child r "relationType") "valueURI")))))
        as      (remove nil?
                        (concat
                         [(nat :eac/record-id rec-id (x "control" "recordId"))
                          (nat :eac/agency-code (not-empty agency) (x "control" "maintenanceAgency" "agencyCode"))
                          (let [et (child ident "entityType")]
                            (if-let [v (attr et "value")]
                              (nat :eac/entity-type v (update-in (x "cpfDescription" "identity" "entityType") [0 :selector :value] str "/@value"))
                              (nat :eac/entity-type (text et) (x "cpfDescription" "identity" "entityType"))))
                          (nat :eac/exist-dates (exist-dates (child desc "existDates")) (x "cpfDescription" "description" "existDates"))]
                         ;; an IRI first: it names the agent (ADR 0041)
                         (sort-by #(if (nt/iri-problem (:value %)) 1 0)
                                  (keep-indexed (fn [i e] (nat :eac/entity-id (text e) (x "cpfDescription" "identity" ["entityId" (inc i)])))
                                                (children ident "entityId")))
                         (map-indexed (fn [i b] (nat :eac/biog-hist (text b) (x "cpfDescription" "description" ["biogHist" (inc i)])))
                                      (children desc "biogHist"))
                         ;; the record's ids in other systems: kept
                         ;; as natives, read by `palomar.mentions` as ids
                         (map-indexed (fn [i o] (nat :eac/other-record-id (text o) (x "control" ["otherRecordId" (inc i)])))
                                      (children control "otherRecordId"))
                         (map-indexed (fn [i {n :name path :path}]
                                        (nat (if (zero? i) :eac/authorized-name :eac/name) n (apply x path)))
                                      names)
                         (map (fn [rel n] (nat :eac/relation rel (x "cpfDescription" "relations" [(:element (:value/fields rel)) n])))
                              rels rel-nth)))
        at      (fn [steps] (get-in (apply x steps) [0 :selector :value]))
        read    (-> (into #{} (comp (remove #(#{:eac/relation :eac/authorized-name :eac/name} (:predicate %)))
                                    (map #(get-in % [:provenance :evidence 0 :selector :value])))
                          as)
                    (into (comp (mapcat :read) (map at)) named)
                    (into (mapcat (fn [r n]
                                    (let [el   (at ["cpfDescription" "relations" [(local (:tag r)) n]])
                                          step #(str el "/*[local-name()='" % "'][1]")
                                          tgt  (if (child r "targetEntity") (step "targetEntity") el)]
                                      [tgt (str tgt "/@valueURI") (str (step "relationType") "/@valueURI")]))
                                  rel-els rel-nth)))
        unread  (unread/losses {:subject rid :format "eac" :label "EAC-CPF" :read read :ignored ignored} (leaves root read))]
    {:records     [(model/record {:id rid :kind :archival-authority :source (name rid) :assertions (vec as)})]
     :diagnostics (vec (concat
                        ;; named by its content, the record's id changes with any edit (ADR 0047)
                        (when-not rec-id
                          [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :eac/recordId
                                     :message (str "the record states no recordId: it is named by the document's digest,"
                                                   " and changes whenever the document does")})])
                        unread
                        (when (and (seq names) (not-any? :authorized names))
                          [(dx/loss {:category :under-specified :subject rid :edge :import :source-field :eac/authorized-name
                                     :value (:name (first names))
                                     :message (str "the record says of no name that it is the authorized one: "
                                                   (pr-str (:name (first names))) ", its first, is taken for it")})])
                        (when (seq rels)
                          [(dx/loss {:category :dropped :subject rid :edge :import :source-field :eac/relation
                                     :aspect :relation
                                     :message (str (count rels) " relation(s) kept as natives but not projected: RiC-O"
                                                   " relation types need their own mapping (ADR 0045)")})])))}))

(def plugin
  "The EAC-CPF importer plugin (ADR 0007): natives only, no canonical mapping."
  {:plugin/spec-version 1
   :id                  :palomar/eac-cpf
   :input-format        :xml
   :mapping             []
   :importer            importer
   :doc                 "EAC-CPF authority records — persons, corporate bodies and families as RiC-O agents."})

;; --- projection: a RiC-O agent (ADR 0045) -----------------------------------------

(def ^:private agent-kinds
  {"person" :rico/Person "corporateBody" :rico/CorporateBody "family" :rico/Family})

(defn- native [record p]
  (some #(when (and (= p (:predicate %)) (string? (:value %))) (:value %))
        (remove model/out-of-force? (:assertions record))))

(defn agent-class
  "The RiC-O class of the agent an EAC-CPF record describes: the one its
   `entityType` names, `rico:Agent` when it names none."
  [record]
  (get agent-kinds (native record :eac/entity-type) :rico/Agent))

(defn agent-key
  "The key `agent-node` mints the described agent from: its `entityId` when
   that is an IRI, else the record's id."
  [record]
  (let [eid (native record :eac/entity-id)
        iri (when (and eid (nil? (nt/iri-problem eid))) eid)]
    (if iri iri [(str (:id record))])))

(defn agent-node
  "The node the projection makes of the agent an EAC-CPF record describes:
   its `entityId`'s when that is an IRI (identity by an authority
   identifier, ADR 0041), else the record's, of its `agent-class`.
   `palomar.mentions` names the described agent's mention by it."
  [record]
  (model/mint-entity-id (agent-class record) (agent-key record)))

(defn- runner
  [record]
  (let [rid   (:id record)
        as    (remove model/out-of-force? (:assertions record))
        vals  (fn [p] (filter #(and (= p (:predicate %)) (string? (:value %))) as))
        kind  (get agent-kinds (some :value (vals :eac/entity-type)) :rico/Agent)
        eid   (some :value (vals :eac/entity-id))
        iri   (when (and eid (nil? (nt/iri-problem eid))) eid)
        ag    (agent-node record)
        prov  (fn [a] (cond-> {:pass :infer :rule :rule.eac/project :derivation [rid]}
                        (seq (model/evidence-of a)) (assoc :evidence (model/evidence-of a))))
        claim (fn [p a] {:kind :assertion :value (model/assertion {:subject ag :predicate p :value (:value a) :status :asserted
                                                                   :provenance (model/provenance (prov a))})})]
    (concat
     [{:kind :entity :value (model/entity (cond-> {:id ag :kind kind :key (if iri iri [(str rid)])
                                                   :provenance (model/provenance (prov nil))}
                                            iri (assoc :iri iri)))}]
     (map #(claim :rico/name %) (concat (vals :eac/authorized-name) (vals :eac/name)))
     (map #(claim :rico/identifier %) (concat (vals :eac/record-id) (rest (vals :eac/entity-id))))
     (map #(claim :rico/date %) (vals :eac/exist-dates))
     (map #(claim :rico/history %) (vals :eac/biog-hist)))))

(def rule
  "The compiled `:infer` projection of an authority record (ADR 0045)."
  (rules/compiled-rule {:id :rule.eac/project :phase :infer :runner (comp vec runner)}))

(defn project
  "`record` with its RiC-O agent."
  [record]
  (:record (runtime/run-phase record [rule] :infer)))
