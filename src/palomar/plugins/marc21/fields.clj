(ns palomar.plugins.marc21.fields
  "A MARC 21 field as the exporter holds it: what is written, and the facts
   it writes.

   A field is `{:tag :inds [ind1 ind2] :subfields [piece …]}`, a control field
   `{:tag :value :facts}`, and a piece `{:code :value :facts}`: a subfield, and
   the facts of the record it writes (`palomar.ledger`). The document and the
   ledger are both read off them (ADR 0168). An indicator left nil is the
   tag's fixed one, else blank."
  (:require [clojure.string :as str]
            [palomar.model :as model]))

(defn piece
  "A subfield `code` of `value` that writes `facts`."
  [code value facts]
  {:code code :value value :facts (vec facts)})

(defn field
  "A field `tag` of `pieces`, with its indicators `inds`. A piece of code
   `:relator-term` is the term of a function: the `$j` of a meeting (111, 711), whose
   `$e` is a subordinate unit, and the `$e` of any other name."
  ([tag pieces] (field tag pieces nil))
  ([tag pieces inds] {:tag tag :inds inds
                      :subfields (mapv #(if (= :relator-term (:code %)) (assoc % :code (if (#{"111" "711"} tag) "j" "e")) %) pieces)}))

(defn source-format
  "The MARC family `record` was read from, by its native fields: `:marc21`,
   `:unimarc` or `:intermarc`; nil for any other source."
  [record]
  (some #(let [ns (some-> (:predicate %) namespace)] (when (#{"marc21" "unimarc" "intermarc"} ns) (keyword ns)))
        (:assertions record)))

(defn place
  "The source field `locator` is of: its tag and occurrence, or nil."
  [locator]
  (when (:tag locator) [(:tag locator) (:occurrence locator)]))

(defn facts-by-place
  "`{[tag occurrence] [assertion …]}`: `record`'s in-force string assertions
   by the source field each was read from, in order."
  [record]
  (let [at (into {} (map (juxt :id (comp place :locator))) (:fragments record))]
    (reduce (fn [m a]
              (reduce #(update %1 %2 (fnil conj []) a) m (distinct (keep (comp at :fragment) (model/evidence-of a)))))
            {}
            (filter #(and (string? (:value %)) (not (model/out-of-force? %))) (:assertions record)))))

(defn control-value
  "The value of `record`'s control field `tag` in its source format, or nil."
  [record tag]
  (some (fn [{l :locator}] (when (and (= tag (:tag l)) (string? (:value l)) (not (str/blank? (:value l)))) (:value l)))
        (:fragments record)))

(defn subfield-values
  "The trimmed values of every subfield `code` of `record`'s source fields
   `tag`, in order."
  [record tag code]
  (for [{l :locator} (:fragments record) :when (= tag (:tag l))
        [c v] (:subfields l) :when (and (= code c) (not (str/blank? v)))]
    (str/trim v)))
