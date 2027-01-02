(ns palomar.plugins.asides
  "What a record says of its resource that a target can only repeat in words: a
   text that says itself what it is, for a target with no element for it.

   | `:kind`          | said                                                   | read from |
   |------------------|--------------------------------------------------------|-----------|
   | `:trade-mark`    | `Thomson TO7 (1982-1984, ordinateurs)`                 | INTERMARC 723, UNIMARC 716 (`palomar.plugins.trade-marks`); the label a publisher's number is of, INTERMARC 028 `$e`, UNIMARC 071 `$b` |
   | `:provenance`    | `Ancien possesseur : Côte, Claudius (1881-1956)`       | the agents of one copy (`palomar.mentions`, `agents/copy-agent?`) |
   | `:part-number`   | `ISBN 2-07-010564-9 (vol. 1)`                          | the identifiers of a part (`palomar.plugins.identifiers`) |
   | `:wrong-number`  | `ISBN erroné : 978-2-8121-202-8 (br.)`                 | the numbers the source says are wrong (`identifiers/wrong-numbers`) |
   | `:titled`        | `Titre selon Bartsch : Le ravissement des Sabines`     | a variant title that its field says what it is (`palomar.plugins.statements`) |
   | `:uniform-title` | `Titre uniforme : Concertos. Violon`                   | the uniform titles of the floor |

   A text names what it says in the language of the catalogue that made the
   record: in French for the BnF's formats, as the BnF's own Dublin Core does
   (`Donateur : Martin, Auguste (1826-1900)`), else in English. It is a text
   about the resource, and claims no more: a former owner is no agent of the
   edition, and the number of a volume does not identify the whole.

   `targets` is the one table of which kind each target says so; the exports,
   their losses and their audits read it."
  (:require [clojure.string :as str]
            [palomar.ledger :as ledger]
            [palomar.mentions :as mentions]
            [palomar.model :as model]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.credits :as credits]
            [palomar.plugins.identifiers :as identifiers]
            [palomar.plugins.statement-export :as se]
            [palomar.plugins.statements :as statements]
            [palomar.plugins.trade-marks :as trade-marks]
            [palomar.plugins.transforms :as tx]
            [palomar.text :as text]))

(def targets
  "Target -> the kinds it says in words. Only Dublin Core cannot say what a title
   is. MODS has an element for the number of a part, for a wrong number and for a uniform title; MARC 21, for those, for the label of a
   number (028 `$b`) and for the agent of a copy (a 7XX of `$5`); a graph names the work with the uniform
   title, and says it in words only when it states
   none (`palomar.plugins.lrmoo.description`)."
  {:dc     #{:trade-mark :label :provenance :part-number :wrong-number :uniform-title :titled}
   :mods   #{:trade-mark :label :provenance :wrong-number}
   :marc21 #{:trade-mark :unnumbered-label}
   :graph  #{:trade-mark :label :provenance :part-number :wrong-number :uniform-title}})

(def copy-agent-words
  "What an agent of a copy is called whose function has no name in any list."
  "Intervenant sur l'exemplaire")

(def ^:private words
  "Language -> what each kind, and each number, is called."
  {:fr {:trade-mark "Marque" :uniform-title "Titre uniforme" :copy copy-agent-words
        :isbn "ISBN" :issn "ISSN" :ismn "ISMN" :isrc "ISRC" :ean "EAN" :lccn "LCCN" :wrong " erroné"
        "1" "Numéro de matrice" "2" "Cotage" :publisher-number "Référence commerciale"}
   :en {:trade-mark "Trade mark" :uniform-title "Uniform title" :copy "Agent of the copy"
        :isbn "ISBN" :issn "ISSN" :ismn "ISMN" :isrc "ISRC" :ean "EAN" :lccn "LCCN" :wrong " (canceled or invalid)"
        "1" "Matrix number" "2" "Plate number" :publisher-number "Publisher's number"}})

(defn- language [fmt] (if (#{:intermarc :unimarc} fmt) :fr :en))

(def copy-relators
  "Function code of the agent of a copy -> the MARC relator it is. The BnF
   converts an INTERMARC 4010 and a 4030 to a UNIMARC 390, a 4040 to a 320."
  {"intermarc:4010" "fmo" "intermarc:4030" "fmo" "intermarc:4040" "dnr" "intermarc:4140" "bnd"
   "unimarc:390" "fmo" "unimarc:320" "dnr" "unimarc:110" "bnd"
   "fmo" "fmo" "dnr" "dnr" "bnd" "bnd"})

(def ^:private relator-names
  {:fr {"fmo" "Ancien possesseur" "dnr" "Donateur" "bnd" "Relieur"}
   :en {"fmo" "Former owner" "dnr" "Donor" "bnd" "Binder"}})

(defn native-facts
  "The live native facts of `record` read from fragment `f` whose subfield and
   value `pred` accepts."
  [record f pred]
  (for [a (:assertions record)
        :when (and (string? (:value a)) (not (model/out-of-force? a)) (some #(= f (:fragment %)) (model/evidence-of a)))
        :let [[_ code] (re-matches #"f\d{3}_(.)" (name (:predicate a)))]
        :when (and code (pred code (:value a)))]
    (ledger/fact a)))

(defn- evidence [tag {:keys [id locator]}]
  [{:fragment id :selector {:type :xpath :value (str "*[local-name()='datafield'][@tag='" tag "'][" (inc (:occurrence locator)) "]")}}])

;; --- marks and labels --------------------------------------------------------

(def ^:private no-label
  "The formulas a cataloguer writes where there is no label to name, or where
   what follows is none."
  #"(?iu)\P{L}*(?:sans (?:marque|label|réf|reference|référence|nom|éditeur)|(?:marque|label) (?:indéterminée?|inconnue?)|référence|s\.\s*n\b).*")

(def ^:private label-fields
  "Format -> the tag and the subfield of the label a publisher's number is of,
   and the first indicators under which it is one: a UNIMARC 071 gives the
   music's publisher under a plate number (2) and another number of printed
   music (3)."
  {:intermarc ["028" "e" (constantly true)]
   :unimarc   ["071" "b" #{"0" "1" "4" "5" "6"}]})

(defn- mark-asides [record lang]
  (for [{:keys [text fragment evidence]} (trade-marks/occurrences record)]
    {:kind :trade-mark :text text :note (str (get-in words [lang :trade-mark]) " : " text) :fragment fragment :evidence evidence
     :facts (vec (native-facts record fragment (fn [c v] (and (not (#{"3" "w"} c)) (str/includes? text (str (tx/strip-space v)))))))}))

(defn- label-asides
  "The labels of the publisher's numbers that no mark of the record names: one
   each, whatever the numbers."
  [record fmt lang]
  (when-let [[tag code fits?] (label-fields fmt)]
    (let [named (map (comp text/norm :text) (trade-marks/occurrences record))
          found (for [{loc :locator :as f} (:fragments record) :when (and (= tag (:tag loc)) (fits? (str (:ind1 loc))))
                      [c v] (:subfields loc) :when (= code c) :let [t (some-> v tx/strip-space)]
                      :when (and (re-find #"[\p{L}\p{N}]" (str t)) (not (re-matches no-label t)) (not-any? #(str/includes? % (text/norm t)) named))]
                  [t f])]
      (for [[_ fs] (group-by (comp text/norm first) found) :let [[t f] (first fs)]]
        {:kind :label :numbered? (boolean (some (fn [[_ f]] (some #(= "a" (first %)) (:subfields (:locator f)))) fs)) :text t :note (str (get-in words [lang :trade-mark]) " : " t) :fragment (:id f) :evidence (evidence tag f)
         :facts (vec (mapcat (fn [[t f]] (native-facts record (:id f) (fn [c v] (and (= code c) (= t (tx/strip-space v)))))) fs))}))))

;; --- the agents of a copy ----------------------------------------------------

(defn words-of?
  "Whether the string `s` holds `v` as words of its own: `3` is none of `1873`."
  [s v]
  (let [s (str s) v (str v)
        in? (fn [c] (and c (Character/isLetterOrDigit (char c))))]
    (boolean (and (seq v)
                  (some (fn [n] (not (or (and (in? (first v)) (pos? n) (in? (nth s (dec n))))
                                         (and (in? (last v)) (in? (nth s (+ n (count v)) nil))))))
                        (take-while some? (iterate #(str/index-of s v (inc %)) (str/index-of s v))))))))

(defn- scheme-code [fmt code] (if (= :marc21 fmt) code (str (name fmt) ":" code)))

(defn- of-copy? [m]
  (or (= :provenance (:type m))
      (and (= :agent (:type m)) (agents/copy-agent? (map #(let [c (scheme-code (get-in m [:source :format]) %)] (get copy-relators c c)) (:relators m))))))

(defn copy-agents
  "The agents of one copy `record` names, in order: `{:mention :name :relators
   :fragment}`, `:relators` the MARC relator each of its functions is
   (`copy-relators`)."
  [record]
  (for [m (mentions/mentions record {:provenance? true}) :when (of-copy? m)
        :let [fmt (get-in m [:source :format])]]
    {:mention m :name (mentions/full-name record m) :fragment (:fragment (first (get-in m [:source :evidence])))
     :relators (vec (distinct (keep #(copy-relators (scheme-code fmt %)) (:relators m))))}))

(defn- function-words
  "What the functions of copy agent `a` are called, and the codes that are."
  [{{:keys [roles relators source]} :mention} lang]
  (let [fmt  (:format source)
        said (for [c (distinct (concat relators roles))
                   :let [k (scheme-code fmt c)
                         w (or (get-in relator-names [lang (copy-relators k)]) (credits/function-label k) (when (and (= :marc21 fmt) (not (some #{c} relators))) (str/replace c #"[\s.,]+$" "")))]
                   :when w]
               [w c])]
    ;; a code and the word for it say one function
    {:words (reduce (fn [ws [w]] (if (some #(.equalsIgnoreCase ^String w %) ws) ws (conj ws w))) [] said) :codes (into #{} (map second) said)}))

(defn- provenance-asides [record lang]
  (for [{:keys [mention fragment] nm :name :as a} (copy-agents record)
        :let [{ws :words :keys [codes]} (function-words a lang)
              dates (some-> (get-in mention [:dates :text]) str/trim not-empty)
              text  (str (str/join ", " (or (seq ws) [(get-in words [lang :copy])])) (if (= :fr lang) " : " ": ") nm (when dates (str " (" dates ")")))
              in-name? (fn [v] (when-let [v (not-empty (text/norm v))] (words-of? (text/norm nm) v)))]]
    {:kind :provenance :text text :note text :fragment fragment :evidence (get-in mention [:source :evidence])
     :relators (:relators a)
     :facts (vec (concat (native-facts record fragment (fn [c v] (case c
                                                                   ("3" "0" "1" "o" "w" "5") false
                                                                   ("4") (contains? codes (str/trim v))
                                                                   ("d" "f") (or (= dates (str/trim v)) (in-name? v))
                                                                   "e" (or (contains? codes (str/trim v)) (in-name? v))
                                                                   (in-name? v))))
                         ;; the agent the floor reads from a field of the resource's agents
                         (let [subj (into #{} (keep #(when (and (= :canon/agent (:predicate %)) (= nm (:value %)) (some (comp #{fragment} :fragment) (model/evidence-of %))) (:subject %))) (:assertions record))]
                           (for [x (:assertions record) :when (and (subj (:subject x)) (not= (:id record) (:subject x)) (#{:canon/agent :canon/relator :canon/role} (:predicate x)))]
                             (ledger/fact x)))))}))

;; --- the numbers of a part, the uniform titles -------------------------------

(defn- in-parens
  "What a number is the number of, ` (br.)`, as its source has it when that is in
   parentheses already; nil for nothing."
  [qualifier]
  (when qualifier (if (re-matches #"\([^()]*\)" qualifier) (str " " qualifier) (str " (" qualifier ")"))))

(defn- number-asides [record fmt lang]
  (let [own? (identifiers/of-resource? record)]
    (for [{:keys [value kind qualifier qualifies none? part? fact locator]} (identifiers/occurrences record)
          :when (and kind part? (not none?) (not (own? value)))
          :let [w    (words lang)
                text (str (or (when (= :publisher-number kind) (w (identifiers/number-type fmt locator))) (w kind)) " " value (in-parens qualifier))
                f    (some #(when (= locator (:locator %)) %) (:fragments record))]]
      {:kind :part-number :text text :note text :value value :fragment (:id f) :evidence (when f (evidence (:tag locator) f))
       :facts (vec (concat [fact] qualifies (when f (native-facts record (:id f) (fn [_ v] (= value (tx/strip-space v)))))))})))

(defn- wrong-number-asides
  "The numbers `record` gives as wrong ones, and, of a `target` that has no element for a
   number that is none of its kind, the ISBNs that are none (`:wrong?`): MARC 21 and MODS write
   these among the others, as invalid."
  [record target lang]
  (for [{:keys [value kind qualifier facts fragment locator]}
        (concat (identifiers/wrong-numbers record)
                (when (#{:dc :graph} target)
                  (for [{:keys [wrong? part? none? fact qualifies locator] :as i} (identifiers/occurrences record) :when (and wrong? (not part?) (not none?))
                        :let [f (some #(when (= locator (:locator %)) %) (:fragments record))]]
                    (assoc i :kind :isbn :facts (vec (concat [fact] qualifies (when f (native-facts record (:id f) (fn [_ v] (= (:value i) (tx/strip-space v))))))) :fragment (:id f)))))
        :when kind
        :let [w    (words lang)
              text (str (w kind) (:wrong w) (if (= :fr lang) " : " ": ") value (in-parens qualifier))]]
    {:kind :wrong-number :number {:value value :kind kind :qualifier qualifier} :text text :note text :fragment fragment
     :evidence (evidence (:tag locator) {:id fragment :locator locator}) :facts facts}))

(defn- uniform-asides [record lang]
  (for [a (:assertions record)
        :when (and (= :canon/uniform-title (:predicate a)) (string? (:value a)) (not (str/blank? (:value a))) (not (model/out-of-force? a)))
        :let [t (str/trim (:value a)) f (some :fragment (model/evidence-of a))]]
    {:kind :uniform-title :text t :note (str (get-in words [lang :uniform-title]) (if (= :fr lang) " : " ": ") t) :fragment f :evidence (model/evidence-of a)
     :facts (vec (cons (ledger/fact a)
                       (when f (native-facts record f (fn [c v] (and (re-matches #"[a-z]" c) (not (str/blank? v)) (str/includes? (text/norm t) (text/norm v))))))))}))

(defn- titled-asides
  "The variant titles whose field says in words what they are: the words, then the
   title. The facts are the words' alone: the title has its own element."
  [record lang]
  (for [{:keys [parts evidence] :as s} (statements/of-area record :variant)
        :let [{:keys [text] :as label-part} (some #(when (= :label (:kind %)) %) parts)
              label (some-> text (str/replace #"[\s:,;=]+$" "") not-empty)
              title (se/compose :variant (remove #(= :label (:kind %)) parts))
              f     (some :fragment evidence)]
        :when (and label (not (str/blank? title)))
        :let [note (str label (if (= :fr lang) " : " ": ") title)]]
    {:kind :titled :text note :note note :fragment f :evidence evidence
     :facts (vec (cons (se/part-fact s label-part)
                       (when f (native-facts record f (fn [_ v] (= text (tx/strip-space v)))))))}))

(defn occurrences
  "What `target` (a key of `targets`) says in words of the resource of `record`, of
   the MARC family: `{:kind :text :note :facts :fragment :evidence}`, `:text`
   the text where the target types it, `:note` where the text must say what it
   is, and `:facts` the facts of the record it says."
  [record target]
  (when-let [fmt (#{:intermarc :unimarc :marc21} (mentions/source-format record))]
    (let [lang  (language fmt)
          kinds (targets target)]
      (filter (comp kinds :kind)
              (concat (mark-asides record lang)
                      (when (kinds :label) (label-asides record fmt lang))
                      ;; the label of no number, which a number's field cannot give
                      (when (kinds :unnumbered-label)
                        (for [a (label-asides record fmt lang) :when (not (:numbered? a))] (assoc a :kind :unnumbered-label)))
                      (when (kinds :provenance) (provenance-asides record lang))
                      (when (kinds :part-number) (number-asides record fmt lang))
                      (when (kinds :wrong-number) (wrong-number-asides record target lang))
                      (when (kinds :titled) (titled-asides record lang))
                      (when (kinds :uniform-title) (uniform-asides record lang)))))))

(defn without-said
  "`losses` of an export of `record` to `target` without those of the facts it
   says in words (`occurrences`)."
  [losses record target]
  (if-let [told (seq (mapcat :facts (occurrences record target)))] (credits/without-told losses told) losses))
