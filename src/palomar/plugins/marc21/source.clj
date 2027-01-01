(ns palomar.plugins.marc21.source
  "Whose record a UNIMARC or an INTERMARC record is, and what MARC 21 says of
   it: its control number and the organization it is of (001, 003), the time of
   its latest transaction (005), its persistent identifier (024), the agencies
   that catalogued it (040); and the number of an authority record as MARC 21
   writes it, after the code of its organization (ADR 0245, 0246).

   An organization is named by its code: `FrPBN` is the one the Library of
   Congress's MARC Organization Codes database gives the Bibliothèque
   nationale de France; another agency's is the one its UNIMARC 801 gives it.
   Nothing is said of a record whose source names no agency."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.marc21.fields :as f :refer [field piece]]
            [palomar.plugins.record-id :as record-id]))

(def bnf-code
  "The MARC organization code of the Bibliothèque nationale de France."
  "FrPBN")

(def ^:private bnf-isil
  "The code the BnF's own records give it as a cataloguing agency, its ISIL."
  "FR-751131015")

(def ^:private codes (delay (edn/read-string (slurp (io/resource "palomar/vocab/loc/marc-codes.edn")))))

(defn- bnf-ark? [v] (boolean (re-find #"(?:^|/)ark:/?12148/" (str v))))

(defn- link? [v] (boolean (re-matches #"(?i)(https?://|ark:/?)\S+" (str v))))

(defn- agencies
  "`record`'s cataloguing agencies, its UNIMARC 801, in order: `{:role :code
   :locator}`, the role its second indicator, the code `$b`, as its source
   writes it."
  [record]
  (for [{l :locator} (:fragments record) :when (= "801" (:tag l))
        :let [b (some (fn [[c v]] (when (= "b" c) (some-> v str/trim not-empty))) (:subfields l))]
        :when b]
    {:role (str (:ind2 l)) :locator l :code b}))

(defn- code? [v] (boolean (re-matches #"[^\s()]+" (str v))))

(defn organization
  "The code of the organization `record` is of, a UNIMARC or an INTERMARC one:
   the BnF's (INTERMARC is its format; a UNIMARC record with an ARK of its
   naming authority, 12148, or issued by it), else the issuing agency a UNIMARC
   801 names (second indicator 3), or the one agency of all; nil when its
   source names none, several, or one without a code."
  [record]
  (case (f/source-format record)
    :intermarc bnf-code
    :unimarc   (let [as    (agencies record)
                     issue (distinct (map :code (or (seq (filter #(= "3" (:role %)) as)) as)))]
                 (cond (some bnf-ark? [(f/control-value record "003") (f/control-value record "001") (record-id/source-identifier record)]) bnf-code
                       (= [bnf-isil] issue)                                 bnf-code
                       (and (= 1 (count issue)) (code? (first issue)))      (first issue)))
    nil))

(defn authority-number
  "The number `v` of an authority record of `record`, as a `$0` holds it: after
   the code of its organization in parentheses (MARC 21, appendix A), a URI as
   it is; nil when the source says no organization. Of a source that is neither
   UNIMARC nor INTERMARC, as it is."
  [record v]
  (if (or (not (#{:unimarc :intermarc} (f/source-format record))) (link? v) (re-find #"^\([^)]+\)" (str v)))
    v
    (when-let [o (organization record)] (str "(" o ")" v))))

;; --- control fields ------------------------------------------------------------

(defn- own-facts
  "The facts of `record`'s source that its control field `tag` is `v`, and the
   identifier read from it."
  [record tag v]
  (for [a (:assertions record)
        :when (and (= v (:value a)) (model/in-force? a)
                   (or (and (= :canon/identifier (:predicate a)) (not= :marc21 (f/source-format record)))
                       (and (#{"marc21" "unimarc" "intermarc"} (namespace (:predicate a))) (= (str "f" tag) (name (:predicate a))))))]
    (ledger/fact a)))

(defn control-number
  "The control number of the record written: the one its source's 001 gives
   when the identifier the record was found under is a persistent one (the ARK
   of a record of the BnF), which has a field of its own (`persistent`); else
   that identifier."
  [record]
  (let [id  (record-id/source-identifier record)
        own (when (#{:unimarc :intermarc} (f/source-format record)) (f/control-value record "001"))]
    (if (and own (or (nil? id) (link? id))) own id)))

(defn control-fields
  "The control fields 001, 003 and 005 of `record` (`{:tag :value :facts}`):
   its control number; the code of the organization it is of; the time of its
   latest transaction, when its source gives one."
  [record]
  (let [n    (control-number record)
        fmt  (f/source-format record)
        own  (fn [tag] (some #(when (and (= (keyword (name (or fmt :none)) (str "f" tag)) (:predicate %)) (string? (:value %)) (model/in-force? %)) (:value %))
                             (:assertions record)))
        org  (if (= :marc21 fmt) (own "003") (organization record))
        time* (when (#{:unimarc :marc21} fmt) (own "005"))]
    (cond-> []
      n                  (conj {:tag "001" :value n :facts (own-facts record "001" n)})
      (and n org)        (conj {:tag "003" :value org :facts (when (= :marc21 fmt) (own-facts record "003" org))})
      time*              (conj {:tag "005" :value time* :facts (own-facts record "005" time*)}))))

(defn persistent
  "The 024 of `record`'s persistent identifier, which a UNIMARC or an INTERMARC
   003 gives: its source in `$2`, `ark`, or `uri` for another (LoC's Standard
   Identifier Source Codes). The identifier of the record when no 003 gives it
   and it is not its control number."
  [record]
  (when (#{:unimarc :intermarc} (f/source-format record))
    (let [id (record-id/source-identifier record)
          v  (or (f/control-value record "003") (when (and (link? id) (not= id (control-number record))) id))]
      (when (link? v)
        [(field "024" [(piece "a" v (own-facts record "003" v)) (piece "2" (if (re-find #"ark:/" v) "ark" "uri") nil)] ["7" " "])]))))

;; --- 040 -----------------------------------------------------------------------

(def ^:private rules
  "Cataloguing rules as a source names them -> their code in the LoC's
   Description Convention Source Codes."
  {"AFNOR" "ncafnor"})

(defn- native-facts [record pred v]
  (for [a (:assertions record) :when (and (= pred (:predicate a)) (= v (some-> (:value a) str str/trim)) (model/in-force? a))] (ledger/fact a)))

(def ^:private agency-codes
  "A UNIMARC 801's second indicator -> the 040 subfield of that agency: the one
   that catalogued first, transcribed, modified or issued the record."
  {"0" "a" "1" "c" "2" "d" "3" "d"})

(defn- from-801 [record]
  (let [lang (some-> (first (f/subfield-values record "100" "a")) (as-> v (when (<= 25 (count v)) (subs v 22 25))))
        said (fn [l c] (for [[x v] (:subfields l) :when (and (= c x) (not (str/blank? v)))] (str/trim v)))]
    (concat
     (for [{:keys [role code locator]} (agencies record) :let [c (agency-codes role)] :when c]
       (piece c code (concat (native-facts record :unimarc/f801_b code)
                             ;; an ISIL begins with the code of its country
                             (when-let [a (first (said locator "a"))] (when (str/starts-with? code (str a "-")) (native-facts record :unimarc/f801_a a))))))
     (when (contains? (:languages @codes) lang) [(piece "b" lang nil)])
     (for [{l :locator} (:fragments record) :when (= "801" (:tag l)) g (said l "g")]
       (piece "e" (get rules g g) (native-facts record :unimarc/f801_g g))))))

(defn- from-017
  "INTERMARC 017, the source of a record taken from another agency: the one
   that catalogued it (`$k`), the one it comes from (`$o`), its rules (`$n`)
   and its language (`$l`), as the BnF's UNIMARC of the same record writes
   them in its 801 and 100. A record with no 017 is the BnF's, in French."
  [record]
  (let [all (fn [c to] (for [v (f/subfield-values record "017" c)]
                         (piece to (if (= "e" to) (get rules v v) v) (native-facts record (keyword "intermarc" (str "f017_" c)) v))))]
    (if (some #(= "017" (:tag (:locator %))) (:fragments record))
      (concat (all "k" "a") (or (seq (filter #(contains? (:languages @codes) (:value %)) (all "l" "b"))) [(piece "b" "fre" nil)]) (all "n" "e") (all "o" "d"))
      [(piece "a" bnf-isil nil) (piece "b" "fre" nil)])))

(defn- own-040
  "A MARC 21 source's 040, as it is."
  [record]
  (for [{l :locator} (:fragments record) :when (= "040" (:tag l))]
    (field "040" (for [[c v] (:subfields l) :let [fs (native-facts record (keyword "marc21" (str "f040_" c)) (str/trim (str v)))] :when (seq fs)]
                   (piece c (str/trim v) fs))
           [(str (or (:ind1 l) " ")) (str (or (:ind2 l) " "))])))

(defn cataloguing
  "The 040 of `record`, a MARC 21 source's own, else from its UNIMARC 801 and
   100 or its INTERMARC 017: who catalogued it, in what language, by what rules, who issued or changed it
   (`$a $b $e $c $d`); each once, `$d` repeated. Nil when its source names no
   agency."
  [record]
  (let [ps    (case (f/source-format record) :unimarc (from-801 record) :intermarc (from-017 record) nil)
        merge* (fn [ps] (for [v (distinct (map :value ps)) :let [same (filter #(= v (:value %)) ps)]] (assoc (first same) :facts (vec (distinct (mapcat :facts same))))))
        of    (fn [c] (cond->> (merge* (filter #(= c (:code %)) ps)) (not= "d" c) (take 1)))
        out   (vec (mapcat of ["a" "b" "e" "c" "d"]))]
    (if (= :marc21 (f/source-format record))
      (take 1 (own-040 record))
      (when (some #(#{"a" "c" "d"} (:code %)) out) [(field "040" out [" " " "])]))))

(defn losses
  "What `record` does not say of itself, and MARC 21 asks for: whose its
   control number is, when its source names no agency with a code."
  [record]
  (when (and (#{:unimarc :intermarc} (f/source-format record)) (control-number record) (nil? (organization record)))
    [(dx/loss {:category :under-specified :subject (:id record) :edge :export :source-field (keyword (name (f/source-format record)) "f001") :aspect :qualifier
               :value (control-number record) :cause :inexpressible
               :message "no 003 says whose the control number is: the source names no agency that issued the record, or several, or one without a code"})]))
