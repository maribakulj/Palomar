(ns palomar.gold-test
  "The gold records: what the RDF view and Linked Art say of about a dozen real
   or realistic records, one of each type of resource, against what a person
   reading the record and its format's manual says of it, and would call false
   (`test/fixtures/record-gold/gold.edn`).

   The outputs are read here by a few lines of this file alone: N-Triples by a
   pattern, Linked Art as JSON. Nothing of Palomar's own reading of a record, of
   its audit, or of its models is used, so that a mistake they share is seen."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]))

(def ^:private dir "test/fixtures/record-gold/")
(def ^:private cases (:cases (edn/read-string (slurp (str dir "gold.edn")))))

(defn- source
  "The XML of the one record `id` of `format`'s file, as its catalogue gives it."
  [format id]
  (let [s    (slurp (str dir (name format) ".xml"))
        recs (re-seq #"(?s)<(?:mxc:)?record\b.*?</(?:mxc:)?record>" s)
        open (re-find #"<(?:mxc:)?collection\b[^>]*>" s)
        tag  (second (re-find #"<([^\s>]+)" open))
        [r]  (filter #(or (str/includes? % (str "/" id "\"")) (str/includes? % (str ">" id "<"))) recs)]
    (assert r (str "no record " id " in " format))
    (str open r "</" tag ">")))

(defn- output [format id to]
  (:output (convert/export-records to (:records (convert/to-wemi format {} (source format id))) {})))

;; --- N-Triples ----------------------------------------------------------------

(defn- unescape [s]
  (-> s
      (str/replace #"\\u([0-9A-Fa-f]{4})" (fn [[_ h]] (str (char (Integer/parseInt h 16)))))
      (str/replace "\\\"" "\"") (str/replace "\\n" "\n") (str/replace "\\\\" "\\")))

(defn- local [iri] (peek (str/split iri #"[/#]")))

(defn- triples
  "`[subject property object]`, a property by its local name, a literal as
   `{:lit s}`."
  [nt]
  (for [l (str/split-lines nt) :when (not (str/blank? l))
        :let [[_ s p iri lit] (re-matches #"<([^>]*)> <([^>]*)> (?:<([^>]*)>|\"((?:[^\"\\]|\\.)*)\"\S*) \.\s*" l)]]
    (do (assert s (str "unread line: " l))
        [s (local p) (or iri {:lit (unescape lit)})])))

(def ^:private appellation "http://www.cidoc-crm.org/cidoc-crm/E41_Appellation")

(defn- rdf-statements [nt]
  (let [ts    (set (triples nt))
        fwd   (group-by (juxt first second) ts)
        objs  (fn [s p] (map peek (fwd [s p])))
        lits  (fn [s p] (keep :lit (objs s p)))
        names (fn [n] (for [a (objs n "P1_is_identified_by") :when (contains? ts [a "type" appellation]) v (lits a "P190_has_symbolic_content")] v))
        kinds (fn [k] (distinct (for [[s p o] ts :when (and (= "type" p) (string? o) (= k (local o)))] s)))
        does  (fn [make e] (for [a (objs e "P14_carried_out_by") n (names a) s (make n)] s))
        funcs (fn [e] (or (seq (mapcat names (objs e "P2_has_type"))) [nil]))
        parts (fn [e] (for [x (objs e "P9_consists_of") f (funcs x) s (does (fn [n] [[:part f n]]) x)] s))
        ;; of several publishers, each one's place is in its part of the event
        where (fn [k e] (for [x (cons e (objs e "P9_consists_of")) p (objs x "P7_took_place_at") n (names p)] [k n]))]
    (set
     (concat
      (for [n (distinct (map first ts)) v (names n)] [:named v])
      (for [k ["F27_Work_Creation" "F28_Expression_Creation"] e (kinds k)
            s (concat (does (fn [n] [[:made n]]) e) (parts e))] s)
      (for [e (kinds "E13_Attribute_Assignment") a (objs e "P141_assigned") n (names a)
            f (or (seq (mapcat names (objs e "P177_assigned_property_of_type"))) [nil])] [:related f n])
      (for [e (kinds "F30_Manifestation_Creation")
            s (concat (does (fn [n] [[:published n]]) e) (where :published-at e)
                      (for [t (objs e "P4_has_time-span") d (lits t "P82_at_some_time_within")] [:published-on d]))] s)
      (for [e (kinds "E7_Activity") :when (seq (objs e "P16_used_specific_object"))
            s (concat (does (fn [n] [[:distributed n]]) e) (where :distributed-at e))] s)
      (for [n (kinds "E22_Human-Made_Object") t (objs n "P67i_is_referred_to_by") k (objs t "P2_has_type") l (names k)
            :when (= "Production Statement" l) v (lits t "P190_has_symbolic_content")] [:transcribed v])
      (for [e (kinds "E7_Activity") :when (empty? (objs e "P16_used_specific_object"))
            s (concat (for [p (objs e "P7_took_place_at") n (names p)] [:performed-at n])
                      (for [t (objs e "P4_has_time-span") d (lits t "P82_at_some_time_within")] [:performed-on d]))] s)
      (for [s (distinct (map first ts)) :when (str/starts-with? s "https://isni.org/") n (names s)] [:identified n s])
      (for [e (kinds "F2_Expression") l (objs e "P72_has_language")] [:language (local l)])))))

;; --- Linked Art ---------------------------------------------------------------

(defn- as-seq [x] (cond (nil? x) nil (sequential? x) x :else [x]))

(defn- nodes [x]
  (cond (map? x) (cons x (mapcat nodes (vals x)))
        (sequential? x) (mapcat nodes x)))

(defn- art-statements [out]
  (set
   (for [line (str/split-lines out) :when (not (str/blank? line))
         :let [d     (json/read-str line)
               label #(get % "_label")
               c     (get d "created_by")
               kind  (fn [a] (set (map label (as-seq (get a "classified_as")))))
               said  (fn [a] (concat (map label (as-seq (get a "carried_out_by")))
                                     (map #(get % "content") (as-seq (get a "referred_to_by")))))
               used  (fn [k at on word] (for [a (as-seq (get d "used_for")) :when ((kind a) word)
                                              s (concat (for [n (said a)] [k n])
                                                        (for [p (as-seq (get a "took_place_at"))] [at (label p)])
                                                        (for [t (as-seq (get a "timespan")) i (as-seq (get t "identified_by"))] [on (get i "content")]))] s))]
         s (concat
            [[:class (get d "type")]]
            (for [n (nodes d) v [(get n "_label") (get n "content")] :when v] [:named v])
            (for [a (as-seq (get c "carried_out_by"))] [:made (label a)])
            (for [p (as-seq (get c "part")) f (or (seq (kind p)) [nil]) a (as-seq (get p "carried_out_by"))] [:part f (label a)])
            (for [r (as-seq (get d "attributed_by")) :when (and (get r "assigned") (not (#{"about" "conceptually_part_of"} (get r "assigned_property")))) a (as-seq (get r "assigned"))] [:related (label r) (label a)])
            (used :published :published-at :published-on "Publishing")
            (used :distributed :distributed-at :distributed-on "Distributing")
            (for [n (nodes d) :when (str/starts-with? (str (get n "id")) "https://isni.org/")] [:identified (label n) (get n "id")])
            (for [l (as-seq (get d "language"))] [:language (last (str/split (get l "id") #"/"))])
            ;; the class of a recording or a score has no events: what its record
            ;; transcribes of its publication is a text, in the source's words
            ;; and so does that of a thing
            (for [p (as-seq (get d "took_place_at"))] [:performed-at (label p)])
            (for [t (as-seq (get d "timespan")) i (as-seq (get t "identified_by"))] [:performed-on (get i "content")])
            (when (#{"PropositionalObject" "HumanMadeObject"} (get d "type"))
              (for [r (as-seq (get d "referred_to_by")) k (kind r)
                    :when (#{"Publication Statement" "Production Statement" "Distribution Statement"} k)]
                [:transcribed (get r "content")])))]
     s)))

;; --- the comparison -----------------------------------------------------------

(defn- unbracketed [s] (str/replace s #"[\[\]]" ""))

(defn- fits?
  "Whether statement `s` is what gold statement `g` says: equal, by `form`, `_`
   any value, a set any of its values."
  [form g s]
  (let [bare #(if (string? %) (form %) %)]
    (and (= (count g) (count s))
         (every? true? (map (fn [x y] (or (= '_ x) (and (set? x) (contains? x y)) (= (bare x) (bare y)))) g s)))))

(defn- about?
  "Whether the view `to` has gold statement `g` at all: only Linked Art types a
   resource by a class of its own, and it gives a language to a text alone."
  [to g says]
  (case (first g)
    :class    (= :linked-art to)
    :language (or (= :ntriples to) (boolean (some #{[:class "LinguisticObject"]} says)))
    true))

(defn- transcribed?
  "Whether a text of the publication among `says` has gold statement `g` in it."
  [[k v] says]
  (and (#{:published :published-at :published-on :distributed :distributed-at} k) (string? v)
       (some (fn [[t text]] (and (= :transcribed t) (str/includes? (unbracketed text) (unbracketed v)))) says)))

(deftest every-view-says-what-the-record-says-and-nothing-false
  (doseq [{:keys [record type in says never]} cases
          format in
          [to read*] [[:ntriples rdf-statements] [:linked-art art-statements]]]
    (testing (str record ", " type ", " (name format) " to " (name to))
      (let [out   (output format record to)
            stated (when-not (str/blank? out) (read* out))]
        (doseq [g says :when (about? to g says)]
          (is (or (transcribed? g stated) (some #(fits? unbracketed g %) stated)) (str "not said: " (pr-str g) " in " (pr-str (filter #(= (first g) (first %)) stated)))))
        (doseq [g never]
          (is (not-any? #(fits? identity g %) stated) (str "false: " (pr-str (filter #(fits? identity g %) stated)))))))))

(defn- without-labels
  "What `stated` says of who and when, the labels of the functions left out: the
   two lists of the BnF name one function in two words."
  [stated]
  (into #{} (keep (fn [[k a b]] (case k (:made :published :published-at :distributed :distributed-at) [k a] (:part :related) [k b] nil))) stated))

(deftest the-two-formats-of-the-bnf-say-the-same
  (doseq [{:keys [record in]} cases :when (= [:intermarc :unimarc] in)]
    (testing record
      (let [[i u] (for [f in] (without-labels (rdf-statements (output f record :ntriples))))]
        (is (= (select-keys (group-by first i) [:made :distributed :distributed-at]) (select-keys (group-by first u) [:made :distributed :distributed-at])))))))

(deftest the-reader-sees-a-false-statement
  (testing "the comparison fails on a graph that says what the gold forbids"
    (let [nt  (output :intermarc "cb37471848x" :ntriples)
          bad (str/replace nt "Mercadet, Léon" "Bukowski, Charles")]
      (is (not (contains? (rdf-statements nt) [:made "Bukowski, Charles"])))
      (is (contains? (rdf-statements bad) [:made "Bukowski, Charles"])))))
