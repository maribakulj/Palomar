(ns palomar.plugins.creation-test
  "The creation a record's agents carry out is interpreted from the
   responsibility the source attests (`:canon/relator`), not from the field
   alone (review of 2026-12-20, ADR 0071): an author creates the Work or
   the Expression (ADR 0069/0070), a translator the record's Expression,
   any other agent nothing."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.model :as model]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"1\" ind2=\" \">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- pivot [src] (first (:records (convert/to-wemi :marc21 {} src))))

(defn- creations
  "`#{[event-class actor-name status]}`: who carries out which creation."
  [r]
  (let [as    (remove model/out-of-force? (:assertions r))
        kinds (into {} (map (juxt :id :kind)) (:entities r))
        named (into {} (keep #(when (= :crm/P190_has_symbolic_content (:predicate %)) [(:subject %) (:value %)])) as)]
    (set (for [a as
               :when (= :crm/P14_carried_out_by (:predicate a))
               :let  [k (kinds (:subject a))]
               :when (#{:lrmoo/F27_Work_Creation :lrmoo/F28_Expression_Creation} k)]
           [(keyword (name k)) (named (get-in a [:value :value/target])) (:status a)]))))

(deftest a-main-entry-translator-creates-the-expression-not-the-work
  (is (= #{[:F28_Expression_Creation "Dupont, Jean" :asserted]}
         (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "trl")))))))

(deftest a-main-entry-editor-creates-nothing
  (is (= #{} (creations (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "edt")))))))

(deftest an-added-entry-translator-creates-the-expression
  (is (= #{[:F28_Expression_Creation "Martin, Paul" :asserted]
           [:F27_Work_Creation "Hugo, Victor" :proposed]}
         (creations (pivot (marcxml (field "100" "a" "Hugo, Victor" "4" "aut")
                                    (field "700" "a" "Martin, Paul" "4" "trl")))))))

(deftest an-author-is-an-author-in-whichever-field
  (testing "a main entry with no relator is the author, as before"
    (is (= #{[:F28_Expression_Creation "Hugo, Victor" :asserted]}
           (creations (pivot (marcxml (field "100" "a" "Hugo, Victor")))))))
  (testing "an added entry the source calls an author is a co-author"
    (is (= #{[:F28_Expression_Creation "Hugo, Victor" :asserted]
             [:F28_Expression_Creation "Meurice, Paul" :asserted]}
           (creations (pivot (marcxml (field "100" "a" "Hugo, Victor")
                                      (field "700" "a" "Meurice, Paul" "e" "author."))))))))

(deftest linked-art-attributes-the-text-as-the-creation-does
  (let [created-by (fn [src]
                     (let [out (:output (convert/export-records :linked-art [(pivot src)] {}))
                           doc (first (filter #(= "LinguisticObject" (get % "type")) (map json/read-str (str/split-lines out))))]
                       (set (map #(get % "_label") (get-in doc ["created_by" "carried_out_by"])))))]
    (testing "an editor is no creator of the text"
      (is (= #{} (created-by (marcxml (field "100" "a" "Dupont, Jean" "4" "edt"))))))
    (testing "a translated text is the translator's"
      (is (= #{"Martin, Paul"} (created-by (marcxml (field "100" "a" "Hugo, Victor" "4" "aut")
                                                    (field "700" "a" "Martin, Paul" "4" "trl"))))))))

;; --- the audit checks the interpretation (decision 6) -------------------------

(defn- with-relator
  "`r` with agent `nm`'s attested relators replaced by `code`: a floor that
   says one thing while the creation says another."
  [r nm code]
  (let [frag (some #(when (and (= :canon/agent (:predicate %)) (= nm (:value %)) (not= (:id r) (:subject %))) (:subject %))
                   (:assertions r))]
    (update r :assertions
            (fn [as] (conj (vec (remove #(and (= frag (:subject %)) (= :canon/relator (:predicate %))) as))
                           (model/assertion {:subject frag :predicate :canon/relator :value code :status :asserted
                                             :provenance (model/provenance {:pass :normalize :rule :rule.relators/attested})}))))))

(defn- audit [to r] (fidelity/audit-record to r [] {:with-proposals? true}))

(def ^:private translated
  (marcxml (field "100" "a" "Hugo, Victor" "4" "aut") (field "700" "a" "Martin, Paul" "4" "trl")))

(deftest the-audit-flags-a-creation-the-relators-do-not-justify
  (testing "the honest creations are faithful"
    (doseq [src [translated
                 (marcxml (field "100" "a" "Dupont, Jean" "4" "trl"))
                 (marcxml (field "100" "a" "Dupont, Jean" "4" "edt"))]
            to  [:ntriples :crm :crm-only :nquads :linked-art]]
      (let [a (audit to (pivot src))]
        (is (empty? (:misattributed a)) (str to))
        (is (= :faithful (fidelity/verdict a)) (str to " " (pr-str (select-keys a [:unaccounted :invented :misattributed])))))))
  (testing "an editor carrying out the creation of the Expression is flagged"
    (doseq [to [:ntriples :crm :nquads]]
      (let [a (audit to (with-relator (pivot (marcxml (field "100" "a" "Dupont, Jean"))) "Dupont, Jean" "edt"))]
        (is (= ["Dupont, Jean"] (map :value (:misattributed a))) (str to))
        (is (= :flagged (fidelity/verdict a)) (str to)))))
  (testing "a translator carrying out the creation of the Work is flagged"
    (let [a (audit :ntriples (with-relator (pivot translated) "Hugo, Victor" "trl"))]
      (is (some #(= "Hugo, Victor" (:value %)) (:misattributed a))))))

(deftest the-audit-flags-a-linked-art-text-given-to-its-editor
  (let [credit (fn [out]
                 (str/join "\n" (for [l (str/split-lines out)
                                      :let [d (json/read-str l)]]
                                  (json/write-str (cond-> d
                                                    (= "LinguisticObject" (get d "type"))
                                                    (assoc "created_by" {"type" "Creation"
                                                                         "carried_out_by" [{"type" "Person" "_label" "Dupont, Jean"}]}))))))
        real   (var-get #'convert/exporters)
        r      (pivot (marcxml (field "100" "a" "Dupont, Jean" "4" "edt")))]
    (with-redefs [convert/exporters (update-in real [:linked-art :render] (fn [render] (comp credit render)))]
      (let [a (audit :linked-art r)]
        (is (= ["Dupont, Jean"] (map :value (:misattributed a))))
        (is (= :flagged (fidelity/verdict a)))))))
