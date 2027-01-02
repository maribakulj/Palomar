(ns palomar.plugins.coded-terms
  "What the codes of some INTERMARC fields mean, in the words of the BnF's own UNIMARC
   of the same records (`vocab/bnf/coded-terms.edn`)."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def ^:private terms
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/bnf/coded-terms.edn")))))

(defn term
  "The term code `v` of the INTERMARC field `tag` stands for, or nil."
  [tag v]
  (get-in @terms [tag (str/trim (str v))]))

(def natives
  "The native predicates whose value is a code of `terms`."
  (into #{:intermarc/f833_l :intermarc/f833_m :intermarc/f833_n}
        (for [[tag codes] {"640" "ab" "645" "abcdefg"} c codes] (keyword "intermarc" (str "f" tag "_" c)))))

(defn native-term
  "`term` of the value `v` of a native predicate (`:intermarc/f640_a`), or nil."
  [predicate v]
  (when (contains? natives predicate) (term (subs (name predicate) 1 4) v)))
