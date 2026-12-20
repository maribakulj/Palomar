(ns palomar.plugins.agents
  "Role-aware reading of the canonical agents (`:canon/agent` qualified by
   `:canon/role`, see `palomar.plugins.canonical`).

   A spoke whose source states the responsibility (`dc:publisher`, MARC 700 vs
   100) puts each agent on a fragment carrying a `:canon/role` coord; a spoke
   whose source does not leaves a plain literal with no role. Consumers read
   both shapes through this namespace, so the choice of *which* agent counts as
   a creator lives in one place."
  (:require [palomar.identity :as identity]
            [palomar.model :as model]))

(defn occurrences
  "Every in-force `:canon/agent` literal of `record`, in assertion order, as
   `{:name string :role keyword-or-nil}`, plus `:relators`, the relator codes
   the source attests for that occurrence (`:canon/relator`, ADR 0071), when
   it attests any. `:role` is nil when the source did not state one."
  [record]
  (let [live (remove model/out-of-force? (:assertions record))
        rels (reduce (fn [m {:keys [subject predicate value]}]
                       (if (and (= :canon/relator predicate) (string? value))
                         (update m subject (fnil conj []) value)
                         m))
                     {} live)
        role (reduce (fn [m {:keys [subject predicate value]}]
                       (if (and (= :canon/role predicate) (not (contains? m subject))) (assoc m subject value) m))
                     {} live)]
    (for [{:keys [subject predicate value]} live
          :when (and (= :canon/agent predicate) (string? value))
          :let  [rs (get rels subject)]]
      (cond-> {:name value :role (get role subject)}
        (seq rs) (assoc :relators (vec (distinct rs)))))))

(defn creators
  "The names of `record`'s creators: agents with role `:creator`, or, when there
   are none, agents with no role (the source did not say). A contributor or a
   publisher is never a creator."
  [record]
  (let [occs     (occurrences record)
        stated   (filter #(= :creator (:role %)) occs)
        unstated (filter #(nil? (:role %)) occs)]
    (vec (distinct (map :name (if (seq stated) stated unstated))))))

(def author-relators
  "The relator codes that say an agent is an author (`:canon/relator`, ADR
   0071): MARC21's author and creator, which the UNIMARC and INTERMARC author
   codes are read as."
  #{"aut" "cre"})

(defn author?
  "Whether an agent occurrence of responsibility `role` (its `:canon/role`)
   attesting `relators` is an author (ADR 0071): it attests an author
   relator, or it is a creator and attests none. A creator attesting only
   another relator (an editor, a translator in a 100) is not."
  [role relators]
  (if (seq relators)
    (boolean (some author-relators relators))
    (= :creator role)))

(defn translator?
  "Whether an occurrence attesting `relators` is a translator (`trl`)."
  [relators]
  (boolean (some #{"trl"} relators)))

(defn authors
  "The names of `record`'s authors (`author?`), or, when no agent is a
   creator nor attests a relator (the source did not say), its role-less
   agents, as `creators` reads them."
  [record]
  (let [occs   (occurrences record)
        stated (filter #(author? (:role %) (:relators %)) occs)
        said?  (some #(or (= :creator (:role %)) (seq (:relators %))) occs)]
    (vec (distinct (map :name (if said? stated (filter #(nil? (:role %)) occs)))))))

(defn translators
  "The names of `record`'s translators (`translator?`)."
  [record]
  (vec (distinct (keep #(when (translator? (:relators %)) (:name %)) (occurrences record)))))

(defn with-role
  "The distinct names of `record`'s agents whose role is `role`."
  [record role]
  (vec (distinct (keep #(when (= role (:role %)) (:name %)) (occurrences record)))))

(def identified-kinds
  "The CRM classes of an identified agent: a Person, or a Group — a corporate
   body or a family."
  #{:crm/E21_Person :crm/E74_Group})

(defn identified
  "`record`'s identified agents, as `[{:id :iri :name :via}]`, each with the
   name it identifies. Two ways (ADR 0063):
   - `:via :source`: an agent entity the source identifies, carrying an
     authority `:iri` (the INTERMARC ISNI of the 100 main entry; a record an
     older Palomar's `apply-agent-links` wrote), named by the string written
     on it (`:crm/P190_has_symbolic_content`), or, for the one with no name
     of its own, the record's first creator;
   - `:via :claim`: a local agent (an agent entity with no `:iri`) with an
     in-force `identity/authority-match` to an authority entity (`:iri`),
     which no conflict diagnostic of the record names
     (`identity/conflicted-claims`): the agent keeps its own node (`:id`),
     the authority is `:iri`, the name is the one written on the agent.
   `:name` is nil when it cannot be told (one name never
   stands for several agents)."
  [record]
  (let [ents    (into {} (map (juxt :id identity)) (:entities record))
        ids     (filter #(and (identified-kinds (:kind %)) (:iri %)) (:entities record))
        by-id   (into {} (map (juxt :id identity)) ids)
        live    (filter model/in-force? (:assertions record))
        names   (into {} (for [a live
                               :when (and (= :crm/P190_has_symbolic_content (:predicate a)) (string? (:value a)))]
                           [(:subject a) (:value a)]))
        written (for [a live
                      :when (and (= :crm/P190_has_symbolic_content (:predicate a))
                                 (by-id (:subject a)) (string? (:value a)))]
                  [(:subject a) (:value a)])
        named   (set (map first written))
        unnamed (remove #(named (:id %)) ids)
        lone    (when (= 1 (count unnamed)) (first (creators record)))
        held    (identity/conflicted-claims record)
        claimed (for [a live
                      :let [s (ents (:subject a))
                            t (when (model/reference-value? (:value a)) (ents (:value/target (:value a))))]
                      :when (and (= identity/authority-match (:predicate a)) s t
                                 (identified-kinds (:kind s)) (nil? (:iri s))
                                 (= :reconcile/authority (:kind t)) (:iri t)
                                 (not (contains? held (model/assertion-id a))))]
                  {:id (:id s) :iri (:iri t) :name (names (:id s)) :via :claim})]
    (vec (distinct
          (concat (for [[id nm] (distinct written)] {:id id :iri (:iri (by-id id)) :name nm :via :source})
                  (for [e unnamed] {:id (:id e) :iri (:iri e) :name lone :via :source})
                  claimed)))))
