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
   (`curate/decision-predicate`, its `:to`). A supersession is done again:
   the claim is superseded and its replacement, which no source states, is
   taken from the curated record (ADR 0204). Kept and re-anchored say that
   the decision holds on the re-import; where it does not, its outcome is
   `:not-applied`: the re-import states as a fact what was rejected
   (`:stated-as-fact`), holds the claim under another decision
   (`:not-pending`), or has no node for the replacement
   (`:no-replacement`). Like an orphan, it gets a warning on the record."
  (:require [clojure.string :as str]
            [palomar.curate :as curate]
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

(defn applied?
  "Whether `entry` of a report (`carry`) says its decision holds on the
   re-import."
  [entry]
  (contains? #{:kept :reanchored} (:outcome entry)))

(defn- decide
  "The status the decision `d` (`{:to :verdict}`) gives the claim `a` of the
   re-import, nil when it leaves the claim as it is, `::not-applied` when the
   re-import contradicts it: a claim it states as a fact is not one a
   curator's earlier rejection decides (ADR 0067), only what follows from a
   supersession (`:withhold`) is."
  [{:keys [to verdict]} a]
  (let [pending (model/pending? a)]
    (cond
      (= to (:status a))                       nil
      (and (= :accepted to) (model/in-force? a)) nil
      (and (= :proposed to) pending)           nil
      (and pending (#{:accepted :rejected :needs-review} to)) to
      (and (= :withhold verdict) (model/in-force? a)) to
      :else                                    ::not-applied)))

(defn- replacement
  "The claim of `old` that the supersession `d` of claim `was` put in its
   place, for the re-import `record`, where that claim is `now`: on `now`'s
   nodes where it was on `was`'s, `now`'s status unless a curator stated it,
   and the entity it names with it. `{:claim :entity}`, or nil when `old`
   holds no such claim or `record` no node for it."
  [old record d was now]
  (when-let [r (some->> (:replaced-by d) (model/assertion-by-id old))]
    (let [tgt    #(get-in % [:value :value/target])
          node   (fn [id] (cond (= id (:subject was))            (:subject now)
                                (and (tgt was) (= id (tgt was))) (tgt now)
                                :else                            id))
          ref?   (model/reference-value? (:value r))
          claim  (cond-> (assoc r :subject (node (:subject r)) :status (if (:curated d) :accepted (or (:status now) :asserted)))
                   ref? (update-in [:value :value/target] node))
          known  (model/known-subjects record)
          entity (when (and ref? (not (known (tgt claim)))) (first (filter #(= (tgt claim) (:id %)) (:entities old))))]
      (when (and (known (:subject claim))
                 (or (not ref?) entity (known (tgt claim)) (not ((model/known-subjects old) (tgt r)))))
        {:claim claim :entity entity}))))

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
        last-of   (reduce (fn [m an] (if (= curate/decision-predicate (:predicate an))
                                       (assoc m (:about an) (get-in an [:value :value/fields]))
                                       m))
                          {} (:annotations old))
        ;; in the order the claims were first decided: a replacement is in
        ;; place before the decision about it
        step      (fn [{:keys [record moved] :as st} ab]
                    (let [{:keys [to] :as p} (if (moved ab)
                                               {:outcome (if (= ab (moved ab)) :kept :reanchored) :to (moved ab)}
                                               (place new-ids old-fps old-count new-by-fp ab))
                          d    (last-of ab)
                          now  (when to (model/assertion-by-id record to))
                          done (fn [record status] (-> st (assoc :record record) (assoc-in [:places ab] (cond-> p status (assoc :status status)))))
                          no   (fn [reason] (assoc-in st [:places ab] {:outcome :not-applied :to to :reason reason}))]
                      (cond
                        (or (nil? now) (nil? d)) (assoc-in st [:places ab] p)

                        (= :superseded (:to d))
                        (if-let [{:keys [claim entity]} (replacement old record d (model/assertion-by-id old ab) now)]
                          (-> (done (cond-> (curate/replace-claim record now claim) entity (update :entities (fnil conj []) entity)) :superseded)
                              (assoc-in [:moved (:replaced-by d)] (model/assertion-id claim)))
                          (no :no-replacement))

                        :else
                        (let [s (decide d now)]
                          (if (= ::not-applied s)
                            (no (if (model/in-force? now) :stated-as-fact :not-pending))
                            (done (if s (update record :assertions (partial mapv #(if (= to (model/assertion-id %)) (assoc % :status s) %))) record)
                                  (:to d)))))))
        {:keys [record places moved]} (reduce step {:record new :places {} :moved {}} abouts)
        carried   (mapv (fn [an] (let [{:keys [to]} (places (:about an))]
                                   (cond-> an
                                     to (assoc :about to)
                                     (moved (get-in an [:value :value/fields :replaced-by]))
                                     (update-in [:value :value/fields :replaced-by] moved))))
                        (:annotations old))
        notes     (for [ab abouts :let [{:keys [to]} (places ab)] :when (and to (not= to ab))]
                    (model/annotation {:about to :predicate reanchor-predicate
                                       :value (model/structured {:from ab})
                                       :provenance (model/provenance {:rule :reimport/reanchor})}))
        unapplied (for [ab abouts :let [p (places ab)] :when (not (applied? p))]
                    (model/diagnostic
                     {:severity :warning :code orphan-code :subject (:id new)
                      :message  (str "a curation decision about a claim of the curated record is not applied: "
                                     (name (:reason p)))
                      :detail   (cond-> {:about ab :reason (:reason p)} (seq (:candidates p)) (assoc :candidates (:candidates p)))}))]
    {:record (cond-> (assoc record :annotations (into (vec (:annotations new)) (concat carried notes)))
               (seq unapplied) (update :diagnostics (fnil into []) unapplied))
     :report (mapv #(assoc (places %) :about %) abouts)}))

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
        absent (count (filter #(= :record-absent (:reason %)) report))
        why    (frequencies (map :reason (filter #(= :not-applied (:outcome %)) report)))]
    (str "decisions: " (get f :kept 0) " kept, " (get f :reanchored 0) " re-anchored, "
         (+ (get f :orphaned 0) (get f :not-applied 0)) " not applied (" (get f :orphaned 0) " no claim, or several, answers"
         (apply str (for [[r n] (sort why)] (str "; " n " " (str/replace (name r) "-" " "))))
         (when (pos? absent) (str "; " absent " in a record the re-import does not hold")) ")")))
