(ns palomar.reconcile-test
  "Unit tests for cross-record agent reconciliation (ADR 0018): grouping the
   identified-agent entities by authority id, on hand-built records."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.agent-dates :as dates]
            [palomar.agent-match :as fs]
            [palomar.model :as model]
            [palomar.identity-claims :as idc]
            [palomar.reconcile :as rec]))

(defn- record-with-agent [rid label iri]
  (model/record
   {:id rid :kind :book
    :entities (cond-> []
                iri (conj (model/entity {:id (model/mint-entity-id :crm/E21_Person iri)
                                         :kind :crm/E21_Person :iri iri})))
    :assertions (cond-> []
                  ;; the creator, as an INTERMARC main entry states it (ADR 0130)
                  label (into [(model/assertion {:subject rid :predicate :canon/agent :value label})
                               (model/assertion {:subject rid :predicate :canon/role :value :creator})]))}))

(def ^:private hugo  "https://isni.org/isni/0000000121200174")
(def ^:private flau  "https://isni.org/isni/0000000122762442")

(deftest reconciles-shared-authority-ids-across-records
  (testing "two records with the same ISNI reconcile to one agent; a different ISNI is a second"
    (let [records [(record-with-agent :rec/a "Hugo, Victor" hugo)
                   (record-with-agent :rec/b "Hugo, Victor" hugo)        ; same person, second record
                   (record-with-agent :rec/c "Flaubert, Gustave" flau)
                   (record-with-agent :rec/d "Anon" nil)]                ; no identified agent
          {:keys [agents distinct mentions records] :as r} (rec/reconcile-agents records)]
      (is (= 2 distinct))
      (is (= 3 mentions))                                  ; d contributes nothing
      (is (= 3 records))
      (testing "the Hugo agent gathers both records under one authority id"
        (let [hugo-agent (first (filter #(= hugo (:iri %)) agents))]
          (is (= 2 (:mentions hugo-agent)))
          (is (= #{:rec/a :rec/b} (set (:records hugo-agent))))
          (is (= "Hugo, Victor" (:label hugo-agent)))))
      (testing "same ISNI -> same content-addressed agent id (the dedup is exact)"
        (is (apply = (map :id (filter #(= hugo (:iri %)) agents))))   ; one entry, trivially
        (is (str/includes? (rec/format-agent-reconciliation r) "reconciled to 2 distinct agents"))))))

(deftest empty-and-agentless
  (testing "no records / no identified agents -> empty reconciliation"
    (is (= {:agents [] :distinct 0 :mentions 0 :records 0} (rec/reconcile-agents [])))
    (is (zero? (:distinct (rec/reconcile-agents [(record-with-agent :rec/x "Anon" nil)]))))
    (is (str/includes? (rec/format-agent-reconciliation (rec/reconcile-agents []))
                       "no authority-identified agents"))))

(def ^:private pool
  [{:id "isni:flaubert" :label "Gustave Flaubert" :variants ["Flaubert"]}
   {:id "isni:balzac"   :label "Honoré de Balzac" :variants ["Balzac" "Balzak"]}
   {:id nil             :label "Victor Hugo"      :variants []}])   ; a name with no id (the metro case)

(deftest fuzzy-tier-proposes-never-asserts
  (testing "order-insensitive token match: 'Gustave Flaubert' -> the Flaubert authority"
    (let [[p] (rec/propose-agent-links ["Gustave Flaubert"] pool)]
      (is (= "isni:flaubert" (:authority-id p)))
      (is (= 1.0 (:score p)))
      (is (= :proposed (:status p)))                 ; never :asserted (D7)
      (is (true? (:certifiable? p)))))
  (testing "partial match via a variant: 'Balzac' -> Honoré de Balzac"
    (let [[p] (rec/propose-agent-links ["Balzac"] pool)]
      (is (= "isni:balzac" (:authority-id p)))
      (is (true? (:certifiable? p)))))
  (testing "below threshold -> no proposal"
    (is (empty? (rec/propose-agent-links ["Marcel Proust"] pool 0.5))))
  (testing "everything emitted is :proposed, sorted by score"
    (is (every? #(= :proposed (:status %)) (rec/propose-agent-links ["Flaubert" "Balzac"] pool)))))

(deftest the-metro-station-guard
  (testing "a perfect name match to an id-less entry is :proposed but NOT certifiable"
    (let [[p] (rec/propose-agent-links ["Victor Hugo"] pool)]
      (is (= "Victor Hugo" (:authority-label p)))
      (is (= 1.0 (:score p)))                        ; perfect name match
      (is (= :proposed (:status p)))
      (is (false? (:certifiable? p))))))             ; no id -> can never be promoted to :asserted

;; --- dates as contrary evidence (lot M3) ------------------------------------

(def ^:private dumas
  "Dumas père and fils, both headed \"Dumas, Alexandre\" (BnF 11901063, 11901062)."
  [{:id "http://catalogue.bnf.fr/ark:/12148/cb11901062n" :label "Dumas, Alexandre" :variants ["Dumas fils, Alexandre"]
    :dates (dates/parse-life-dates "1824-1895")}
   {:id "http://catalogue.bnf.fr/ark:/12148/cb11901063z" :label "Dumas, Alexandre" :variants ["Dumas père, Alexandre"]
    :dates (dates/parse-life-dates "1802-1870")}])

(def ^:private fils "http://catalogue.bnf.fr/ark:/12148/cb11901062n")
(def ^:private pere "http://catalogue.bnf.fr/ark:/12148/cb11901063z")

(deftest a-candidate-whose-dates-are-incompatible-is-never-proposed
  (let [{:keys [proposals rejected]} (rec/agent-candidates [{:name "Dumas, Alexandre" :dates "1802-1870"}] dumas)]
    (testing "the father's dates block the son: one proposal, the father"
      (is (= [pere] (map :authority-id proposals)))
      (is (= {:name-score 1.0 :dates :compatible} (-> (first proposals) :evidence (update :dates :verdict))))
      (is (= :proposed (:status (first proposals))) "still only a proposal (D7)"))
    (testing "the son is not dropped silently: rejected, with the reason and the dates compared"
      (is (= [[fils :incompatible-dates]] (map (juxt :authority-id :reason) rejected)))
      (let [{:keys [name-score dates]} (:evidence (first rejected))]
        (is (= 1.0 name-score) "the name alone would have tied")
        (is (= :incompatible (:verdict dates)))
        (is (= "1802-1870" (:text (:mention dates))))
        (is (= "1824-1895" (:text (:candidate dates))))
        (is (= {:compared [:birth :birth] :a {:from 1802 :to 1802 :text "1802"} :b {:from 1824 :to 1824 :text "1824"} :ok? false}
               (first (:checks dates)))))))
  (testing "the son's mention gets the son"
    (is (= [fils] (map :authority-id (rec/propose-agent-links [{:name "Dumas, Alexandre" :dates "1824-1895"}] dumas)))))
  (testing "a mention dated 18.. is compatible with both: the tie stays, nothing is rejected"
    (let [{:keys [proposals rejected]} (rec/agent-candidates [{:name "Dumas, Alexandre" :dates "18..-18.."}] dumas)]
      (is (= #{fils pere} (set (map :authority-id proposals))))
      (is (every? #(= :compatible (get-in % [:evidence :dates :verdict])) proposals))
      (is (empty? rejected)))))

(deftest missing-dates-are-no-evidence
  (testing "an undated mention, or an undated candidate, is unknown, never incompatible"
    (let [{:keys [proposals rejected]} (rec/agent-candidates [{:name "Dumas, Alexandre"}] dumas)]
      (is (= 2 (count proposals)))
      (is (every? #(= :unknown (get-in % [:evidence :dates :verdict])) proposals))
      (is (empty? rejected)))
    (let [undated (mapv #(dissoc % :dates) dumas)]
      (is (= 2 (count (rec/propose-agent-links [{:name "Dumas, Alexandre" :dates "1802-1870"}] undated))))))
  (testing "an unreadable date is kept as text and blocks nothing"
    (let [[p] (rec/propose-agent-links [{:name "Dumas, Alexandre" :dates "XIXe siècle"}] (take 1 dumas))]
      (is (= :unknown (get-in p [:evidence :dates :verdict])))
      (is (= {:text "XIXe siècle"} (get-in p [:evidence :dates :mention]))))))

(deftest a-plain-name-is-still-a-mention
  (testing "a string mention is matched as before: same proposals, the evidence added"
    (let [[p & more] (rec/propose-agent-links ["Gustave Flaubert"] pool)]
      (is (empty? more))
      (is (= {:name "Gustave Flaubert" :authority-id "isni:flaubert" :authority-label "Gustave Flaubert" :score 1.0
              :certifiable? true :status :proposed
              :evidence {:name-score 1.0 :dates {:verdict :unknown :checks []}}}
             p))))
  (testing "a map mention reports its name as the proposal's :name, so alignments find it in the record"
    (is (= ["Gustave Flaubert"] (map :name (rec/propose-agent-links [{:name "Gustave Flaubert" :dates "1821-1880"}] pool)))))
  (testing "the same mentions, as strings or as undated maps, give the same proposals"
    (is (= (rec/propose-agent-links ["Dumas, Alexandre" "Balzac"] (concat dumas pool))
           (rec/propose-agent-links [{:name "Dumas, Alexandre"} {:name "Balzac"}] (concat dumas pool))))))

;; --- a Fellegi-Sunter score (lot M4) ------------------------------------------

(def ^:private fs-model
  "A hand-set model: an exact heading weighs log2 90, agreeing dates log2 16,
   unknown dates 0 (by rule), a different surname with a high Jaccard log2
   1/4; prior 0.05 (log2 1/19)."
  (fs/model {:m {:name  {:exact 0.9 :initials 0.03 :same-tokens 0.02 :surname-typo 0.01 :forename-overlap 0.01
                         :surname-only 0.01 :forenames-differ 0.005 :jaccard-high 0.005 :jaccard-low 0.005 :none 0.005}
                 :form  {:heading 0.95 :variant 0.05}
                 :dates {:agree 0.8 :compatible 0.1 :unknown 0.1}}
             :u {:name  {:exact 0.01 :initials 0.002 :same-tokens 0.002 :surname-typo 0.001 :forename-overlap 0.01
                         :surname-only 0.005 :forenames-differ 0.05 :jaccard-high 0.02 :jaccard-low 0.2 :none 0.7}
                 :form  {:heading 0.9 :variant 0.1}
                 :dates {:agree 0.05 :compatible 0.15 :unknown 0.8}}
             :prior 0.05}))

(defn- well-calibrated
  "A calibration report on `pool` that meets `fs/default-bar`, review band
   included, measured on `fs-model`."
  [pool]
  (fs/calibration (concat (for [i (range 100)] {:p 0.99 :y 1 :pair [:t i] :mention [:t i]})
                          (for [i (range 200)] {:p 0.01 :y 0 :pair [:f i] :mention [:f i]})
                          (for [i (range 40)] {:p 0.75 :y (if (< i 30) 1 0) :pair [:r i] :mention [:r i]}))
                  {:pool (fs/pool-fingerprint pool) :model (fs/model-fingerprint fs-model)}))

(deftest a-model-scores-each-candidate-and-explains-it
  (let [{:keys [proposals rejected]} (rec/agent-candidates [{:name "Dumas, Alexandre" :dates "1802-1870"}] dumas {:model fs-model})
        [p] proposals]
    (testing "the father, proposed outright; the son still rejected for his dates, never weighed"
      (is (= [pere] (map :authority-id proposals)))
      (is (= :propose (:decision p)))
      (is (= :proposed (:status p)) "still only a proposal (D7)")
      (is (= [[fils :incompatible-dates]] (map (juxt :authority-id :reason) rejected))))
    (testing "the score is the posterior; the evidence holds the comparison vector and each weight"
      (is (= {:name :exact :form :heading :dates :agree} (get-in p [:evidence :comparison])))
      (is (= (fs/posterior (:match-weight p) 0.05) (:score p)))
      (is (< 0.95 (:score p) 1.0))
      (is (= #{:name :form :dates :tf} (set (keys (get-in p [:evidence :weights])))))
      (is (= 1.0 (get-in p [:evidence :name-score])) "the Jaccard is kept, as evidence"))))

(deftest a-candidate-below-the-abstention-threshold-is-not-proposed
  (let [hugo [{:id "http://ex.org/hugo" :label "Hugo, Victor"}]
        {:keys [proposals abstained]} (rec/agent-candidates ["Paltsits, Victor Hugo"] hugo {:model fs-model})]
    (testing "the Jaccard (0.667) would propose Victor Hugo; the model abstains"
      (is (= ["http://ex.org/hugo"] (map :authority-id (rec/propose-agent-links ["Paltsits, Victor Hugo"] hugo))))
      (is (empty? proposals))
      (is (empty? (rec/propose-agent-links ["Paltsits, Victor Hugo"] hugo {:model fs-model}))))
    (testing "the abstention is listed, with its evidence"
      (is (= [["http://ex.org/hugo" :abstain :jaccard-high]]
             (map (juxt :authority-id :decision #(get-in % [:evidence :comparison :name])) abstained)))
      (is (< (:score (first abstained)) 0.5))))
  (testing "a name sharing nothing with an entry is no candidate at all"
    (is (= {:proposals [] :rejected [] :abstained []}
           (rec/agent-candidates ["Verne, Jules"] dumas {:model fs-model})))))

(deftest an-undated-exact-heading-is-not-abstained-for-being-undated
  (testing "missing dates weigh 0: the same heading, dated or not, is never abstained for its want of dates"
    (let [[p] (rec/propose-agent-links ["Gustave Flaubert"] pool {:model fs-model})]
      (is (= :unknown (get-in p [:evidence :comparison :dates])))
      (is (= 0.0 (get-in p [:evidence :weights :dates])))
      (is (not= :abstain (:decision p))))))

(deftest between-the-thresholds-a-proposal-is-flagged-for-review
  (let [[p] (rec/propose-agent-links ["Gustave Flaubert"] pool {:model fs-model})]
    (testing "an exact name and no dates: posterior 0.83, between 0.5 and 0.95"
      (is (= :review (:decision p)))
      (is (< 0.8 (:score p) 0.9)))))

(deftest at-most-one-outright-proposal-per-mention
  (let [d     dates/parse-life-dates
        pool2 [{:id "http://x/a" :label "Martin, Jean" :dates (d "1900-1980")}
               {:id "http://x/b" :label "Martin, Jean-Pierre" :variants ["Martin, Jean"] :dates (d "1901-1979")}
               {:id "http://x/c" :label "Durand, Paul"} {:id "http://x/d" :label "Bernard, Luc"}]
        props (rec/propose-agent-links [{:name "Martin, Jean" :dates "1900-1980" :record :doc/r}] pool2 {:model fs-model})]
    (testing "Jean and Jean-Pierre Martin (heading, variant) each above the propose threshold alone: both go to review"
      (is (= #{"http://x/a" "http://x/b"} (set (map :authority-id props))))
      (is (every? #(< 0.95 (:score %)) props))
      (is (= [[:review :competing] [:review :competing]] (map (juxt :decision :review-reason) props)))))
  (testing "undated père and fils weigh alike: neither is proposed outright"
    (let [ps (rec/propose-agent-links [{:name "Dumas, Alexandre"}] dumas {:model (assoc fs-model :thresholds {:propose 0.8 :review 0.5})})]
      (is (= #{pere fils} (set (map :authority-id ps))))
      (is (every? #(< 0.8 (:score %)) ps))
      (is (= [[:review :competing] [:review :competing]] (map (juxt :decision :review-reason) ps))))))

(deftest a-second-candidate-competes-only-when-its-weight-is-close-to-the-top
  (let [d     dates/parse-life-dates
        pool2 [{:id "http://x/a" :label "Martin, Jean" :dates (d "1900-1980")}
               {:id "http://x/b" :label "Martin, Jean-Pierre" :variants ["Martin, Jean"] :dates (d "1901-1979")}]
        m     [{:name "Martin, Jean" :dates "1900-1980" :record :doc/r}]
        dec   (fn [gap] (->> (rec/agent-candidates m pool2 {:model (cond-> fs-model gap (assoc-in [:thresholds :gap] gap))})
                             :proposals
                             (mapv (juxt :authority-id :decision :review-reason))))
        ws    (into {} (map (juxt :authority-id :match-weight)) (:proposals (rec/agent-candidates m pool2 {:model fs-model})))
        g     (- (ws "http://x/a") (ws "http://x/b"))]
    (is (< 1.0 g) "the heading and its dates outweigh the variant")
    (testing "no gap (the N4 rule): both at or above review, both compete"
      (is (= [["http://x/a" :review :competing] ["http://x/b" :review :competing]] (dec nil))))
    (testing "a gap above the weight difference: still close, both compete"
      (is (= [["http://x/a" :review :competing] ["http://x/b" :review :competing]] (dec (+ g 0.5)))))
    (testing "a gap below it: the top is decided on its own thresholds; the other, above propose too, is outranked, for review"
      (is (= [["http://x/a" :propose nil] ["http://x/b" :review :outranked]] (dec (- g 0.5)))))
    (testing "at most one outright proposal, whatever the gap"
      (doseq [gap [nil 0.01 (- g 0.5) g (+ g 0.5) 100.0]]
        (is (<= (count (filter #(= :propose (second %)) (dec gap))) 1) (str gap)))))
  (testing "a tie competes whatever the gap: undated père and fils both go to review"
    (let [ps (rec/propose-agent-links [{:name "Dumas, Alexandre"}] dumas
                                      {:model (assoc fs-model :thresholds {:propose 0.8 :review 0.5 :gap 0.5})})]
      (is (= [[:review :competing] [:review :competing]] (map (juxt :decision :review-reason) ps))))))

(deftest a-tie-is-never-two-outright-proposals-whatever-the-gap
  (testing "undated père and fils weigh alike: under any gap, even one a model file may not hold, both go to review"
    (doseq [g [12.0 1.0e-9 0.0 -1.0 ##NaN]
            :let [ps (rec/propose-agent-links [{:name "Dumas, Alexandre"}] dumas
                                              {:model (assoc fs-model :thresholds {:propose 0.8 :review 0.5 :gap g})})]]
      (is (= [[:review :competing] [:review :competing]] (map (juxt :decision :review-reason) ps)) (str g)))))

(deftest only-a-candidate-above-propose-is-outranked
  (let [d   dates/parse-life-dates
        pl  [{:id "http://x/a" :label "Martin, Jean" :dates (d "1900-1980")}
             {:id "http://x/c" :label "Martin, Jean" :dates (d "ca 1900-ca 1980")}]
        dec (fn [gap] (mapv (juxt :authority-id :decision :review-reason)
                            (:proposals (rec/agent-candidates [{:name "Martin, Jean" :dates "1900-1980"}] pl
                                                              {:model (assoc-in fs-model [:thresholds :gap] gap)}))))]
    (testing "a far candidate between the thresholds keeps its own decision, review, with no reason"
      (is (= [["http://x/a" :propose nil] ["http://x/c" :review nil]] (dec 2.0))))
    (testing "close, both compete"
      (is (= [["http://x/a" :review :competing] ["http://x/c" :review :competing]] (dec 100.0))))))

(deftest an-unnamed-candidate-is-not-the-top-the-gap-is-measured-from
  (let [d     dates/parse-life-dates
        model (fs/model {:m {:name {:exact 0.8 :initials 0.02 :same-tokens 0.02 :surname-typo 0.01 :forename-overlap 0.01
                                    :surname-only 0.01 :forenames-differ 0.01 :jaccard-high 0.01 :jaccard-low 0.01 :none 0.1}
                             :form {:heading 0.95 :variant 0.05} :dates {:agree 0.9 :compatible 0.05 :unknown 0.05}}
                         :u {:name {:exact 0.01 :initials 0.002 :same-tokens 0.002 :surname-typo 0.001 :forename-overlap 0.01
                                    :surname-only 0.005 :forenames-differ 0.05 :jaccard-high 0.02 :jaccard-low 0.2 :none 0.7}
                             :form {:heading 0.9 :variant 0.1} :dates {:agree 0.001 :compatible 0.199 :unknown 0.8}}
                         :prior 0.3 :thresholds {:propose 0.85 :review 0.5 :gap 1.0}})
        pl    [{:id "named" :label "Hetzel, Pierre-Jules" :dates (d "18..-18..")}
               {:id "unnamed" :label "Stahl, P.-J." :dates (d "1814-1886")}]
        r     (rec/agent-candidates [{:name "Hetzel, Pierre-Jules" :dates "1814-1886"}] pl {:model model :score-unnamed #{"unnamed"}})
        by    (into {} (map (juxt :authority-id identity)) (:proposals r))]
    (testing "the unnamed candidate (an id found it, no name agrees) weighs more than the named one"
      (is (< (:match-weight (by "named")) (:match-weight (by "unnamed")))))
    (testing "yet the named one is the top: it is proposed, not outranked; the unnamed one is for review only"
      (is (= [:propose nil] ((juxt :decision :review-reason) (by "named"))))
      (is (= [:review :no-name-agreement] ((juxt :decision :review-reason) (by "unnamed")))))))

(deftest an-uncalibrated-score-is-never-written-as-a-confidence
  (let [dated [{:name "Dumas, Alexandre" :dates "1802-1870"}]]
    (testing "an uncalibrated model: the posterior is a score, the proposal states no confidence"
      (let [props (rec/propose-agent-links dated dumas {:model fs-model})]
        (is (false? (fs/calibrated? fs-model dumas)))
        (is (not-any? #(contains? % :confidence) props))))
    (testing "a model whose held-out calibration on this pool meets the bar: the posterior is the confidence"
      (let [m     (fs/with-calibration fs-model (well-calibrated dumas))
            props (rec/propose-agent-links dated dumas {:model m})]
        (is (true? (fs/calibrated? m dumas)))
        (is (= (map :score props) (map :confidence props)))
        (is (= (map :score props) (map fs/proven-confidence props)))))
    (testing "the name-only Jaccard is no probability: it is evidence, never a confidence"
      (let [props (rec/propose-agent-links dated dumas)]
        (is (not-any? #(contains? % :confidence) props))))))

(deftest a-calibration-holds-only-for-the-pool-it-was-measured-on
  (let [d   dates/parse-life-dates
        m   (fs/with-calibration fs-model (well-calibrated dumas))
        big (vec (concat [{:id "http://x/v" :label "Verne, Jules" :dates (d "1828-1905")}]
                         (for [i (range 5000)] {:id (str "http://x/f" i) :label (str "Filler" i ", Anne")})))]
    (testing "on another pool, even an exact dated heading proposed outright states no confidence"
      (let [[p] (rec/propose-agent-links [{:name "Verne, Jules" :dates "1828-1905"}] big {:model m})]
        (is (= :propose (:decision p)))
        (is (not (contains? p :confidence)))))
    (testing "\"Verne, Paul\" (forenames differ, dates agree) on a pool of 5 001: not proposed outright, no confidence"
      (let [ps (rec/agent-candidates [{:name "Verne, Paul" :dates "1828-1905"}] big {:model m})]
        (is (not-any? #(= :propose (:decision %)) (concat (:proposals ps) (:abstained ps))))
        (is (not-any? #(contains? % :confidence) (concat (:proposals ps) (:abstained ps))))
        (testing "and the surname adjustment, read from that pool alone, adds nothing for a level that weighs nothing"
          (is (every? #(= 0.0 (get-in % [:evidence :weights :tf])) (concat (:proposals ps) (:abstained ps)))))))))

;; --- constrained clustering's check, in apply-agent-links (lot M5) ------------
