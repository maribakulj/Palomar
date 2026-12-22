(ns palomar.plugins.subjects-test
  "A subject is an indexing assertion on the canonical floor (ADR 0075): its
   heading on `:canon/subject`, qualified by kind, relation, scheme, authority
   id, ordered subdivisions and indexing source, read from the MARC21 and
   UNIMARC subject fields."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.mentions :as mentions]
            [palomar.model :as model]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">s1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Le livre</subfield></datafield>"
       (apply str fields)
       "</record></collection>"))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- unimarc [& fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbs1\" type=\"Bibliographic\">"
       "<mxc:leader>     cam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFs1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Le livre</mxc:subfield></mxc:datafield>"
       (apply str (for [[tag ind1 & sfs] fields]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- pivot [from src] (first (:records (convert/to-wemi from {} src))))

(defn- subjects
  "The record's subjects: heading -> its coords (a subdivision as
   `[order kind text]`, in order; a relator-like coord as its value)."
  [r]
  (let [live (remove model/out-of-force? (:assertions r))
        frag (into {} (keep #(when (and (= :canon/subject (:predicate %)) (string? (:value %))) [(:subject %) (:value %)])) live)]
    (reduce (fn [m a]
              (if-let [h (and (not= :canon/subject (:predicate a)) (frag (:subject a)))]
                (if (= :canon/subject-subdivision (:predicate a))
                  (update-in m [h :subdivisions] (fnil conj []) (let [f (:value/fields (:value a))] [(:order f) (:kind f) (:text f)]))
                  (assoc-in m [h (:predicate a)] (:value a)))
                m))
            (into {} (map (fn [h] [h {}])) (vals frag))
            live)))

(deftest a-marc21-subject-is-a-qualified-heading-on-the-floor
  (let [r  (pivot :marc21 (marcxml (field "650" " " "0" "a" "France" "x" "History" "y" "1789-1799."
                                          "0" "http://id.loc.gov/authorities/subjects/sh85051403")))
        s  (get (subjects r) "France -- History -- 1789-1799.")]
    (testing "the heading is one string, its subdivisions after its main part"
      (is (some? s) (pr-str (subjects r))))
    (testing "its kind, relation, scheme (second indicator) and authority id"
      (is (= :topic (:canon/subject-kind s)))
      (is (= :about (:canon/subject-relation s)))
      (is (= "lcsh" (:canon/subject-scheme s)))
      (is (= "http://id.loc.gov/authorities/subjects/sh85051403" (:canon/subject-id s))))
    (testing "its subdivisions, ordered, each with its kind"
      (is (= [[1 :topic "History"] [2 :period "1789-1799."]] (sort (:subdivisions s)))))
    (testing "asserted, evidenced by its field"
      (let [as (filter #(= :canon/subject (:predicate %)) (:assertions r))]
        (is (every? #(= :asserted (:status %)) as))
        (is (some #(seq (model/evidence-of %)) as))))))

(deftest each-marc21-subject-field-gives-its-kind-and-scheme
  (let [r (pivot :marc21 (marcxml (field "600" "1" "7" "a" "Hugo, Victor," "d" "1802-1885" "v" "Correspondence." "2" "gnd" "0" "(DE-588)118554727")
                                  (field "600" "3" "0" "a" "Bourbon, House of.")
                                  (field "610" "2" "0" "a" "Bibliothèque nationale (France)")
                                  (field "611" "2" "0" "a" "Congrès de Vienne" "d" "(1814-1815)")
                                  (field "630" "0" "0" "a" "Bible." "p" "Genesis")
                                  (field "648" " " "7" "a" "1900-1999" "2" "fast")
                                  (field "651" " " "0" "a" "Paris (France)")
                                  (field "653" " " "1" "a" "Dupont, Jean")
                                  (field "655" " " "7" "a" "Detective and mystery fiction." "2" "lcgft")
                                  (field "650" " " "4" "a" "Engraving" "5" "DLC")))
        s (subjects r)]
    (is (= {"Hugo, Victor, 1802-1885 -- Correspondence."           [:person :about "gnd" "(DE-588)118554727"]
            "Bourbon, House of."                                     [:family :about "lcsh" nil]
            "Bibliothèque nationale (France)"                        [:corporate :about "lcsh" nil]
            "Congrès de Vienne (1814-1815)"                          [:meeting :about "lcsh" nil]
            "Bible. Genesis"                                         [:work :about "lcsh" nil]
            "1900-1999"                                              [:period :about "fast" nil]
            "Paris (France)"                                         [:place :about "lcsh" nil]
            "Dupont, Jean"                                           [:person :about nil nil]
            "Detective and mystery fiction."                         [:genre :form "lcgft" nil]
            "Engraving"                                              [:topic :about nil nil]}
           (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id) c)]))))
    (testing "the indexing agency ($5) when the source states it"
      (is (= "DLC" (get-in s ["Engraving" :canon/subject-source]))))))

(deftest a-unimarc-subject-is-a-qualified-heading-on-the-floor
  (let [r (pivot :unimarc (unimarc ["606" " " "3" "11933281" "a" "Gravure" "y" "France" "z" "17e siècle" "2" "rameau"]
                                   ["600" "|" "3" "11907966" "a" "Hugo" "b" "Victor" "f" "1802-1885" "2" "rameau"]
                                   ["601" "1" "a" "Congrès de Vienne" "2" "rameau"]
                                   ["607" " " "a" "Paris (France)" "x" "Histoire" "2" "rameau"]
                                   ["608" " " "a" "Estampes" "z" "17e siècle" "2" "rameau"]
                                   ["610" "0" "a" "gravure sur cuivre"]))
        s (subjects r)]
    (is (= {"Gravure -- France -- 17e siècle"  [:topic :about "rameau" "11933281"]
            "Hugo, Victor, 1802-1885"          [:person :about "rameau" "11907966"]
            "Congrès de Vienne"                [:meeting :about "rameau" nil]
            "Paris (France) -- Histoire"       [:place :about "rameau" nil]
            "Estampes -- 17e siècle"           [:genre :form "rameau" nil]
            "gravure sur cuivre"               [:topic :about nil nil]}
           (into {} (for [[h c] s] [h ((juxt :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id) c)]))))
    (testing "UNIMARC's $y is a place and its $z a period (not MARC21's)"
      (is (= [[1 :place "France"] [2 :period "17e siècle"]] (sort (get-in s ["Gravure -- France -- 17e siècle" :subdivisions])))))))

(deftest a-subject-is-not-an-agent-of-the-record
  ;; ADR 0075, decision 8: a person or a body named as a subject never
  ;; becomes an agent occurrence
  (let [r (pivot :marc21 (marcxml (field "100" "1" " " "a" "Dupont, Jean")
                                  (field "600" "1" "0" "a" "Hugo, Victor")
                                  (field "610" "2" "0" "a" "Bibliothèque nationale (France)")))]
    (is (= ["Dupont, Jean"] (map :name (filter #(= :agent (:type %)) (mentions/mentions r)))))
    (is (= #{"Dupont, Jean"} (set (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) (:value %)) (:assertions r)))))))

(deftest a-record-with-no-subject-field-has-no-subject
  (let [r (pivot :marc21 (marcxml (field "500" " " " " "a" "A note.")))]
    (is (empty? (subjects r)))
    (is (not-any? #(str/starts-with? (str (:predicate %)) ":canon/subject") (:assertions r)))))
