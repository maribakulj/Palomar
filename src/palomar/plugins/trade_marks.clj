(ns palomar.plugins.trade-marks
  "The trade marks a record names (ADR 0241): INTERMARC 723, and UNIMARC 716,
   the trade mark heading of the format, to which the BnF converts it.

   A mark (the label of a record, the make of a computer) is no person and no
   body: it published, produced and made nothing, and a record that names one
   says that its resource bears it. So no agent is read here
   (`palomar.mentions`): a mark is a text about the resource, its name with the
   dates and the qualifier the heading gives it, for a target that can say that
   a text is a trade mark."
  (:require [clojure.string :as str]
            [palomar.plugins.transforms :as tx]))

(def ^:private fields
  "Format -> the tag of the mark's field, the subfields of its name and those of
   what qualifies it (dates, what bears it), in the order they are written."
  {:intermarc ["723" ["a" "b"] ["d" "q"]]
   :unimarc   ["716" ["a" "b"] ["f" "c"]]})

(def natives
  "The native predicates a mark is read from."
  (into #{} (for [[fmt [tag name-codes more]] fields c (concat name-codes more)]
              (keyword (name fmt) (str "f" tag "_" c)))))

(def tags "The tags of the fields of a mark." (into #{} (map (comp first val)) fields))

(defn note
  "The text `t` of a mark as a note of its own says it, where a target has no type
   of note for one."
  [t]
  (str "Marque : " t))

(defn- text-of
  "The text of the mark of subfields `sfs`, by the field's spec: `Thomson TO7
   (1982-1984, ordinateurs)`; nil when it has no name."
  [[_ name-codes more] sfs]
  (let [of (fn [codes] (for [c codes [k v] sfs :when (= c k) :let [t (some-> v tx/strip-space)] :when (not (str/blank? t))] t))]
    (when-let [n (seq (of name-codes))]
      (str (str/join ". " n) (when-let [m (seq (of more))] (str " (" (str/join ", " m) ")"))))))

(defn occurrences
  "The trade marks `record`, of the MARC family, names, in order: `{:text
   :fragment :evidence}`."
  [record]
  (let [native? (into #{} (keep #(when (keyword? (:predicate %)) (keyword (namespace (:predicate %))))) (:assertions record))]
    (when-let [[_ [tag :as spec]] (some #(when (native? (key %)) %) fields)]
      (for [{:keys [id locator]} (:fragments record)
            :when (= tag (:tag locator))
            :let [t (text-of spec (:subfields locator))]
            :when t]
        {:text t :fragment id
         :evidence [{:fragment id
                     :selector {:type :xpath :value (str "*[local-name()='datafield'][@tag='" tag "'][" (inc (:occurrence locator)) "]")}}]}))))
