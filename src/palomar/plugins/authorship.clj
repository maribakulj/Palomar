(ns palomar.plugins.authorship
  "Who a MARC-family record states is the author of what it describes, and
   whether what it describes is the author's own text (ADR 0220, 0221).

   **The main author.** A record names its main entry by its field: MARC 21 1XX,
   UNIMARC 700, 710 or 720, INTERMARC 100 or 110. It is the author when it
   codes an author's function, or none (`agents/author?`). Two added entries are
   main authors beside it:
   - a UNIMARC 701, 711 or 721 of an author's function, the *alternative*
     responsibility: who shares the main one. A 702, 712 or 722 is the
     *secondary* responsibility, whatever its function;
   - an INTERMARC 700 or 710 whose author's function the main entry codes too.
     It is the rule by which the BnF converts it to a 701 or 711, and any other
     added entry to a 702 or 712.
   Neither is when what is described is the score of a work and the function is
   that of the words alone: the words of a song, and of its version in
   another language all the more, are not the musical work.
   A MARC 21 7XX is an added entry, and no more is said of it.
   Any other added entry (the composer of a film, a librettist, the author of a
   text whose record has no main entry) did what its function says, a part of
   the creation (`palomar.plugins.contributions`).

   **The author's own text.** The content of a resource is its author's own
   unless
   - it is a translation (`translated?`): the text is its translator's;
   - it is a recording, spoken or musical, or a film (`performed?`): what its
     performers and makers made of the author's text or music."
  (:require [palomar.isni :as isni]
            [palomar.mentions :as mentions]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.content :as content]
            [palomar.plugins.events :as events]
            [palomar.text :as text]))

;; --- translations -------------------------------------------------------------

(def ^:private language-fields
  "Format -> how its language field says the resource is a translation: its tag,
   the values of its first indicator that say it is or contains one, the one
   that says it is none, and its subfields of the languages of the text and of
   the original."
  {:marc21    {:tag "041" :translation #{"1"}     :original "0" :text "a" :source "h"}
   :unimarc   {:tag "101" :translation #{"1" "2"} :original "0" :text "a" :source "c"}
   :intermarc {:tag "041" :translation #{"1" "2"} :original "0" :text "a" :source "c"}})

(defn- codes
  "The language codes in subfields `code` of `locator`; several may be run
   together in one (`engfre`). `und` names none."
  [{:keys [subfields]} code]
  (into #{} (comp (filter #(= code (first %))) (mapcat #(re-seq #"[a-z]{3}" (str (second %)))) (remove #{"und" "mul" "zxx"}))
        subfields))

(defn- format-of [record]
  (some #(#{:intermarc :unimarc :marc21} (some-> (:predicate %) namespace keyword)) (:assertions record)))

(defn coded-translation?
  "Whether `record` codes that its resource is a translation or contains one: by
   the first indicator of its language field (MARC 21 and INTERMARC 041,
   UNIMARC 101), or by an original language (`$h`, `$c`) that none of its text's
   is; for MARC 21 by the language of its uniform title too (130 or 240 `$l`),
   which AACR2 and RDA add to the title of a translation. The indicator that
   says it is no translation is taken at its word.

   The language of a BnF uniform title (INTERMARC 145 `$m`, UNIMARC 500 `$m`) is
   not read: the BnF gives it to an original too (\"Fables. français\")."
  [record]
  (boolean
   (when-let [{:keys [tag translation original text source]} (language-fields (format-of record))]
     (let [locs (map :locator (:fragments record))
           ls   (filter #(= tag (:tag %)) locs)
           said (fn [v] (some #(= v (some-> (:ind1 %) str)) ls))
           ts   (into #{} (mapcat #(codes % text)) ls)]
       (or (some translation (keep #(some-> (:ind1 %) str) ls))
           (and (not (said original))
                (or (and (seq ts) (some #(seq (remove ts (codes % source))) ls))
                    (and (= :marc21 (format-of record))
                         (some (fn [{t :tag sfs :subfields}] (and (#{"130" "240"} t) (some #(= "l" (first %)) sfs))) locs)))))))))

;; --- who made what ------------------------------------------------------------

(defn- mentioned
  "`record`'s agent occurrences, with the relators each attests."
  [record]
  (for [m (mentions/mentions record) :when (= :agent (:type m))]
    (assoc m ::relators (mentions/attested-relators m))))

(defn translated?
  "Whether `record` says its resource is a translation: it codes it
   (`coded-translation?`), or it names a translator."
  [record]
  (or (coded-translation? record)
      (boolean (some #(agents/translator? (mentions/attested-relators %)) (filter #(= :agent (:type %)) (mentions/mentions record))))))

(defn performed?
  "Whether what `record` describes is a recording or a film
   (`content/types`): performed music, speech, another sound, moving images."
  [record]
  (let [ts (content/types record)]
    (boolean (and (seq ts) (every? #{:prm :spw :snd :tdi} ts)))))

(defn- text?
  "Whether what `record` describes is a text, with pictures or not, or its
   source does not say."
  [record]
  (let [ts (content/types record)]
    (or (empty? ts) (and (contains? ts :txt) (every? #{:txt :sti} ts)))))

(def ^:private words-relators
  "The functions of who made the words of a musical work."
  #{"aut" "lbt" "lyr"})

(defn- shares-main?
  "Whether added entry `m` is one its record states as a main author, `main` the
   author's functions its main entries code, `score?` whether what it describes
   is a score alone (see the ns doc)."
  [main score? {::keys [relators] :keys [source]}]
  (let [{:keys [format field]} source
        own (cond->> (filter agents/author-relators relators) score? (remove words-relators))]
    (case format
      :unimarc   (boolean (and (#{"701" "711" "721"} field) (seq own)))
      :intermarc (boolean (and (#{"700" "710"} field) (some main own)))
      false)))

(defn occurrences
  "`record`'s agent occurrences, each `{:name :mention :evidence :author?
   :presumed? :translator?}`: its whole name (`mentions/full-name`) without its
   ISBD punctuation; whether it is a main author (see the ns doc), one presumed
   (`agents/presumed-author?`), a translator (`agents/translator?`)."
  [record]
  (let [ms   (mentioned record)
        cs   (content/types record)
        score? (and (contains? cs :ntm) (not (contains? cs :txt)))
        main (into #{} (comp (filter #(= :creator (:responsibility %))) (mapcat ::relators) (filter agents/author-relators)) ms)]
    (for [{::keys [relators] :keys [responsibility] :as m} ms
          :let [n (events/clean (mentions/full-name record m))]
          :when (and n (not-empty (text/norm n)))]
      {:name n :mention (dissoc m ::relators) :evidence (first (or (:evidence m) (get-in m [:source :evidence])))
       :author?     (if (= :creator responsibility) (agents/author? responsibility relators) (shares-main? main score? m))
       :presumed?   (boolean (agents/presumed-author? responsibility relators))
       :translator? (agents/translator? relators)})))

(defn makers
  "Who `record` states made the content of its resource as a whole, and what
   they made: `{:authors :translators :own?}`. `:authors`, its main authors and
   presumed ones, `:own?` whether the content is their own, or only the work it
   is made from (a translation, a recording); `:translators`, its translators
   when what they made is the whole, a text."
  [record]
  (let [os (occurrences record)]
    {:authors     (filter #(or (:author? %) (:presumed? %)) os)
     :translators (when (text? record) (filter :translator? os))
     :own?        (not (or (performed? record) (translated? record)))}))

(defn resource-makers
  "The occurrences of who made the whole content of `record`'s resource, for
   certain: the translators of a translated text, else its main authors when it
   is their own."
  [record]
  (let [{:keys [authors translators own?]} (makers record)]
    (cond (seq translators) translators
          own?              (filter :author? authors))))

(defn marc?
  "Whether `record` is of a MARC family: its fields say who its main author is."
  [record]
  (some? (format-of record)))

(defn source-nodes
  "Field fragment -> the id of the person the source itself identifies there (the
   ISNI of an INTERMARC 100): an identifier is of the agent of its own field,
   never of another of the same name. An added entry that gives the same ISNI
   (`$1`) names the same person."
  [record]
  (let [found (for [{:keys [id kind iri provenance]} (:entities record)
                    :when (and iri (agents/identified-kinds kind))
                    {f :fragment} (:evidence provenance) :when f]
                [f id iri])
        by    (into {} (map (fn [[_ id iri]] [iri id])) found)]
    (into (if (empty? by)
            {}
            (into {} (for [{{:keys [tag subfields]} :locator f :id} (:fragments record)
                           :when (and (string? tag) (re-matches #"7\d\d" tag))
                           :let [id (by (isni/iri (some (fn [[c v]] (when (= "1" c) v)) subfields)))]
                           :when id]
                       [f id])))
          (for [[f id] found] [f id]))))
