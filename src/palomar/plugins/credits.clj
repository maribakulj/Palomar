(ns palomar.plugins.credits
  "What the field of an agent says beside its name, for the targets that write it
   with the name: the dates of its life, as its heading writes them, and the
   name of its function where no MARC relator says it."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.ledger :as ledger]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]))

(def ^:private labels
  (delay (:labels (edn/read-string (slurp (io/resource "palomar/vocab/functions.edn"))))))

(defn function-label
  "The name of the function `relator`, a code of the scheme it starts with
   (`intermarc:0570`), in that scheme's own list (`vocab/functions.edn`), or nil;
   a function a MARC 21 source names in words (`marc21:dessinateur`) is those
   words."
  [relator]
  (when-let [[_ fmt code] (re-matches #"(intermarc|unimarc|marc21):(.+)" (str relator))]
    (if (= "marc21" fmt) code (get-in @labels [(keyword fmt) code]))))

(def ^:private date-codes
  "Format -> the subfield of a person's or a family's heading that holds its
   dates, and the fields it does so in."
  {"intermarc" ["d" #"[17](?:00|01|02|03|20|21|22|25|26|27)"] "unimarc" ["f" #"7[02][0-2]"] "marc21" ["d" #"[17]00"]})

(defn- plain [v] (-> (str v) (str/replace #"[\s.,;:]+$" "") str/trim not-empty))

(defn life-dates
  "A function of an agent occurrence of `record` (`agents/occurrences`) to the
   dates its own field gives with the name, `{:text :facts}`, the facts the
   native ones it is read from; nil when it gives none. What ends the
   subfield before the next is no part of them, unless it is the dots that the
   BnF writes for the digits of a year it does not know, `17..`, or for one to
   come, `....`, or the stop of an abbreviation (`0427-0348 av. J.-C.`)."
  [record]
  (let [live  (remove model/out-of-force? (:assertions record))
        frag  (fn [a] (some :fragment (model/evidence-of a)))
        locs  (into {} (map (juxt :id :locator)) (:fragments record))
        field (reduce (fn [m a] (if (= :canon/agent (:predicate a)) (assoc m (:subject a) (frag a)) m)) {} live)
        at    (group-by frag (filter #(re-matches #"f\d{3}_[df]" (name (:predicate %))) (remove #(= "canon" (namespace (:predicate %))) live)))]
    (fn [o]
      (when-let [f (field (agents/subject o))]
        (let [tag (:tag (locs f))]
          (when-let [as (seq (for [a (at f) :let [[code tags] (date-codes (namespace (:predicate a)))]
                                   :when (and tags tag (re-matches tags tag) (= (str "f" tag "_" code) (name (:predicate a))))] a))]
            (when-let [t (let [v (str/trim (str (:value (first as))))] (cond (str/ends-with? v "..")                                v
                                                                             (re-find #"(?:\p{Lu}|Chr)\.[\s,;]*$" v) (str/replace v #"[\s,;]+$" "")
                                                                             :else                                                   (plain v)))]
              {:text t :facts [(ledger/fact (first as))]})))))))

(defn without-told
  "`losses` without those of the facts `told`: a loss of several facts keeps the
   others."
  [losses told]
  (let [told (set told)]
    (keep (fn [l]
            (let [fs (ledger/facts-of l)]
              (if (some told fs)
                (when-let [left (seq (remove told fs))] (vary-meta l assoc ::ledger/facts (set left)))
                l)))
          losses)))
