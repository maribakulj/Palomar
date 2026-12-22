(ns palomar.iconography.schemes
  "The vocabularies iconographic descriptions are written in, behind one
   interface (ADR 0090).

   `identify` tells which vocabulary an IRI is of, and gives the one form
   Palomar writes it in, so that `https://www.wikidata.org/wiki/Q140` in one
   file and `http://www.wikidata.org/entity/Q140` in another are one concept
   (`resources/palomar/vocab/iconography/schemes.edn`).

   A scheme is read from its publisher's file: SKOS (`from-triples`), or
   Iconclass's own (`palomar.iconography.iconclass`). Either way a concept
   is named by its canonical IRI, and answers `concept`, `broader`,
   `ancestors` and `by-label`."
  (:refer-clojure :exclude [ancestors])
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.iconography.iconclass :as iconclass]
            [palomar.plugins.authorities :as authorities]
            [palomar.plugins.lrmoo.ntriples :as nt]
            [palomar.rdfxml :as rdfxml]
            [palomar.text :as text]))

;; ---------------------------------------------------------------------------
;; Which vocabulary
;; ---------------------------------------------------------------------------

(def ^:private table
  (delay (update-vals (:schemes (edn/read-string (slurp (io/resource "palomar/vocab/iconography/schemes.edn"))))
                      #(update % :forms (partial mapv re-pattern)))))

(defn scheme-ids
  "The vocabularies told by their IRIs, sorted."
  []
  (sort (keys @table)))

(defn shows?
  "True for a vocabulary of what images show: a subject in it is depicted
   unless the record says otherwise."
  [scheme]
  (boolean (get-in @table [scheme :shows?])))

(defn marc-code
  "MARC21's source code for vocabulary `scheme`, or nil."
  [scheme]
  (get-in @table [scheme :marc]))

(defn base
  "The IRI the concepts of vocabulary `scheme` start with, which stands for it."
  [scheme]
  (str/replace (get-in @table [scheme :iri] "") "%s" ""))

(defn- named [scheme local]
  {:scheme scheme :local local
   :iri    (if (= :iconclass scheme) (iconclass/notation->iri local) (format (get-in @table [scheme :iri]) local))})

(defn identify
  "The concept `iri` names: `{:scheme :local :iri}`, its vocabulary, its id
   there and its canonical IRI. An IRI of no vocabulary known here is itself,
   `:scheme` nil."
  [iri]
  (or (when-let [n (iconclass/iri->notation iri)] (named :iconclass n))
      (some (fn [[scheme {:keys [forms]}]]
              (when-let [local (some #(second (re-matches % (str iri))) forms)] (named scheme local)))
            @table)
      {:scheme nil :local nil :iri iri}))

(defn coin
  "The concept of vocabulary `scheme` whose id there is `local` (a notation,
   a number), as `identify` gives it; nil when the id is not of the form its
   vocabulary's are."
  [scheme local]
  (when (contains? @table scheme)
    (if (= :iconclass scheme)
      (when (iconclass/parse local) (named scheme local))
      (let [c (named scheme local)] (when (= c (identify (:iri c))) c)))))

(defn canonical "The canonical IRI of `iri` (`identify`)." [iri] (:iri (identify iri)))

;; ---------------------------------------------------------------------------
;; A scheme
;; ---------------------------------------------------------------------------

(def ^:private rdf-type "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")
(defn- skos [local] (str "http://www.w3.org/2004/02/skos/core#" local))

(defn fold
  "Label `s` as labels are compared: case, accents, ligatures, punctuation
   and spacing apart (`text/norm`)."
  [s]
  (text/norm (-> (str s) (str/replace #"[œŒ]" "oe") (str/replace #"[æÆ]" "ae"))))

(defn- add-term [m k lang v]
  (update-in m [k lang] (fn [vs] (let [vs (or vs [])] (if (some #{v} vs) vs (conj vs v))))))

(defn- label-index
  "Folded label → the IRIs of the concepts that bear it, from `[label iri]`
   pairs."
  [pairs]
  (reduce (fn [m [l iri]] (update m (fold l) (fnil conj #{}) iri)) {} pairs))

(defn from-triples
  "The scheme SKOS `triples` hold, named `:id`: the nodes typed
   `skos:Concept`, their preferred, alternative and hidden labels by
   language, their notation, and what is broader, stated by `broader` or by
   the other's `narrower`, their transitive forms or neither."
  [triples {:keys [id]}]
  (let [ps      {(skos "prefLabel") :pref (skos "altLabel") :alt (skos "hiddenLabel") :alt}
        up      #{(skos "broader") (skos "broaderGeneric") (skos "broaderPartitive") (skos "broaderInstantial")}
        by-node (reduce (fn [m [s p o]]
                          (let [pi (:iri p) si (some-> (:iri s) canonical)]
                            (cond
                              (nil? si)                                                m
                              (and (= rdf-type pi) (= (skos "Concept") (:iri o)))      (assoc-in m [si :concept?] true)
                              (and (contains? ps pi) (:lit o))                         (update m si add-term (ps pi) (:lang o) (:lit o))
                              (and (= (skos "notation") pi) (:lit o))                  (update-in m [si :notation] #(or % (:lit o)))
                              (and (up pi) (:iri o))                                   (update-in m [si :broader] (fnil conj #{}) (canonical (:iri o)))
                              (and (= (skos "narrower") pi) (:iri o))                  (update-in m [(canonical (:iri o)) :broader] (fnil conj #{}) si)
                              :else m)))
                        {} triples)
        found   (into {} (for [[iri {:keys [concept? pref alt notation broader]}] by-node :when concept?]
                           [iri {:concept (cond-> {:id iri :labels (update-vals pref first)
                                                   :alts (merge-with into (into {} (keep (fn [[l vs]] (when (next vs) [l (vec (rest vs))]))) pref) alt)}
                                            notation (assoc :notation notation))
                                 :broader (or broader #{})}]))]
    {:id       id
     :concepts found
     :by-label (delay (label-index (for [[iri {:keys [concept]}] found
                                         l (concat (vals (:labels concept)) (mapcat val (:alts concept)))]
                                     [l iri])))}))

(defn iconclass-scheme
  "Iconclass (`iconclass/read-scheme`), looked up by label as any scheme."
  [ic]
  (assoc ic :by-label (delay (label-index (for [n (iconclass/notations ic) l (vals (:labels (iconclass/concept ic n)))]
                                            [l (iconclass/notation->iri n)])))))

(defn- iconclass? [scheme] (contains? scheme :listed))

(defn concept
  "The concept `iri` names in `scheme`, `{:id :notation :labels {lang label}
   :alts {lang [label…]}}`, or nil when the scheme holds none."
  [scheme iri]
  (if (iconclass? scheme)
    (some->> (iconclass/iri->notation iri) (iconclass/concept scheme))
    (get-in scheme [:concepts (canonical iri) :concept])))

(defn broader
  "The canonical IRIs of the concepts directly broader than `iri` in
   `scheme`."
  [scheme iri]
  (if (iconclass? scheme)
    (into #{} (map iconclass/notation->iri) (some->> (iconclass/iri->notation iri) (iconclass/broader scheme)))
    (get-in scheme [:concepts (canonical iri) :broader] #{})))

(defn ancestors
  "Every concept broader than `iri` in `scheme`, nearest first:
   `[[iri steps]…]`."
  [scheme iri]
  (iconclass/ancestors-by #(broader scheme %) (canonical iri)))

(defn concept-ids
  "The canonical IRIs of the concepts the scheme's file lists, sorted."
  [scheme]
  (if (iconclass? scheme)
    (map iconclass/notation->iri (iconclass/notations scheme))
    (sort (keys (:concepts scheme)))))

(defn label
  "The preferred label of concept `c` in `lang`, else in no language, in
   English, or in the first language it has."
  [{:keys [labels]} lang]
  (or (get labels lang) (get labels nil) (get labels "en") (val (first (sort-by (comp str key) (or (seq labels) {nil nil}))))))

(defn by-label
  "The canonical IRIs of the concepts of `scheme` one of whose labels is
   `s`, case, accents and spacing apart. Iconclass's keywords are no labels."
  [scheme s]
  (get @(:by-label scheme) (fold s) #{}))

;; ---------------------------------------------------------------------------
;; Reading one
;; ---------------------------------------------------------------------------

(defn triples-of
  "The triples of RDF file `path`: N-Triples by its `.nt` extension, else
   RDF/XML. Turtle is not read."
  [path]
  (let [s (slurp (io/file path) :encoding "UTF-8")]
    (case (authorities/sniff-format path s)
      :ntriples (nt/parse s)
      :rdfxml   (rdfxml/parse s)
      (throw (ex-info (str path ": not a SKOS file in N-Triples or RDF/XML") {:path (str path)})))))

(defn read-scheme
  "The scheme at `path`: Iconclass's data directory, or a SKOS file
   (N-Triples or RDF/XML). `:langs` are the languages read of Iconclass's
   texts."
  [path opts]
  (if (.isDirectory (io/file path))
    (iconclass-scheme (iconclass/read-scheme path (cond-> {} (:langs opts) (assoc :langs (:langs opts)))))
    (let [s (from-triples (triples-of path) {})]
      (when (empty? (:concepts s))
        (throw (ex-info (str path " holds no skos:Concept") {:path (str path)})))
      (assoc s :id (:scheme (identify (first (concept-ids s))))))))
