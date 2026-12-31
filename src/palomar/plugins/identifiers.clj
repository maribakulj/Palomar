(ns palomar.plugins.identifiers
  "What kind of identifier a `:canon/identifier` is, by the source field it
   was read from and by nothing else (ADR 0152): the one table every target
   types an identifier with."
  (:require [clojure.string :as str]
            [palomar.model :as model]))

(def kinds
  "Family -> source field (a MARC tag, a MODS `@type`) -> the kind it states:
   `:isbn`, `:issn`, `:ismn`, `:ean`, `:lccn`, `:publisher-number` (a
   publisher's, a label's or a plate number), `:record-number` (a record's in
   a system). A field absent here states no kind a target can type."
  {"marc21"    {"010" :lccn "020" :isbn "022" :issn "028" :publisher-number "035" :record-number}
   "unimarc"   {"001" :record-number "003" :record-number "010" :isbn "011" :issn "013" :ismn "071" :publisher-number "073" :ean}
   "intermarc" {"001" :record-number "003" :record-number "020" :isbn "022" :issn "028" :publisher-number "038" :ean}
   "mods"      {"isbn" :isbn "issn" :issn}})

(defn- well-formed?
  "Whether `v` has the form of its `kind`: an ISBN of ten or thirteen digits,
   an ISSN of eight (the last of ten or eight an X), an EAN of eight or
   thirteen, with hyphens or spaces between; any other kind, any content. A
   field may hold a qualifier or a misprint beside its number: that is no
   ISBN, and is not typed one (ADR 0167)."
  [kind v]
  (let [ds (str/replace (str v) #"[\s\p{Pd}]" "")]
    (case kind
      :isbn (boolean (re-matches #"\d{9}[\dXx]|\d{13}" ds))
      :issn (boolean (re-matches #"\d{7}[\dXx]" ds))
      :ean  (boolean (re-matches #"\d{8}|\d{13}" ds))
      true)))

(defn occurrences
  "`record`'s identifiers, in order: `{:value :kind :locator}`, `:kind` nil
   when the field states none or the value has not its form."
  [record]
  (let [frags (into {} (map (juxt :id :locator)) (:fragments record))
        fam   (some #(let [ns (some-> (:predicate %) namespace)] (when (kinds ns) ns)) (:assertions record))]
    (for [a (:assertions record)
          :when (and (= :canon/identifier (:predicate a)) (string? (:value a)) (not (model/out-of-force? a)))
          :let [loc (some frags (keep :fragment (model/evidence-of a)))
                k   (get-in kinds [fam (or (:type loc) (:tag loc))])]]
      {:value (:value a) :kind (when (and k (well-formed? k (:value a))) k) :locator loc})))
