(ns palomar.eval.output-invariants
  "What every output of a guaranteed conversion must be, whatever its input
   (ADR 0081): no control character but tab, line feed and carriage return;
   its text in Unicode NFC; and valid in its syntax. MARCXML is validated
   against the MARC 21 slim schema and MODS against MODS 3.7, both vendored
   under `resources/palomar/schemas/` and never fetched; Dublin Core holds,
   in each `metadata`, only the fifteen elements of the Dublin Core element
   set, as text with at most an `xml:lang` (what `simpledc` allows); the RDF
   targets are parsed by Jena, strictly; IIIF and Linked Art are JSON
   documents with their context, `id` and `type`. Linked Art's own schema is
   stricter than Linked Art, and checked by its conformance eval
   (`palomar.eval.linked-art-conformance-test`).

   Used by the property tests and by the campaign (`dev/campaign/run.clj`);
   test-only, like Jena."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.io StringReader]
           [java.net URI]
           [java.text Normalizer Normalizer$Form]
           [javax.xml XMLConstants]
           [javax.xml.parsers DocumentBuilderFactory]
           [javax.xml.transform.dom DOMSource]
           [javax.xml.transform.stream StreamSource]
           [javax.xml.validation Schema SchemaFactory]
           [org.apache.jena.riot Lang RDFParser]
           [org.apache.jena.sparql.core DatasetGraphFactory]
           [org.w3c.dom Document Element Node]
           [org.w3c.dom.ls DOMImplementationLS LSResourceResolver]
           [org.xml.sax ErrorHandler InputSource SAXParseException]))

;; --- characters ------------------------------------------------------------

(def ^:private control
  "A control character no target gives a meaning to: C0 but tab, line feed
   and carriage return, DEL, and C1."
  #"[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F]")

(defn- character-errors [^String out]
  (cond-> []
    (re-find control out)
    (conj (let [m (re-matcher control out)]
            (.find m)
            (format "control character U+%04X at offset %d" (int (.charAt out (.start m))) (.start m))))
    (not (Normalizer/isNormalized out Normalizer$Form/NFC))
    (conj (str "not in Unicode NFC: "
               (pr-str (first (remove #(Normalizer/isNormalized % Normalizer$Form/NFC)
                                      (re-seq #"\S{0,20}\S\p{M}+\S{0,20}" out))))))))

;; --- XML -------------------------------------------------------------------

(defn- vendored [^String u]
  (let [x (URI. u)]
    (io/resource (str "palomar/schemas/" (.getHost x) (.getPath x)))))

(def ^:private ls
  (delay (-> (DocumentBuilderFactory/newInstance) .newDocumentBuilder .getDOMImplementation
             (.getFeature "LS" "3.0"))))

(def ^:private resolver
  (reify LSResourceResolver
    (resolveResource [_ _ _ _ system-id base-uri]
      (let [abs (str (if base-uri (.resolve (URI. base-uri) (URI. system-id)) (URI. system-id)))]
        (when-let [r (vendored abs)]
          (doto (.createLSInput ^DOMImplementationLS @ls)
            (.setSystemId abs)
            (.setByteStream (io/input-stream r))))))))

(defn- compile-schema ^Schema [^String u]
  (let [sf (doto (SchemaFactory/newInstance XMLConstants/W3C_XML_SCHEMA_NS_URI)
             (.setProperty XMLConstants/ACCESS_EXTERNAL_SCHEMA "")
             (.setResourceResolver resolver))]
    (.newSchema sf (doto (StreamSource. (io/input-stream (vendored u))) (.setSystemId u)))))

(def ^:private schemas
  (delay {:marc21 (compile-schema "http://www.loc.gov/standards/marcxml/schema/MARC21slim.xsd")
          :mods   (compile-schema "http://www.loc.gov/standards/mods/v3/mods-3-7.xsd")}))

(defn- parse-xml ^Document [^String doc]
  (let [dbf (doto (DocumentBuilderFactory/newInstance)
              (.setNamespaceAware true)
              (.setExpandEntityReferences false)
              (.setFeature "http://apache.org/xml/features/disallow-doctype-decl" true))]
    (.parse (doto (.newDocumentBuilder dbf) (.setErrorHandler nil)) (InputSource. (StringReader. doc)))))

(defn- violations [^Schema schema ^Node node]
  (let [errs (atom [])
        v    (.newValidator schema)]
    (.setErrorHandler v (reify ErrorHandler
                          (warning [_ _])
                          (error [_ e] (swap! errs conj (.getMessage ^SAXParseException e)))
                          (fatalError [_ e] (swap! errs conj (.getMessage ^SAXParseException e)))))
    (.validate v (DOMSource. node))
    (vec (take 5 @errs))))

(defn- elements [^Node n]
  (let [nl (.getChildNodes n)]
    (vec (for [i (range (.getLength nl)) :let [c (.item nl i)] :when (instance? Element c)] c))))

(def ^:private dc-ns "http://purl.org/dc/elements/1.1/")

(def ^:private dc-elements
  #{"title" "creator" "subject" "description" "publisher" "contributor" "date" "type"
    "format" "identifier" "source" "language" "relation" "coverage" "rights"})

(defn- dc-errors
  "Each `metadata` of a Dublin Core output holds only Dublin Core elements, as
   text, with no attribute but `xml:lang`."
  [^Element root]
  (vec (take 5 (for [^Element md (if (= "metadata" (.getLocalName root)) [root] (elements root))
                     ^Element e  (elements md)
                     :let [err (cond (not= dc-ns (.getNamespaceURI e))
                                     (str "an element outside Dublin Core: " (.getTagName e))
                                     (not (dc-elements (.getLocalName e)))
                                     (str "no such Dublin Core element: " (.getTagName e))
                                     (seq (elements e))
                                     (str "dc:" (.getLocalName e) " holds an element")
                                     (some #(not= "xml:lang" (.getNodeName (.item (.getAttributes e) %)))
                                           (range (.getLength (.getAttributes e))))
                                     (str "dc:" (.getLocalName e) " has an attribute other than xml:lang"))]
                     :when err]
                 err))))

(defn- xml-errors [to ^String out]
  (let [d (try (parse-xml out) (catch Exception e (ex-message e)))]
    (if (string? d)
      [(str "not well-formed XML: " d)]
      (let [root (.getDocumentElement ^Document d)]
        (case to
          :dc (dc-errors root)
          (violations (get @schemas to) root))))))

;; --- RDF and JSON ----------------------------------------------------------

(def ^:private rdf-langs
  {:ntriples Lang/NTRIPLES :crm Lang/NTRIPLES :crm-only Lang/NTRIPLES :prov Lang/NTRIPLES
   :nquads Lang/NQUADS :turtle Lang/TURTLE :trig Lang/TRIG :jsonld Lang/JSONLD})

(defn- rdf-errors [to ^String out]
  (try (-> (RDFParser/create) (.fromString out) (.lang ^Lang (rdf-langs to)) (.strict true)
           (.parse (DatasetGraphFactory/create)))
       []
       (catch Exception e [(str "not valid " (name to) ": " (ex-message e))])))

(def ^:private json-contexts
  {:iiif       "http://iiif.io/api/presentation/3/context.json"
   :linked-art "https://linked.art/ns/v1/linked-art.json"})

(defn- json-docs
  "The documents of a JSON output: one, or (Linked Art, one per entity) a
   stream of them, one after another."
  [^String out]
  (let [r (java.io.PushbackReader. (StringReader. out) 64)]
    (loop [acc []]
      (let [x (json/read r :eof-error? false :eof-value ::eof)]
        (if (= ::eof x) acc (recur (conj acc x)))))))

(defn- json-errors [to ^String out]
  (let [docs (try (json-docs out) (catch Exception e (ex-message e)))]
    (if (string? docs)
      [(str "not well-formed JSON: " docs)]
      (vec (take 5 (for [d docs
                         :let [ctx (get d "@context")
                               shared (when (= :iiif to)
                                        (first (for [[id n] (frequencies (for [x (tree-seq coll? seq d) :when (and (map? x) (#{"Canvas" "AnnotationPage" "Annotation"} (get x "type")))]
                                                                           (get x "id")))
                                                     :when (< 1 n)] id)))
                               err (cond (not (map? d)) "a document that is not an object"
                                         shared (str "several resources of one id " shared)
                                         (not (if (string? ctx) (= ctx (json-contexts to)) (some #{(json-contexts to)} ctx)))
                                         (str "a document without the context " (json-contexts to))
                                         (not (string? (get d "id"))) "a document without an id"
                                         (not (string? (get d "type"))) "a document without a type")]
                         :when err]
                     err))))))

;; --- all -------------------------------------------------------------------

(def checked-targets
  "The targets whose output these invariants check: the V1 perimeter's."
  (into #{:marc21 :mods :dc :iiif :linked-art} (keys rdf-langs)))

(defn errors
  "What is wrong with `out`, the output of target `to`: a vector of messages,
   empty when it holds no control character, is in NFC and is valid in its
   syntax. An empty output is valid: a target may write nothing for a record."
  [to ^String out]
  (if (str/blank? out)
    []
    (into (character-errors out)
          (cond (#{:marc21 :mods :dc} to) (xml-errors to out)
                (rdf-langs to)            (rdf-errors to out)
                (json-contexts to)        (json-errors to out)
                :else                     []))))
