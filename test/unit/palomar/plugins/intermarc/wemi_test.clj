(ns palomar.plugins.intermarc.wemi-test
  "End-to-end on real BnF data (WP-3, ADR 0016): INTERMARC import → WEMI derivation
   → typed view → RDF export, plus lookup-based clustering and idempotency."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins.intermarc :as intermarc]
            [palomar.plugins.intermarc.wemi :as wemi]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.view :as view]))

(def fixture
  "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml")
(def records (intermarc/ingest (slurp fixture) {}))

(defn- by-id [recs id] (first (filter #(= id (:id %)) recs)))
(defn- has-145? [r] (some #(= :intermarc/f145_3 (:predicate %)) (:assertions r)))

(deftest manifestation-and-expression-minted-and-linked
  (let [r (wemi/derive-wemi (by-id records :bnf/cb304403926))]
    (is (model/valid-record? r))
    (is (model/record-consistent? r))
    (is (= 1 (count (view/manifestations r))))
    (is (= 1 (count (view/expressions r))))
    (testing "the Manifestation embodies the Expression (R4), both directions"
      (let [m (:id (first (view/manifestations r)))
            e (:id (first (view/expressions r)))]
        (is (= [e] (view/expression-of r m)))
        (is (= [m] (view/manifestations-of r e)))))))

(deftest clustering-by-the-linked-work
  (testing "records sharing a 145 $3 share ONE Work (no batch state), and no Expression (ADR 0171)"
    (let [linked  (filter has-145? records)
          derived (map wemi/derive-wemi linked)
          exprs   (map #(:id (first (view/expressions %))) derived)
          works   (->> derived (keep #(:id (first (view/works %)))) distinct)]
      (is (<= 20 (count linked)))          ; most of the 30 carry the link
      (is (= 1 (count works)))             ; ...one Work (by f145_3)
      (is (apply distinct? exprs)))))      ; ...each with the text it carries

(def ^:private bronte "test/fixtures/er-gold/bnf-transcribed/records/bnf-sru-bronte-100.xml")

(deftest an-original-and-its-translations-share-a-work-not-an-expression
  (testing "the English, French and German editions of Jane Eyre link to one title authority (ADR 0171)"
    (let [recs   (:records (convert/to-wemi :intermarc {} (slurp bronte)))
          v      (fn [r p] (some #(when (= p (:predicate %)) (:value %)) (:assertions r)))
          x3     (v (by-id recs :bnf/cb30165068m) :intermarc/f145_3)     ; an edition in English
          eyre   (filter #(= x3 (v % :intermarc/f145_3)) recs)
          expr   #(:id (first (view/expressions %)))
          work   #(:id (first (view/works %)))
          makers (fn [r] (set (for [a (:assertions r) :when (= :lrmoo/R17_created (:predicate a))
                                    p (:assertions r) :when (and (= (:subject a) (:subject p)) (= :crm/P14_carried_out_by (:predicate p)))]
                                [(get-in a [:value :value/target]) (get-in p [:value :value/target])])))]
      (is (= #{"anglais" "français" "allemand"} (set (map #(v % :intermarc/f145_m) eyre))))
      (is (= 1 (count (distinct (map work eyre)))))
      (is (= (count eyre) (count (distinct (map expr eyre)))))
      (testing "so a translator makes the text of their own edition, never the original's"
        (let [english (set (map expr (filter #(= "anglais" (v % :intermarc/f145_m)) eyre)))]
          (is (some (comp seq makers) eyre) "some edition names its translator")
          (is (not-any? (comp english first) (mapcat makers eyre)))))
      (testing "and the author made the Work, stated"
        (is (every? (fn [r] (some #(and (= :lrmoo/R16_created (:predicate %)) (= (work r) (get-in % [:value :value/target]))
                                        (= :asserted (:status %)))
                                  (:assertions r)))
                    (filter #(v % :intermarc/f100_3) eyre)))))))

(deftest a-link-is-read-with-its-own-title
  (let [syn (fn [& fs] (model/record
                        {:id :bnf/two :kind :intermarc/bibliographic
                         :assertions (vec (for [[p v f] fs]
                                            (model/assertion {:subject :bnf/two :predicate p :value v
                                                              :provenance (model/provenance {:pass :ingest :evidence [{:fragment f}]})})))}))
        r   (wemi/derive-wemi (syn [:intermarc/f145_a "Hernani" :frag/a] [:intermarc/f145_3 "111" :frag/b]
                                   [:intermarc/f145_a "Ruy Blas" :frag/b] [:intermarc/f145_3 "222" :frag/c]
                                   [:intermarc/f245_a "Théâtre" :frag/d]))
        w   (:id (first (view/works r)))]
    (is (= ["Ruy Blas"] (keep #(when (and (= w (:subject %)) (= :lrmoo/R33_has_string (:predicate %))) (:value %)) (:assertions r))))
    (testing "a second linked work is reported"
      (is (some #(and (= :intermarc/f145_3 (dx/loss-source-field %)) (= "222" (get-in % [:detail :loss/value]))) (dx/losses (:diagnostics r)))))))

(deftest work-minted-and-realised-in-expression
  (let [r (wemi/derive-wemi (by-id records :bnf/cb304403926))]
    (is (= 1 (count (view/works r))))
    (testing "the Work is realised in the Expression (R3), both directions"
      (let [w (:id (first (view/works r)))
            e (:id (first (view/expressions r)))]
        (is (= [e] (view/expressions-of r w)))
        (is (= [w] (view/work-of r e)))))))

(deftest a-record-without-a-work-link-embodies-its-own-expression
  (testing "a record without f145 still embodies an Expression, its own, stated; its Work,
            from the author and the transcribed title, is proposed (ADR 0070)"
    (let [r  (wemi/derive-wemi (first (remove has-145? records)))
          st (fn [p] (set (keep #(when (= p (:predicate %)) (:status %)) (:assertions r))))]
      (is (= 1 (count (view/manifestations r))))
      (is (= 1 (count (view/expressions r))))
      (is (= #{:asserted} (st :lrmoo/R4_embodies)))
      (is (<= (count (view/works r)) 1))
      (is (every? #{:proposed} (st :lrmoo/R3_is_realised_in))))))

(deftest wemi-derivation-is-idempotent
  (testing "re-running mints nothing new (ADR 0008)"
    (let [r1 (wemi/derive-wemi (by-id records :bnf/cb304403926))
          r2 (wemi/derive-wemi r1)]
      (is (= (:entities r1) (:entities r2)))
      (is (= (:assertions r1) (:assertions r2)))
      (is (= (:diagnostics r1) (:diagnostics r2))))))

(deftest exports-to-rdf
  (testing "the WEMI-derived manifestation exports as N-Triples (F3 type, F2 type, R4 link)"
    (let [nt (export/->ntriples (wemi/derive-wemi (by-id records :bnf/cb304403926)))]
      (is (str/includes? nt "lrmoo/F3_Manifestation"))
      (is (str/includes? nt "lrmoo/F2_Expression"))
      (is (str/includes? nt "lrmoo/R4_embodies")))))

(deftest the-manifestation-is-no-data-bnf-node
  (testing "the Manifestation is Palomar's node, not the BnF's description of it (ADR 0158)"
    (let [r     (wemi/derive-wemi (by-id records :bnf/cb304403926))
          manif (first (view/manifestations r))
          nt    (export/->ntriples r)]
      (is (nil? (:iri manif)))
      (is (not (str/includes? nt "data.bnf.fr")) "data.bnf.fr names a skos:Concept, the BnF's record")
      (is (str/includes? nt (str "<" (export/entity-iri (:id manif)) "> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://iflastandards.info/ns/lrm/lrmoo/F3_Manifestation>"))))))

(deftest wemi-derivation-reports-loss
  (let [r  (wemi/derive-wemi (by-id records :bnf/cb304403926))
        ls (dx/losses (:diagnostics r))]
    (is (seq ls))
    (is (every? #(= :loss/dropped (:code %)) ls))
    (is (every? #(= :projection (get-in % [:detail :loss/edge])) ls))
    (testing "mapped fields are NOT reported as loss, dropped ones are"
      (let [fields (set (map #(get-in % [:detail :loss/source-field]) ls))]
        (is (not (contains? fields :intermarc/f145_3)))   ; projected -> Work id
        (is (not (contains? fields :intermarc/f145_a)))   ; projected -> R33 title
        (is (contains? fields :intermarc/f100_a))))       ; author name -> dropped (for now)
    (testing "loss-summary is a per-category / per-edge breakdown"
      (let [s (dx/loss-summary (:diagnostics r))]
        (is (pos? (:total s)))
        (is (= (:total s) (get-in s [:by-category :dropped])))
        (is (pos? (get-in s [:by-edge :projection])))))
    (testing "loss diagnostics keep the record consistent (subject = record id)"
      (is (model/record-consistent? r)))))

(deftest coverage-grows-with-the-projection
  (let [c (wemi/coverage (by-id records :bnf/cb304403926))]
    (is (= 3 (:mapped c)))     ; f145_3, f145_a, f245_a (f100_3 keys the Work only without a link)
    (is (> (:total c) 10))     ; many INTERMARC fields are present
    (is (< (:pct c) 50))))     ; still partial — the loss report tracks the gap

(deftest commit-policy-asserts-proof-backed-claims
  (testing "the f145-linked, f100_3-backed showcase record: every WEMI claim is :asserted (certified)"
    (let [r        (wemi/derive-wemi (by-id records :bnf/cb304403926))
          lrmoo-as (filter #(= "lrmoo" (namespace (:predicate %))) (:assertions r))]
      (is (seq lrmoo-as))
      (is (every? model/asserted? lrmoo-as))))
  (testing "the linked Work is identified by its own authority, whatever its creator is: asserted (ADR 0171)"
    (let [synth (model/record
                 {:id :bnf/synth :kind :intermarc/bibliographic :source "ark:/12148/cbsynth"
                  :assertions [(model/assertion {:subject :bnf/synth :predicate :intermarc/f145_3 :value "999"})
                               (model/assertion {:subject :bnf/synth :predicate :intermarc/f145_a :value "Some Work"})
                               (model/assertion {:subject :bnf/synth :predicate :intermarc/f245_a :value "A Title"})
                               (model/assertion {:subject :bnf/synth :predicate :intermarc/f100_a :value "Anonymous"})]})
          by-pred (group-by :predicate (:assertions (wemi/derive-wemi synth)))]
      (doseq [p [:lrmoo/R4_embodies :lrmoo/R3_is_realised_in]]
        (is (seq (by-pred p)))
        (is (every? model/asserted? (by-pred p)) (str p))))))

(deftest mints-an-identified-agent-from-the-isni
  (testing "with-identified-agent adds a :crm/E21_Person carrying the ISNI URI (D7-certified id)"
    (let [rec (model/record
               {:id :bnf/x :kind :intermarc/bibliographic
                :fragments  [(model/fragment {:id :frag/f100 :source [:intermarc "100" 0]
                                              :locator {:tag "100" :occurrence 0 :ind1 " " :ind2 " "
                                                        :subfields [["a" "Flaubert"] ["m" "Gustave"] ["1" "ISNI0000000122762442"]]}})]
                :assertions [(model/assertion {:subject :bnf/x :predicate :intermarc/f100_1
                                               :value "ISNI0000000122762442"})
                             (model/assertion {:subject :bnf/x :predicate :canon/agent
                                               :value "Flaubert, Gustave"})]})
          out (wemi/with-identified-agent rec)
          agent (first (filter #(= :crm/E21_Person (:kind %)) (:entities out)))]
      (is (some? agent))
      (is (= "https://isni.org/isni/0000000122762442" (:iri agent)))
      (testing "the same ISNI mints the same agent id (content-addressed, ADR 0008)"
        (is (= (:id agent)
               (:id (first (filter #(= :crm/E21_Person (:kind %))
                                   (:entities (wemi/with-identified-agent rec))))))))
      (testing "a record with no ISNI is a no-op"
        (is (empty? (filter #(= :crm/E21_Person (:kind %))
                            (:entities (wemi/with-identified-agent
                                         (model/record {:id :bnf/y :kind :book}))))))))))
