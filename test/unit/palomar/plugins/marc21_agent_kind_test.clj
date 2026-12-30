(ns palomar.plugins.marc21-agent-kind-test
  "The MARC21 export writes an agent in the field of its kind: a person or
   a family a 100/700, a corporate body a 110/710 with its subordinate
   units in `$b`; an agent whose source states no kind a 720 of no kind.
   A MARC21 source's first indicator is kept (ADR 0116)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marc-field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">kind1</controlfield>"
       (marc-field "110" "1" " " "a" "Indiana." "b" "Department of public instruction.")
       (marc-field "245" "1" "0" "a" "Annual report")
       (marc-field "700" "1" " " "a" "Smith, John," "e" "editor.")
       (marc-field "700" "3" " " "a" "Medici, House of," "e" "patron.")
       (marc-field "710" "2" " " "a" "Indiana University." "b" "Library," "e" "publisher.")
       "</record></collection>"))

(defn- im-field [tag & sfs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(def ^:private intermarc
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"InterMARC\" id=\"ark:/12148/cb33721835h\" type=\"Bibliographic\">"
       "<mxc:leader>00374n6 m 22000271h 45a </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF337218350000004</mxc:controlfield>"
       (im-field "110" "a" "France" "b" "Parlement de Paris" "4" "0070")
       (im-field "245" "a" "Arrest de la Cour de Parlement")
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- out [from src] (:output (convert/convert {:from from :to :marc21 :source src})))

(defn- fields-of
  "`[tag ind1 [[code value]…]]` of each datafield of MARCXML `x`."
  [x]
  (for [[_ tag i1 body] (re-seq #"<datafield tag=\"(\d+)\" ind1=\"(.)\" ind2=\".\">(.*?)</datafield>" x)]
    [tag i1 (mapv (fn [[_ c v]] [c v]) (re-seq #"<subfield code=\"(.)\">([^<]*)</subfield>" body))]))

(defn- field [x tag a] (first (filter (fn [[t _ sfs]] (and (= t tag) (= a (second (first sfs))))) (fields-of x))))

(deftest a-corporate-body-is-a-110-or-710
  (let [x (out :marc21 marc)]
    (testing "the main entry is the body's 110, its subordinate unit its $b, its first indicator the source's"
      (is (= ["110" "1" [["a" "Indiana."] ["b" "Department of public instruction."]]]
             (update (field x "110" "Indiana.") 2 #(vec (filter (comp #{"a" "b"} first) %))))
          x))
    (testing "an added body is a 710"
      (is (field x "710" "Indiana University.") x)
      (is (not (re-find #"tag=\"700\"[^\n]*Indiana" x))))
    (testing "a person and a family are 700s, with the source's indicator"
      (is (= "1" (second (field x "700" "Smith, John,"))))
      (is (= "3" (second (field x "700" "Medici, House of,")))))))

(deftest an-intermarc-body-is-a-720-of-a-name-other-than-personal
  ;; INTERMARC does not state the form of a body's name, which a 110's
  ;; first indicator says: it is an uncontrolled name of its kind, its
  ;; units in its $a (ADR 0159)
  (let [x (out :intermarc intermarc)]
    (is (re-find #"tag=\"720\" ind1=\"2\" ind2=\" \"><subfield code=\"a\">France\. Parlement de Paris</subfield>" x) x)
    (is (not (re-find #"tag=\"1[01]0\"" x)) x)
    (is (not (re-find #"tag=\"700\"" x)) x)))

(deftest every-round-trip-is-faithful
  (doseq [[from src] [[:marc21 marc] [:intermarc intermarc]]]
    (let [r (first (:records (convert/to-wemi from {} src)))]
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r [] {:with-proposals? false}))) (name from)))))
