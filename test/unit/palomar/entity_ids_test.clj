(ns palomar.entity-ids-test
  "Entity ids, scheme 2 (ADR 0066): 128-bit ids,
   the key kept on every minted entity, the IR at version 2 reading version 1,
   the map from scheme 1 ids to scheme 2 ids, and a curation decision that
   survives the change of scheme."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.agent-cluster :as ac]
            [palomar.api :as api]
            [palomar.cli :as cli]
            [palomar.curate :as curate]
            [palomar.identity :as identity]
            [palomar.ids :as ids]
            [palomar.ir :as ir]
            [palomar.manifest :as manifest]
            [palomar.model :as model]))

(def ^:private fixtures
  {:intermarc    "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"
   :intermarc-ng "test/fixtures/documentary/intermarc-ng/examples/fleurs-du-mal-oemi.xml"
   :unimarc      "test/fixtures/documentary/unimarc/sru/bnf-sru-verne-unimarc.xml"
   :dc           "test/fixtures/documentary/dublin-core/w3c_dc_example1.xml"
   :marc21       "test/fixtures/documentary/marc21/marcxml/loc_collection.xml"
   :mods         "test/fixtures/documentary/mods/loc_mods_book.xml"
   :iiif         "test/fixtures/documentary/iiif/manifest_book_simple.json"
   :ead          "test/fixtures/documentary/ead/ead3/ead3_multi_level_optimum.xml"
   :eac-cpf      "test/fixtures/documentary/eac-cpf/example_eac_cpf.xml"
   :lido         "test/fixtures/documentary/lido/staedel-lido-wrap.xml"})

(defn- pivot [from src] (:records (api/pivot from (if (= :dc from) {:record-id :dc/t} {}) src)))

(defn- import-v1
  "What a Palomar of scheme 1 made of the same source: every id minted at 64
   bits, no key kept."
  [f]
  (with-redefs [model/mint-entity-id model/mint-entity-id-v1]
    (mapv (fn [r] (update r :entities (fn [es] (some->> es (mapv #(dissoc % :key)))))) (f))))

(defn- v1-document
  "`records` written as a scheme 1 Palomar wrote them: an IR version 1 document."
  [records]
  (str/replace (api/->edn records) "{:palomar/ir 2," "{:palomar/ir 1,"))

(defn- df [tag ind1 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- two-martins
  "A MARC21 record naming one name twice (a 100 and a 700), published (a 260):
   its local agents, Work, Expression, Manifestation and creation event."
  []
  (pivot :marc21 (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
                      "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">o3a</controlfield>"
                      (df "245" "1" "a" "Livre") (df "100" "1" "a" "Martin, Jean")
                      (df "700" "1" "a" "Martin, Jean" "4" "ill") (df "260" " " "a" "Paris" "b" "Hachette" "c" "1850")
                      "</record></collection>")))

(deftest an-entity-id-is-128-bits
  (let [id (model/mint-entity-id :lrmoo/F1_Work ["flaubert" "madame bovary"])
        v1 (model/mint-entity-id-v1 :lrmoo/F1_Work ["flaubert" "madame bovary"])]
    (is (re-matches #"F1_Work\.[0-9a-f]{32}" (name id)))
    (is (re-matches #"F1_Work\.[0-9a-f]{16}" (name v1)))
    (is (= v1 (model/entity-id-v1 id)) "scheme 1 is the first half of the digest of the same input")
    (is (= 2 model/entity-id-scheme (ids/scheme-of id)))
    (is (= 1 (ids/scheme-of v1)))
    (testing "scheme 1 is computed as a scheme 1 Palomar did: an id of the fixture it wrote"
      (is (= :ent/authority.ec1043a5f98bcc59
             (model/mint-entity-id-v1 :reconcile/authority "http://catalogue.bnf.fr/ark:/12148/cb11901063z"))))))

(defn- keyless [records]
  (remove #(= (:id %) (model/remint %)) (filter (comp ids/scheme-of :id) (mapcat :entities records))))

(deftest every-minted-entity-keeps-its-key
  (doseq [[from f] fixtures]
    (testing (name from)
      (let [rs (pivot from (slurp f))]
        (is (seq (mapcat :entities rs)))
        (is (empty? (keyless rs)) "the key gives the id back")
        (is (every? #{2} (keep (comp ids/scheme-of :id) (mapcat :entities rs))))))))

(defn- same-agent-claim [r] (first (filter #(= identity/same-agent (:predicate %)) (:assertions r))))

(deftest the-reconciliation-and-the-clustering-keep-their-keys-too
  (let [[r]  (ac/propose-same-agents (two-martins))
        one  (:record (curate/decide-one r (same-agent-claim r) :accept "one person" {:by "cur"}))
        out  (:records (ac/cluster-records (into [one] (pivot :intermarc (slurp (:intermarc fixtures))))))
        ents (mapcat :entities out)]
    (is (some #(= :reconcile/person (:kind %)) ents) "a person node was minted")
    (is (some #(= identity/same-agent (:predicate %)) (mapcat :assertions out)) "two local agents were proposed one")
    (is (empty? (keyless out)))))

(deftest the-ir-is-version-2-and-reads-version-1
  (let [rs (two-martins)]
    (is (str/starts-with? (api/->edn rs) "{:palomar/ir 2,"))
    (is (= rs (api/read-edn (api/->edn rs))))
    (is (= #{1 2} ir/readable-versions))
    (testing "a document a scheme 1 Palomar wrote is read as it is"
      (let [old (api/read-edn (slurp "test/fixtures/reconcile/o2-applied-link.edn"))]
        (is (= {1 6} (ids/schemes old)))))))

(deftest the-manifest-names-the-schemes
  (is (= {:entity-scheme 2 :entity-digest-bits 128 :assertion-digest-bits 64 :ir-version 2}
         (:identifiers (manifest/manifest {:from :marc21 :to :ntriples})))))

(deftest one-document-maps-its-ids-onto-scheme-1
  (doseq [from [:marc21 :intermarc :lido :ead]]
    (testing (name from)
      (let [src  (slurp (fixtures from))
            new  (pivot from src)
            old  (import-v1 #(pivot from src))
            {:keys [pairs unmapped]} (ids/ids-map new)
            want (set (map (fn [o n] [(:id o) (:id n)]) (mapcat :entities old) (mapcat :entities new)))]
        (is (empty? unmapped))
        (is (= want (set (map (juxt :from :to) pairs)))
            "each scheme 2 id is paired with the id a scheme 1 import minted, a key naming another entity included")))))

(deftest a-scheme-1-document-maps-onto-a-re-import
  (doseq [from [:marc21 :intermarc :lido]]
    (testing (name from)
      (let [src (slurp (fixtures from))
            new (pivot from src)
            old (api/read-edn (v1-document (import-v1 #(pivot from src))))
            {:keys [pairs unmapped]} (ids/ids-map old new)]
        (is (empty? unmapped))
        (is (= (set (map vector (map :id (mapcat :entities old)) (map :id (mapcat :entities new))))
               (set (map (juxt :from :to) pairs))))))
    (testing "alone, a scheme 1 document keeps no key: its ids are unmapped, not guessed"
      (let [old (api/read-edn (slurp "test/fixtures/reconcile/o2-applied-link.edn"))]
        (is (empty? (:pairs (ids/ids-map old))))
        (is (= 6 (count (:unmapped (ids/ids-map old)))))))))

(deftest a-curation-decision-survives-the-change-of-scheme
  (let [curated-v1 (import-v1 #(let [[r] (ac/propose-same-agents (two-martins))]
                                 [(:record (curate/decide-one r (same-agent-claim r) :accept "one person" {:by "cur"}))]))
        old        (api/read-edn (v1-document curated-v1))
        new        (ac/propose-same-agents (two-martins))
        {:keys [pairs unmapped]} (ids/ids-map old new)
        [moved]    (ids/migrate old pairs new)
        claim      (same-agent-claim moved)]
    (is (empty? unmapped))
    (is (= {1 (count (:entities (first old)))} (ids/schemes old)))
    (testing "the ids are the re-import's, and every entity has its key"
      (is (= (set (map :id (:entities (first new)))) (set (map :id (:entities moved)))))
      (is (empty? (keyless [moved]))))
    (testing "the decision holds: the claim is accepted, and its history says why and by whom"
      (is (= (:subject (same-agent-claim (first new))) (:subject claim)))
      (is (= :accepted (:status claim)))
      (is (= [{:verdict :accept :from :proposed :to :accepted :reason "one person" :by "cur"}]
             (map #(select-keys % [:verdict :from :to :reason :by]) (curate/history moved claim)))))
    (testing "the migrated document is a valid, consistent IR version 2 document"
      (is (model/valid-record? moved))
      (is (model/record-consistent? moved))
      (is (= [moved] (api/read-edn (api/->edn [moved])))))
    (testing "without the migration, the old decision names no claim of the re-import"
      (is (empty? (curate/history (first new) (same-agent-claim (first new))))))))

(deftest same-as-links-the-old-iris-to-the-new
  (let [pairs [{:from :ent/F1_Work.0123456789abcdef :to :ent/F1_Work.0123456789abcdef0123456789abcdef :kind :lrmoo/F1_Work}
               {:from :ent/authority.0123456789abcdef :to :ent/authority.0123456789abcdef0123456789abcdef
                :kind :reconcile/authority :iri "http://example.org/a"}]]
    (is (= "<urn:palomar:ent:F1_Work.0123456789abcdef> <http://www.w3.org/2002/07/owl#sameAs> <urn:palomar:ent:F1_Work.0123456789abcdef0123456789abcdef> .\n"
           (ids/->same-as pairs)))
    (is (str/includes? (ids/->same-as pairs "https://data.example.org/id/")
                       "<https://data.example.org/id/ent/F1_Work.0123456789abcdef>"))
    (is (= "from\tto\n:ent/F1_Work.0123456789abcdef\t:ent/F1_Work.0123456789abcdef0123456789abcdef\n:ent/authority.0123456789abcdef\t:ent/authority.0123456789abcdef0123456789abcdef\n"
           (ids/->tsv pairs)))))

(deftest the-cli-maps-and-migrates
  (let [dir (doto (java.io.File/createTempFile "ids" "") (.delete) (.mkdirs))
        f   #(str (java.io.File. dir ^String %))
        src (slurp (fixtures :marc21))
        _   (spit (f "old.edn") (v1-document (import-v1 #(pivot :marc21 src))))
        _   (spit (f "new.edn") (api/->edn (pivot :marc21 src)))]
    (testing "two documents: a TSV of old to new"
      (let [{:keys [exit out err]} (cli/run ["ids-map" (f "old.edn") (f "new.edn")])
            lines (str/split-lines out)]
        (is (zero? exit) err)
        (is (= "from\tto" (first lines)))
        ;; one line per distinct id: two records indexed in one scheme share
        ;; its authority document (ADR 0107)
        (is (= (count (distinct (map :id (mapcat :entities (api/read-edn (slurp (f "new.edn"))))))) (dec (count lines))))
        (is (str/includes? err "mapped"))))
    (testing "--same-as: owl:sameAs triples, under --base-iri"
      (let [{:keys [exit out]} (cli/run ["ids-map" (f "old.edn") (f "new.edn") "--same-as" "--base-iri" "https://data.example.org/id/"])]
        (is (zero? exit))
        (is (every? #(re-matches #"<https://data\.example\.org/id/[^>]+> <http://www\.w3\.org/2002/07/owl#sameAs> <https://data\.example\.org/id/[^>]+> \." %)
                    (str/split-lines out)))))
    (testing "--migrate: the old document on the new ids, as IR version 2"
      (let [{:keys [exit out]} (cli/run ["ids-map" (f "old.edn") (f "new.edn") "--migrate"])]
        (is (zero? exit))
        (is (= (set (map :id (mapcat :entities (api/read-edn (slurp (f "new.edn"))))))
               (set (map :id (mapcat :entities (api/read-edn out))))))))
    (testing "one document: its ids onto scheme 1"
      (let [{:keys [exit out]} (cli/run ["ids-map" (f "new.edn")])]
        (is (zero? exit))
        (is (= (set (map :id (mapcat :entities (api/read-edn (slurp (f "old.edn"))))))
               (set (map #(keyword (subs (first (str/split % #"\t")) 1)) (rest (str/split-lines out))))))))
    (testing "an old id that maps to nothing fails the run, after the map"
      (let [{:keys [exit err]} (cli/run ["ids-map" (f "old.edn") (f "old.edn")])]
        (is (= 1 exit))
        (is (str/includes? err "unmapped"))))
    (testing "usage"
      (is (= 2 (:exit (cli/run ["ids-map"])))))))

;; --- identities that split (ADR 0071) ---------------------------------------

(defn- marc21-pair
  "Two MARC21 records of organisation DLC, control numbers a1 and a2."
  []
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\">"
       (apply str (for [cn ["a1" "a2"]]
                    (str "<record><leader>00000cam a2200000 i 4500</leader>"
                         "<controlfield tag=\"001\">" cn "</controlfield><controlfield tag=\"003\">DLC</controlfield>"
                         "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Hugo, Victor</subfield></datafield>"
                         "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Les Misérables</subfield></datafield>"
                         "</record>")))
       "</collection>"))

(deftest an-old-shared-expression-maps-onto-each-record-s-own
  (let [new    (pivot :marc21 (marc21-pair))
        expr   (fn [r] (some #(when (= :lrmoo/R4_embodies (:predicate %)) (get-in % [:value :value/target])) (:assertions r)))
        shared :ent/F2_Expression.0123456789abcdef0123456789abcdef
        ;; the document an older Palomar wrote: one Expression for both
        ;; records, and record ids from the 001 alone
        old    (mapv (fn [r] (ids/migrate-record r {(expr r) shared (:id r) (keyword "marc" (str "r" (subs (name (:id r)) 5 7)))}))
                     new)
        m      (ids/record-map old new)]
    (testing "the old records are aligned with the new by their 001 and 003"
      (is (= [] (:unaligned m)))
      (is (= (set (map :id new)) (set (keep #(when (= :record (:kind %)) (:to %)) (:pairs m))))))
    (testing "the shared Expression maps onto each record's own, with the record"
      (is (= {shared (vec (sort-by str (map expr new)))} (:split m)))
      (is (= (set (for [r new] {:from shared :to (expr r) :kind :expression :record (:id r)}))
             (set (filter #(= :expression (:kind %)) (:pairs m))))))
    (testing "the CLI writes the table, old onto new, one line per record"
      (let [dir (doto (java.io.File/createTempFile "split" "") (.delete) (.mkdirs))
            f   #(str (java.io.File. dir ^String %))
            _   (spit (f "old.edn") (api/->edn old))
            _   (spit (f "new.edn") (api/->edn new))
            {:keys [exit out err]} (cli/run ["ids-map" (f "old.edn") (f "new.edn") "--by-record"])]
        (is (zero? exit) err)
        (is (= "from\tto\tkind\trecord" (first (str/split-lines out))))
        (is (= 2 (count (filter #(str/starts-with? % (str shared "\t")) (str/split-lines out)))))
        (is (str/includes? err "1 old id split onto several new ones"))))))
