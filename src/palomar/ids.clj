(ns palomar.ids
  "Entity id schemes (ADR 0066): which scheme a document's ids were minted
   under, the map from one scheme's ids to another's, and the migration of a
   curated document onto it, its decisions with it.

   Scheme 2 (128 bits) is the current one; scheme 1 (64 bits) was the first
   half of the same digest. An id is computed again from the key its entity
   keeps (`:key`), the ids that key names first taken to the scheme, so:

   - a scheme 2 document maps onto scheme 1 by itself;
   - a scheme 1 document, written before entities kept their key, maps onto
     scheme 2 against a scheme 2 document of the same sources (a re-import):
     an old id is matched by the new entity whose scheme 1 id it is.

   `migrate` rewrites a document's entity ids by such a map, wherever they
   occur (entities, subjects, references, annotations, diagnostics), and
   re-points every annotation to the new id of the assertion it is about: an
   assertion id is a digest of its subject, predicate and value, so it changes
   with its subject's id. A curation decision thereby survives the change of
   scheme."
  (:require [clojure.string :as str]
            [clojure.walk :as walk]
            [palomar.model :as model]
            [palomar.plugins.lrmoo.export :as export]))

(defn scheme-of
  "The scheme entity id `id` was minted under, 1 or 2; nil for an id that is
   not a minted one (an IRI kept as is, a hand-made id)."
  [id]
  (cond (model/minted-entity-id? 2 id) 2
        (model/minted-entity-id? 1 id) 1))

(defn- entities [records] (distinct (mapcat :entities records)))

(defn schemes
  "`{scheme n}`: how many distinct entities of `records` have an id of each
   scheme (`nil` for ids minted under none)."
  [records]
  (frequencies (map (comp scheme-of :id) (entities records))))

(defn- pair [from to e] (cond-> {:from from :to to :kind (:kind e)} (:iri e) (assoc :iri (:iri e))))

(def ^:private id-text
  "An entity id printed in a string (a key part `str` made of one)."
  #":ent/[A-Za-z0-9_.+-]+\.(?:[0-9a-f]{32}|[0-9a-f]{16})(?![0-9a-f])")

(defn- resolver
  "A function from an entity id of `es` to its id under `scheme`, or nil.
   An entity that keeps its key is minted again from it, every entity id the
   key names (a Manifestation in an event's key, a local agent in a person
   node's) taken to `scheme` first, so that the key is the one an import
   under `scheme` would have built; a scheme 2 id without key is cut to its
   first half for scheme 1, which is its scheme 1 id when its key named no
   other entity."
  [es scheme]
  (let [idx  (into {} (map (juxt :id identity)) es)
        memo (atom {})]
    (letfn [(to [id]
              (if (contains? @memo id)
                (@memo id)
                (let [e (idx id)
                      r (cond
                          (:key e)                               (let [[kind key] (:key e)]
                                                                   (model/remint scheme {:key [kind (rekey key)]}))
                          (= scheme (scheme-of id))              id
                          (and (= 1 scheme) (= 2 (scheme-of id))) (model/entity-id-v1 id)
                          :else                                  nil)]
                  (swap! memo assoc id r)
                  r)))
            (part [p]
              (cond
                (and (keyword? p) (scheme-of p)) (or (to p) p)
                (string? p) (str/replace p id-text (fn [m] (str (or (to (keyword (subs m 1))) (subs m 1)))))
                (vector? p) (mapv part p)
                :else p))
            (rekey [key] (if (vector? key) (mapv part key) key))]
      to)))

(defn ids-map
  "The map of entity ids from one scheme onto another, as
   `{:pairs [{:from :to :kind :iri?}] :unmapped [id ..]}`, pairs sorted by
   `:from`.

   - `(ids-map records)`: one document. A scheme 2 id is paired with its
     scheme 1 id, a scheme 1 id with its scheme 2 id, each computed from the
     entity's `:key` (`resolver`); a scheme 1 id without key is unmapped.
   - `(ids-map old new)`: two documents of the same sources, `old` under
     scheme 1, `new` under scheme 2 (a re-import). Each old id is paired with
     the new entity whose scheme 1 id it is, else it is unmapped."
  ([records]
   (let [es (entities records)
         v1 (resolver es 1)
         v2 (resolver es 2)
         ps (keep (fn [e]
                    (case (scheme-of (:id e))
                      2 (when-let [from (v1 (:id e))] (pair from (:id e) e))
                      1 (when-let [to (v2 (:id e))] (pair (:id e) to e))
                      nil))
                  es)]
     {:pairs    (vec (sort-by (comp str :from) (distinct ps)))
      :unmapped (vec (sort-by str (distinct (keep #(when (and (= 1 (scheme-of (:id %))) (nil? (v2 (:id %)))) (:id %)) es))))}))
  ([old new]
   (let [es    (entities new)
         v1    (resolver es 1)
         by-v1 (into {} (keep #(when (= 2 (scheme-of (:id %))) (when-let [k (v1 (:id %))] [k %]))) es)
         olds  (distinct (filter #(= 1 (scheme-of %)) (map :id (entities old))))]
     {:pairs    (vec (sort-by (comp str :from) (keep #(when-let [e (by-v1 %)] (pair % (:id e) e)) olds)))
      :unmapped (vec (sort-by str (remove by-v1 olds)))})))

(defn ->tsv
  "`pairs` as TSV: a header, then one `from<TAB>to` line per pair."
  [pairs]
  (apply str "from\tto\n" (map #(str (:from %) "\t" (:to %) "\n") pairs)))

(defn ->same-as
  "`pairs` as N-Triples: `<from> owl:sameAs <to> .`, each id as its entity IRI
   (under `base-iri` when given, `palomar.plugins.lrmoo.export/*base-iri*`), so
   that a consumer holding the old IRIs can follow them to the new. An entity
   with an authority `:iri` is written under that IRI, whatever its id: it has
   no line."
  ([pairs] (->same-as pairs nil))
  ([pairs base-iri]
   (binding [export/*base-iri* base-iri]
     (apply str (map #(str "<" (export/entity-iri (:from %)) "> <http://www.w3.org/2002/07/owl#sameAs> <"
                           (export/entity-iri (:to %)) "> .\n")
                     (remove :iri pairs))))))

(defn- replace-keywords
  "`x` with every keyword `m` maps replaced by its image, and every string
   that is such a keyword printed (a cluster key, a key part) by its image's."
  [m x]
  (let [texts (into {} (map (fn [[k v]] [(str k) (str v)])) m)]
    (walk/postwalk #(cond (and (keyword? %) (contains? m %)) (m %)
                          (and (string? %) (contains? texts %)) (texts %)
                          :else %)
                   x)))

(defn migrate-record
  "`record` with its entity ids rewritten by `id-map` (`{old new}`) and its
   annotations re-pointed to the new ids of their assertions. `keys`
   (`{new-id key}`, optional) gives an entity the `:key` it lacks."
  ([record id-map] (migrate-record record id-map {}))
  ([record id-map keys]
   (let [asr-before (mapv model/assertion-id (:assertions record))
         moved      (-> record
                        (dissoc :annotations)
                        (->> (replace-keywords id-map))
                        (update :entities (fn [es] (some->> es (mapv #(if-let [k (and (not (:key %)) (keys (:id %)))]
                                                                        (assoc % :key k)
                                                                        %))))))
         asr-map    (into {} (remove (fn [[a b]] (= a b)))
                          (map vector asr-before (map model/assertion-id (:assertions moved))))]
     (cond-> moved
       (contains? record :annotations)
       (assoc :annotations (replace-keywords asr-map (replace-keywords id-map (:annotations record))))))))

(defn migrate
  "`records` (a document under scheme 1) moved onto the ids `pairs` names
   (`ids-map`'s), their decisions with them (`migrate-record`). With `new`,
   the scheme 2 document the pairs were matched against, each moved entity
   also takes the `:key` its new id was minted from."
  ([records pairs] (migrate records pairs nil))
  ([records pairs new]
   (let [id-map (into {} (map (juxt :from :to)) pairs)
         keys   (into {} (keep #(when (:key %) [(:id %) (:key %)])) (entities new))]
     (mapv #(migrate-record % id-map keys) records))))

(defn summary
  "A one-line account of a map: how many pairs, how many ids unmapped."
  [{:keys [pairs unmapped]}]
  (str (count pairs) " id" (when (not= 1 (count pairs)) "s") " mapped"
       (when (seq unmapped)
         (str ", " (count unmapped) " unmapped (no key, and no entity of the new document is their scheme 2 id): "
              (str/join " " (take 5 unmapped)) (when (< 5 (count unmapped)) " …")))))
