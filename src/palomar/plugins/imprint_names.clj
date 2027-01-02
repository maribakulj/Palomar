(ns palomar.plugins.imprint-names
  "Whether what an imprint transcribes for a place, a publisher or a printer is a
   plain name (ADR 0295). A cataloguer transcribes what the resource says: a name
   (`Paris`, `Gallimard`), or a phrase that holds one (`impr. en Espagne`, `Lyon chez
   Brunet`, `For the author`). A phrase is the name of no place and of no one, and
   what would tell each phrase of each language is a list with no end. So a text is a
   name only when it has the shape of one: words that begin with a capital, joined by
   the few particles names hold, and, of a body, the words in lower case known to be of
   such names (`vocab/iso/imprint-words.edn`). Anything else is taken for a phrase, and a
   name in a script or a language these words do not tell is too: it is transcribed, and
   what identifies nobody is declared (`unidentified`)."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.text :as text]))

(def ^:private lists
  (delay (edn/read-string (slurp (io/resource "palomar/vocab/iso/imprint-words.edn")))))

(defn- listed? [k w] (contains? (get @lists k) w))

(def ^:private countries
  "The names of countries in French (`vocab/iso/name-forms.edn`), which qualify a place."
  (delay (:names (edn/read-string (slurp (io/resource "palomar/vocab/iso/name-forms.edn"))))))

(defn- plain
  "`s` in lower case, without accents or marks, each run of other signs one space."
  [s]
  (-> (java.text.Normalizer/normalize (str s) java.text.Normalizer$Form/NFD)
      (str/replace #"\p{M}+" "") text/lower (str/replace "œ" "oe") (str/replace "æ" "ae")
      (str/replace #"[^\p{L}\p{N}]+" " ") str/trim))

(def ^:private act
  "A word that says what was done and not who did it: a participle, a verb or the noun of
   a printing, a sale, a publication, in the languages of the corpora."
  (re-pattern (str "(?:re)?(?:imprim(?!eries?$)\\w*|impress(?:a|i|o|um|us|it|e|ion|ions)?|impres[ao]|printed|printing|print|gedruckt\\w*|\\w*drucke?|stich|achev\\w*|tir(?:e|ee|es|age)|"
                   "publi(?:e|ee|es|ees|shed|cado|cada|cato|cata|que par)?|pub|edit(?:e|ee|es|ees|ed|ado|ada|ato|ata)|stampat[aoie]|estampad[oa]s?|tryckt|trykt|drukowan\\w*|wydruk\\w*|wydan\\w*|nap?ecat\\w*|ed par|hrsg|herausgegeben|verlegt\\w*|verl|"
                   "distrib(?:\\w*)|diffus(?:e|ee|es|ees|ed|ion|or)|diff|vertrieb\\w*|auslieferung|vend(?:u|ue|us|ues|ido|uto|ent)|vente|sold|sale|verkauf\\w*|"
                   "fai(?:t|te|ts|tes)|fabriqu\\w*|fabricat\\w*|made|manufactur\\w*|hergestellt|produced|producido|prodotto|produit|produits|realise\\w*|execut\\w*|grave|gravee|engraved|"
                   "compile\\w*|compose\\w*|written|ecrit|lith|excud\\w*|typ|tip|cop|copyright|depos\\w*|depot|trouve|trouvent|finist|finit|"
                   "auteurs?|autheurs?|authors?|autor|autori|verfasser|artistes?|artists?|heritiers|libraires? de)")))

(def ^:private opening-only
  "The words of `act` that are of a firm's name when they do not open it: `Hachette
   Diffusion`, `Edinburgh Printing`, `Syndicat des auteurs`."
  #"(?:distribution|distributions|distributeurs?|distributors?|distributing|diffusion|diffusor|printing|impression|impressions|auteurs?|authors?|artistes?|artists?|heritiers|compositeurs?|vente|dépôts|depots?)")

(defn- words
  "`[[word plain capital?] ..]` of `s`: split at spaces and hyphens, an elided article
   (`l'`, `d'`) a word of its own."
  [s]
  (for [w (re-seq #"[\p{L}\p{M}\p{N}\p{Lm}\p{Sk}ʹʺ]+(?:['’ʼʻʿʾ˗·][\p{L}\p{M}\p{N}]+)*['’]?" (str/replace s #"(?iu)\b([ld]|dell|all|nell)['’](?=\p{L})" "$1' "))
        :let [p (plain w)] :when (seq p)]
    [w p (boolean (re-find #"[\p{Lu}\p{Lt}]" w))]))

(defn- clear?
  "Whether `s` holds nothing that no name holds: a figure, a sign that sets a part
   apart, a doubt, an omission; and is written in letters that have capitals."
  [s]
  (and (not (re-find #"[\p{N};:=?@#*_/\\|<>()\[\]{}…°+]|\.\.|\s-\s|\bi\.\s?e\." s))
       (not (re-find #"\p{Lo}" (str/replace s #"[ʹʺʻʼʾʿˈªº]" "")))
       (boolean (re-find #"[\p{Lu}\p{Lt}]" s))))

(defn- acts? [i p] (and (re-matches act p) (or (zero? i) (not (re-matches opening-only p)))))

(defn- joined?
  "Whether the word at `i` of `ws`, one that joins, stands between two others."
  [ws i]
  (and (pos? i) (< i (dec (count ws)))))

(defn- place-words?
  "Whether `s`, with no qualifier, is the shape of the name of a place: each word with a
   capital, but what joins two (`Aix-en-Provence`, `Rothenburg ob der Tauber`), and none that
   is of a publisher or opens a phrase. `en`, `in` and `à` join only between hyphens: `Imprimé
   en Chine` has the shape of a town's name too."
  [s]
  (let [ws      (vec (words s))
        ;; `en` of `Aix-en-Provence`
        hyphen  (into #{} (map plain) (mapcat #(re-seq #"(?<=-)\p{Ll}+(?=-)" %) [s (str/replace s #"(?<=-)[ld]['’]" "")]))
        ;; abbreviated, only a saint, a mount and the like
        dotted  (map plain (re-seq #"[\p{L}\p{M}]+(?=\.)" s))]
    (and (clear? s) (seq ws)
         ;; `In's Graven-Hage`
         (not (re-find #"(?iu)^(?:in|t?ot)['’]" s))
         (not (str/includes? s "\"")) (not (str/includes? s ","))
         (every? #{"st" "ste" "s" "mt" "ft" "sta" "sto" "sao" "pt" "bad"} dotted)
         (nth (first ws) 2)
         (every? true?
                 (map-indexed
                  (fn [i [_ p cap?]]
                    (and (or (not (listed? :no-place p)) (and (pos? i) (contains? hyphen (second (ws (dec i))))))
                         (not (re-matches act p))
                         (if cap?
                           (or (not (listed? :relations p)) (and (pos? i) (contains? hyphen p)))
                           (and (or (joined? ws i) (listed? :place-common p)) (pos? i)
                                (or (contains? hyphen p)
                                    (and (not (#{"et" "und" "and" "e" "y" "i" "og" "och"} p))
                                         (or (listed? :joints p) (listed? :place-joints p) (listed? :place-common p))))))))
                  ws)))))

(defn- qualifier? [s] (let [p (plain s) q (str/replace p #"(?<=\b\w) (?=\w\b)" "")]
                        (boolean (and (not (str/includes? (str s) "?")) (some #(or (listed? :qualifiers %) (contains? @countries %)) [p q])))))

(defn place?
  "Whether `s`, clean, is certainly the name of a place: its words (`place-words?`), with
   nothing after a comma or in parentheses but the country or the state it is in
   (`Cambridge, Mass.`, `Bruges (Belgique)`)."
  [s]
  (let [[_ in-parens] (re-find #"\(([^()]*)\)\s*$" (str s))
        [head & quals] (str/split (str/replace (str s) #"\s*\(([^()]*)\)\s*$" "") #"\s*,\s*")]
    (boolean (and head (place-words? head)
                  (every? qualifier? quals) (not-any? #(listed? :towns-too (plain %)) quals)
                  (every? qualifier? (when in-parens (if (qualifier? in-parens) [in-parens] (str/split in-parens #"\s*,\s*"))))))))

(defn agent?
  "Whether `s`, clean, is certainly the name of a publisher, a printer or a distributor: its
   words have a capital, or join two others, or, in the name of a body or a firm, are
   known to be of such names (`Presses universitaires de France`, `Hachette livre`). None
   says what was done, for whom or where (`act`, `:relations`); a purpose only in a body's
   name (`Centre for Policy Studies`)."
  [s]
  (let [s     (str/replace (str s) #"(?iu),\s*(?=(?:inc|ltd|ltda|llc|gmbh|s\.?\s?a|sarl|corp)\.?$)" " ")
        s     (str/replace s #"(?<=\p{Lu})\d(?![\p{L}\p{N}])" "") ; `TF1`, `M6`
        ;; the town or the country of a firm, and its service there
        [_ name in-parens] (re-matches #"(.*?)\s*\(([^()]*)\)" s)
        [town & units] (some-> in-parens (str/split #"\.\s+(?=\p{Lu}\p{L}{3})"))
        s     (if (and name (place? town) (every? agent? units)) name s)
        ws    (vec (words s))
        start (if (and (next ws) (#{"l" "le" "la" "les" "the" "der" "die" "das" "el" "los" "las" "il"} (second (first ws)))) 1 0)
        body? (and (seq ws) (listed? :bodies (second (ws start))))]
    (boolean
     (and (clear? s) (seq ws) (not (str/includes? s ",")) (not (re-find #"&\s*$" s))
          (some (fn [[_ p cap?]] (and cap? (not (listed? :joints p)))) ws)
          (or body? (nth (ws start) 2))
          (every? true?
                  (map-indexed
                   (fn [i [w p cap?]]
                     (let [i (- i start)]
                       (cond
                         (neg? i)                 true
                         (acts? i p)              false
                         ;; an initial: `A. Colin`
                         (re-matches #"\p{Lu}" w) true
                         (listed? :purposes p)    (and body? (pos? i) (joined? ws (+ i start)))
                         ;; what a body studies, and where: `Society for History in the Federal Government`
                         (and body? (= "in" p) (joined? ws (+ i start))
                              (some #(listed? :purposes (second %)) (subvec ws 0 (+ i start)))) true
                         (listed? :relations p)   false
                         cap?                     true
                         (listed? :joints p)      (joined? ws (+ i start))
                         :else                    (or (and (zero? i) body?) (listed? :common p) (listed? :bodies p)))))
                   ws))))))
