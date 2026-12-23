(ns palomar.retention
  "Which source fields describe the record or a copy rather than the
   resource, and the retention that leaves them out (ADR 0091).

   A source record carries data about itself (its number, its version, the
   agency that made it, the numbers other systems gave it) and about the
   copy a library holds (its location, its holding institution), beside its
   description of the resource. Raw retention counts them all alike, so a
   lost record number weighs as much as a lost title. The fields are declared
   here, per format, as each format's own documentation names them; a field
   whose documentation mixes both, such as MARC 21 008 or UNIMARC 100, is
   descriptive. A field no documentation declares is descriptive."
  (:require [clojure.string :as str]))

(def record-fields
  "Format -> the tags (or LIDO element names) of the fields that describe
   the record or a copy, and the tag prefixes reserved for local use."
  {;; MARC 21 Bibliographic (Library of Congress): the leader, 001 control
   ;; number, 003 its identifier, 005 latest transaction, 016 national
   ;; agency control number, 035 system control number, 040 cataloging
   ;; source, 042 authentication code, 066 character sets present, 850
   ;; holding institution, 852 location, 883 metadata provenance, 884
   ;; description conversion; 9XX reserved for local implementation
   "marc21"    {:tags #{"leader" "001" "003" "005" "016" "035" "040" "042" "066" "850" "852" "883" "884"}
                :local "9"}
   ;; UNIMARC Bibliographic (IFLA): 001 record identifier, 003 persistent
   ;; record identifier, 005 version identifier, 035 other systems'
   ;; identifiers, 801 originating source, 802 ISSN centre, 830 cataloguer's
   ;; note, 850 holding institution, 852 location, 886 data not converted
   ;; from the source format; 9XX national use
   "unimarc"   {:tags #{"leader" "001" "003" "005" "035" "801" "802" "830" "850" "852" "886"}
                :local "9"}
   ;; INTERMARC (B) de diffusion (BnF, one sheet per field): 000 guide, 001
   ;; record number, 003 its persistent URL, 015 its number in the
   ;; Bibliographie nationale française, 017 a record taken from a foreign
   ;; pool, 018 the same resource's record in another base, 082 sub-record
   ;; identifier, 093 image identifier for digitisation, 905 reason no ISSN
   ;; was given, 917 918 919 987 996 998 record numbers in former, loaded,
   ;; parent or merged records. Other 9XX fields have no sheet: they stay
   ;; descriptive
   "intermarc" {:tags #{"leader" "001" "003" "015" "017" "018" "082" "093" "905" "917" "918" "919" "987" "996" "998"}}
   ;; LIDO 1.0: lidoRecID and recordWrap, what the record says of itself
   "lido"      {:names #{"rec-id" "rec-id-source" "record-id" "record-link" "record-rights" "record-rights-id"
                         "record-rights-type" "record-source" "record-source-id" "record-type" "record-type-id"}}})

(defn- tag
  "The MARC tag a native predicate names (`:marc21/f040_a` -> \"040\",
   `:intermarc/leader` -> \"leader\"), or nil."
  [p]
  (let [n (name p)]
    (if (= "leader" n) n (second (re-find #"^f([0-9]{3})" n)))))

(defn record-field?
  "Whether native predicate `p` is a field that describes the record or a
   copy (`record-fields`). A canonical field never is."
  [p]
  (when-let [{:keys [tags local names]} (and (keyword? p) (get record-fields (namespace p)))]
    (boolean
     (if names
       (contains? names (name p))
       (when-let [t (tag p)]
         (or (contains? tags t) (and local (str/starts-with? t local))))))))

(defn retention
  "Raw and descriptive retention of an audit's counts. `checked` and `present`
   count every fact; `record-checked` and `record-present` those in a record
   field. nil where nothing was checked."
  [{:keys [checked present record-checked record-present] :or {record-checked 0 record-present 0}}]
  (let [dc (- checked record-checked) dp (- present record-present)]
    {:raw         (when (pos? checked) (double (/ present checked)))
     :descriptive (when (pos? dc) (double (/ dp dc)))}))
