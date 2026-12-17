(ns palomar.eval.person-reconciliation-open-world
  "O5 in an open world (`docs/eval/person-reconciliation-open-world.md`),
   pre-registered in `protocol.edn`: O5's mentions and labels, O5's four
   frozen engines, and O5's pool enlarged by an authority extract read from
   a local index (`palomar.authority-index`), which nobody chose by looking
   at the corpus.

   Order of work, each step recorded: the protocol and this namespace are
   hashed (`freeze.edn`); the extract is fetched and indexed
   (`record-fetch!`, `fetch-log.edn`); the single run writes `run.edn`
   (`run-once!`), the links to extract entries it cannot settle listed
   (`to-adjudicate`); a hand settles them (`adjudication.edn`, hashed by
   `freeze-adjudication!`); the settled figures are computed from those
   files alone (`settled`). No test asserts a result."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.authority-index :as index]
            [palomar.eval.person-reconciliation :as pr]
            [palomar.eval.person-reconciliation-external :as ext]
            [palomar.eval.person-reconciliation-external-post :as post]
            [palomar.eval.person-reconciliation-hard :as hard]
            [palomar.eval.person-reconciliation-hard-n4 :as n4]
            [palomar.reconcile :as reconcile])
  (:import (java.time Instant)))

;; ---------------------------------------------------------------------------
;; Files
;; ---------------------------------------------------------------------------

(def fixture-dir "test/fixtures/er-gold/bnf-open-world/")

(def source-file "test/unit/palomar/eval/person_reconciliation_open_world.clj")

(def doc-file "docs/eval/person-reconciliation-open-world.md")

(def files
  "The files of a replay, by role, under `fixture-dir`."
  {:protocol             (str fixture-dir "protocol.edn")
   :freeze               (str fixture-dir "freeze.edn")
   :fetch-log            (str fixture-dir "fetch-log.edn")
   :run                  (str fixture-dir "run.edn")
   :adjudication         (str fixture-dir "adjudication.edn")
   :adjudication-freeze  (str fixture-dir "adjudication-freeze.edn")})

(defn protocol [] (hard/read-edn (:protocol files)))

(defn- now [] (str (Instant/now)))

(defn- file-sha
  "The SHA-256 of the bytes of the file at `path` (an index or a dump may be
   large: it is read as a stream)."
  [path]
  (let [md (java.security.MessageDigest/getInstance "SHA-256")
        buf (byte-array 65536)]
    (with-open [in (io/input-stream (io/file path))]
      (loop []
        (let [n (.read in buf)]
          (when (pos? n) (.update md buf 0 n) (recur)))))
    (apply str (map #(format "%02x" %) (.digest md)))))

(defn protocol-section
  "The text of the doc's \"Protocol\" section: from its heading to the next
   second-level heading."
  []
  (let [s (slurp doc-file)
        i (str/index-of s "\n## Protocol\n")
        j (when i (str/index-of s "\n## " (inc i)))]
    (when i (subs s (inc i) (or j (count s))))))

;; ---------------------------------------------------------------------------
;; The freeze, the fetch
;; ---------------------------------------------------------------------------

(defn freeze-state
  "What the freeze records: the SHA-256 of the protocol, of this namespace
   and of the doc's \"Protocol\" section."
  []
  {:protocol {:file (:protocol files) :sha256 (file-sha (:protocol files))}
   :code     {:file source-file :sha256 (file-sha source-file)}
   :doc      {:file doc-file :section "Protocol" :sha256 (hard/sha-256 (protocol-section))}})

(defn freeze!
  "Writes `freeze.edn`, once, before any extract is fetched."
  [note]
  (when (.exists (io/file (:freeze files)))
    (throw (ex-info "the open-world protocol is already frozen" {:file (:freeze files)})))
  (spit (:freeze files) (pr-str (assoc (freeze-state) :frozen-at (now) :note note))))

(defn- line-count [path]
  (with-open [r (io/reader (if (str/ends-with? (str path) ".gz")
                             (java.util.zip.GZIPInputStream. (io/input-stream (io/file path)))
                             (io/input-stream (io/file path))))]
    (count (line-seq r))))

(defn record-fetch!
  "Writes `fetch-log.edn` from the fetched dump at `dump` and its index at
   `idx`: the URL it was fetched from, which extract of the protocol
   (`:primary` or `:fallback`, with the reason), the dump's and the index's
   SHA-256, the dump's bytes and lines, the index header and the time.
   Refused once written."
  [{:keys [url extract reason dump idx]}]
  (when (.exists (io/file (:fetch-log files)))
    (throw (ex-info "the fetch is already recorded" {:file (:fetch-log files)})))
  (when-not (#{:primary :fallback} extract)
    (throw (ex-info "the extract is :primary or :fallback" {:extract extract})))
  (when (and (= :fallback extract) (str/blank? reason))
    (throw (ex-info "a fallback states why the primary extract was not used" {})))
  (spit (:fetch-log files)
        (pr-str (cond-> {:url url :extract extract :recorded-at (now)
                         :dump {:file (.getName (io/file dump)) :sha256 (file-sha dump)
                                :bytes (.length (io/file dump)) :lines (line-count dump)}
                         :index {:sha256 (file-sha idx) :header (index/read-header idx)}}
                  reason (assoc :reason reason)))))

;; ---------------------------------------------------------------------------
;; The open pool
;; ---------------------------------------------------------------------------

(defn bnf-numbers
  "The BnF record numbers (the eight digits after `ark:/12148/cb`) of the
   `same-as` IRIs."
  [same-as]
  (into (sorted-set) (keep #(second (re-find #"ark:/12148/cb(\d{8})" %))) same-as))

(defn open-pool
  "O5's pool `base` enlarged by the entries of index `idx`
   (`authority-index/read-index`) whose ids it lacks: `{:entries :block
   :base-ids :same-as :by-bnf}`. `:entries` is the pool every engine reads, O5's
   entries first in their order, then the extract's in index order;
   `:block` its blocking lookup (a name → the entries sharing one of its
   blocking keys, in pool order); `:same-as` each extract entry's BnF
   numbers, and `:by-bnf` the extract entries of each BnF number, for the
   adjudication."
  [base idx]
  (let [base-es  (pr/dated-entries base)
        base-ids (set (map :id base-es))
        extra    (remove #(base-ids (:id %)) (:entries idx))
        same-as  (into {} (for [e extra :let [ns (bnf-numbers (:same-as e))] :when (seq ns)] [(:id e) ns]))
        entries  (into base-es (map #(select-keys % [:id :label :variants :dates])) extra)
        postings (persistent!
                  (reduce-kv (fn [m i e] (reduce #(assoc! %1 %2 (conj (get %1 %2 []) i)) m (index/entry-keys e)))
                             (transient {}) entries))]
    {:entries  entries
     :block    (fn [name] (mapv entries (into (sorted-set) (mapcat #(get postings %) (index/blocking-keys [name])))))
     :base-ids base-ids
     :same-as  same-as
     :by-bnf   (reduce-kv (fn [m id ns] (reduce #(update %1 %2 (fnil conj (sorted-set)) id) m ns)) {} same-as)}))

;; ---------------------------------------------------------------------------
;; The engines on the open pool
;; ---------------------------------------------------------------------------

(defn jaccard-row
  "O5's Jaccard on mention `m`, against the open pool's entries sharing a
   blocking key with its transcribed name."
  [open m]
  (let [pool (pr/matcher-entries ((:block open) (:text m)))
        ps   (reconcile/propose-agent-links [(:text m)] pool)]
    {:mention      m
     :result       ((get hard/engines :jaccard) (:text m) pool)
     :cands        (mapv (fn [p] {:id (:authority-id p)}) ps)
     :review-cands []}))

(defn fs-row
  "O5's Fellegi-Sunter call (`ext/fs-row`) on mention `m`, against the open
   pool, through its blocking lookup and its statistics `prepared`."
  [model open prepared m]
  (let [r     (reconcile/agent-candidates [{:name (hard/inverted (:text m)) :dates nil}] (:entries open)
                                          {:model model :block (:block open) :prepared prepared})
        ps    (:proposals r)
        top   (first ps)
        tied? (boolean (and (second ps) (= (:match-weight top) (:match-weight (second ps)))))
        ids   (fn [cs] (mapv (fn [c] {:id (:authority-id c)}) cs))]
    {:mention      m
     :result       {:link    (when (and (not tied?) (= :propose (:decision top))) top)
                    :review? (and (not tied?) (= :review (:decision top)))
                    :tied?   tied?}
     :cands        (ids (concat ps (:abstained r)))
     :review-cands (ids ps)}))

(defn rows
  "Every engine's rows on the mentions `ms` against the open pool: `{id rows}`."
  [models ms open]
  (into (array-map :a-jaccard (mapv #(jaccard-row open %) ms))
        (for [[id {:keys [model]}] models
              :let [prepared (reconcile/prepare (:entries open) {:model model})]]
          [id (mapv #(fs-row model open prepared %) ms)])))

;; ---------------------------------------------------------------------------
;; The adjudication
;; ---------------------------------------------------------------------------

(defn adjudicate
  "What a link of mention `m` to entry `id` of the open pool is, by the
   protocol's automatic rule: `:pool` (an O5 entry, scored as O5 scored
   it), `:equivalent` (an extract entry whose BnF numbers hold the
   mention's truth), `:false-merge` (an extract entry whose BnF numbers
   name another person: one of them is not the truth, or, for a no-match
   mention, one is an O5 pool entry) or `:unsettled`."
  [open m id]
  (let [ns (get (:same-as open) id)]
    (cond
      ((:base-ids open) id)                                    :pool
      (and (:truth m) (contains? ns (:truth m)))               :equivalent
      (and (:truth m) (seq ns))                                :false-merge
      (and (not (:truth m)) (some (:base-ids open) ns))        :false-merge
      :else                                                    :unsettled)))

(defn row-record
  "What `run.edn` keeps of a row: the mention's id, the link and how it was
   adjudicated, whether it was a review or a tie, and the candidates' ids."
  [open {:keys [mention result cands review-cands]}]
  (let [link (get-in result [:link :authority-id])]
    (cond-> {:id (:id mention) :review? (boolean (:review? result)) :tied? (boolean (:tied? result))
             :cands (mapv :id cands) :review-cands (mapv :id review-cands)}
      link (assoc :link link :adjudication (adjudicate open mention link)))))

(defn to-adjudicate
  "The (mention id, entry id) pairs of the links in `run-rows` (`{engine
   [row-record]}`) the automatic rule leaves unsettled, sorted, with no
   engine named."
  [run-rows]
  (vec (sort-by pr-str (distinct (for [[_ rs] run-rows r rs :when (= :unsettled (:adjudication r))]
                                   [(:id r) (:link r)])))))

(defn accepted
  "`{mention-id #{accepted id}}` for the mentions `ms`: the truth, the
   extract entries the automatic rule makes equivalent, and those the hand
   settled `:same` (`answers`, `{[mention-id entry-id] :same|:different}`)."
  [open ms answers]
  (let [same (group-by first (keep (fn [[pair a]] (when (= :same a) pair)) answers))]
    (into {} (for [m ms]
               [(:id m) (into (if (:truth m) #{(:truth m)} #{})
                              (concat (when (:truth m) (get (:by-bnf open) (:truth m)))
                                      (map second (get same (:id m)))))]))))

(defn- canonical
  "Mention `m` as scored against its accepted ids `acc`: a no-match mention
   the hand settled is relabelled linked, its truth the first accepted id."
  [m acc]
  (if (and (not (:truth m)) (seq acc)) (assoc m :truth (first (sort acc)) :relabelled? true) m))

(defn scored-rows
  "The rows of one engine (`row-record`s) as `ext/figures` reads them, the
   mentions `by-id` relabelled and every accepted id standing for the
   truth. `reading` `:pessimistic` leaves an unsettled link as it is (a
   wrong or a false link); `:settled` needs every unsettled link answered
   in `answers`."
  [by-id acc answers reading rs]
  (vec (for [r rs
             :let [m0    (by-id (:id r))
                   a     (acc (:id r))
                   m     (canonical m0 a)
                   std   (fn [id] (if (and (:truth m) (contains? a id)) (:truth m) id))
                   link  (:link r)]]
         (do (when (and (= :settled reading) (= :unsettled (:adjudication r)) (not (contains? answers [(:id r) link])))
               (throw (ex-info "an unsettled link has no answer" {:pair [(:id r) link]})))
             {:mention      m
              :result       {:link    (when link {:authority-id (std link)})
                             :review? (:review? r)
                             :tied?   (:tied? r)}
              :cands        (mapv (fn [id] {:id (std id)}) (:cands r))
              :review-cands (mapv (fn [id] {:id (std id)}) (:review-cands r))}))))

(defn open-world-counts
  "Per engine, the outright links to extract entries by adjudication, and
   the hand's answers on the unsettled ones."
  [run-rows answers]
  (into (sorted-map)
        (for [[e rs] run-rows]
          [e (merge {:equivalent 0 :false-merge 0 :unsettled 0}
                    (frequencies (keep #(when (and (:link %) (not= :pool (:adjudication %))) (:adjudication %)) rs))
                    (when answers
                      {:answered (frequencies (keep #(when (= :unsettled (:adjudication %)) (get answers [(:id %) (:link %)])) rs))}))])))

;; ---------------------------------------------------------------------------
;; The figures and the rules
;; ---------------------------------------------------------------------------

(defn- cases
  "`post/bootstrap`'s cases from the scored rows `{engine rows}`."
  [srows]
  (let [es (keys srows)
        ms (map :mention (val (first srows)))]
    (vec (map-indexed
          (fn [i m]
            {:id      (:id m)
             :truth   (:truth m)
             :key     (hard/split-key m)
             :correct (into {} (for [e es :let [r ((srows e) i)]]
                                 [e (= :correct (hard/outcome (:mention r) (:result r) :abstain))]))
             :merge   (into {} (for [e es :let [r ((srows e) i)]]
                                 [e (contains? #{:wrong-link :false-link} (hard/outcome (:mention r) (:result r) :abstain))]))})
          ms))))

(defn promotion-safety
  "The protocol's rule `:n3-promotion-safety` on the overall figures `all`
   and the person-cluster intervals `boot`: `{:verdict :holds|:fails
   :failed [..]}`."
  [all boot]
  (let [failed (cond-> []
                 (> (get-in all [:c-n3 :false-merges]) (get-in all [:b-m2 :false-merges])) (conj :false-merges)
                 (not (>= (or (first (get-in boot [:precision :c-n3])) 0.0) 0.95)) (conj :precision-lower-bound)
                 (not (> (first (:c-minus-b boot)) 0.02)) (conj :recall-gain-lower-bound))]
    {:verdict (if (empty? failed) :holds :fails) :failed failed}))

(defn figures
  "Every figure of the run's rows `run-rows` (`{engine [row-record]}`) on
   benchmark `b` in `reading`: `{:results {engine by-stratum} :counts
   :bootstrap :decisions}`."
  [open b run-rows answers reading]
  (let [ms    (filterv :split (:mentions b))
        by-id (into {} (map (juxt :id identity)) ms)
        acc   (accepted open ms answers)
        srows (into (array-map) (for [[e rs] run-rows] [e (scored-rows by-id acc answers reading rs)]))
        res   (into (array-map) (for [[e r] srows] [e (ext/by-stratum r)]))
        all   (into {} (for [[e r] res] [e (:all r)]))
        boot  (post/bootstrap (cases srows))]
    {:results   res
     :counts    (open-world-counts run-rows answers)
     :bootstrap boot
     :decisions (assoc (ext/decisions all) :n3-promotion-safety (promotion-safety all boot))}))

;; ---------------------------------------------------------------------------
;; The single run
;; ---------------------------------------------------------------------------

(defn check-frozen!
  "Refuses unless the protocol, this namespace and the doc's protocol are
   the frozen ones, O5's labels and benchmark are those O5 froze, and the
   index at `idx` is the one `fetch-log.edn` recorded."
  [idx]
  (let [f   (hard/read-edn (:freeze files))
        log (when (.exists (io/file (:fetch-log files))) (hard/read-edn (:fetch-log files)))
        st  (freeze-state)]
    (doseq [k [:protocol :code :doc]]
      (when-not (= (get-in f [k :sha256]) (get-in st [k :sha256]))
        (throw (ex-info (str "the frozen " (name k) " has changed") {:part k}))))
    (ext/check-frozen!)
    (when-not (and log (= (get-in log [:index :sha256]) (file-sha idx)))
      (throw (ex-info "the index is not the one fetch-log.edn recorded" {:index (str idx)})))
    log))

(defn run
  "Scores benchmark `b`'s mentions against the open pool of index `idx`,
   once, with the protocol's engines: `{:index :rows :pessimistic
   :to-adjudicate}`. Each model is refused on what it was fitted on."
  [p b idx]
  (let [models (ext/engine-models p)
        _      (ext/check-versions! p models)
        ms     (filterv :split (:mentions b))
        _      (doseq [[_ {:keys [model]}] models] (n4/refuse-in-sample! model (pr/dated-entries (:pool b)) ms))
        open   (open-pool (:pool b) (index/read-index idx))
        rs     (rows models ms open)
        rrows  (into (array-map) (for [[e r] rs] [e (mapv #(row-record open %) r)]))]
    {:index         {:sha256 (file-sha idx) :entries (count (:entries open))
                     :candidates-per-mention (into (sorted-map) (for [[e r] rs] [e (/ (double (reduce + (map (comp count :cands) r))) (max 1 (count r)))]))}
     :rows          rrows
     :pessimistic   (dissoc (figures open b rrows nil :pessimistic) :bootstrap)
     :to-adjudicate (to-adjudicate rrows)}))

(defn run-once!
  "The single run: refused when `run.edn` exists; else checks the freeze
   and the index, scores once and writes `run.edn`."
  [idx]
  (when (.exists (io/file (:run files)))
    (throw (ex-info "the open-world replay was run once: it is spent" {:file (:run files)})))
  (check-frozen! idx)
  (let [started (now)
        out     (run (protocol) (ext/load-benchmark) idx)]
    (spit (:run files) (pr-str (assoc out :started-at started :finished-at (now))))
    out))

(defn freeze-adjudication!
  "Writes `adjudication-freeze.edn`: the SHA-256 of `adjudication.edn` and
   the time. Refused unless every pair the run left unsettled is answered
   `:same` or `:different`, and refused once written."
  []
  (when (.exists (io/file (:adjudication-freeze files)))
    (throw (ex-info "the adjudication is already frozen" {})))
  (let [run     (hard/read-edn (:run files))
        answers (:answers (hard/read-edn (:adjudication files)))
        missing (remove #(#{:same :different} (get answers %)) (:to-adjudicate run))]
    (when (seq missing)
      (throw (ex-info "pairs are not answered" {:missing (vec missing)})))
    (spit (:adjudication-freeze files) (pr-str {:sha256 (file-sha (:adjudication files)) :frozen-at (now)}))))

(defn settled
  "The settled figures, from `run.edn`, `adjudication.edn` and the index
   at `idx` (for the extract entries' BnF numbers) alone: nothing is scored
   again."
  [idx]
  (let [run (hard/read-edn (:run files))
        fz  (hard/read-edn (:adjudication-freeze files))]
    (when-not (= (:sha256 fz) (file-sha (:adjudication files)))
      (throw (ex-info "adjudication.edn is not the frozen one" {})))
    (when-not (= (get-in run [:index :sha256]) (file-sha idx))
      (throw (ex-info "the index is not the run's" {})))
    (let [b (ext/load-benchmark)]
      (figures (open-pool (:pool b) (index/read-index idx)) b (:rows run)
               (:answers (hard/read-edn (:adjudication files))) :settled))))
