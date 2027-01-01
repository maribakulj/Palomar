(ns palomar.plugins.events-unnamed-test
  "A formula that says the resource names no place or publisher (`[S.l.]`,
   `(S. l. n. d.)`, `s.n.`, `o. O.`, `Place of publication not identified`)
   names no entity: the graph targets make no Place and no Actor of it,
   Linked Art no Place and no Group, and the value is reported (ADR 0114)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.events :as events]))

(deftest the-unnamed-formulas-are-recognised
  (doseq [s ["[S.l.]" "S. l." "(S. l. n. d.)" "[S.l. :" "s.n.," "[s. n.]" "S.l.n.d." "o. O." "O.O."
             "[Place of publication not identified] :" "[publisher not identified]" "Sine loco"
             "[Lieu de publication non identifié]" "[éditeur non identifié]"
             "[Lugar de publicación no identificado] :" "[editor no identificado]" "[editorial no identificada]"
             "[Place not identified]" "[publisher unknown]" "[no publisher]"]]
    (is (events/unnamed? s) s))
  (doseq [s ["Paris" "Sl" "Leipzig" "Washington (D.C.)" "Snow" "Ohio" "New York" "Oo-sung" "Editorial Lugar" "Unknown Press"]]
    (is (not (events/unnamed? (events/clean s))) s)))

(deftest a-parenthesis-wrapping-the-value-goes
  (is (= "S. l. n. d." (events/clean "(S. l. n. d.)")))
  (is (= "S. l." (events/clean "(S. l.")))
  (is (= "Washington (D.C.)" (events/clean "Washington (D.C.) :"))))

(defn- marc-field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc [place publisher]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">unnamed1</controlfield>"
       (marc-field "245" "1" "0" "a" "Arrest")
       (marc-field "260" " " " " "a" place "b" publisher "c" "1750]")
       "</record></collection>"))

(defn- im-field [tag & sfs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(def ^:private intermarc
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"InterMARC\" id=\"ark:/12148/cb30000002x\" type=\"Bibliographic\">"
       "<mxc:leader>00374n6 m 22000271h 45a </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF300000020000003</mxc:controlfield>"
       (im-field "245" "a" "Arrest")
       (im-field "260" "a" "(S. l. n. d.)" "c" "[s. n.]")
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- audited [from src to]
  (let [r (first (:records (convert/to-wemi from {} src)))]
    [(:output (convert/convert {:from from :to to :source src}))
     (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))]))

(deftest an-unnamed-place-or-publisher-is-no-entity
  (doseq [[label from src] [["MARC21" :marc21 (marc "[S.l. :" "s.n.,")]
                            ["MARC21, in Spanish" :marc21 (marc "[Lugar de publicación no identificado] :" "[editor no identificado],")]
                            ["INTERMARC" :intermarc intermarc]]
          to [:ntriples :turtle :jsonld :crm :linked-art]]
    (testing (str label " -> " (name to))
      (let [[out verdict] (audited from src to)]
        (is (not (re-find #"E53_Place|E39_Actor|E74_Group|\"Place\"|\"Group\"" out)) out)
        (is (not (re-find #"(?i)\"[(\[]?s\.\s?[ln]\.?[)\]]?\"" out)) "the formula alone names nothing; it stands in the transcribed statement")
        (is (= :faithful verdict))))))

(deftest a-named-place-and-publisher-stay
  (let [out (:output (convert/convert {:from :marc21 :to :ntriples :source (marc "Paris :" "Didot,")}))]
    (is (str/includes? out "E53_Place"))
    (is (str/includes? out "\"Paris\""))
    (is (str/includes? out "\"Didot\""))))
