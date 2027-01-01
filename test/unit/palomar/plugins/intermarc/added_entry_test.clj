(ns palomar.plugins.intermarc.added-entry-test
  "An INTERMARC record's agents are its 1XX and 7XX headings, as the BnF's
   sheets define them: 100/101 and 110/111 the creators, 700-702 and
   710-712 the contributors, a person's name its `$a, $m`, a group's its
   `$a` and `$b` units. A heading whose function is a copy's (4010-4990: a
   former owner, a binder) names no agent of the resource; nor does a
   703 or a 713, a provenance (ADR 0104), unless its function is a
   participant's, 0920 (ADR 0270)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- field [tag & sfs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- record-of [main-function]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"InterMARC\" id=\"ark:/12148/cb30000001x\" type=\"Bibliographic\">"
       "<mxc:leader>00374n6 m 22000271h 45a </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF300000010000003</mxc:controlfield>"
       (field "100" "3" "10475951" "a" "Lancillotti" "m" "Carlo" "4" main-function)
       (field "245" "a" "Farmacopea")
       (field "700" "3" "10245174" "a" "Leeuw" "m" "Jacob" "4" "0680")
       (field "700" "3" "10245175" "a" "Berthauldt" "m" "François" "4" "0070")
       (field "701" "a" "Méon" "m" "Jean-François" "4" "1080")
       (field "710" "a" "France" "b" "Dépôt de la guerre" "4" "0360")
       (field "700" "a" "Vallotti" "m" "Francesco Antonio" "4" "4010")
       (field "710" "a" "Bibliothèque de la Sorbonne" "c" "Paris" "4" "4010")
       (field "703" "a" "Colbert" "m" "Jean-Baptiste" "4" "4010")
       (field "703" "3" "12028053" "a" "West" "m" "Cornel" "d" "1953-...." "4" "0920")
       (field "713" "a" "The Beatles" "4" "0920")
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private record (record-of "0070"))

(defn- agents [source]
  (let [r  (first (:records (convert/to-wemi :intermarc {} source)))
        as (:assertions r)
        role (into {} (keep #(when (= :canon/role (:predicate %)) [(:subject %) (:value %)])) as)]
    (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %)))
                  [(:value %) (role (:subject %))])
               as))))

(deftest added-entries-are-agents
  (is (= #{["Lancillotti, Carlo" :creator] ["Leeuw, Jacob" :contributor]
           ["Berthauldt, François" :contributor] ["Méon, Jean-François" :contributor]
           ["France. Dépôt de la guerre" :contributor]
           ["West, Cornel" :contributor] ["The Beatles" :contributor]}
         (agents record))))

(deftest a-copy-s-function-names-no-agent
  (testing "a former owner in a 100 is no creator either"
    (is (not-any? #(= "Lancillotti, Carlo" (first %)) (agents (record-of "4010"))))))

(deftest every-target-writes-them-faithfully
  (doseq [to [:dc :mods :marc21]]
    (testing (str "intermarc → " (name to))
      (let [out (:output (convert/convert {:from :intermarc :to to :source record}))]
        (is (str/includes? out "Leeuw"))
        (is (str/includes? out "West"))
        (testing "a former owner is one of the copy"
          (doseq [n ["Colbert, Jean-Baptiste" "Vallotti, Francesco Antonio"]]
            (case to
              :dc     (is (str/includes? out (str "<dc:description>Ancien possesseur : " n "</dc:description>")))
              :mods   (is (re-find (re-pattern (str "<copyInformation><note[^>]*>Ancien possesseur : " n)) out))
              :marc21 (is (re-find (re-pattern (str "tag=\"700\"[^\n]*" n "[^\n]*code=\"4\">fmo[^\n]*code=\"5\">FrPBN")) out)))))
        (is (str/includes? out "Dépôt de la guerre")))))
  (doseq [to [:dc :mods :marc21 :ntriples :linked-art]]
    (testing (str "intermarc → " (name to) " is faithful")
      (is (= :faithful (fid/verdict (fid/audit {:from :intermarc :to to :source record})))))))

(deftest a-person-heading-whose-part-repeats-states-no-name
  (testing "two $m in one 700: which forename is the person's is not said; a body's $b units are joined"
    (let [src (str/replace record "<mxc:subfield code=\"m\">Jacob</mxc:subfield>"
                           "<mxc:subfield code=\"m\">Jacob</mxc:subfield><mxc:subfield code=\"m\">Jan</mxc:subfield>")]
      (is (not= src record))
      (is (not-any? #(str/starts-with? (first %) "Leeuw") (agents src)))
      (is (some #{["France. Dépôt de la guerre" :contributor]} (agents src))))))
