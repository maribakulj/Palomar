(ns palomar.authorship-test
  "Who a record states made the whole of its resource (ADR 0220), whether the
   content is the author's own (ADR 0221), and the identity its own field gives
   each (ADR 0222), in the three MARC families and in the RDF view and Linked
   Art alike."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.isni :as isni]
            [palomar.plugins.authorship :as authorship]
            [palomar.plugins.contributions :as contributions]))

(defn- sf [[c v]] (str "<subfield code=\"" c "\">" v "</subfield>"))

(defn- df
  "`[tag code value ..]`, `tag` a string, or `\"041/1\"` with its first indicator."
  [[tag & cvs]]
  (let [[t i] (str/split tag #"/")]
    (str "<datafield tag=\"" t "\" ind1=\"" (or i " ") "\" ind2=\" \">" (str/join (map sf (partition 2 cvs))) "</datafield>")))

(defn- record [format leader & fields]
  (let [bnf? (not= :marc21 format)]
    (first
     (:records
      (convert/to-wemi format {}
                       (str (if bnf?
                              (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"" (name format) "\" type=\"Bibliographic\" id=\"ark:/12148/cb00000001x\">")
                              "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>")
                            "<leader>" leader "</leader>"
                            (if bnf? "<controlfield tag=\"003\">http://catalogue.bnf.fr/ark:/12148/cb00000001x</controlfield>"
                                "<controlfield tag=\"001\">x1</controlfield>")
                            (str/join (map df fields))
                            (if bnf? "</record>" "</record></collection>")))))))

(defn- im [type & fields] (apply record :intermarc (str "00842c0 m 22000272  45" type " ") fields))
(defn- um [type & fields] (apply record :unimarc (str "00000n" type "m  2200000   450 ") fields))
(defn- m21 [type & fields] (apply record :marc21 (str "00000n" type "m a2200000 a 4500") fields))

(defn- says
  "Name -> the set of `[placement code]` the graph states of it."
  [r]
  (reduce (fn [m {n :name us :uses}] (update m n (fnil into #{}) (map (juxt :in :code)) us)) {} (contributions/occurrences r)))

(defn- makers [r] (set (map :name (authorship/resource-makers r))))

(defn- linked-art [r] (json/read-str (first (str/split-lines (:output (convert/export-records :linked-art [r] {}))))))

(defn- la-makers [r] (set (map #(get % "_label") (get-in (linked-art r) ["created_by" "carried_out_by"]))))

(defn- faithful? [r]
  (every? #(= :faithful (fidelity/verdict (fidelity/audit-record % r [] {:with-proposals? false}))) [:ntriples :linked-art :dc :mods]))

(deftest the-main-authors-of-each-format
  (testing "UNIMARC 701 is the alternative responsibility, 702 the secondary"
    (let [r (um "a" ["200" "a" "T"] ["700" "a" "Un" "b" "Jean" "4" "070"] ["701" "a" "Deux" "b" "Paul" "4" "070"] ["702" "a" "Trois" "b" "Luc" "4" "070"])]
      (is (= #{"Un, Jean" "Deux, Paul"} (makers r) (la-makers r)))
      (is (= #{[:creation "070"]} ((says r) "Trois, Luc")))
      (is (faithful? r))))
  (testing "INTERMARC 700: an author beside the main entry of the same function, as the BnF converts it to a 701"
    (let [r (im "a" ["051" "a" "txt"] ["100" "a" "Un" "m" "Jean" "4" "0070"] ["245" "a" "T"] ["700" "a" "Deux" "m" "Paul" "4" "0070"])]
      (is (= #{"Un, Jean" "Deux, Paul"} (makers r) (la-makers r)))
      (is (faithful? r))))
  (testing "INTERMARC 700 of another function, or with no main entry, is a 702 there: a part"
    (let [song (im "c" ["051" "a" "ntm"] ["100" "a" "Un" "m" "Jean" "4" "0220"] ["245" "a" "T"] ["700" "a" "Deux" "m" "Paul" "4" "0070"])
          lone (im "a" ["051" "a" "txt"] ["245" "a" "T"] ["700" "a" "Deux" "m" "Paul" "4" "0070"])]
      (is (= #{"Un, Jean"} (makers song)))
      (is (= #{} (makers lone) (la-makers lone)))
      (is (= #{[:creation "0070"]} ((says song) "Deux, Paul") ((says lone) "Deux, Paul")))
      (is (every? faithful? [song lone]))))
  (testing "a MARC 21 700 is an added entry, and no more is said of it"
    (let [r (m21 "a" ["100" "a" "Un, Jean," "e" "author."] ["245" "a" "T"] ["700" "a" "Deux, Paul," "e" "author."])]
      (is (= #{"Un, Jean"} (makers r) (la-makers r)))
      (is (= #{[:creation "aut"]} ((says r) "Deux, Paul")))
      (is (faithful? r)))))

(deftest the-composer-of-a-film-did-not-make-the-film
  (doseq [r [(im "h" ["051" "a" "tdi"] ["245" "a" "T"] ["700" "a" "Un" "m" "Jean" "4" "0610"] ["700" "a" "Deux" "m" "Paul" "4" "0220"])
             (um "g" ["200" "a" "T"] ["702" "a" "Un" "b" "Jean" "4" "300"] ["702" "a" "Deux" "b" "Paul" "4" "230"])]]
    (is (empty? (makers r)))
    (is (every? #(= :creation (first %)) ((says r) "Deux, Paul")))
    (is (empty? (la-makers r)))
    (is (faithful? r))))

(deftest a-translation-is-read-from-its-codes
  (doseq [[why yes? r]
          [["INTERMARC 041 ind1 1" true (im "a" ["041/1" "a" "fre" "c" "eng"] ["245" "a" "T"])]
           ["INTERMARC 041 $c with no indicator" true (im "a" ["041" "a" "fre" "c" "eng"] ["245" "a" "T"])]
           ["INTERMARC 041 ind1 0" false (im "a" ["041/0" "a" "fre" "c" "eng"] ["245" "a" "T"])]
           ["INTERMARC 041, the original among the texts" false (im "a" ["041" "a" "fre" "a" "eng" "c" "eng"] ["245" "a" "T"])]
           ["UNIMARC 101 ind1 1" true (um "a" ["101/1" "a" "fre" "c" "eng"] ["200" "a" "T"])]
           ["UNIMARC 101 ind1 2, contains one" true (um "a" ["101/2" "a" "fre"] ["200" "a" "T"])]
           ["UNIMARC 101 ind1 0" false (um "a" ["101/0" "a" "fre"] ["200" "a" "T"])]
           ["MARC 21 041 ind1 1" true (m21 "a" ["041/1" "a" "eng" "h" "spa"] ["245" "a" "T"])]
           ["MARC 21 041 $h" true (m21 "a" ["041" "a" "eng" "h" "spa"] ["245" "a" "T"])]
           ["MARC 21 240 $l" true (m21 "a" ["240" "a" "Don Quijote." "l" "English"] ["245" "a" "T"])]
           ["MARC 21 240 $l, 041 ind1 0" false (m21 "a" ["041/0" "a" "engspa"] ["240" "a" "Works." "l" "English"] ["245" "a" "T"])]
           ["MARC 21 041 ind1 0 run together" false (m21 "a" ["041/0" "a" "engfre"] ["245" "a" "T"])]]]
    (is (= yes? (authorship/coded-translation? r)) why)))

(deftest the-author-of-the-original-is-related-to-its-translation
  (testing "no translator is named: the author did not make the translated text, and the record still relates him to it"
    (doseq [r [(im "a" ["041/1" "a" "fre" "c" "eng"] ["051" "a" "txt"] ["100" "a" "Un" "m" "Jean" "4" "0070"] ["245" "a" "T"])
               (um "a" ["101/1" "a" "fre" "c" "eng"] ["200" "a" "T"] ["700" "a" "Un" "b" "Jean" "4" "070"])
               (m21 "a" ["041/1" "a" "eng" "h" "fre"] ["100" "a" "Un, Jean," "e" "author."] ["245" "a" "T"])]]
      (is (empty? (makers r)))
      (is (empty? (la-makers r)))
      (is (= #{:related} (set (map first ((says r) "Un, Jean")))))
      (is (= ["Un, Jean"] (for [a (get (linked-art r) "attributed_by") x (get a "assigned")] (get x "_label"))))
      (is (faithful? r))))
  (testing "the same record with no code of translation: the text is his"
    (is (= #{"Un, Jean"} (makers (um "a" ["101/0" "a" "fre"] ["200" "a" "T"] ["700" "a" "Un" "b" "Jean" "4" "070"]))))))

(deftest a-recording-is-made-by-its-performers
  (let [r (im "g" ["051" "a" "prm"] ["100" "a" "Un" "m" "Jean" "4" "0220"] ["245" "a" "T"] ["701" "a" "Deux" "m" "Paul" "4" "1040"])]
    (is (empty? (makers r)))
    (is (= #{[:related "0220"]} ((says r) "Un, Jean")))
    (is (= #{[:creation "1040"]} ((says r) "Deux, Paul")))
    (is (faithful? r))))

(deftest the-audit-refuses-a-false-creator
  (let [r  (um "a" ["101/1" "a" "fre" "c" "eng"] ["200" "a" "T"] ["700" "a" "Un" "b" "Jean" "4" "070"])
        la (fn [o] (json/write-str (assoc (json/read-str o) "created_by" {"type" "Creation" "carried_out_by" [{"type" "Person" "_label" "Un, Jean"}]})))]
    (with-redefs [palomar.convert/exporters (update-in (var-get #'palomar.convert/exporters) [:linked-art :render] (fn [g] (comp la g)))]
      (is (= :flagged (fidelity/verdict (fidelity/audit-record :linked-art r [] {:with-proposals? false})))))))

;; --- identity -----------------------------------------------------------------

(deftest an-isni-is-read-whole-or-not-at-all
  (is (= "https://isni.org/isni/0000000122762442" (isni/iri "ISNI0000000122762442") (isni/iri "0000 0001 2276 2442")))
  (doseq [v ["ISNI0000000122762443" "ISNI0000000000000000" "0000000000000001" "IdKantar 506205" "506205" "ISNI" "" nil
             "b1a9c0e9-d987-4042-ae91-78d6a3267d69"]]
    (is (nil? (isni/iri v)) (pr-str v))))

(defn- persons [r] (set (for [e (:entities r) :when (str/starts-with? (str (:iri e)) "https://isni.org")] (:iri e))))

(deftest a-value-that-is-no-isni-names-nobody
  (doseq [v ["IdKantar 506205" "ISNI0000000000000000" "ISNI0000000122762443"]]
    (let [r (im "a" ["051" "a" "txt"] ["100" "a" "Un" "m" "Jean" "1" v "4" "0070"] ["245" "a" "T"])]
      (is (empty? (persons r)) v)
      (is (some #(and (= :identity/no-isni (:code %)) (str/includes? (:message %) v)) (:diagnostics r)) "the value is reported")
      (is (= #{"Un, Jean"} (la-makers r)) "he is still named")
      (is (faithful? r)))))

(deftest an-identifier-is-of-the-person-of-its-own-field
  (testing "Alexandre Dumas father (100, ISNI) and son (700, another number): two persons of one name"
    (let [r     (im "a" ["051" "a" "txt"]
                    ["100" "3" "11900929" "1" "ISNI0000000122762442" "a" "Dumas" "m" "Alexandre" "4" "0070"] ["245" "a" "T"]
                    ["700" "3" "11900930" "1" "ISNI0000000121377787" "a" "Dumas" "m" "Alexandre" "4" "0070"])
          nodes (map (comp :id :node) (contributions/occurrences r))
          made  (get-in (linked-art r) ["created_by" "carried_out_by"])]
      (is (= 2 (count (set nodes))))
      (is (= 2 (count made) (count (set (map #(get % "id") made)))))
      (is (= 1 (count (filter #(= "https://isni.org/isni/0000000122762442" (get % "id")) made))))
      (is (faithful? r))))
  (testing "an added entry that gives the same ISNI is the same person"
    (let [r (im "g" ["051" "a" "prm"] ["100" "1" "ISNI0000000122762442" "a" "Un" "m" "Jean" "4" "0220"] ["245" "a" "T"]
                ["701" "1" "ISNI0000000122762442" "a" "Un" "m" "Jean" "4" "1040"])]
      (is (= 1 (count (set (map (comp :id :node) (contributions/occurrences r))))))
      (is (faithful? r)))))

(deftest the-audit-compares-an-identity-with-its-field
  (let [r    (im "a" ["051" "a" "txt"] ["100" "1" "ISNI0000000122762442" "a" "Un" "m" "Jean" "4" "0070"] ["245" "a" "T"])
        with (fn [iri] (update r :entities (fn [es] (mapv #(if (str/starts-with? (str (:iri %)) "https://isni.org") (assoc % :iri iri) %) es))))
        why  (fn [x] (set (keep :reason (:misattributed (fidelity/audit-record :ntriples x [] {:with-proposals? false})))))]
    (is (not (contains? (why r) :identity)))
    (is (contains? (why (with "https://isni.org/isni/0000000121377787")) :identity) "another person's ISNI")
    (is (contains? (why (with "https://isni.org/isni/506205")) :identity) "no ISNI at all")))

(defn- work-ids [r] (set (map :id (filter #(= :lrmoo/F1_Work (:kind %)) (:entities r)))))

(deftest two-authors-of-one-name-are-not-proposed-one-work
  (let [of (fn [n] (um "a" ["200" "a" "Poésies"] ["700" "3" n "a" "Dumas" "b" "Alexandre" "4" "070"]))]
    (is (= 1 (count (work-ids (of "11900929")))))
    (is (= (work-ids (of "11900929")) (work-ids (of "11900929"))))
    (is (empty? (filter (work-ids (of "11900929")) (work-ids (of "11900930")))))))

;; --- one record in the BnF's two formats ----------------------------------------

(defn- ids [r k] (set (map :id (filter #(= k (:kind %)) (:entities r)))))

(deftest one-record-in-two-formats-has-one-expression
  (let [i (im "a" ["051" "a" "txt"] ["100" "3" "11900929" "a" "Un" "m" "Jean" "4" "0070"]
              ["145" "3" "12345678" "a" "Le titre uniforme"] ["245" "a" "Un titre"])
        u (um "a" ["200" "a" "Un titre"] ["500" "3" "12345678" "a" "Le titre uniforme"] ["700" "3" "11900929" "a" "Un" "b" "Jean" "4" "070"])]
    (doseq [k [:lrmoo/F3_Manifestation :lrmoo/F2_Expression :lrmoo/F1_Work]]
      (is (= 1 (count (ids i k))))
      (is (= (ids i k) (ids u k)) (name k)))
    (is (= #{:asserted} (set (for [r [i u] a (:assertions r) :when (= :lrmoo/R3_is_realised_in (:predicate a))] (:status a))))
        "the record links the title's authority: the Work is stated")
    (is (every? faithful? [i u]))))

;; --- performances ---------------------------------------------------------------

(deftest a-performance-is-no-publication
  (let [r (im "v" ["245" "a" "Aubade"] ["265" "a" "Anvers" "d" "19460221"] ["700" "a" "Poulenc" "m" "Francis" "1" "ISNI0000000122762442" "4" "0220"])]
    (is (empty? (filter #(= "lrmoo" (namespace (:kind %))) (filter :kind (:entities r)))))
    (doseq [to [:ntriples :linked-art] :let [{:keys [output loss]} (convert/export-records to [r] {})]]
      (is (str/blank? output) (name to))
      (is (some #(str/includes? (str (:message %)) "describes a performance") (concat loss (:diagnostics r))) (name to)))
    (is (str/includes? (:output (convert/export-records :dc [r] {})) "Aubade") "the targets that describe any resource still do")))

;; --- what Dublin Core and MODS write ----------------------------------------------

(deftest an-agent-of-a-copy-is-not-written-and-is-declared
  (doseq [r [(im "i" ["051" "a" "sti"] ["100" "a" "Bannel" "m" "Clément" "4" "4030"] ["245" "a" "Recueil"])
             (um "k" ["200" "a" "Recueil"] ["700" "a" "Bannel" "b" "Clément" "4" "390"])]
          to [:dc :mods :ntriples :linked-art]
          :let [{:keys [output loss]} (convert/export-records to [r] {})]]
    (is (not (str/includes? output "Bannel")) (name to))
    (is (some #(or (str/includes? (pr-str %) "Bannel") (#{:intermarc/f100_a :unimarc/f700_a} (get-in % [:detail :loss/source-field]))) loss)
        (str (name to) ": declared"))
    (is (faithful? r)))
  (testing "one function of the resource is enough"
    (is (str/includes? (:output (convert/export-records :dc [(um "k" ["200" "a" "R"] ["700" "a" "Un" "b" "Jean" "4" "390" "4" "600"])] {})) "Un, Jean"))))
