(ns palomar.iconography.iconclass
  "Iconclass as a concept scheme (ADR 0090): the grammar of a notation, its
   IRI, and the published CC0 data files.

   A notation is a base of digits and one letter (`25F23`), which may be
   doubled (`31AA`), then any number of names with digits after them
   (`11H(JEROME)36`), then a key (`(+46)`):

     25F23(LION)(+46)   beasts of prey: lion (+ sleeping animal(s))
     └base └name  └key

   Names and keys make the scheme open: a cataloguer writes `25F23(OCELOT)`
   where the schedules list `25F23(...)`, and adds to a base any key of the
   key set it takes. So a concept is looked up, not enumerated: it is
   `:listed`, `:keyed` (a base and one of its keys) or `:named` (a name of
   the cataloguer's own).

   **What is broader.** A notation is under its syntax's parent, itself less
   its last part (`syntactic-parent`), or under the nearest one the schedules
   hold. The files' own lists of children say the same, but for the doubled
   letter: they also list it under its undoubled counterpart (`25FF`,
   fabulous animals, under `25F`, animals; `12BB13`, goddesses, under
   `12B13`, gods). What doubling means varies by division (a woman, a
   fabulous thing, a variant, an opposite), so a counterpart is not taken to
   be broader: `counterpart` names it apart."
  (:refer-clojure :exclude [ancestors])
  (:require [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.net URLDecoder URLEncoder]))

;; ---------------------------------------------------------------------------
;; The notation
;; ---------------------------------------------------------------------------

(def ^:private grammar
  "Base (a letter other than J, perhaps doubled, or a 0 in its place, as in
   `140`), names, key."
  #"(\d(?:\d(?:0|([A-IK-Z])(\2)?\d*)?)?)((?:\([^()+][^()]*\)\d*)*)(?:\(\+(\d+)\))?")

(defn parse
  "The parts of notation `n`: `{:base :names [[name digits-after]…] :doubled?
   :key}`, each present only when `n` has it; nil when `n` is no notation."
  [n]
  (when (string? n)
    (when-let [[_ base _ doubled names k] (re-matches grammar n)]
      ;; a name needs two digits at least before it: 83(OVID, Metamorphoses XV)
      (when (or (< 1 (count base)) (= "" names))
        (cond-> {:base base}
          (seq names) (assoc :names (mapv (fn [[_ nm ds]] [nm ds]) (re-seq #"\(([^()]*)\)(\d*)" names)))
          doubled     (assoc :doubled? true)
          k           (assoc :key k))))))

(defn unparse
  "The notation of `parts` (`parse`)."
  [{:keys [base names key]}]
  (str base (apply str (mapcat (fn [[nm ds]] ["(" nm ")" ds]) names)) (when key (str "(+" key ")"))))

(def ^:private any-name "...")

(defn syntactic-parent
  "The notation the syntax of `n` puts it under: a key loses its last digit,
   a name is under the schedules' `(...)`, a base loses its last digit or
   letter. A doubled letter is under its division, not under the single
   letter, whose counterpart it is. Nil for a main division, and for what is
   no notation."
  [n]
  (when-let [{:keys [base names key doubled?] :as parts} (parse n)]
    (let [[nm ds] (peek names)
          shorter #(subs % 0 (dec (count %)))]
      (cond
        key                       (unparse (if (= 1 (count key)) (dissoc parts :key) (assoc parts :key (shorter key))))
        (seq ds)                  (unparse (assoc parts :names (conj (pop names) [nm (shorter ds)])))
        (= any-name nm)           (unparse (assoc parts :names (pop names)))
        nm                        (unparse (assoc parts :names (conj (pop names) [any-name ""])))
        (and doubled? (= 4 (count base))) (subs base 0 2)
        (< 1 (count base))        (shorter base)))))

(defn counterpart
  "The notation of the single letter `n`'s doubled one answers (`25F23` for
   `25FF23`), or nil: related to `n`, not known to be broader."
  [n]
  (when-let [{:keys [base doubled?] :as parts} (parse n)]
    (when doubled? (unparse (assoc parts :base (str (subs base 0 3) (subs base 4)))))))

;; ---------------------------------------------------------------------------
;; Its IRI
;; ---------------------------------------------------------------------------

(def ^:private iri-form #"^https?://(?:www\.)?iconclass\.org/(?:rkd/)?([^?#]+?)(?:\.(?:json|rdf|jsonld|html))?/?$")

(defn iconclass-iri?
  "True when `iri` is of iconclass.org, whether or not it names a notation."
  [iri]
  (boolean (and (string? iri) (re-find #"^https?://(?:www\.)?iconclass\.org/" iri))))

(defn iri->notation
  "The notation an Iconclass IRI names, or nil: with or without `www`,
   `rkd/`, a format suffix or a final slash, percent-encoded or not (a `+`
   is itself, never a space)."
  [iri]
  (when-let [[_ path] (when (string? iri) (re-matches iri-form iri))]
    (let [n (try (URLDecoder/decode ^String (str/replace path "+" "%2B") "UTF-8")
                 (catch IllegalArgumentException _ nil))]
      (when (parse n) n))))

(defn notation->iri
  "The IRI of notation `n`, percent-encoded as the published SKOS encodes it."
  [n]
  (str "https://iconclass.org/" (-> (URLEncoder/encode ^String n "UTF-8") (str/replace "+" "%20") (str/replace "*" "%2A"))))

;; ---------------------------------------------------------------------------
;; The published files
;; ---------------------------------------------------------------------------

(defn- read-textbase
  "The records of a textbase file: fields `X value`, continued by `; value`,
   a record ended by `$`; each a map of field letter → [values]."
  [file]
  (with-open [r (io/reader (io/file file) :encoding "UTF-8")]
    (loop [ls (line-seq r) rec {} field nil out []]
      (if-let [l (first ls)]
        (cond
          (= "$" l)                       (recur (rest ls) {} nil (cond-> out (seq rec) (conj rec)))
          (str/starts-with? l "; ")       (recur (rest ls) (update rec field (fnil conj []) (subs l 2)) field out)
          (re-find #"^[A-Z] ." l)         (let [f (subs l 0 1)] (recur (rest ls) (update rec f (fnil conj []) (subs l 2)) f out))
          :else                           (recur (rest ls) rec field out))
        (cond-> out (seq rec) (conj rec))))))

(defn- read-texts
  "Notation (or key code) → [texts] of the files of `dir`, `notation|text`
   lines."
  [dir]
  (reduce (fn [m f]
            (with-open [r (io/reader f :encoding "UTF-8")]
              (reduce (fn [m l]
                        (let [[n t & more] (str/split l #"\|")]
                          (if (and t (nil? more) (not (str/starts-with? l "#"))) (update m n (fnil conj []) t) m)))
                      m (line-seq r))))
          {}
          (sort (filter #(str/ends-with? (.getName ^java.io.File %) ".txt") (.listFiles (io/file dir))))))

(defn read-scheme
  "Iconclass from the directory `dir` of its published data (`notations.txt`,
   `keys.txt`, `txt/<lang>/`, `kw/<lang>/`), its texts in the languages
   `:langs` (default English)."
  ([dir] (read-scheme dir {}))
  ([dir {:keys [langs] :or {langs ["en"]}}]
   (doseq [f (into ["notations.txt" "keys.txt"] (map #(str "txt/" %)) langs)]
     (when-not (.exists (io/file dir f))
       (throw (ex-info (str "not a directory of Iconclass data: " dir " has no " f) {:dir (str dir) :missing f}))))
   (let [recs (read-textbase (io/file dir "notations.txt"))]
     {:id      :iconclass
      :langs   (vec langs)
      :listed  (into {} (map (fn [r] [(first (r "N")) {:key-set (first (r "K")) :related (vec (r "R"))}])) recs)
      ;; a key marked q is of no published notation
      :keys    (into {} (map (fn [r] [(first (r "K")) (into #{} (remove #(str/includes? % "q")) (r "S"))]))
                     (read-textbase (io/file dir "keys.txt")))
      :txt     (into {} (for [l langs] [l (read-texts (io/file dir "txt" l))]))
      :kw      (into {} (for [l langs :when (.isDirectory (io/file dir "kw" l))] [l (read-texts (io/file dir "kw" l))]))})))

(defn- generic
  "`parts` with each name the schedules' `(...)`."
  [parts]
  (cond-> (dissoc parts :key) (:names parts) (update :names (partial mapv (fn [[_ ds]] [any-name ds])))))

(defn- listed-form
  "The listed notation that `parts`, less its key, is or is a case of, and
   whether it is one: `[notation :listed]`, `[notation :named]` or nil."
  [{:keys [listed]} parts]
  (let [n (unparse (dissoc parts :key)) g (unparse (generic parts))]
    (cond (contains? listed n) [n :listed]
          (contains? listed g) [g :named])))

(defn- takes-key? [{:keys [listed] ks :keys} form k]
  (contains? (get ks (get-in listed [form :key-set])) k))

(defn known
  "How the scheme holds notation `n`: `:listed`, `:keyed`, `:named`, or nil
   when it does not (no notation, no such base, a name where none is taken,
   a key its base does not take)."
  [scheme n]
  (when-let [{k :key :as parts} (parse n)]
    (when-let [[form how] (listed-form scheme parts)]
      (cond (nil? k)                  how
            (takes-key? scheme form k) (if (= :named how) :named :keyed)))))

(defn- texts [scheme what lang code] (get-in scheme [what lang code]))

(defn- label [{:keys [listed] :as scheme} lang {k :key :keys [names]} [form how]]
  (when-let [t (first (texts scheme :txt lang form))]
    (let [t  (if (= :named how) (str t ": " (str/join ", " (map first names))) t)
          kt (when k (first (texts scheme :txt lang (str (get-in listed [form :key-set]) k))))]
      (cond (nil? k) t
            kt       (str t " (+ " kt ")")
            :else    (str t " (+" k ")")))))

(defn concept
  "The concept notation `n` names in `scheme`, or nil:
   `{:id iri :notation :known :labels {lang label} :alts {lang [keyword…]}
   :related [notation…]}`."
  [{:keys [listed langs] :as scheme} n]
  (when-let [how (known scheme n)]
    (let [{k :key :keys [names] :as parts} (parse n)
          [form fhow :as f] (listed-form scheme parts)
          code (when k (str (get-in listed [form :key-set]) k))]
      {:id       (notation->iri n)
       :notation n
       :known    how
       :labels   (into {} (keep (fn [l] (when-let [t (label scheme l parts f)] [l t]))) langs)
       :alts     (into {} (keep (fn [l] (let [ks (distinct (concat (when (= :named fhow) (map first names))
                                                                   (texts scheme :kw l form)
                                                                   (when code (texts scheme :kw l code))))]
                                          (when (seq ks) [l (vec ks)])))) langs)
       :related  (if k [] (get-in listed [form :related] []))})))

(defn broader
  "The notation directly broader than `n` in `scheme`, a set of one or none:
   the nearest its syntax puts it under that the scheme holds."
  [scheme n]
  (into #{} (take 1) (filter #(known scheme %) (rest (take-while some? (iterate syntactic-parent n))))))

(defn ancestors-by
  "The ancestors of `n` by the function `up` (id → ids directly broader),
   nearest first: `[[ancestor steps]…]`, each once, at its shortest
   distance; a cycle ends."
  [up n]
  (loop [front [n] steps 1 seen #{n} out []]
    (let [nxt (vec (distinct (remove seen (mapcat #(sort (up %)) front))))]
      (if (empty? nxt)
        out
        (recur nxt (inc steps) (into seen nxt) (into out (map #(vector % steps)) nxt))))))

(defn ancestors
  "Every notation broader than `n` in `scheme` (`ancestors-by`)."
  [scheme n]
  (ancestors-by #(broader scheme %) n))

(defn notations
  "The notations the files list, sorted."
  [scheme]
  (sort (keys (:listed scheme))))
