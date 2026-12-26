(ns palomar.linked-art-dates-test
  "A LIDO date to the month is a Linked Art time-span of that month; a date
   Linked Art cannot write is declared lost; and every time-span written is
   audited, an acquisition's too (ADR 0141)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- event [type [earliest latest]]
  (str "<lido:eventSet><lido:event><lido:eventType><lido:term>" type "</lido:term></lido:eventType>"
       (when (= "Production" type)
         (str "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>Thoma, Hans"
              "</lido:appellationValue></lido:nameActorSet></lido:actor><lido:roleActor><lido:term>Maler</lido:term></lido:roleActor>"
              "</lido:actorInRole></lido:eventActor>"))
       "<lido:eventDate><lido:displayDate>" earliest "</lido:displayDate><lido:date>"
       (when earliest (str "<lido:earliestDate>" earliest "</lido:earliestDate>"))
       (when latest (str "<lido:latestDate>" latest "</lido:latestDate>"))
       "</lido:date></lido:eventDate></lido:event></lido:eventSet>"))

(defn- record
  "A painting with a production dated `prod` and, given `acq`, an
   acquisition so dated: each `[earliest latest]`."
  [prod & [acq]]
  (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>D-1</lido:lidoRecID>"
       "<lido:descriptiveMetadata xml:lang=\"de\">"
       "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>Gemälde</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Landschaft</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap>" (event "Production" prod) (when acq (event "Erwerbung" acq)) "</lido:eventWrap>"
       "</lido:descriptiveMetadata></lido:lido>"))

(defn- object [xml]
  (some #(when (= "HumanMadeObject" (get % "type")) %)
        (map json/read-str (remove str/blank? (str/split-lines (:output (convert/convert {:from :lido :to :linked-art :source xml})))))))

(defn- span [xml] (get-in (object xml) ["produced_by" "timespan"]))

(deftest a-month-is-a-time-span-of-that-month
  (is (= ["1890-06-01T00:00:00Z" "1890-06-30T23:59:59Z"]
         ((juxt #(get % "begin_of_the_begin") #(get % "end_of_the_end")) (span (record ["1890-06" "1890-06"])))))
  (is (= "1900-02-28T23:59:59Z" (get (span (record ["1900-02" "1900-02"])) "end_of_the_end")) "1900 is no leap year")
  (is (= "2000-02-29T23:59:59Z" (get (span (record ["2000-02" "2000-02"])) "end_of_the_end")))
  (is (= "1848-09-01T00:00:00Z" (get (span (record ["1848-09" "1850"])) "begin_of_the_begin")))
  (testing "the audit finds the month where the record states it"
    (is (empty? (:unaccounted (fid/audit {:from :lido :to :linked-art :source (record ["1890-06" "1890-06"])}))))))

(deftest a-date-linked-art-cannot-write-is-declared-lost
  (doseq [bad ["316 v" "1890-13" "1890-02-30" "ca. 1890"]]
    (let [xml (record [bad "1900"])
          loss (:loss (convert/export-records :linked-art (:records (convert/to-wemi :lido {} xml)) {}))]
      (is (nil? (get (span xml) "begin_of_the_begin")) bad)
      (is (= "1900-12-31T23:59:59Z" (get (span xml) "end_of_the_end")) bad)
      (is (some #(and (= :lido/event (get-in % [:detail :loss/source-field]))
                      (str/includes? (str (:message %)) (pr-str bad)))
                loss)
          (str bad ": its bound is declared lost")))))

(defn- verdict [f xml]
  (let [{:keys [records ingest]} (convert/to-wemi :lido {} xml)]
    (fid/verdict (with-redefs [convert/exporters (update-in (var-get #'convert/exporters) [:linked-art :render]
                                                            (fn [render] (comp f render)))]
                   (fid/audit-record :linked-art (first records) ingest)))))

(defn- on-acquisitions [f s]
  (str/join "\n" (for [l (str/split-lines s)]
                   (if (str/blank? l)
                     l
                     (json/write-str (let [d (json/read-str l)]
                                       (cond-> d (get d "changed_ownership_through")
                                               (update "changed_ownership_through" #(mapv f %)))))))))

(deftest an-acquisition-time-span-is-audited
  (let [xml (record ["1890" "1890"] ["1977" "1977"])]
    (is (= :faithful (verdict identity xml)))
    (testing "its two ends exchanged"
      (is (= :flagged (verdict (partial on-acquisitions
                                        (fn [a] (update a "timespan" #(-> %
                                                                          (assoc "begin_of_the_begin" (get % "end_of_the_end"))
                                                                          (assoc "end_of_the_end" (get % "begin_of_the_begin"))))))
                               xml))))
    (testing "another year"
      (is (= :flagged (verdict (partial on-acquisitions
                                        (fn [a] (update a "timespan" #(assoc % "begin_of_the_begin" "1960-01-01T00:00:00Z"
                                                                             "end_of_the_end" "1960-12-31T23:59:59Z"))))
                               xml))))))

(deftest a-span-the-source-writes-reversed-is-written-so
  (testing "the Städel's 17 September to 17 August 1878: its ends exchanged in the output are flagged"
    (let [xml (record ["1878-09-17" "1878-08-17"])
          swap (fn [s] (-> s (str/replace "begin_of_the_begin" "\u0000") (str/replace "end_of_the_end" "begin_of_the_begin")
                           (str/replace "\u0000" "end_of_the_end")))]
      (is (= :faithful (verdict identity xml)))
      (is (= :flagged (verdict swap xml)))))
  (testing "two ends exchanged within one year"
    (let [xml (record ["1890-03" "1890-05"])]
      (is (= :flagged (verdict #(str/replace % "1890-03-01T00:00:00Z" "1890-04-01T00:00:00Z") xml))))))
