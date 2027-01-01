(ns palomar.plugins.agents
  "Role-aware reading of the canonical agents (`:canon/agent` qualified by
   `:canon/role`, see `palomar.plugins.canonical`).

   A spoke whose source states the responsibility (`dc:publisher`, MARC 700 vs
   100) puts each agent on a fragment carrying a `:canon/role` coord; a spoke
   whose source does not leaves a plain literal with no role. Consumers read
   both shapes through this namespace, so the choice of *which* agent counts as
   a creator lives in one place."
  (:require [clojure.string :as str]
            [palomar.identity :as identity]
            [palomar.model :as model]))

(defn occurrences
  "Every in-force `:canon/agent` literal of `record`, in assertion order, as
   `{:name string :role keyword-or-nil}`, plus `:relators`, the relator codes
   the source attests for that occurrence (`:canon/relator`, ADR 0071), when
   it attests any, and `:authorities` and `:ids`, the authority records and
   the identifiers its source gives it (`:canon/agent-authority`,
   `:canon/agent-id`, ADR 0110), when it gives any. `:role` is nil when the
   source did not state one. `subject` gives the occurrence's subject."
  [record]
  (let [live (remove model/out-of-force? (:assertions record))
        coords (fn [p] (reduce (fn [m {:keys [subject predicate value]}]
                                 (if (and (= p predicate) (string? value))
                                   (update m subject (fnil conj []) value)
                                   m))
                               {} live))
        rels (coords :canon/relator)
        auth (coords :canon/agent-authority)
        ids  (coords :canon/agent-id)
        role (reduce (fn [m {:keys [subject predicate value]}]
                       (if (and (= :canon/role predicate) (not (contains? m subject))) (assoc m subject value) m))
                     {} live)]
    (for [{:keys [subject predicate value]} live
          :when (and (= :canon/agent predicate) (string? value))
          :let  [rs (get rels subject) as (get auth subject) is (get ids subject)]]
      (cond-> ^{::subject subject} {:name value :role (get role subject)}
        (seq rs) (assoc :relators (vec (distinct rs)))
        (seq as) (assoc :authorities (vec (distinct as)))
        (seq is) (assoc :ids (vec (distinct is)))))))

(defn subject
  "The subject agent occurrence `o` (`occurrences`) is stated on. It is
   metadata: two occurrences that say the same are equal."
  [o]
  (::subject (meta o)))

(defn creators
  "The names of `record`'s creators: agents with role `:creator`. A
   contributor or a publisher is never a creator, nor an agent whose role the
   source does not state (a MODS name of another role term, ADR 0130)."
  [record]
  (vec (distinct (keep #(when (= :creator (:role %)) (:name %)) (occurrences record)))))

(def author-relators
  "The MARC21 relator codes that say an agent created the Work
   (`:canon/relator`, ADR 0071, 0072 and 0073): the author and the creator,
   and creators of the Work in RDA's element set that have a MARC21 code
   (the architect, the artist, the screenwriter, the choreographer, the
   composer, the compiler, the cartographer, the designer, the filmmaker,
   the interviewee and the interviewer, the librettist, the lyricist, the
   photographer, the programmer, the sculptor). A contributor to an
   Expression or a Manifestation (an editor, an illustrator, a translator,
   an engraver, a printmaker) is not one. A UNIMARC or INTERMARC code is
   read through its MARC21 equivalent (`mentions/relator-equivalents`)."
  #{"aut" "cre" "arc" "art" "aus" "chr" "cmp" "com" "ctg" "dsr" "fmk" "ive" "ivr"
    "lbt" "lyr" "pht" "prg" "scl"})

(defn- marc21-code?
  "Whether relator `code` is a MARC21 code, which Palomar can read: not one
   kept in another scheme (`unimarc:330`, `intermarc:0071`)."
  [code]
  (boolean (re-matches #"[a-z]{3}" (str code))))

(defn author?
  "Whether an agent occurrence of responsibility `role` (its `:canon/role`)
   attesting `relators` is an author, the creator of the Work (ADR 0071 and
   0072): it attests an author relator, or it is a creator and attests none.
   A creator attesting only another MARC21 relator (an editor, a translator
   in a 100) is not; one attesting only codes Palomar cannot read is a
   presumed author (`presumed-author?`)."
  [role relators]
  (if (seq relators)
    (boolean (some author-relators relators))
    (= :creator role)))

(defn- unread-term?
  "Whether relator `code` is a MARC 21 function term Palomar cannot read,
   kept as the source writes it (`marc21:redactor-in-chief`, ADR 0166)."
  [code]
  (str/starts-with? (str code) "marc21:"))

(defn presumed-author?
  "Whether an occurrence of responsibility `role` attesting `relators` is a
   presumed author (ADR 0072): the record names it its creator (a main
   entry) and every relator it attests is a code of another scheme, which
   Palomar keeps but does not read (`unimarc:330`). Its creation is
   proposed, not stated. A MARC 21 function term Palomar cannot read is no
   such code: it states a function, which may be no author's, so its agent
   is neither an author nor a presumed one (ADR 0166)."
  [role relators]
  (and (= :creator role) (seq relators) (not-any? #(or (marc21-code? %) (unread-term? %)) relators)))

(def non-creation-relators
  "The MARC21 relator codes that say an agent made none of the content of
   the resource described (ADR 0119): an editor, a translator, a publishing
   director, a publisher, a printer, a distributor, a bookseller, an owner,
   a former owner, a donor. An illustrator, an engraver, a performer, an
   arranger make some of it, and are not among them; as no author, their
   main entry is written a contributor all the same (ADR 0153)."
  #{"edt" "trl" "pbd" "pbl" "prt" "dst" "bsl" "own" "fmo" "dnr"})

(def uncertain-creation-codes
  "The BnF function codes, kept in their scheme (ADR 0072), that say an
   agent's part is presumed or alleged, not established (ADR 0119), with
   the label the BnF's own Dublin Core of the same records gives each:
   INTERMARC 0051 (Arrangeur présumé), 0071 (Auteur présumé du texte), 0073
   (Auteur prétendu du texte), 0151 (Cartographe présumé), 0221
   (Compositeur présumé), 0223 (Compositeur prétendu), 0271 (Copiste
   présumé), 0311 (Dessinateur présumé), 0411 (Graveur présumé), 0471
   (Librettiste présumé), 0BE1 (Graveur présumé, of the manifestation);
   UNIMARC 330, to which the BnF converts 0071 and 0073. A code not here
   is not read as uncertain."
  #{"intermarc:0051" "intermarc:0071" "intermarc:0073" "intermarc:0151" "intermarc:0221" "intermarc:0223"
    "intermarc:0271" "intermarc:0311" "intermarc:0411" "intermarc:0471" "intermarc:0BE1" "unimarc:330"})

(defn creation-unasserted?
  "Whether an occurrence of responsibility `role` attesting `relators` is a
   creator by its field (a main entry) that codes a function and is no
   author: no function is an author's (`author?`) and it is no presumed
   author (`presumed-author?`), ADR 0153, or every function says it made
   none of the content (`non-creation-relators`) or that its part is only
   presumed or alleged (`uncertain-creation-codes`), ADR 0119. A 100 of an
   editor, an illustrator, an engraver, a presumed author of the BnF, or of
   a function term Palomar cannot read (ADR 0166)."
  [role relators]
  (boolean (and (= :creator role) (seq relators)
                (or (every? #(or (non-creation-relators %) (uncertain-creation-codes %)) relators)
                    (not (or (author? role relators) (presumed-author? role relators)))))))

(defn written-role
  "The role a target that says creator or contributor (Dublin Core, MODS)
   writes occurrence `o` (`occurrences`) in (ADR 0119, 0153): its `:role`,
   but a contributor for a creator whose coded functions do not make it an
   author (`creation-unasserted?`), as no target names it a creator. A contributor stays one, whatever its function: a
   contributor is no false statement of a co-author, and a creator would
   be of some (a librettist, a UNIMARC 702 author, for the BnF). The floor
   keeps the field's role (ADR 0071)."
  [{:keys [role relators]}]
  (if (creation-unasserted? role relators) :contributor role))

(defn translator?
  "Whether an occurrence attesting `relators` is a translator (`trl`)."
  [relators]
  (boolean (some #{"trl"} relators)))

(defn authors
  "The names of `record`'s authors (`author?`). An agent whose role the
   source does not state is none (ADR 0130)."
  [record]
  (vec (distinct (keep #(when (author? (:role %) (:relators %)) (:name %)) (occurrences record)))))

(defn presumed-authors
  "The names of `record`'s presumed authors (`presumed-author?`)."
  [record]
  (vec (distinct (keep #(when (presumed-author? (:role %) (:relators %)) (:name %)) (occurrences record)))))

(defn translators
  "The names of `record`'s translators (`translator?`)."
  [record]
  (vec (distinct (keep #(when (translator? (:relators %)) (:name %)) (occurrences record)))))

(defn with-role
  "The distinct names of `record`'s agents whose role is `role`."
  [record role]
  (vec (distinct (keep #(when (= role (:role %)) (:name %)) (occurrences record)))))

(def identified-kinds
  "The CRM classes of an identified agent: a Person, a Group — a corporate
   body or a family — or an Actor whose source states neither (ADR 0115)."
  #{:crm/E21_Person :crm/E74_Group :crm/E39_Actor})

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
