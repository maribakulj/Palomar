(ns palomar.rejected-attribution-test
  "An attribution the source rejects, gives as one alternative, or bases on a
   note is read as it says (ADR 0140)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.plugins.lido :as lido]))

(defn- record
  "A drawing whose production names `actor`, a draughtsman, with attribution
   qualifier `q`."
  [actor q]
  (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>R-1</lido:lidoRecID>"
       "<lido:descriptiveMetadata xml:lang=\"de\">"
       "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>Zeichnung</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Studie</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:term>Production</lido:term></lido:eventType>"
       "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>" actor
       "</lido:appellationValue></lido:nameActorSet></lido:actor>"
       "<lido:roleActor><lido:term>Zeichner</lido:term></lido:roleActor>"
       "<lido:attributionQualifierActor>" q "</lido:attributionQualifierActor>"
       "</lido:actorInRole></lido:eventActor></lido:event></lido:eventSet></lido:eventWrap>"
       "</lido:descriptiveMetadata></lido:lido>"))

(defn- out [to xml] (:output (convert/convert {:from :lido :to to :source xml})))

(deftest a-rejected-attribution-names-no-maker
  (testing "the qualifiers of the Städel's records that reject an attribution"
    (doseq [q ["nach schriftlicher Mitteilung UND abgelehnt" "by written note AND declined"
               "nach Passepartoutnotiz und abgelehnt" "by note on mount and declined"
               "nach Literatur und abgelehnt" "by literature and declined" "abgelehnt" "rejected"]]
      (is (= :former (lido/attribution q)) q)))
  (testing "in every target, the rejected hand is no creator"
    (let [xml (record "Rembrandt Harmensz. van Rijn" "nach schriftlicher Mitteilung UND abgelehnt")]
      (is (not (str/includes? (out :dc xml) "<dc:creator>Rembrandt")))
      (is (not (re-find #"P14_carried_out_by" (out :ntriples xml))))
      (is (not (str/includes? (out :linked-art xml) "carried_out_by"))))))

(deftest an-alternative-attribution-is-uncertain
  (doseq [q ["alternativ" "alternatively" "alternativ und fraglich"]]
    (is (= :uncertain (lido/attribution q)) q))
  (let [xml (record "Drost, Willem" "alternativ")]
    (is (not (str/includes? (out :dc xml) "<dc:creator>Drost")) "a proposed maker is no stated one")))

(deftest an-attribution-by-a-note-is-the-roles-to-decide
  (testing "nach, of a source, says where the attribution comes from, not whose work it follows"
    (doseq [q ["nach Passepartoutnotiz" "nach schriftlicher Mitteilung" "nach Literatur" "nach Aufschrift"
               "by note on mount" "by written note" "by literature"]]
      (is (nil? (lido/attribution q)) q))
    (is (= :uncertain (lido/attribution "nach Passepartoutnotiz und fraglich")))
    (is (= :influence (lido/attribution "nach Maerten de Vos")) "after an artist is still an influence")
    (is (= :influence (lido/attribution "Kopie nach"))))
  (testing "the draughtsman a note on the mount names made the drawing, and influenced nothing"
    (let [nt (out :ntriples (record "Gelder, Arent de" "nach Passepartoutnotiz"))]
      (is (re-find #"P14_carried_out_by" nt))
      (is (not (re-find #"P15_was_influenced_by" nt))))))

(deftest a-succession-is-a-related-hand
  (is (= :related (lido/attribution "succession")))
  (is (= :related (lido/attribution "Nachfolge"))))

(defn- record-twice
  "A drawing whose production names one authority's actor twice: with
   attribution qualifier `q1` (none when nil), then with `q2`."
  [q1 q2]
  (let [air (fn [q] (str "<lido:actorInRole><lido:actor lido:type=\"person\">"
                         "<lido:actorID lido:type=\"uri\">http://vocab.getty.edu/ulan/500015886</lido:actorID>"
                         "<lido:nameActorSet><lido:appellationValue>Francis Harwood</lido:appellationValue></lido:nameActorSet></lido:actor>"
                         "<lido:roleActor><lido:term>sculptor</lido:term></lido:roleActor>"
                         (when q (str "<lido:attributionQualifierActor>" q "</lido:attributionQualifierActor>"))
                         "</lido:actorInRole>"))]
    (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>R-2</lido:lidoRecID>"
         "<lido:descriptiveMetadata xml:lang=\"en\">"
         "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>sculpture</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
         "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Bust</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
         "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:term>Production</lido:term></lido:eventType>"
         "<lido:eventActor>" (air q1) "</lido:eventActor><lido:eventActor>" (air q2) "</lido:eventActor>"
         "</lido:event></lido:eventSet></lido:eventWrap>"
         "</lido:descriptiveMetadata></lido:lido>")))

(deftest a-maker-formerly-attributed-too-is-still-the-maker
  (testing "a record that names its maker, and also records that the work was formerly attributed to that maker (YCBA, the Städel): the former attribution takes the stated one out of force in no target (ADR 0146)"
    (let [xml (record-twice nil "Formerly attributed to")]
      (is (re-find #"P14_carried_out_by" (out :ntriples xml)))
      (is (str/includes? (out :linked-art xml) "carried_out_by"))
      (is (str/includes? (out :dc xml) "<dc:creator>Francis Harwood"))
      (is (not (str/includes? (out :linked-art xml) "\"part\"")) "the former attribution is no part of the production"))
    (let [xml (record-twice "Formerly attributed to" nil)]
      (is (re-find #"P14_carried_out_by" (out :ntriples xml)) "in either order")))
  (testing "a former attribution alone still names no maker"
    (let [xml (record-twice "Formerly attributed to" "Formerly attributed to Studio of")]
      (is (not (re-find #"P14_carried_out_by" (out :ntriples xml))))
      (is (not (str/includes? (out :linked-art xml) "carried_out_by"))))))
