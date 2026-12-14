(ns palomar.fidelity-mutation-test
  "Does the fidelity audit see an exporter that gets it wrong? (remediation
   2026-12, B1). Each target's exporter is wrapped with a mutation of its
   output — a value dropped, a value or relation moved to another predicate,
   roles swapped, a fact invented — and the audit must flag the mutated
   output where it passed the honest one.

   The pairs the audit cannot see yet are listed in `expected-red`, and pinned
   as undetected: a pair leaves the list when a later item (B2-B5) makes the
   audit see it, and the list is empty when the audit is bidirectional (B6).
   Nothing is skipped silently."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

;; --- the records -------------------------------------------------------------

(def ^:private marc
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Hugo, Victor</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Un titre</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Paris</subfield><subfield code=\"b\">Hetzel</subfield><subfield code=\"c\">1862</subfield></datafield>"
       "<datafield tag=\"500\" ind1=\" \" ind2=\" \"><subfield code=\"a\">Une note</subfield></datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"0\"><subfield code=\"a\">Romans</subfield></datafield>"
       "</record>"))

(def ^:private book (delay (first (:records (convert/to-wemi :marc21 {} marc)))))

;; --- the mutations -----------------------------------------------------------

(defn- first-line [doc pred] (first (filter pred (str/split-lines doc))))

(defn- replace-line [doc line new]
  (str/join "\n" (map #(if (= % line) new %) (str/split-lines doc))))

(def ^:private crm "http://www.cidoc-crm.org/cidoc-crm/")

(def ^:private nt-mutations
  "Mutations of an N-Triples or N-Quads document, line by line."
  {:drop-literal
   (fn [doc] (let [l (first-line doc #(str/includes? % "\""))] (replace-line doc l "")))
   :literal-to-another-predicate
   (fn [doc] (let [l (first-line doc #(str/includes? % "P82_at_some_time_within"))]
               (replace-line doc l (str/replace l "P82_at_some_time_within" "P3_has_note"))))
   :relation-to-another-predicate
   (fn [doc] (let [l (first-line doc #(str/includes? % "P14_carried_out_by"))]
               (replace-line doc l (str/replace l "P14_carried_out_by" "P11_had_participant"))))
   :invented-relation
   (fn [doc] (let [s (first (str/split (first-line doc #(str/includes? % "P14_carried_out_by")) #" "))]
               (str doc "\n" s " <" crm "P14_carried_out_by> <urn:palomar:ent:E39_Actor.0000000000000000> .\n"
                    "<urn:palomar:ent:E39_Actor.0000000000000000> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <" crm "E39_Actor> .")))
   :invented-literal
   (fn [doc] (let [s (first (str/split (first-line doc #(str/includes? % "P82_at_some_time_within")) #" "))]
               (str doc "\n" s " <" crm "P3_has_note> \"invented\" .")))})

(def ^:private turtle-mutations
  {:drop-literal                  #(str/replace-first % "\"Paris\"" "\"\"")
   :literal-to-another-predicate  #(str/replace-first % "crm:P82_at_some_time_within" "crm:P3_has_note")
   :relation-to-another-predicate #(str/replace-first % "crm:P14_carried_out_by" "crm:P11_had_participant")
   :invented-literal              #(str/replace-first % "crm:P82_at_some_time_within \"1862\" ."
                                                      "crm:P82_at_some_time_within \"1862\" ;\n    crm:P3_has_note \"invented\" .")})

(def ^:private jsonld-mutations
  {:drop-literal                  #(str/replace-first % "\"Paris\"" "\"\"")
   :literal-to-another-predicate  #(str/replace-first % "crm:P82_at_some_time_within" "crm:P3_has_note")
   :relation-to-another-predicate #(str/replace-first % "crm:P14_carried_out_by" "crm:P11_had_participant")
   :invented-literal              #(str/replace-first % "\"crm:P82_at_some_time_within\":\"1862\""
                                                      "\"crm:P82_at_some_time_within\":\"1862\",\"crm:P3_has_note\":\"invented\"")})

(defn- swap [s a b] (-> s (str/replace a "\u0000") (str/replace b a) (str/replace "\u0000" b)))

(def ^:private dc-mutations
  {:drop-value     #(str/replace-first % #"<dc:title>[^<]*</dc:title>" "")
   :swap-roles     #(swap % "dc:creator" "dc:subject")
   :invented-value #(str/replace-first % "</metadata>" "<dc:creator>Invented, Person</dc:creator></metadata>")})

(def ^:private mods-mutations
  {:drop-value     #(str/replace-first % #"<note>[^<]*</note>" "")
   :swap-roles     #(str/replace-first % #"<name><namePart>([^<]*)</namePart></name>"
                                       "<subject><name><namePart>$1</namePart></name></subject>")
   :invented-value #(str/replace-first % "</mods>" "<name><namePart>Invented, Person</namePart></name></mods>")})

(def ^:private marc-mutations
  {:drop-value     #(str/replace-first % #"<datafield tag=\"500\"[^\n]*</datafield>" "")
   :swap-roles     #(str/replace-first % "tag=\"100\" ind1=\" \" ind2=\" \"" "tag=\"600\" ind1=\" \" ind2=\"4\"")
   :invented-value #(str/replace-first % "</record>" "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Invented, Person</subfield></datafield></record>")})

(def ^:private cases
  "target → {mutation → output transform}, each on the book record."
  {:ntriples nt-mutations
   :crm      nt-mutations
   :nquads   nt-mutations
   :turtle   turtle-mutations
   :jsonld   jsonld-mutations
   :dc       dc-mutations
   :mods     mods-mutations
   :marc21   marc-mutations})

(def ^:private expected-red
  "The pairs the audit does not see yet (B1). Each leaves this set in the item
   that makes the audit see it; the set is empty at B6."
  #{[:ntriples :literal-to-another-predicate] [:ntriples :invented-relation] [:ntriples :invented-literal]
    [:crm :literal-to-another-predicate] [:crm :invented-relation] [:crm :invented-literal]
    [:nquads :literal-to-another-predicate] [:nquads :invented-relation] [:nquads :invented-literal]
    [:turtle :drop-literal] [:turtle :literal-to-another-predicate]
    [:turtle :relation-to-another-predicate] [:turtle :invented-literal]
    ;; a value a rule derived (a place, a title) is checked in the N-Triples
    ;; family only: dropped from JSON-LD, it goes unseen
    [:jsonld :drop-literal] [:jsonld :literal-to-another-predicate] [:jsonld :relation-to-another-predicate] [:jsonld :invented-literal]
    [:dc :swap-roles] [:dc :invented-value]
    [:mods :swap-roles] [:mods :invented-value]
    [:marc21 :swap-roles] [:marc21 :invented-value]})

;; --- the audit, honest and mutated --------------------------------------------

(defn- flagged
  "What the audit of `record` to `to` flags: unaccounted values, relations, and
   inventions; nil when it flags nothing."
  [to record]
  (let [a (fid/audit-record to record)]
    (not-empty (concat (:unaccounted a) (get-in a [:relations :unaccounted]) (:invented a)
                       (get-in a [:relations :invented])))))

(defn- with-mutation [to f thunk]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [render] (comp f render)))]
      (thunk))))

(deftest every-mutation-changes-the-output
  (doseq [[to ms] cases [m f] ms]
    (let [out (:output (convert/export-records to [@book] {:with-proposals? true}))]
      (is (not= out (f out)) (str to " " m " must change the output")))))

(deftest the-honest-exports-pass
  (doseq [to (keys cases)]
    (is (nil? (flagged to @book)) (str to ": the honest export is flagged"))))

(deftest the-audit-sees-a-wrong-exporter
  (doseq [[to ms] cases [m f] ms]
    (let [seen (some? (with-mutation to f #(flagged to @book)))]
      (if (contains? expected-red [to m])
        (is (not seen) (str [to m] " is seen now: take it out of expected-red"))
        (is seen (str [to m] " is not seen by the audit"))))))
