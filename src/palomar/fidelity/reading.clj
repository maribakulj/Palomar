(ns palomar.fidelity.reading
  "Whether an output says of a value what its source field says of it, where that
   is said by the order of the field's subfields or by the words of the value: a
   subtitle is that of the title before it; a qualifier, of the number before it; a phrase names nobody, and
   a distributor is no publisher; the sign a title ends with is its own; a title is in brackets
   when its source has it so; a field says a thing once; a heading is whole.

   The source is read by its own fields and the output by its structure. The
   tables here are written from the formats' definitions, and call no exporter.
   Every error is `{:predicate :value :reason}`."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.xml :as rx]))

(defn- local [e] (some-> (:tag e) name))
(defn- elements [e] (when (map? e) (tree-seq map? #(filter map? (:content %)) e)))
(defn- text [e] (str/trim (apply str (filter string? (tree-seq map? :content e)))))
(defn- letters [s] (str/replace (str s) #"[^\p{L}\p{N}]" ""))
(defn- attribute [e k] (get-in e [:attrs k]))
(defn- subfields [e] (for [s (:content e) :when (and (map? s) (= "subfield" (local s)))] [(attribute s :code) (text s)]))

(defn- document [output] (when-not (str/blank? output) (try (rx/parse-str output) (catch Exception _ nil))))
(defn- documents [output] (for [l (str/split-lines (str output)) :when (not (str/blank? l))] (json/read-str l)))

(defn- source-format [record]
  (some #(#{:marc21 :unimarc :intermarc} (some-> (:predicate %) namespace keyword)) (:assertions record)))

(defn- fields [record] (for [{l :locator} (:fragments record) :when (and (:tag l) (:subfields l))] l))

;; --- a title and what follows it ------------------------------------------------

(def ^:private titles
  "Format -> the title fields that may give several titles -> the subfields of a
   title, and those of what is said of the title before it."
  (let [u [#{"a" "c" "d"} #{"e"}] v [#{"a"} #{"e"}]]
    {:unimarc   (into {"200" u} (map #(vector % v)) ["510" "512" "517" "518" "520" "540"])
     :intermarc {"245" [#{"a" "b" "c"} #{"e"}] "247" [#{"a" "b"} #{"e"}] "750" v "753" v}}))

(defn- titled
  "`[[title [what follows ..]] ..]` of the field at `locator`, as letters alone."
  [[title? after?] {:keys [subfields]}]
  (reduce (fn [acc [c v]]
            (let [l (letters v)]
              (cond (str/blank? l)               acc
                    (title? c)                   (conj acc [l []])
                    (and (after? c) (seq acc))   (update-in acc [(dec (count acc)) 1] conj l)
                    :else                        acc)))
          [] subfields))

(defn- title-texts
  "The texts by which `output` may give a title, each whole."
  [to output]
  (case to
    :dc         (for [e (elements (document output)) :when (= "title" (local e))] (text e))
    :mods       (for [e (elements (document output)) :when (= "titleInfo" (local e))] (str/join " " (map text (filter map? (:content e)))))
    :marc21     (for [e (elements (document output)) :when (#{"245" "246"} (attribute e :tag))]
                  (str/join " " (for [[c v] (subfields e) :when (#{"a" "b" "n" "p"} c)] v)))
    :ntriples   (for [[_ v] (re-seq #"(?m)^\S+ <[^>]*(?:P190_has_symbolic_content|R33_has_string)> \"((?:[^\"\\]|\\.)*)\"" output)] (str/replace v #"\\(.)" "$1"))
    :linked-art (for [d (documents output) k ["identified_by" "referred_to_by"] i (get d k) :when (string? (get i "content"))] (get i "content"))
    nil))

(defn- misplaced
  "The subtitles that `o`, letters that hold every title of `f` (`titled`) in order, gives after
   another title than theirs."
  [f o]
  (let [parts (loop [[[t own] & more] f from 0 acc []]
                (if-not t
                  acc
                  (when-let [i (str/index-of o t from)]
                    ;; what follows a title may name the next one
                    (let [end (reduce #(if (str/starts-with? (subs o %1) %2) (+ %1 (count %2)) %1) (+ i (count t)) own)]
                      (recur more end (conj acc [i end own]))))))]
    (when parts
      (for [[[_ end own] [next]] (map vector parts (concat (rest parts) [[(count o)]]))
            s (mapcat second f)
            :when (and (< 2 (count s)) (not-any? #(str/includes? % s) own) (not-any? #(str/includes? % s) (map first f))
                       (<= end next) (str/includes? (subs o end next) s))]
        s))))

(defn- title-errors
  "The subtitles `output` gives with a title that is not the one its field gives
   them after: alone with it, or in one text with every title of the field (`misplaced`)."
  [fmt record to output]
  (let [fs    (for [l (fields record) :let [spec (get-in titles [fmt (:tag l)])] :when spec] (titled spec l))
        pairs (into #{} (for [f fs [t after] f s after] (str t s)))]
    (when (some #(< 1 (count %)) fs)
      (distinct
       (concat
        (for [out (title-texts to output) f fs :when (and (< 1 (count f)) (apply distinct? (map first f)) (seq (misplaced f (letters out))))]
          {:predicate :canon/title :value out :reason :subtitle-of-another})
        (for [out (title-texts to output) :let [o (letters out)]
              f fs :when (< 1 (count f))
              [t own] f :when (and (< 2 (count t)) (str/starts-with? o t))
              [t2 after] f :when (and (not= t t2) (not (str/includes? o t2)))
              s after
              :when (and (< 2 (count s)) (str/includes? (subs o (count t)) s) (not-any? #(str/includes? % s) (cons t own)) (not (pairs (str t s))))]
          {:predicate :canon/title :value out :reason :subtitle-of-another}))))))

;; --- a number and what it is the number of ----------------------------------------

(def ^:private numbers
  "Format -> number field -> the subfields of a number, right or wrong, and those
   that say what the number is of."
  {:unimarc   (assoc (zipmap ["010" "013" "073"] (repeat [#{"a" "z"} #{"b"}])) "071" [#{"a"} #{"c"}])
   :intermarc (assoc (zipmap ["020" "024" "038"] (repeat [#{"a" "z"} #{"b"}])) "028" [#{"a"} #{"b" "c" "t"}])})

(defn- digits [s] (str/replace (str s) #"(?i)[^\dX]" ""))

(defn- bound-after
  "`sfs` with the binding said after a wrong number put after the right one before
   it, where that one has none: it is the binding of the one book."
  [sfs]
  (let [bound? (fn [[c v]] (and (= "b" c) (re-matches #"(?i)(br|broché|rel|relié|cart|cartonné)\.?" (str/trim (str v)))))]
    (second
     (reduce (fn [[at out] [c _ :as sf]]
               (cond (= "a" c) [(inc (count out)) (conj out sf)]
                     (and at (bound? sf) (some #(= "z" (first %)) (drop at out)) (not-any? bound? (take-while #(= "b" (first %)) (drop at out))))
                     [at (into (conj (subvec out 0 at) sf) (subvec out at))]
                     :else [at (conj out sf)]))
             [nil []] sfs))))

(defn- qualified
  "`#{[number qualifier]}` of the fields of `record`: the digits of a number, and
   the letters of each word said after it, or, in a field that begins with
   one and ends with a number, before it; a binding as `bound-after` says."
  [fmt record]
  (into #{} (for [l (fields record) :let [[number? said?] (get-in numbers [fmt (:tag l)])] :when number?
                  :let [sfs (filter (fn [[c v]] (and (or (number? c) (said? c)) (not (str/blank? (str v))))) (:subfields l))
                        sfs (if (and (said? (ffirst sfs)) (number? (first (last sfs)))) (reverse sfs) (bound-after sfs))]
                  p (second (reduce (fn [[n acc] [c v]] (cond (number? c) [(digits v) acc] n [n (conj acc [n (letters v)])] :else [n acc])) [nil []] sfs))]
              p)))

(defn- numbered
  "`[[number [qualifier ..] kind wrong?] ..]` of `output`, the numbers it types."
  [to output]
  (case to
    :marc21 (for [e (elements (document output)) :when (and (= "datafield" (local e)) (#{"020" "024"} (attribute e :tag))) [c v] (subfields e) :when (#{"a" "z"} c)]
              [v (for [[c q] (subfields e) :when (= "q" c)] q) (when (= "020" (attribute e :tag)) :isbn) (= "z" c)])
    :mods   (for [e (elements (document output)) :when (and (= "identifier" (local e)) (#{"isbn" "ean" "ismn"} (attribute e :type)))]
              [(text e) (when-let [l (attribute e :displayLabel)] [l]) (keyword (attribute e :type)) (= "yes" (attribute e :invalid))])
    nil))

(defn- isbn-form?
  "Whether `v` is an ISBN: of ten digits whose weighted sum is a multiple of eleven, or of thirteen after
   978 or 979 whose own is one of ten (ISO 2108)."
  [v]
  (let [s  (str/replace (str v) #"(?i)^ISBN:?|[\s\p{Pd}]" "")
        ds (mapv #(if (#{\X \x} %) 10 (- (int %) (int \0))) s)]
    (boolean (cond (re-matches #"\d{9}[\dXx]" s) (zero? (rem (apply + (map-indexed (fn [i d] (* (inc i) d)) ds)) 11))
                   (re-matches #"97[89]\d{10}" s) (zero? (rem (+ (apply + (take-nth 2 ds)) (* 3 (apply + (take-nth 2 (rest ds))))) 10))))))

(defn- number-errors
  "The qualifiers `output` gives a number that its source gives another, and the
   numbers it gives as an ISBN that have not the form of one."
  [fmt record to output]
  (let [said (qualified fmt record)]
    (distinct
     (for [[v qs kind wrong?] (numbered to output)
           e (concat (for [q qs w (str/split q #", ") :when (and (seq (letters w)) (not (some (fn [[n t]] (and (= n (digits v)) (str/includes? t (letters w)))) said)))]
                       {:predicate :canon/identifier :value (str v " (" w ")") :reason :qualifier-of-another})
                     (when (and (= :isbn kind) (not wrong?) (not (isbn-form? v)) (not (re-find #"[()]" v)))
                       [{:predicate :canon/identifier :value v :reason :no-isbn}]))]
       e))))

(defn- wrong-number-errors
  "The ISBNs of the fields of `record` that are none (`isbn-form?`), which `output`, Dublin Core,
   gives as an identifier, and no other field as a number of its own (an EAN)."
  [fmt record output]
  (let [bad (into #{} (for [l (fields record) :when (= (:tag l) ({:unimarc "010" :intermarc "020"} fmt)) [c v] (:subfields l)
                            :when (and (= "a" c) v (re-find #"\d{5}" (digits v)) (not (isbn-form? (first (str/split v #"\s*\(")))))]
                        (digits v)))
        bad (reduce disj bad (for [l (fields record) :when (#{"073" "038" "071"} (:tag l)) [_ v] (:subfields l)] (digits v)))]
    (for [e (elements (document output)) :when (and (= "identifier" (local e)) (bad (digits (text e))))]
      {:predicate :canon/identifier :value (text e) :reason :no-isbn})))

;; --- who a phrase names ------------------------------------------------------------

(def ^:private phrase
  "What opens a statement that words a function or a relation: no name begins so."
  #"(?u)impr?\..*|[Ii]mpr?\. d[eu]s? .*|(?i:typis |literis |t[iy]p\. |apud |impensis |sumptibus |sumtibus |excud|chez |par |per |por |distribu(?:é|ted) |diffusé |se vend|l['’]auteur$|l['’]artiste$|the author$).*|(?:to|for|by|pour) .*")

(def ^:private imprints
  "Format -> publication field -> the subfields of its places, those of its agents, and
   the second indicator that says it is of a publication."
  {:marc21    {"260" [#{"a" "e"} #{"b" "f"}] "264" [#{"a"} #{"b"} "1"]}
   :unimarc   {"210" [#{"a" "e"} #{"c" "g"}] "214" [#{"a"} #{"c"} "0"]}
   :intermarc {"260" [#{"a" "e"} #{"c" "f"} "1"] "261" [#{"a"} #{"c"}] "263" [#{"a"} #{"c"}] "270" [#{"a"} #{"c"}]}})

(def ^:private no-word-of-a-name
  "Prepositions, verbs and participles of a phrase, as letters without accents: what a printer
   or a bookseller did, for whom, where, in the languages of the BnF's imprints."
  (into #{} (str/split (str "a au aux chez par pour puis avec dans en vers pres devant rue quai avenue boulevard place "
                            "imprime imprimee imprimes impr imp publie publiee edite editee vendu vendue vend fait faite distribue distribuee diffuse diffusee acheve grave "
                            "by for in at to from with printed published pub sold made distributed engraved street road "
                            "von bei durch fur aus gedruckt verlegt druck strasse vertrieb "
                            "por para con impreso publicado distribuido vendido calle da per presso stampato pubblicato venduto impresso via "
                            "apud ex typis typ typogr literis litteris sumptibus sumtibus sumptib impensis excudebat excud excu venundantur appresso bey ches auteur author autor autore verfasser etc "
                            "nakladem nakładem naładem naklad lith imprint печатне печатнѣ типографіи у въ") #" ")))

(defn- unaccented [s] (str/replace (java.text.Normalizer/normalize (.toLowerCase (str s) java.util.Locale/ROOT) java.text.Normalizer$Form/NFD) #"\p{M}" ""))

(defn- phrase?
  "Whether `s`, given as the name of a `kind` (`:place`, `:agent`) of an imprint, is a phrase: it
   holds a figure of an address or of a year, a sign that sets parts apart, a word of
   `no-word-of-a-name` that no hyphen joins to the next and no common word follows
   (`Regard en marche`), or, a place, a long word in lower case that is no article or
   preposition of a town's name."
  [kind s]
  (let [bare  (str/trim (str/replace (str s) #"[\[\]]|[\s:;,/=]+$" ""))
        ;; `Impr. Coueslant`: a printing house, not what was printed
        ;; the number of a French department (`59-Roubaix`)
        bare  (if (= :place kind) (str/replace bare #"^\d{2,3}-(?=\p{Lu})" "") bare)
        ;; `Garland Pub.`, `Via Music`, `Pen in hand`, `Bund Naturschutz in Bayern`
        bare  (if (= :agent kind)
                (-> bare
                    ;; the address of a site is its name: `Publie.net`
                    (str/replace #"^\p{L}[\p{L}\p{N}-]+\.\p{Ll}{2,5}$" "")
                    (str/replace #"(?<=\p{L}[.]?) Pub\.(?! (?:by|for)\b)" "")
                    (str/replace #"^Via (?=\p{Lu})" "")
                    (str/replace #"(?u)(?<=\p{L}) (?:in|en|dans|au|a|à) (?=(?:(?:le|la|les|the) |l')?[\p{Ll}])" " ")
                    (str/replace #"(?u)^((?:Bund|Centr|Institut|Universit|Societ|Books)\p{L}* .*)\b(?:in|en|on|a) (?=\p{Lu})" "$1"))
                ;; `Bei jing`, `Tai bei`
                (str/replace bare #"^Bei (?=\p{Ll}+$)|(?<=^\p{Lu}\p{Ll}{1,5}) bei$" ""))
        ;; a syllable of a romanized name: `Da zheng`, `Tochiri In`
        bare  (if (= :agent kind) (str/replace bare #"^Da (?=\p{Ll})| In$" "") bare)
        bare  (if (= :agent kind) (str/replace bare #"(?u)\bImpr?\.(?!\s+(?:en|de|des|du)\s)|\bimpr?\.(?=\s+\p{Lu}|\s*$)" "") bare)
        in    (fn [s] (re-seq #"(?<![\p{L}\p{M}\p{N}'’ʼ-])[\p{L}\p{N}][\p{L}\p{M}\p{N}]+(?![\p{L}\p{M}\p{N}-])" s))
        ws    (in bare)
        ;; of a body's own name (`South Street Seaport Museum`), of someone's (`Bartholomaeus von Unckel`), or an article
        ;; (`Academia portuguesa da história`): a verb (`stampato da`) is a word of its own
        own   (fn [w] (or (re-matches #"Street|Road|Avenue|Boulevard|Place|Quai|Rue|da" w) (and (= "von" w) (not (re-find #"(?iu)druck|verl[ae]g|hrsg|herausg" bare)))))
        ;; an initial, a State (`Bloomington, IN`), the capitals of a firm
        caps  (if (re-find #"\p{Ll}" bare) #"\p{Lu}{1,3}" #"\p{Lu}")
        words (map unaccented (remove #(re-matches caps %) (if (= :agent kind)
                                                                     ;; `Road editions`, and not `Rue Surcouf`
                                                             (concat (if (re-find #"^\p{Ll}" (str (second ws))) (remove own (take 1 ws)) (take 1 ws)) (remove own (rest ws)))
                                                                     ;; `Reinbeck bei Hamburg`
                                                             (if (re-find #"^\p{Lu}[\p{L}-]+ bei \p{Lu}[\p{L}-]+$" bare) (remove #{"bei"} ws) ws))))
        ;; a purpose is of the name of a body: `Institut für Zeitgeschichte`
        words (if (and (= :agent kind) (or (re-find #"^\p{Lu}\p{Ll}+-" bare) (not (no-word-of-a-name (first words))))) (remove (if (some #{"for"} words) #{"for" "in"} #{"fur" "pour" "para" "per"}) words) words)]
    (boolean
     (or (re-find #"[;=?@]|\s:\s" bare)
         (re-find (if (= :agent kind) #"(?<![\p{L}\d])\d{3,}(?![\p{L}\d]|$)|\d.*(?iu:\b(?:rue|street|avenue|box|road)\b)|^\d+$" #"(?<![\p{L}\d])\d+(?![\p{L}\d])") bare)
         (re-find #"(?iu)^s\.?\s?[nl]\.?$|^(?:publisher|place) not |, (?:printers?|imprimeurs?|[eé]diteurs?)\b|\bein (?:imprint|verlag)\b" bare)
         (some no-word-of-a-name words)
         (when (= :place kind)
           (re-find #"(?u)^(?:À|A|En|In|Te|V|Ἐν) \p{Lu}|, \p{Lu}\. ?\p{Lu}\p{Ll}" bare))
         (when (= :place kind)
           (some #(and (re-matches #"[\p{Ll}\p{M}]{6,}|et|und|and|y|puis" %) (not (re-matches #"(?:city|park|beach|bei|de|du|des|la|le|les|l|d|sur|sous|lès|lez|of|the|der|den|am|an|im|ob|upon|on|ad|do|da|di|del|el|s|etc)" %)))
                 ;; but of what qualifies a town: `St Denis (île de la Réunion)`
                 (in (str/replace bare #"(?<=\S)\s*\([^()]*\)$" ""))))))))

(def ^:private distributes
  "What opens, or stands in brackets after, the name of a distributor."
  #"(?iu)[\[(\s]*(?:distrib(?:\.|ué |uted |uid[oa]s? |uit[oa] )|diff\. |(?-i:distribution) (?-i:\p{Lu})).*|[^\[(]+[\[(](?:distrib|diff)\.?[\])]+")

(defn- actors
  "The names of those who did something, in a graph or in Linked Art."
  [to output]
  (case to
    :ntriples   (let [hits  (fn [re] (re-seq re output))
                      actor (into #{} (map second) (hits #"(?m)^\S+ <[^>]*P14_carried_out_by> (\S+) \."))
                      names (into #{} (for [[_ s n] (hits #"(?m)^(\S+) <[^>]*P1_is_identified_by> (\S+) \.") :when (actor s)] n))]
                  (for [[_ s v] (hits #"(?m)^(\S+) <[^>]*P190_has_symbolic_content> \"((?:[^\"\\]|\\.)*)\"") :when (or (names s) (actor s))] (str/replace v #"\\(.)" "$1")))
    :linked-art (for [d (documents output) m (tree-seq coll? seq d) :when (map? m) a (get m "carried_out_by") :when (get a "_label")] (get a "_label"))
    nil))

(defn- places
  "The names of the places where something was done, in a graph or in Linked Art."
  [to output]
  (case to
    :ntriples   (let [hits  (fn [re] (re-seq re output))
                      place (into #{} (map second) (hits #"(?m)^\S+ <[^>]*P7_took_place_at> (\S+) \."))
                      names (into #{} (for [[_ s n] (hits #"(?m)^(\S+) <[^>]*P1_is_identified_by> (\S+) \.") :when (place s)] n))]
                  (for [[_ s v] (hits #"(?m)^(\S+) <[^>]*P190_has_symbolic_content> \"((?:[^\"\\]|\\.)*)\"") :when (names s)] (str/replace v #"\\(.)" "$1")))
    :linked-art (for [d (documents output) m (tree-seq coll? seq d) :when (map? m) p (get m "took_place_at") :when (get p "_label")] (get p "_label"))
    nil))

(defn- imprint-errors
  "What `output`, a graph or Linked Art, makes of the imprints of `record`, whose losses name the fields
   `lost`: a phrase as the name of a place or of someone (`phrase?`), and one it identifies
   nobody by and no loss names."
  [fmt record to output lost]
  (when (#{:ntriples :linked-art} to)
    (let [;; who a heading of the record names
          named (into #{} (for [l (fields record) :when (re-matches #"[17]\d\d" (str (:tag l))) [c v] (:subfields l) :when (= "a" c)] (letters v)))
          given (for [l (fields record) :let [[ps as] (get-in imprints [fmt (:tag l)])] :when ps
                      [c v] (:subfields l) :let [kind (cond (ps c) :place (as c) :agent)] :when (and kind (seq (letters v)))]
                  [kind (str v) (keyword (name fmt) (str "f" (:tag l) "_" c))])]
      (when (seq given)
        (distinct
         (concat
          (for [[kind p names] [[:place :crm/P7_took_place_at (places to output)] [:agent :crm/P14_carried_out_by (actors to output)]]
                n names :when (and (phrase? kind n) (not (and (= :agent kind) (some named [(letters n) (letters (str/replace n #"\s*\([^()]*\)$" ""))])))
                                                  ;; a country by its code is no text of the imprint
                                   (some (fn [[k v]] (and (= k kind) (str/includes? (letters v) (letters n)) (or (< 3 (count (letters n))) (= (letters v) (letters n))))) given))]
            {:predicate p :value n :reason :no-name})
          (when lost
            (for [[kind v f] given
                  :when (and (phrase? kind v) (not (lost f))
                             ;; a formula that says there is none, and a name its function is taken from
                             (not (re-find #"(?iu)^[\[(\s]*(?:s\.?\s?[lnd]\.?\b|n\.\s?p\.|sine |sans |lieu |place |publisher |[eé]diteur )|n(?:o|ot|on|icht) (?:identifi|ermittel)|^[^\p{L}]*$|distrib|diff|prod|vertrieb" v)))]
              {:predicate f :value v :reason :unidentified-undeclared}))))))))

(defn- untold-errors
  "What the Linked Art `output` does not give of the imprints of `record`, and no loss names
   (`lost`): the distribution a field is of (INTERMARC 260, UNIMARC 214, MARC 21 264, second
   indicator 2), as an activity; a name of a place of which it gives another form."
  [fmt record output lost]
  (when lost
    (let [nfc    #(java.text.Normalizer/normalize (str %) java.text.Normalizer$Form/NFC)
          nodes  (for [d (documents output) m (tree-seq coll? seq d) :when (map? m)] m)
          labels (places :linked-art output)
          exact  (into #{} (map (comp letters nfc)) labels)
          folded (into #{} (map (comp letters unaccented)) labels)]
      (distinct
       (for [l (fields record) :let [[ps as i2] (get-in imprints [fmt (:tag l)])] :when ps
             e (concat
                (when (and i2 (= "2" (str (:ind2 l))) (some (fn [[c v]] (and (as c) (seq (letters v)))) (:subfields l))
                           (not-any? (fn [m] (and (= "Activity" (get m "type")) (some #(= "Distributing" (get % "_label")) (get m "classified_as")))) nodes)
                           (not (lost :crm/P16_used_specific_object)))
                  [{:predicate :crm/P16_used_specific_object :value (:tag l) :reason :distribution-undeclared}])
                (for [[c v] (:subfields l)
                      :when (and (ps c) (seq (letters v)) (not (exact (letters (nfc v)))) (folded (letters (unaccented v)))
                                 (not (lost (keyword (name fmt) (str "f" (:tag l) "_" c)))))]
                  {:predicate :crm/P190_has_symbolic_content :value (str v) :reason :name-undeclared}))]
         e)))))

(defn- publishers
  "The names MARC 21 or MODS `output` gives under the event of a publication."
  [to output]
  (case to
    :marc21 (for [e (elements (document output)) :when (and (= "264" (attribute e :tag)) (= "1" (attribute e :ind2))) [c v] (subfields e) :when (= "b" c)] v)
    :mods   (for [e (elements (document output)) :when (and (= "originInfo" (local e)) (= "publication" (attribute e :eventType))) k (:content e) :when (and (map? k) (= "publisher" (local k)))] (text k))
    nil))

(defn- name-errors
  "The phrases `output` gives as the name of someone who did something, and the
   distributors it gives as publishers, but those a field of `record` that says it is of a
   publication gives."
  [fmt record to output]
  (let [stated (into #{} (for [l (fields record) :let [[_ as i2] (get-in imprints [fmt (:tag l)])] :when (and i2 (= i2 (str (:ind2 l)))) [c v] (:subfields l) :when (as c)] (letters v)))
        stated (comp stated letters)]
    (distinct
     (concat (for [n (actors to output) :when (re-matches phrase n)] {:predicate :crm/P14_carried_out_by :value n :reason :no-name})
             (for [n (places to output) :when (re-find #"\s:\s|\b(?:1\d|20)\d\d\b" n)] {:predicate :crm/P7_took_place_at :value n :reason :no-name})
             (for [n (publishers to output) :when (and (re-matches distributes n) (not (stated n)))] {:predicate :canon/statement-part :value n :reason :distributor})))))

;; --- the sign a value ends with -----------------------------------------------------

(defn- strings
  "Every text `output` gives."
  [to output]
  (case to
    (:dc :mods :marc21) (map text (elements (document output)))
    :linked-art         (for [d (documents output) m (tree-seq coll? seq d) :when (map? m) k ["content" "_label"] :let [v (get m k)] :when (string? v)] v)
    :ntriples           (for [[_ v] (re-seq #" \"((?:[^\"\\]|\\.)*)\"(?:@\S+|\^\^\S+)? \.(?=\n|$)" output)] (str/replace v #"\\(.)" "$1"))
    nil))

(defn- sign-errors
  "The titles of `record` that end with a sign of their own (`Dokeo +`, `C #`) that
   `output` gives without it, and nowhere with it."
  [record to output]
  (let [flat  (fn [s] (str/replace (str s) #"\s+" ""))
        whole (distinct (for [l (fields record) :when (re-matches #"[1245]\d\d" (str (:tag l))) [c v] (:subfields l)
                              :when (and (re-matches #"[abti]" c) (re-find #"[\p{L}\p{N}]\s*[+#]+\s*$" (str v)) (not (re-matches #"3\d\d|280|215|300" (str (:tag l)))))]
                          v))]
    (when (seq whole)
      (let [out (delay (distinct (map flat (strings to output))))]
        (for [v whole :let [f (flat v) bare (str/replace f #"[+#]+$" "")]
              :when (and (some #(or (= % bare) (re-find (re-pattern (str "(?<![\\p{L}\\p{N}])" (java.util.regex.Pattern/quote bare) "[:;./=,]")) %)) @out)
                         (not-any? #(str/includes? % f) @out))]
          {:predicate :canon/statement-part :value v :reason :sign-dropped})))))

(defn- abbreviation-errors
  "The dates of somebody that end with an abbreviation in `record` (`0427-0348 av. J.-C.`) and that
   `output` gives without its full stop, and nowhere with it."
  [fmt record to output]
  (let [codes ({:unimarc #{"f"} :intermarc #{"d"}} fmt)
        ds    (distinct (for [l (fields record) :when (re-matches #"[167]\d\d" (:tag l)) [c v] (:subfields l)
                              :when (and (codes c) v (re-find #"\d.*\p{Lu}\.\s*$" v))] (str/trim v)))]
    (when (seq ds)
      (let [ss (strings to output)]
        (for [d ds :let [cut (subs d 0 (dec (count d)))]
              s ss :when (re-find (re-pattern (str (java.util.regex.Pattern/quote cut) "(?!\\.)")) s)]
          {:predicate :canon/date :value s :reason :cut-abbreviation})))))

(defn- era-errors
  "The years of INTERMARC `record` that its 008 codes as before our era (a minus sign at 7
   or 12) and that `output` gives without a sign, as years of ours."
  [record to output]
  (when-let [[_ a b] (some (fn [{l :locator}] (when (= "008" (:tag l)) (re-find #"^.{7}(?=-|.{5}-).(\d{4}).(\d{4})" (str (:value l))))) (:fragments record))]
    (let [said (into #{} (for [l (fields record) [_ v] (:subfields l)] (str/trim (str v))))
          forms (remove said [a b (str a "-") (str a "-" b)])]
      (distinct
       (for [s (concat (strings to output) (when (= :marc21 to) (for [e (elements (document output)) :when (= "008" (attribute e :tag))] (subs (str (text e) "               ") 7 11))))
             :when (some #{s} forms)]
         {:predicate :canon/date :value s :reason :before-our-era})))))

(defn- bracket-errors
  "The transcribed titles of `record` that a graph or Linked Art gives in brackets,
   which say that the cataloguer made them."
  [record to output]
  (when (#{:ntriples :linked-art} to)
    (let [own (into #{} (for [l (fields record) :when (#{"200" "245"} (:tag l)) [c v] (:subfields l) :when (and (= "a" c) (not (str/includes? (str v) "[")))] (letters v)))]
      (distinct (for [t (title-texts to output) :when (and (re-matches #"(?s)\[[^\[\]]*\].*" t) (own (letters (re-find #"^\[[^\]]*\]" t))))]
                  {:predicate :canon/title :value t :reason :supplied-title})))))

(defn- times [s part] (count (re-seq (re-pattern (java.util.regex.Pattern/quote part)) s)))

(defn- repetition-errors
  "What `output` says more often in one value than the note of `record` it is read from."
  [record to output]
  (let [notes (for [l (fields record) :when (and (re-matches #"3\d\d" (str (:tag l))) (< 1 (count (:subfields l))))]
                (map (comp letters second) (:subfields l)))]
    (when (seq notes)
      (let [out (delay (map letters (strings to output)))]
        (distinct
         (for [n notes :let [whole (str/join n) lead (first n)] part (distinct n) :when (< 9 (count part))
               :let [said (times whole part)] o @out
               :when (and (str/includes? o lead) (< said (times o part)) (< (count o) (* 2 (count whole))))]
           {:predicate :canon/note :value part :reason :said-twice}))))))

(defn- heading-errors
  "The headings of the INTERMARC `record` `output` gives without a part of them."
  [fmt record to output]
  (when (= :intermarc fmt)
    (let [cut (for [l (fields record) :when (re-matches #"60[678]|6[12][0-9]|649" (str (:tag l)))
                    :let [part (fn [cs] (for [[c v] (:subfields l) :when (and (cs c) (not (str/starts-with? (str v) "+*")) (not (str/starts-with? (str v) ":")))] (letters v)))
                          head (str/join (part #{"a"}))
                          ;; `$yy` says where the place of a `$y` is, and is none of a heading with none
                          place? (some #(= "y" (first %)) (:subfields l))
                          more (remove str/blank? (part (cond-> #{"b" "x" "y" "g"} place? (conj "yy"))))]
                    :when (and (seq more) (not (str/blank? head)))]
                [head more])]
      (when (seq cut)
        (let [out (delay (map letters (strings to output)))]
          (distinct
           (for [[head more] cut :when (some #(str/starts-with? % head) @out) m more
                 :when (not-any? #(and (str/starts-with? % head) (str/includes? % m)) @out)]
             {:predicate :canon/subject :value (str head " " m) :reason :heading-cut})))))))

(defn- address-errors
  "An 856 `$u`, or the `url` of a MODS location, that is no URI."
  [to output]
  (for [e (when (#{:marc21 :mods} to) (elements (document output)))
        v (case to
            :marc21 (when (= "856" (attribute e :tag)) (for [s (:content e) :when (and (map? s) (= "u" (attribute s :code)))] (str/join (filter string? (:content s)))))
            :mods   (when (= "url" (name (:tag e))) [(str/join (filter string? (:content e)))]))
        :when (not (re-find #"^[A-Za-z][A-Za-z0-9+.\-]*:\S" (str/trim v)))]
    {:predicate :canon/digital-object :value v :reason :no-address}))

(defn errors
  "The errors (see the ns doc) of the `output` of `record` to `to`, whose losses name the fields
   `lost` (nil: not judged): of a record of the BnF's formats, and the imprints of a MARC 21 one."
  [to record output lost]
  (when-let [fmt (source-format record)]
    (when-not (str/blank? output)
      (concat
       (imprint-errors fmt record to output lost)
       (when (= :linked-art to) (untold-errors fmt record output lost))
       (when-not (= :marc21 fmt)
         (concat (title-errors fmt record to output)
                 (number-errors fmt record to output)
                 (when (= :dc to) (wrong-number-errors fmt record output))
                 (name-errors fmt record to output)
                 (address-errors to output)
                 (abbreviation-errors fmt record to output)
                 (when (= :intermarc fmt) (era-errors record to output))
                 (bracket-errors record to output)
                 (repetition-errors record to output)
                 (heading-errors fmt record to output)
                 (sign-errors record to output)))))))
