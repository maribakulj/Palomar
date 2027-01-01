(ns palomar.fidelity.rdf-standard
  "What the audit of an RDF target holds the document to, said here and not
   asked of the exporter (ADR 0176).

   The audit used to build the triples it expects with the exporter's own
   functions. A fault in one of them was then in the document and in the
   expectation both, and no comparison saw it: an embodiment written as a
   realization, a note left out, every string tagged German. Here are the
   audit's own: the IRI of each term, by the namespace its vocabulary is
   published under; what the RDF view expresses; how a node is named; which
   notes and identifiers it states. Nothing here calls
   `palomar.plugins.lrmoo.export`."
  (:require [clojure.string :as str]
            [palomar.identity :as identity]
            [palomar.model :as model]))

(def namespaces
  "Keyword namespace -> the IRI its vocabulary's terms are published under:
   LRMoo 1.0 (IFLA), CIDOC CRM (ICOM), SKOS (W3C), RiC-O (ICA)."
  {"lrmoo" "http://iflastandards.info/ns/lrm/lrmoo/"
   "crm"   "http://www.cidoc-crm.org/cidoc-crm/"
   "skos"  "http://www.w3.org/2004/02/skos/core#"
   "rico"  "https://www.ica.org/standards/RiC/ontology#"})

(def crm-base (namespaces "crm"))
(def rdf-type "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")
(def identified-by "http://www.cidoc-crm.org/cidoc-crm/P1_is_identified_by")
(def symbolic-content "http://www.cidoc-crm.org/cidoc-crm/P190_has_symbolic_content")
(def has-note "http://www.cidoc-crm.org/cidoc-crm/P3_has_note")
(def appellation-class "http://www.cidoc-crm.org/cidoc-crm/E41_Appellation")
(def identifier-class "http://www.cidoc-crm.org/cidoc-crm/E42_Identifier")

;; the named graphs of a dataset, and the class of each (ADR 0029)
(def facts-graph      "urn:palomar:graph:facts")
(def proposals-graph  "urn:palomar:graph:proposals")
(def history-graph    "urn:palomar:graph:history")
(def provenance-graph "urn:palomar:graph:provenance")

(def graph-classes
  "Named graph -> the IRI of its class, which the default graph states."
  {facts-graph      "urn:palomar:vocab#FactGraph"
   proposals-graph  "urn:palomar:vocab#ProposalGraph"
   history-graph    "urn:palomar:vocab#HistoryGraph"
   provenance-graph "urn:palomar:vocab#ProvenanceGraph"})

(defn viewable?
  "True for a predicate the RDF view must express, or declare lost: any of a
   vocabulary it writes (`namespaces`), and an identity relation between
   agents (ADR 0061)."
  [p]
  (and (keyword? p) (boolean (or (namespaces (namespace p)) (identity/relation? p)))))

(defn term-iri
  "The IRI of class or property `k`, or nil for a term of no vocabulary here."
  [k]
  (if (identity/relation? k)
    (identity/relation-iris k)
    (some-> (namespace k) namespaces (str (name k)))))

(defn- escaped
  "`s` with each character but letters, digits and `._~!$&'()*+,;=@-`
   percent-encoded in UTF-8 (RFC 3986)."
  [s]
  (str/replace (str s) #"[^A-Za-z0-9._~!$&'()*+,;=@-]+"
               (fn [run] (str/join (map #(String/format java.util.Locale/ROOT "%%%02X" (object-array [%])) (.getBytes ^String run "UTF-8"))))))

(defn node-iri
  "The IRI of the node of entity id `id`, of no authority IRI, under `base`
   (nil: `urn:palomar:`)."
  [base id]
  (cond (string? id)  id
        (not (keyword? id)) (str (or base "urn:palomar:") (escaped id))
        base          (str base (escaped (namespace id)) "/" (escaped (name id)))
        :else         (str "urn:palomar:" (escaped (namespace id)) ":" (escaped (name id)))))

(defn- minted [base kind node v]
  (str (if base (str base kind "/") (str "urn:palomar:" kind ":")) (model/sha256-hex (str node "|" v) 16)))

(defn appellation-iri
  "The IRI of the appellation of node `node` holding string `v`."
  [base node v]
  (minted base "appellation" node v))

(defn identifier-iri
  "The IRI of the identifier `v` of node `node`."
  [base node v]
  (minted base "identifier" node v))

(defn manifestation
  "The one resource `record` describes, or nil when it has none or several: its
   Manifestation, or, where it has none, the activity or the made thing keyed by
   the record alone."
  [record]
  (let [[m & more] (or (seq (filter #(= :lrmoo/F3_Manifestation (:kind %)) (:entities record)))
                       (filter #(and (#{:crm/E7_Activity :crm/E22_Human-Made_Object} (:kind %)) (= [(:kind %) [(str (:id record))]] (:key %))) (:entities record)))]
    (when-not more m)))

(defn note?
  "Function of an assertion to whether it is a note of `record` among `as`: a
   text on the record, or on a fragment the record's notes name."
  [record as]
  (let [rid    (:id record)
        own    (into #{rid} (for [{:keys [subject predicate value]} as
                                  :when (and (= [rid :canon/note] [subject predicate]) (model/reference-value? value))]
                              (:value/target value)))]
    (fn [{:keys [subject predicate value]}]
      (boolean (and (= :canon/note predicate) (own subject) (string? value) (not (str/blank? value)))))))

(defn language-tag
  "`l`, a language as the source writes it, as the tag of an RDF literal (BCP
   47: subtags of one to eight letters or digits, the first of letters), or nil
   when it is none."
  [l]
  (when (string? l)
    (let [[primary & subtags] (str/split (str/trim l) #"[-_]" -1)]
      (when (and (re-matches #"[A-Za-z]{1,8}" primary) (every? #(re-matches #"[A-Za-z0-9]{1,8}" %) subtags))
        (str/join "-" (cons primary subtags))))))

(def ^:private crm-classes
  "LRMoo class -> the CIDOC CRM classes LRMoo 1.0 makes it a subclass of, which a
   CRM view types its entities with: an event of creation under each of its two."
  {:lrmoo/F1_Work                    #{"E89_Propositional_Object"}
   :lrmoo/F2_Expression              #{"E73_Information_Object"}
   :lrmoo/F3_Manifestation           #{"E73_Information_Object"}
   :lrmoo/F5_Item                    #{"E24_Physical_Human-Made_Thing"}
   :lrmoo/F27_Work_Creation          #{"E65_Creation"}
   :lrmoo/F28_Expression_Creation    #{"E12_Production" "E65_Creation"}
   :lrmoo/F30_Manifestation_Creation #{"E12_Production" "E65_Creation"}
   :lrmoo/F32_Item_Production_Event  #{"E12_Production"}})

(def ^:private crm-properties
  "LRMoo property -> the CIDOC CRM property LRMoo 1.0 makes it a sub-property of."
  {:lrmoo/R3_is_realised_in "P130_shows_features_of"
   :lrmoo/R4_embodies       "P165_incorporates"
   :lrmoo/R7_exemplifies    "P128_carries"
   :lrmoo/R16_created       "P94_has_created"
   :lrmoo/R17_created       "P94_has_created"
   :lrmoo/R24_created       "P94_has_created"
   :lrmoo/R27_materialized  "P16_used_specific_object"})

(defn- in-view
  "The terms target `to` writes for the term of IRI `own` whose CRM ones are
   `supers`: the pure CRM view those alone, and none for a RiC-O term, which
   CRM does not express; the additive one both, any other the term itself."
  [to own supers]
  (let [supers (map #(str crm-base %) supers)]
    (set (case to
           :crm-only (or (seq supers) (remove #(str/starts-with? % (namespaces "rico")) (keep identity [own])))
           :crm      (cons own supers)
           (keep identity [own])))))

(defn predicate-iris
  "The IRIs target `to` writes predicate `p` as, each of them; an identity relation between
   agents, each term its rule gives it (`owl:sameAs` or its own, ADR 0061)."
  [to p]
  (if (identity/relation? p)
    (identity/output-iris p)
    (in-view to (term-iri p) (some-> (crm-properties p) list))))

(defn class-iris
  "The classes target `to` types an entity of `kind` with, each of them."
  [to kind]
  (if-let [own (term-iri kind)] (in-view to own (crm-classes kind)) #{}))
