(ns palomar.reimport-test
  "A curator's decisions carried onto a record's re-import (ADR 0067): each
   decision is about a claim, and a claim is found again by its fingerprint
   (the record, the content of the local agent's occurrence, the predicate,
   the target), never by the local agent's ordinal. Found once, the
   decision is re-anchored on it; found never or twice, it is reported."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.api :as api]
            [palomar.cli :as cli]
            [palomar.curate :as curate]
            [palomar.identity :as identity]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.reconcile :as reconcile]
            [palomar.reimport :as reimport]))

(defn- df [tag ind1 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc21
  "A MARC21 record `id` with a title and `fields`, through the whole pipeline."
  [id title & fields]
  (first (:records (api/pivot :marc21 {}
                              (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                                   "<leader>00000nam a2200000 a 4500</leader>"
                                   "<controlfield tag=\"001\">" id "</controlfield>"
                                   (df "245" "1" "a" title)
                                   (apply str fields) "</record></collection>")))))

(def ^:private fils "https://isni.org/isni/0000000121358464")

(defn- reconciled
  "`r` with every occurrence of `name` aligned to `iri`, each on its own
   local agent, pending."
  [r name iri]
  (let [ms (filter #(= name (:name %)) (mentions/mentions r))]
    (first (reconcile/align-agents [r] (for [m ms]
                                         {:name name :authority-id iri :authority-label name :score 1.0 :certifiable? true
                                          :status :proposed :decision :propose :match-weight 12.0
                                          :mention {:id (:id m) :record (:id r)}})))))

(defn- claims [r] (filterv #(= identity/authority-match (:predicate %)) (:assertions r)))

(defn- claim-of
  "The claim of `r` whose local agent's occurrence is in field `field` with
   relators `rel`."
  [r field rel]
  (let [m (first (filter #(and (= field (get-in % [:source :field])) (= rel (vec (:relators %)))) (mentions/mentions r)))]
    (first (filter #(= (:local m) (:subject %)) (claims r)))))

(defn- accepted
  "`r`, its claim of field `field` with relators `rel` accepted by a curator."
  [r field rel]
  (:record (curate/decide-one r (claim-of r field rel) :accept "the title page names him" {:by "curator"})))

(def ^:private v1
  "A record that gives \"Martin, Jean\" once, an illustrator in a 700, its
   claim to the son's ISNI accepted by a curator."
  (delay (accepted (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                               "Martin, Jean" fils)
                   "700" ["ill"])))

(deftest scenario-b-a-field-of-the-same-name-inserted-before-the-first-7xx
  (let [v2  (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "aut")
                                (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                        "Martin, Jean" fils)
        old (claim-of @v1 "700" ["ill"])]
    (testing "the setting: the name is now given twice, so the accepted claim's local agent is orphaned (ADR 0063)"
      (is (nil? (model/assertion-by-id v2 (model/assertion-id old))))
      (is (= 2 (count (claims v2))))
      (is (every? model/pending? (claims v2))))
    (let [{:keys [record report]} (reimport/carry @v1 v2)
          new                     (claim-of record "700" ["ill"])]
      (testing "the decision is re-anchored on the one claim of the same occurrence content"
        (is (= [:reanchored] (map :outcome report)))
        (is (= (model/assertion-id new) (:to (first report))))
        (is (= :accepted (:status new)))
        (is (= [(model/assertion-id new)]
               (map :about (filter #(= curate/decision-predicate (:predicate %)) (:annotations record))))))
      (testing "the re-anchoring is itself recorded, from the old claim"
        (is (= [(model/assertion-id old)]
               (for [a (:annotations record) :when (= reimport/reanchor-predicate (:predicate a))]
                 (get-in a [:value :value/fields :from])))))
      (testing "the decision keeps what makes it a curator's: signed, one claim at a time"
        (is (= {:by "curator" :curated true}
               (select-keys (get-in (first (model/annotations-of record new)) [:value :value/fields]) [:by :curated]))))
      (testing "the inserted occurrence's claim is no one's decision: pending"
        (is (model/pending? (claim-of record "700" ["aut"])))))))

(deftest a-homonym-added-after-curation
  (testing "with another content (other dates), the curated occurrence is still one claim: re-anchored"
    (let [v2 (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill")
                                 (df "700" "1" "a" "Martin, Jean" "d" "1900-1980" "4" "ill"))
                         "Martin, Jean" fils)
          {:keys [record report]} (reimport/carry @v1 v2)]
      (is (= [:reanchored] (map :outcome report)))
      (is (= :accepted (:status (first (filter model/in-force? (claims record))))))
      (is (= 1 (count (filter model/in-force? (claims record)))))))
  (testing "with the very same content, two claims answer the fingerprint: reported, none decided"
    (let [v2 (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill")
                                 (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                         "Martin, Jean" fils)
          {:keys [record report]} (reimport/carry @v1 v2)]
      (is (= [[:orphaned :several-claims]] (map (juxt :outcome :reason) report)))
      (is (every? model/pending? (claims record)))
      (is (= 2 (count (:candidates (first report)))))
      (testing "the decision is kept, about the old claim, and the record says why it is not applied"
        (is (= [(model/assertion-id (claim-of @v1 "700" ["ill"]))]
               (map :about (model/orphan-annotations record))))
        (is (= [:several-claims]
               (for [d (:diagnostics record) :when (= reimport/orphan-code (:code d))] (get-in d [:detail :reason]))))))))

(deftest a-corrected-record
  (testing "another field corrected (the title): the claim is the same, its decision kept"
    (let [v2 (reconciled (marc21 "e2a" "Livre corrigé" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                         "Martin, Jean" fils)
          {:keys [record report]} (reimport/carry @v1 v2)]
      (is (= [:kept] (map :outcome report)))
      (is (= :accepted (:status (first (claims record)))))))
  (testing "dates added to a name given once: its local agent keeps its id (ADR 0063), the decision is kept"
    (let [v2 (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "d" "1902-1975" "4" "ill"))
                         "Martin, Jean" fils)
          {:keys [report]} (reimport/carry @v1 v2)]
      (is (= [:kept] (map :outcome report)))))
  (testing "the occurrence's name corrected: no claim answers, the decision is reported"
    (let [v2 (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jehan" "4" "ill"))
                         "Martin, Jehan" fils)
          {:keys [record report]} (reimport/carry @v1 v2)]
      (is (= [[:orphaned :no-claim]] (map (juxt :outcome :reason) report)))
      (is (every? model/pending? (claims record)))
      (is (= 1 (count (filter #(= reimport/orphan-code (:code %)) (:diagnostics record))))))))

(deftest a-same-agent-decision-is-carried-by-both-occurrences
  (let [two  (fn [& extra] (apply marc21 "e2b" "Livre" (concat extra [(df "100" "1" "a" "Martin, Jean") (df "700" "1" "a" "Martin, Jean" "4" "ill")])))
        [r1] (reconcile/propose-same-agents [(two)])
        c1   (first (filter #(= identity/same-agent (:predicate %)) (:assertions r1)))
        cur  (:record (curate/decide-one r1 c1 :reject "father and son" {:by "curator"}))
        [r2] (reconcile/propose-same-agents [(two (df "650" " " "a" "Peinture"))])
        {:keys [record report]} (reimport/carry cur r2)]
    (is (= [:kept] (map :outcome report)))
    (is (= :rejected (:status (first (filter #(= identity/same-agent (:predicate %)) (:assertions record))))))))

(deftest an-unchanged-re-import-gets-every-decision-back
  (let [v2 (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                       "Martin, Jean" fils)
        {:keys [record report]} (reimport/carry @v1 v2)]
    (is (= [:kept] (map :outcome report)))
    (is (= (:assertions @v1) (:assertions record)))
    (is (= (:annotations @v1) (:annotations record)))))

(deftest the-cli-and-the-api-carry-a-document
  (let [dir (doto (java.io.File. (System/getProperty "java.io.tmpdir") (str "palomar-e2-" (System/nanoTime))) .mkdirs)
        old (java.io.File. dir "curated.edn")
        new (java.io.File. dir "reimport.edn")
        v2  (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "aut")
                                (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                        "Martin, Jean" fils)
        v3  (reconciled (marc21 "e2a" "Livre" (df "100" "1" "a" "Hugo, Victor") (df "700" "1" "a" "Martin, Jean" "4" "ill")
                                (df "700" "1" "a" "Martin, Jean" "4" "ill"))
                        "Martin, Jean" fils)]
    (spit old (api/->edn [@v1]))
    (spit new (api/->edn [v2]))
    (testing "the API is the function"
      (is (= (reimport/carry-records [@v1] [v2]) (api/carry-decisions [@v1] [v2]))))
    (testing "the CLI writes the re-import with the decision re-anchored, and counts"
      (let [{:keys [exit out err]} (cli/run ["carry-decisions" (str old) (str new)])]
        (is (= 0 exit))
        (is (= :accepted (:status (claim-of (first (api/read-edn out)) "700" ["ill"]))))
        (is (re-find #"1 re-anchored" err))))
    (testing "exit 1 when a decision is not applied"
      (spit new (api/->edn [v3]))
      (is (= 1 (:exit (cli/run ["carry-decisions" (str old) (str new)])))))
    (testing "two files, no more, no fewer"
      (is (= 2 (:exit (cli/run ["carry-decisions" (str old)])))))))

(deftest a-record-absent-from-the-re-import-reports-its-decisions
  ;; a re-import that no longer holds a curated record must say what is lost
  ;; (review of 2026-12-20)
  (let [other (marc21 "z9" "Autre livre" (df "100" "1" "a" "Sand, George"))
        {:keys [records report]} (reimport/carry-records [@v1] [other])]
    (testing "the re-import's records are as they are"
      (is (= [other] records)))
    (testing "each decision of the absent record is reported, not applied"
      (is (seq report))
      (is (every? #(and (= :orphaned (:outcome %)) (= :record-absent (:reason %)) (= (:id @v1) (:record %))) report))
      (is (= (set (map :about (:annotations @v1))) (set (map :about report)))))
    (testing "the CLI exits 1"
      (let [dir (doto (java.io.File. (System/getProperty "java.io.tmpdir") (str "palomar-absent-" (System/nanoTime))) .mkdirs)
            old (java.io.File. dir "curated.edn")
            new (java.io.File. dir "reimport.edn")]
        (spit old (api/->edn [@v1]))
        (spit new (api/->edn [other]))
        (is (= 1 (:exit (cli/run ["carry-decisions" (str old) (str new)]))))))))
