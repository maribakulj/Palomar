(ns palomar.bnf-further-notes-test
  "The notes of the BnF's records that say a thesis, an original, the place a coin was
   found, the words of an old imprint, the years of a survey, the faces of a coin (ADR
   0277, 0279): each is read with its kind, and written in every target."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.mxc :as x]
            [palomar.plugins.qualified :as qualified]))

(defn- notes [r] (mapv (juxt :value :coord) (qualified/values r :canon/note :canon/note-kind)))

(def ^:private said
  {:intermarc
   {["328" "0 " "a" "Th. doct." "b" "Philo. pol." "f" "Paris 7" "d" "1997" "k" "x"]           nil
    ["328" "0 " "k" "Texte remanié de" "a" "Th. doct." "b" "Philo. pol." "f" "Paris 7" "d" "1997"]
    ["Texte remanié de Th. doct. : Philo. pol. : Paris 7, 1997" :thesis]
    ["328" "0 " "a" "Th." "b" "Méd." "c" "Paris 12" "f" "Alfort" "d" "1978" "u" "30"]        ["Th. : Méd. : Paris 12 : Alfort, 1978 ; n° 30" :thesis]
    ["324" " 1" "k" "Fac-sim. de l'éd. de" "b" "Paris" "c" "J.-B. Dumoulin" "b" "Épinal" "c" "V. Collot" "d" "1876"]
    ["Fac-sim. de l'éd. de Paris : J.-B. Dumoulin ; Épinal : V. Collot, 1876" nil]
    ["324" "  " "a" "Fac-sim. du ms. autographe"]                                             ["Fac-sim. du ms. autographe" nil]
    ["317" "  " "d" "Fouilles de Suse"]                                                       ["Provenance : Fouilles de Suse" nil]
    ["369" "  " "a" "Bons lecteurs - À partir de 9 ans"]                                      ["Bons lecteurs - À partir de 9 ans" :audience]
    ["341" "11" "a" "[n°] 3 (yennayer 2966)" "u" "https://example.org/3.pdf" "d" "20220505"]
    ["Dernier numéro reçu au titre du dépôt légal : [n°] 3 (yennayer 2966) https://example.org/3.pdf (20220505)" nil]
    ["307" "  " "a" "DB2/RN11 (Dumas 1971)"]                                                  ["DB2/RN11 (Dumas 1971)" nil]
    ["333" "  " "a" "Numérotation d'année erronée"]                                           ["Numérotation d'année erronée" nil]
    ["354" "  " "a" "Jean Guillaume, docteur"]                                                ["Jean Guillaume, docteur" nil]
    ["890" "  " "n" "Nora Deschamps" "a" "Nora écrit des romans."]                            ["Biographie : Nora Deschamps : Nora écrit des romans." nil]
    ["829" "11" "l" "CD 1." "t" "Pigtown fling /" "f" "Leizime Brusoe ;" "t" "Lost Jimmie Whalen /" "f" "Lester Coffee"]
    ["CD 1. Pigtown fling / Leizime Brusoe ; Lost Jimmie Whalen / Lester Coffee" :contents]
    ["282" "  " "m" "1" "a" "ressource dématérialisée" "l" "12 min 11 s"]                     ["Durée : 12 min 11 s" nil]
    ["832" "  " "a" "Histoire de la traversée" "2" "SGE_OM"]                                  ["Histoire de la traversée" :abstract]
    ["326" "1 " "a" "Annuel" "d" "2011"]                                                      ["Annuel, 2011" :frequency]
    ["385" " 9" "k" "Dessin publié dans" "a" "Les dossiers n°3" "d" "1978" "r" "p. 1" "n" "https://example.org/a"]
    ["Dessin publié dans : Les dossiers n°3. - 1978, p. 1. https://example.org/a" nil]
    ["385" "11" "a" "A New Description of England" "d" "1724" "r" "38"]                       ["Extrait de : A New Description of England. - 1724, 38" nil]
    ["385" " 9" "k" "Ouvrage conservé sous la cote :" "t" "EST" "v" "QE-25-FOL"]              ["Ouvrage conservé sous la cote : EST, QE-25-FOL" :holding]
    ["260" "1 " "r" "A Paris, chez Estienne Michallet. M. DC. XCIII." "e" "Paris" "f" "Michallet, Étienne" "d" "1693"]
    ["Adresse transcrite : A Paris, chez Estienne Michallet. M. DC. XCIII." nil]
    ["331" "  " "n" "N° 1" "a" "Sarah" "e" "remix" "l" "4 min 6 s" "j" "Sly Johnson" "g" "S. Johnson, Composer" "g" "N. Vella, Composer"]
    ["N° 1. Sarah : remix (4 min 6 s) / Sly Johnson ; S. Johnson, Composer ; N. Vella, Composer" :contents]
    ["331" "  " "n" "10 bis" "a" "MINUETTO" "f" "C. P. E. Bach"]                               ["10 bis. MINUETTO / C. P. E. Bach" :contents]
    ["044" "  " "a" "a1958    " "a" "d1959" "b" "b1982"]
    ["Lever topographique : 1958 ; Lever photogrammétrique ou stéréographique : 1959" nil]
    ["044" "  " "a" "a1958 ; d1959"]                                                          ["Lever topographique : 1958 ; Lever photogrammétrique ou stéréographique : 1959" nil]
    ["044" "  " "b" "b1982"]                                                                  ["Dessin cartographique : 1982" nil]
    ["044" "  " "a" "a1968" "b" "a1978"]                                                      ["Minute : 1978" nil]
    ["545" " 1" "l" "Cavalier à droite"]                                                      ["Droit : Cavalier à droite" nil]
    ["545" "  " "t" "Roman Provincial Coinage, n° 940" "v" "RPC I, 940/7"]                    ["Roman Provincial Coinage, n° 940. RPC I, 940/7" nil]
    ["280" "  " "a" "1 monnaie" "p" "4,56 g"]                                                 ["Poids : 4,56 g" nil]
    ["259" "  " "a" "denier"]                                                                 ["Dénomination : denier" nil]
    ["285" "  " "f" "dessin" "j" "crayon graphite" "j" "gouache" "g" "calque"]                ["Technique et support : dessin : crayon graphite, gouache ; calque" nil]
    ["285" "  " "g" "pap"]                                                                    ["Technique et support : papier" nil]
    ["286" "  " "g" "fer"]                                                                    ["Matière et technique : fer" nil]
    ["286" "  " "f" "Reliure" "g" "vélin"]                                                    ["Matière et technique : Reliure : vélin" nil]
    ["286" "  " "g" "argent" "j" "frappe"]                                                    ["Matière et technique : argent ; frappe" nil]
    ["245" "1 " "a" "Higher ground" "e" "remix" "t" "4 min 20 s" "b" "Highway child" "t" "2 min"] ["Durées : Higher ground : remix (4 min 20 s) ; Highway child (2 min)" nil]
    ["522" "  " "a" "1" "t" "Tantôt sur les bords de la Seine"]                               ["Incipit : Tantôt sur les bords de la Seine" nil]
    ["257" "  " "n" "1" "i" "aud" "f" "FLAC" "h" "96 kHz"]                                    ["Fichiers : 1 aud, FLAC, 96 kHz" nil]}
   :unimarc
   {["328" " 0" "z" "Texte remanié de" "b" "Th. doct." "c" "Écon." "e" "Grenoble 2" "d" "1991"] ["Texte remanié de Th. doct. : Écon. : Grenoble 2, 1991" :thesis]
    ["328" "  " "a" "Thèse : Médecine : Paris : 1837"]                                        ["Thèse : Médecine : Paris : 1837" :thesis]
    ["329" "  " "a" "Il y a bien longtemps"]                                                  ["Il y a bien longtemps" :abstract]
    ["326" "  " "a" "Annuel" "b" "2011"]                                                      ["Annuel, 2011" :frequency]
    ["464" " 1" "v" "N° 1" "t" "Sarah (4 min 6 s)" "g" "S. Johnson, Composer"]                 ["N° 1. Sarah (4 min 6 s) ; S. Johnson, Composer" :contents]
    ["036" "  " "a" "1" "t" "Tantôt sur les bords"]                                           ["Incipit : Tantôt sur les bords" nil]}})

(deftest each-note-is-read-with-its-kind-and-written-everywhere
  (doseq [[fmt cases] said, [field want] cases :when want]
    (testing (pr-str fmt field)
      (let [r (x/record fmt ["245" "1 " "a" "Un titre"] ["200" "1 " "a" "Un titre"] field)]
        (is (some #{want} (notes r)) (pr-str (notes r)))
        (doseq [to x/targets]
          (is (= :faithful (x/verdict to r)) to)
          (is (str/includes? (str/replace (x/plain to r) #"&amp;|&#39;|&apos;" {"&amp;" "&" "&#39;" "'" "&apos;" "'"}) (first want)) to))))))

(deftest a-thesis-note-has-its-own-field
  (let [r    (x/record :intermarc ["245" "1 " "a" "Un titre"] ["328" "0 " "a" "Th." "b" "Méd." "c" "Paris" "d" "1837"])
        marc (x/out :marc21 r) mods (x/out :mods r)]
    (is (re-find #"tag=\"502\"[^>]*>\s*<subfield code=\"a\">Th. : Méd. : Paris, 1837<" marc))
    (is (str/includes? mods "<note type=\"thesis\">Th. : Méd. : Paris, 1837</note>"))
    (testing "and comes back of that kind"
      (doseq [[to doc] {:marc21 marc :mods mods}]
        (is (some #{["Th. : Méd. : Paris, 1837" :thesis]} (notes (first (:records (convert/to-wemi to {} doc))))) to)))
    (testing "elsewhere it is flagged"
      (is (= :flagged (x/verdict :marc21 r #(str/replace % "tag=\"502\"" "tag=\"504\"")))))))

(deftest a-filming-is-one-of-moving-images
  (doseq [[f9 want] {"hv  x" ["Tournage : (fr) Paris, BnF, 2010" nil] "idd o" nil} tag ["314" "315"]]
    (let [r (x/record :intermarc ["009" f9] ["245" "1 " "a" "Un titre"] [tag "3 " "p" "fr" "a" "Paris" "c" "BnF" "d" "2010"])]
      (is (= (some? want) (boolean (some #{want} (notes r)))) f9)
      (doseq [to x/targets] (is (= :faithful (x/verdict to r)) to)))))

(deftest a-survey-whose-letter-says-nothing-known-is-declared
  (doseq [[code v] [["a" "t1960"] ["a" "b1960"] ["b" "d1960"] ["a" "a1958 ; z1960"]]
          :let [r (x/record :intermarc ["245" "1 " "a" "Un titre"] ["044" "  " code v])]]
    (is (empty? (notes r)))
    (doseq [to x/targets] (is (= :faithful (x/verdict to r)) to)
           (is (contains? (set (map first (x/lost to r))) (keyword "intermarc" (str "f044_" code))) to))))

(deftest a-code-of-a-technique-is-no-word
  (let [r (x/record :intermarc ["245" "1 " "a" "Un titre"] ["285" "  " "f" "dessin" "j" "plu" "j" "gou" "g" "pav"])]
    (is (= ["Technique et support : dessin : gouache" nil] (first (notes r))))
    (doseq [to x/targets]
      (is (= :faithful (x/verdict to r)) to)
      (is (every? (set (map first (x/lost to r))) [:intermarc/f285_j :intermarc/f285_g]) to)
      (is (not= :faithful (x/verdict to r #(str/replace % "gouache" "gou"))) to))))

(deftest the-elements-beside-a-transcribed-address-are-read
  (let [r   (x/record :intermarc ["245" "1 " "a" "Un titre"]
                      ["260" "1 " "r" "A Paris, chez Estienne Michallet. M. DC. XCIII." "e" "Paris" "f" "Michallet, Étienne" "d" "1693"])
        m21 (x/out :marc21 r) mods (x/out :mods r)]
    (is (= {} (x/faults r)))
    (is (= ["__ $aParis :$bMichallet, Étienne,$c1693"] (x/marc m21 "260")))
    (is (str/includes? mods "<publisher>Michallet, Étienne</publisher>"))
    (is (str/includes? mods "<dateIssued>1693</dateIssued>"))
    (is (str/includes? (x/plain :ntriples r) "Michallet, Étienne"))))

(deftest a-place-and-a-date-each-in-the-others-place-are-neither
  (let [r (x/record :intermarc ["245" "1 " "a" "Un titre"] ["260" "1 " "r" "M. D. LXXXV. Florentiae" "d" "[Florence]" "e" "[1585]"])]
    (is (= {} (x/faults r)))
    (doseq [to x/targets]
      (is (not (re-find #"\[?Florence|\[1585" (x/plain to r))) to)
      (is (every? (set (map first (x/lost to r))) [:intermarc/f260_d :intermarc/f260_e]) to))))

(deftest a-printing-has-its-date
  (let [r (x/record :intermarc ["245" "1 " "a" "Un titre"] ["270" "  " "a" "Tananarive" "c" "Service géographique" "d" "1961"])]
    (is (= {} (x/faults r)))
    (is (= ["_3 $aTananarive :$bService géographique,$c1961"] (x/marc (x/out :marc21 r) "264")))
    (doseq [to (remove #{:dc} x/targets)] (is (str/includes? (x/plain to r) "1961") to))))

(deftest two-numberings-of-a-serial-are-each-stated
  (let [r (x/record :intermarc ["245" "1 " "a" "Un titre"]
                    ["255" "  " "a" "N° 1 (awilan 2963)" "b" "[n°] 3 (yennayer 2966)" "c" "N° 1 (été 2013)" "d" "[n°] 3 (2016)"])]
    (is (= {} (x/faults r)))
    (doseq [to (remove #{:dc} x/targets) t ["N° 1 (awilan 2963)-[n°] 3 (yennayer 2966)" "N° 1 (été 2013)-[n°] 3 (2016)"]]
      (is (str/includes? (x/plain to r) t) [to t]))))

(deftest the-coded-scale-and-coordinates-of-a-map
  (doseq [[fmt coded words title] [[:intermarc "042" ["256" "  " "a" "1:24 000" "c" "W 120°22'30\" - W 120°15' / N 41°30' - N 41°22'30\""] "245"]
                                   [:unimarc "123" ["206" "  " "b" "1:24 000" "d" "W 120°22'30\" - W 120°15' / N 41°30' - N 41°22'30\""] "200"]]
          :let [title [title "1 " "a" "Une carte"]
                code  [coded "0 " "a" "a" "b" "24000" "b" "25000" "d" "W1202230" "e" "W1201500" "f" "N0413000" "g" "N0412230"]
                r     (x/record fmt title code)]]
    (testing fmt
      (is (= {} (x/faults r)))
      (is (= ["1_ $aa$b24000$dW1202230$eW1201500$fN0413000$gN0412230" "1_ $aa$b25000"] (x/marc (x/out :marc21 r) "034")))
      (doseq [to (remove #{:dc} x/targets) :let [out (str/replace (x/plain to r) #"\\\"|&quot;" "\"")] t ["1:24 000" "W 120°22'30\" - W 120°15' / N 41°30' - N 41°22'30\""]]
        (is (str/includes? out t) [to t]))
      (testing "are said once when a field gives them in words"
        (let [r (x/record fmt title code words)]
          (is (= {} (x/faults r)))
          (is (= 1 (count (re-seq #"<coordinates>" (x/out :mods r)))))))
      (testing "moved to another subfield they are flagged"
        (is (= :flagged (x/verdict :marc21 r #(str/replace % "<subfield code=\"d\">W" "<subfield code=\"e\">W"))))))))

(deftest the-price-of-a-book-is-beside-its-number
  (let [r (x/record :intermarc ["020" "  " "a" "2-91-525529-6" "b" "br." "d" "108 EUR"] ["020" "  " "a" "978-2-91-525529-4"] ["245" "1 " "a" "Un titre"])]
    (is (= {} (x/faults r)))
    (is (= ["__ $a2915255296$qbr.$c108 EUR" "__ $a9782915255294"] (x/marc (x/out :marc21 r) "020")))
    (is (= :flagged (x/verdict :marc21 r #(-> % (str/replace "<subfield code=\"c\">108 EUR</subfield>" "")
                                              (str/replace "9782915255294</subfield>" "9782915255294</subfield><subfield code=\"c\">108 EUR</subfield>")))))))

(deftest each-price-is-of-the-number-before-it
  (let [r (x/record :intermarc ["020" "  " "a" "978-2-84425-524-2" "b" "livre du professeur" "d" "18 EUR" "a" "978-2-84425-451-1" "b" "pochette" "d" "9,50 EUR" "d" "12 CHF"]
                    ["245" "1 " "a" "Un titre"])]
    (is (= {} (x/faults r)))
    (is (= ["__ $a9782844255242$qlivre du professeur$c18 EUR" "__ $a9782844254511$qpochette$c9,50 EUR, 12 CHF"] (x/marc (x/out :marc21 r) "020")))
    (is (= :flagged (x/verdict :marc21 r #(-> % (str/replace "18 EUR<" "9,50 EUR<") (str/replace "9,50 EUR, 12 CHF" "18 EUR")))))))

(deftest the-work-a-text-was-translated-from
  (let [r (x/record :intermarc ["142" "10" "a" "From faith to faith" "e" "a daily guide to victory" "m" "français"] ["245" "1 " "a" "De la foi à la foi"])]
    (is (= {} (x/faults r)))
    (is (str/includes? (first (x/marc (x/out :marc21 r) "765")) "$tFrom faith to faith : a daily guide to victory"))
    (is (re-find #"(?s)<relatedItem type=\"original\"[^>]*>.*From faith to faith" (x/out :mods r)))))

(deftest an-abstract-says-who-wrote-it
  (let [r (x/record :intermarc ["245" "1 " "a" "X"] ["830" "  " "a" "Histoire du petit Poucet." "2" "Electre"])]
    (is (= {} (x/faults r)))
    (is (re-find #"tag=\"520\"[^\n]*<subfield code=\"c\">Electre<" (x/out :marc21 r)))))

(deftest a-number-of-an-image-is-no-address
  (let [r (x/record :unimarc ["200" "1 " "a" "X"] ["856" " 2" "u" "309500" "b" "Première de couverture"] ["856" "4 " "u" "http://gallica.bnf.fr/1"])]
    (is (= {} (x/faults r)))
    (is (= 1 (count (re-seq #"tag=\"856\"" (x/out :marc21 r)))))
    (is (not= :faithful (x/verdict :marc21 r #(str/replace % "http://gallica.bnf.fr/1" "309500"))))))

(deftest who-made-an-edition-is-beside-it
  (let [r (x/record :intermarc ["245" "1 " "a" "X"] ["250" "  " "a" "Nouv. éd." "f" "établie par Victor Del Litto"])]
    (is (= {} (x/faults r)))
    (is (re-find #"<subfield code=\"b\">établie par Victor Del Litto<" (x/out :marc21 r)))))

(deftest a-form-title-says-of-whom-where-and-when
  (let [r (x/record :intermarc ["245" "1 " "a" "X"] ["143" "  " "a" "Factum" "e" "Galbrun" "f" "J."]
                    ["743" "  " "a" "Factum" "e" "Lefebvre" "g" "armateur" "j" "1827"]
                    ["295" "1 " "a" "Viaggio in Italia" "v" "32"] ["297" "1 " "a" "Voyage en Italie" "v" "32"])]
    (is (= {} (x/faults r)))
    (doseq [t ["Galbrun" "J." "Lefebvre" "armateur" "1827" "Voyage en Italie"] to [:marc21 :mods :ntriples :linked-art]]
      (is (re-find (re-pattern (str "\\Q" t "\\E")) (x/out to r)) (str to " " t)))))

(deftest the-key-of-a-work-performed-is-in-its-title
  (let [r (x/record :intermarc ["245" "1 " "a" "X"] ["744" "  " "a" "Quatuors" "b" "Cordes" "k" "KV 589" "t" "Si bémol majeur"])]
    (is (= {} (x/faults r)))
    (is (re-find #"<subfield code=\"t\">Quatuors : Cordes : Si bémol majeur<" (x/out :marc21 r)))))
