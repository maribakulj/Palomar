(ns palomar.fidelity-mutation-test
  "Does the fidelity audit see an exporter that gets it wrong?.
   Each target's exporter is wrapped with a mutation of its
   output — a value dropped, a value or relation moved to another predicate,
   roles swapped, a fact invented — and the audit must flag the mutated
   output where it passed the honest one.

   The pairs the audit cannot see yet are listed in `expected-red`, and pinned
   as undetected: a pair leaves the list when a later item (B2-B5) makes the
   audit see it (the list is empty since B4).
   Nothing is skipped silently."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.walk :as walk]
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

(def ^:private painting
  "A museum object (LIDO, the Städel's portrait by Nicolaes Maes): the record
   the Linked Art mutations are made on."
  (delay (first (:records (convert/to-wemi :lido {} (slurp "test/fixtures/documentary/lido/staedel-lido-wrap.xml"))))))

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
  "Mutations of a Turtle or TriG document (the same statements, TriG's indented)."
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
   :invented-value #(str/replace-first % "</metadata>" "<dc:creator>Invented, Person</dc:creator></metadata>")
   ;; a role changed, or a value written in a second role besides its own
   ;; (remediation 2026-12-17, B1): the string stays, the role does not
   :role-changed    #(str/replace % "dc:creator>" "dc:contributor>")
   :role-duplicated #(str/replace-first % "</metadata>" "<dc:subject>Hugo, Victor</dc:subject></metadata>")})

(def ^:private mods-mutations
  {:drop-value     #(str/replace-first % #"<note>[^<]*</note>" "")
   :swap-roles     #(str/replace-first % #"<name(?: [^>]*)?><namePart>([^<]*)</namePart>(?:<role>.*?</role>)?</name>"
                                       "<subject><name><namePart>$1</namePart></name></subject>")
   ;; the creator's role term dropped: a bare name, of no stated role (ADR 0082)
   :role-changed    #(str/replace % #"<role><roleTerm[^>]*>creator</roleTerm></role>" "")
   :invented-value #(str/replace-first % "</mods>" "<name><namePart>Invented, Person</namePart></name></mods>")
   :role-duplicated #(str/replace-first % "</mods>" "<subject><name><namePart>Hugo, Victor</namePart></name></subject></mods>")
   :title-to-alternative #(str/replace-first % "<titleInfo>" "<titleInfo type=\"alternative\">")})

(def ^:private marc-mutations
  {:drop-value     #(str/replace-first % #"<datafield tag=\"500\"[^\n]*</datafield>" "")
   :swap-roles     #(str/replace-first % #"tag=\"100\" ind1=\"(.)\" ind2=\" \"" "tag=\"600\" ind1=\"$1\" ind2=\"4\"")
   :invented-value #(str/replace-first % "</record>" "<datafield tag=\"700\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Invented, Person</subfield></datafield></record>")
   :role-changed    #(str/replace % "tag=\"100\"" "tag=\"700\"")
   :role-duplicated #(str/replace-first % "</record>" "<datafield tag=\"600\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Hugo, Victor</subfield></datafield></record>")})

(defn- on-object
  "Apply `f` to the HumanMadeObject document of a Linked Art output (one JSON
   document per line)."
  [doc f]
  (str/join "\n" (for [l (str/split-lines doc)]
                   (let [d (json/read-str l)]
                     (if (= "HumanMadeObject" (get d "type")) (json/write-str (f d)) l)))))

(defn- relabel
  "Each `_label` `a` under `d` becomes `b`, and `b` becomes `a`."
  [d a b]
  (walk/postwalk #(if (and (map-entry? %) (= "_label" (key %)))
                    (cond (= a (val %)) [(key %) b] (= b (val %)) [(key %) a] :else %)
                    %)
                 d))

(def ^:private linked-art-mutations
  "Mutations of the painting's Linked Art: its actor, material, technique and
   types moved between roles, a value dropped or invented."
  {:drop-value          #(on-object % (fn [d] (update d "made_of" (comp vec rest))))
   :swap-roles          #(on-object % (fn [d] (relabel d "Maes, Nicolaes" "Städel Museum")))
   :material-to-technique #(on-object % (fn [d] (relabel d "canvas" "oil")))
   :type-to-subject     #(on-object % (fn [d] (-> d
                                                  (update "classified_as" (comp vec rest))
                                                  (assoc "represents" [(first (get d "classified_as"))]))))
   :invented-value      #(on-object % (fn [d] (update-in d ["produced_by" "carried_out_by"] conj
                                                         {"type" "Person" "_label" "Invented, Person"})))
   ;; remediation 2026-12-17, B2: a value written in a second role besides its
   ;; own, a production's dates swapped, the title written as a statement
   :role-duplicated     #(on-object % (fn [d] (update d "classified_as" conj
                                                      {"type" "Type" "_label" "Maes, Nicolaes"})))
   :dates-swapped       #(swap % "begin_of_the_begin" "end_of_the_end")
   ;; D6: the maker said to be what the object is about, on the object itself
   :maker-also-about    #(on-object % (fn [d] (update d "about" (fnil conj [])
                                                      (first (get-in d ["produced_by" "carried_out_by"])))))
   :name-to-statement   #(on-object % (fn [d] (-> d
                                                  (assoc "referred_to_by" (vec (concat (get d "referred_to_by")
                                                                                       (filter (fn [n] (= "Name" (get n "type"))) (get d "identified_by")))))
                                                  (update "identified_by" (fn [ns] (vec (remove (fn [n] (= "Name" (get n "type"))) ns)))))))})

(def ^:private manifest
  "A IIIF manifest with a label, a summary and metadata (the IIIF Cookbook's
   book): the record the IIIF mutations are made on."
  (delay (first (:records (convert/to-wemi :iiif {} (slurp "test/fixtures/documentary/iiif/manifest_book_simple.json"))))))

(def ^:private iiif-mutations
  "Mutations of a IIIF manifest (remediation 2026-12-17, B3): a field's value
   moved to another field, the strings all kept."
  {:label-summary-swapped #(swap % "\"label\"" "\"summary\"")
   :label-to-metadata     #(str/replace-first % #"\"label\":(\{[^}]*\})"
                                              "\"metadata\":[{\"label\":{\"none\":[\"x\"]},\"value\":$1}]")})

(def ^:private cases
  "target → {mutation → output transform}, each on the book record."
  {:ntriples nt-mutations
   :crm      nt-mutations
   :nquads   nt-mutations
   :turtle   turtle-mutations
   :trig     turtle-mutations
   :jsonld   jsonld-mutations
   :dc       dc-mutations
   :mods     mods-mutations
   :marc21   marc-mutations
   :linked-art linked-art-mutations
   :iiif     iiif-mutations})

(defn- record-for
  "The record a target's mutations are made on."
  [to]
  (case to :linked-art @painting :iiif @manifest @book))

(def ^:private expected-red
  "The pairs the audit does not see. It is empty: the audit sees every
   mutation on every target. A new mutation the audit cannot see goes here,
   never into a skip."
  #{})

;; --- the audit, honest and mutated --------------------------------------------

(defn- flagged
  "What the audit of `record` to `to` flags: unaccounted values, relations, and
   inventions; nil when it flags nothing."
  [to record]
  (let [a (fid/audit-record to record)]
    (not-empty (concat (:unaccounted a) (get-in a [:relations :unaccounted]) (:invented a)
                       (get-in a [:roles :unaccounted])))))

(defn- with-mutation [to f thunk]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [render] (comp f render)))]
      (thunk))))

(deftest every-mutation-changes-the-output
  (doseq [[to ms] cases [m f] ms]
    (let [out (:output (convert/export-records to [(record-for to)] {:with-proposals? true}))]
      (is (not= out (f out)) (str to " " m " must change the output")))))

(deftest the-honest-exports-pass
  (doseq [to (keys cases)]
    (is (nil? (flagged to (record-for to))) (str to ": the honest export is flagged"))))

(deftest the-audit-sees-a-wrong-exporter
  (doseq [[to ms] cases [m f] ms]
    (let [seen (some? (with-mutation to f #(flagged to (record-for to))))]
      (if (contains? expected-red [to m])
        (is (not seen) (str [to m] " is seen now: take it out of expected-red"))
        (is seen (str [to m] " is not seen by the audit"))))))

;; --- a literal's language and datatype ----------------------------------------

(def ^:private titled-in-french
  "A record whose title is in French: the RDF views write it `@fr`."
  (delay (first (:records (convert/to-wemi :dc {:record-id :dc/x1}
                                           (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                                                "<dc:title xml:lang=\"fr\">Le livre</dc:title>"
                                                "<dc:creator>Hugo, Victor</dc:creator></metadata>"))))))

(def ^:private xsd-year "http://www.w3.org/2001/XMLSchema#gYear")

(defn- french [f] [titled-in-french f])
(defn- dated [f] [book f])

(def ^:private literal-mutations
  "A literal's language changed (on the French title), and a datatype given
   to a plain literal (the book's year): the same string, another value
   (review of 2026-12-20)."
  {:ntriples {:language-changed (french #(str/replace % "\"@fr " "\"@de "))
              :datatype-added   (dated #(str/replace-first % "\"1862\" ." (str "\"1862\"^^<" xsd-year "> .")))}
   :nquads   {:language-changed (french #(str/replace % "\"@fr " "\"@de "))
              :datatype-added   (dated #(str/replace-first % "\"1862\" <" (str "\"1862\"^^<" xsd-year "> <")))}
   :turtle   {:language-changed (french #(str/replace % "\"@fr " "\"@de "))
              :datatype-added   (dated #(str/replace-first % "\"1862\" ." (str "\"1862\"^^<" xsd-year "> .")))}
   :trig     {:language-changed (french #(str/replace % "\"@fr " "\"@de "))}
   :jsonld   {:language-changed (french #(str/replace % "\"@language\":\"fr\"" "\"@language\":\"de\""))}})

(deftest the-audit-sees-a-literal-s-language-and-datatype
  (doseq [[to ms] literal-mutations [m [rec f]] ms]
    (is (nil? (flagged to @rec)) (str to ": the honest export is flagged"))
    (let [out (:output (convert/export-records to [@rec] {:with-proposals? true}))]
      (is (not= out (f out)) (str [to m] " must change the output")))
    (is (some? (with-mutation to f #(flagged to @rec))) (str [to m] " is not seen by the audit"))))
