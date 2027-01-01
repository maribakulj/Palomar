(ns palomar.title-part-test
  "A title with a part is the title of the part: MARC 21 245 `$a $n $p`,
   UNIMARC 200 `$a $h $i`, INTERMARC 245 `$a $h $i` are one title (ADR
   0151). \"Annual report.\" alone names the publication the part belongs
   to, another resource. MARC 21 writes each part in its own subfield; MODS
   and Dublin Core write the parts as their own (ADR 0192)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- mxc [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbt1\" type=\"Bibliographic\">"
       (if (= "UNIMARC" fmt) "<mxc:leader>     cam  22        450 </mxc:leader>" "<mxc:leader>00527c0 m 2200027 a 45a </mxc:leader>")
       "<mxc:controlfield tag=\"001\">FRBNFt1</mxc:controlfield>"
       (apply str (for [[tag ind1 ind2 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private sources
  {:marc21    [(marcxml (field "245" "1" "0" "a" "Annual report." "n" "Part 2," "p" "Statistics /" "c" "by Louis."))
               "Annual report. Part 2, Statistics /"
               "<dc:title>Annual report. Part 2, Statistics</dc:title>"
               "<title>Annual report.</title><partNumber>Part 2</partNumber><partName>Statistics</partName>"]
   :unimarc   [(mxc "UNIMARC" ["200" "1" " " "a" "Aspasie" "h" "Acte 2" "i" "Le tombeau"])
               "Aspasie. Acte 2. Le tombeau"
               ;; ISBD introduces a part's name after its number by a comma
               "<dc:title>Aspasie. Acte 2, Le tombeau</dc:title>"
               "<title>Aspasie</title><partNumber>Acte 2</partNumber><partName>Le tombeau</partName>"]
   :intermarc [(mxc "INTERMARC" ["245" "1" " " "a" "Histoire naturelle des serpens" "h" "Tome second"])
               "Histoire naturelle des serpens. Tome second"
               "<dc:title>Histoire naturelle des serpens. Tome second</dc:title>"
               "<title>Histoire naturelle des serpens</title><partNumber>Tome second</partNumber>"]})

(defn- titles [from src]
  (set (keep #(when (and (= :canon/title (:predicate %)) (string? (:value %))) (:value %))
             (:assertions (first (:records (convert/to-wemi from {} src)))))))

(deftest a-title-with-a-part-is-the-part-s-title
  (doseq [[from [src t]] sources]
    (is (= #{t} (titles from src)) (name from))))

(deftest titles-repeated-without-a-part-are-each-a-title
  (is (= #{"Deux boucles" "Femme en parure"}
         (titles :unimarc (mxc "UNIMARC" ["200" "1" " " "a" "Deux boucles" "a" "Femme en parure"])))))

(deftest every-target-writes-the-part
  (doseq [[from [src t & written]] sources to [:dc :mods :linked-art :ntriples]]
    (testing [from to]
      (let [out (:output (convert/convert {:from from :to to :source src}))
            t   (str/replace t #"\s*/$" "")]
        (is (str/includes? out (get (zipmap [:dc :mods] written) to t)) out)
        (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src}))))))))

(deftest marc21-writes-a-marc21-title-in-its-subfields
  (let [[src] (sources :marc21)
        out (:output (convert/convert {:from :marc21 :to :marc21 :source src}))]
    (is (str/includes? out "<subfield code=\"a\">Annual report.</subfield><subfield code=\"n\">Part 2,</subfield><subfield code=\"p\">Statistics /</subfield>") out)
    (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to :marc21 :source src}))))))

(deftest marc21-writes-a-bnf-title-s-parts-in-their-subfields
  (doseq [[from fields] {:unimarc   ["Aspasie." ["n" "Acte 2,"] ["p" "Le tombeau"]]
                         :intermarc ["Histoire naturelle des serpens." ["n" "Tome second"]]}]
    (testing from
      (let [[src] (sources from)
            out   (:output (convert/convert {:from from :to :marc21 :source src}))
            [a & parts] fields]
        (is (str/includes? out (apply str (for [[c v] (cons ["a" a] parts)] (str "<subfield code=\"" c "\">" v "</subfield>")))) out)
        (is (= :faithful (fid/verdict (fid/audit {:from from :to :marc21 :source src}))))))))

(deftest a-title-s-parts-are-in-the-field-s-order
  ;; the name of a part before its number: the record's own order, not the
  ;; subfield codes' (a series of births, its first volume)
  (is (= #{"Schleithal. Les naissances. Tome 1. De 1792-1820"}
         (titles :intermarc (mxc "INTERMARC" ["245" "1" " " "a" "Schleithal" "i" "Les naissances" "h" "Tome 1" "i" "De 1792-1820"]))))
  (is (= #{"Schleithal. Les naissances. Tome 1. De 1792-1820"}
         (titles :unimarc (mxc "UNIMARC" ["200" "1" " " "a" "Schleithal" "i" "Les naissances" "h" "Tome 1" "i" "De 1792-1820"]))))
  (is (= #{"Encyclopédie. Supplément, 2"}
         (titles :marc21 (marcxml (field "245" "1" "0" "a" "Encyclopédie." "p" "Supplément," "n" "2"))))))
