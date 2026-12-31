(ns palomar.ledger-audit-test
  "ADR 0168: an exporter that keeps a ledger says, for each fact, where it
   wrote it or why not, and the audit checks each claim against the
   document. The ledger is no evidence: a fault of the exporter that its
   ledger follows is seen all the same."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.fidelity.ledger-audit :as ledger-audit]
            [palomar.ledger :as ledger]
            [palomar.plugins.marc21.export :as mex]
            [palomar.plugins.subjects]))

(defn- df [tag ind & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" (first ind) "\" ind2=\"" (second ind) "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>"))

(def ^:private book
  (delay
    (-> (convert/to-wemi
         :marc21 {}
         (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
              "<controlfield tag=\"001\">x1</controlfield>"
              (df "100" "1 " "a" "Hugo, Victor" "4" "aut")
              (df "245" "10" "a" "Un titre")
              (df "260" "  " "b" "Hetzel" "4" "pbl" "c" "1862")
              (df "505" "0 " "a" "Un sommaire")
              (df "520" "  " "a" "Un résumé")
              (df "650" " 0" "a" "Romans" "x" "Histoire")
              (df "700" "1 " "a" "Bayard, Émile" "4" "ill")
              (df "700" "1 " "a" "Doré, Gustave" "e" "cartooner.")
              "</record>"))
        :records first)))

(defn- audited [] (fid/audit-record :marc21 @book))

(deftest each-fact-has-its-place-or-its-loss
  (testing "every fact the audit checks is in the ledger, and the export is faithful"
    (let [a (audited)]
      (is (= :faithful (fid/verdict a)) (pr-str a))
      (is (= (:checked a) (+ (:present a) (:reported a))))))
  (testing "a place is the subfield the document holds, a loss names its fact"
    (let [l   (mex/export-ledger @book)
          of  (fn [p v] (some (fn [[[_ q w] e]] (when (= [p v] [q w]) e)) l))]
      (is (= [{:tag "700" :occurrence 1 :index 0 :code "a" :value "Doré, Gustave"}] (:at (of :canon/agent "Doré, Gustave"))))
      (is (= [{:tag "100" :occurrence 0 :index 1 :code "4" :value "aut"}] (:at (of :canon/relator "aut"))))
      (testing "a native is written through the canonical fact read from it"
        (is (= [:canon/title] (map second (:through (of :marc21/f245_a "Un titre"))))))
      (testing "the unread function term has no $4: its loss names it, and no other relator"
        (is (= [[:canon/relator "marc21:cartooner"]]
               (for [d (mex/export-losses @book)
                     :when (= :canon/relator (get-in d [:detail :loss/source-field]))
                     [_ p v] (ledger/facts-of d)]
                 [p v])))))))

(defn- broken
  "The audit of the export with the exporter's private `var-name` replaced."
  [var-name f]
  (with-redefs-fn {(ns-resolve 'palomar.plugins.marc21.export var-name) f} audited))

(defn- original [var-name] @(ns-resolve 'palomar.plugins.marc21.export var-name))

(deftest a-fault-the-ledger-follows-is-seen
  (testing "a value left out with no loss"
    (is (some #(= "Un sommaire" (:value %)) (:unaccounted (broken 'note-fields (constantly nil))))))
  (testing "a loss not declared"
    (is (= [{:predicate :canon/relator :value "marc21:cartooner"}]
           (map #(dissoc % :subject) (:unaccounted (broken 'unwritten-relators (constantly nil)))))))
  (testing "a value altered"
    (let [f (original 'title-fields)
          a (broken 'title-fields (fn [& xs] (map #(update-in % [:subfields 0 :value] subs 0 5) (apply f xs))))]
      (is (= :flagged (fid/verdict a)))
      (is (some #(= "Un ti" (:value %)) (:invented a)))))
  (testing "a note written as one of another kind"
    (is (some #(= "Un résumé" (:value %)) (get-in (broken 'note-kind->tag {}) [:roles :unaccounted]))))
  (testing "a contributor written as a main entry"
    (let [f (original 'agent-fields)
          a (broken 'agent-fields (fn [r] (map #(update % :tag (fn [t] (get {"700" "100"} t t))) (f r))))]
      (is (some #(= {:predicate :canon/agent :value "Bayard, Émile" :role :contributor} %) (get-in a [:roles :unaccounted]))))))

(deftest a-fault-the-reader-shares-is-seen
  (testing "a table the exporter and the reader both use, wrong in both: the
            audit has what MARC 21 says of its own"
    (let [m @#'palomar.plugins.subjects/marc21-schemes]
      (is (= :faithful (fid/verdict (audited))) "and the record is read before the fault")
      (with-redefs-fn {#'palomar.plugins.subjects/marc21-schemes (assoc m "2" "lcsh" "0" "mesh")
                       (ns-resolve 'palomar.plugins.marc21.export 'scheme->ind2) {"lcsh" "2" "mesh" "0"}}
        #(is (some (fn [x] (= "lcsh" (:value x))) (get-in (audited) [:roles :unaccounted]))))))
  (testing "a contributor written in a field of creators, read as a contributor"
    (is (nil? (ledger-audit/standard {:tag "100" :code "a"} {} :canon/title)))
    (is (= #{:creator} (:canon/role (ledger-audit/standard {:tag "100" :code "a"} {} :canon/agent))))))

(defn- altered [f]
  (with-redefs [convert/exporters (update-in convert/exporters [:marc21 :render] #(comp f %))] (audited)))

(deftest a-document-that-is-not-what-was-written-is-seen
  (testing "a function dropped is that agent's, whatever loss another agent's has"
    (is (= ["ill"] (map :value (:unaccounted (altered #(str/replace % "<subfield code=\"4\">ill</subfield>" "")))))))
  (testing "a field dropped is missing itself, not the ones after it"
    (is (= #{"Bayard, Émile" "ill"}
           (into #{} (comp (filter #(= "canon" (namespace (:predicate %)))) (map :value))
                 (:unaccounted (altered #(str/replace-first % #"<datafield tag=\"700\".*?</datafield>" "")))))))
  (testing "a subfield no fact claims is invented"
    (is (= [{:predicate :marc21/f700_c :value "Sir"}
            {:predicate :canon/agent :value "Doré, Gustave, Sir" :role :contributor}]
           (:invented (altered #(str/replace % "Doré, Gustave</subfield>" "Doré, Gustave</subfield><subfield code=\"c\">Sir</subfield>")))))))

(deftest one-number-of-two-headings-is-lost-where-it-is-lost
  (testing "INTERMARC 600 $3 of a subdivision, on no canonical field, is declared
            though another heading of the record has that number (BnF 34774792)"
    (let [r (first (filter #(= :bnf/cb34774792z (:id %))
                           (:records (convert/to-wemi :intermarc {} (slurp "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-victor-hugo-start1-max30.xml")))))]
      (is (some #(and (= :intermarc/f600_3 (get-in % [:detail :loss/source-field])) (= "11932770" (get-in % [:detail :loss/value])))
                (mex/export-losses r)))
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r)))))))

(deftest each-added-entry-of-one-name-keeps-its-own-function-term
  (testing "an author who is also illustrator and artist, in two 700s (DNB
            1419939270): the artist's was written with the illustrator's term"
    (let [r   (-> (convert/to-wemi
                   :marc21 {}
                   (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
                        "<controlfield tag=\"001\">x2</controlfield>"
                        (df "100" "1 " "a" "Hultsch, Nina" "e" "Verfasser" "4" "aut")
                        (df "245" "10" "a" "Un titre")
                        (df "700" "1 " "a" "Hultsch, Nina" "e" "Illustrator" "4" "ill")
                        (df "700" "1 " "a" "Hultsch, Nina" "e" "Künstler" "4" "art")
                        "</record>"))
                  :records first)
          out (mex/->marcxml r)]
      (is (str/includes? out "<subfield code=\"e\">Illustrator</subfield><subfield code=\"4\">ill</subfield>"))
      (is (str/includes? out "<subfield code=\"e\">Künstler</subfield><subfield code=\"4\">art</subfield>"))
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r)))))))

(deftest a-lost-kind-excuses-no-other-kind
  (testing "a subject of a kind MARC 21 has no field for is a topic, its kind
            declared lost; written as a place, it says what the source does not"
    (let [odd   (-> (convert/to-wemi
                     :marc21 {}
                     (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
                          "<controlfield tag=\"001\">x3</controlfield>"
                          (df "245" "00" "a" "Un titre") (df "650" " 4" "a" "Paris") "</record>"))
                    :records first
                    (update :assertions (partial mapv #(cond-> % (= :canon/subject-kind (:predicate %)) (assoc :value :of-no-field)))))
          f     (original 'subject-field)
          v     #(fid/verdict (fid/audit-record :marc21 odd))]
      (is (= :faithful (v)))
      (is (= :flagged (with-redefs-fn {(ns-resolve 'palomar.plugins.marc21.export 'subject-field) (fn [& xs] (assoc (apply f xs) 0 "651"))} v))))))
