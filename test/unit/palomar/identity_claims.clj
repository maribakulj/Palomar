(ns palomar.identity-claims
  "Identity claims as a curated IR document holds them, written by hand for
   the tests of what reads them: the exports, the identity check, the
   re-import, the upgrade of an old document. No Palomar command writes one
   (ADR 0209), so the writing is here and not under `src/`."
  (:require [palomar.curate :as curate]
            [palomar.identity :as identity]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]))

(defn- add-entity [r e]
  (if (some #(= (:id e) (:id %)) (:entities r)) r (update r :entities (fnil conj []) e)))

(defn- add-claim [r a]
  (let [id (model/assertion-id a)]
    (if (some #(= id (model/assertion-id %)) (:assertions r)) r (update r :assertions (fnil conj []) a))))

(defn- local-entity
  "The local agent of proposal `p`'s mention on `r` (`mentions/local-agent`);
   nil when the record cannot say which occurrence it is."
  [r {:keys [name mention entity-type]}]
  (when-let [{:keys [id kind key]} (mentions/local-agent r name {:kind (:kind mention) :entity-type entity-type :mention (:id mention)})]
    (model/entity {:id id :kind kind :key key})))

(defn- claim [r {:keys [name authority-id authority-label decision entity-type mention evidence match-weight] :as p}]
  (if-let [local (local-entity r p)]
    (let [auth (model/entity (cond-> {:id (model/mint-entity-id :reconcile/authority authority-id) :kind :reconcile/authority
                                      :iri authority-id :key authority-id}
                               entity-type (assoc :entity-type entity-type)))
          prov (model/provenance {:pass :infer :rule :test/identity-claim :derivation [(:id r)]})
          bs   (cond-> {}
                 authority-label                         (assoc '?label authority-label)
                 match-weight                            (assoc '?match-weight match-weight '?decision decision)
                 (get-in evidence [:dates :mention])     (assoc '?mention-dates (get-in evidence [:dates :mention :text]))
                 (get-in evidence [:dates :candidate])   (assoc '?authority-dates (get-in evidence [:dates :candidate :text]))
                 (:id mention)                           (assoc '?mention (:id mention)))]
      (-> r
          (add-entity local)
          (add-entity auth)
          (update :assertions (fnil into [])
                  [(model/assertion {:subject (:id local) :predicate :crm/P190_has_symbolic_content :value name
                                     :status :asserted :provenance prov})
                   (model/assertion {:subject (:id local)
                                     :predicate (if (= :propose decision) identity/authority-match identity/authority-candidate)
                                     :value (model/reference (:id auth)) :status :proposed
                                     :provenance (assoc prov :bindings bs)})])))
    r))

(defn align
  "`records`, each proposal of `proposals` (as `reconcile/agent-candidates`
   gives them) written as a `:proposed` claim from the local agent of its
   mention to its authority: `matchesAuthority` when it was proposed outright,
   else `resemblesAuthority`. A proposal scoped to a record (`:mention
   :record`) is written there; an unscoped one wherever the floor has its
   name."
  [records proposals]
  (mapv (fn [r]
          (let [names (set (map :name (agents/occurrences r)))]
            (reduce claim r (filter #(and (names (:name %)) (contains? #{nil (:id r)} (get-in % [:mention :record]))) proposals))))
        records))

(defn confirm
  "A curator confirms the review candidate `close` of `record`: it is accepted,
   then superseded by the accepted `matchesAuthority` between the same two,
   which keeps its provenance's bindings. `{:record r}`."
  ([record close reason] (confirm record close reason {}))
  ([record close reason context]
   (let [r1    (:record (curate/decide-one record close :accept reason context))
         exact (assoc close :predicate identity/authority-match)
         r2    (:record (curate/supersede r1 (assoc close :status :accepted) exact reason context))
         xid   (model/assertion-id exact)
         bs    (get-in close [:provenance :bindings])]
     {:record (update r2 :assertions (partial mapv #(if (and (= xid (model/assertion-id %)) (nil? (get-in % [:provenance :bindings])))
                                                      (assoc-in % [:provenance :bindings] bs)
                                                      %)))})))

(defn same-agents
  "`records`, each two occurrences `mentions/same-agent-proposals` finds
   written as one `:proposed` `sameAgentAs` between their local agents."
  [records]
  (mapv (fn [r]
          (let [ks (mentions/local-keys r)]
            (reduce (fn [r {:keys [a b kind]}]
                      (let [[s o] (sort-by str [a b])]
                        (-> r
                            (add-entity (model/entity {:id a :kind kind :key (get ks a)}))
                            (add-entity (model/entity {:id b :kind kind :key (get ks b)}))
                            (add-claim
                             (model/assertion {:subject s :predicate identity/same-agent :value (model/reference o) :status :proposed
                                               :provenance (model/provenance {:pass :infer :rule :test/same-agent :derivation [(:id r)]})})))))
                    r (mentions/same-agent-proposals r))))
        records))
