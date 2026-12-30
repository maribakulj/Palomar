(ns palomar.fidelity-actors-test
  "The audit checks the actors the inference states against the floor it
   reads them from: the whole name of the agent read in the same field,
   and the kind that field states (ADR 0113)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc-field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private corporate
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">actors1</controlfield>"
       (marc-field "110" "1" " " "a" "Indiana." "b" "Department of public instruction.")
       (marc-field "245" "1" "0" "a" "Annual report")
       "</record></collection>"))

(def ^:private personal
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">actors2</controlfield>"
       (marc-field "100" "1" " " "a" "Hugo, Victor," "e" "author.")
       (marc-field "245" "1" "0" "a" "Hernani")
       "</record></collection>"))

(defn- record [src] (first (:records (convert/to-wemi :marc21 {} src))))

(defn- actor-ids [r]
  (set (keep #(when (= :crm/P14_carried_out_by (:predicate %)) (get-in % [:value :value/target])) (:assertions r))))

(defn- mutate
  "`r` with each event actor of `r` stated as a Person named `name-fn` of
   its name."
  [r name-fn]
  (let [as (actor-ids r)]
    (-> r
        (update :entities (partial mapv #(cond-> % (as (:id %)) (assoc :kind :crm/E21_Person))))
        (update :assertions (partial mapv #(cond-> %
                                             (and (as (:subject %)) (= :crm/P190_has_symbolic_content (:predicate %)))
                                             (update :value name-fn)))))))

(defn- reasons [a] (set (map :reason (:misattributed a))))

(deftest a-group-written-as-a-person-or-by-its-entry-element-is-flagged
  (let [r (record corporate)]
    (is (seq (actor-ids r)) "the fixture's body is a creation's actor")
    (doseq [to [:ntriples :linked-art]]
      (testing (name to)
        (let [a (fid/audit-record to (mutate r (constantly "Indiana.")) [] {:with-proposals? false})]
          ;; the graph also flags it, its entry element being no name of
          ;; an author since ADR 0147, as an actor no author's
          (is (= #{:actor-name :actor-class} (disj (reasons a) nil)))
          (is (= :flagged (fid/verdict a))))))))

(deftest a-person-renamed-is-flagged
  (let [r (record personal)
        a (fid/audit-record :ntriples (mutate r (constantly "Hugo")) [] {:with-proposals? false})]
    (is (contains? (reasons a) :actor-name))))

(deftest an-actor-is-stated-as-its-field-reads-it
  (doseq [[label src] [["a corporate body" corporate] ["a person" personal]]
          to [:ntriples :turtle :jsonld :crm :linked-art]]
    (testing (str label " -> " (name to))
      (let [a (fid/audit-record to (record src) [] {:with-proposals? false})]
        (is (empty? (filter :reason (:misattributed a))) (pr-str (:misattributed a)))))))

(deftest a-corporate-body-is-a-group-in-the-graph
  (let [out (:output (convert/convert {:from :marc21 :to :ntriples :source corporate}))]
    (is (str/includes? out "E74_Group"))
    (is (not (str/includes? out "E21_Person")))
    (is (str/includes? out "\"Indiana. Department of public instruction.\""))))

(defn- lido-production [type]
  (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>L-1</lido:lidoRecID>"
       "<lido:descriptiveMetadata><lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>painting</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>View</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:term>production</lido:term></lido:eventType>"
       "<lido:eventActor><lido:actorInRole><lido:actor" (when type (str " lido:type=\"" type "\"")) "><lido:nameActorSet><lido:appellationValue>Atelier Nord</lido:appellationValue></lido:nameActorSet></lido:actor>"
       "<lido:roleActor><lido:term>painter</lido:term></lido:roleActor></lido:actorInRole></lido:eventActor>"
       "</lido:event></lido:eventSet></lido:eventWrap></lido:descriptiveMetadata></lido:lido>"))

(defn- lido-record [type] (first (:records (convert/to-wemi :lido {} (lido-production type)))))

(deftest a-lido-actor-has-the-class-its-type-states
  (testing "an institution is a Group, an actor of no type an E39_Actor, a person a Person (ADR 0115)"
    (doseq [[t k] [["institution" :crm/E74_Group] [nil :crm/E39_Actor] ["constituent" :crm/E39_Actor] ["person" :crm/E21_Person]]]
      (let [r (lido-record t)]
        (is (= #{k} (set (keep #(when ((actor-ids r) (:id %)) (:kind %)) (:entities r)))) (str t))
        (is (empty? (filter :reason (:misattributed (fid/audit-record :ntriples r [] {:with-proposals? false})))) (str t)))))
  (testing "a Group or an actor of no type stated as a Person is flagged"
    (doseq [t ["institution" nil]]
      (let [a (fid/audit-record :ntriples (mutate (lido-record t) identity) [] {:with-proposals? false})]
        (is (= #{:actor-class} (reasons a)) (str t))
        (is (= :flagged (fid/verdict a)))))))
