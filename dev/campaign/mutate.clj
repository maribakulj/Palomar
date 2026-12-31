;; Mutation score of the fidelity audit on real records (A4).
;;
;;   clojure -J-Xmx4g -M:sandbox:dev dev/campaign/mutate.clj <corpus-dir> [<max-records>] [<out-dir>] [<rows.edn>]
;;
;; With <rows.edn>, the mutation rows of an earlier run, only the (record,
;; target, operator) it missed are tried again, and the tally is written as
;; <corpus>.replay.edn: a fix is checked on what it was meant to fix.
;;
;; For each record of the corpus and each target that accepts it, every
;; mutation operator of that target rewrites the exporter's output in a
;; semantically wrong way (a role changed or duplicated, a field moved, dates
;; swapped, one occurrence dropped; since V9 a value or a kind changed: a
;; body written as a person, a name cut to its entry element, a place or a
;; publisher no source names). An operator that leaves the output
;; unchanged, or changes its text but not what it says (`equivalent?`: the
;; same graph, the same JSON documents), does not apply to the record. Of
;; those that apply, the audit must flag every one: the score is flagged /
;; applied, per target and operator. A missed mutation is printed with its record.
;;
;; <out-dir>/<corpus>.mutations.edn holds the tally; <corpus>.mutation-rows.edn
;; one row per (record, target, operator) tried, with the record's source key
;; (`:key`, as run.clj reads it) and what came of it (`:skipped` when the
;; honest output is not faithful or the operator does not apply, else
;; `:caught` or `:missed`), so that two runs compare on the same population.
;; The audit observes the export with its proposals (arity 3 of
;; `audit-record`), on both sides of a comparison.

(require '[clojure.data.json :as json]
         '[clojure.edn]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[palomar.convert :as convert]
         '[palomar.fidelity :as fid]
         '[palomar.plugins.lrmoo.ntriples :as nt])

(defn- swap [s a b] (-> s (str/replace a "\u0000") (str/replace b a) (str/replace "\u0000" b)))
(defn- grab [re s] (second (re-find re s)))
(defn- insert-before [s close x] (let [i (str/last-index-of s close)] (if i (str (subs s 0 i) x (subs s i)) s)))

(defn- on-json-lines
  "`f` on each JSON document of `s`; a document `f` leaves as it is keeps its
   text, so an operator that does not apply leaves the output unchanged."
  [f s]
  (str/join "\n" (for [l (str/split-lines s)]
                   (if (str/blank? l) l (let [d (json/read-str l) d' (f d)] (if (= d d') l (json/write-str d')))))))

(defn- exchange-objects
  "`s`, an N-Triples document, with the objects of two `p` triples of two
   distinct subjects and two distinct objects exchanged, the first such pair:
   a value moved from one entity to another. Unchanged when there is none."
  [p s]
  (let [re  (re-pattern (str "(?m)^(<[^>]+>) (<[^>]*" p ">) (<[^>]+>) \\.$"))
        ts  (vec (distinct (re-seq re s)))
        has (set (map rest ts))
        [[l1 s1 q o1] [l2 s2 _ o2]]
        (first (for [[i a] (map-indexed vector ts) b (subvec ts (inc i))
                     :when (and (not= (nth a 1) (nth b 1)) (not= (nth a 3) (nth b 3))
                                (not (has [(nth a 1) (nth a 2) (nth b 3)]))
                                (not (has [(nth b 1) (nth b 2) (nth a 3)])))]
                 [a b]))]
    (if l1
      (-> s (str/replace-first l1 (str s1 " " q " " o2 " ."))
          (str/replace-first l2 (str s2 " " q " " o1 " .")))
      s)))

(def operators
  {:dc
   {:creator-also-subject #(if-let [c (grab #"<dc:creator>([^<]+)</dc:creator>" %)]
                             (insert-before % "</metadata>" (str "<dc:subject>" c "</dc:subject>")) %)
    :creator-to-contributor #(str/replace-first % #"<dc:creator>([^<]*)</dc:creator>" "<dc:contributor>$1</dc:contributor>")
    :contributor-to-creator #(str/replace % "dc:contributor>" "dc:creator>")
    :title-to-description #(str/replace % "dc:title" "dc:description")
    :date-to-coverage #(str/replace % "dc:date" "dc:coverage")
    :drop-one-creator #(str/replace-first % #"<dc:creator>[^<]*</dc:creator>" "")
    ;; reading (V14 review, E4): two subjects written as one, their join
    :subjects-merged #(str/replace-first % #"<dc:subject>([^<]+)</dc:subject>(\s*)<dc:subject>([^<]+)</dc:subject>"
                                         "<dc:subject>$1 $3</dc:subject>")}
   :marc21
   {:main-entry-to-added #(str/replace % "tag=\"100\"" "tag=\"700\"")
    ;; an author whose every added entry is themself (a name-title entry of
    ;; another of their works): exchanging the fields changes no agent's
    ;; role, so the operator does not apply
    :added-entry-to-main #(let [a   (fn [tag] (map second (re-seq (re-pattern (str "<datafield tag=\"" tag "\"[^>]*>(?:\\s*<subfield code=\"[^a]\">[^<]*</subfield>)*\\s*<subfield code=\"a\">([^<]*)<")) %)))
                                main (first (a "100")) added (a "700")]
                            (if (and main (seq added) (every? #{main} added)) % (swap % "tag=\"100\"" "tag=\"700\"")))
    ;; not when the record already indexes its author as a subject: a
    ;; second 600 of that name says nothing new
    :author-also-subject #(let [a (fn [tag] (map second (re-seq (re-pattern (str "<datafield tag=\"" tag "\"[^>]*>(?:\\s*<subfield code=\"[^a]\">[^<]*</subfield>)*\\s*<subfield code=\"a\">([^<]*)<")) %)))
                                f (grab #"(<datafield tag=\"100\".*?</datafield>)" %)]
                            (if (and f (not (some (set (a "600")) (a "100"))))
                              (insert-before % "</record>" (str/replace f "tag=\"100\"" "tag=\"600\"")) %))
    :title-to-variant #(str/replace % "tag=\"245\"" "tag=\"246\"")
    :date-to-note #(str/replace % #"<subfield code=\"c\">([^<]*)</subfield>" "<subfield code=\"z\">$1</subfield>")
    :drop-one-added-entry #(str/replace-first % #"<datafield tag=\"700\"[^\n]*?</datafield>" "")
    ;; value and kind (V9, R1): a body written as a person, its name cut to
    ;; its entry element, a place or publisher no source names
    :body-to-person #(-> % (str/replace "tag=\"110\"" "tag=\"100\"") (str/replace "tag=\"710\"" "tag=\"700\""))
    :body-name-truncated #(str/replace-first % #"(<datafield tag=\"[17]10\"[^>]*>(?:<subfield code=\"[^b]\">[^<]*</subfield>)*?<subfield code=\"a\">[^<]*</subfield>)<subfield code=\"b\">[^<]*</subfield>" "$1")
    :publisher-invented #(insert-before % "</record>" "  <datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"b\">Zyxwv Press</subfield></datafield>\n")
    ;; reading (V14 review, E4): a main entry's function dropped, when it is
    ;; no author's, so that the field reads as the author's
    :main-function-dropped #(if-let [f (grab #"(<datafield tag=\"1[01]0\"[^>]*>.*?</datafield>)" %)]
                              (let [g (str/replace f #"\s*<subfield code=\"4\">(?!aut<|cre<)[^<]*</subfield>" "")]
                                (if (= f g) % (str/replace-first % f g)))
                              %)}
   :mods
   ;; an author's name: a top-level <name>, never a subject's
   {:author-also-subject #(if-let [n (grab #"(?m)^  <name>.*?<namePart>([^<]+)</namePart>" %)]
                            (insert-before % "</mods>" (str "<subject><name><namePart>" n "</namePart></name></subject>")) %)
    ;; the record's own title: a top-level <titleInfo>, never a subject's
    :title-to-alternative #(str/replace-first % #"(?m)^  <titleInfo>" "  <titleInfo type=\"alternative\">")
    :name-to-subject #(str/replace-first % #"<name>(.*?)</name>" "<subject><name>$1</name></subject>")
    :date-issued-to-captured #(str/replace % "dateIssued>" "dateCaptured>")
    :drop-one-name #(str/replace-first % #"<name>.*?</name>" "")
    ;; a creator written as a name of no stated role (ADR 0082)
    ;; (its term and its relator code `cre`, either of which says it)
    :creator-role-dropped #(str/replace % #"<role><roleTerm[^>]*>(?:creator|cre)</roleTerm></role>" "")}
   :ntriples
   {:p14-targets-swapped (partial exchange-objects "P14_carried_out_by")
    :appellations-swapped (partial exchange-objects "P1_is_identified_by")
    ;; each R3 triple, its subject and its object IRIs exchanged: a line of
    ;; its own, anchored, so that no IRI of another triple of the line
    ;; before it is taken for its subject
    :realisation-reversed #(str/replace % #"(?m)^(<[^>\s]+>) <http://iflastandards.info/ns/lrm/lrmoo/R3_is_realised_in> (<[^>\s]+>) \.$"
                                        "$2 <http://iflastandards.info/ns/lrm/lrmoo/R3_is_realised_in> $1 .")
    :drop-one-relation #(str/replace-first % #"(?m)^<[^>]+> <http://iflastandards.info/ns/lrm/lrmoo/R4_embodies> <[^>]+> \.\n?" "")
    ;; value and kind (V9, R1): a group typed a person, an actor of no stated
    ;; kind typed a person, an actor's name cut at its first full stop, an
    ;; event's place no source names
    :group-to-person #(str/replace % #"(?m)^(<[^>]+>) (<http://www.w3.org/1999/02/22-rdf-syntax-ns#type>) <http://www.cidoc-crm.org/cidoc-crm/E74_Group> \."
                                   "$1 $2 <http://www.cidoc-crm.org/cidoc-crm/E21_Person> .")
    :actor-to-person #(str/replace % #"(?m)^(<[^>]+>) (<http://www.w3.org/1999/02/22-rdf-syntax-ns#type>) <http://www.cidoc-crm.org/cidoc-crm/E39_Actor> \."
                                   "$1 $2 <http://www.cidoc-crm.org/cidoc-crm/E21_Person> .")
    :actor-name-truncated #(let [actors (set (map second (re-seq #"(?m)^<[^>]+> <http://www.cidoc-crm.org/cidoc-crm/P14_carried_out_by> (<[^>]+>) \." %)))
                                 apps   (set (keep (fn [[_ a o]] (when (actors a) o))
                                                   (re-seq #"(?m)^(<[^>]+>) <http://www.cidoc-crm.org/cidoc-crm/P1_is_identified_by> (<[^>]+>) \." %)))
                                 line   (some (fn [[l s n]] (when (and (apps s) (re-find #"^[^.]+\. \S" n)) [l s n]))
                                              (re-seq #"(?m)^(<[^>]+>) <http://www.cidoc-crm.org/cidoc-crm/P190_has_symbolic_content> \"([^\"]*)\" \." %))]
                             (if-let [[l s n] line]
                               (str/replace-first % l (str s " <http://www.cidoc-crm.org/cidoc-crm/P190_has_symbolic_content> \"" (first (str/split n #"\. ")) "\" ."))
                               %))
    :place-invented #(if-let [ev (grab #"(?m)^(<[^>]+F30_Manifestation_Creation[^>]*>) " %)]
                       (str % "\n" ev " <http://www.cidoc-crm.org/cidoc-crm/P7_took_place_at> <urn:palomar:ent:E53_Place.zyxwv> .\n"
                            "<urn:palomar:ent:E53_Place.zyxwv> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <http://www.cidoc-crm.org/cidoc-crm/E53_Place> .\n"
                            "<urn:palomar:ent:E53_Place.zyxwv> <http://www.cidoc-crm.org/cidoc-crm/P190_has_symbolic_content> \"Zyxwv\" .\n")
                       %)}
   :linked-art
   {:maker-also-about (partial on-json-lines
                               (fn [d] (if-let [a (first (get-in d ["produced_by" "carried_out_by"]))]
                                         (update d "about" (fnil conj []) a) d)))
    :dates-swapped #(swap % "begin_of_the_begin" "end_of_the_end")
    :name-to-statement (partial on-json-lines
                                (fn [d] (let [names (filter (fn [n] (= "Name" (get n "type"))) (get d "identified_by"))]
                                          (if (and (= "HumanMadeObject" (get d "type")) (seq names))
                                            (-> d (update "referred_to_by" (fnil into []) names)
                                                (update "identified_by" (fn [ns] (vec (remove (set names) ns)))))
                                            d))))
    ;; the production's actors, its parts' too, written as influences: an
    ;; actor left on a part would still say who carried it out
    :maker-to-influence (partial on-json-lines
                                 (fn [d] (if-let [p (get d "produced_by")]
                                           (let [move (fn [e] (if-let [a (get e "carried_out_by")]
                                                                (-> e (update "influenced_by" (fnil into []) a) (dissoc "carried_out_by"))
                                                                e))]
                                             (assoc d "produced_by" (cond-> (move p) (get p "part") (update "part" #(mapv move %)))))
                                           d)))
    ;; value and kind (V9, R1): a Group written as a Person, and the reverse
    :group-to-person #(str/replace % "\"type\":\"Group\"" "\"type\":\"Person\"")
    :person-to-group #(str/replace % "\"type\":\"Person\"" "\"type\":\"Group\"")
    ;; every occurrence of the first type, by its id: an output may list one
    ;; twice, under two labels (a work type and a classification)
    :drop-one-type (partial on-json-lines (fn [d] (if-let [t (first (get d "classified_as"))]
                                                    (let [same? (if-let [i (get t "id")] #(= i (get % "id")) #{t})]
                                                      (update d "classified_as" #(vec (remove same? %))))
                                                    d)))}
   :iiif
   {:label-summary-swapped #(swap % "\"label\"" "\"summary\"")
    :metadata-values-crossed #(let [vs (distinct (re-seq #"\"value\":\{[^}]*\}" %))]
                                (if (<= 2 (count vs)) (swap % (first vs) (second vs)) %))
    :rights-dropped #(str/replace % #"\"rights\":\"[^\"]*\"," "")}})

(defn- same-types
  "A Linked Art document with its `classified_as` and `about` types as what
   they say: the set of their `[type label]`, and the set of the ids Palomar
   did not mint. Two nodes of one label, one with an id Palomar minted for
   the record's own subject, say the same thing (a heading indexed in two
   schemes Linked Art does not write)."
  [d]
  (let [say (fn [refs] [(into #{} (map #(if (map? %) [(get % "type") (get % "_label")] %)) refs)
                        (into #{} (keep #(when (map? %) (let [id (get % "id")] (when-not (and (string? id) (str/starts-with? id "urn:palomar:")) id)))) refs)])]
    (cond-> d
      (contains? d "classified_as") (update "classified_as" say)
      (contains? d "about") (update "about" say))))

(defn- equivalent?
  "Whether `out1` says what `out0` says, for a target whose text is not its
   meaning: the same graph (N-Triples), the same JSON documents (their types
   as `same-types` says them), the same Dublin Core elements. An operator
   that only rewrites the text (two actors of one event swapped, two equal
   dates exchanged, a subject the record already has written twice) does
   not apply."
  [to out0 out1]
  (try
    (case to
      :ntriples (= (set (nt/parse out0)) (set (nt/parse out1)))
      :linked-art (let [docs #(set (map (comp same-types json/read-str) (remove str/blank? (str/split-lines %))))]
                    (= (docs out0) (docs out1)))
      :iiif (let [docs #(set (map json/read-str (remove str/blank? (str/split-lines %))))]
              (= (docs out0) (docs out1)))
      :dc (let [els #(set (re-seq #"<dc:[a-z]+[^>]*>[^<]*</dc:[a-z]+>" %))]
            (= (els out0) (els out1)))
      false)
    (catch Throwable _ false)))

(def format->spoke
  {"intermarc" [:intermarc {}] "unimarc" [:unimarc {}] "marc21" [:marc21 {}] "mods" [:mods {}]
   "oai" [:oai {:metadata-prefix "oai_dc"}] "oai-lido" [:oai {:metadata-prefix "lido"}] "iiif" [:iiif {}]})

(def real (var-get #'palomar.convert/exporters))

(defn source-key
  "As run.clj's: the OAI header identifier, else the MARC 001, else the LIDO
   record id."
  [rec]
  (or (get-in rec [:provenance :source :oai :identifier])
      (some (fn [p] (some #(when (and (= (:id rec) (:subject %)) (= p (:predicate %)) (string? (:value %))) (str/trim (:value %)))
                          (:assertions rec)))
            [:marc21/f001 :intermarc/f001 :unimarc/f001 :lido/lidoRecID])))

(defn verdict [to rec ingest]
  (try (fid/verdict (fid/audit-record to rec ingest)) (catch Throwable _ :audit-error)))

(let [[dir mx out replay] *command-line-args*
      mx   (if mx (parse-long mx) 100)
      again (when replay
              (with-open [r (java.io.PushbackReader. (io/reader replay))]
                (into #{} (comp (take-while some?) (filter #(= :missed (:outcome %))) (map (juxt :key :to :op)))
                      (repeatedly #(clojure.edn/read {:eof nil} r)))))
      out  (or out "target/campaign")
      rows (atom [])
      man  (json/read-str (slurp (io/file dir "manifest.json")) :key-fn keyword)
      [from opts] (format->spoke (:format man))
      recs (->> (:pages man)
                (mapcat (fn [{:keys [file]}]
                          (let [{:keys [records ingest]} (try (convert/to-wemi from opts (slurp (io/file dir file)))
                                                              (catch Throwable _ nil))]
                            (map #(vector % ingest) records))))
                (take mx)
                (filter (fn [[rec]] (or (nil? again) (some #(= (source-key rec) (first %)) again))))
                vec)
      tally (atom {})
      missed (atom [])]
  (doseq [[rec ingest] recs
          [to ops] operators
          :when (convert/accepts? to (convert/resource-type rec))
          :let [honest (verdict to rec ingest)
                out0 (try (:output (convert/export-records to [rec] {:with-proposals? true})) (catch Throwable _ nil))
                row  {:key (source-key rec) :record (:id rec) :to to}]
          [op f] ops
          :when (or (nil? again) (contains? again [(:key row) to op]))]
    (if-not (and out0 (= :faithful honest))
      (swap! rows conj (assoc row :op op :outcome :skipped :why honest))
      (let [f'   (fn [s] (try (f s) (catch Throwable _ s)))
            out1 (f' out0)]
        (if (or (= out0 out1) (equivalent? to out0 out1))
          (swap! rows conj (assoc row :op op :outcome :skipped :why :not-applied))
          (let [v (with-redefs [palomar.convert/exporters (update-in real [to :render] (fn [r] (comp f' r)))]
                    (verdict to rec ingest))]
            (swap! rows conj (assoc row :op op :outcome (if (= :flagged v) :caught :missed)))
            (swap! tally update [to op] (fnil (fn [[n k]] [(inc n) (if (= :flagged v) (inc k) k)]) [0 0]))
            (when (not= :flagged v) (swap! missed conj [to op (:id rec) v])))))))
  (println (format "%s: %d records" (:source man) (count recs)))
  (doseq [[to rows] (group-by (comp first key) (sort-by key @tally))]
    (let [n (reduce + (map (comp first val) rows)) k (reduce + (map (comp second val) rows))]
      (println (format "  %-11s score %d/%d" (name to) k n))
      (doseq [[[_ op] [n k]] rows]
        (println (format "    %-26s %4d/%-4d %s" (name op) k n (if (= k n) "" "MISSED"))))))
  (.mkdirs (io/file out))
  (spit (io/file out (str (:source man) (if again ".replay.edn" ".mutations.edn")))
        (pr-str {:tally @tally :missed (vec (take 200 @missed))}))
  (when-not again
    (with-open [w (io/writer (io/file out (str (:source man) ".mutation-rows.edn")))]
      (doseq [r @rows] (.write w (pr-str r)) (.write w "\n"))))
  (shutdown-agents))
