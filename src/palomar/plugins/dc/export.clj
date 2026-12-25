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
   elements with no canonical home (type, format, …) were already dropped at
   import; they do not reappear — the round-trip's hard loss.

   Output is built as a string (correct XML escaping, a stable `dc:` prefix, the
   predefined `xml:` prefix for `xml:lang`) rather than via `data.xml/emit`, for
   the same reason `palomar.plugins.lrmoo.export` renders N-Triples directly: full
   control over the surface form. The result re-imports through
   `palomar.plugins.dc` (whose `rewrite-tags` keys on the namespace URI, not the
   prefix). Like the LRMoo exporter, this is kept out of the plugin map's
   `:exporter` slot to avoid a require cycle — wiring is a later assembly step."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.plugins.dc :as dc]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.export-coverage :as cov]
            [palomar.plugins.qualified :as qualified]
            [palomar.plugins.subjects :as subjects]
            [palomar.retention :as retention]))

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
      (->> (map (fn [q o] (cond-> q (:canon/role q) (assoc :canon/role (agents/written-role o))))
                occs (agents/occurrences record))
           (remove #(= :provider (:canon/role %))))
      occs)))

(defn- element
  "The DC element of occurrence `occ` of `p`, written by default as `local`:
   an agent's per its role, a form's `type` (ADR 0087)."
  [p local occ]
  (cond (= :canon/agent p)                         (get role->dc (:canon/role occ) local)
        (= :form (:canon/subject-relation occ))    "type"
        :else                                      local))

(defn- xml-escape [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")))

(defn- attr-escape [s]
  (str/replace (xml-escape s) "\"" "&quot;"))

(defn- dc-line [local {value :value lang :canon/lang}]
  (str "  <dc:" local
       (when lang (str " xml:lang=\"" (attr-escape lang) "\""))
       ">" (xml-escape value) "</dc:" local ">"))

(defn ->dc-xml
  "Render `record`'s canonical content as a Dublin Core XML `<metadata>` document,
   or `nil` if it carries no exportable canonical field."
  [record]
  (let [lines (for [[p local] canon->dc
                    occ        (occurrences record p)
                    :when      (some? (:value occ))]
                (dc-line (element p local occ) occ))]
    (when (seq lines)
      (str "<metadata xmlns:dc=\"" dc/dc-uri "\">\n"
           (str/join "\n" lines)
           "\n</metadata>"))))

(defn- subject-read-back
  "Subject `s` as a DC re-import reads its `dc:subject` back: a term of no
   stated type it is about (ADR 0084), its heading whole, its language; no
   scheme, id, source or subdivision (ADR 0077). A form is no `dc:subject`:
   it is reported whole (`export-losses`), its kind and relation with it, so
   none is reported as written in another role (ADR 0087)."
  [s]
  (cond-> (assoc s :scheme nil :id nil :source nil :subdivisions [])
    (not= :form (:relation s)) (assoc :kind :term :relation :about)))

(def ^:private written
  "The canonical fields and coords the DC export writes (a rights scope is
   reported: `dc:rights` cannot say it; a subject's coords, per subject, by
   `subject-read-back`)."
  (into (into #{:canon/role :canon/lang :canon/rights-scope} subjects/subject-coords) (map first) canon->dc))

(defn export-losses
  "Export-edge loss (ADR 0015) for the canonical→DC projection: agents whose role
   DC has no element for, and the relation/source collapse (one
   `:under-specified` per affected predicate), plus one `:dropped` per predicate
   the DC export does not write at all (`export-coverage/unexpressed`: e.g. a
   digital object, a uniform title, another spoke's native fields; one
   about the record or a copy is `:inexpressible`, ADR 0091)."
  [record]
  (into (cond-> []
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
        (concat (for [s (subjects/occurrences record) :when (= :form (:relation s))]
                  (dx/loss {:category :under-specified :subject (:id record) :edge :export
                            :source-field :canon/subject :value (:heading s) :cause :inexpressible
                            :message (str "form " (pr-str (:heading s)) " written as dc:type, which a Dublin Core reading takes for no subject")}))
                ;; DC describes the resource: a field about the record or a
                ;; copy has no element (ADR 0091)
                (map #(cond-> % (retention/record-field? (dx/loss-source-field %)) (assoc-in [:detail :loss/cause] :inexpressible))
                     (cov/unexpressed record written "Dublin Core"))
                (subjects/unwritten-coords record "Dublin Core" subject-read-back)
                (cov/provider-losses record "Dublin Core")
                (cov/occurrence-losses record "Dublin Core")
                (cov/scope-losses record "dc:rights")
                (cov/role-losses record "Dublin Core")
                (cov/date-event-losses record "Dublin Core"))))

(defn exporter
  "ADR 0007 exporter: render the canonical view of `records` as Dublin Core XML
   and report the canonical→DC under-specifications (ADR 0015).
   `(fn [opts records] -> {:output String :diagnostics [...]})`."
  [_opts records]
  {:output      (->> records (keep ->dc-xml) (str/join "\n"))
   :diagnostics (into [] (mapcat export-losses) records)})
