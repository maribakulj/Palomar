(ns palomar.plugins.code-names
  "The name of what a code of a language or of a country stands for, in the language of
   the catalogue: French for a record of the BnF, English for one in MARC 21. A target
   has the code where it has a place for one, and the name where a reader reads words."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.mentions :as mentions]))

(defn- table [path] (delay (edn/read-string (slurp (io/resource (str "palomar/vocab/" path))))))

(def ^:private languages (table "iso/language-names.edn"))
(def ^:private iso-countries (table "iso/country-names.edn"))
(def ^:private marc-countries (table "loc/country-names.edn"))

(defn catalogue-language
  "The language `record`'s catalogue writes in, `:fr` or `:en`."
  [record]
  (if (#{:intermarc :unimarc} (mentions/source-format record)) :fr :en))

(defn language
  "The name, in `lang`, of the language of ISO 639-2 code `code`, or nil when the list
   has none (one of the range for local use)."
  [code lang]
  (some-> (get @languages (str/trim (str code))) (nth (if (= :fr lang) 0 1))))

(defn country
  "The name of the country of `code`: in `lang` for a code of ISO 3166-1, in capitals,
   and in English, as its list has it, for one of the MARC list. nil for a code that
   names none."
  [code lang]
  (let [c (str/trim (str code))]
    (or (some-> (get @iso-countries c) (nth (if (= :fr lang) 0 1)))
        (get @marc-countries c))))
