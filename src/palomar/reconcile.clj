(ns palomar.reconcile
  "Cross-record agent reconciliation (ADR 0018, a first brick): given a batch of
   records, collapse the per-record identified-agent entities (`:crm/E21_Person`
   with an `:iri`) that share an authority identifier into one reconciled agent.

   This is reconcile-to-authority done *certified*: the blocking key is the
   authority id (an ISNI), so the dedup is exact and D7-`:asserted` — no string
   matching, no recall ceiling (contrast `docs/eval/entity-resolution.md`, where
   string keys under-merge). It is deliberately the *measured-true* path: where
   two records carry the same ISNI they are the same person, full stop; where they
   carry only a name string they are left unmerged (that is the ADR 0018 fuzzy
   tier, not done here).

   The output is the agent *store* — distinct agents, each with the records that
   mention it. Nothing here writes into a record: a proposal is reported, and
   no command turns it into a claim of the IR (ADR 0209).

   The fuzzy tier (ADR 0018 decisions 3/4) is `propose-agent-links`: for agents
   that have only a *name* (no authority id), it proposes equivalences to an
   authority pool by name similarity, or by a Fellegi-Sunter score given a
   model (`palomar.agent-match`) — always `:proposed` (never
   `:asserted`, D7), scored and revisable. A match is `:certifiable?` only when the
   authority entry carries a determinate id; a perfect name match to an id-less
   entry (the Victor Hugo *metro station*) can never be promoted."
  (:require [clojure.string :as str]
            [palomar.agent-dates :as dates]
            [palomar.agent-events :as events]
            [palomar.agent-match :as fs]
            [palomar.plugins.agents :as agents]
            [palomar.text :as text]))

(defn- record-agents
  "`{:iri :id :label :record}` for each identified agent entity of `record`,
   labelled with the name it identifies (`agents/identified`): two identified
   creators of one record keep two names."
  [record]
  (for [{:keys [id iri name]} (agents/identified record)]
    {:iri iri :id id :label name :record (:id record)}))

(defn reconcile-agents
  "Reconcile identified agents across `records` by authority id (ISNI). Returns:

     {:agents   [{:iri :id :label :records [record-id…] :mentions N} …]  ; one per id
      :distinct D     ; distinct authority-identified agents
      :mentions M      ; total identified-agent mentions across the batch
      :records  R}     ; records carrying an identified agent

   Records with no identified agent (no `:crm/E21_Person` entity) contribute
   nothing — only the authority-certified agents are reconciled here."
  [records]
  (let [mentions (mapcat record-agents records)
        by-iri   (group-by :iri mentions)]
    {:agents   (vec (for [[iri ms] (sort-by key by-iri)]
                      {:iri      iri
                       :id       (:id (first ms))
                       :label    (some :label ms)
                       :records  (mapv :record ms)
                       :mentions (count ms)}))
     :distinct (count by-iri)
     :mentions (count mentions)
     :records  (count (distinct (map :record mentions)))}))

(defn format-agent-reconciliation
  "Human-readable rendering of `reconcile-agents` output, for CLI / audit."
  [{:keys [agents distinct mentions records]}]
  (if (zero? mentions)
    "Agent reconciliation: no authority-identified agents."
    (str/join
     "\n"
     (cons (str "Agent reconciliation — " mentions " mention" (when (not= 1 mentions) "s")
                " across " records " record" (when (not= 1 records) "s")
                " reconciled to " distinct " distinct agent" (when (not= 1 distinct) "s")
                " (by authority id):")
           (for [{:keys [label iri mentions]} agents]
             (str "  " (or label "?") "  <" iri ">  ×" mentions))))))

;; ---------------------------------------------------------------------------
;; Fuzzy tier (ADR 0018 decisions 3/4) — name → authority *proposals*
;; ---------------------------------------------------------------------------

(def ^:private tokens fs/tokens)

(def ^:private jaccard fs/jaccard)

(defn- name-score
  "Best token-set similarity of a mention's `:name`, or of its `:core`, the name
   without the titles its heading adds, against a candidate's preferred label and
   its variants — order- and partial-tolerant (\"Gustave Flaubert\" ~ \"Flaubert,
   Gustave\"; \"Balzac\" ~ a \"Balzac\" variant)."
  [{:keys [name core]} candidate]
  (let [nts (map tokens (distinct (remove nil? [name core])))]
    (apply max 0.0 (for [f  (remove str/blank? (concat [(:label candidate)] (:variants candidate)
                                                   ;; the headings whole, when the label leaves some of it out
                                                       (:headings candidate)))
                         :let [ft (tokens f)]
                         nt nts]
                     (jaccard nt ft)))))

(defn- mention
  "A mention as the matcher reads it: `{:name :dates :record :events}`, from
   a plain name or a map whose `:dates` is a life-dates string (parsed) or a
   parsed profile, whose `:record` (optional) is the record it was read in,
   whose `:events` (optional) are the typed events the record
   says it took part in (`palomar.agent-events`), and whose `:designation`
   (optional) is what its heading adds to its name; `:core` (optional) is the
   name without its titles, a name-only match's alternative."
  [m]
  (if (map? m)
    (let [ds (let [d (:dates m)] (if (string? d) (dates/parse-life-dates d) d))
          ;; an event that contradicts the mention's own life is no evidence
          es (events/consistent-events (:events m) ds)]
      (cond-> {:name (:name m) :dates ds}
        (:record m) (assoc :record (:record m))
        (seq es)    (assoc :events es)
        (:designation m) (assoc :designation (:designation m))
        (:core m)   (assoc :core (:core m))
        ;; the kind the source states: the local node's class
        (:kind m)   (assoc :kind (:kind m))))
    {:name m :dates nil}))

(defn- mention-key
  "What identifies a mention beyond its name — its dates, its record and its
   events — as a proposal carries it under `:mention`; nil for a bare name."
  [m]
  (let [k (cond-> {:name (:name m)}
            (:dates m)  (assoc :dates (:dates m))
            (:record m) (assoc :record (:record m))
            (:events m) (assoc :events (:events m))
            (:kind m)   (assoc :kind (:kind m)))]
    (when (< 1 (count k)) k)))

(defn- dates-evidence
  "The dates verdict of a mention against a candidate, with the values compared."
  [mention-dates candidate-dates]
  (cond-> (dates/compatibility mention-dates candidate-dates)
    mention-dates   (assoc :mention mention-dates)
    candidate-dates (assoc :candidate candidate-dates)))

(defn- events-evidence
  "The events verdict of a mention's typed events against a candidate's life
   dates, nil when the mention carries no events. A group candidate
   (a corporate body or a family by its `:entity-type`) has no life: no
   check. A candidate typed a person is checked (any
   `:entity-type` used to skip the check, so no authority file's person was
   ever constrained by events)."
  [mention-events candidate]
  (when (seq mention-events)
    (events/compatibility mention-events (when-not (#{"corporateBody" "family"} (:entity-type candidate)) (:dates candidate)))))

(def ^:private entity-kinds
  "The kind an authority's `entity-type` states, as a mention states it."
  {"person" :person "corporateBody" :group "family" :family})

(defn- kind-evidence
  "The kinds of a mention and a candidate when both state one and they
   differ: a person is not a corporate body nor a family. Nil
   otherwise."
  [mention-kind candidate]
  (let [ck (entity-kinds (:entity-type candidate))]
    (when (and mention-kind ck (not= mention-kind ck))
      {:verdict :incompatible :mention mention-kind :candidate (:entity-type candidate)})))

(defn- rejection
  "Why a candidate of evidence `ev` is rejected, or nil: its kind first (a
   scored path only), its designation (`agent-match/designation-verdict`), its
   dates, then the mention's events."
  [ev]
  (cond (= :incompatible (get-in ev [:kind :verdict]))   :kind-mismatch
        (= :different (:designation ev))                 :another-designation
        (= :incompatible (get-in ev [:dates :verdict]))  :incompatible-dates
        (= :incompatible (get-in ev [:events :verdict])) :incompatible-events))

(def ^:private sealed-keys
  "What a prepared map states and seals (`prepare`)."
  [:surname-counts :tf-mean ::fs/tf-mean :pool-size :pool-fingerprint])

(defn prepare
  "What the matcher reads of the whole pool `authority`, computed once per
   run (ADR 0060 amendment) instead of once per call of
   `agent-candidates`: `{:surname-counts :tf-mean :pool-size
   :pool-fingerprint}` (`agent-match/surname-counts`, `tf-mean`, the count,
   `pool-fingerprint`). Pass it as `agent-candidates`' `:prepared`: the
   result is the one computed without it.

   The map is opaque. The matcher reads the mean from a namespaced key
   only `prepare` sets (`agent-match/compare-pair`), and the map seals
   what it states: a map whose public statistics were changed since is
   refused. It is checked against the pool of the run that uses it **by
   identity** (the same object; comparing a pool by value would cost what
   preparing it saves): another pool is refused.

   A second argument is read by nothing: the frozen open-world protocol
   (`bnf-open-world/freeze.edn`) was written when `prepare` took options."
  ([authority _] (prepare authority))
  ([authority]
   (let [counts (fs/surname-counts authority)
         size   (count authority)
         mean   (when (pos? size) (fs/tf-mean counts size))
         p      {::pool            authority
                 :surname-counts   counts
                 :tf-mean          mean
                 ::fs/tf-mean      mean
                 :pool-size        size
                 :pool-fingerprint (fs/pool-fingerprint authority)}]
     (assoc p ::sealed (select-keys p sealed-keys)))))

(defn- prepared-for!
  "`prepared`, refused unless `prepare` made it, nothing changed since
   (its sealed statistics), and it was prepared for this pool (the same
   object)."
  [prepared authority]
  (when-not (and (map? prepared) (contains? prepared ::pool) (contains? prepared ::sealed))
    (throw (ex-info "agent-candidates: :prepared is not prepared statistics (reconcile/prepare)"
                    {:keys (when (map? prepared) (keys prepared))})))
  (when-not (identical? (::pool prepared) authority)
    (throw (ex-info "agent-candidates: these statistics were prepared for another pool" {:pool-size (:pool-size prepared)})))
  (when-not (= (::sealed prepared) (select-keys prepared sealed-keys))
    (throw (ex-info "agent-candidates: these prepared statistics were tampered with: they are not what reconcile/prepare stated"
                    {:pool-size (:pool-size prepared)})))
  prepared)

(defn- scored-candidates
  "The Fellegi-Sunter path of `agent-candidates`: every entry whose
   name level is above `:none` is compared (`fs/compare-pair`, the surname
   frequencies and their mean read from `authority`, the pool matched
   against), rejected when its dates are incompatible, else weighed under
   `model`: abstained below the review threshold, for review between the
   thresholds, proposed outright above — but only when it is the mention's
   one candidate at or above the review threshold; with several, all of them
   go to review (`:review-reason :competing`). With a gap G in the model's
   thresholds (`fs/competing-gap`), only the candidates less than G
   bits below the top one compete; with none, the top one is decided on its
   own thresholds, and any other candidate above propose is for review
   (`:review-reason :outranked`). A proposal carries
   `:confidence` and its `:calibration-proof` only when the model is
   calibrated on this pool for its decision (`fs/confidence`). With `block`,
   a mention is compared with the entries `(block name)` returns
   instead of every entry; the surname frequencies, the pool size and the
   pool's fingerprint are still the whole pool's. An entry whose id is in
   `unnamed` (a candidate another lane than the name brought) is
   compared and weighed even when no name level agrees."
  [mentions authority model block unnamed prepared]
  (let [pp     (if prepared (prepared-for! prepared authority) (prepare authority))
        fp     (:pool-fingerprint pp)
        pool   (select-keys pp [:surname-counts :pool-size ::fs/tf-mean])
        per-m  (for [m (distinct (map mention mentions))]
                 (for [cand (if block (block (:name m)) authority)
                       :let [c (fs/compare-pair m cand pool)
                             lv (:levels c)]
                       :when (or (not= :none (:name lv)) (contains? unnamed (:id cand)))
                       :let [evs (events-evidence (:events m) cand)
                             kx  (kind-evidence (:kind m) cand)
                             dv  (fs/designation-verdict (:designation m) cand)
                             blocked? (or kx (= :different dv) (= :incompatible (:dates lv)) (= :incompatible (:verdict evs)))
                             {:keys [weights match-weight]} (when-not blocked? (fs/score model c))
                             p  (when match-weight (fs/posterior match-weight (:prior model)))
                             ev (cond-> {:name-score (:name-score c) :dates (dates-evidence (:dates m) (:dates cand))
                                         :comparison lv}
                                  evs          (assoc :events evs)
                                  kx           (assoc :kind kx)
                                  dv           (assoc :designation dv)
                                  weights      (assoc :weights weights)
                                  (:surname c) (assoc :surname (:surname c)))]]
                   (cond-> {:name            (:name m)
                            :authority-id    (:id cand)
                            :authority-label (:label cand)
                            :evidence        ev}
                     p                   (assoc :score p :match-weight match-weight :decision (fs/decide model p))
                     (nil? p)            (assoc :reason (or (rejection ev) :incompatible-dates))
                     (mention-key m)     (assoc :mention (mention-key m))
                     (:entity-type cand) (assoc :entity-type (:entity-type cand)))))
        ;; a candidate no name agrees with (only `unnamed` admits
        ;; one) is for review at most, and never competes with one a name
        ;; agrees with; without `unnamed` every candidate is named
        named? #(not= :none (get-in % [:evidence :comparison :name]))
        cap    #(cond (not= :propose (:decision %)) %
                      (not (named? %)) (assoc % :decision :review :review-reason :no-name-agreement)
                      ;; two namesakes with other titles, unless their dates agree
                      (and (= :other-titles (get-in % [:evidence :designation]))
                           (not= :agree (get-in % [:evidence :comparison :dates])))
                      (assoc % :decision :review :review-reason :other-titles)
                      :else %)
        ;; with a gap G (`fs/competing-gap`), only a candidate
        ;; less than G bits below the top competes; the top, with no close
        ;; competitor, is decided on its own thresholds, and any other
        ;; candidate is for review at most (`:outranked`)
        gap    (fs/competing-gap model)
        one    (fn [cs]
                 (let [cs    (map cap cs)
                       live? #(and (named? %) (#{:propose :review} (:decision %)))
                       live  (filter live? cs)
                       top-w (when (seq live) (apply max (map :match-weight live)))
                       close #(fs/competes? gap top-w (:match-weight %))
                       n     (count (filter close live))]
                   (for [c cs]
                     (cond (not (live? c))                    c
                           (and (< 1 n) (close c))            (assoc c :decision :review :review-reason :competing)
                           (and (= :propose (:decision c))
                                (< (:match-weight c) top-w))  (assoc c :decision :review :review-reason :outranked)
                           :else                              c))))
        all    (mapcat one per-m)
        by-w   #(vec (sort-by (comp - :match-weight) %))
        conf   (fn [c] (if-some [x (fs/confidence model fp (:score c) (:decision c))]
                         (assoc c :confidence x :calibration-proof (fs/confidence-proof model fp))
                         c))]
    {:proposals (by-w (for [c all :when (#{:propose :review} (:decision c))]
                        (conf (assoc c :certifiable? (boolean (:authority-id c)) :status :proposed))))
     :rejected  (vec (filter :reason all))
     :abstained (by-w (filter #(= :abstain (:decision %)) all))}))

(defn agent-candidates
  "Fuzzy tier (ADR 0018 d.3/4): for each free agent
   mention — a name, or `{:name :dates :record}` whose dates are a life-dates
   string or a profile (`palomar.agent-dates`) and whose optional `:record` is
   the record it was read in — the entries of the `authority` pool —
   `[{:id :label :variants [..] :dates}]` — that may be its person.

   **Name-only (M2/M3)**, with a numeric `threshold` (default 0.5) or no
   option: the entries whose label or variants match by token-set similarity
   >= `threshold` and whose dates are not incompatible with the mention's.
   Returns `{:proposals [..] :rejected [..]}`. A proposal, best name score
   first:

     {:name :authority-id :authority-label :score :certifiable? :status :proposed
      :evidence {:name-score s :dates {:verdict :compatible|:unknown :checks [..] :mention :candidate}}}

   **Fellegi-Sunter (M4)**, with `{:model m}` (`palomar.agent-match`): every
   entry whose name level is above `:none` is compared and weighed; the
   proposal's `:score` is the posterior, `:match-weight` the total weight,
   `:decision` `:propose` (at or above the model's `:propose` threshold, and
   the mention's only candidate at or above `:review`) or `:review` (between
   the thresholds, or one of several candidates above `:review`:
   `:review-reason :competing`; with a gap G in the model's thresholds,
   only those less than G bits below the top one compete, and another
   candidate above propose is `:review-reason :outranked`), and its
   `:evidence` adds the `:comparison` levels and the `:weights`. A candidate below the `:review` threshold is not
   proposed: it is listed under `:abstained`, with its evidence. The proposal
   carries `:confidence` (and its `:calibration-proof`) only when the model's
   calibration was measured on this pool and meets its bar for that decision
   (`fs/confidence`): any other posterior is a score, never a confidence (ADR
   0005 L2).
   Returns `{:proposals :rejected :abstained}`, best weight first.

   **Blocking (M6)**: with `{:block f}`, `f` a function of a mention's name
   returning the entries of `authority` to compare it with, in `authority`'s
   order — an authority index's lookup (`palomar.authority-index/block`),
   which returns every entry the matcher could score — a mention is compared
   with those alone; the proposals are those of the full scan. A name-only
   threshold of 0 or less admits every entry, which no lookup can block: the
   whole pool is then scanned.

   **Lanes (N5)**: `palomar.candidates/rank-each` generates a mention's
   candidates by lanes and passes them as `:block`. With a model,
   `{:score-unnamed ids}` makes the entries of those ids compared and
   weighed even at name level `:none` (a candidate an identifier found, its
   name in another script), on its names and dates as any candidate: the
   id itself weighs nothing. Such a candidate is for review at most
   (`:review-reason :no-name-agreement`), never proposed outright, and it
   never makes a candidate a name agrees with `:competing`.

   **Prepared statistics (O6)**: with `{:prepared p}`, `p` the pool's
   statistics computed once per run (`prepare`), nothing pool-wide is
   recomputed: the surname frequencies and their mean, the pool size, its
   fingerprint. The result is the one without it. Statistics prepared for
   another pool (another object) are refused. The name-only path reads none.

   **Kinds**, on the Fellegi-Sunter path: when the mention
   states its kind (`:person`, `:group`, `:family`) and the candidate its
   `:entity-type` (\"person\", \"corporateBody\", \"family\") and they
   differ, the candidate is rejected before it is weighed, `:reason
   :kind-mismatch`, the kinds under `:evidence :kind`. The name-only path
   reads no kind.

   Either way, a candidate whose dates cannot be the mention's
   (`dates/compatibility` is `:incompatible`) is never proposed nor weighed:
   it is listed under `:rejected`, with `:reason :incompatible-dates` and its
   evidence. Missing dates on either side are no evidence (`:unknown`).

   **Events (M7)**: a mention may carry `:events`, the typed events its
   record says it took part in (`palomar.agent-events`). A candidate whose
   life cannot hold them — a creation the mention carried out ending more
   than 10 years before the candidate's birth (never one after death: a
   posthumous cast, impression or copy names its artist) — is rejected the
   same way, `:reason :incompatible-events` (dates first, when
   both are), never weighed; the evidence holds `:events {:verdict :checks}`.
   A publication, an exhibition, an acquisition, an influence, an untyped or
   undated event, a group's event or one against a group candidate, and an
   event that contradicts the mention's own `:dates` (dropped) are no
   evidence.

   **Designations (ADR 0211)**: a mention may carry `:designation`, what its
   heading adds to its name (`agent-match/designation`). A candidate of another
   numeration or generation, or the body of which the mention's is a unit, is
   rejected, `:reason :another-designation`; with a model, one of other titles
   whose dates do not agree is for review at most (`:other-titles`).

   A proposal or rejection of a mention given as a map with dates, a record
   or events carries it under `:mention` (`{:name :dates :record :events}`).

   Every proposal is `:proposed` — never `:asserted`. `:certifiable?` is
   true only when the matched entry has a determinate `:id`; a high-scoring
   match to an id-less entry can never be promoted (the metro-station guard)."
  ([mentions authority] (agent-candidates mentions authority 0.5))
  ([mentions authority opts]
   (if (and (map? opts) (:model opts))
     (scored-candidates mentions authority (:model opts) (:block opts) (set (:score-unnamed opts))
                        (:prepared opts))
     (let [threshold (if (map? opts) (:threshold opts 0.5) opts)
           block     (when (and (map? opts) (pos? threshold)) (:block opts))
           scored (for [m    (map mention mentions)
                        cand (if block (block (:name m)) authority)
                        :let [score (name-score m cand)]
                        :when (>= score threshold)
                        :let [evs (events-evidence (:events m) cand)
                              dv  (fs/designation-verdict (:designation m) cand)
                              ev  (cond-> {:name-score score :dates (dates-evidence (:dates m) (:dates cand))}
                                    dv  (assoc :designation dv)
                                    evs (assoc :events evs))]]
                    (cond-> {:name            (:name m)
                             :authority-id    (:id cand)
                             :authority-label (:label cand)
                             :score           score}
                      true                (assoc ::ev ev)
                      (mention-key m)     (assoc :mention (mention-key m))
                      (:entity-type cand) (assoc :entity-type (:entity-type cand))))
           incompatible? #(some? (rejection (::ev %)))
           by-score #(vec (sort-by (comp - :score) %))]
       {:proposals (by-score (for [c (remove incompatible? scored)]
                               (-> c
                                   (assoc :certifiable? (boolean (:authority-id c)) :status :proposed :evidence (::ev c))
                                   (dissoc ::ev))))
        :rejected  (by-score (for [c (filter incompatible? scored)]
                               (-> c (assoc :reason (rejection (::ev c)) :evidence (::ev c)) (dissoc ::ev))))}))))

(defn propose-agent-links
  "The proposals of `agent-candidates` (which see): `[{:name :authority-id
   :authority-label :score :certifiable? :status :proposed :evidence} ..]`,
   best first. A mention is a name or `{:name :dates}`; a candidate whose dates
   are incompatible with the mention's is not among them — `agent-candidates`
   reports it under `:rejected`, with the reason. With plain names, or
   undated entries, nothing is rejected and the proposals are those of the
   name match alone. With `{:model m}`, the proposals are the Fellegi-Sunter
   ones: a candidate the model abstains on is not among them."
  ([names authority] (propose-agent-links names authority 0.5))
  ([names authority opts]
   (:proposals (agent-candidates names authority opts))))

(declare exact?)

(defn format-proposals
  "Human-readable rendering of `propose-agent-links` proposals, for the CLI:
   one line per proposal, the strongest first, saying which
   the matcher decided outright (`exact`, ADR 0032)."
  [proposals]
  (if (empty? proposals)
    "Authority proposals: none above the threshold."
    (str/join "\n"
              (cons (str "Authority proposals: " (count proposals))
                    (for [{:keys [name authority-id authority-label score] :as p} proposals]
                      (str "  " (pr-str name) " → " (pr-str authority-label) " <" authority-id ">"
                           (text/fmt "  %.2f" (double score))
                           (if (exact? p) "  exact" "  close")))))))

(defn- exact?
  "Whether a proposal is put forward as an identity claim
   (`palomar:matchesAuthority`, ADR 0061): certifiable and
   proposed outright (`:decision :propose`). Anything else — a
   proposal for review, a name-only proposal (which no model decided,
   whatever its score) — is a close match (ADR 0057)."
  [{:keys [certifiable? decision]}]
  (boolean (and certifiable? (= :propose decision))))
