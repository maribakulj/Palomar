(ns palomar.plugins.unread
  "What a reader did not read (ADR 0205): the one accounting step of the
   readers of a tree (LIDO, EAD, EAC-CPF, IIIF, INTERMARC-NG).

   A document is a set of leaves: each element that holds text of its own and
   each attribute of an XML tree, each string, number or boolean of a JSON
   one. A reader says which it read, by their paths; `losses` reports every
   other one, by name and value. So an element or a key its author did not
   foresee is a loss of the report, not a silence: nothing is looked up in a
   list of the names a reader knows.

   Two things are not reported, both stated by the reader: an XML element
   under one read whole (the markup inside a note), and the names of its
   `:ignored` table, `{name reason}`, which carry nothing of the description
   or which the reader consults to decide how it reads another value."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]))

(defn- local [k] (name k))

(defn- own-text? [el] (some #(and (string? %) (not (str/blank? %))) (:content el)))

(defn- text [el]
  (-> (str/join " " (filter string? (tree-seq map? :content el))) (str/replace #"\s+" " ") str/trim))

(defn xml-leaves
  "The leaves of the element `node`, `[el path]`, as `{:field :name :path
   :value}`, in document order: an attribute's field is `element.attribute`,
   its name `@attribute` and its path ends in `/@attribute`. A path is the XPath the readers write as evidence,
   each step a local name and a rank. `apart` names the elements that are
   leaves of their own even under one read whole (a heading the reader takes
   off a note); any other element under one of `read` is read with it."
  ([node read] (xml-leaves node read #{}))
  ([node read apart]
   (letfn [(walk [[el path] covered?]
             (let [nm       (local (:tag el))
                   covered? (boolean (or (contains? read path) (and covered? (not (contains? apart nm)))))
                   ;; mixed content is one value, its markup included
                   own?     (own-text? el)
                   kids     (second (reduce (fn [[ranks out] c]
                                              (let [n (local (:tag c)) r (inc (get ranks n 0))]
                                                [(assoc ranks n r) (conj out [c (str path "/*[local-name()='" n "'][" r "]")])]))
                                            [{} []] (filter map? (:content el))))]
               (concat
                (when (and own? (not covered?)) [{:field nm :name nm :path path :value (text el)}])
                (for [[k v] (:attrs el) :when (not (str/blank? v))]
                  {:field (str nm "." (local k)) :name (str "@" (local k)) :path (str path "/@" (local k)) :value v})
                (mapcat #(walk % (or covered? own?)) kids))))]
     (walk node false))))

(defn json-leaves
  "The leaves of the JSON value `v` at `path` (the keys and ranks that lead
   to it), as `{:field :name :path :value}`, its name its own key; `field`
   names a leaf from its path. A null is no value."
  [v path field]
  (cond
    (map? v)        (mapcat (fn [[k x]] (json-leaves x (conj path k) field)) v)
    (sequential? v) (apply concat (map-indexed (fn [i x] (json-leaves x (conj path i) field)) v))
    (nil? v)        []
    :else           [{:field (field path) :name (last (filter string? path)) :path path :value (str v)}]))

(defn part-of
  "`leaf` of an XML tree named by the part of the document it is in, rather
   than by its own element: the first element on its path under `prefix` that
   is not in `skip` (`controlaccess` for a `part` inside one). A leaf with no
   such element keeps its field."
  [{:keys [name path] :as leaf} prefix skip]
  (let [steps (map second (re-seq #"local-name\(\)='([^']+)'" (subs path (count prefix))))]
    (if-let [top (or (first (remove skip steps)) (last steps))]
      (assoc leaf :field (str top (when (str/starts-with? name "@") (str "." (subs name 1)))))
      leaf)))

(defn losses
  "One `:dropped` import loss for each distinct field and value of `leaves`
   that is not read: its path is not in `read`, nor its field or its name
   in `ignored`. `subject` is the record's id, `format` the namespace of the
   loss's `:source-field` and `label` the reader's name in the message."
  [{:keys [subject format label read ignored]} leaves]
  (let [skip? (fn [{:keys [field name path]}] (or (contains? read path) (contains? ignored field) (contains? ignored name)))
        left  (map (juxt :field :name :value) (remove skip? leaves))
        times (frequencies left)]
    (for [[field name value :as leaf] (distinct left)
          :let [n (times leaf)]]
      (dx/loss {:category :dropped :subject subject :edge :import :source-field (keyword format field) :value value
                :aspect (if (str/starts-with? name "@") :qualifier :value)
                :message (str field (when-not (str/ends-with? field (str/replace name "@" ".")) (str " (" name ")"))
                              " " (pr-str value) (when (< 1 n) (str ", " n " times,")) " is not read by the " label " importer")}))))
