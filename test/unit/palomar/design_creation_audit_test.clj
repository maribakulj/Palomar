(ns palomar.design-creation-audit-test
  "Who created a design is checked against the source's designing event, not
   against the work's authors (ADR 0142)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- actor [name role]
  (str "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>" name
       "</lido:appellationValue></lido:nameActorSet></lido:actor><lido:roleActor><lido:term>" role "</lido:term></lido:roleActor>"
       "</lido:actorInRole></lido:eventActor>"))

(def ^:private copy
  "A drawing Ramboux made after a design Cimabue invented, commissioned by
   a patron: the Städel's way of saying so."
  (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>C-1</lido:lidoRecID>"
       "<lido:descriptiveMetadata xml:lang=\"de\">"
       "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>Zeichnung</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Madonna</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap>"
       "<lido:eventSet><lido:event><lido:eventType><lido:conceptID>http://terminology.lido-schema.org/eventType/production</lido:conceptID><lido:term>Production</lido:term></lido:eventType>"
       (actor "Ramboux, Johann Anton" "Zeichner") "</lido:event></lido:eventSet>"
       "<lido:eventSet><lido:event><lido:eventType><lido:conceptID>http://terminology.lido-schema.org/eventType/designing</lido:conceptID><lido:term>Designing</lido:term></lido:eventType>"
       (actor "Cimabue" "Erfinder") (actor "Medici, Lorenzo" "Auftraggeber") "</lido:event></lido:eventSet>"
       "</lido:eventWrap></lido:descriptiveMetadata></lido:lido>"))

(defn- audit [to f]
  (let [{:keys [records ingest]} (convert/to-wemi :lido {} copy)]
    (with-redefs [convert/exporters (update-in (var-get #'convert/exporters) [to :render] (fn [render] (comp f render)))]
      (fid/audit-record to (first records) ingest))))

(deftest the-inventor-of-a-design-created-it
  (doseq [to [:crm :crm-only :ntriples]]
    (let [nt (:output (convert/convert {:from :lido :to :ntriples :source copy}))
          a  (audit to identity)]
      (is (str/includes? nt "E29_Design_or_Procedure"))
      (is (empty? (:misattributed a)) (str to ": Cimabue carried out the designing"))
      (is (= :faithful (fid/verdict a)) (str to)))))

(deftest who-only-commissioned-the-design-did-not-create-it
  (testing "the patron written as the designing's actor is flagged"
    (let [a (audit :ntriples #(str/replace % "P11_had_participant" "P14_carried_out_by"))]
      (is (some #(str/includes? (:value %) "Medici") (:misattributed a)))
      (is (= :flagged (fid/verdict a))))))
