(ns palomar.marc-source
  "MARCXML records for tests, of one record each: `marc21`, `unimarc` and
   `intermarc` of their data fields, `[tag+indicators code text ..]`
   (`[\"245 1\" \"a\" \"A title\"]`), and what is made of them."
  (:require [clojure.string :as str]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]))

(defn- escaped [s] (str/escape (str s) {\& "&amp;" \< "&lt;" \> "&gt;"}))

(defn- field [[head & sfs]]
  (let [head (str head "     ")]
    (str "<datafield tag='" (subs head 0 3) "' ind1='" (subs head 3 4) "' ind2='" (subs head 4 5) "'>"
         (str/join (for [[c v] (partition 2 sfs)] (str "<subfield code='" c "'>" (escaped v) "</subfield>")))
         "</datafield>")))

(defn- control [tag v] (str "<controlfield tag='" tag "'>" v "</controlfield>"))

(defn- with-control
  "`head` and the control fields among `fs` (`[\"008\" text]`) in place of those
   of `defaults`, then the data fields."
  [head defaults fs]
  (let [own (into {} (filter #(= 2 (count %))) fs)]
    (str head (str/join (for [[t v] (sort (merge defaults own))] (control t v)))
         (str/join (map field (remove #(= 2 (count %)) fs))) "</record>")))

(defn marc21-of
  "A MARC 21 record of leader `ldr`."
  [ldr & fs]
  (with-control (str "<record xmlns='http://www.loc.gov/MARC21/slim'><leader>" ldr "</leader>")
    {"001" "x1" "008" "980101s1998    fr            000 0 fre d"} fs))

(defn marc21 [& fs] (apply marc21-of "00000nam a2200000 i 4500" fs))

(defn unimarc [& fs]
  (with-control (str "<record xmlns='info:lc/xmlns/marcxchange-v2' format='UNIMARC' type='Bibliographic' id='ark:/12148/cb1'>"
                     "<leader>     cam  22     1  450 </leader>")
    {"001" "FRBNF1"} fs))

(defn intermarc [& fs]
  (with-control (str "<record xmlns='info:lc/xmlns/marcxchange-v2' format='Intermarc' type='Bibliographic' id='ark:/12148/cb460642482'>"
                     "<leader>00456c0 m 2200027   45a </leader>")
    {"001" "FRBNF1" "008" "020213s 1998                 frfre     b  001 "} fs))

(def source
  "Format -> the function that makes a source of it of fields."
  {:marc21 marc21 :unimarc unimarc :intermarc intermarc})

(defn record [from src] (first (:records (convert/to-wemi from {} src))))

(defn output [to r] (str (:output (convert/export-records to [r] {}))))

(defn lines
  "The fields of the MARC 21 output of `r`, `\"245 10 $a T : $b sub\"`, a blank
   indicator `_`."
  [r]
  (for [[_ tag i1 i2 body] (re-seq #"(?s)<datafield tag=\"(...)\" ind1=\"(.)\" ind2=\"(.)\">(.*?)</datafield>" (output :marc21 r))]
    (str tag " " (str/replace (str i1 i2) " " "_")
         (str/join (for [[_ c v] (re-seq #"(?s)<subfield code=\"(.)\">(.*?)</subfield>" body)] (str " $" c " " v))))))

(defn written
  "The `lines` of `r` whose tag is one of `tags`."
  [r & tags]
  (filterv #(contains? (set tags) (subs % 0 3)) (lines r)))

(defn lost
  "The values, or the fields, that the export of `r` to `to` declares lost."
  [to r]
  (into #{} (mapcat #(vals (select-keys (:detail %) [:loss/value :loss/source-field]))) (:loss (convert/export-records to [r] {}))))

(def targets [:ntriples :linked-art :dc :mods :marc21])

(defn audit [to r] (fidelity/audit-record to r [] {:with-proposals? false}))

(defn verdict [to r] (fidelity/verdict (audit to r)))

(defn flagged
  "The targets whose audit of `r` finds a fault."
  [r]
  (vec (remove #(= :faithful (verdict % r)) targets)))

(defn refused?
  "Whether the audit of the export of `r` to `to` finds a fault once `f` has changed
   what is written; nil when `f` changes nothing: a seeded fault must be one."
  [to r f]
  (let [export convert/export-records, before (output to r)]
    (when (not= before (f before))
      (with-redefs [convert/export-records (fn [& args] (update (apply export args) :output #(f (str %))))]
        (not= :faithful (verdict to r))))))
