(ns palomar.local-agents-test
  "The occurrence, the local agent and the entity (lot O3, ADR 0058
   amendment and ADR 0063): a local agent is minted per occurrence, never
   shared on the strength of a name; two occurrences of one name in one
   record are a proposal, never a fact; an applied link keeps the local
   agent's own node and never types an authority's IRI as the person."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.api :as api]
            [palomar.curate :as curate]
            [palomar.fidelity :as fidelity]
            [palomar.identity :as identity]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.linked-art :as linked-art]
            [palomar.identity-claims :as idc]))

;; ---------------------------------------------------------------------------
;; Records
;; ---------------------------------------------------------------------------

(defn- df [tag ind1 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc21
  "A MARC21 record `id` with a title and `fields`, through the whole
   pipeline (its canonical floor, its WEMI view)."
  [id & fields]
  (first (:records (api/pivot :marc21 {}
                              (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                                   "<leader>00000nam a2200000 a 4500</leader>"
                                   "<controlfield tag=\"001\">" id "</controlfield>"
                                   (df "245" "1" "a" "Livre")
                                   (apply str fields) "</record></collection>")))))

(def ^:private two-martins
  "A father and a son, one heading, two fields, no dates: a 100 and a 700
   illustrator."
  (delay (marc21 "o3a" (df "100" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean" "4" "ill"))))

(defn- martins [r] (filter #(= "Martin, Jean" (:name %)) (mentions/mentions r)))

;; ---------------------------------------------------------------------------
;; (b) the local agent, per occurrence
;; ---------------------------------------------------------------------------

(deftest two-occurrences-of-one-name-are-two-local-agents-and-one-proposal
  (let [r  @two-martins
        [a b] (martins r)]
    (testing "two occurrences, two ids, two local agents"
      (is (= [[(:id r) "100" 0] [(:id r) "700" 0]] (map :id [a b])))
      (is (not= (:local a) (:local b))))
    (testing "the proposal that they are one: the two local agents, the record, the name, the evidence"
      (let [ps (mentions/same-agent-proposals r)]
        (is (= 1 (count ps)))
        (is (= #{(:local a) (:local b)} (set ((juxt :a :b) (first ps)))))
        (is (= {:record (:id r) :name "Martin, Jean" :occurrences [(:id a) (:id b)]}
               (select-keys (first ps) [:record :name :occurrences])))
        (is (= {:same-record true :same-name true :roles :compatible :dates :unknown}
               (select-keys (:evidence (first ps)) [:same-record :same-name :roles :dates])))))))

(deftest incompatible-dates-or-roles-make-no-proposal
  (testing "two different life dates: two persons, no proposal"
    (let [r (marc21 "o3b" (df "100" "1" "a" "Martin, Jean" "d" "1900-1970") (df "700" "1" "a" "Martin, Jean" "d" "1930-2000"))]
      (is (= 2 (count (set (map :local (martins r))))))
      (is (empty? (mentions/same-agent-proposals r)))))
  (testing "two texts of dates that can overlap are compatible (review of O3: the profiles are compared, the texts kept)"
    (doseq [[x y] [["1900-" "1900-1970"] ["1802-1870" "1802 - 1870"] ["1802-1870" "1802–1870"] ["1802-1870" "18..-1870"]]]
      (let [r   (marc21 "o3c" (df "100" "1" "a" "Martin, Jean" "d" x) (df "700" "1" "a" "Martin, Jean" "d" y))
            [p] (mentions/same-agent-proposals r)]
        (is (= :compatible (get-in p [:evidence :dates])) (pr-str [x y]))
        (is (= [x y] (get-in p [:evidence :date-texts])) "the texts are kept as evidence"))))
  (testing "two different relators in one field, undated: nothing but the name says one, and the record keeps them apart: no proposal"
    (let [r (marc21 "o3d" (df "700" "1" "a" "Martin, Jean" "4" "aut") (df "700" "1" "a" "Martin, Jean" "4" "ill"))]
      (is (empty? (mentions/same-agent-proposals r)))))
  (testing "two different relators in one field, the same dates: one agent's two functions, a proposal"
    (let [r (marc21 "o3k" (df "700" "1" "a" "Bernard, Roland" "d" "1927-2019" "4" "aut") (df "700" "1" "a" "Bernard, Roland" "d" "1927-2019" "4" "ill"))]
      (is (= 1 (count (mentions/same-agent-proposals r))))))
  (testing "two different relators in two fields: the format splits functions over fields, a proposal"
    (let [r (marc21 "o3l" (df "100" "1" "a" "Martin, Jean" "4" "aut") (df "700" "1" "a" "Martin, Jean" "4" "ill"))]
      (is (= 1 (count (mentions/same-agent-proposals r))))))
  (testing "the same dates and the same relator: a proposal"
    (let [r (marc21 "o3e" (df "700" "1" "a" "Martin, Jean" "d" "1900-1970" "4" "ill") (df "700" "1" "a" "Martin, Jean" "d" "1900-1970" "4" "ill"))
          [p] (mentions/same-agent-proposals r)]
      (is (= {:roles :compatible :dates :compatible} (select-keys (:evidence p) [:roles :dates])))))
  (testing "a MARC21 $e is read through the relator table: illustrator and author in one field conflict"
    (let [r (marc21 "o3p" (df "700" "1" "a" "Martin, Jean" "e" "illustrator.") (df "700" "1" "a" "Martin, Jean" "e" "author."))]
      (is (empty? (mentions/same-agent-proposals r)))))
  (testing "a free $e term no table holds never conflicts"
    (let [r (marc21 "o3q" (df "700" "1" "a" "Martin, Jean" "e" "maquettiste occasionnel") (df "700" "1" "a" "Martin, Jean" "e" "author."))]
      (is (= 1 (count (mentions/same-agent-proposals r))))))
  (testing "differing name parts (p\u00e8re, fils) are a conflict; the name parts are evidence"
    (let [r (marc21 "o3r" (df "100" "1" "a" "Dumas, Alexandre," "c" "p\u00e8re") (df "700" "1" "a" "Dumas, Alexandre," "c" "fils"))]
      (is (empty? (mentions/same-agent-proposals r))))
    (let [r   (marc21 "o3t" (df "100" "1" "a" "Dumas, Alexandre," "c" "p\u00e8re") (df "700" "1" "a" "Dumas, Alexandre," "c" "p\u00e8re"))
          [p] (mentions/same-agent-proposals r)]
      (is (= [{"c" "p\u00e8re"} {"c" "p\u00e8re"}] (get-in p [:evidence :name-parts])))))
  (testing "a person and a group of one name are no proposal"
    (let [r (marc21 "o3f" (df "100" "1" "a" "Martin") (df "710" "2" "a" "Martin"))]
      (is (empty? (mentions/same-agent-proposals r))))))

(deftest one-occurrence-keeps-the-record-and-name-id
  (testing "a name given more than once: each occurrence is keyed by its content (tag, relators, dates, name parts), an ordinal only among exact duplicates"
    (let [r     @two-martins
          [a b] (martins r)]
      (is (= (model/mint-entity-id :crm/E21_Person [(:id r) "Martin, Jean" "100" [] "" [] 0]) (:local a)))
      (is (= (model/mint-entity-id :crm/E21_Person [(:id r) "Martin, Jean" "700" ["ill"] "" [] 0]) (:local b))))
    (let [r (marc21 "o3w" (df "700" "1" "a" "Martin, Jean" "4" "ill") (df "700" "1" "a" "Martin, Jean" "4" "ill"))]
      (is (= [(model/mint-entity-id :crm/E21_Person [(:id r) "Martin, Jean" "700" ["ill"] "" [] 0])
              (model/mint-entity-id :crm/E21_Person [(:id r) "Martin, Jean" "700" ["ill"] "" [] 1])]
             (map :local (martins r))))))
  (testing "a name given once: the id is as before"
    (let [r (marc21 "o3g" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Dor\u00e9, Gustave"))]
      (is (= [(model/mint-entity-id :crm/E21_Person [(:id r) "Hugo, Victor"])
              (model/mint-entity-id :crm/E21_Person [(:id r) "Dor\u00e9, Gustave"])]
             (map :local (mentions/mentions r))))))
  (testing "a subject of the name is another occurrence: two content keys"
    (let [r  (marc21 "o3h" (df "600" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean"))
          ms (filter #(= "Martin, Jean" (:name %)) (mentions/mentions r {:subjects? true}))]
      (is (= 2 (count (set (map :local ms)))))
      (is (not-any? #{(model/mint-entity-id :crm/E21_Person [(:id r) "Martin, Jean"])} (map :local ms)))))
  (testing "an edit orphans an id, never re-points it"
    (let [v1  (marc21 "o3x" (df "100" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
          v2  (marc21 "o3x" (df "100" "1" "a" "Martin, Jean") (df "700" "1" "a" "Dor\u00e9, Gustave")
                      (df "700" "1" "a" "Martin, Jean" "4" "aut") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
          ids (fn [r] (into {} (map (juxt (juxt (comp :field :source) :relators) :local)) (martins r)))]
      (testing "inserted fields before them, of another name or of the same name: the two keep their ids"
        (is (= (ids v1) (select-keys (ids v2) (keys (ids v1))))))
      (testing "a name given once, then twice: its old id names no occurrence any more"
        (let [w1 (marc21 "o3y" (df "700" "1" "a" "Martin, Jean" "4" "ill"))
              w2 (marc21 "o3y" (df "100" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
              old (:local (first (martins w1)))]
          (is (not-any? #{old} (map :local (mentions/mentions w2 {:subjects? true :provenance? true}))))))))
  (testing "the name alone does not say which of two occurrences it is: no local agent"
    (is (nil? (mentions/local-agent @two-martins "Martin, Jean" {})))
    (is (= (:local (second (martins @two-martins)))
           (mentions/local-node @two-martins "Martin, Jean" {:mention [(:id @two-martins) "700" 0]})))))

;; ---------------------------------------------------------------------------
;; Alignment, proposals in the IR, curation and clustering
;; ---------------------------------------------------------------------------

(def ^:private pere "https://isni.org/isni/0000000121232615")
(def ^:private fils "https://isni.org/isni/0000000121358464")

(defn- mention-prop [r m iri]
  {:name (:name m) :authority-id iri :authority-label "Martin, Jean" :score 1.0 :certifiable? true
   :status :proposed :decision :propose :match-weight 12.0 :mention {:id (:id m) :record (:id r)}})

(deftest each-occurrence-is-aligned-on-its-own-local-agent
  (let [r     @two-martins
        [a b] (martins r)
        [r']  (idc/align [r] [(mention-prop r a pere) (mention-prop r b fils)])
        claims (filter #(= identity/authority-match (:predicate %)) (:assertions r'))]
    (is (= {(:local a) #{pere} (:local b) #{fils}}
           (update-vals (group-by :subject claims)
                        (fn [cs] (set (for [c cs] (:iri (some #(when (= (:id %) (get-in c [:value :value/target])) %) (:entities r'))))))))))
  (testing "a name-only proposal reaches no record where the name is given twice"
    (let [[r'] (idc/align [@two-martins] [{:name "Martin, Jean" :authority-id pere :score 1.0}])]
      (is (= (:assertions @two-martins) (:assertions r'))))))

(deftest the-proposal-is-written-as-a-proposed-claim-between-the-two-local-agents
  (let [[r'] (idc/same-agents [@two-martins])
        [a b] (martins @two-martins)
        c    (first (filter #(= identity/same-agent (:predicate %)) (:assertions r')))]
    (is (= :proposed (:status c)))
    (is (= #{(:local a) (:local b)} #{(:subject c) (get-in c [:value :value/target])}))
    (is (every? (set (map :id (:entities r'))) [(:local a) (:local b)]) "both local agents are in the record")
    (testing "a proposal is never a fact: a plain export holds none of it, and it is never owl:sameAs"
      (let [nt (:output (api/export :ntriples [r']))]
        (is (not (str/includes? nt "sameAgentAs")))
        (is (not (str/includes? nt "owl#sameAs"))))
      (is (str/includes? (:output (api/export :ntriples [r'] {:with-proposals? true})) "urn:palomar:vocab#sameAgentAs")))))

;; ---------------------------------------------------------------------------
;; (c) the entity: an applied link
;; ---------------------------------------------------------------------------

;; ---------------------------------------------------------------------------
;; The exports of two occurrences of one name
;; ---------------------------------------------------------------------------

(defn- dc-record [& creators]
  (first (:records (api/pivot :dc {:record-id :o3/dc}
                              (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>T</dc:title>"
                                   (apply str (for [[el v] (partition 2 creators)] (str "<dc:" el ">" v "</dc:" el ">")))
                                   "</metadata>")))))

(defn- carried-out-by [doc] (get-in doc ["created_by" "carried_out_by"]))

(defn- creator-statements
  "The names of no stated kind a Linked Art text's Creation states (ADR 0118)."
  [doc]
  (map #(get % "content") (get-in doc ["created_by" "referred_to_by"])))

(deftest the-exports-write-two-occurrences-of-one-name
  (testing "Linked Art: two creators of one name, of no stated kind, are two statements (ADR 0118)"
    (let [r   (dc-record "creator" "Martin, Jean" "creator" "Martin, Jean")
          ms  (martins r)
          doc (first (linked-art/documents r))]
      (is (= 2 (count ms)))
      (is (nil? (carried-out-by doc)))
      (is (= ["Martin, Jean" "Martin, Jean"] (creator-statements doc)))))
  (testing "Linked Art: two creators of one name of a stated kind are two actors, each its local agent"
    (let [r   (marc21 "m2" (df "100" "1" "a" "Martin, Jean") (df "100" "1" "a" "Martin, Jean" "4" "aut"))
          ms  (martins r)
          doc (first (linked-art/documents r))]
      (is (= 2 (count ms)))
      (is (= (set (map (comp export/entity-iri :local) ms)) (set (map #(get % "id") (carried-out-by doc)))))
      (is (= ["Martin, Jean" "Martin, Jean"] (map #(get % "_label") (carried-out-by doc))))))
  (testing "Linked Art: one creator of a name is one statement, written as before"
    (is (= ["Martin, Jean"]
           (creator-statements (first (linked-art/documents (dc-record "creator" "Martin, Jean" "contributor" "Martin, Jean")))))))
  (testing "Linked Art: a LIDO production with two actors of one name carries out by two"
    (let [actor (fn [] (str "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>Martin, Jean"
                            "</lido:appellationValue></lido:nameActorSet></lido:actor>"
                            "<lido:roleActor><lido:term xml:lang=\"en\">sculptor</lido:term></lido:roleActor></lido:actorInRole></lido:eventActor>"))
          xml   (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>O3-1</lido:lidoRecID><lido:descriptiveMetadata>"
                     "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Bronze</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
                     "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:conceptID>http://terminology.lido-schema.org/lido00007</lido:conceptID></lido:eventType>"
                     (actor) (actor)
                     "</lido:event></lido:eventSet></lido:eventWrap></lido:descriptiveMetadata></lido:lido>")
          r     (first (:records (api/pivot :lido {} xml)))
          as    (get-in (first (linked-art/documents r)) ["produced_by" "carried_out_by"])]
      (is (= ["Martin, Jean" "Martin, Jean"] (map #(get % "_label") as)))
      (is (= (set (map (comp export/entity-iri :local) (martins r))) (set (map #(get % "id") as))))
      (is (= 2 (count (set (map :local (martins r))))))
      (is (= 1 (count (mentions/same-agent-proposals r))) "and they are proposed one, as in any record")))
  (testing "DC: the creator and the contributor of one name, as before"
    (let [out (:output (api/export :dc [@two-martins]))]
      (is (str/includes? out "<dc:creator>Martin, Jean</dc:creator>"))
      (is (str/includes? out "<dc:contributor>Martin, Jean</dc:contributor>"))))
  (testing "MARC21: the 100 and the 700 of one name are both written"
    (let [out (:output (api/export :marc21 [@two-martins]))]
      (is (str/includes? out "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Martin, Jean</subfield></datafield>"))
      (is (str/includes? out "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Martin, Jean</subfield><subfield code=\"4\">ill</subfield></datafield>"))))
  (testing "a conversion of the two still accounts for every value"
    (let [src (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record><leader>00000nam a2200000 a 4500</leader>"
                   "<controlfield tag=\"001\">o3a</controlfield>" (df "245" "1" "a" "Livre")
                   (df "100" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean" "4" "ill") "</record></collection>")]
      (doseq [to [:linked-art :dc :marc21 :ntriples :crm :mods]]
        (is (empty? (:unaccounted (fidelity/audit {:from :marc21 :to to :source src}))) (str to))))))

;; ---------------------------------------------------------------------------
;; Review of lot O3
;; ---------------------------------------------------------------------------

(defn- claims-of [r p] (filter #(= p (:predicate %)) (:assertions r)))

(deftest a-stale-mention-id-is-never-taken-for-another-occurrence
  (let [v1   (marc21 "o3u" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
        m    (first (martins v1))
        prop (mention-prop v1 m fils)
        ;; re-imported with a 700 inserted before: [rid "700" 0] is Doré's now
        v2   (marc21 "o3u" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Doré, Gustave") (df "700" "1" "a" "Martin, Jean" "4" "ill"))]
    (testing "an occurrence id whose name is not the name is not taken; the name finds its one occurrence"
      (is (= (:local (first (martins v2))) (mentions/local-node v2 "Martin, Jean" {:mention (:id m)})))
      (let [[al] (idc/align [v2] [prop])]
        (is (= [(:local (first (martins v2)))] (map :subject (claims-of al identity/authority-match))))))
    (testing "an occurrence id of a subject is not taken for an agent"
      (let [r (marc21 "o3v" (df "600" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean"))]
        (is (= (:local (first (martins r))) (mentions/local-node r "Martin, Jean" {:mention [(:id r) "600" 0]})))))
    (testing "stale, and the name given twice: no local agent"
      (let [v3   (marc21 "o3u" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Doré, Gustave")
                         (df "700" "1" "a" "Martin, Jean" "4" "ill") (df "700" "1" "a" "Martin, Jean" "4" "aut"))
            [al] (idc/align [v3] [prop])]
        (is (nil? (mentions/local-agent v3 "Martin, Jean" {:mention (:id m)})))
        (is (empty? (claims-of al identity/authority-match)))))))

(defn- align-accept
  "`r` with each `[mention iri]` aligned and accepted by a curator, claim by claim."
  [r pairs]
  (let [[al] (idc/align [r] (for [[m iri] pairs] (mention-prop r m iri)))]
    (reduce (fn [x c] (:record (curate/decide-one x c :accept "per claim" {:by "cur"}))) al (claims-of al identity/authority-match))))

(deftest a-rejected-same-agent-holds-everywhere
  (let [[r']  (idc/same-agents [@two-martins])
        [a b] (martins @two-martins)
        rej   (:record (curate/decide-one r' (first (claims-of r' identity/same-agent)) :reject "two persons" {:by "cur"}))
        c2    (align-accept rej [[a pere] [b pere]])]
    (testing "two accepted claims of two agents a curator kept apart, to one authority: the export finds the conflict, no owl:sameAs"
      (is (not (str/includes? (:output (api/export :ntriples [c2])) "owl#sameAs")))
      (is (str/includes? (:output (api/export :ntriples [(align-accept rej [[a pere]])])) "owl#sameAs")
          "one of them alone is a curator's identity"))))

(deftest marc21-writes-the-relator-of-a-7xx-that-repeats-the-main-entry
  (let [out (:output (api/export :marc21 [@two-martins]))]
    (is (str/includes? out "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Martin, Jean</subfield><subfield code=\"4\">ill</subfield></datafield>"))))

(deftest lido-roles-conflict-within-one-event-only
  (let [actor (fn [uri term] (str "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>Martin, Jean"
                                  "</lido:appellationValue></lido:nameActorSet></lido:actor><lido:roleActor><lido:conceptID lido:type=\"URI\">" uri
                                  "</lido:conceptID><lido:term xml:lang=\"en\">" term "</lido:term></lido:roleActor></lido:actorInRole></lido:eventActor>"))
        event (fn [type & as] (str "<lido:eventSet><lido:event><lido:eventType><lido:conceptID>" type "</lido:conceptID></lido:eventType>"
                                   (apply str as) "</lido:event></lido:eventSet>"))
        lido  (fn [id & evs] (first (:records (api/pivot :lido {} (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>" id "</lido:lidoRecID><lido:descriptiveMetadata>"
                                                                       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Bronze</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
                                                                       "<lido:eventWrap>" (apply str evs) "</lido:eventWrap></lido:descriptiveMetadata></lido:lido>")))))
        prod  "http://terminology.lido-schema.org/lido00007"
        acq   "http://terminology.lido-schema.org/lido00001"
        sculptor "http://vocab.getty.edu/aat/300025181"]
    (testing "two roles in one event: two actors"
      (is (empty? (mentions/same-agent-proposals (lido "L2" (event prod (actor sculptor "sculptor") (actor "http://vocab.getty.edu/aat/300025266" "founder")))))))
    (testing "two roles in two events: a proposal"
      (is (= 1 (count (mentions/same-agent-proposals (lido "L3" (event prod (actor sculptor "sculptor")) (event acq (actor "http://vocab.getty.edu/aat/300025238" "donor"))))))))))

(deftest a-floor-export-reports-two-occurrences-it-writes-as-one-name
  (let [r (dc-record "creator" "Martin, Jean" "creator" "Martin, Jean")]
    ;; (MARC 21 writes no record from Dublin Core, which states no type of
    ;; record, ADR 0081)
    (testing "Linked Art counts occurrences: two actors; DC and MODS count distinct facts: one name, and say so"
      (is (= 2 (count (creator-statements (first (linked-art/documents r))))))
      (doseq [to [:dc :mods]]
        (let [{:keys [output loss]} (api/export to [r])]
          (is (= 1 (count (re-seq #"Martin, Jean" output))) (str to))
          (is (some #(and (= :loss/ambiguity-collapsed (:code %)) (= :canon/agent (get-in % [:detail :loss/source-field]))) loss) (str to)))))
    (testing "one occurrence per name: no such loss"
      (is (not-any? #(= :loss/ambiguity-collapsed (:code %)) (:loss (api/export :dc [(dc-record "creator" "Martin, Jean")])))))))
