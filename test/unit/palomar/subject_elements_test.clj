(ns palomar.subject-elements-test
  "In a BnF record a 6XX `$3` identifies the run of subfields after it, up to
   the next: an element of the heading, or, alone at the head of the field,
   the heading (ADR 0230). An index term is not what the resource is about,
   and a form is of the level its vocabulary states, or of none."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.subjects :as subjects]))

(defn- mxc
  "A BnF record of `fmt` (`:intermarc`, `:unimarc`), each field `[tag inds code value …]`."
  [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" (str/upper-case (name fmt)) "\" id=\"ark:/12148/cbe1\" type=\"Bibliographic\">"
       (if (= :unimarc fmt) "<mxc:leader>     cam  22        450 </mxc:leader>" "<mxc:leader>00527c0 m 2200027 a 45a </mxc:leader>")
       "<mxc:controlfield tag=\"001\">FRBNFe1</mxc:controlfield>"
       (apply str (for [[tag inds & sfs] (cons [(if (= :unimarc fmt) "200" "245") "1 " "a" "Le livre"] fields)]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- pivot [fmt src] (first (:records (convert/to-wemi fmt {} src))))
(defn- export [to r] (convert/export-records to [r] {}))
(defn- out [to r] (:output (export to r)))

(defn- lost
  "The values the export of `r` to `to`, or the reading of its source, declares lost of `field`."
  [to r field]
  (set (keep #(when (= field (dx/loss-source-field %)) (get-in % [:detail :loss/value]))
             (concat (:loss (export to r)) (dx/losses (:diagnostics r))))))

(defn- verdict
  ([to r] (verdict to r identity))
  ([to r mutate]
   (let [real (var-get #'convert/exporters)]
     (with-redefs [convert/exporters (update-in real [to :render] (fn [f] (comp mutate f)))]
       (fid/verdict (fid/audit-record to r))))))

(def ^:private targets [:marc21 :mods :dc :ntriples :turtle :linked-art])

(defn- crm-triples [r]
  (for [l (str/split-lines (out :ntriples r))
        :let [[_ s p o] (re-matches #"<([^>]+)> <[^>]*[/#]([^>/#]+)> (?:<([^>]+)>|\"(.*)\").* \." l)
              [_ _ _ _ v] (re-matches #"<([^>]+)> <[^>]*[/#]([^>/#]+)> (?:<([^>]+)>|\"(.*)\").* \." l)]
        :when s]
    [s p (or o v)]))

(defn- of [ts s p] (set (for [[s2 p2 o] ts :when (and (= s s2) (= p p2))] o)))
(defn- named [ts v]
  (set (for [[a p x] ts :when (and (= "P190_has_symbolic_content" p) (= v x))
             [n p2 o] ts :when (and (= "P1_is_identified_by" p2) (= a o))] n)))

(def ^:private compound
  {:unimarc   (mxc :unimarc ["606" "  " "3" "13318420" "a" "Fouilles archéologiques" "3" "11951872" "y" "Manching (Allemagne)" "2" "rameau"])
   :intermarc (mxc :intermarc ["606" "  " "3" "13318420" "a" "Fouilles archéologiques" "3" "11951872" "y" "Manching" "g" "Allemagne"])})

(def ^:private heading "Fouilles archéologiques -- Manching (Allemagne)")

(deftest a-number-before-each-element-is-that-element-s
  (doseq [[fmt src] compound]
    (testing (name fmt)
      (let [r (pivot fmt src) [s] (subjects/occurrences r)]
        (is (= heading (:heading s)))
        (is (nil? (:id s)) "the heading has no identifier of its own")
        (is (= {0 "13318420" 1 "11951872"} (:element-ids s)))
        (testing "RDF: each number on its element's node, and RAMEAU lists the elements, not the heading"
          (let [ts (crm-triples r) node (first (named ts heading))
                place (first (named ts "Manching (Allemagne)")) topic (first (named ts "Fouilles archéologiques"))
                lists (set (for [[_ p o] ts :when (= "P71_lists" p)] o))]
            (is (empty? (named ts nil)))
            (is (= 1 (count (of ts node "P1_is_identified_by"))) "its heading alone")
            (is (contains? (named ts "11951872") place))
            (is (contains? (named ts "13318420") topic))
            (is (= #{place topic} lists))
            (is (= #{place topic} (set (mapcat #(of ts % "P15_was_influenced_by") (of ts node "P94i_was_created_by")))))))
        (testing "MARC 21 and Linked Art have no place for an element's number: each is declared, under the field of the source it is in"
          (is (not (str/includes? (out :marc21 r) "11951872")))
          (doseq [to [:marc21 :linked-art]]
            (is (= #{{:order 0 :id "13318420"} {:order 1 :id "11951872"}} (lost to r (keyword (name fmt) "f606_3"))) to)))
        (testing "MODS has the ARK of each on its element"
          (is (re-find #"<topic valueURI=\"[^\"]*cb13318420.\">Fouilles archéologiques</topic><geographic valueURI=\"[^\"]*cb11951872.\">" (out :mods r)))
          (is (empty? (lost :mods r (keyword (name fmt) "f606_3")))))
        (doseq [to targets] (is (= :faithful (verdict to r)) to))))))

(deftest one-number-before-the-whole-heading-is-the-heading-s
  (let [r (pivot :unimarc (mxc :unimarc ["606" "  " "3" "11977690" "a" "Adolescents" "x" "Psychothérapie" "2" "rameau"]))
        [s] (subjects/occurrences r) ts (crm-triples r)]
    (is (= "11977690" (:id s)))
    (is (= {} (:element-ids s)))
    (is (str/includes? (out :marc21 r) "<subfield code=\"0\">(FrPBN)11977690</subfield>"))
    (is (= (named ts "Adolescents -- Psychothérapie") (set (for [[_ p o] ts :when (= "P71_lists" p)] o))))
    (is (= :faithful (verdict :ntriples r)))))

(deftest a-number-amid-a-heading-with-no-other-is-of-nothing-stated
  (let [r   (pivot :unimarc (mxc :unimarc ["606" "  " "a" "Gravure" "3" "11951872" "y" "France"]))
        [s] (subjects/occurrences r)]
    (is (nil? (:id s)))
    (is (= {} (:element-ids s)))
    (doseq [to targets]
      (is (some #(= :unimarc/f606_3 (dx/loss-source-field %)) (:loss (export to r))) to)
      (is (= :faithful (verdict to r)) to))))

(deftest a-number-moved-is-seen
  (testing "the place's number on the heading's node"
    (let [r    (pivot :unimarc (:unimarc compound)) ts (crm-triples r)
          id   (first (for [[a p v] ts :when (and (= "P190_has_symbolic_content" p) (= "11951872" v))] a))
          node (first (named ts heading)) place (first (named ts "Manching (Allemagne)"))]
      (is (= :flagged (verdict :ntriples r #(str/replace % (str "<" place "> <http://www.cidoc-crm.org/cidoc-crm/P1_is_identified_by> <" id ">")
                                                         (str "<" node "> <http://www.cidoc-crm.org/cidoc-crm/P1_is_identified_by> <" id ">")))))))
  (testing "an element's number written in MARC 21 as the heading's"
    (is (= :flagged (verdict :marc21 (pivot :unimarc (:unimarc compound))
                             #(str/replace % "<subfield code=\"a\">Fouilles" "<subfield code=\"0\">13318420</subfield><subfield code=\"a\">Fouilles"))))))

(deftest a-coded-period-is-read-by-its-label-and-its-bounds-are-declared
  (let [r (pivot :intermarc (mxc :intermarc ["606" "  " "3" "11933281" "a" "Gravure" "z" "+* 1601......- 1700......+:XVIIe siècle:"]))]
    (is (= ["Gravure -- XVIIe siècle"] (map :heading (subjects/occurrences r))))
    (doseq [to targets]
      (is (contains? (lost to r :intermarc/f606_z) "1601......- 1700......") to))))

;; --- index terms -------------------------------------------------------------

(defn- marc21 [& fields]
  (pivot :marc21 (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 i 4500</leader><controlfield tag=\"001\">t1</controlfield>"
                      (apply str (for [[tag inds & sfs] (cons ["245" "00" "a" "Le livre"] fields)]
                                   (str "<datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
                                        (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>")))
                      "</record>")))

(defn- texts-of-type
  "The texts that refer to the resource and have a type of that label."
  [ts label]
  (set (for [t (named ts label) [s p o] ts :when (and (= "P2_has_type" p) (= t o))
             v (of ts s "P190_has_symbolic_content")] v)))

(deftest an-index-term-is-not-what-the-resource-is-about
  (doseq [[label r] {"MARC 21 653"   (marc21 ["653" "  " "a" "Estampe"])
                     "UNIMARC 610"   (pivot :unimarc (mxc :unimarc ["610" "0 " "a" "Estampe"]))
                     "INTERMARC 619" (pivot :intermarc (mxc :intermarc ["619" "  " "a" "Estampe"]))}]
    (testing label
      (let [ts (crm-triples r)]
        (is (not-any? #(= "P129_is_about" (second %)) ts))
        (is (= #{"Estampe"} (texts-of-type ts "Index Term"))))
      (is (str/includes? (out :marc21 r) "tag=\"653\""))
      (is (str/includes? (out :mods r) "<topic>Estampe</topic>") "MODS's subject, as the Library of Congress maps a 653")
      (is (str/includes? (out :dc r) "<dc:subject>Estampe</dc:subject>") "Dublin Core's subject is keywords too")
      (doseq [to targets] (is (= :faithful (verdict to r)) to)))))

(deftest a-code-of-a-trade-list-is-no-topic
  (let [r (marc21 ["653" "  " "a" "(BISAC Subject Heading)FIC027000"] ["653" "  " "a" "(Produktform (spezifisch))Paper over boards"]
                  ["653" "  " "a" "(Re)constructions"])]
    (is (= #{"(BISAC Subject Heading)FIC027000" "(Produktform (spezifisch))Paper over boards"}
           (set (map :heading (filter subjects/trade-code? (subjects/occurrences r))))))
    (is (str/includes? (out :dc r) "<dc:description>(BISAC Subject Heading)FIC027000</dc:description>"))
    (is (str/includes? (out :dc r) "<dc:subject>(Re)constructions</dc:subject>"))
    (is (str/includes? (out :mods r) "<note type=\"index term\">(BISAC Subject Heading)FIC027000</note>"))
    (is (str/includes? (out :marc21 r) "<datafield tag=\"653\" ind1=\" \" ind2=\" \"><subfield code=\"a\">(BISAC Subject Heading)FIC027000"))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))

(deftest an-index-term-written-as-a-subject-is-seen
  (let [r (marc21 ["653" "  " "a" "Estampe"])]
    (is (= :flagged (verdict :marc21 r #(str/replace % "<datafield tag=\"653\" ind1=\" \" ind2=\" \">" "<datafield tag=\"650\" ind1=\" \" ind2=\"4\">"))))
    (testing "another term than the record's"
      (is (= :flagged (verdict :ntriples r #(str/replace % "\"Estampe\"" "\"Affiche\"")))))))

;; --- the level of a form ------------------------------------------------------

(deftest a-form-is-of-the-level-its-vocabulary-states
  (let [r  (marc21 ["655" " 7" "a" "CD-ROM" "2" "gnd-carrier"] ["655" " 7" "a" "Hörbuch" "2" "gnd-content"] ["655" " 7" "a" "Affiches" "2" "gmgpc"])
        ts (crm-triples r)
        f3 (first (for [[s p o] ts :when (and (= "type" p) (str/ends-with? o "F3_Manifestation"))] s))
        f2 (first (for [[s p o] ts :when (and (= "type" p) (str/ends-with? o "F2_Expression"))] s))]
    (testing "a carrier is the publication's, a content the text's"
      (is (contains? (of ts f3 "P2_has_type") (first (named ts "CD-ROM"))))
      (is (contains? (of ts f2 "P2_has_type") (first (named ts "Hörbuch"))))
      (is (not (contains? (of ts f2 "P2_has_type") (first (named ts "CD-ROM"))))))
    (testing "one whose vocabulary does not tell is a term applied to the resource, of neither"
      (let [n (first (named ts "Affiches"))]
        (is (some? n))
        (is (not (contains? (into (of ts f2 "P2_has_type") (of ts f3 "P2_has_type")) n)))
        (is (= #{"Affiches"} (texts-of-type ts "Genre or Form Term")))))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))
