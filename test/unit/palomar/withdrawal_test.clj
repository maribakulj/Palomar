(ns palomar.withdrawal-test
  "What a claim taken out of force leaves behind (ADR 0201 to 0204): nothing
   derived from it, and nothing on a fragment only it linked, is a fact of any
   output, whatever the decision and whatever the source format."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.api :as api]
            [palomar.cli :as cli]
            [palomar.curate :as curate]
            [palomar.input :as input]
            [palomar.model :as model]
            [palomar.reimport :as reimport]))

(def ^:private docs "test/fixtures/documentary/")

(defn- record-of [from path]
  (-> (api/pivot from (if (#{:mods :dc} from) {:record-id :doc/one} {})
                 ;; without the life of the author, which names the book too
                 (str/replace (input/text (io/file docs path)) #"(?s)<mxc:datafield tag=\"890\".*?</mxc:datafield>" ""))
      :records first))

(def ^:private records
  (delay {:marc21    (record-of :marc21 "marc21/marcxml/loc_collection.xml")
          :intermarc (record-of :intermarc "intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml")
          :unimarc   (record-of :unimarc "unimarc/sru/bnf-sru-hugo-unimarc.xml")
          :lido      (record-of :lido "lido/staedel-lido-wrap.xml")
          :mods      (record-of :mods "mods/loc_mods_book.xml")
          :dc        (record-of :dc "dublin-core/w3c_dc_example1.xml")
          :iiif      (record-of :iiif "iiif/manifest_book_simple.json")}))

(defn- facts
  "What target `to` states of `r`: for a dataset, its facts graph."
  [to r]
  (let [out (:output (api/export to [r]))]
    (if (= :nquads to)
      (str/join "\n" (filter #(str/includes? % "graph:facts>") (str/split-lines out)))
      out)))

(defn- targets [from]
  (case from
    :lido [:ntriples :crm-only :linked-art :nquads :dc :marc21-object]
    :mods [:ntriples :crm-only :linked-art :nquads :dc :mods]
    [:ntriples :crm-only :linked-art :nquads :dc :mods :marc21]))

(defn- title-of [r]
  (first (filter #(and (= :canon/title (:predicate %)) (string? (:value %)) (model/in-force? %)) (:assertions r))))

(defn- link-of
  "The link of `r` to the fragment of its first value of predicate `p`."
  [r p]
  (first (filter #(and (= p (:predicate %)) (= (:id r) (:subject %)) (model/reference-value? (:value %))) (:assertions r))))

(defn- name-on [r link]
  (:value (first (filter #(and (= (get-in link [:value :value/target]) (:subject %)) (= (:predicate link) (:predicate %)) (string? (:value %)))
                         (:assertions r)))))

(def ^:private rdf-targets [:ntriples :crm-only :linked-art :nquads])

(deftest a-superseded-title-is-corrected-in-every-output
  (doseq [[from r] @records
          :let [old (title-of r)
                {r2 :record ts :transitions} (api/supersede r old (assoc old :value "Zzz corrected") "misread" {:by "me"})]]
    (testing from
      (is (model/valid-record? r2))
      (is (model/one-claim-per-fact? (update r2 :assertions (partial remove #(zero? (model/stage %))))))
      (is (= :superseded (:to (first ts))))
      (doseq [to (targets from) :let [out (facts to r2)]]
        (is (not (str/includes? out (:value old))) (str to " states the superseded title"))
        ;; Linked Art and marc21-object write an object's native title: it is
        ;; withheld, and corrected by superseding it (the next test)
        (when (and (some #{to} rdf-targets) (not= [:lido :linked-art] [from to]))
          (is (str/includes? out "Zzz corrected") (str to " states the correction"))))
      (testing "the same record read back from its IR says the same"
        (is (= (facts :ntriples r2) (facts :ntriples (first (api/read-edn (api/->edn [r2]))))))))))

;; an agent's name, a subject's heading and a date are stated by a projection
;; on a node of its own, citing the field, the event or the floor's fragment
(deftest a-superseded-value-is-in-no-rdf-output
  (doseq [[from r] (dissoc @records :iiif)
          p        [:canon/agent :canon/subject :canon/date]
          :let     [old (first (filter #(and (= p (:predicate %)) (string? (:value %)) (model/in-force? %)) (:assertions r)))]
          :when    old
          :let     [new (if (= p :canon/date) "1799" "Zzz")
                    {r2 :record still :still-stated} (api/supersede r old (assoc old :value new) "misread" {:by "me"})
                    states? (fn [out] (str/includes? out (str "\"" (:value old) "\"")))]
          :when    (not-any? #(= 1 (model/stage %)) still)
          to       [:ntriples :crm-only :linked-art :nquads]
          :let     [out (facts to r2)]]
    (testing [from p to]
      (is (not (states? out)))
      ;; LIDO's Linked Art writes the native value, here withheld; a
      ;; date's, the bounds, which are for review
      (when (and (states? (facts to r)) (not (and (= :linked-art to) (or (= :lido from) (= :canon/date p)))))
        (is (str/includes? out (str "\"" new)) "the node, and the link to it, are kept with the corrected value")))))

(deftest superseding-the-native-value-corrects-every-reading
  (let [r   (:lido @records)
        old (title-of r)
        nat (first (filter #(and (= :lido/title (:predicate %)) (= (:value old) (:value %))) (:assertions r)))
        {r2 :record still :still-stated} (api/supersede r old (assoc old :value "Zzz") "misread" {:by "me"})
        {r3 :record s3 :still-stated} (api/supersede r nat (assoc nat :value "Zzz") "misread" {:by "me"})]
    (is (= [:lido/title :lido/title-name] (sort (distinct (map :predicate still)))) "correcting the reading names the natives it leaves")
    (is (some #(= (:value old) (get-in % [:detail :loss/value])) (:loss (api/export :linked-art [r2]))))
    (is (= [:lido/title-name] (map :predicate s3)) "a structured native with the text in a field is named, not rewritten")
    (doseq [to (targets :lido) :let [out (facts to r3)]]
      (is (not (str/includes? out (:value old))) (str to))
      (is (str/includes? out "Zzz") (str to)))))

(deftest a-superseded-agent-link-takes-the-name-with-it
  (doseq [from [:marc21 :mods]
          :let [r    (@records from)
                link (link-of r :canon/agent)
                nm   (name-on r link)
                r2   (:record (api/supersede r link (assoc link :value "Zzz, Other") "another person" {:by "me"}))]]
    (testing from
      (is (string? nm))
      (doseq [to (targets from) :let [out (facts to r2)]]
        (is (not (str/includes? out nm)) (str to " states the withdrawn agent"))
        (when (#{:dc :mods :marc21} to)
          (is (str/includes? out "Zzz, Other") (str to)))))))

(deftest a-rejected-claim-takes-what-was-derived-from-it
  (testing "a floor claim sent to review, then rejected by a curator"
    (doseq [from [:marc21 :intermarc :unimarc]
            :let [r   (@records from)
                  old (title-of r)
                  r1  (update r :assertions (partial mapv #(if (= old %) (assoc % :status :proposed) %)))
                  {r2 :record ts :transitions} (curate/decide-one r1 old :reject "not its title" {:by "me"})]]
      (testing from
        (is (some #(= :withhold (:verdict %)) ts) "what rested on it is named in the outcome")
        (is (every? #(seq (curate/history r2 %)) (filter #(and (= 2 (model/stage %)) (model/needs-review? %)) (:assertions r2))))
        (doseq [to (targets from)]
          (is (not (str/includes? (facts to r2) (:value old))) (str to))))))
  (testing "a status another program set: the export withholds, and names, what rests on it"
    (let [r   (:marc21 @records)
          old (title-of r)
          r2  (update r :assertions (partial mapv #(if (= old %) (assoc % :status :retracted) %)))
          res (api/export :ntriples [r2])]
      (is (not (str/includes? (:output res) (:value old))))
      (is (some #(and (= :loss/dropped (:code %)) (= (:value old) (get-in % [:detail :loss/value]))) (:loss res)))
      (is (= r2 (first (api/read-edn (:output (api/export :edn [r2]))))) "the pivot is written as it is")))
  (testing "a rejected inference leaves the floor, and its outputs, as they were"
    (let [r (:marc21 @records)
          x (:record (curate/curate-record r curate/reject-all {:by "me"}))]
      (doseq [to (targets :marc21)] (is (= (facts to r) (facts to x)) (str to))))))

(deftest an-accepted-claim-stands-by-itself
  (let [r     (:marc21 @records)
        old   (title-of r)
        r1    (update r :assertions (partial mapv #(if (= old %) (assoc % :status :proposed) %)))
        r2    (:record (curate/decide-one r1 old :reject "no" {:by "me"}))
        held  (first (filter #(and (= (:value old) (:value %)) (model/needs-review? %)) (:assertions r2)))
        r3    (:record (curate/decide-one r2 held :accept "the Manifestation bears it" {:by "me"}))]
    (is (str/includes? (facts :ntriples r3) (:value old)))))

(deftest every-fragment-link-withdrawn-takes-its-fragment
  (doseq [[from r] (select-keys @records [:marc21 :unimarc :mods :dc :iiif])
          p        [:canon/agent :canon/note :canon/subject]
          :let     [link (link-of r p)]
          :when    link
          :let     [f  (get-in link [:value :value/target])
                    r2 (update r :assertions (partial mapv #(cond (and (model/reference-value? (:value %)) (= f (get-in % [:value :value/target])))
                                                                  (assoc % :status :rejected)
                                                                  (and (= f (:subject %)) (= p (:predicate %))) (assoc % :value "Zzz withdrawn")
                                                                  :else %)))]
          to       (targets from)]
    (is (not (str/includes? (facts to r2) "Zzz withdrawn")) (str from " " p " " to))))

(deftest a-correction-keeps-its-provenance
  (let [r   (:marc21 @records)
        old (title-of r)
        new (assoc old :value "Zzz" :provenance {:evidence [{:selector {:type :text-quote :exact "Zzz"}}]})
        x   (:record (api/supersede r old new "misread" {:by "me"}))
        c   (model/assertion-by-id x (model/assertion-id new))]
    (is (= {:rule :curate/supersede :pass :repair :evidence [{:selector {:type :text-quote :exact "Zzz"}}]} (:provenance c)))
    (doseq [to (targets :marc21)]
      (is (string? (:output (api/export to [x] {:require-provenance? true}))) (str to)))))

(deftest what-still-states-the-old-value-is-named
  (let [place {:evidence [{:selector {:type :xpath :value "x[1]"}}] :pass :normalize}
        a (model/assertion {:subject :r/a :predicate :canon/date :value "1826" :provenance place})
        b (assoc a :predicate :canon/publication-date)
        r (model/record {:id :r/a :kind :t :assertions [a b]})]
    (is (= [b] (:still-stated (curate/supersede r a (assoc a :value "1862") "typo"))))))

(deftest two-decisions-on-one-record-are-a-collision
  (let [r   (:marc21 @records)
        acc (:records (api/curate [r] api/accept-all {:by "a"}))
        rej (:records (api/curate [r] api/reject-all {:by "b"}))]
    (doseq [pair [(concat acc rej) (concat rej acc) (concat [r] rej)]
            :let [{:keys [records collisions repeats]} (api/pivot :edn {} (api/->edn pair))]]
      (is (= [] records))
      (is (= [{:id (:id r) :at [1 2]}] collisions))
      (is (nil? repeats)))
    (is (= 1 (count (:repeats (api/pivot :edn {} (api/->edn (concat acc acc)))))) "the same decisions are a repeat")))

(deftest a-supersession-survives-a-re-import
  (doseq [from [:marc21 :intermarc]
          :let [r   (@records from)
                old (title-of r)
                x   (:record (api/supersede r old (assoc old :value "Zzz first") "misread" {:by "me"}))
                mid (title-of x)
                x   (:record (api/supersede x mid (assoc mid :value "Zzz second") "again" {:by "me"}))
                {:keys [records report]} (reimport/carry-records [x] [r])
                c   (first records)]]
    (testing from
      (is (every? reimport/applied? report))
      (is (= (set (map (juxt :subject :predicate :value :status) (:assertions x)))
             (set (map (juxt :subject :predicate :value :status) (:assertions c)))))
      (doseq [to (targets from)]
        (is (= (facts to x) (facts to c)) (str to)))
      (is (= (model/assertion-id (title-of c))
             (:replaced-by (last (curate/history c mid))))))))

(deftest a-decision-the-re-import-contradicts-is-not-applied
  (let [r    (:marc21 @records)
        old  (title-of r)
        r1   (update r :assertions (partial mapv #(if (= old %) (assoc % :status :proposed) %)))
        rej  (:record (curate/decide-one r1 old :reject "no" {:by "me"}))
        {:keys [records report]} (reimport/carry-records [rej] [r])
        file (fn [x] (let [f (java.io.File/createTempFile "palomar-carry" ".edn")] (.deleteOnExit f) (spit f (api/->edn [x])) (str f)))
        res  (cli/run ["carry-decisions" (file rej) (file r)])]
    (is (= [:not-applied :stated-as-fact] ((juxt :outcome :reason) (first report))))
    (is (some #(= reimport/orphan-code (:code %)) (:diagnostics (first records))))
    (is (= 1 (:exit res)))
    (is (re-find #"1 not applied .*1 stated as fact" (:err res))))
  (testing "a replacement on a node the re-import does not hold"
    (let [a (model/assertion {:subject :r/a :predicate :canon/agent :value "A"})
          f (model/fragment {:id :frag/f :source :x})
          old (model/record {:id :r/a :kind :t :fragments [f] :assertions [a]})
          cur (:record (curate/supersede old a (assoc a :value (model/reference :frag/f)) "why"))
          {:keys [record report]} (reimport/carry cur (dissoc old :fragments))]
      (is (= [[:not-applied :no-replacement]] (map (juxt :outcome :reason) report)))
      (is (model/asserted? (first (:assertions record)))))))
