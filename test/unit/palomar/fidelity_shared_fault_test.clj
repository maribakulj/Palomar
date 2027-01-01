(ns palomar.fidelity-shared-fault-test
  "A fault of a function the RDF export is built on is seen: the audit says what
   it expects with terms of its own (ADR 0176)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.plugins.lrmoo.export :as export]))

(def ^:private records
  (delay
    (into [] (mapcat (fn [[from path]] (:records (convert/to-wemi from {} (slurp path)))))
          {:intermarc "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml"
           :marc21    "test/fixtures/documentary/marc21/marcxml/loc_collection.xml"})))

(def ^:private targets [:ntriples :crm :crm-only])

(defn- outputs [to]
  (mapv #(:output (convert/export-records to [%] {:with-proposals? true})) @records))

(defn- verdicts [to]
  (mapv #(fidelity/verdict (fidelity/audit-record to %)) @records))

(def ^:private term   export/term-iri)
(def ^:private views? export/viewable-predicate?)

(defn- instead
  "`term-iri` with the term of `b` written for `a`."
  [a b]
  {#'export/term-iri #(term (if (= a %) b %))})

(defn- without
  "`viewable-predicate?` that leaves `p` out."
  [p]
  {#'export/viewable-predicate? #(and (not= p %) (views? %))})

(def ^:private faults
  {"R4 written as R3"              (instead :lrmoo/R4_embodies :lrmoo/R3_is_realised_in)
   "P14 written as P11"            (instead :crm/P14_carried_out_by :crm/P11_had_participant)
   "a Work typed as an Item"       (instead :lrmoo/F1_Work :lrmoo/F5_Item)
   "P129 left out"                 (without :crm/P129_is_about)
   "P14 left out"                  (without :crm/P14_carried_out_by)
   "the titles left out"           (without :lrmoo/R33_has_string)
   "the dates left out"            {#'export/viewable-predicate? #(and (not= "P82" (subs (str (name %) "   ") 0 3)) (views? %))}
   "every string tagged German"    {#'export/language-tag (constantly "de")}
   "the types left out"            {(resolve 'palomar.plugins.lrmoo.export/typed-kind?) (constantly false)}
   "the notes left out"            {#'export/record-note? (fn [_ _] (constantly false))}
   "the identifiers left out"      {(resolve 'palomar.plugins.lrmoo.export/identifier-triples) (constantly nil)}})

(defn- altered
  "`[changed missed]`: the records whose output `f` changes, and how many of
   them the audit calls faithful."
  [to f]
  (let [honest (outputs to)]
    (with-redefs [convert/exporters (update-in convert/exporters [to :render] #(comp f %))]
      (let [changed (mapv not= honest (outputs to))]
        [(count (filter true? changed))
         (count (filter true? (map (fn [c v] (and c (= :faithful v))) changed (verdicts to))))]))))

(defn- drop-lines [re] (fn [s] (when s (str/join "\n" (remove #(re-find re %) (str/split-lines s))))))

(deftest every-triple-the-view-must-hold-is-required
  (doseq [[to what re] [[:ntriples "a time-span's type" #"#type> <[^>]*E52_Time-Span>"]
                        [:ntriples "an identifier's type" #"#type> <[^>]*E42_Identifier>"]
                        [:crm "the CRM super-properties" #"cidoc-crm/(P130|P165|P128|P94)"]
                        [:crm "the CRM super-classes" #"#type> <[^>]*/(E73|E89|E65|E12)_"]
                        [:crm "the LRMoo classes" #"#type> <[^>]*lrmoo/F"]
                        [:crm-only "one of an event's two classes" #"#type> <[^>]*/E65_"]
                        [:nquads "what the facts graph is" #"^<urn:palomar:graph:facts> "]]
          :let [[changed missed] (altered to (drop-lines re))]]
    (is (pos? changed) (str to ", " what))
    (is (zero? missed) (str to ", " what))))

(deftest a-claim-is-in-the-graph-of-its-status
  (let [swap (fn [s] (when s (-> s (str/replace "graph:facts" "graph:x") (str/replace "graph:proposals" "graph:facts") (str/replace "graph:x" "graph:proposals"))))
        kinds (fn [s] (when s (-> s (str/replace "vocab#FactGraph" "vocab#X") (str/replace "vocab#ProposalGraph" "vocab#FactGraph") (str/replace "vocab#X" "vocab#ProposalGraph"))))]
    (is (every? #{:faithful} (verdicts :nquads)))
    (doseq [f [swap kinds] :let [[changed missed] (altered :nquads f)]]
      (is (pos? changed))
      (is (zero? missed)))))

(deftest the-honest-export-is-faithful
  (doseq [to targets]
    (is (every? #{:faithful} (verdicts to)) (str to))))

(deftest a-fault-of-the-exports-own-functions-is-seen
  (doseq [to targets
          :let [honest (outputs to)]
          [what fault] faults]
    (testing (str to ", " what)
      (with-redefs-fn fault
        (fn []
          (let [changed (mapv not= honest (outputs to))]
            (is (some true? changed) "the fault changes a document")
            (is (not-any? true? (map (fn [c v] (and c (= :faithful v))) changed (verdicts to)))
                "no changed document is called faithful")))))))
