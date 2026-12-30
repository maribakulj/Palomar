(ns palomar.name-title-subject-test
  "A subject heading that names a work by its author and title (a 600,
   610 or 611 with a `$t`, a UNIMARC 600 or 601 with a `$t`) is a work,
   not a person or a body (ADR 0148): Linked Art refers to it as a
   `PropositionalObject`, never a `Person` or a `Group`. MARC 21 writes a
   MARC 21 source's subject field with its own subfields, its dates in
   `$d` and its title in `$t`; from another source, a heading of several
   parts written in one `$a` is reported."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- unimarc [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str (for [[tag ind1 ind2 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private hamlet (marcxml (field "600" "1" "0" "a" "Shakespeare, William," "d" "1564-1616." "t" "Hamlet.")))
(def ^:private constitution (marcxml (field "610" "1" "0" "a" "United States." "t" "Constitution." "p" "1st Amendment.")))
(def ^:private person (marcxml (field "600" "1" "0" "a" "Cooper, James Fenimore," "d" "1789-1851.")))
(def ^:private um-hamlet (unimarc ["600" " " "1" "a" "Shakespeare" "b" "William" "f" "1564-1616" "t" "Hamlet"]))

(defn- about [src]
  (get (json/read-str (:output (convert/convert {:from (if (= src um-hamlet) :unimarc :marc21) :to :linked-art :source src}))) "about"))

(deftest a-name-title-subject-is-a-work
  (doseq [[label src] [["600 $t" hamlet] ["610 $t" constitution] ["UNIMARC 600 $t" um-hamlet]]]
    (testing label
      (let [ts (set (map #(get % "type") (about src)))]
        (is (= #{"PropositionalObject"} ts) (pr-str (about src))))))
  (testing "a person's heading without a title is still a person"
    (is (= #{"Person"} (set (map #(get % "type") (about person)))))))

(deftest the-audit-flags-a-name-title-subject-typed-a-person
  (let [real (var-get #'convert/exporters)
        typed (fn [f] (with-redefs [convert/exporters (update-in real [:linked-art :render] (fn [render] (comp f render)))]
                        (fid/verdict (fid/audit {:from :marc21 :to :linked-art :source hamlet}))))]
    (is (= :faithful (typed identity)))
    (is (= :flagged (typed #(str/replace % "\"PropositionalObject\"" "\"Person\""))))))

(deftest marc21-writes-a-marc21-subject-with-its-own-subfields
  (let [out (:output (convert/convert {:from :marc21 :to :marc21 :source hamlet}))]
    (is (str/includes? out "<datafield tag=\"600\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Shakespeare, William,</subfield><subfield code=\"d\">1564-1616.</subfield><subfield code=\"t\">Hamlet.</subfield></datafield>") out))
  (let [out (:output (convert/convert {:from :marc21 :to :marc21 :source person}))]
    (is (str/includes? out "<subfield code=\"a\">Cooper, James Fenimore,</subfield><subfield code=\"d\">1789-1851.</subfield>") out)))

(deftest a-heading-of-several-parts-in-one-subfield-is-reported
  (let [{:keys [output]} (convert/convert {:from :unimarc :to :marc21 :source um-hamlet})
        r      (first (:records (convert/to-wemi :unimarc {} um-hamlet)))
        losses ((get-in (var-get #'convert/exporters) [:marc21 :losses]) r)]
    (is (str/includes? output "Hamlet") output)
    (is (some #(and (= :canon/subject (dx/loss-source-field %))
                    (str/includes? (str (:message %)) "one subfield"))
              losses)
        (pr-str (map :detail losses)))
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to :marc21 :source um-hamlet}))))))

(deftest mods-writes-it-as-a-title-and-says-so
  (let [{:keys [output]} (convert/convert {:from :marc21 :to :mods :source hamlet})
        r      (first (:records (convert/to-wemi :marc21 {} hamlet)))
        losses ((get-in (var-get #'convert/exporters) [:mods :losses]) r)]
    (is (str/includes? output "<titleInfo><title>Shakespeare, William, 1564-1616. Hamlet.</title></titleInfo>") output)
    (is (some #(str/includes? (str (:message %)) "a name and a title") losses))))
