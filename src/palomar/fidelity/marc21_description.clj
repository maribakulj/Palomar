(ns palomar.fidelity.marc21-description
  "What MARC 21 Bibliographic says of the descriptive and coded fields a
   ledger names (ADR 0197): 008, 020 to 044, 245 to 264, 300, 362, 490 and
   880. The tables here are written from the format's definitions and from
   ISBD's prescribed punctuation; they call neither the exporter nor
   Palomar's reader, so that a fault those two share is found.

   Three questions are asked of a document's fields:

   - does the subfield a part of a statement was written in mean what the part
     is (`part-ok?`): its area, its kind, its event, the mark that says a
     second title from another title information;
   - are the parts of one statement in one field, in their source's order
     (`in-order?`);
   - does the field say something no fact claims (`invented`): words between
     the parts, a coded position, an indicator."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [palomar.fidelity.wording :as wording]
            [palomar.plugins.events :as events]
            [palomar.plugins.statements :as statements]
            [palomar.text :as text]))

(def ^:private title-words #{:proper :further :other :parallel :other-author :remainder})

(def ^:private title-fields
  {:area :title
   :begins {"a" #{:proper} "n" #{:part-number} "p" #{:part-name} "b" title-words "c" #{:responsibility} "h" #{:medium}}
   :holds  {"n" title-words "p" title-words "b" title-words "c" (into title-words #{:responsibility :part-number :part-name})}})

(def ^:private link
  "A linking entry of MARC 21: what each subfield says of the related resource."
  {:area :related
   :begins {"t" #{:title} "n" #{:imprint :date :holder} "d" #{:date} "g" #{:number} "o" #{:reference} "x" #{:issn} "z" #{:isbn}}
   :holds {"t" #{:title :other} "n" #{:date :imprint}}})

(def ^:private named
  "Field, or `[field second-indicator]` -> which title of the resource, which
   related resource or which scheme of class mark it holds."
  {["246" "1"] #{:parallel} ["246" "4"] #{:cover} ["246" " "] #{:other :expanded :modernized :cataloguer :cartographic-series :form :collective} "247" #{:former}
   "222" #{:key} "210" #{:abbreviated} "243" #{:collective} "080" #{:udc} "082" #{:dewey} "084" #{nil} "500" #{:bnf} ["856" "1"] #{:reproduced-as}
   "770" #{:supplement} "772" #{:parent} "777" #{:issued-with} "775" #{:other-edition} "776" #{:other-medium} "767" #{:translated-as} "765" #{:translation-of}
   "774" #{:part :contained-title} ["787" " "] #{:other} ["787" "8"] #{:show :same-show :performed-work :reproduced-as :reproduction-of :reviewed}
   ["780" "0"] #{:continues} ["780" "1"] #{:continues-in-part} ["780" "2"] #{:supersedes} ["780" "3"] #{:supersedes-in-part} ["780" "4"] #{:merger-of}
   ["780" "5"] #{:absorbed} ["780" "6"] #{:absorbed-in-part} ["780" "7"] #{:separated-from}
   ["785" "0"] #{:continued-by} ["785" "1"] #{:continued-in-part-by} ["785" "2"] #{:superseded-by} ["785" "3"] #{:superseded-in-part-by}
   ["785" "4"] #{:absorbed-by} ["785" "5"] #{:absorbed-in-part-by} ["785" "6"] #{:split-into} ["785" "7"] #{:merged-to-form} ["785" "8"] #{:changed-back-to}})

(def ^:private introductions
  "What an `$i` that no source gives may say -> the source fields that say it."
  {"Document relatif au spectacle :" #{"440"} "Autre représentation du même spectacle :" #{"443" "448"} "Œuvre représentée :" #{"744" "745"}
   "Reproduit comme :" #{"325" "376" "456"} "Reproduction de :" #{"455"} "Document analysé :" #{"470"} "Titre de forme :" #{"143" "503" "743"} "Titre de regroupement :" #{"140" "501"}
   "Titre développé :" #{"750" "532"} "Titre en forme moderne :" #{"750" "518"} "Titre ajouté par le catalogueur :" #{"750" "751" "540"}
   "Vedette de série :" #{"217" "540"}})

(def ^:private meanings
  "Descriptive tag -> its `:area`, the kinds of part that may begin each of
   its subfields, and the ones that may follow another in it (`:holds`).
   MARC 21 codes nothing after a first `$c` of a 245, nor another title apart
   once `$b` is open."
  {"245" title-fields
   "880" title-fields
   "246" {:area #{:title :variant}
          :begins {"i" #{:label} "a" #{:proper :other} "n" #{:part-number} "p" #{:part-name} "b" title-words "h" #{:medium} "f" #{:date} "g" #{:other}}
          :holds  {"a" #{:proper :qualifier} "n" title-words "p" title-words "b" (conj title-words :qualifier) "f" #{:date} "g" #{:other :qualifier}}}
   "247" {:area :variant :begins {"a" #{:proper} "b" #{:other} "n" #{:part-number} "p" #{:part-name} "f" #{:date} "x" #{:issn}} :holds {"b" #{:other}}}
   "222" {:area :variant :begins {"a" #{:proper} "b" #{:qualifier}} :holds {"b" #{:qualifier}}}
   "210" {:area :variant :begins {"a" #{:proper} "b" #{:qualifier}} :holds {"b" #{:qualifier}}}
   "243" {:area :variant :begins {"a" #{:proper} "k" #{:other} "l" #{:other} "f" #{:date}} :holds {"a" #{:part-number :part-name} "f" #{:date}}}
   "080" {:area :classification :begins {"a" #{:number} "2" #{:edition}}}
   "082" {:area :classification :begins {"a" #{:number} "2" #{:edition}}}
   "084" {:area :classification :begins {"a" #{:number}}}
   ;; of a scheme with no code, which the note names
   "500" {:area :classification :holds {"a" #{:number}}}
   "856" {:area :related :begins {"u" #{:url}}}
   "250" {:area :edition :begins {"a" #{:edition :additional} "b" #{:additional :parallel :responsibility}}
          :holds {"a" #{:edition :additional} "b" #{:edition :additional :parallel :responsibility}}}
   "254" {:area :material :begins {"a" #{:music-format}} :holds {"a" #{:music-format}}}
   "255" {:area :material :begins {"a" #{:scale} "b" #{:projection} "c" #{:coordinates}} :holds {"a" #{:scale} "b" #{:projection} "c" #{:coordinates}}}
   "256" {:area :material :begins {"a" #{:resource-type}} :holds {"a" #{:resource-type}}}
   "260" {:area :publication
          :begins {"a" #{:place :address} "b" #{:agent} "c" #{:date} "e" #{:manufacture-place :manufacture-address} "f" #{:manufacturer} "g" #{:manufacture-date}}
          :holds {"a" #{:address} "b" #{:address} "c" #{:address} "e" #{:manufacture-address} "f" #{:manufacture-address} "g" #{:manufacture-address}}}
   "264" {:area :publication
          :begins {"a" #{:place :address :manufacture-place :manufacture-address} "b" #{:agent :manufacturer} "c" #{:date :manufacture-date}}
          :holds {"a" #{:address :manufacture-address} "b" #{:address :manufacture-address} "c" #{:address :manufacture-address}}}
   "300" {:area :physical :begins {"a" #{:extent} "b" #{:details} "c" #{:dimensions} "e" #{:accompanying}} :holds {"b" #{:details} "e" #{:accompanying}}}
   "362" {:area :numbering :begins {"a" #{:numbering :first :last}} :holds {"a" #{:numbering :first :last}}}
   "490" {:area :series :begins {"a" #{:title :parallel :other :responsibility :part-number :part-name} "v" #{:number} "x" #{:issn}}
          :holds {"a" #{:title :parallel :other :responsibility :part-number :part-name}}}
   "773" {:area :host :begins {"t" #{:title} "g" #{:number} "x" #{:issn}} :holds {"t" #{:title} "g" #{:number}}}
   "830" {:area :series-entry :begins {"a" #{:title} "n" #{:part-number} "p" #{:part-name} "v" #{:number} "x" #{:issn}}
          :holds {"a" #{:title} "v" #{:number}}}
   "765" link "767" link "770" link "772" link "774" link "775" link "776" link "777" link "780" link "785" link "787" link
   "041" {:area :language
          :begins {"a" #{:text} "b" #{:summary} "d" #{:sung} "e" #{:libretto} "f" #{:contents} "g" #{:accompanying} "h" #{:original}
                   "j" #{:subtitles} "k" #{:intermediate}}
          ;; several codes run together, as MARC 21 once had them
          :holds {"a" #{:text} "b" #{:summary} "d" #{:sung} "e" #{:libretto} "f" #{:contents} "g" #{:accompanying} "h" #{:original}
                  "j" #{:subtitles} "k" #{:intermediate}}}
   "044" {:area :country :begins {"a" #{:marc :iso-3166}}}})

(def ^:private marks
  "ISBD's prescribed punctuation before a part that begins no field."
  {:title       {:further ";." :proper ";." :other ":" :parallel "=" :other-author "." :responsibility "/;" :part-number "." :part-name ".,"}
   :edition     {:edition "," :additional "," :parallel "=" :responsibility "/;"}
   :material    {:scale ";" :projection ";" :resource-type ";" :music-format ";"}
   :publication {:place ";" :agent ":" :date "," :manufacturer ":" :manufacture-date ","}
   :physical    {:extent ";" :details ":," :dimensions ";" :accompanying "+"}
   :numbering   {:last "-" :first ";" :numbering ";"}
   :series      {:title "." :parallel "=" :other ":" :responsibility "/;" :part-number "." :part-name ".," :number ";" :issn ","}
   :series-entry {:title "." :part-number "." :part-name ".," :number ";" :issn ","}})

(def ^:private codes (delay (edn/read-string (slurp (io/resource "palomar/vocab/loc/marc-codes.edn")))))

(defn term-source?
  "Whether `code`, what a 6XX `$2` holds, names `scheme`, as a source names it:
   its code, or the one the LoC or the BnF gives that name."
  [scheme code]
  (or (= code scheme)
      (boolean (some (fn [[n c]] (and (= c code) (.equalsIgnoreCase ^String n (str/trim (str scheme)))))
                     (concat (:bnf-names @codes) (:term-names @codes))))))

(def ^:private events {"0" :production "1" :publication "2" :distribution "3" :manufacture "4" :copyright})

;; --- the 008 --------------------------------------------------------------------

(def ^:private date-types
  "The MARC 21 008/06 codes that say what a type of date of each source format
   says. MARC 21's own are its own."
  {:unimarc   {"a" "c" "b" "dm" "c" "usn" "d" "s" "e" "r" "f" "q" "g" "m" "h" "t" "i" "p" "j" "e" "u" "usn"}
   ;; its `c`, still published: a serial's; of any other, dates that go on;
   ;; and `d`, one that has ceased; an unknown status is a serial's, and of any
   ;; other one date or none (`palomar.fidelity.wording` holds each to the level of
   ;; the leader)
   :intermarc {"s" "s" "q" "q" "m" "m" "d" "dm" "c" "cm" "p" "q" "n" "usn"}})

(defn- same-year?
  "Whether the four characters `v` say the coded date `text`: its digits, `u`
   for a digit it does not know."
  [v text]
  (let [t (str/replace (str text) #"[^\d]" "u")]
    (or (= v (str text))
        (= v (str t (apply str (repeat (- 4 (count t)) "u"))))
        (and (re-matches #"\d+" t) (= v (str (apply str (repeat (- 4 (count t)) "0")) t)))
        (and (= 2 (count t)) (= v (str t "  "))))))

(defn- coded-ok?
  "Whether `s`, a 008, says the coded `part` of a source of format `fmt`, a
   type of date `alone?` when its statement has no second date."
  [fmt s {:keys [kind text alone?]}]
  (let [at   (fn [a b] (when (<= b (count s)) (subs s a b)))
        code (str (at 6 7))]
    (case kind
      ;; a questionable date (q) is between two: one alone is a single
      ;; probable date (s), which has no second
      :type     (if (= :marc21 fmt)
                  (= text code)
                  (let [says (get-in date-types [fmt text] "")]
                    (and (str/includes? (if (and alone? (= "q" says)) "s" says) code)
                         (case code "s" (= "    " (at 11 15)) "n" (= "uuuuuuuu" (at 7 15)) "u" (= "uuuu" (at 11 15)) true))))
      :first    (same-year? (at 7 11) text)
      :second   (same-year? (at 11 15) text)
      :iso-3166 (= (some-> (at 15 18) str/trim) (get-in @codes [:countries text]))
      :marc     (= (some-> (at 15 18) str/trim) text)
      :text     (= text (at 35 38))
      false)))

(defn- invented-codes
  "What `s`, the 008 of an export of a source of format `fmt`, codes that no
   part of `parts`, the ones claimed there, nor the source's own coded field
   states: the date `entered` on file, its code for the `language`."
  [fmt s parts {:keys [entered language]}]
  (let [kinds (set (map :kind parts))
        at    (fn [a b] (subs s a b))
        blank? (fn [v] (re-matches #"\|+" v))]
    (cond
      (not= 40 (count s)) [["008" s]]
      (= :marc21 fmt)     nil
      :else
      (concat
       (when-not (or (= "      " (at 0 6)) (= entered (at 0 6)))              [["008/00-05" (at 0 6)]])
       (when-not (or (blank? (at 6 7)) (kinds :type))                         [["008/06" (at 6 7)]])
       (when-not (or (blank? (at 7 11)) (kinds :first) (= "uuuu" (at 7 11)))  [["008/07-10" (at 7 11)]])
       ;; a type of date may give its second: none (s), 9999 (c), unknown (u, n)
       (when-not (or (blank? (at 11 15)) (kinds :second) (contains? #{"s    " "c9999" "uuuuu" "nuuuu"} (str (at 6 7) (at 11 15))))
         [["008/11-14" (at 11 15)]])
       (when-not (or (blank? (at 15 18)) (kinds :iso-3166) (kinds :marc))     [["008/15-17" (at 15 18)]])
       (when-not (blank? (at 18 35))                                          [["008/18-34" (at 18 35)]])
       (when-not (or (blank? (at 35 38)) (kinds :text) (= language (at 35 38)))                       [["008/35-37" (at 35 38)]])
       (when-not (blank? (at 38 40))                                          [["008/38-39" (at 38 40)]])))))

;; --- whose record it is -------------------------------------------------------------

(def ^:private bnf
  "The BnF, as the LoC's MARC Organization Codes name it, and as its own
   records do."
  {:code "FrPBN" :isil "FR-751131015"})

(defn- said-in [{:keys [subfields]} code] (for [[c v] subfields :when (and (= c code) (not (str/blank? v)))] (str/trim v)))

(defn- digits [s] (str/replace (str s) #"(?i)[^\dX]" ""))

(defn- tagged [locs tag] (filter #(= tag (:tag %)) locs))

(defn organization
  "The code of the organization a record of format `fmt`, whose source fields
   are `locs` and identifier `id`, is of: the BnF, for an INTERMARC record, or
   a UNIMARC one with an ARK of its naming authority (12148) or issued by it;
   another issuing agency's, as the one 801 `$b` gives it; nil when none or
   several are named, or one without a code."
  [fmt locs id]
  (case fmt
    :intermarc (:code bnf)
    :unimarc   (let [ids     (cons id (map :value (mapcat #(tagged locs %) ["001" "003"])))
                     f801    (tagged locs "801")
                     issuing (filter #(= "3" (str (:ind2 %))) f801)
                     named   (set (mapcat #(said-in % "b") (if (some #(seq (said-in % "b")) issuing) issuing f801)))]
                 (cond (some #(re-find #"ark:/?12148/" (str %)) ids)                    (:code bnf)
                       (= #{(:isil bnf)} named)                                         (:code bnf)
                       (and (= 1 (count named)) (not (re-find #"[\s()]" (first named)))) (first named)))
    nil))

(defn- link? [v] (boolean (re-find #"(?i)^(https?://|ark:/|\()" (str v))))

(defn qualified
  "The number `v` of a record or an authority record of a source of format
   `fmt`, of organization `org`, as a 035 or a `$0` says it; nil when nothing
   says whose it is."
  [fmt org v]
  (cond (not (#{:unimarc :intermarc} fmt)) v
        (link? v)                          v
        org                                (str "(" org ")" v)))

(defn cataloguing
  "040 subfield code -> the values it may hold, by what the source fields
   `locs` of format `fmt` say: a UNIMARC 801 and 100 `$a` 22-24; an INTERMARC
   017, with none the BnF's own cataloguing, in French."
  [fmt locs]
  (let [lang  #(when (contains? (:languages @codes) %) %)
        rules (fn [g] (if (= "AFNOR" g) "ncafnor" g))]
    (case fmt
      :unimarc   (let [f801 (tagged locs "801")
                       of   (fn [inds] (set (mapcat #(said-in % "b") (filter #(inds (str (:ind2 %))) f801))))]
                   {"a" (of #{"0"}) "c" (of #{"1"}) "d" (of #{"2" "3"}) "e" (set (map rules (mapcat #(said-in % "g") f801)))
                    "b" (into #{} (keep #(when (<= 25 (count %)) (lang (subs % 22 25)))) (mapcat #(said-in % "a") (tagged locs "100")))})
      :intermarc (if-let [f017 (seq (tagged locs "017"))]
                   (let [of (fn [c] (set (mapcat #(said-in % c) f017)))]
                     {"a" (of "k") "d" (of "o") "e" (set (map rules (of "n"))) "b" (or (not-empty (set (keep lang (of "l")))) #{"fre"})})
                   {"a" #{(:isil bnf)} "b" #{"fre"}})
      nil)))

(def ^:private copy-functions
  "Function of the agent of one copy, by format -> the MARC relator it is."
  {:intermarc {"4010" "fmo" "4030" "fmo" "4040" "dnr" "4140" "bnd"}
   :unimarc   {"390" "fmo" "320" "dnr" "110" "bnd"}})

(defn- makes-the-resource?
  "Whether the functions `fs` of a UNIMARC provenance field name who makes the
   resource: one is that of who writes, plays, edits or makes it, and none is of a copy."
  [fs]
  (boolean (and (some #{"010" "018" "070" "072" "075" "080" "090" "180" "205" "212" "220" "245" "330" "340" "440" "470" "480" "520" "690" "695" "727" "730" ; writes
                        "005" "200" "230" "250" "275" "545" "550" "590" "605" "721" "755" "770"                                                                ; plays
                        "030" "273" "300" "370" "460" "600" "630" "635" "650" "651" "670" "673" "677"}                                                         ; films, records, publishes
                      fs)
                (not-any? #{"110" "120" "320" "390" "570" "753"} fs))))

(defn- of-copy?
  "Whether the field `loc` of format `fmt` names who did something to one copy: a
   provenance field, unless its functions make the resource (`makes-the-resource?`), or an
   agent's whose every function is one."
  [fmt {:keys [tag] :as loc}]
  (let [fs (said-in loc "4")]
    (case fmt
      :intermarc (or (and (re-matches #"7[01]3" (str tag)) (or (empty? fs) (re-matches #"4\d{3}" (str (first fs)))))
                     (boolean (and (re-matches #"[17][01]0" (str tag)) (re-matches #"4\d{3}" (str (first fs))))))
      :unimarc   (or (boolean (and (re-matches #"7[012]3" (str tag)) (not (makes-the-resource? fs))))
                     (boolean (and (re-matches #"7[012][012]" (str tag)) (seq fs) (every? (copy-functions :unimarc) fs))))
      false)))

(defn stated?
  "Whether the value `v` of subfield `code` (nil, a control field) of a field
   `tag`, which no fact claims, is one the source `locs` of format `fmt`, of
   organization `org`, says all the same: the code of the organization, the
   agencies of the 040, what identifier an 024 holds (`field`, its locator), whose copy an
   added entry is of."
  [fmt org locs {:keys [tag] :as field} code v]
  (boolean
   (and (#{:unimarc :intermarc} fmt)
        (case tag
          "003" (= v org)
          "040" (contains? (get (cataloguing fmt locs) code) v)
          "024" (and (= "2" code) (= "7" (str (:ind1 field)))
                     (= v (if (re-find #"ark:/" (str (first (said-in field "a")))) "ark" "uri")))
          ;; the library that holds what the note says
          "500" (and (= "5" code) (= v org))
          ;; whose copy an added entry is of
          ("700" "710" "711" "720") (and (or (and (= "5" code) (= v org))
                                       ;; one whose function no list names
                                             (and (= [(if (= "711" tag) "j" "e") "Intervenant sur l'exemplaire"] [code v]) (empty? (said-in field "4"))))
                                         (some #(and (of-copy? fmt %) (str/starts-with? (str (first (said-in field "a"))) (str (first (said-in % "a"))))) locs))
          false))))

(defn meeting-name?
  "Whether the field `field`, a 111 or a 711, or a 110 or a 710 of a meeting entered under a body, names
   the meeting `v`: its heading, with its number, its date and its place, is word for
   word the name."
  [v {:keys [tag subfields]}]
  (let [words (fn [s] (re-seq #"[\p{L}\p{N}]+" (text/norm (str s))))]
    (boolean (and (#{"110" "111" "710" "711"} tag)
                  (= (words v) (words (str/join " " (for [[c x] subfields :when (#{"a" "b" "e" "q" "n" "d" "c"} c)] x))))))))

(defn copy-entry?
  "Whether the field `field` is an added entry of an agent of one copy, as
   MARC 21 says it: the institution whose copy it is in `$5`."
  [{:keys [tag] :as field}]
  (boolean (and (re-matches #"7[012]0|711" (str tag)) (seq (said-in field "5")))))

;; --- numbers ---------------------------------------------------------------------

(def ^:private number-fields
  "Source format and field of a number -> the MARC 21 field of that kind of
   number, with the first indicator that types an 024."
  {[:unimarc "010"] ["020"] [:unimarc "011"] ["022"] [:unimarc "013"] ["024" "2"] [:unimarc "016"] ["024" "0"] [:unimarc "071"] ["028"] [:unimarc "073"] ["024" "3"]
   [:unimarc "001"] ["001"] [:unimarc "003"] ["024" "7"]
   [:intermarc "020"] ["020"] [:intermarc "022"] ["022"] [:intermarc "023"] ["028"] [:intermarc "024"] ["024" "2"] [:intermarc "027"] ["028"]
   [:intermarc "028"] ["028"] [:intermarc "030"] ["024" "0"] [:intermarc "038"] ["024" "3"]
   [:intermarc "001"] ["001"] [:intermarc "003"] ["024" "7"]})

(defn- bare
  "A number without what MARC 21 does not carry of it: its hyphens, its spaces
   and the word ISBN."
  [v]
  (str/replace (str/replace (str v) #"[\s\p{Pd}]" "") #"(?i)^ISBN:?" ""))

(defn- checked?
  "Whether the last of the ten or thirteen digits `ds` of an ISBN is their
   check digit (ISO 2108)."
  [ds]
  (let [ns (map #(if (#{\x \X} %) 10 (- (int %) 48)) ds)]
    (if (= 10 (count ns))
      (zero? (rem (apply + (map * ns (range 10 0 -1))) 11))
      (zero? (rem (apply + (map * ns (cycle [1 3]))) 10)))))

(defn same-number?
  "Whether two values are one number, of a resource or a record: their hyphens,
   their spaces and the organization before one in parentheses apart."
  [a b]
  (let [n (fn [v] (text/upper (bare (str/replace (str v) #"^\([^()]+\)(?=.)" ""))))] (= (n a) (n b))))

(defn isni-address?
  "Whether the URI `w` is the address of the ISNI `v`, as a source writes it
   (`ISNI0000000109102431`, `0000 0001 0910 2431`), whose last character is its check
   character (ISO 7064 MOD 11-2)."
  [v w]
  (let [n  (str/replace (str/replace (text/upper (str v)) #"^(?:HTTPS?://(?:WWW\.)?ISNI\.ORG/ISNI/|ISNI:?)" "") #"[\s-]" "")
        ok (and (re-matches #"\d{15}[\dX]" n) (re-find #"[1-9]" (subs n 0 15))
                (let [r (reduce (fn [acc c] (rem (* 2 (+ acc (- (int c) 48))) 11)) 0 (subs n 0 15))
                      k (rem (- 12 r) 11)]
                  (= (subs n 15) (if (= 10 k) "X" (str k)))))]
    (boolean (and ok (= (text/upper (str w)) (str "HTTPS://ISNI.ORG/ISNI/" n))))))

(defn number-ok?
  "Whether an identifier `v` read from the source field `loc` of format `fmt`
   is, as the value `w` of subfield `code` of `field` of the output, in the field
   of its kind: in `$a`, as MARC 21 writes it, when it has the form of its kind
   (an ISBN of ten digits, or of thirteen from 978 or 979, the last their check digit), and as it is
   in the subfield of a malformed one when it has not; the number of a record in
   the 001, or after the code of its organization `org` in an 035."
  [fmt org loc v {:keys [code] w :value} {:keys [tag ind1] :as field}]
  (let [[want i1] (if (= :marc21 fmt) [(:tag loc)] (number-fields [fmt (:tag loc)]))
        digits    (bare v)
        formed?   (case (str want i1)
                    "020"  (and (re-matches #"\d{9}[\dXx]|97[89]\d{10}" digits) (checked? digits))
                    "022"  (re-matches #"\d{7}[\dXx]" digits)
                    "0240" (re-matches #"(?i)[a-z]{2}[a-z\d]{3}\d{7}" digits)
                    ;; twelve digits are a UPC, or an EAN that lacks one: their sum says
                    "0243" (or (re-matches #"\d{8}|\d{13}" digits)
                               (and (re-matches #"\d{12}" digits)
                                    (let [[odd even] (apply map + (partition 2 (map #(- (int %) 48) digits)))]
                                      (zero? (rem (+ (* 3 odd) even) 10)))))
                    true)]
    (boolean
     (cond
       (nil? want)      (= [tag ind1] ["024" "8"])
       (= :marc21 fmt)  (= tag want)
       ;; the number of a record: its own, or one of another system
       (= "001" want)   (if (= "001" tag) (= v w) (and (= "035" tag) (= "a" code) (= w (qualified fmt org v))))
       (and (= "020" want) (re-find #"[()]" (str v))) (= [tag code w] ["020" "a" v])
       :else            (and (= tag want) (or (nil? i1) (= i1 ind1))
                             ;; a number of type 7 names its source
                             (or (not= "7" i1) (seq (said-in field "2")))
                             (= code (if formed? "a" (if (= "022" tag) "y" "z")))
                             (= w (if (and formed? (contains? #{"020" "0240" "0242" "0243"} (str want i1))) digits v)))))))

;; --- names -----------------------------------------------------------------------------

(def ^:private name-kinds
  "Source format and field of a name -> what bears it."
  (into {} (for [[fmt ks] {:unimarc {:person ["600" "700" "701" "702" "703"] :family ["602" "720" "721" "722" "723"] :body ["601" "710" "711" "712" "713"]}
                           :intermarc {:person ["100" "101" "600" "700" "701" "702" "703" "720" "721" "722" "725" "726" "727"]
                                       :body ["110" "111" "610" "710" "711" "712" "713" "723" "730" "731" "732" "735" "736" "737"]}}
                 [k tags] ks t tags] [[fmt t] k])))

(def ^:private person-codes
  "Source format -> the MARC 21 subfield of a person's heading -> the source
   subfields it may hold."
  {:unimarc {"b" #{"d"} "c" #{"c" "d"} "d" #{"f"}} :intermarc {"b" #{"h"} "c" #{"e" "h"} "d" #{"d"}}})

(def ^:private uniform-codes
  "Field of a uniform title -> the subfield of a 240 that takes each of its own,
   by the Library of Congress's table of the UNIMARC 500 (an INTERMARC 141, 741, 144 and
   145 as the BnF converts them to one)."
  {"500" {"a" "a" "h" "n" "i" "p" "k" "f" "l" "k" "m" "l" "n" "g" "q" "s" "r" "m" "s" "n" "u" "r" "w" "k"}
   "144" {"a" "a" "b" "m" "k" "n" "l" "k" "n" "n" "p" "n" "q" "s"}
   "141" {"a" "a" "h" "n" "i" "p" "j" "f" "l" "k" "m" "l" "q" "s"}
   "741" {"a" "a" "h" "n" "i" "p" "j" "f" "l" "k" "m" "l" "q" "s"}
   "145" {"a" "a" "d" "f" "e" "g" "f" "g" "h" "n" "i" "p" "l" "k" "m" "l" "q" "s"}})

(defn uniform-part-ok?
  "Whether `value`, subfield `code` of a 240, holds elements that the uniform
   title field of `locs` has under codes that subfield is for, and no other."
  [locs code value]
  (let [plain (fn [s] (str/replace (str s) #"[^\p{L}\p{N}]" ""))]
    (boolean (some (fn [{:keys [tag subfields]}]
                     (when-let [codes (uniform-codes tag)]
                       (let [own (for [[c v] subfields :when (and (= code (if (and (= "k" (codes c)) (re-find #"(?i)^arr\b" (str/trim (str v)))) "o" (codes c))) (seq (plain v)))] (plain v))]
                         (and (seq own) (str/includes? (apply str own) (plain value))))))
                   locs))))

(def ^:private word-lists (delay (edn/read-string (slurp (io/resource "palomar/vocab/iso/name-forms.edn")))))

(defn- folded [s]
  (str/join " " (re-seq #"[\p{L}\p{N}]+" (str/replace (java.text.Normalizer/normalize (text/lower (str s)) java.text.Normalizer$Form/NFD) #"\p{M}" ""))))

(defn name-form
  "The first indicator MARC 21 gives the name the source field `loc` of format
   `fmt` holds, in a record of organization `org`: `[indicator]`, `[nil]` when
   nothing says it, nil when `loc` holds no name. A surname is a name with its
   forenames apart; any other person's is entered as it stands. A UNIMARC
   body's is coded, but by the BnF, whose indicator says another thing."
  [fmt org {:keys [tag ind2] :as loc}]
  (let [kind  (name-kinds [fmt tag])
        has   (fn [code] (said-in loc code))
        im?   (= :intermarc fmt)
        state (fn [s] (contains? (:names @word-lists) (folded s)))]
    (case kind
      nil     nil
      :family ["3"]
      :person [(cond (and im? (= "5" (str ind2)))                                                         "3"
                     (some #(re-find #"(?i)^(famille|maison|dynastie)\b" %) (has (if im? "e" "c"))) "3"
                     (and (not im?) (#{"0" "1"} (str ind2)))                                      (str ind2)
                     (seq (has (if im? "m" "b")))                                                 "1"
                     :else                                                                        "0")]
      :body   (if (and (not im?) (not= (:code bnf) org))
                [(#{"0" "1" "2"} (str ind2))]
                (let [entry (str (first (has "a"))) said (concat (has "c") (when im? (has "q")))
                      where (some state said) what (remove state said)
                      listed (fn [k v] (contains? (k @word-lists) (folded v)))
                      ;; `ens instr` says what the body is
                      units (remove #(re-find #"(?i)^ens\.? (instr|voc)" %) (has "b"))]
                  [(cond (str/blank? entry)                                                             nil
                         ;; a word of it names a body, and it is not the name of a jurisdiction
                         (and (not (state entry)) (not (listed :places entry))
                              (some #(listed :body-words %) (str/split (folded (first (str/split entry #", "))) #" "))) "2"
                         (re-find #", " entry)                                                          nil
                         ;; what it is called after its name says that it is a body
                         (and (empty? units) (some #(= "atelier" (first (str/split (folded %) #" "))) what)) "2"
                         (listed :places entry)                                                         (when (seq units) "1")
                         (and where (re-find #"^\p{Lu}[\p{Lu}.-]+$" entry))                             "2"
                         (and where (or (not (re-find #" " entry)) (some #(not (re-find #"\d" %)) what)))  nil
                         (state entry)                                                                  "1"
                         ;; a town named by where it is, or whose unit only a town has
                         (and (seq units) (or (re-find #"(?i)^[^\s]+-(sur|sous|l[eè]s|lez|en|le|la)-[^\s]+$" entry) (listed :place-units (first units)))) "1"
                         (or (empty? units) (seq said))                                                 "2")])))))

(defn person-part-ok?
  "Whether the subfield `code` of value `v` of a person's heading is, in a
   source field of `locs`, of format `fmt`, a part MARC 21 writes there: a
   numeration in `$b`, a title in `$c`, dates in `$d`, before the comma that
   ends it."
  [fmt locs code v]
  (let [from (get-in person-codes [fmt code])]
    (or (nil? from)
        (boolean (some (fn [[c x]] (and (from c) (let [x (str/trim (str x)) x (or (second (re-matches #":(.+):\+.*\+" x)) x)]
                                                   (or (= x v) (= (str x ",") v)))))
                       (mapcat :subfields locs))))))

(defn- copy-ok?
  "Whether `field`, the added entry of an agent of one copy of organization
   `org`, says under `code` the value `v` of subfield `from` of its source
   field `loc`, of format `fmt`: its name, its dates, its function and the
   number of its authority record, with the institution of the copy in `$5`."
  [fmt org loc from v {:keys [code value]} field]
  (let [a (some #(first (said-in loc %)) ["a" "m" "b"])]
    (and (re-matches #"7[012]0|711" (str (:tag field)))
         (or (nil? org) (= [org] (said-in field "5")))
         a (str/starts-with? (str (first (said-in field "a"))) a)
         (case from
           "4" (or (and (= "4" code) (= value (get-in copy-functions [fmt v])))
                   (and (= (if (= "711" (:tag field)) "j" "e") code) (nil? (get-in copy-functions [fmt v])) (= value (wording/function-name (str (name fmt) ":" v)))))
           "3" (and (= "0" code) (= value (str "(" org ")" v)))
           ("1" "o") (and (= "1" code) (isni-address? v value))
           ("d" "f") (and (contains? #{"a" "d"} code) (str/includes? (str value) v))
           (and (contains? (if (= "711" (:tag field)) #{"a" "e" "n" "d" "c"} #{"a" "b" "c"}) code) (str/includes? (str value) v))))))

(defn native-ok?
  "Whether the native fact of `predicate`, read from the source fields `locs` of
   format `fmt`, is at `place`, in `field` of the output, where MARC 21 holds it:
   the dates of a person beside that person's name, an agency in the 040. Not
   judged elsewhere. `all` are the fields of the source, of organization
   `org`, and `v` the fact's value."
  [fmt org predicate v locs all {:keys [tag code value] :as place} field]
  (let [src (name predicate)
        {of-copies true locs false} (group-by #(boolean (of-copy? fmt %)) locs)]
    (boolean
     (cond
       (not (#{:unimarc :intermarc} fmt)) true
       (= "040" tag)                      (and (re-find #"^f(801|017)_" src) (contains? (get (cataloguing fmt all) code) value))
       (re-find #"^f(801|017)_" src)      false
       (and (re-matches #"[17]\d\d" (str tag)) (seq of-copies)
            ;; one person may have a field of a copy, and another of the resource
            (or (empty? locs) (seq (said-in field "5"))))
       (some #(copy-ok? fmt org % (subs src 5) (str/trim (str v)) place field) of-copies)
       ;; a trade mark, or a label given with no number, which a note says is one
       (or (= ({:intermarc "f723" :unimarc "f716"} fmt) (first (str/split src #"_")))
           (and (= ({:intermarc "f028_e" :unimarc "f071_b"} fmt) src) (= "500" tag)))
       (and (= ["500" "a"] [tag code]) (str/starts-with? (str value) "Marque : ") (str/includes? (str value) (str/trim (str v)))
            (boolean (some (fn [l] (every? (fn [[_ v]] (str/includes? (str value) (str/trim (str v)))) (filter #(#{"a" "b"} (first %)) (:subfields l)))) locs)))
       ;; a number its source says is wrong, in the subfield of one
       (re-find #"^f0\d\d_[yz]$" src)     (let [[want i1] (number-fields [fmt (subs src 1 4)])]
                                            (and (= tag want) (or (nil? i1) (= i1 (str (:ind1 field)))) (= code (subs src 5)) (= (str/trim (str v)) value)))
       ;; who wrote an abstract
       (and (re-find #"^f(330|830|832)_2$" src) (= "520" tag))
       (and (= "c" code) (= (str/trim (str v)) value)
            (boolean (some (fn [l] (some #(= (text/norm (str (second %))) (text/norm (str/join (said-in field "a")))) (filter #(= "a" (first %)) (:subfields l)))) locs)))
       ;; a price, beside the number it was given with
       (and (re-find #"^f0[12]0_d$" src) (= "020" tag)) (and (= "c" code) (or (= (str/trim (str v)) value) (str/includes? (str ", " value ", ") (str ", " (str/trim (str v)) ", ")))
                                                             (let [here (set (map digits (mapcat #(said-in field %) ["a" "z"])))]
                                                               ;; the last one before it, else the first
                                                               (boolean (some (fn [{sfs :subfields}]
                                                                                (let [[before after] (split-with (fn [[c x]] (not (and (= "d" c) (= (str/trim (str x)) (str/trim (str v)))))) sfs)
                                                                                      number (fn [l] (some (fn [[c x]] (when (= "a" c) x)) l))]
                                                                                  (when (seq after) (contains? here (digits (or (number (reverse before)) (number after)))))))
                                                                              locs))))
       ;; a map's coded scale and coordinates, each in the subfield of its code
       (re-find #"^f(042|123)_" src)      (and (= ["034" (subs src 5)] [tag code]) (= (str/trim (str v)) value)
                                               (= (str (:ind1 field)) (if (some #(= "b" (first %)) (:subfields field)) "1" "0")))
       ;; the instruments and voices of a piece, a code of the MARC list each
       (re-find #"^f(048|128)_" src)      (and (= "048" tag) (= code ({"f048_a" "a" "f048_b" "b" "f128_b" "a" "f128_c" "b"} src)) (= (str/replace (str/trim (str v)) (if (re-find #"^f048" src) #"^vz" #"^$") (if (re-find #"^f048_[ab]" src) "vu" "")) value)
                                               (boolean (re-matches #"[a-z]{2}(\d{2})?" value)))
       (re-find #"^[167]00$" (str tag))   (and (= "d" code) (person-part-ok? fmt locs "d" value)
                                               (some (fn [l] (let [a (first (said-in l "a"))]
                                                               (and a (name-kinds [fmt (:tag l)])
                                                                    (str/starts-with? (str (first (said-in field "a"))) a))))
                                                     locs))
       (re-find #"^00\d$" (str tag))      (= src (str "f" tag))
       :else                              true))))

;; --- a part in its subfield ----------------------------------------------------------

(defn- find-from
  "Where `text` begins as whole words in `s` from `i`, or nil."
  [s text i]
  (loop [i i]
    (let [n (str/index-of s text i)]
      (when n
        (let [b (when (pos? n) (.charAt ^String s (dec n))) e (+ n (count text)) a (when (< e (count s)) (.charAt ^String s e))
              word? (fn [c] (and c (Character/isLetterOrDigit (char c))))]
          (if (or (and (word? b) (word? (first text))) (and (word? a) (word? (last text))))
            (recur (inc n))
            n))))))

(defn- find-code
  "Where the language code `text` stands in `s`, an 041 subfield of one code
   or of several run together, from `i`, or nil."
  [s text i]
  (some #(when (= text (subs s % (+ % 3))) %) (range i (- (count s) 2) 3)))

(defn- part-ok?
  "Whether the subfield `code` of value `v` of a field `loc` (its `:tag` and
   indicators), where `text`, a part of `kind`, begins at `pos`, says that
   kind of `area` and `event`; `mark` is the text before it, in that subfield or
   at the end of the one before, nil when it begins the field. `marked?` says
   that its marks are the exporter's."
  [{:keys [tag ind2]} code v pos mark {:keys [area event kind text source]} marked?]
  (let [{want :area :keys [begins holds]} (meanings tag)
        lead    (subs v 0 pos)
        begins? (boolean (re-matches #"[\s\[(]*" lead))]
    (boolean
     (and (if (set? want) (contains? want area) (= area want))
          (or (not (#{:variant :related :classification} area))
              (contains? (or (named [tag (str ind2)]) (named tag)) event))
          (contains? (get (if begins? begins holds) code) kind)
          (or (not= "500" tag) (str/starts-with? lead (str (statements/event-label :classification event) " : ")))
          ;; the qualifier of a key title, in parentheses; the form of a collective
          ;; one, the `$e` of a UNIMARC 501, and its language
          (case tag
            ("222" "210") (or (not= "b" code) (boolean (re-matches #"(?s)\(.*\)" v)))
            ;; in parentheses, what qualifies the element before it
            "246"         (or (not= :qualifier kind) begins? (= "a" code)
                              (and (str/ends-with? lead "(") (str/starts-with? (subs v (+ pos (count text))) ")")))
            "243"         (or (not= :other kind) (= code (if (some (fn [[c x]] (and (= "e" c) (= (str/trim (str x)) text))) (:subfields source)) "k" "l")))
            true)
          (case tag "264" (= event (events (str ind2))) "260" (nil? event) true)
          (or (not marked?) (nil? mark)
              (let [ms (get-in marks [area kind])
                    m  (last (str/replace mark #"(?<![\s\[(])[\s\[(]+$" ""))]
                (or (nil? ms)
                    ;; what opens a parenthesis follows no mark
                    (and begins? (str/includes? lead "("))
                    (str/includes? ms (str m))
                    (str/includes? ms (subs text 0 1))
                    ;; no full stop after a mark that ends a sentence
                    (and (str/includes? ms ".") (contains? #{\. \… \? \!} m)))))))))

(def ^:private split-areas
  "The areas one source field may be written in several MARC 21 fields of: a
   300 or a 255 for each run of its subfields, a 254 or a 256 beside it, a 264 for
   each event."
  #{:physical :material :related :publication})

(def ^:private free-areas
  "The areas of no order between their kinds: those whose parts are codes,
   and a link to a host, whose number and ISSN are each in a subfield that
   says what it is."
  #{:language :country :coded-date :host :related :classification})

(defn- made-note?
  "Whether `v`, a 500 `$a`, says who made the title of the statement of `area`, `event`
   and `parts`, and nothing else: that it is a parallel title, or another one, then
   the title and its statement of responsibility whole, in their order, the first
   name after a slash."
  [v {:keys [area event parts]}]
  (let [letters (fn [s] (str/replace (text/norm (str s)) #"[^\p{L}\p{N}]" ""))
        label   (if (= :parallel event) "Mention parallèle de titre ou de responsabilité : " "Autre titre et mention de responsabilité : ")
        [before after] (split-with #(not= :responsibility (:kind %)) (remove #(#{:label :medium} (:kind %)) parts))]
    (and (#{:title :variant} area) (seq before) (str/starts-with? (str v) label)
         (let [body (subs v (count label)) end (str (last (re-seq #"[\p{L}\p{N}]+" (str (:text (last before))))))]
           (and (= (letters body) (letters (str/join " " (map :text (concat before after)))))
                (or (= "" end) (boolean (re-find (re-pattern (str (java.util.regex.Pattern/quote end) "[^\\p{L}\\p{N}]* / ")) body))))))))

(defn statement-verdicts
  "`{part-fact true|false}` for each part of `statements` the ledger gives a
   place: whether the document says it there, in the order of its statement.
   `statements` are `{:area :event :parts [{:kind :text :fact}] :fmt}`,
   `places` a function of a fact to its places, `fields` the document's, by
   `[tag occurrence]`."
  [statements places fields]
  (into {}
        (for [{:keys [area event parts fmt] :as s} statements
              [f ok?]
              (loop [ps (if (= :publication area)
                                   ;; what the words of a part say it is of
                          (map (fn [p e] (cond-> p (and event (= :distribution e)) (assoc :event e))) parts (events/part-events parts event))
                          parts)
                     from nil out []]
                (if-let [{:keys [kind text fact] :as p} (first ps)]
                  (let [here (places fact)
                        coded (filter #(= "008" (:tag %)) here)
                        {:keys [tag occurrence index code]} (first (remove #(= "008" (:tag %)) here))
                        l   (when tag (fields [tag occurrence]))
                        v   (when index (second (get (vec (:subfields l)) index)))
                        i0  (if (= [tag occurrence index] (first from)) (second from) 0)
                        note? (and (= "500" tag) (= :responsibility kind))
                        text* (if (= :country area) (if (= :iso-3166 kind) (get-in @codes [:countries text]) text) text)
                        ;; a title without the mark of what its 246 leaves out
                        text* (if (and v text* (= "246" tag) (not (find-from v text* i0))) (str/replace text* #"(?<!\s)\s*[/:;=,]\s*$" "") text*)
                        pos (when (and v text*) ((if (= "041" tag) find-code find-from) v text* i0))
                        mark (when pos (cond (= "041" tag) nil
                                             (re-find #"[^\s\[(]" (subs v 0 pos)) (subs v 0 pos)
                                             (= :medium kind) nil
                                             (pos? index) (let [[c0 v0] (get (vec (:subfields l)) (dec index))] (when-not (= "6" c0) v0))))
                        ordered? (or (nil? from) (= :medium kind) (free-areas area)
                                     (let [[t0 o0 n0] (first from)]
                                       (if (and (= t0 tag) (= o0 occurrence))
                                         (<= n0 index)
                                         (and (split-areas area) (or (not= t0 tag) (< o0 occurrence)
                                                                     ;; the date of the publication, after the distribution
                                                                     (and (= "264" tag) (not= (:ind2 l) (:ind2 (fields [t0 o0])))))))))
                        ok  (and (every? #(coded-ok? fmt (:value (fields ["008" (:occurrence %)])) (assoc p :alone? (not-any? (fn [q] (= :second (:kind q))) parts))) coded)
                                 (or (nil? tag)
                                     (and note? (made-note? v s))
                                     (and pos ordered? (part-ok? l code v pos mark (assoc p :area area :event (:event p event) :text text*) (not= :marc21 fmt)))))]
                    (recur (rest ps)
                           (if (and pos (not= :medium kind) (not note?)) [[tag occurrence index] (+ pos (count text*))] from)
                           (if (seq here) (conj out [fact (boolean ok)]) out)))
                  out))]
          [f ok?])))

;; --- what no fact states ---------------------------------------------------------------

(defn- residue
  "`v` without the `texts`, taken out in order, the longest first where one
   holds another."
  [v texts]
  (reduce (fn [s t] (if-let [n (find-from s t 0)] (str (subs s 0 n) " " (subs s (+ n (count t)))) s))
          v (sort-by (comp - count) texts)))

(defn- no-note?
  "Whether the source field `loc` of a related resource, of format `fmt`, says that
   no note is made of it: a UNIMARC 4XX of second indicator 0, or an INTERMARC
   field whose UNIMARC one, in the BnF's own conversion, has it."
  [fmt {:keys [tag ind2]}]
  (case fmt
    :unimarc   (= "0" (str ind2))
    :intermarc (boolean (re-matches #"422|4[56]0|455|4[79]0|748|790" (str tag)))
    false))

(defn- unfinished
  "The end of a 246 that introduces what it does not say (`Title /`), or nil."
  [{:keys [subfields]}]
  (some->> (last subfields) second str (re-find #"\s[/:;=]\s*$|,\s*$") str/trim))

(defn- indicator-faults
  "`[name value]` of each indicator of `fields` that says what the source, of
   format `fmt`, does not: `src` gives the source fields a field was written
   from, `main?` that a main entry (1XX) is written."
  [fmt fields src main?]
  (when-not (= :marc21 fmt)
    (for [[[tag n] {:keys [ind1 ind2]}] (sort-by key fields)
          :let [from (src [tag n]) l (first from) i1 (str ind1) i2 (str ind2)
                ;; where the source marks that filing starts, what comes before
                ;; an article being none of it; else no character is skipped
                title  (str (some (fn [[c v]] (when (= "a" c) v)) (:subfields (fields [tag n]))))
                filing (let [m (:filing l)] (if (and m (<= m 9) (re-find #"[\p{L}\p{N}]" (subs title 0 (min m (count title))))) (str m) "0"))]
          [nm v ok]
          (case tag
            ("765" "767" "770" "772" "773" "774" "775" "776" "777" "780" "785" "787")
            [[(str "f" tag "_ind1") i1 (= i1 (if (no-note? fmt l) "1" "0"))]]
            "082" [["f082_ind1" i1 (= "0" i1)] ["f082_ind2" i2 (= "4" i2)]]
            ("080" "084") [[(str "f" tag "_ind1") i1 (= " " i1)] [(str "f" tag "_ind2") i2 (= " " i2)]]
            "245" [["f245_ind1" i1 (= i1 (if main? "1" "0"))]
                   ["f245_ind2" i2 (= i2 filing)]]
            "880" [["f880_ind2" i2 (= i2 filing)]]
            "830" [["f830_ind2" i2 (= i2 "0")]]
            "130" [["f130_ind1" i1 (= i1 "0")] ["f130_ind2" i2 (= i2 " ")]]
            "240" [["f240_ind2" i2 (= i2 "0")]]
            "630" [["f630_ind1" i1 (= i1 "0")]]
            "041" [["f041_ind1" i1 (= i1 (get (if (= :unimarc fmt) {"0" "0" "1" "1" "2" "1"} {"0" "0" "1" "1"}) (str (:ind1 l)) " "))]
                   ["f041_ind2" i2 (= " " i2)]]
            ;; traced (1) only beside a series added entry
            "490" [["f490_ind1" i1 (contains? (if (some (comp #{"830"} first key) fields) #{"0" "1"} #{"0"}) i1)]]
            "362" [["f362_ind1" i1 (= i1 (if (= :unimarc fmt)
                                           (if (contains? #{"0" "1"} (str (:ind2 l))) (str (:ind2 l)) " ")
                                           (if (some #(= "r" (first %)) (:subfields l)) "1" "0")))]]
            ("260" "264") [[(str "f" tag "_ind1") i1
                            (= i1 (get (if (#{"210" "214"} (:tag l)) {"0" "2" "1" "3"} {}) (str (:ind1 l)) " "))]]
            "028" (when (= :unimarc fmt)
                    [["f028_ind1" i1 (some #(= i1 (get {"0" "0" "1" "1" "2" "2" "3" "3" "4" "4"} (str (:ind1 %)) "5")) from)]])
            nil)
          :when (not ok)]
      [nm v])))

(defn invented
  "`[{:predicate :value}]`: what the `fields` of the document say in the
   fields of this namespace that no part claims. `claims` is `{[tag occurrence
   index] [part …]}`, the parts the ledger places in each subfield (index nil
   for the 008), `coded` what the source's own coded field states
   (`invented-codes`), `src` and `main?` as `indicator-faults` takes them."
  [fmt fields claims {:keys [coded src main?]}]
  (vec
   (concat
    (for [[[tag n] {:keys [subfields]}] (sort-by key fields)
          :when (and (contains? meanings tag) subfields)
          [i [c v]] (map-indexed vector subfields)
          :let [ps (claims [tag n i])]
          ;; a note of who made a title is judged whole (`made-note?`)
          :when (and (seq ps) (not (and (= "500" tag) (some #(= :responsibility (:kind %)) ps))))
          :let [left (if (= "041" tag)
                       (str/join (remove (set (map :text ps)) (map str/join (partition-all 3 (str v)))))
                       (residue (str (cond-> v (= "500" tag) (str/replace (str (statements/event-label :classification :bnf) " : ") "")))
                                (for [{:keys [kind text]} ps]
                                  (cond (= :iso-3166 kind) (get-in @codes [:countries text] "")
                                        ;; without the mark of what a 246 leaves out
                                        (= "246" tag)      (str/replace text #"\s*[/:;=,]\s*$" "")
                                        :else              text))))]
          :when (re-find #"[\p{L}\p{N}]" left)]
      {:predicate (keyword "marc21" (str "f" tag "_" c)) :value (str/trim left)})
    (for [[[tag n] {:keys [subfields]}] (sort-by key fields) :when (and (not= :marc21 fmt) (contains? #{"246" "787"} tag))
          [i [c v]] (map-indexed vector subfields)
          :when (and (= "i" c) (empty? (claims [tag n i])) (not-any? #(contains? (introductions v) (:tag %)) (src [tag n])))]
      {:predicate (keyword "marc21" (str "f" tag "_i")) :value v})
    (for [[[tag n] {:keys [value]}] fields :when (= "008" tag)
          [nm v] (invented-codes fmt (str value) (claims [tag n nil]) coded)]
      {:predicate (keyword "marc21" (str "f" nm)) :value v})
    (for [[[tag _] l] (sort-by key fields) :when (= "246" tag) :let [m (unfinished l)] :when m] {:predicate :marc21/f246 :value m})
    ;; MARC 21 does not repeat a 243
    (for [[[tag n] {[[_ v]] :subfields}] (sort-by key fields) :when (and (= "243" tag) (pos? n))] {:predicate :marc21/f243 :value v})
    (for [[nm v] (indicator-faults fmt fields src main?)]
      {:predicate (keyword "marc21" nm) :value v}))))
