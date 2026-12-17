(ns palomar.eval.annotation
  "The files of the independently annotated corpus (docs/eval/annotation/):
   one TSV per annotator, in the columns of `template.tsv`; checked
   (`problems`) and compared (`agreement`) before any adjudication."
  (:require [clojure.string :as str]))

(def template-file "docs/eval/annotation/template.tsv")

(def columns
  "The template's columns, in order."
  [:mention-id :record-id :corpus :format :field :text :context :annotator :decision :authority-id :confidence :rule :evidence])

(def decisions
  "What an annotator may decide of a mention."
  #{:link :none :unsure :not-an-agent})

(def confidences #{:certain :probable :uncertain})

(defn- header [cols] (str/join "\t" (map #(str/replace (name %) "-" "_") cols)))

(defn read-annotations
  "The rows of an annotation file `s` (TSV, the template's header first), as
   maps; `:decision` and `:confidence` keywords, blank cells nil. Refuses a
   header that is not the template's."
  [s]
  (let [[h & lines] (remove str/blank? (str/split-lines s))]
    (when-not (= h (header columns))
      (throw (ex-info "not the annotation template's header" {:header h :expected (header columns)})))
    (vec (for [l lines
               :let [cells (str/split l #"\t" -1)
                     m     (zipmap columns (map #(not-empty (str/trim %)) (concat cells (repeat ""))))]]
           (-> m
               (update :decision #(some-> % keyword))
               (update :confidence #(some-> % keyword)))))))

(defn problems
  "What is wrong with row `r`, `[]` when nothing: a decision outside
   `decisions`, a link with no authority id, an authority id with no link,
   a confidence outside `confidences`, a row with no mention id or no
   annotator."
  [r]
  (cond-> []
    (nil? (:mention-id r))                                   (conj :no-mention-id)
    (nil? (:annotator r))                                    (conj :no-annotator)
    (not (decisions (:decision r)))                          (conj :unknown-decision)
    (and (= :link (:decision r)) (nil? (:authority-id r)))   (conj :link-without-authority)
    (and (not= :link (:decision r)) (:authority-id r))       (conj :authority-without-link)
    (not (confidences (:confidence r)))                      (conj :unknown-confidence)))

(defn- kind
  "The kind of a disagreement between two rows of one mention, or nil."
  [a b]
  (let [da (:decision a) db (:decision b)]
    (cond
      (and (= da db) (or (not= :link da) (= (:authority-id a) (:authority-id b)))) nil
      (= da db :link)                                                              :id-differs
      (or (= :not-an-agent da) (= :not-an-agent db))                               :agent-vs-not
      :else (keyword (str/join "-vs-" (map name (sort-by {:link 0 :none 1 :unsure 2} [da db])))))))

(defn agreement
  "Two annotators' rows `a` and `b` compared on the mentions both
   annotated: `{:both :agreed :disagreements {kind n} :cases [..] :kappa
   :same-authority}`. `:kappa` is Cohen's kappa on the decision;
   `:same-authority` the share of the mentions both linked whose authority
   ids agree. A case is `{:mention-id :kind :a :b}`."
  [a b]
  (let [ia     (into {} (map (juxt :mention-id identity)) a)
        ib     (into {} (map (juxt :mention-id identity)) b)
        ids    (sort (filter ib (keys ia)))
        n      (count ids)
        cases  (vec (keep #(when-let [k (kind (ia %) (ib %))] {:mention-id % :kind k :a (ia %) :b (ib %)}) ids))
        po     (when (pos? n) (/ (double (count (filter #(= (:decision (ia %)) (:decision (ib %))) ids))) n))
        fa     (frequencies (map #(:decision (ia %)) ids))
        fb     (frequencies (map #(:decision (ib %)) ids))
        pe     (when (pos? n) (reduce + (for [d decisions] (* (/ (double (get fa d 0)) n) (/ (double (get fb d 0)) n)))))
        linked (filter #(= :link (:decision (ia %)) (:decision (ib %))) ids)]
    {:both           n
     :agreed         (- n (count cases))
     :disagreements  (frequencies (map :kind cases))
     :cases          cases
     :kappa          (when (and po (< pe 1.0)) (/ (- po pe) (- 1.0 pe)))
     :same-authority (when (seq linked)
                       (/ (double (count (filter #(= (:authority-id (ia %)) (:authority-id (ib %))) linked))) (count linked)))}))
