(ns palomar.ir
  "The intermediate representation as a file (ADR 0034): records written as EDN
   and read back, validated, so a pipeline can stop at the pivot and resume
   there — import once, curate, export many times — or hand the pivot to
   another program.

   A document is a sequence of EDN forms, one per line, each an envelope
   `{:palomar/ir <version> :record <record>}`. One envelope per record lets a
   document be streamed and concatenated; the version on each lets a reader
   refuse a record it does not know how to read rather than misread it.

   Writing is deterministic: maps and sets are printed in a stable order (by
   the printed form of their keys), so the same records always give the same
   bytes, and a document can be diffed and fingerprinted (ADR 0030). Writing
   refuses a record that fails the `model/Record` schema, and one the reader
   would not give back equal: each line is read again before it is given out
   (a keyword with a space, a Java object, a lone surrogate). An instant is
   written to the millisecond, as EDN's `#inst`, whatever Java class held it.
   Reading validates every record against the schema.

   `schema-form` is the published shape of a record: the malli form of
   `model/Record` with its predicates named, as `docs/ir/record-schema.edn`
   holds it."
  (:require [clojure.edn :as edn]
            [clojure.pprint :as pprint]
            [clojure.string :as str]
            [clojure.walk :as walk]
            [malli.core :as m]
            [palomar.identity :as identity]
            [palomar.model :as model]))

(def version
  "The IR version this namespace writes: 2 since entity ids are minted under
   scheme 2 (128 bits, ADR 0066), so that an older Palomar, which reads 1
   only, refuses a document whose ids it would not collapse with its own."
  2)

(def readable-versions
  "The IR versions this namespace reads. A version 1 document is read as it
   is: its entity ids are scheme 1's, which `palomar.ids` maps onto scheme 2."
  #{1 2})

(defn- print-key
  [x]
  (binding [*print-namespace-maps* false] (pr-str x)))

(defn- by-print [a b] (compare (print-key a) (print-key b)))

(defn- stable
  "`x` with every map and set ordered by the printed form of its keys, and
   every instant a `java.util.Date`."
  [x]
  (walk/postwalk (fn [v]
                   (cond
                     (and (map? v) (not (record? v))) (into (sorted-map-by by-print) v)
                     (set? v)                         (into (sorted-set-by by-print) v)
                     (inst? v)                        (java.util.Date. (long (inst-ms v)))
                     :else                            v))
                 x))

(defn- check!
  [record]
  (when-not (model/valid-record? record)
    (throw (ex-info "ir: not a valid record" {:id (:id record) :explain (model/explain-record record)})))
  (when-let [bad (model/explain-consistency record)]
    (throw (ex-info "ir: record not consistent: a claim or a diagnostic names no node of it"
                    (assoc bad :id (:id record)))))
  record)

(defn- read-back
  "`line` read as a reader of the UTF-8 file will, or why it cannot be."
  [^String line]
  (try (edn/read-string (String. (.getBytes line "UTF-8") "UTF-8"))
       (catch Exception e [::unreadable (ex-message e)])))

(defn- read-back!
  "`line`, printed from `env`, once it is known to read back equal; else
   throws, naming the value that does not."
  [line env]
  (when-not (= env (read-back line))
    (let [bad (first (remove #(= % (read-back (pr-str %))) (remove coll? (tree-seq coll? seq env))))]
      (throw (ex-info (str "ir: " (pr-str bad) " cannot be written as EDN and read back")
                      {:id (get-in env [:record :id]) :value bad}))))
  line)

(defn ->edn-line
  "One record as an IR envelope on one line (no trailing newline)."
  [record]
  (binding [*print-namespace-maps* false *print-length* nil *print-level* nil]
    (let [env (stable {:palomar/ir version :record (check! record)})]
      (read-back! (pr-str env) env))))

(defn ->edn
  "`records` as an IR document: one envelope per line, newline-terminated (\"\"
   when there is none)."
  [records]
  (apply str (map #(str (->edn-line %) "\n") records)))

(defn read-records
  "The records of IR document `s` (a string or a `java.io.Reader`), in order.
   Throws on a form that is not an envelope, on a version not in
   `readable-versions`, on a
   record that fails `model/Record`, and on one that is not
   `model/record-consistent?` (a claim or a diagnostic about a subject the
   record does not carry). A record an older Palomar wrote with
   SKOS identity claims between agents is upgraded to Palomar's relations,
   its curation decisions with them (`identity/upgrade`, ADR 0061)."
  [s]
  (let [r (java.io.PushbackReader. (if (string? s) (java.io.StringReader. s) s))]
    (loop [acc []]
      (let [form (edn/read {:eof ::eof} r)]
        (cond
          (= ::eof form) acc

          (not (and (map? form) (contains? form :palomar/ir) (contains? form :record)))
          (throw (ex-info "ir: expected an envelope {:palomar/ir <version> :record <record>}"
                          {:form (if (map? form) (keys form) (type form))}))

          (not (contains? readable-versions (:palomar/ir form)))
          (throw (ex-info (str "ir: unsupported version " (pr-str (:palomar/ir form)))
                          {:version (:palomar/ir form) :supported readable-versions}))

          (not (model/valid-record? (:record form)))
          (throw (ex-info "ir: not a valid record"
                          {:id (get-in form [:record :id]) :explain (model/explain-record (:record form))}))

          :else
          (let [r (identity/upgrade (:record form))]
            ;; a claim about a subject the record does not carry matches no
            ;; rule and says nothing: refused at the IR's border
            (when-let [bad (model/explain-consistency r)]
              (throw (ex-info "ir: record not consistent: a claim or a diagnostic names no node of it"
                              (assoc bad :id (:id r)))))
            (recur (conj acc r))))))))

(defn- name-fns
  "A malli form with its function objects named, and generator hints removed."
  [form]
  (walk/prewalk (fn [v]
                  (cond
                    (identical? v model/finite-double?) 'palomar.model/finite-double?
                    (identical? v inst?)                'clojure.core/inst?
                    (fn? v)                             (throw (ex-info "ir: unnamed predicate in the schema" {:fn v}))
                    (and (vector? v) (keyword? (first v)) (map? (second v)) (contains? (second v) :gen/fmap))
                    (let [props (dissoc (second v) :gen/fmap)]
                      (if (empty? props) (into [(first v)] (drop 2 v)) (assoc v 1 props)))
                    :else                               v))
                form))

(defn schema-form
  "The published shape of an IR record: `model/Record`'s malli form, as data."
  []
  (name-fns (m/form model/Record)))

(defn schema-edn
  "`schema-form` printed, as `docs/ir/record-schema.edn` holds it."
  []
  (binding [*print-namespace-maps* false]
    (str ";; The shape of a Palomar IR record (palomar.ir, ADR 0034), as a malli schema.\n"
         ";; Generated by `palomar ir-schema`; a contract test keeps it in sync.\n"
         (str/trim (with-out-str (pprint/pprint (schema-form))))
         "\n")))
