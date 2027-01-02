(ns palomar.plugins.imprint-names
  "Whether what an imprint transcribes for a place, a publisher or a printer is a
   plain name (ADR 0295, 0315). ISBD gives each its own subfield, so what stands there is a
   name unless something says that it is a phrase (`impr. en Espagne`, `Lyon chez
   Brunet`, `For the author`): a word that says what was done, for whom or where, a sign that
   sets a part apart, a street, a year, somebody who is not named. Those words are listed
   for each language met (`act`, `vocab/iso/imprint-words.edn`), and, for the scripts with no
   capitals, in `unlettered-phrase`. A word in lower case is no evidence by itself: `Iwanami
   shoten`, `Droit de cité`, `Hà nội` are names. What is taken for a phrase is transcribed,
   and what identifies nobody is declared (`unidentified`)."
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
                   "publi(?:e|ee|es|ees|shed|cado|cada|cato|cata|que par)?|pub|edit(?:e|ee|es|ees|ed|ado|ada|ato|ata)|stampat[aoie]|estampad[oa]s?|tryckt|trykt|drukowan\\w*|wydruk\\w*|wydan\\w*|nap?ecat\\w*|ed par|hrsg|herausgegeben|verlegt\\w*|"
                   "distrib(?:\\w*)|diffus(?:e|ee|es|ees|ed|ion|or)|diff|vertrieb\\w*|auslieferung|vend(?:u|ue|us|ues|ido|uto|ent)|vente|sold|sale|verkauf\\w*|"
                   "fai(?:t|te|ts|tes)|fabriqu\\w*|fabricat\\w*|made|manufactur\\w*|hergestellt|produced|producido|prodotto|produit|produits|realise\\w*|execut\\w*|grave|gravee|engraved|"
                   "compile\\w*|compose\\w*|written|ecrit|lith|excud\\w*|typ|tip|cop|copyright|depos\\w*|trouve|trouvent|finist|finit|"
                   "vydava\\w*|opracowan\\w*|copied|copies|copublished|copublie\\w*|released|available|suivant|moull?e?t|excu|naladem|naładem|nakladom|nedatlovan\\w*|печатн[ѣея]|напечатан\\w*|печатан\\w*|продается|издано|ipr|gedr|stamp|vendesi|vendibile|"
                   "imprimeurs? d.*|printers? to|heredi|haeredes|haeredum|heredes|herederos|erben|erfgen\\w*|"
                   "conto|cura|auteurs?|autheurs?|authors?|autor|autori|verfasser|artistes?|artists?|heritiers|libraires? de)")))

(def ^:private opening-only
  "The words of `act` that are of a firm's name when they do not open it: `Hachette
   Diffusion`, `Edinburgh Printing`, `Syndicat des auteurs`."
  #"(?:pub|publ|(?:re)?print|stamp|erben|impr|imp|distribution|distributions|distributeurs?|distributors?|distributing|diffusion|diffusor|printing|impression|impressions|auteurs?|authors?|artistes?|artists?|heritiers|compositeurs?|vente)")

(defn- words
  "`[[word plain capital?] ..]` of `s`: split at spaces and hyphens, an elided article
   (`l'`, `d'`) a word of its own."
  [s]
  (for [w (re-seq #"[\p{L}\p{M}\p{N}\p{Lm}\p{Sk}ʹʺ]+(?:['’ʼʻʿʾ˗·][\p{L}\p{M}\p{N}]+)*['’]?" (str/replace s #"(?iu)\b([ld]|dell|all|nell)['’](?=\p{L})" "$1' "))
        :let [p (plain w)] :when (seq p)]
    [w p (boolean (re-find #"[\p{Lu}\p{Lt}]" w))]))

(def ^:private unlettered-phrase
  "What says, in a script with no capitals, that a text is no name: who is not known, the
   author, the printing, the sale or the distribution, and not a printing house or a
   publisher (`出版社`, `הוצאת עם עובד`, `دار الآداب`)."
  #"不詳|不详|不明|未詳|著者|作者|自印|自刊|[刻梓印]$|印行|刊行$|發行$|发行$|発行$|発売|經銷|经销|總經售|藏[板版]$|蔵[板版]$|저자|발행$|판매|^(?:ה?מחבר|המחברת|בהוצאת|נדפס|הודפס|בדפוס)(?:\s|$)|הוצאת ה?מחבר|הפצה|^(?:طبع|طبعة|يطلب|توزيع|المؤلف|المؤلّف|نشره|على)(?:\s|$)|على نفقة|توزيع|^ناشر$|^(?:वितरक|मुद्रक|लेखक|विक्रेता)(?:\s|$)")

(def ^:private unlettered-romanized
  "The same in Chinese written in Latin letters: `Ke shu zhe bu xiang`, `Xin hua shu dian
   jing xiao`, `Wan wei shan tang cang ban`."
  #"(?iu)(?:bu xiang|jing xiao|cang ban|fa xing|zi yin|zi kan)$")

(defn- clear?
  "Whether `s` holds nothing that no name holds: a sign that sets a part apart, a doubt,
   an omission, a year or a postal code, and words of a phrase in a script with no capitals."
  [s]
  (and (boolean (re-find #"\p{L}" s))
       (not (re-find #"[;:=?@#*_/\\|<>()\[\]{}…°،；：、，。？]|\.\.|\s[-–—]\s|\bi\.\s?e\.|\p{N}{4}|\p{L}{2,}\.\p{Ll}{2,}$|(?iu:\bwww\.)" s))
       (not (re-find unlettered-phrase s))
       (not (re-find unlettered-romanized s))))

(defn- uncased? [w] (boolean (re-find #"\p{Lo}" (str/replace w #"[ʹʺʻʼʾʿˈªº]" ""))))

(defn- acts? [i p] (and (re-matches act p) (or (zero? i) (not (re-matches opening-only p)))))

(defn- joined?
  "Whether the word at `i` of `ws`, one that joins, stands between two others."
  [ws i]
  (and (pos? i) (< i (dec (count ws)))))

(defn- next-plain
  "Whether the word after the one at `i` of `ws`, its articles aside, is in lower case: `à
   distance`, `dans le fer`, and not `à Paris`, `with the Commonwealth Institute`."
  [ws i]
  (let [[_ _ cap?] (first (drop-while (fn [[_ p]] (#{"l" "le" "la" "les" "the" "der" "die" "das" "den" "dem" "el" "los" "las" "il" "lo" "gli"} p)) (subvec ws (inc i))))]
    (false? cap?)))

(def ^:private unknown-place
  "What says of a place that it is not known, with the full stops it has: `S. l`."
  #"(?iu)^(?:s\.?\s?l|n\.\s?p)\.?$")

(defn- place-words?
  "Whether `s`, with no qualifier, may be the name of a place: it opens with a capital, or is
   of a script with none, and none of its words is of a publisher, opens a phrase, or joins
   two towns. `en`, `in` and `à` join only between hyphens: `Imprimé en Chine` has the shape
   of a town's name too."
  [s]
  (let [ws      (vec (words s))
        ;; `en` of `Aix-en-Provence`
        hyphen  (into #{} (map plain) (mapcat #(re-seq #"(?<=-)\p{Ll}+(?=-)" %) [s (str/replace s #"(?<=-)[ld]['’]" "")]))
        ;; abbreviated, only a saint, a mount and the like
        dotted  (map plain (re-seq #"[\p{L}\p{M}]+(?=\.)" s))]
    (and (clear? s) (seq ws)
         (not (re-find unknown-place s))
         ;; `In's Graven-Hage`
         (not (re-find #"(?iu)^(?:in|t?ot)['’]" s))
         (not (re-find #"[\p{N}\",+&]" s))
         (every? #{"st" "ste" "s" "mt" "ft" "sta" "sto" "sao" "pt" "bad" "tp"} dotted)
         (or (nth (first ws) 2) (uncased? s)
             ;; `al-Kuwayt`, `'t Goy`
             (and (#{"al" "t" "s"} (second (first ws))) (next ws) (nth (ws 1) 2)))
         (every? true?
                 (map-indexed
                  (fn [i [_ p cap?]]
                    (let [between? (and (pos? i) (contains? hyphen p))]
                      (and (or (not (listed? :no-place p)) (and (pos? i) (contains? hyphen (second (ws (dec i)))))
                               ;; `College Station`, `University Park`
                               (and (zero? i) (#{"college" "university"} p) (#{"station" "park" "city" "heights" "place"} (second (get ws 1)))))
                           (not (re-matches act p))
                           (or between? (not (#{"et" "und" "and" "e" "y" "og" "och" "ja" "и"} p)))
                           (or between? (not (listed? :relations p)) (and (= "bei" p) (joined? ws i)) (and (#{"on" "im" "am" "u"} p) (joined? ws i))
                               ;; `Qui Nhon`; `Bei jing`
                               (and cap? (#{"qui" "ho" "no" "to"} p) (some? (next ws)))
                               (and (= "bei" p) (= i (dec (count ws)))) (and cap? (= "bei" p) (false? (nth (get ws 1) 2 nil)))))))
                  ws)))))

(defn- qualifier? [s] (let [p (plain s) q (str/replace p #"(?<=\b\w) (?=\w\b)" "")]
                        (boolean (and (not (str/includes? (str s) "?")) (some #(or (listed? :qualifiers %) (contains? @countries %)) [p q])))))

(defn place?
  "Whether `s`, clean, is the name of a place: its words (`place-words?`), with
   nothing after a comma or in parentheses but the country, the state or the department it is
   in (`Cambridge, Mass.`, `Bruges (Belgique)`), or after a stroke the river (`Frankfurt/Main`)."
  [s]
  (let [s (-> (str s)
              (str/replace #"/(?:Main|Saar|Oder|Saale|Donau)$|\s(?:a|i)\.\s?(?:d\.\s?)?\p{Lu}\p{Ll}{0,3}\.?$" "")
              ;; the number of a French department: `59-Roubaix`
              (str/replace #"^(?:\d\d|9[78]\d)-(?=\p{Lu})" "")
              ;; `K. Polis`
              (str/replace #"^\p{Lu}\. (?=\p{Lu}[\p{Ll}\p{M}]{3,}$)" "")
              (str/replace #"(?<=\p{Ll}{4})\.$" "")
              ;; the town of a state of its name
              (str/replace #"^(New York|Washington|Québec|Luxembourg|Mexico), \1$" "$1"))
        [_ in-parens] (re-find #"\(([^()]*)\)\s*$" s)
        [head & quals] (str/split (str/replace s #"\s*\(([^()]*)\)\s*$" "") #"\s*,\s*")]
    (boolean (and head (place-words? head)
                  (every? qualifier? quals) (not-any? #(listed? :towns-too (plain %)) quals)
                  (every? qualifier? (when in-parens (if (qualifier? in-parens) [in-parens] (str/split in-parens #"\s*,\s*"))))))))

(declare agent? unit?)

(def ^:private articles #{"l" "le" "la" "les" "the" "der" "die" "das" "el" "los" "las" "il" "gli" "al" "an"})

(def ^:private printing-house
  "The words of `:bodies` that do something for somebody else: `Cambridge University Press for
   the Royal Society` is no body of a purpose, as `Institute for Development` is."
  #{"press" "presses" "presse" "impr" "imprimerie" "imprenta" "librairie" "libr" "library" "publications" "edition" "editions" "ed"})

(defn- of-purpose?
  "Whether the preposition at `i` of `ws` says what a body is for."
  [ws i]
  (let [before (map second (subvec ws 0 i))
        body   (last (filter #(or (listed? :bodies %) (re-find #"(?:anstalt|institut|verband|zentrum|gesellschaft|amt|stelle|akademie|verein|bund|universitat|hochschule)$" %)) before))]
    (and (joined? ws i) (some? body) (not (printing-house body)))))

(defn- partners?
  "Whether `s` is the style of partners: `Farrar, Straus and Giroux`, `Ward, Lock & Co.`."
  [s]
  (boolean (re-matches #"(?u)\p{Lu}[\p{L}.'’-]*(?: \p{Lu}[\p{L}.'’-]*)?(?:, \p{Lu}[\p{L}.'’-]*(?: \p{Lu}[\p{L}.'’-]*)?)*(?:,? (?:&|and|et|und|y|e) (?:\p{Lu}[\p{L}.'’-]*|co\.?|company|cie\.?|sons?|fils)(?: (?:\p{Lu}[\p{L}.'’-]*|group|limited|company|inc\.?))*)" s)))

(defn- unit?
  "Whether `s` is a part of a body: `Département d'archéologie`, `Service géographique`."
  [s]
  (boolean (re-find #"(?iu)^(?:d[eé]p(?:t|artement|artment)\b|departamento|direction|service|servicio|section|sektion|abteilung|commission|center|centre|centro|institute?|instituto|school|[eé]cole|facult[eé]|faculty|facultad|unit[eé]?|union|syndicat|association|f[eé]d[eé]ration|institut|comit[eé]|conseil|group|groupe|university|universit[eé]|master|p[oô]le|savez|compagnie|r[eé]serve|division|office|bureau|biblioth[eè]que|laboratoire)" s)))

(def ^:private forename
  "A forename, with the others that follow it, or its initials, and what is said of the one of
   that name (`Louis-François-Gabriel`, `C.H.`, `Simon de`, `Jean, I`)."
  #"(?u)(?:\p{Lu}(?:[. ]+\p{Lu})*\.?|(\p{Lu}[\p{Ll}\p{M}]+)(?:[ -]\p{Lu}[\p{Ll}\p{M}]+)*(?: de)?(?:, (?:I|II|III))?)")

(defn- in-order
  "The name of a person `s` gives with the family name first, in its order: `Philipp Reclam`
   of `Reclam, Philipp`, `O Harrassowitz` of `Harrassowitz, O`. The forename is one
   (`:forenames`), or initials; `s` itself when it is none."
  [s]
  (or (when-let [[_ family rest*] (re-matches #"(?u)((?:(?:La|Le|Du|Des|De|Van|Von) )?\p{Lu}[\p{L}\p{M}'’-]+), (.+)" s)]
        (when-let [[_ given] (re-matches forename rest*)]
          (when (or (nil? given) (listed? :forenames (plain given)))
            (str (str/replace rest* #",.*" "") " " family))))
      s))

(defn- body?
  "Whether `s` holds a word of the name of a body."
  [s]
  (boolean (some #(listed? :bodies (second %)) (words s))))

(def ^:private acronym #"(?u)(?=\S*\p{Lu}\S*\p{Lu})[\p{L}\p{N}-]{2,12}")

(defn- spelled
  "`s` as its name is read: the legal form, the signs and the abbreviations of a firm's style
   (`Key Publishing s.r.o.`, `Kümmerly + Frey`, `Königshausen u. Neumann`, `CBS/FOX`), the
   town, the country, the service and the acronym after it in parentheses (`CBS (Europe)`), and
   the acronym it explains (`BoD - Books on Demand`) set aside."
  [s]
  (let [s (-> (str s)
              (str/replace #"(?iu),\s*(?=(?:inc|ltd|ltda|llc|limited|gmbh|s\.?\s?a|sarl|corp)\.?$)" " ")
              (str/replace #"(?iu)(?<=\p{L}),?\s+(?:s\.\s?r\.\s?o\.?|a\.\s?s\.?|e\.\s?v\.?)$" "")
              (str/replace #",(?=[\"”»]$)" "")
              (str/replace #"(?<=\b[CV])\.(?=ie\b|ve\b)" "")
              (str/replace #"(?<=\p{L})\s?\+(?=\s?\p{L}|$)" " & ")
              (str/replace #"(?<=\p{L}) u\. (?=\p{Lu})" " & ")
              (str/replace #"(?<=\p{L}[.]?)/(?=\p{Lu})" " ")
              (str/replace #"(?iu)изд-во" "издательство")
              (str/replace #"(?<=\p{L}) im\. (?=\p{Lu})" " imienia ")
              ;; the address of a site is its name
              (str/replace #"^\p{L}[\p{L}\p{N}-]+\.\p{Ll}{2,5}$" "Site")
              (str/replace #"\s*\((?:Private|[\p{Lu}.]{2,})\)" ""))
        s (if (re-find #"(?iu)^canal\s*&\s*$" s) "Canal" s)
        [_ short full] (re-matches #"(\S+)(?: [-–—] |, )(.+)" s)
        s (if (and short (re-matches acronym short)) full s)
        [_ name in-parens] (re-matches #"(.*?)\s*\(([^()]*)\)" s)
        [town & units] (some-> in-parens (str/split #"\.\s+(?=\p{Lu}\p{L}{3})|, "))]
    (if (and name (or (place? town) (unit? town)) (every? #(or (place? %) (agent? %)) units)) name s)))

(defn agent?
  "Whether `s`, clean, is the name of a publisher, a printer or a distributor: nothing in it
   says that it is a phrase. None of its words says what was done or for whom (`act`,
   `:relations`); `à`, `dans`, `in` and the like only before a word in lower case (`à distance`,
   `le Clou dans le fer`), and a purpose only in a body's name (`Centre for Policy Studies`). A
   comma only between partners, and before a part of a body."
  [s]
  (let [s     (in-order (spelled s))
        ws    (vec (words s))
        start (if (and (next ws) (articles (second (first ws)))) 1 0)
        [w1 p1 cap1?] (when (seq ws) (ws start))
        parts (str/split s #",\s*")]
    (boolean
     (and (clear? s) (seq ws) (not (re-find #"&\s*$|^&" s))
          (or (= 1 (count parts)) (partners? s)
              ;; a body and a part of it, in either order, or the state it is of
              (and (every? agent? parts)
                   (or (every? unit? (rest parts)) (and (unit? (first parts)) (every? body? (rest parts)))))
              (and (body? (first parts)) (every? qualifier? (rest parts)) (agent? (first parts))))
          ;; a number is of a name, and none is of a street
          (not (re-find #"\p{N}{3,}(?!$)" s)) (not (re-find #"(?iu)\p{N}.*\b(?:rue|quai|avenue|boulevard|place|box|street|st\.|stra(?:ss|ß)e|calle|via|road|rd\.)|^n[°o]\.?\s?\p{N}|^[\p{N}\s.]+$" s))
          (not (re-find #"(?iu)(?:^|\s)(?:eine? (?:imprint|verlag|unternehmen)|(?:in|en) (?:association|coop[eé]ration|collaboration|komm))\b" s))
          ;; what opens in lower case is an abbreviation of what was done, or what is left of a
          ;; line: `tip. di M. Ricci`, `a. M. Ravenstein`
          (or cap1? (uncased? w1) (re-matches #"\d{1,2}" w1) (re-find #"(?iu)^(?:libr|[eé]d|[eé]dit)\. \p{Lu}" s)
              (and (not (re-find #"^\S+\." (str w1))) (not (re-find (re-pattern (str "^(?:\\S+['’ ]\\s*)?" (java.util.regex.Pattern/quote w1) "\\.")) s))
                                        (< 1 (count p1))))
          ;; `de Gruyter`, and not `de l'Imprimerie de l'Amour`
          (not (re-find #"(?iu)^d(?:e l['’]|e la |u |es |ell['’])(?=imp|stam|off|typ|\p{Ll})" s))
          (every? true?
                  (map-indexed
                   (fn [i [w p cap?]]
                     (let [n (- i start)]
                       (cond
                         (neg? n)                 true
                         (acts? n p)              false
                         ;; an initial, an acronym: `A. Colin`, `AV Editions`, `SE-UNSA`; a word of
                         ;; another language with letters of its own: `văn`
                         (or (re-matches #"\p{Lu}" w) (and (re-matches #"\p{Lu}{2,5}" w) (or (re-find #"\p{Ll}" s) (re-matches #"[\p{Lu}-]+" s)))
                             (re-find #"[\u0103\u01A1\u01B0\u0111\u1EA0-\u1EF9]" (text/lower w))) true
                         ;; `Source d'or`; `No Format`, `Ve Bouchard-Huzard`
                         (and (= "or" p) (pos? n) (= "d" (second (ws (dec i))))) true
                         (and (#{"no" "ve"} p) cap? (zero? n) (some? (next ws))) true
                         (and (listed? :purposes p) (not cap?)) (and (pos? n) (of-purpose? ws i))
                         (and cap? (pos? n) (listed? :articles-too p)) true
                         (listed? :loose p)       (or (and (pos? n) (joined? ws i) (next-plain ws i))
                                                      ;; `Society for History in the Federal Government`
                                                      (and (= "in" p) (joined? ws i) (some #(listed? :purposes (second %)) (subvec ws 0 i)))
                                                      ;; `Bund Naturschutz in Bayern`, `Universität zu Berlin`
                                                      (and (#{"in" "on" "zu" "a" "en"} p) (of-purpose? ws i)))
                         (listed? :relations p)   false
                         (and (not cap?) (listed? :joints p)) (or (joined? ws i) (and (zero? n) (next ws) (nth (ws (inc i)) 2)))
                         :else                    true)))
                   ws))))))
