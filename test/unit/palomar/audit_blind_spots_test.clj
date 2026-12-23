(ns palomar.audit-blind-spots-test
  "Wrong exports the mutation campaigns found the fidelity audit blind to,
   on real records (ADR 0082). Each test wraps the exporter of one target
   with the mutation, on a record of the kind the campaign missed it on, and
   the audit must flag it where it passes the honest output."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private ycba
  "The YCBA objects (OAI-PMH LIDO): titles in English, productions dated
   within one year."
  (delay (let [{:keys [records ingest]} (convert/to-wemi :oai {:metadata-prefix "lido"}
                                                         (slurp "test/fixtures/documentary/lido/ycba-oai-lido.xml"))]
           (map #(vector % ingest) records))))

(defn- verdict [to f [record ingest]]
  (fid/verdict (with-redefs [convert/exporters (update-in (var-get #'convert/exporters) [to :render]
                                                          (fn [render] (comp f render)))]
                 (fid/audit-record to record ingest))))

(defn- on-documents [f s]
  (str/join "\n" (for [l (str/split-lines s)]
                   (if (str/blank? l) l (json/write-str (f (json/read-str l)))))))

(def ^:private names-as-statements
  "The object's names moved among what is said of it."
  (partial on-documents
           (fn [d] (let [names (filter #(= "Name" (get % "type")) (get d "identified_by"))]
                     (if (and (= "HumanMadeObject" (get d "type")) (seq names))
                       (-> d (update "referred_to_by" (fnil into []) names)
                           (update "identified_by" #(vec (remove (set names) %))))
                       d)))))

(def ^:private span-reversed
  "Each time-span's two ends exchanged: it begins where it ended."
  #(-> % (str/replace "begin_of_the_begin" "\u0000") (str/replace "end_of_the_end" "begin_of_the_begin")
       (str/replace "\u0000" "end_of_the_end")))

(deftest the-honest-outputs-pass
  (doseq [r @ycba]
    (is (= :faithful (verdict :linked-art identity r)) (str (:id (first r))))))

(deftest a-name-written-as-a-statement-is-flagged
  (testing "a title whose language has no AAT term is written with no language: that loss
            says the name is written, so it accounts for no name missing, nor for one
            written as a statement"
    (doseq [r @ycba]
      (is (= :flagged (verdict :linked-art names-as-statements r)) (str (:id (first r)))))))

(deftest a-reversed-time-span-is-flagged
  (testing "a production dated within one year, written to begin on its last day and end on its first"
    (doseq [r @ycba
            :when (str/includes? (str (:output (convert/export-records :linked-art [(first r)] {}))) "begin_of_the_begin")]
      (is (= :flagged (verdict :linked-art span-reversed r)) (str (:id (first r)))))))

(def ^:private maker-also-about
  "The production's first actor written as what the object is about too."
  (partial on-documents
           (fn [d] (if-let [a (first (get-in d ["produced_by" "carried_out_by"]))]
                     (update d "about" (fnil conj []) a)
                     d))))

(def ^:private makers-as-influences
  "The production's actors, its parts' too, written as influences."
  (partial on-documents
           (fn [d] (if-let [p (get d "produced_by")]
                     (let [move (fn [e] (if-let [a (get e "carried_out_by")]
                                          (-> e (update "influenced_by" (fnil into []) a) (dissoc "carried_out_by"))
                                          e))]
                       (assoc d "produced_by" (cond-> (move p) (get p "part") (update "part" #(mapv move %)))))
                     d))))

(def ^:private maker-and-participant
  "A LIDO print whose artist is also named, a second time, as its publisher:
   the second occurrence only takes part, and a loss names it."
  (delay
    (let [r     (convert/to-wemi :lido {:validate? false}
                                 (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID lido:type=\"local\">o1</lido:lidoRecID>"
                                      "<lido:descriptiveMetadata xml:lang=\"en\"><lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType>"
                                      "<lido:conceptID lido:type=\"uri\">http://vocab.getty.edu/aat/300041273</lido:conceptID><lido:term>Print</lido:term>"
                                      "</lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
                                      "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>A cottage</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
                                      "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:conceptID lido:type=\"uri\">http://terminology.lido-schema.org/lido00007</lido:conceptID><lido:term>Production</lido:term></lido:eventType>"
                                      "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>Watson, John</lido:appellationValue></lido:nameActorSet></lido:actor>"
                                      "<lido:roleActor><lido:term>Artist</lido:term></lido:roleActor></lido:actorInRole></lido:eventActor>"
                                      "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\"><lido:nameActorSet><lido:appellationValue>Watson, John</lido:appellationValue></lido:nameActorSet></lido:actor>"
                                      "<lido:roleActor><lido:term>Artist</lido:term></lido:roleActor><lido:attributionQualifierActor>Published by</lido:attributionQualifierActor></lido:actorInRole></lido:eventActor>"
                                      "</lido:event></lido:eventSet></lido:eventWrap></lido:descriptiveMetadata></lido:lido>"))]
      [(first (:records r)) (:ingest r)])))

(deftest a-loss-of-another-occurrence-accounts-for-no-maker
  (let [r @maker-and-participant]
    (is (some #(= "Watson, John" (get-in % [:detail :loss/value :name]))
              (:loss (convert/export-records :linked-art [(first r)] {})))
        "a loss names the participant")
    (is (= :faithful (verdict :linked-art identity r)))
    (testing "a loss says a value is not written, never where else: the maker is no subject"
      (is (= :flagged (verdict :linked-art maker-also-about r))))
    (testing "the participant's loss does not account for the maker: he carried it out"
      (is (= :flagged (verdict :linked-art makers-as-influences r))))))
