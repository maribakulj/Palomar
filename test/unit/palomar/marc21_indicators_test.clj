(ns palomar.marc21-indicators-test
  "The MARC21 export writes the indicators a source states (ADR 0124). A
   MARC21 source's 245, and the indicator of a subject's form of name, are
   copied from the field they were read from. A UNIMARC name's form
   indicator (its second) says what a MARC21 heading's first does, in the
   same codes, and is written there. With no MARC21 245 to copy, the first
   indicator of 245 says whether a main entry is written (1) or not (0);
   its second, the count of nonfiling characters, is 0 when no mark of the
   source says another (ADR 0247)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- fields
  "tag -> [[ind1 ind2] …] of a MARC21 output."
  [xml]
  (reduce (fn [m [_ tag i1 i2]] (update m tag (fnil conj []) [i1 i2])) {}
          (re-seq #"<datafield tag=\"(\d+)\" ind1=\"(.)\" ind2=\"(.)\"" xml)))

(defn- df [tag ind1 ind2 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc21
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">i1</controlfield>"
       (df "100" "1" " " "a" "Doe, Jane.")
       (df "245" "1" "4" "a" "The book /" "c" "Jane Doe.")
       (df "600" "1" "0" "a" "Doe, John")
       (df "610" "2" "0" "a" "Society of Friends")
       (df "651" " " "0" "a" "Scotland")
       "</record></collection>"))

(defn- mf [tag ind1 ind2 & kvs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(def ^:private unimarc
  (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">"
       "<mxc:record format=\"Unimarc\" type=\"Bibliographic\" id=\"ark:/12148/cb11111111x\">"
       "<mxc:leader>00000cam  2200000   450 </mxc:leader>"
       (mf "200" "1" " " "a" "Les Misérables")
       (mf "700" " " "1" "a" "Hugo" "b" "Victor" "4" "070")
       (mf "702" " " "0" "a" "Ali" "4" "440")
       (mf "712" "0" "2" "a" "Société des amis" "4" "340")
       (mf "600" " " "1" "a" "Dupont" "b" "Jean")
       (mf "601" "0" "2" "a" "Société de géographie")
       "</mxc:record></mxc:collection>"))

(def ^:private untitled-main
  "A UNIMARC record with no main entry."
  (str "<mxc:collection xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\">"
       "<mxc:record format=\"Unimarc\" type=\"Bibliographic\" id=\"ark:/12148/cb22222222x\">"
       "<mxc:leader>00000cam  2200000   450 </mxc:leader>"
       (mf "200" "1" " " "a" "Un titre")
       "</mxc:record></mxc:collection>"))

(defn- out [from source & {:as opts}]
  (:output (convert/convert (merge {:from from :to :marc21 :source source} opts))))

(deftest a-marc21-source-s-indicators-are-kept
  (let [f (fields (out :marc21 marc21))]
    (is (= [["1" "4"]] (f "245")))
    (is (= [["1" "0"]] (f "600")))
    (is (= [["2" "0"]] (f "610")))
    (is (= [[" " "0"]] (f "651")))))

(deftest a-unimarc-form-of-name-is-the-first-indicator
  (let [f (fields (out :unimarc unimarc))]
    (is (= [["1" " "]] (f "100")))
    (is (= [["0" " "]] (f "700")))
    (is (= [["2" " "]] (f "710")))
    (is (some #{["1" "4"]} (f "600")))
    (is (some #{["2" "4"]} (f "610")))))

(deftest with-no-source-245-says-whether-a-main-entry-is-written
  (testing "a MARC21 source's main entry, a UNIMARC one: 1"
    (is (= "1" (ffirst ((fields (out :unimarc unimarc)) "245")))))
  (testing "no main entry: 0, and no nonfiling character its source states"
    (is (= [["0" "0"]] ((fields (out :unimarc untitled-main)) "245")))))

(deftest each-is-faithful
  (doseq [[from src opts] [[:marc21 marc21 {}] [:unimarc unimarc {}] [:unimarc untitled-main {}]]]
    (let [r (first (:records (convert/to-wemi from opts src)))]
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r [] {:with-proposals? false}))) (str from)))))
