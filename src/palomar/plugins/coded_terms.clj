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

(def ^:private techniques
  "The subfields of 285 and 286 that say a technique or a matter, in words or by a
   code of three letters (`pap`)."
  #{:intermarc/f285_f :intermarc/f285_j :intermarc/f285_g :intermarc/f285_k :intermarc/f286_f :intermarc/f286_g :intermarc/f286_j :intermarc/f286_h})

(defn technique
  "What `v` of a 285 or a 286 says: its words, the term of its code, or nil for a code
   that no term is known for. Three small letters are a code, unless they are the
   name of a matter."
  [v]
  (let [s (str/trim (str v))]
    (if (and (re-matches #"[a-z]{3}" s) (not (#{"fer" "lin" "riz" "thé"} s))) (term "285" s) v)))

(def natives
  "The native predicates whose value is, or may be, a code of `terms`."
  (into (into #{:intermarc/f833_l :intermarc/f833_m :intermarc/f833_n} techniques)
        (for [[tag codes] {"640" "ab" "645" "abcdefg"} c codes] (keyword "intermarc" (str "f" tag "_" c)))))

(defn native-term
  "`term` of the value `v` of a native predicate (`:intermarc/f640_a`), or nil;
   `technique`, for one that holds words too."
  [predicate v]
  (cond
    (contains? techniques predicate) (technique v)
    (contains? natives predicate)    (term (subs (name predicate) 1 4) v)))
