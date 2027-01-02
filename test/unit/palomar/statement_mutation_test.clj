(ns palomar.statement-mutation-test
  "Does the fidelity audit see a statement written wrong? A Dublin Core or MODS
   output of a record with statements has a publisher, a place, an extent, a
   language or a subtitle altered, dropped or put in another element, and the
   audit must flag it where it passes the honest one (ADR 0192)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(def ^:private book
  (delay
    (first
     (:records
      (convert/to-wemi
       :unimarc {}
       (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"Unimarc\" type=\"Bibliographic\" id=\"ark:/12148/cb1234\">"
            "<leader>00000nam 2200027   45p </leader><controlfield tag=\"001\">FRBNF1</controlfield>"
            (apply str
                   (for [[tag & subs] [["101" "a" "fre" "c" "eng" "d" "ita"]
                                       ["200" "a" "Le pays" "e" "un essai" "f" "par A. Dupont"]
                                       ["205" "a" "2e édition"]
                                       ["210" "a" "Paris" "c" "Hetzel" "a" "Lyon" "c" "Vitte" "d" "1894" "e" "Tours" "g" "Mame"]
                                       ["215" "a" "320 p." "c" "ill." "d" "18 cm"]
                                       ["225" "a" "Bibliothèque bleue" "v" "38"]
                                       ["300" "a" "Une note"]]]
                     (str "<datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
                          (apply str (for [[c v] (partition 2 subs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>")))
            "</record>"))))))

(defn- swap [s a b] (-> s (str/replace a "\u0000") (str/replace b a) (str/replace "\u0000" b)))
(defn- put [a b] #(str/replace % a b))

(def ^:private mutations
  {:dc
   {:publisher-altered        (put "Hetzel<" "Hetzl<")
    :publisher-truncated      (put "Hetzel<" "Hetz<")
    :publisher-dropped        (put "  <dc:publisher>Hetzel</dc:publisher>\n" "")
    :publisher-as-contributor (put "<dc:publisher>Hetzel</dc:publisher>" "<dc:contributor>Hetzel</dc:contributor>")
    :publisher-invented       (put "</metadata>" "<dc:publisher>Mame</dc:publisher></metadata>")
    :publisher-twice          (put "</metadata>" "<dc:publisher>Hetzel</dc:publisher></metadata>")
    :place-as-publisher       (put "<dc:publisher>Hetzel</dc:publisher>" "<dc:publisher>Paris</dc:publisher>")
    :date-altered             (put "1894" "1849")
    :subtitle-altered         (put "un essai" "un essais")
    :subtitle-dropped         (put " : un essai" "")
    :subtitle-as-note         (put " : un essai</dc:title>" "</dc:title><dc:description>un essai</dc:description>")
    :extent-altered           (put "320 p." "230 p.")
    :extent-dropped           #(str/replace % #"  <dc:format>[^<]*</dc:format>\n?" "")
    :extent-partly-dropped    (put " ; 18 cm" "")
    :extent-as-note           (put "dc:format>" "dc:description>")
    :language-altered         (put "<dc:language>fre" "<dc:language>ger")
    :language-dropped         #(str/replace % #"  <dc:language>[^<]*</dc:language>\n?" "")
    :language-of-the-original (put "<dc:language>fre" "<dc:language>eng")
    :series-altered           (put "bleue" "rose")
    :series-dropped           #(str/replace % #"  <dc:description>Collection[^<]*</dc:description>\n?" "")}
   :mods
   {:publisher-altered        (put "Hetzel<" "Hetzl<")
    :publisher-dropped        (put "<publisher>Hetzel</publisher>" "")
    :publishers-swapped       #(swap % "Hetzel" "Vitte")
    :publisher-as-name        #(-> % (str/replace "<publisher>Hetzel</publisher>" "")
                                   (str/replace "</mods>" "<name><namePart>Hetzel</namePart></name></mods>"))
    :printer-as-publisher     (put "<originInfo eventType=\"manufacture\">" "<originInfo eventType=\"publication\">")
    :place-altered            (put "Paris" "Pariis")
    :place-dropped            (put "<place><placeTerm type=\"text\">Paris</placeTerm></place>" "")
    :places-swapped           #(swap % "Paris" "Lyon")
    :place-as-publisher       (put "<place><placeTerm type=\"text\">Paris</placeTerm></place>" "<publisher>Paris</publisher>")
    :place-moved              #(-> % (str/replace "<place><placeTerm type=\"text\">Paris</placeTerm></place>" "")
                                   (str/replace "<publisher>Mame" "<place><placeTerm type=\"text\">Paris</placeTerm></place><publisher>Mame"))
    :date-altered             (put "1894" "1849")
    :date-as-copyright        (put "dateIssued" "copyrightDate")
    :edition-altered          (put "2e édition" "3e édition")
    :subtitle-altered         (put "un essai" "un essais")
    :subtitle-dropped         (put "<subTitle>un essai</subTitle>" "")
    :subtitle-as-part         (put "subTitle>" "partName>")
    :title-and-subtitle-swapped #(swap % "Le pays" "un essai")
    :responsibility-dropped   #(str/replace % #"<note type=\"statement of responsibility\">[^<]*</note>" "")
    :responsibility-as-note   (put "<note type=\"statement of responsibility\">" "<note>")
    :extent-altered           (put "320 p." "230 p.")
    :extent-dropped           #(str/replace % #"<physicalDescription><extent>[^<]*</extent></physicalDescription>" "")
    :extent-as-form           (put "extent>" "form>")
    :language-altered         (put ">fre<" ">ger<")
    :language-dropped         #(str/replace % #"<language>.*?</language>" "")
    :language-of-the-original (put ">fre<" ">eng<")
    :language-of-the-summary-as-the-text-s (put "<language objectPart=\"summary\">" "<language>")
    :series-altered           (put "bleue" "rose")
    :series-as-host           (put "type=\"series\"" "type=\"host\"")
    :series-number-dropped    (put "<partNumber>38</partNumber>" "")}})

(defn- flagged [to]
  (let [a (fid/audit-record to @book)]
    (not-empty (concat (:unaccounted a) (:invented a) (get-in a [:roles :unaccounted])))))

(defn- mutated [to f]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [render] (comp f render)))]
      (flagged to))))

(deftest the-honest-export-passes
  (doseq [to [:dc :mods]] (is (nil? (flagged to)) (str to))))

(deftest the-audit-sees-a-statement-written-wrong
  (doseq [[to ms] mutations
          :let [out (:output (convert/export-records to [@book] {:with-proposals? true}))]
          [m f] ms]
    (is (not= out (f out)) (str [to m] " must change the output"))
    (is (some? (mutated to f)) (str [to m] " is not seen by the audit"))))
