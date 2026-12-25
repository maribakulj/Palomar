;; Linked Art schema conformance of a corpus's output (V9, R1).
;;
;;   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/la_validate.clj <corpus-dir> [<max-records>] [<out-dir>]
;;
;; Converts each record of the corpus to Linked Art, as run.clj does, and
;; validates every document against the official Linked Art json-validator
;; schema of its type (test/fixtures/conformance/linked-art/schema/, the set
;; palomar.eval.linked-art-conformance-test validates against): a
;; LinguisticObject against text.json, a HumanMadeObject against
;; object.json, a VisualItem against image.json, a Person, a Group, a Place,
;; a Set against theirs. A document of another type is counted as
;; `:no-schema`.
;;
;; The schema is stricter than real Linked Art (that test's ns doc): it
;; models a reference as id-only and requires the id. Each error is kept with
;; its message key and the JSON path it is at, so that the report can tell
;; a reference with no id (a local agent Palomar mints no authority for)
;; from a wrong type or an unknown property. <out-dir>/<corpus>.la-schema.edn
;; holds, per document type, the documents read, those with no error, the
;; tally of `[key path-pattern]` (array indexes as `*`) and up to 20
;; examples of each.

(require '[clojure.data.json :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert])
(import '[com.networknt.schema SchemaLocation SchemaRegistry SpecificationVersion]
        '[com.networknt.schema.serialization JsonMapperFactory]
        '[java.util HashMap]
        '[java.util.function Consumer])

(def schema-dir "test/fixtures/conformance/linked-art/schema/")
(def iri-base "https://linked.art/api/1.0/schema/")

(defn- normalize-2020-12
  "The draft-7 `items:[…]` tuple of core.json as draft-2020-12's
   `prefixItems`, as the conformance test loads it."
  [s]
  (str/replace s #"\"items\"(\s*):(\s*)\[" "\"prefixItems\"$1:$2["))

(def registry
  (let [m (HashMap.)]
    (doseq [f (.listFiles (io/file schema-dir)) :when (str/ends-with? (.getName f) ".json")]
      (.put m (str iri-base (.getName f)) (normalize-2020-12 (slurp f))))
    (SchemaRegistry/withDefaultDialect SpecificationVersion/DRAFT_2020_12
                                       (reify Consumer (accept [_ b] (.schemas b m))))))

(def schema-of
  {"LinguisticObject" "text.json" "HumanMadeObject" "object.json" "VisualItem" "image.json"
   "Person" "person.json" "Group" "group.json" "Place" "place.json" "Set" "set.json"})

(def schemas (into {} (for [[t f] schema-of] [t (.getSchema registry (SchemaLocation/of (str iri-base f)))])))
(def mapper (JsonMapperFactory/getInstance))

(defn- errors [schema doc]
  (mapv (fn [e] [(.getMessageKey e) (str/replace (str (.getInstanceLocation e)) #"/\d+" "/*")])
        (.validate schema (.readTree mapper doc))))

(def format->spoke
  {"intermarc" [:intermarc {}] "unimarc" [:unimarc {}] "marc21" [:marc21 {}] "mods" [:mods {}]
   "oai" [:oai {:metadata-prefix "oai_dc"}] "oai-lido" [:oai {:metadata-prefix "lido"}] "iiif" [:iiif {}]})

(let [[dir mx out] *command-line-args*
      mx  (if mx (parse-long mx) Long/MAX_VALUE)
      out (or out "target/campaign")
      man (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (format->spoke (:format man))
      recs (->> (:pages man)
                (mapcat (fn [{:keys [file]}]
                          (try (:records (convert/to-wemi from opts (slurp (io/file dir file))))
                               (catch Throwable _ nil))))
                (take mx))
      acc (atom {})]
  (doseq [r recs
          :when (convert/accepts? :linked-art (convert/resource-type r))
          :let [o (try (:output (convert/export-records :linked-art [r] {})) (catch Throwable e (str "!" (ex-message e))))]
          doc (remove str/blank? (str/split-lines (or o "")))
          :let [t (try (get (json/read-str doc) "type") (catch Throwable _ ::unreadable))
                s (schemas t)
                es (if s (errors s doc) [])]]
    (swap! acc (fn [m]
                 (-> m
                     (update-in [t :documents] (fnil inc 0))
                     (update-in [t :valid] (fnil + 0) (if (and s (empty? es)) 1 0))
                     (update-in [t :no-schema] (fnil + 0) (if s 0 1))
                     (update-in [t :errors] #(merge-with + (or % {}) (frequencies (distinct es))))
                     (update-in [t :examples] (fn [ex] (reduce (fn [ex e] (if (< (count (get ex e)) 20) (update ex e (fnil conj []) (str (:id r))) ex))
                                                               (or ex {}) (distinct es))))))))
  (println (format "%s: %d records" (:source man) (count recs)))
  (doseq [[t {:keys [documents valid no-schema errors]}] (sort-by key @acc)]
    (println (format "  %-18s %6d documents, %6d valid%s" t documents valid (if (pos? no-schema) (str ", " no-schema " with no schema") "")))
    (doseq [[[k at] n] (take 8 (sort-by (comp - val) errors))]
      (println (format "      %6d  %-22s %s" n k at))))
  (.mkdirs (io/file out))
  (spit (io/file out (str (:source man) ".la-schema.edn")) (pr-str @acc))
  (shutdown-agents))
