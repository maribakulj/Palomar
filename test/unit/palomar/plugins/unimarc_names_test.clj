(ns palomar.plugins.unimarc-names-test
  "A UNIMARC person's name is its entry element and the rest of the name,
   `$a, $b`, read within one field (ADR 0083): the INTERMARC reading of the
   same BnF record says \"Eaubonne, Gabriel-Joseph d'\" where the UNIMARC
   one said \"Eaubonne\", and every bibliographic target wrote the surname
   alone. Two authors of one record keep each their own forename. Its
   001 and 003 are read, as the INTERMARC ones are."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- unimarc [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbn1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFn1</mxc:controlfield>"
       "<mxc:controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cbn1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str (for [[tag & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"1\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private source
  (unimarc ["700" "3" "14981993" "a" "Eaubonne" "b" "Gabriel-Joseph d'" "4" "230"]
           ["701" "a" "Dupont" "b" "Jean" "f" "1900-1980"]
           ["701" "a" "Martin" "b" "Paule"]
           ["702" "a" "Anonyme"]))

(defn- agents [r]
  (let [as   (:assertions r)
        role (into {} (keep #(when (= :canon/role (:predicate %)) [(:subject %) (:value %)]) as))]
    (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %)))
                  [(:value %) (role (:subject %))])
               as))))

(deftest a-person-s-name-is-read-within-its-field
  (is (= #{["Eaubonne, Gabriel-Joseph d'" :creator] ["Dupont, Jean" :contributor] ["Martin, Paule" :contributor]
           ["Anonyme" :contributor]}
         (agents (first (:records (convert/to-wemi :unimarc {} source)))))))

(deftest an-alternative-responsibility-is-a-contributor
  (testing "a 701 or a 711 is the BnF's added entry, a contributor, as its INTERMARC 700 or 710 is (ADR 0129)"
    (let [r (first (:records (convert/to-wemi :unimarc {} (unimarc ["700" "a" "Gluck" "b" "Christoph Willibald von" "4" "570"]
                                                                   ["701" "a" "Moline" "b" "Pierre-Louis" "4" "570"]
                                                                   ["711" "a" "Congrès de musique" "4" "570"]))))]
      (is (= #{["Gluck, Christoph Willibald von" :creator] ["Moline, Pierre-Louis" :contributor]
               ["Congrès de musique" :contributor]}
             (agents r))))
    (let [out (:output (convert/convert {:from :unimarc :to :dc :source (unimarc ["700" "a" "Gluck" "b" "C." "4" "570"]
                                                                                 ["701" "a" "Moline" "b" "P." "4" "570"])}))]
      (is (str/includes? out "<dc:creator>Gluck, C.</dc:creator>") out)
      (is (str/includes? out "<dc:contributor>Moline, P.</dc:contributor>") out))))

(deftest the-record-s-numbers-are-read-as-the-intermarc-ones-are
  (is (= #{"FRBNFn1" "http://catalogue.bnf.fr/ark:/12148/cbn1"}
         (set (keep #(when (= :canon/identifier (:predicate %)) (:value %))
                    (:assertions (first (:records (convert/to-wemi :unimarc {} source)))))))))

(deftest every-target-writes-the-whole-name
  (doseq [[to written] [[:dc "<dc:creator>Eaubonne, Gabriel-Joseph d'</dc:creator>"]
                        [:mods "<namePart>Eaubonne, Gabriel-Joseph d'</namePart>"]
                        [:marc21 "<subfield code=\"a\">Eaubonne, Gabriel-Joseph d'</subfield>"]]]
    (testing (name to)
      (let [out (:output (convert/convert {:from :unimarc :to to :source source}))]
        (is (str/includes? out written) out)
        (is (str/includes? out "Martin, Paule"))
        (is (not (str/includes? out "Dupont, Paule")) "no forename of another field")))))

(deftest the-whole-name-is-audited-faithful
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to to :source source}))) (name to))))

(def ^:private namesakes
  "Two 702 of one family name, as BnF cb47277720g gives Josiah and John
   Boydell: one source value `Boydell` read in two fields (ADR 0097)."
  (unimarc ["700" "a" "Watson" "b" "Caroline" "4" "510"]
           ["702" "a" "Boydell" "b" "Josiah" "f" "1752-1817" "4" "650"]
           ["702" "a" "Boydell" "b" "John" "f" "1719-1804" "4" "650"]
           ["702" "a" "Boydell" "b" "John" "4" "070"]))

(deftest two-namesakes-are-two-agents
  (let [r (first (:records (convert/to-wemi :unimarc {} namesakes)))]
    (is (= #{["Watson, Caroline" :creator] ["Boydell, Josiah" :contributor] ["Boydell, John" :contributor]}
           (agents r)))
    (testing "each field keeps its own relator"
      (let [as   (:assertions r)
            name (into {} (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) [(:subject %) (:value %)]) as))]
        (is (= #{["Watson, Caroline" "ltg"] ["Boydell, Josiah" "pbl"] ["Boydell, John" "pbl"] ["Boydell, John" "aut"]}
               (set (keep #(when (= :canon/relator (:predicate %)) [(name (:subject %)) (:value %)]) as))))))))

(deftest two-namesakes-are-audited-faithful
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to to :source namesakes}))) (name to))))
