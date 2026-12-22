(ns palomar.iconography.tables
  "Iconographic descriptions given as a table: a line a record, a cell of
   terms (ADR 0092). An inventory or an open-data export has its indexing in
   that form before it has it in LIDO.

   A cell is read by a grammar (`grammars`):
   - `:list`, terms separated by `;`: notations, IRIs or labels;
   - `:joconde`, the syntax of the French museums' `Sujet représenté`:
     `theme (element : precision, precision, element ; element)`, nested.

   A table is no record of the pivot: it has no document to describe. It is
   indexed terms, translated as such (`translate-table`)."
  (:require [clojure.string :as str]
            [palomar.iconography.descriptions :as descriptions]
            [palomar.iconography.schemes :as schemes]))

(defn- read-list [cell]
  {:terms (vec (for [t (str/split cell #";") :let [t (str/trim t)] :when (seq t)] {:term t :under []})) :balanced? true})

(defn- read-joconde
  "A term opens a level at `(`, that `)` closes; `:` puts what follows, up to
   the next `;` or `)`, under the term before it."
  [cell]
  (loop [[t & more] (re-seq #"[();:,]|[^();:,]+" cell), path [], last-term nil, terms [], balanced? true]
    (let [groups (count (filter #{:open} path))
          words  (fn [p] (filterv string? p))]
      (case t
        nil {:terms terms :balanced? (and balanced? (zero? groups))}
        "(" (recur more (conj path :open (or last-term "")) nil terms balanced?)
        ")" (let [p (loop [p path] (cond (empty? p) p (= :open (peek p)) (pop p) :else (recur (pop p))))]
              (recur more p nil terms (and balanced? (pos? groups))))
        ":" (recur more (cond-> path last-term (conj :of last-term)) nil terms balanced?)
        ";" (recur more (loop [p path] (if (some #{:of} (drop (inc (.lastIndexOf ^java.util.List p :open)) p)) (recur (pop p)) p)) nil terms balanced?)
        "," (recur more path nil terms balanced?)
        (let [term (str/trim t)]
          (if (= "" term)
            (recur more path last-term terms balanced?)
            (recur more path term (conj terms {:term term :under (filterv seq (words path))}) balanced?)))))))

(def grammars
  "Grammar → how it reads a cell: `{:terms [{:term :under [term…]}…]
   :balanced?}`, `:under` the terms a term is given under, outermost first."
  {:list read-list :joconde read-joconde})

(defn read-cell
  "`cell` by `grammar` (`grammars`)."
  [grammar cell]
  ((grammars grammar) (str cell)))

(defn read-table
  "The rows of tab-separated `text`, whose first line names its columns:
   `[{:record id :terms :balanced?}…]`, from the columns `:id` and
   `:subject`, its cells read by `:grammar` (default `:list`). A row with an
   empty cell has no terms."
  [text {:keys [id subject grammar] :or {grammar :list}}]
  (let [[head & rows] (remove str/blank? (str/split-lines (str/replace-first text "\uFEFF" "")))
        columns (mapv str/trim (str/split (str head) #"\t" -1))
        at      (fn [c] (let [i (.indexOf ^java.util.List columns c)]
                          (when (neg? i) (throw (ex-info (str "the table has no column " (pr-str c)) {:column c :columns columns})))
                          i))
        [i s]   [(at id) (at subject)]]
    (when-not (grammars grammar) (throw (ex-info (str "no grammar " grammar) {:grammars (sort (keys grammars))})))
    (vec (for [r rows :let [cells (str/split r #"\t" -1)]]
           (assoc (read-cell grammar (nth cells s "")) :record (str/trim (nth cells i "")))))))

(defn- term-description
  "Term `t` as `descriptions/say` takes it: an IRI; an Iconclass notation,
   which its syntax tells; a label of `scheme`; an id of vocabulary
   `from-id`, which `scheme` holds or, when none is given, one with a digit
   in it (`homme` is no id of the Joconde lists); else words."
  [scheme from-id t]
  (let [coined (when from-id (:iri (schemes/coin from-id t)))]
    (cond
      (re-find #"^https?://" t)                            {:iris [t]}
      (and coined (= :iconclass from-id))                  {:iris [coined]}
      (and scheme (seq (schemes/by-label scheme t)))       {:label t}
      (and coined (if scheme (schemes/concept scheme coined) (re-find #"\d" t))) {:iris [coined]}
      :else                                                {:label t})))

(defn translate-table
  "The terms of `rows` (`read-table`) in the target vocabulary of `ctx`
   (`descriptions/context`), words looked up as labels of the source one:
   one entry a term, as a record's report gives them, with its `:term` and
   what it is `:under`."
  [ctx rows]
  (let [ctx (assoc ctx :labels? true)
        say (memoize (fn [t] (descriptions/report-entry (descriptions/say ctx (term-description (:from ctx) (:from-id ctx) t)))))]
    (for [{:keys [record terms]} rows, {:keys [term under]} terms]
      (merge {:record record :label term :under under} (say term)))))

(defn usage
  "The concepts of `scheme` (`:from-id` its vocabulary) the terms of `rows`
   name, most used first: `[[iri n]…]`. An ambiguous label counts for none."
  [scheme from-id rows]
  (let [concept (memoize (fn [t] (let [{:keys [iris label]} (term-description scheme from-id t)
                                       cs (if label (schemes/by-label scheme label) (map schemes/canonical iris))]
                                   (when (= 1 (count cs)) (first cs)))))]
    (sort-by (juxt (comp - val) key) (frequencies (keep (comp concept :term) (mapcat :terms rows))))))

(def ^:private columns
  ["record" "term" "outcome" "relation" "status" "target" "target_label" "steps" "through" "mapping_set" "mapping_row"])

(defn report->tsv
  "`report` (`translate-table`, `descriptions/translate-record`) as a table: a
   line an answer, or one line for a description with none."
  [report]
  (let [cell #(str/replace (str (if (keyword? %) (if (namespace %) (subs (str %) 1) (name %)) %)) #"[\t\r\n]+" " ")
        line #(str (str/join "\t" (map cell %)) "\n")]
    (str (line columns)
         (str/join (for [{:keys [record label concept outcome answers]} report
                         a (or (seq answers) [nil])]
                     (line [record (or label concept) outcome (:relation a) (:status a) (:object a) (:label a) (:steps a) (:through a) (:set a) (:row a)]))))))
