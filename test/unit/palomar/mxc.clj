(ns palomar.mxc
  "BnF records written field by field, converted and audited, for the tests."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(def targets [:marc21 :mods :dc :ntriples :turtle :linked-art])

(defn xml
  "A record of `fmt` (`:intermarc`, `:unimarc`) of leader `ldr`, each field `[tag value]`
   or `[tag inds code value …]`."
  [fmt ldr & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" (str/upper-case (name fmt)) "\" id=\"ark:/12148/cbe1\" type=\"Bibliographic\">"
       "<mxc:leader>" ldr "</mxc:leader><mxc:controlfield tag=\"001\">FRBNFe1</mxc:controlfield>"
       (apply str (for [[tag inds & sfs] fields]
                    (if (nil? sfs)
                      (str "<mxc:controlfield tag=\"" tag "\">" inds "</mxc:controlfield>")
                      (str "<mxc:datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
                           (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" (str/escape v {\& "&amp;" \< "&lt;"}) "</mxc:subfield>")))
                           "</mxc:datafield>"))))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private leaders {:intermarc "00527c0 m 2200027 a 45a " :unimarc "     cam  22        450 "})

(defn record-of
  "The pivot of the record of `fmt`, leader `ldr`, with `fields`."
  [fmt ldr & fields]
  (first (:records (convert/to-wemi fmt {} (apply xml fmt ldr fields)))))

(defn record
  "The pivot of a printed text of `fmt` with `fields`."
  [fmt & fields]
  (apply record-of fmt (leaders fmt) fields))

(defn export [to r] (convert/export-records to [r] {}))
(defn out [to r] (:output (export to r)))

(defn plain
  "The output of `r` to `to`, its letters and slashes unescaped when it is JSON."
  [to r]
  (if (= :linked-art to)
    (str/join "\n" (map #(json/write-str (json/read-str %) :escape-unicode false :escape-slash false) (str/split-lines (out to r))))
    (out to r)))

(defn lost
  "The source fields of the losses of `r` exported `to`, with their values."
  [to r]
  (into #{} (map (fn [l] [(dx/loss-source-field l) (let [v (get-in l [:detail :loss/value])] (or (:text v) v))])) (:loss (export to r))))

(defn audit [to r] (fid/audit-record to r))

(defn verdict
  "The audit's verdict of `r` exported `to`, its output changed by `mutate`."
  ([to r] (verdict to r identity))
  ([to r mutate]
   (let [real (var-get #'convert/exporters)]
     (with-redefs [convert/exporters (update-in real [to :render] (fn [f] (comp mutate f)))]
       (fid/verdict (fid/audit-record to r))))))

(defn faults
  "What the audit of `r` finds wrong in each of `tos` (every target by default)."
  ([r] (faults r targets))
  ([r tos]
   (into {} (for [to tos :let [a (fid/audit-record to r)] :when (not= :faithful (fid/verdict a))]
              [to (select-keys a [:unaccounted :invented :misattributed :relations :roles])]))))

(defn marc
  "The fields of MARC 21 `output` of `tag`, each its indicators and subfields in
   one string: `1_ $aTitle :$brest`."
  [output tag]
  (for [[_ i1 i2 body] (re-seq (re-pattern (str "(?s)<datafield tag=\"" tag "\" ind1=\"(.)\" ind2=\"(.)\">(.*?)</datafield>")) output)]
    (str (str/replace (str i1 i2) " " "_") " "
         (str/join (map (fn [[_ c v]] (str "$" c v)) (re-seq #"(?s)<subfield code=\"(.)\">(.*?)</subfield>" body))))))
