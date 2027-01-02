(ns palomar.uniform-title-whole-test
  "A uniform title is its whole access point (ADR 0155): MARC 21 240 `$a
   Poems. $k Selections. $l English` is \"Poems. Selections. English\", not
   \"Poems.\", which names the complete work; UNIMARC 500 `$a Messa
   concertata $s Op. 5, no 1 $u Ré majeur` keeps its designation and key.
   The subfields are joined in the field's order."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(defn- field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc21
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader><controlfield tag=\"001\">u1</controlfield>"
       (field "100" "1" " " "a" "Poe, Edgar Allan,")
       (field "240" "1" "0" "a" "Poems." "k" "Selections." "l" "English")
       (field "245" "1" "0" "a" "Selected poems /")
       "</record></collection>"))

(def ^:private marc21-order
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cjm a2200000 i 4500</leader><controlfield tag=\"001\">u2</controlfield>"
       (field "240" "1" "0" "a" "Symphonies," "m" "organ," "n" "no. 5")
       (field "245" "1" "0" "a" "Symphony no. 5")
       "</record></collection>"))

(def ^:private unimarc
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbu1\" type=\"Bibliographic\">"
       "<mxc:leader>     cjm  22        450 </mxc:leader><mxc:controlfield tag=\"001\">FRBNFu1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Messe</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"500\" ind1=\"1\" ind2=\"0\"><mxc:subfield code=\"3\">15064480</mxc:subfield>"
       "<mxc:subfield code=\"a\">Messa concertata</mxc:subfield><mxc:subfield code=\"s\">Op. 5, no 1</mxc:subfield>"
       "<mxc:subfield code=\"u\">Ré majeur</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- uniform [from src]
  (set (keep #(when (and (= :canon/uniform-title (:predicate %)) (string? (:value %))) (:value %))
             (:assertions (first (:records (convert/to-wemi from {} src)))))))

(deftest a-uniform-title-is-its-whole-access-point
  (is (= #{"Poems. Selections. English"} (uniform :marc21 marc21)))
  (is (= #{"Symphonies, organ, no. 5"} (uniform :marc21 marc21-order)) "in the field's order")
  (is (= #{"Messa concertata. Op. 5, no 1. Ré majeur"} (uniform :unimarc unimarc))))

(deftest marc21-writes-a-marc21-uniform-title-in-its-subfields
  (let [out (:output (convert/convert {:from :marc21 :to :marc21 :source marc21}))]
    (is (str/includes? out "<subfield code=\"a\">Poems.</subfield><subfield code=\"k\">Selections.</subfield><subfield code=\"l\">English</subfield>") out)))

(deftest every-target-is-faithful
  (doseq [[from src] [[:marc21 marc21] [:marc21 marc21-order] [:unimarc unimarc]]
          to [:dc :mods :marc21 :linked-art :ntriples]]
    (testing [from to]
      (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src})))))))

(deftest a-uniform-title-whose-elements-are-in-one-place-is-reported
  (let [r      (first (:records (convert/to-wemi :unimarc {} unimarc)))
        losses ((get-in (var-get #'convert/exporters) [:mods :losses]) r)]
    (is (some #(and (= :canon/uniform-title (dx/loss-source-field %)) (str/includes? (str (:message %)) "not told apart")) losses))))

(deftest the-work-is-named-by-its-work-part
  (testing "a translation's selection is an expression of the work its $a names"
    (let [r     (first (:records (convert/to-wemi :marc21 {} marc21)))
          r33   (fn [kind] (set (for [e (:entities r) :when (= kind (:kind e))
                                      a (:assertions r) :when (and (= (:id e) (:subject a)) (= :lrmoo/R33_has_string (:predicate a)))]
                                  (:value a))))]
      (is (= #{"Poems."} (r33 :lrmoo/F1_Work)))
      (is (= #{"Poems. Selections. English"} (r33 :lrmoo/F2_Expression)))))
  (testing "a musical work keeps its medium and number"
    (let [r (first (:records (convert/to-wemi :marc21 {} (str/replace marc21-order "<controlfield tag=\"001\">u2</controlfield>"
                                                                      "<controlfield tag=\"001\">u2</controlfield><datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Widor, Charles-Marie,</subfield></datafield>"))))]
      (is (some #(and (= :lrmoo/R33_has_string (:predicate %)) (= "Symphonies, organ, no. 5" (:value %))) (:assertions r))))))
