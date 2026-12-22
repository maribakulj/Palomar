(ns palomar.iconography.candidates
  "Candidate mappings between two vocabularies, for a person to decide
   (ADR 0091).

   The method compares words: a label of the source concept with the labels
   of the target's, with the segments of its text and with its keywords.
   An Iconclass text is a gloss, not a term (`predatory animals: lion`), so
   its segments and keywords carry most of what can be compared. The
   score orders the candidates; it is a similarity, not a probability that
   they are right, and `docs/eval/iconography.md` measures how often the
   first one is. So a candidate states no relation (`:unspecified`): nothing
   it says is ever asserted before someone has reviewed it."
  (:require [clojure.string :as str]
            [palomar.iconography.schemes :as schemes]))

(def measure
  "What the score compares, as `similarity_measure` names it."
  "equality of a folded label with a label (1), its last segment (0.95), a segment (0.8) or a keyword (0.7)")

(def ^:private empty-words
  "Words a label is compared without: articles and prepositions of the
   languages vocabularies are read in."
  (set (str/split (str "le la les l d de du des un une et a au aux en dans sur par pour avec ou ses son sa "
                       "the of an and in on with by for or his her its "
                       "der die das ein eine und von im mit "
                       "il lo gli di del della e con") #" ")))

(defn- singular
  "Word `w` without the mark of a regular plural, English or French."
  [w]
  (cond (re-find #"..(?:sh|ch|ss|x)es$" w)                 (subs w 0 (- (count w) 2))
        (and (< 3 (count w)) (#{\s \x} (last w)))          (subs w 0 (dec (count w)))
        :else                                              w))

(defn- words
  "What label `s` is compared by: its words, folded, singular, without the
   empty ones; nil when none is left."
  [s]
  (seq (map singular (remove empty-words (str/split (schemes/fold s) #"[^\p{L}\p{Nd}]+")))))

(defn- segments [text]
  (str/split text #"[:;,()~]"))

(defn- forms
  "What concept `c` may be found by, `[[words score]…]`."
  [c]
  (let [texts (vals (:labels c))]
    (concat
     (for [t texts] [(words t) 1.0])
     (for [t texts :when (str/includes? t ":")] [(words (last (str/split t #":"))) 0.95])
     (for [t texts, s (segments t)] [(words s) 0.8])
     ;; an Iconclass keyword is about its notation, a SKOS altLabel names its
     ;; concept
     (for [a (mapcat val (:alts c))] [(words a) (if (:notation c) 0.7 1.0)]))))

(defn index
  "The concepts of `scheme`, by the words they may be found by."
  [scheme]
  (reduce (fn [m iri]
            (let [c     (schemes/concept scheme iri)
                  about (count (mapcat val (:alts c)))]
              (reduce (fn [m [ws score]] (if ws (update-in m [ws iri] #(if (or (nil? %) (< (first %) score)) [score about] %)) m))
                      m (forms c))))
          {} (schemes/concept-ids scheme)))

(defn- unqualified
  "Label `s` without a qualifier in parentheses, as thesauri tell homonyms
   apart: `vaisseau (nautical)`."
  [s]
  (str/trim (str/replace s #"\s*\([^)]*\)\s*$" "")))

(defn- found
  "The concepts of index `idx` that `c` may be, best first: by score, then
   the one its keywords say least else of, then the nearest the top."
  [idx to c]
  (let [labels (distinct (mapcat (fn [l] [l (unqualified l)]) (concat (vals (:labels c)) (mapcat val (:alts c)))))
        best   (reduce (fn [m [iri [score about]]] (update m iri #(if (or (nil? %) (< (first %) score)) [score about] %)))
                       {} (mapcat #(idx (words %)) labels))]
    (->> best
         (map (fn [[iri [score about]]] {:iri iri :score score :about about}))
         (sort-by (juxt (comp - :score) :about :iri))
         (partition-by (juxt :score :about))
         (mapcat (fn [ties] (if (next ties) (sort-by (juxt #(count (schemes/ancestors to (:iri %))) :iri) ties) ties))))))

(defn candidates
  "Candidate mappings of the concepts `ids` (default all) of scheme `from` to
   scheme `to`, at most `:limit` (5) each, best first, as rows of a mapping
   set for a curator: `:relation :unspecified`, a `:similarity`, no
   confidence."
  [from to {:keys [ids limit lang] :or {limit 5}}]
  (let [idx (index to)]
    (vec (map-indexed
          (fn [i m] (assoc m :row (inc i)))
          (for [id (or ids (schemes/concept-ids from))
                :let [c (schemes/concept from id)] :when c
                {:keys [iri score]} (take limit (found idx to c))]
            {:subject (:id c) :subject-label (schemes/label c lang)
             :object iri :object-label (schemes/label (schemes/concept to iri) lang)
             :relation :unspecified :justification "semapv:LexicalMatching"
             :similarity score :measure measure :tool "palomar"})))))
