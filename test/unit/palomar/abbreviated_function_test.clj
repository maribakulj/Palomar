(ns palomar.abbreviated-function-test
  "A MARC 21 function term is read as the source writes it (ADR 0166): the
   abbreviations of AACR2 (\"ed.\", \"comp.\", \"tr.\") are the terms they
   abbreviate, so an editor in a 100 is an editor, never the Work's author.
   A term Palomar does not know is a function it cannot read, not the
   absence of one: its agent is no author, a contributor in Dublin Core and
   MODS, creates nothing in RDF or Linked Art, and the term is reported."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.mentions :as mentions]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       (apply str fields)
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Die Urkunden</subfield></datafield>"
       "</record></collection>"))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private editor (marcxml (field "100" "1" " " "a" "Mitzschke, Gustav Adolf," "e" "ed.")))
(def ^:private compiler (marcxml (field "100" "1" " " "a" "Muller, Hans," "e" "comp.")))
(def ^:private unknown (marcxml (field "100" "1" " " "a" "Muller, Hans," "e" "redactor-in-chief.")))
(def ^:private author (marcxml (field "100" "1" " " "a" "Muller, Hans," "e" "author.")))
(def ^:private coded (marcxml (field "100" "1" " " "a" "Muller, Hans," "4" "aut")))

(defn- out [to src] (:output (convert/convert {:from :marc21 :to to :source src})))

(defn- created-by [src]
  (let [la (json/read-str (out :linked-art src))]
    (mapcat (fn [p] (get-in p ["created_by" "carried_out_by"])) (cons la (get la "used_for")))))

(deftest an-abbreviated-term-is-the-term
  (is (= #{"edt"} (set (mentions/attested-relators {:source {:format :marc21} :roles ["ed."] :relators []}))))
  (is (= #{"com"} (set (mentions/attested-relators {:source {:format :marc21} :roles ["comp."] :relators []}))))
  (is (= #{"trl"} (set (mentions/attested-relators {:source {:format :marc21} :roles ["tr."] :relators []}))))
  (testing "a code is no term"
    (is (= ["aut"] (mentions/attested-relators {:source {:format :marc21} :roles ["aut"] :relators ["aut"]})))))

(deftest an-editor-in-a-main-entry-is-no-author
  (testing "Dublin Core and MODS write the editor a contributor"
    (let [dc (out :dc editor)]
      (is (str/includes? dc "<dc:contributor>Mitzschke, Gustav Adolf,</dc:contributor>") dc)
      (is (not (str/includes? dc "dc:creator")) dc)))
  (testing "Linked Art and RDF create nothing by the editor"
    (is (empty? (created-by editor)) (out :linked-art editor))
    (is (not (re-find #"F28_Expression_Creation\.[0-9a-f]+> <[^>]*P14_carried_out_by" (out :ntriples editor)))
        "the editor has a part in the creation, and carries it not out (ADR 0199)"))
  (testing "MARC 21 writes the editor's function"
    (is (str/includes? (out :marc21 editor) "<subfield code=\"4\">edt</subfield>") (out :marc21 editor)))
  (testing "a compiler is an author (RDA's compiler creates the Work)"
    (is (seq (created-by compiler)))))

(deftest an-unknown-term-is-no-author
  (let [dc (out :dc unknown)]
    (is (str/includes? dc "<dc:contributor>Muller, Hans,</dc:contributor>") dc)
    (is (not (str/includes? dc "dc:creator")) dc))
  (is (empty? (created-by unknown)) (out :linked-art unknown))
  (testing "a known author term and a code stay an author"
    (doseq [src [author coded]]
      (is (seq (created-by src)) (out :linked-art src))
      (is (str/includes? (out :dc src) "<dc:creator>Muller, Hans")))))

(deftest every-target-is-faithful
  (doseq [src [editor compiler unknown author]
          to [:dc :mods :marc21 :linked-art :ntriples]]
    (testing to
      (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source src})))))))
