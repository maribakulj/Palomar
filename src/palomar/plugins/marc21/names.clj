(ns palomar.plugins.marc21.names
  "The form of a name, the first indicator of a MARC 21 1XX, 6XX or 7XX, as
   the structure of a UNIMARC or an INTERMARC heading establishes it (ADR
   0248).

   A person's: entered under a surname (1) when its forenames are apart from
   it, else under a forename (0), which MARC 21 writes too for a name of
   which nothing says that it is a surname; a family's, 3.

   A body's: entered under its own name (2) when a word of its entry element names
   a body (an institute, a society), when it is an acronym that a country
   qualifies, and when it has no subordinate unit, or has one and is qualified by a
   place; under a jurisdiction (1) when its entry element is the name of a country,
   and, when it has a unit, of a region, a department or a town, or its unit is one
   that only those have (`Cambrai. Atelier monétaire`). A name with a comma may be
   inverted, one word qualified by a country may be a town's, unless another
   qualifier says what body it is (`Turin $c Italie $q atelier monétaire`, the mint
   of Turin), and a name with a unit may be a jurisdiction's: of these nothing says
   the form, and it is nil."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.set :as set]
            [clojure.string :as str]
            [palomar.plugins.marc21.fields :as f]
            [palomar.plugins.marc21.source :as source]))

(def ^:private words
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/iso/name-forms.edn")))))

(defn- plain
  "`s` in lower case, without accents, each run of other signs one space."
  [s]
  (-> (java.text.Normalizer/normalize (str s) java.text.Normalizer$Form/NFD)
      (str/replace #"\p{M}+" "") (.toLowerCase java.util.Locale/ROOT) (str/replace #"[^\p{L}\p{N}]+" " ") str/trim))

(defn- country? [s] (contains? (:names @words) (plain s)))

(def ^:private codes
  "Source format -> the subfields of a heading that hold a person's forenames,
   what follows a name (`$e famille`), a body's units and its qualifiers."
  {:unimarc   {:forenames "b" :addition "c" :unit "b" :qualifiers ["c"]}
   :intermarc {:forenames "m" :addition "e" :unit "b" :qualifiers ["c" "q"]}})

(defn- all-of [sfs c] (for [[x v] sfs :when (and (= c x) (not (str/blank? v)))] (str/trim v)))

(defn surname?
  "Whether the heading `sfs` of source format `fmt` gives its forenames apart."
  [fmt sfs]
  (boolean (seq (all-of sfs (get-in codes [fmt :forenames])))))

(defn- family? [fmt sfs]
  (boolean (some #(re-matches #"(?i)(famille|maison|dynastie)\b.*" %) (all-of sfs (get-in codes [fmt :addition])))))

(defn- person-form [fmt {:keys [subfields ind2]}]
  (cond (family? fmt subfields)                                         "3"
        (and (= :unimarc fmt) (contains? #{"0" "1"} (str ind2))) (str ind2)
        (surname? fmt subfields)                                        "1"
        :else                                                           "0"))

(def ^:private ensemble
  "A unit that says what its body is, and is none of its parts: the BnF's `ens
   instr`, an instrumental ensemble."
  #"(?i)ens\.? (instr|voc)\.?")

(def ^:private body-qualifier
  "A qualifier that says that its heading, which does not read as a body's, is
   one's: entered under its own name, in direct order, with a general
   designation (AACR2 24.4B)."
  #"(?i)ateliers?\b.*")

(def ^:private toponym
  "The form of the name of a French town that says where it is:
   `Villiers-sur-Marne`, `Issy-les-Moulineaux`."
  #"(?i)[\p{L}'-]+-(?:sur|sous|l[eè]s|lez|en|le|la)-[\p{L}'-]+")

(def ^:private acronym #"\p{Lu}[\p{Lu}.-]+")

(defn- body-form [fmt {:keys [subfields]}]
  (let [{:keys [unit qualifiers]} (codes fmt)
        a      (or (first (all-of subfields "a")) "")
        units  (remove #(re-matches ensemble %) (all-of subfields unit))
        u?     (seq units)
        place? (contains? (:places @words) (plain a))
        [place other] ((juxt filter remove) country? (mapcat #(all-of subfields %) qualifiers))]
    (cond
      (str/blank? a)                                                                                nil
      ;; the whole name is a jurisdiction's before a word of it is a body's (`Union
      ;; soviétique`)
      (and (not place?) (not (country? a))
           (seq (set/intersection (:body-words @words) (set (str/split (plain (first (str/split a #", "))) #" ")))))  "2"
      (str/includes? a ", ")                                                                        nil
      (and (not u?) (some #(re-matches body-qualifier %) other))                                     "2"
      place?                                                                                        (when u? "1")
      (and (seq place) (re-matches acronym a))                                                      "2"
      (and (seq place) (or (not (str/includes? a " ")) (some #(not (re-find #"\d" %)) other)))      nil
      (country? a)                                                                                  "1"
      (and u? (or (re-matches toponym a) (contains? (:place-units @words) (plain (first units)))))  "1"
      (or (not u?) (seq place) (seq other))                                                         "2")))

(defn form
  "The first indicator of the name of `kind` (`:person`, `:family`, or a body's,
   `:corporate`, `:meeting` or `:group`) the field at `loc` of `record`, a
   UNIMARC or an INTERMARC one, holds, or nil when nothing says its form. A
   UNIMARC body's own indicator of form is read unless the BnF wrote it: the
   BnF's says what the body did, not how its name is entered."
  [record kind {:keys [ind2] :as loc}]
  (let [fmt (f/source-format record)]
    (when (and (codes fmt) loc)
      (case kind
        :family                       "3"
        (:person :person-or-family)   (person-form fmt loc)
        (:corporate :meeting :group)  (if (and (= :unimarc fmt) (not= source/bnf-code (source/organization record)))
                                        (when (contains? #{"0" "1" "2"} (str ind2)) (str ind2))
                                        (body-form fmt loc))
        nil))))
