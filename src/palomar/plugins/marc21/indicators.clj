(ns palomar.plugins.marc21.indicators
  "The MARC 21 indicators the exporters write and do not take from a
   MARC 21 source (ADR 0132).

   - `nonfiling` gives the count of nonfiling characters of a title (245 and
     240 second indicator) only when it is certain: 0 when the title's first
     word is no initial article of any language, else nothing. The count of
     an article's characters depends on the language, and a word may be an
     article in one language and not in another.
   - `defined` lists, for the fields the exporters write, the values MARC 21
     defines for each indicator. `undefined` finds a written indicator of
     another value, such as a blank where MARC 21 defines none, and
     `undefined-losses` declares each as a loss."
  (:require [clojure.string :as str]
            [palomar.diagnostics :as dx]
            [palomar.text :as text]))

(def ^:private initial-articles
  "Words that are an initial article in some language (MARC 21's list of
   initial definite and indefinite articles, with their elided and Greek
   forms). A title whose first word is one of them has nonfiling characters
   in some reading: the count is not certain."
  #{"a" "al" "am" "an" "ane" "ang" "as" "az" "bat" "bir" "d" "da" "das" "de" "dei" "dem" "den" "der"
    "des" "det" "di" "die" "dos" "e" "een" "eene" "egy" "ei" "ein" "eine" "einem" "einen" "einer"
    "eines" "eit" "el" "els" "en" "enne" "et" "ett" "eyn" "eyne" "gl" "gli" "ha" "hai" "he" "hē"
    "heis" "hen" "hena" "henas" "het" "hin" "hina" "hinar" "hinir" "hinn" "hiny" "hoi" "i" "il" "in"
    "ka" "ke" "l" "la" "las" "le" "les" "lh" "lhi" "li" "lis" "lo" "los" "lou" "lu" "mia" "n" "na"
    "njē" "ny" "o" "os" "r" "s" "t" "ta" "tais" "tas" "tē" "tēn" "tēs" "the" "to" "tō" "tois" "tōn"
    "tou" "um" "uma" "umas" "un" "una" "unas" "une" "unei" "unha" "uno" "unos" "uns" "unui" "us" "y"
    "ye" "yr"
    "ο" "η" "το" "οι" "αι" "τα" "ένας" "μια" "μία" "ένα" "ενός" "μιας" "του" "της" "των" "τον" "την"
    "τη" "τους" "τις"})

(defn nonfiling
  "The count of nonfiling characters of `title`, as the 245's or 240's
   second indicator, when certain: \"0\" when its first word is no initial
   article in any language (`initial-articles`) and stands alone (not
   elided, not a prefix), else nil. Leading marks that precede a word that is
   no article are not counted (MARC 21). A title in the Arabic or the Hebrew
   script, where the article is joined to its word, is never certain."
  [title]
  (let [t (str/replace (str title) #"^[^\p{L}\p{N}]+" "")
        [_ w after] (re-find #"^([\p{L}\p{M}]+)(.?)" t)]
    (cond
      (str/blank? t) nil
      (re-find #"^\p{N}" t) "0"
      (nil? w) nil
      (re-find #"[\p{IsArabic}\p{IsHebrew}]" w) nil
      (contains? initial-articles (text/lower w)) nil
      (re-find #"['’ʼ\-]" after) nil
      :else "0")))

(def ^:private digits (set (map str "0123456789")))
(def ^:private thesauri (set (map str "01234567")))

(def defined
  "Tag -> `[ind1 ind2]`, the values MARC 21 defines for each indicator of
   the fields the exporters write (a blank `\" \"` among them where it is
   defined). A field not listed is not checked."
  {"028" [#{"0" "1" "2" "3" "4" "5" "6"} #{"0" "1" "2" "3"}]
   "041" [#{" " "0" "1"} #{" " "7"}]
   "100" [#{"0" "1" "3"} #{" "}]
   "110" [#{"0" "1" "2"} #{" "}]
   "111" [#{"0" "1" "2"} #{" "}]
   "700" [#{"0" "1" "3"} #{" " "2"}]
   "710" [#{"0" "1" "2"} #{" " "2"}]
   "711" [#{"0" "1" "2"} #{" " "2"}]
   "720" [#{" " "1" "2"} #{" "}]
   "240" [#{"0" "1"} digits]
   "245" [#{"0" "1"} digits]
   "246" [#{"0" "1" "2" "3"} (into #{" "} (map str "012345678"))]
   "260" [#{" " "2" "3"} #{" "}]
   "264" [#{" " "2" "3"} #{"0" "1" "2" "3" "4"}]
   "362" [#{"0" "1"} #{" "}]
   "490" [#{"0" "1"} #{" "}]
   "505" [#{"0" "1" "2" "8"} #{" " "0"}]
   "511" [#{"0" "1"} #{" "}]
   "520" [#{" " "0" "1" "2" "3" "4" "8"} #{" "}]
   "600" [#{"0" "1" "3"} thesauri]
   "610" [#{"0" "1" "2"} thesauri]
   "611" [#{"0" "1" "2"} thesauri]
   "648" [#{" "} thesauri]
   "650" [#{" " "0" "1" "2"} thesauri]
   "651" [#{" "} thesauri]
   "653" [#{" " "0" "1" "2"} (into #{" "} (map str "0123456"))]
   "655" [#{" " "0"} thesauri]
   "856" [#{" " "0" "1" "2" "3" "4" "7"} #{" " "0" "1" "2" "8"}]})

(def ^:private what
  "What an indicator says, for the loss message."
  {["100" 1] "the form of the name" ["110" 1] "the form of the name" ["111" 1] "the form of the name"
   ["700" 1] "the form of the name" ["710" 1] "the form of the name" ["711" 1] "the form of the name"
   ["600" 1] "the form of the name" ["610" 1] "the form of the name" ["611" 1] "the form of the name"
   ["362" 1] "the format of the designation" ["240" 2] "the count of nonfiling characters" ["245" 2] "the count of nonfiling characters"})

(defn undefined
  "`[tag position value]`, position 1 or 2, of each indicator of MARCXML
   `xml` that holds a value MARC 21 does not define for it (`defined`),
   distinct."
  [xml]
  (distinct
   (for [[_ tag i1 i2] (re-seq #"<datafield tag=\"(\d{3})\" ind1=\"(.)\" ind2=\"(.)\"" (str xml))
         :let [d (defined tag)] :when d
         [pos v ok] [[1 i1 (first d)] [2 i2 (second d)]]
         :when (not (contains? ok v))]
     [tag pos v])))

(defn undefined-losses
  "One `:under-specified` export loss of `record-id` per indicator of `xml`
   that `undefined` finds: the source does not state it, and the exporter
   writes no value it would have to guess."
  [record-id xml]
  (for [[tag pos v] (undefined xml)]
    (dx/loss {:category     :under-specified
              :subject      record-id
              :edge         :export
              :source-field :marc21/indicators
              :aspect       :qualifier
              :cause        :inexpressible
              :value        (str tag "/" pos)
              :message      (str "the " tag "'s " (if (= 1 pos) "first" "second") " indicator"
                                 (when-let [w (what [tag pos])] (str ", " w ","))
                                 " is written " (if (= " " v) "blank" (pr-str v))
                                 ", a value MARC 21 does not define: the source does not state it, and no value is guessed")})))
