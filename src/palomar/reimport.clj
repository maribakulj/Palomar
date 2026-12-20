(ns palomar.reimport
  "A curated record's decisions carried onto its re-import (ADR 0067).

   A curation decision is an annotation about a claim, by the claim's
   `assertion-id`, a digest of its subject, predicate and value. A
   re-import of the record from its source re-makes the claims; when the
   record was edited, a local agent's id may change (ADR 0063 §2: an
   occurrence of a name given once, then twice, is keyed by its content),
   and with it the id of every claim about it. The decision would then be
   about no claim.

   So a claim is also found by its **fingerprint** (`fingerprints`): the
   record's id, its subject and its target each as the content of the
   local agent's occurrence (`mentions/occurrence-contents`, no ordinal) or,
   for another node, its IRI or its id, and the predicate. `carry` takes
   each annotation of the curated record to the re-imported one:

   - `:kept` when its claim's id is in the re-import;
   - `:reanchored` when exactly one claim of the re-import has its claim's
     fingerprint (and no other claim of the curated record had it): the
     annotation is about that claim now, and a `reanchor-predicate`
     annotation records the old claim's id;
   - `:orphaned` otherwise, `:no-claim` (no claim answers: the occurrence
     was edited or removed) or `:several-claims` (two answer: an occurrence
     of the very same content was added, or the curated record had two), or,
     in `carry-records`, `:record-absent` (the re-import has no record of
     that id).
     The annotation is kept, about the old claim, and an `orphan-code`
     warning on the record says why it is not applied. Nothing is guessed.

   A kept or re-anchored claim takes the status of its last decision
   (`curate/decision-predicate`, its `:to`) when the re-import holds it
   pending; one the re-import holds otherwise is left as it is, and the
   report says so (`:status :not-pending`)."
  (:require [palomar.curate :as curate]
            [palomar.mentions :as mentions]
            [palomar.model :as model]))

(def reanchor-predicate
  "The annotation predicate that records a re-anchored decision's old claim."
  :palomar.curation/reanchored)

(def orphan-code
  "The diagnostic of a decision no claim of the re-import takes."
  :curation/orphan-decision)

(defn fingerprints
  "`{assertion-id fingerprint}` for the assertions of `record`: `[record-id
   subject predicate value]`, a node being `[:occurrence content]` for a
   local agent (`mentions/occurrence-contents`), `[:iri iri]` for an entity
   with an IRI, else `[:id id]`, and a value that is no reference `[:value
   v]`."
  [record]
  (let [occ  (mentions/occurrence-contents record)
        iris (into {} (keep (fn [e] (when (:iri e) [(:id e) (:iri e)]))) (:entities record))
        node (fn [id] (cond (occ id)  [:occurrence (occ id)]
                            (iris id) [:iri (iris id)]
                            :else     [:id id]))
        val  (fn [v] (if (model/reference-value? v) (node (:value/target v)) [:value v]))]
    (into {} (for [a (:assertions record)]
               [(model/assertion-id a) [(:id record) (node (:subject a)) (:predicate a) (val (:value a))]]))))

(def ^:private applied
  "The statuses a carried decision gives a pending claim."
  #{:accepted :rejected :needs-review})

(defn- place
  "Where the annotations about the curated record's claim `about` go."
  [new-ids old-fps old-count new-by-fp about]
  (let [fp (old-fps about)]
    (cond
      (new-ids about)              {:outcome :kept :to about}
      (nil? fp)                    {:outcome :orphaned :reason :no-claim}
      (< 1 (old-count fp))         {:outcome :orphaned :reason :several-claims :candidates []}
      :else
      (let [cs (new-by-fp fp [])]
        (case (count cs)
          0 {:outcome :orphaned :reason :no-claim}
          1 {:outcome :reanchored :to (first cs)}
          {:outcome :orphaned :reason :several-claims :candidates cs})))))

(defn carry
  "The annotations of `old` (a curated record) carried onto `new` (its
   re-import), as the ns doc says: `{:record :report}`, the report one entry
   per claim of `old` an annotation is about, `{:about :outcome :to :reason
   :candidates :status}`."
  [old new]
  (let [old-fps   (fingerprints old)
        new-fps   (fingerprints new)
        old-count (frequencies (vals old-fps))
        new-by-fp (reduce (fn [m a] (let [id (model/assertion-id a)] (update m (new-fps id) (fnil conj []) id)))
                          {} (:assertions new))
        new-ids   (set (keys new-fps))
        abouts    (distinct (map :about (:annotations old)))
        places    (into {} (for [ab abouts] [ab (place new-ids old-fps old-count new-by-fp ab)]))
        carried   (mapv (fn [an] (let [{:keys [outcome to]} (places (:about an))]
                                   (if (= :reanchored outcome) (assoc an :about to) an)))
                        (:annotations old))
        notes     (for [ab abouts :let [{:keys [outcome to]} (places ab)] :when (= :reanchored outcome)]
                    (model/annotation {:about to :predicate reanchor-predicate
                                       :value (model/structured {:from ab})
                                       :provenance (model/provenance {:rule :reimport/reanchor})}))
        last-to   (reduce (fn [m an] (if (= curate/decision-predicate (:predicate an))
                                       (assoc m (:about an) (get-in an [:value :value/fields :to]))
                                       m))
                          {} carried)
        by-id     (into {} (map (juxt model/assertion-id identity)) (:assertions new))
        status    (into {} (for [ab abouts
                                 :let [{:keys [to]} (places ab) s (last-to to)]
                                 :when (and to s)]
                             [ab (cond (not (applied s))              :not-applied
                                       (model/pending? (by-id to))    s
                                       :else                          :not-pending)]))
        set-to    (into {} (for [ab abouts :let [{:keys [to]} (places ab)] :when (applied (status ab))] [to (status ab)]))
        orphans   (for [ab abouts :let [p (places ab)] :when (= :orphaned (:outcome p))]
                    (model/diagnostic
                     {:severity :warning :code orphan-code :subject (:id new)
                      :message  (str "a curation decision about a claim of the curated record is not applied: "
                                     (name (:reason p)))
                      :detail   (cond-> {:about ab :reason (:reason p)} (seq (:candidates p)) (assoc :candidates (:candidates p)))}))]
    {:record (cond-> (-> new
                         (update :assertions (partial mapv (fn [a] (if-let [s (set-to (model/assertion-id a))] (assoc a :status s) a))))
                         (assoc :annotations (into (vec (:annotations new)) (concat carried notes))))
               (seq orphans) (update :diagnostics (fnil into []) orphans))
     :report (vec (for [ab abouts]
                    (cond-> (assoc (places ab) :about ab)
                      (status ab) (assoc :status (status ab)))))}))

(defn carry-records
  "`carry` for each record of `news` (a re-import) the curated `olds` hold
   by its id; a record of `news` no record of `olds` names is as it is. A
   curated record the re-import no longer holds has its decisions reported
   too, each `:orphaned` for `:record-absent`: none is applied, and none is
   lost without a word. `{:records :report}`, each report entry with its
   `:record`."
  [olds news]
  (let [by-id   (into {} (map (juxt :id identity)) olds)
        new-ids (set (map :id news))
        rs      (for [n news]
                  (if-let [o (by-id (:id n))]
                    (let [{:keys [record report]} (carry o n)] [record (mapv #(assoc % :record (:id n)) report)])
                    [n []]))
        absent  (for [o olds :when (not (new-ids (:id o)))
                      ab (distinct (map :about (:annotations o)))]
                  {:about ab :outcome :orphaned :reason :record-absent :record (:id o)})]
    {:records (mapv first rs) :report (into (vec (mapcat second rs)) absent)}))

(defn summary
  "The one-line count of a `carry-records` report."
  [report]
  (let [f      (frequencies (map :outcome report))
        absent (count (filter #(= :record-absent (:reason %)) report))]
    (str "decisions: " (get f :kept 0) " kept, " (get f :reanchored 0) " re-anchored, "
         (get f :orphaned 0) " not applied (no claim, or several, answers them"
         (when (pos? absent) (str "; " absent " in a record the re-import does not hold")) ")")))
