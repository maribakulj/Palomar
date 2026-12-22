(ns palomar.iconography.descriptions-test
  "A record's subjects said in another vocabulary, on a museum object (LIDO,
   Städel) and on a bibliographic record (MARC21), to the exports."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.curate :as curate]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fidelity]
            [palomar.iconography.descriptions :as desc]
            [palomar.iconography.schemes :as schemes]
            [palomar.inferences :as inferences]
            [palomar.ir :as ir]
            [palomar.model :as model]))

(def ^:private object
  (delay (first (:records (convert/to-wemi :lido {} (slurp "test/fixtures/documentary/lido/staedel-lido-wrap.xml"))))))

(def ^:private pearl "https://iconclass.org/41D26611")
(def ^:private earrings "https://iconclass.org/41D2663")
(def ^:private mourning "https://iconclass.org/42E411")
(defn- aat [n] (str "http://vocab.getty.edu/aat/" n))

(def ^:private by-hand {:justification "semapv:ManualMappingCuration" :set "https://example.org/ic-aat"})
(def ^:private table
  "Mappings made for this test: their ids are not claimed to be the AAT's own."
  [(merge by-hand {:row 1 :subject pearl :relation :exact :object (aat 1) :object-label "pearl necklaces" :confidence 0.9})
   (merge by-hand {:row 2 :subject earrings :relation :broad :object (aat 2) :object-label "jewelry"})
   (merge by-hand {:row 3 :subject mourning :relation :exact :object (aat 3) :object-label "widow weeds" :justification "semapv:LexicalMatching"})])

(def ^:private ctx (delay (desc/context table {:from-id :iconclass :to-id :aat :lang "en"})))
(def ^:private done (delay (desc/translate-record @ctx @object)))

(defn- entry [iri] (first (filter #(= iri (:concept %)) (:report @done))))
(defn- depicted [r iri]
  (let [n (:id (first (filter #(= iri (:iri %)) (:entities r))))]
    (first (filter #(and (= :crm/P62_depicts (:predicate %)) (= n (get-in % [:value :value/target]))) (:assertions r)))))

(deftest a-record-says-what-it-shows
  (let [ds (desc/descriptions @object)]
    (is (< 20 (count ds)))
    (is (every? :link ds) "each subject has its link of the CRM view")
    (is (= #{:depicts} (set (map :shows (filter #(some (fn [i] (= :iconclass (:scheme (schemes/identify i)))) (:iris %)) ds)))))))

(deftest a-subject-is-said-in-the-other-vocabulary
  (let [r (:record @done)]
    (is (= :exact (:outcome (entry pearl))))
    (is (= [{:object (aat 1) :label "pearl necklaces" :relation :exact :status :asserted :steps 0 :set "https://example.org/ic-aat" :row 1}]
           (:answers (entry pearl))))
    (testing "the source's own claims are all still there, unchanged"
      (is (= (:assertions @object) (vec (take (count (:assertions @object)) (:assertions r))))))
    (testing "it is depicted, as the source's subject is, by a claim that names the row it comes from"
      (let [a (depicted r (aat 1))]
        (is (= :asserted (:status a)))
        (is (= 0.9 (:confidence a)))
        (is (some #(= {:source {:uri "https://example.org/ic-aat"} :selector {:type :row :value "1"}} %) (model/evidence-of a)))
        (is (some #(= % (first (get-in a [:provenance :derivation]))) (map model/assertion-id (:assertions @object))) "derived from the source's claim")))
    (testing "an equivalence nobody decided is proposed"
      (is (= :proposed (:outcome (entry mourning))))
      (is (= :proposed (:status (depicted r (aat 3))))))
    (is (model/valid-record? r))
    (is (model/record-consistent? r))
    (is (= [] (inferences/undeclared [r])))))

(deftest what-does-not-carry-over-is-a-loss
  (let [new (filter #(= :translation (dx/loss-edge %)) (:diagnostics (:record @done)))
        by  (group-by #(get-in % [:detail :loss/value]) new)]
    (is (= [:under-specified] (map dx/loss-category (by "ear-rings"))) "said, but less precisely")
    (is (= [:dropped] (map dx/loss-category (by "mourning dress"))) "only proposed")
    (is (empty? (by "pearl; pearl necklace")))
    (testing "every subject of the source vocabulary with no exact answer is named by one"
      (doseq [{:keys [outcome label concept]} (:report @done) :when (and concept (not= :exact outcome))]
        (is (seq (by label)) label)))
    (is (= :unmapped (:outcome (entry "https://iconclass.org/61BB2%28%2B53%29"))))))

(deftest translating-again-adds-nothing
  (is (= (:record @done) (:record (desc/translate-record @ctx (:record @done))))))

(deftest a-curators-decision-is-kept
  (let [r (:record (curate/curate-record (:record @done) curate/reject-all))]
    (is (= :rejected (:status (depicted r (aat 3)))))
    (is (= :rejected (:status (depicted (:record (desc/translate-record @ctx r)) (aat 3)))))))

(deftest every-exporter-of-subjects-writes-it
  (let [r   (:record @done)
        out (fn [to] (:output (convert/export-records to [r])))]
    (is (str/includes? (out :ntriples) (str "P62_depicts> <" (aat 1) ">")))
    (is (not (str/includes? (out :ntriples) (str "> <" (aat 3) ">"))) "nothing links to a proposal in what states facts")
    (is (not (str/includes? (out :ntriples) "widow weeds")) "nor names it")
    (is (str/includes? (:output (convert/export-records :trig [r])) (str "<" (aat 3) ">")) "and kept, with its status, by a dataset")
    (let [docs (map json/read-str (str/split-lines (out :linked-art)))
          rep  (set (map #(get % "id") (mapcat #(get % "represents") docs)))]
      (is (contains? rep (aat 1)) "the visual item represents it")
      (is (not (contains? rep (aat 3)))))
    (is (= 1 (count (re-seq #"pearl necklaces" (out :marc21-object)))))
    (is (str/includes? (out :prov) "https://example.org/ic-aat") "the provenance names the mapping set")
    (testing "the pivot keeps all of it"
      (is (= (ir/->edn [r]) (ir/->edn (ir/read-records (ir/->edn [r]))))))))

(deftest an-accepted-translation-is-depicted-in-linked-art
  (let [r   (:record (curate/curate-record (:record @done) curate/accept-all))
        ids (fn [k] (set (mapcat #(map (fn [x] (get x "id")) (get % k)) (map json/read-str (str/split-lines (:output (convert/export-records :linked-art [r])))))))]
    (is (contains? (ids "represents") (aat 3)))
    (is (not (contains? (ids "about") (aat 3))) "accepted, it is shown, as what it translates is")))

(deftest a-translated-record-is-converted-faithfully
  (doseq [to [:ntriples :linked-art :marc21-object :trig]]
    (let [audit #(fidelity/audit {:from :edn :to to :opts {} :source (ir/->edn [%])})
          before (audit @object)
          after  (audit (:record @done))]
      (is (= [:faithful :faithful] (map fidelity/verdict [before after])) (str to))
      (is (< (:checked before) (:checked after)) (str to ": what the translation says is checked too")))))

;; --- a bibliographic record ---------------------------------------------------

(def ^:private marc
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">m1</controlfield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Bestiaire</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"7\"><subfield code=\"a\">pearls</subfield><subfield code=\"2\">aat</subfield><subfield code=\"0\">http://vocab.getty.edu/aat/1</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"4\"><subfield code=\"a\">Parures</subfield></datafield></record>"))
(def ^:private book (delay (first (:records (convert/to-wemi :marc21 {} marc)))))

(deftest a-bibliographic-record-is-translated-the-same-way
  (let [ctx (desc/context [(merge by-hand {:row 1 :subject (aat 1) :relation :exact :object pearl :object-label "pearl"})]
              {:from-id :aat :to-id :iconclass :to (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en"]})})
        {:keys [record report]} (desc/translate-record ctx @book)
        out (fn [to] (:output (convert/export-records to [record])))]
    (is (= [:exact :other-vocabulary] (map :outcome report)) "a free term is of no vocabulary, and that is no loss")
    (is (= [:about] (distinct (map :shows report))))
    (is (str/includes? (out :marc21) "iconclass"))
    (is (str/includes? (out :marc21) "pearls") "beside the record's own")
    (is (str/includes? (out :ntriples) (str "P129_is_about> <" pearl ">")))
    (is (str/includes? (out :linked-art) pearl))
    (is (str/includes? (out :mods) pearl))
    (is (model/record-consistent? record))
    (is (= [] (inferences/undeclared [record])))
    (is (= record (:record (desc/translate-record ctx record))))))

(deftest a-translated-book-is-converted-faithfully
  (let [ctx (desc/context [(merge by-hand {:row 1 :subject (aat 1) :relation :exact :object pearl :object-label "pearl"})] {:from-id :aat :to-id :iconclass})
        r   (:record (desc/translate-record ctx @book))]
    (doseq [to [:marc21 :unimarc :mods :dc :linked-art :ntriples]
            :when (contains? (convert/target-formats) to)]
      (is (= :faithful (fidelity/verdict (fidelity/audit {:from :edn :to to :opts {} :source (ir/->edn [r])}))) (str to)))))

(deftest a-subject-with-no-id-is-found-by-its-label-only-when-told
  (let [scheme (schemes/read-scheme "test/fixtures/iconography/iconclass" {:langs ["en"]})
        r      (update @book :assertions (partial mapv #(if (= "Parures" (:value %)) (assoc % :value "Beasts of prey, predatory animals: LION") %)))
        table  [(merge by-hand {:row 1 :subject "https://iconclass.org/25F23%28LION%29" :relation :exact :object (aat 9)})]
        outs   (fn [opts] (map :outcome (:report (desc/translate-record (desc/context table (merge {:from-id :iconclass :to-id :aat :from scheme} opts)) r))))]
    (is (= [:already :other-vocabulary] (outs {})))
    (is (= [:already :exact] (outs {:labels? true})))))

(deftest a-translation-needs-two-vocabularies
  (is (thrown? clojure.lang.ExceptionInfo (desc/context [] {:from-id :aat :to-id :aat})))
  (is (thrown? clojure.lang.ExceptionInfo (desc/context [] {:from-id :aat}))))

;; --- small objects made for one question each ---------------------------------

(def ^:private lion "https://iconclass.org/25F23%28LION%29")

(defn- painting
  "The record of a painting by an actor `gnd`, with `subjects`: `[type? id…]`."
  [gnd & subjects]
  (let [id    (fn [tag v] (str "<lido:" tag " lido:type=\"http://terminology.lido-schema.org/lido00099\">" v "</lido:" tag ">"))
        value (fn [tag v] (str "<lido:" tag "><lido:appellationValue>" v "</lido:appellationValue></lido:" tag ">"))]
    (->> (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID lido:type=\"local\">p1</lido:lidoRecID>"
              "<lido:descriptiveMetadata xml:lang=\"en\"><lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>painting</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"
              "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet>" "<lido:appellationValue>A lion</lido:appellationValue>" "</lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
              "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:conceptID lido:type=\"URI\">http://terminology.lido-schema.org/lido00007</lido:conceptID><lido:term>Production</lido:term></lido:eventType>"
              "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"person\">" (id "actorID" gnd) (value "nameActorSet" "Rembrandt") "</lido:actor></lido:actorInRole></lido:eventActor></lido:event></lido:eventSet></lido:eventWrap>"
              "<lido:objectRelationWrap><lido:subjectWrap>"
              (str/join (for [[t & ids] subjects]
                          (str "<lido:subjectSet><lido:subject" (when t (str " lido:type=\"" t "\"")) "><lido:subjectConcept>" (str/join (map #(id "conceptID" %) ids))
                               "<lido:term>a subject</lido:term></lido:subjectConcept></lido:subject></lido:subjectSet>")))
              "</lido:subjectWrap></lido:objectRelationWrap></lido:descriptiveMetadata></lido:lido>")
         (convert/to-wemi :lido {})
         :records first)))

(def ^:private rembrandt "https://d-nb.info/gnd/11859964X")

(defn- links [r iri]
  (let [ids (set (map :id (filter #(= iri (:iri %)) (:entities r))))]
    (set (map (juxt :predicate :status) (filter #(contains? ids (get-in % [:value :value/target])) (:assertions r))))))

(defn- to [scheme rows & [opts]]
  (desc/context (map #(merge by-hand {:row 1} %) rows) (merge {:from-id :iconclass :to-id scheme} opts)))

(def ^:private lexical {:justification "semapv:LexicalMatching"})

(deftest a-rejection-holds-whatever-the-label
  (let [row  {:subject lion :relation :exact :object (aat 1)}
        once (:record (desc/translate-record (to :aat [(merge row lexical {:object-label "lions"})]) (painting rembrandt [nil lion])))
        no   (:record (curate/curate-record once curate/reject-all))]
    (is (= :rejected (:status (depicted no (aat 1)))))
    (doseq [label ["Löwe" nil]
            :let [again (:record (desc/translate-record (to :aat [(assoc row :object-label label)]) no))]]
      (is (= (:assertions no) (:assertions again)) (pr-str label))
      (is (not (str/includes? (:output (convert/export-records :marc21-object [again])) (aat 1)))))))

(deftest a-concept-is-named-by-its-label-or-not-at-all
  (let [row  {:subject lion :relation :exact :object (aat 1)}
        t    (desc/translate-record (to :aat [row]) (painting rembrandt [nil lion]))
        marc (:output (convert/export-records :marc21-object [(:record t)]))]
    (is (= "1" (:label (first (:answers (first (:report t)))))) "a report shows its number")
    (is (not-any? #(= "1" (:value %)) (:assertions (:record t))) "a record does not say it is its name")
    (is (str/includes? marc (aat 1)))
    (is (= (:assertions (:record t)) (:assertions (:record (desc/translate-record (to :aat [(assoc row :object-label "lions")]) (:record t)))))
        "translated again with a label, it is said once still")))

(deftest a-decision-is-carried-to-the-same-concept-only
  (let [r2   (update @book :assertions (partial mapv #(if (= "Parures" (:value %)) (assoc % :value "lion") %)))
        ctx  (fn [& rows] (desc/context (map #(merge by-hand lexical {:row 1} %) rows) {:from-id :aat :to-id :iconclass}))
        a    {:subject (aat 1) :relation :exact :object pearl :object-label "pearl"}
        b    {:subject (aat 1) :relation :exact :object lion :object-label "lion"}
        ids  (fn [r iri] (some #(when (and (= :canon/subject-id (:predicate %)) (= iri (:value %))) (:subject %)) (:assertions r)))
        both (:record (desc/translate-record (ctx a b) r2))
        one  (:record (desc/translate-record (ctx b) r2))]
    (is (some? (ids both lion)))
    (is (= (ids both lion) (ids one lion)) "its fragment is the same whatever else the table gives")
    (is (not= (ids both pearl) (ids one lion)))))

(deftest each-id-of-a-subject-is-translated
  (let [t (fn [& rows] (desc/translate-record (to :aat rows) (painting rembrandt [nil "https://iconclass.org/49C" lion])))]
    (is (= #{[:unmapped []] [:exact [(aat 1)]]}
           (set (map (juxt :outcome (comp (partial mapv :object) :answers)) (:report (t {:subject lion :relation :exact :object (aat 1)}))))))
    (is (= #{(aat 1) (aat 2)}
           (set (mapcat #(map :object (:answers %)) (:report (t {:subject lion :relation :exact :object (aat 1)}
                                                                {:subject "https://iconclass.org/49C" :relation :exact :object (aat 2)}))))))))

(deftest what-is-shown-and-what-is-meant-are-each-translated
  (let [ctx (to :aat [{:subject lion :relation :exact :object (aat 1) :object-label "lions"}])
        t   (desc/translate-record ctx (painting rembrandt ["interpretation" lion] ["description" lion]))]
    (is (= #{:depicts :about} (set (map :shows (:report t)))))
    (is (= #{[:crm/P62_depicts :asserted] [:crm/P129_is_about :asserted]} (links (:record t) (aat 1))))
    (is (= (:record t) (:record (desc/translate-record ctx (:record t))))))
  (testing "a concept the record states as meant is not thereby stated as shown"
    (let [t (desc/translate-record (to :aat [{:subject lion :relation :exact :object (aat 1) :object-label "lions"}])
                                   (painting rembrandt ["interpretation" (aat 1)] ["description" lion]))]
      (is (contains? (links (:record t) (aat 1)) [:crm/P62_depicts :asserted])))))

(defn- translation-losses [r]
  (filter #(= :translation (dx/loss-edge %)) (:diagnostics r)))

(deftest a-loss-is-what-the-last-translation-lost
  (let [r    (painting rembrandt [nil lion])
        row  {:subject lion :relation :exact :object (aat 1) :object-label "lions"}
        weak (:record (desc/translate-record (to :aat [(merge row lexical)]) r))
        sure (:record (desc/translate-record (to :aat [row]) weak))]
    (is (= 1 (count (translation-losses weak))))
    (is (= [] (translation-losses sure)) "what is now stated is lost no more")
    (is (= :asserted (:status (depicted sure (aat 1)))))
    (testing "another vocabulary's losses are its own"
      (let [both (:record (desc/translate-record (to :gnd []) weak))]
        (is (= 2 (count (translation-losses both))))
        (is (= 1 (count (filter #(desc/loss-towards? :gnd %) (translation-losses both)))))))))

(deftest a-proposed-link-loses-its-sure-answer
  (let [r (update (painting rembrandt [nil lion]) :assertions
                  (partial mapv #(cond-> % (= :crm/P62_depicts (:predicate %)) (assoc :status :proposed))))
        t (desc/translate-record (to :aat [{:subject lion :relation :exact :object (aat 1) :object-label "lions"}]) r)]
    (is (= [:proposed] (map :outcome (:report t))))
    (is (= 1 (count (translation-losses (:record t)))))))

(deftest a-compound-part-of-which-is-elsewhere
  (let [t (desc/translate-record (to :aat [{:subject lion :relation :exact :object {:all [(aat 1) rembrandt]}}]) (painting rembrandt [nil lion]))]
    (is (= [[:parts [(aat 1)]]] (map (juxt :outcome (comp (partial mapv :object) :answers)) (:report t))))
    (is (str/includes? (:message (first (translation-losses (:record t)))) "1 part"))))

(deftest an-iri-the-record-has-for-a-person-is-no-concept
  (let [name-of "https://iconclass.org/61B2%28REMBRANDT%29"
        t       (desc/translate-record (to :gnd [{:subject name-of :relation :exact :object rembrandt :object-label "Rembrandt"}]) (painting rembrandt [nil name-of]))
        classes (set (map :kind (filter #(= rembrandt (:iri %)) (:entities (:record t)))))]
    (is (= #{:crm/E21_Person} classes))
    (is (= #{} (set (filter (comp #{:crm/P62_depicts} first) (links (:record t) rembrandt)))))
    (is (= 1 (count (translation-losses (:record t)))) "and what is not said is a loss")
    (is (= (:record t) (:record (desc/translate-record (to :gnd [{:subject name-of :relation :exact :object rembrandt :object-label "Rembrandt"}]) (:record t)))))))
