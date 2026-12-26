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
