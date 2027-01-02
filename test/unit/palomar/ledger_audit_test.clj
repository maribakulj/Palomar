(ns palomar.ledger-audit-test
  "ADR 0168: an exporter that keeps a ledger says, for each fact, where it
   wrote it or why not, and the audit checks each claim against the
   document. The ledger is no evidence: a fault of the exporter that its
   ledger follows is seen all the same."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.fidelity.ledger-audit :as ledger-audit]
            [palomar.ledger :as ledger]
            [palomar.plugins.marc21.export :as mex]
            [palomar.plugins.mods.export]
            [palomar.plugins.subjects]))

(defn- df [tag ind & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" (first ind) "\" ind2=\"" (second ind) "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>"))

(def ^:private book
  (delay
    (-> (convert/to-wemi
         :marc21 {}
         (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
              "<controlfield tag=\"001\">x1</controlfield>"
              (df "100" "1 " "a" "Hugo, Victor" "4" "aut")
              (df "245" "10" "a" "Un titre")
              (df "260" "  " "b" "Hetzel" "4" "pbl" "c" "1862")
              (df "505" "0 " "a" "Un sommaire")
              (df "520" "  " "a" "Un résumé")
              (df "650" " 0" "a" "Romans" "x" "Histoire")
              (df "700" "1 " "a" "Bayard, Émile" "4" "ill")
              (df "700" "1 " "a" "Doré, Gustave" "e" "cartooner.")
              "</record>"))
        :records first)))

(defn- audited [] (fid/audit-record :marc21 @book))

(deftest each-fact-has-its-place-or-its-loss
  (testing "every fact the audit checks is in the ledger, and the export is faithful"
    (let [a (audited)]
      (is (= :faithful (fid/verdict a)) (pr-str a))
      (is (= (:checked a) (+ (:present a) (:reported a))))))
  (testing "a place is the subfield the document holds, a loss names its fact"
    (let [l   (mex/export-ledger @book)
          of  (fn [p v] (some (fn [[[_ q w] e]] (when (= [p v] [q w]) e)) l))]
      (is (= [{:tag "700" :occurrence 1 :index 0 :code "a" :value "Doré, Gustave"}] (:at (of :canon/agent "Doré, Gustave"))))
      (is (= [{:tag "100" :occurrence 0 :index 1 :code "4" :value "aut"}] (:at (of :canon/relator "aut"))))
      (testing "a native of the description is written where the title read from it is"
        (is (= [{:tag "245" :occurrence 0 :index 0 :code "a" :value "Un titre"}]
               (:at (of :canon/title "Un titre")) (:at (of :marc21/f245_a "Un titre")))))
      (testing "the unread function term has no $4: its loss names it, and no other relator"
        (is (= [[:canon/relator "marc21:cartooner"]]
               (for [d (mex/export-losses @book)
                     :when (= :canon/relator (get-in d [:detail :loss/source-field]))
                     [_ p v] (ledger/facts-of d)]
                 [p v])))))))

(defn- broken
  "The audit of the export with the exporter's private `var-name` replaced."
  [var-name f]
  (with-redefs-fn {(ns-resolve 'palomar.plugins.marc21.export var-name) f} audited))

(defn- original [var-name] @(ns-resolve 'palomar.plugins.marc21.export var-name))

(deftest a-fault-the-ledger-follows-is-seen
  (testing "a value left out with no loss"
    (is (some #(= "Un sommaire" (:value %)) (:unaccounted (broken 'note-fields (constantly nil))))))
  (testing "a loss not declared"
    (is (= [{:predicate :canon/relator :value "marc21:cartooner"}]
           (map #(dissoc % :subject) (:unaccounted (broken 'unwritten-relators (constantly nil)))))))
  (testing "a value altered"
    (let [f (original 'datafields)
          a (broken 'datafields (fn [r] (map #(cond-> % (= "245" (:tag %)) (update-in [:subfields 0 :value] subs 0 5)) (f r))))]
      (is (= :flagged (fid/verdict a)))
      (is (some #(= "Un ti" (:value %)) (:invented a)))))
  (testing "a note written as one of another kind"
    (is (some #(= "Un résumé" (:value %)) (get-in (broken 'note-kind->tag {}) [:roles :unaccounted]))))
  (testing "a contributor written as a main entry"
    (let [f (original 'agent-fields)
          a (broken 'agent-fields (fn [& xs] (map #(update % :tag (fn [t] (get {"700" "100"} t t))) (apply f xs))))]
      (is (some #(= {:predicate :canon/agent :value "Bayard, Émile" :role :contributor} %) (get-in a [:roles :unaccounted]))))))

(deftest a-fault-the-reader-shares-is-seen
  (testing "a table the exporter and the reader both use, wrong in both: the
            audit has what MARC 21 says of its own"
    (let [m @#'palomar.plugins.subjects/marc21-schemes]
      (is (= :faithful (fid/verdict (audited))) "and the record is read before the fault")
      (with-redefs-fn {#'palomar.plugins.subjects/marc21-schemes (assoc m "2" "lcsh" "0" "mesh")
                       (ns-resolve 'palomar.plugins.marc21.export 'scheme->ind2) {"lcsh" "2" "mesh" "0"}}
        #(is (some (fn [x] (= "lcsh" (:value x))) (get-in (audited) [:roles :unaccounted]))))))
  (testing "a contributor written in a field of creators, read as a contributor"
    (is (nil? (ledger-audit/standard {:tag "100" :code "a"} {} :canon/title)))
    (is (= #{:creator} (:canon/role (ledger-audit/standard {:tag "100" :code "a"} {} :canon/agent))))))

(defn- altered [f]
  (with-redefs [convert/exporters (update-in convert/exporters [:marc21 :render] #(comp f %))] (audited)))

(deftest a-document-that-is-not-what-was-written-is-seen
  (testing "a function dropped is that agent's, whatever loss another agent's has"
    (is (= ["ill"] (map :value (:unaccounted (altered #(str/replace % "<subfield code=\"4\">ill</subfield>" "")))))))
  (testing "a field dropped is missing itself, not the ones after it"
    (is (= #{"Bayard, Émile" "ill"}
           (into #{} (comp (filter #(= "canon" (namespace (:predicate %)))) (map :value))
                 (:unaccounted (altered #(str/replace-first % #"<datafield tag=\"700\".*?</datafield>" "")))))))
  (testing "a subfield no fact claims is invented"
    (is (= [{:predicate :marc21/f700_c :value "Sir"}
            {:predicate :canon/agent :value "Doré, Gustave, Sir" :role :contributor}]
           (:invented (altered #(str/replace % "Doré, Gustave</subfield>" "Doré, Gustave</subfield><subfield code=\"c\">Sir</subfield>")))))))

(deftest one-number-of-two-headings-is-lost-where-it-is-lost
  (testing "INTERMARC 600 $3 of a subdivision, which identifies an element and no
            heading, is declared though another heading of the record has that
            number (BnF 34774792)"
    (let [r (first (filter #(= :bnf/cb34774792z (:id %))
                           (:records (convert/to-wemi :intermarc {} (slurp "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-victor-hugo-start1-max30.xml")))))]
      (is (some #(and (= :intermarc/f600_3 (get-in % [:detail :loss/source-field])) (= "11932770" (get-in % [:detail :loss/value :id])))
                (mex/export-losses r)))
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r)))))))

(deftest each-added-entry-of-one-name-keeps-its-own-function-term
  (testing "an author who is also illustrator and artist, in two 700s (DNB
            1419939270): the artist's was written with the illustrator's term"
    (let [r   (-> (convert/to-wemi
                   :marc21 {}
                   (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
                        "<controlfield tag=\"001\">x2</controlfield>"
                        (df "100" "1 " "a" "Hultsch, Nina" "e" "Verfasser" "4" "aut")
                        (df "245" "10" "a" "Un titre")
                        (df "700" "1 " "a" "Hultsch, Nina" "e" "Illustrator" "4" "ill")
                        (df "700" "1 " "a" "Hultsch, Nina" "e" "Künstler" "4" "art")
                        "</record>"))
                  :records first)
          out (mex/->marcxml r)]
      (is (str/includes? out "<subfield code=\"e\">Illustrator</subfield><subfield code=\"4\">ill</subfield>"))
      (is (str/includes? out "<subfield code=\"e\">Künstler</subfield><subfield code=\"4\">art</subfield>"))
      (is (= :faithful (fid/verdict (fid/audit-record :marc21 r)))))))

(deftest a-lost-kind-excuses-no-other-kind
  (testing "a subject of a kind MARC 21 has no field for is a topic, its kind
            declared lost; written as a place, it says what the source does not"
    (let [odd   (-> (convert/to-wemi
                     :marc21 {}
                     (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
                          "<controlfield tag=\"001\">x3</controlfield>"
                          (df "245" "00" "a" "Un titre") (df "650" " 4" "a" "Paris") "</record>"))
                    :records first
                    (update :assertions (partial mapv #(cond-> % (= :canon/subject-kind (:predicate %)) (assoc :value :of-no-field)))))
          f     (original 'subject-field)
          v     #(fid/verdict (fid/audit-record :marc21 odd))]
      (is (= :faithful (v)))
      (is (= :flagged (with-redefs-fn {(ns-resolve 'palomar.plugins.marc21.export 'subject-field) (fn [& xs] (assoc (apply f xs) 0 "651"))} v))))))

(defn- rec-of [from id & fields]
  (-> (convert/to-wemi
       from {}
       (if (= :marc21 from)
         (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader><controlfield tag=\"001\">" id "</controlfield>"
              (apply str fields) "</record>")
         (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" type=\"Bibliographic\" id=\"" id "\"><leader>00000nam  2200000   450 </leader>"
              "<controlfield tag=\"001\">" id "</controlfield>" (apply str fields) "</record>")))
      :records first))

(def ^:private parted
  (delay (rec-of :marc21 "x4"
                 (df "100" "1 " "a" "Hugo, Victor" "4" "aut")
                 (df "240" "10" "a" "Poems." "k" "Selections." "l" "English")
                 (df "245" "14" "a" "The annual report." "n" "Part 2," "p" "Finance")
                 (df "650" " 0" "a" "Romans" "0" "sh1")
                 (df "650" " 0" "a" "Drames" "0" "sh2")
                 (df "700" "1 " "a" "Bayard, Émile" "0" "(DE-588)1" "4" "ill")
                 (df "700" "1 " "a" "Doré, Gustave" "0" "(DE-588)2" "4" "art"))))

(defn- verdict-of [record] (fid/verdict (fid/audit-record :marc21 record)))

(defn- of-output [record f]
  (with-redefs [convert/exporters (update-in convert/exporters [:marc21 :render] #(comp f %))] (verdict-of record)))

(defn- of-fields
  "The verdict when the fields the exporter makes pass through `f`, which its
   ledger follows."
  [record f]
  (let [g (original 'datafields)] (with-redefs-fn {(ns-resolve 'palomar.plugins.marc21.export 'datafields) (comp f g)} #(verdict-of record))))

(defn- swapped
  "`fields` with the subfields `code` of the two fields `tag` exchanged, each
   with its facts."
  [tag code fields]
  (let [[a b] (filter #(= tag (:tag %)) fields)
        pick  (fn [f] (first (filter #(= code (:code %)) (:subfields f))))
        put   (fn [f p] (update f :subfields (partial mapv #(if (= code (:code %)) p %))))]
    (map #(cond (= a %) (put a (pick b)) (= b %) (put b (pick a)) :else %) fields)))

(deftest a-coord-is-of-the-value-of-its-field
  (is (= :faithful (verdict-of @parted)))
  (doseq [[tag code] [["700" "4"] ["700" "0"] ["650" "0"]]]
    (is (= :flagged (of-fields @parted (partial swapped tag code))) (str tag " $" code))))

(deftest a-part-keeps-the-code-of-its-source
  (doseq [[tag from to] [["245" "n" "p"] ["245" "p" "n"] ["240" "l" "k"] ["650" "a" "b"] ["650" "a" "w"]]]
    (is (= :flagged (of-fields @parted (partial map #(cond-> % (= tag (:tag %)) (update :subfields (partial mapv (fn [p] (cond-> p (= from (:code p)) (assoc :code to)))))))))
        (str tag " $" from " as $" to))))

(deftest what-no-fact-states-is-invented
  (doseq [[what f] {"a 008"               #(str/replace % "</leader>" "</leader><controlfield tag=\"008\">850423s1984</controlfield>")
                    "a 003"               #(str/replace % "</leader>" "</leader><controlfield tag=\"003\">DLC</controlfield>")
                    "a second 001"        #(str/replace % "</leader>" "</leader><controlfield tag=\"001\">y</controlfield>")
                    "another 001"         #(str/replace % ">x4<" ">x999<")
                    "the record twice"    #(when % (str % "\n" %))
                    "another encoding"    #(str/replace % " a22" "  22")
                    "a level of encoding" #(str/replace % #"u(.) 4500" "7$1 4500")
                    "245 ind2"            #(str/replace % "tag=\"245\" ind1=\"1\" ind2=\"4\"" "tag=\"245\" ind1=\"1\" ind2=\"0\"")
                    "100 ind1"            #(str/replace % "tag=\"100\" ind1=\"1\"" "tag=\"100\" ind1=\"0\"")
                    "700 ind2"            #(str/replace % "tag=\"700\" ind1=\"1\" ind2=\" \"" "tag=\"700\" ind1=\"1\" ind2=\"2\"")}]
    (is (= :flagged (of-output @parted f)) what)))

(deftest a-loss-the-user-is-not-given-accounts-for-nothing
  (is (= :faithful (verdict-of @book)))
  (with-redefs [convert/exporters (assoc-in convert/exporters [:marc21 :losses] (constantly []))]
    (is (= :flagged (verdict-of @book)))))

(deftest a-creator-is-no-publisher
  (let [r (rec-of :unimarc "u1" (df "200" "1 " "a" "Un titre") (df "700" "  " "a" "Petrov Jean"))]
    (is (= :faithful (verdict-of r)))
    (is (= :flagged (of-fields r (partial map #(cond-> % (= "100" (:tag %)) (-> (assoc :tag "260" :inds nil) (assoc-in [:subfields 0 :code] "b")))))))))

(deftest a-heading-stated-twice-is-one-main-entry
  (let [r (rec-of :marc21 "x5" (df "110" "2 " "a" "ACME") (df "110" "2 " "a" "ACME") (df "245" "10" "a" "Un titre"))]
    (is (= 1 (count (re-seq #"tag=\"110\"" (mex/->marcxml r)))))
    (is (= :faithful (verdict-of r)))))

(deftest a-thesaurus-named-in-2-may-be-the-indicators
  (is (= :faithful (verdict-of (rec-of :marc21 "x6" (df "245" "10" "a" "Un titre") (df "655" " 7" "a" "Periodicals" "2" "lcsh"))))))

(deftest a-coded-date-is-more-than-its-label
  (testing "the RDF view and Linked Art write the label: the bounds are declared lost"
    (let [src (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" type=\"Bibliographic\" id=\"ark:/12148/cb36297350g\"><leader>00000cam  22000002  45  </leader>"
                   "<controlfield tag=\"001\">FRBNF362973500000000</controlfield>" (df "245" "1 " "a" "Un titre")
                   (df "606" "  " "a" "Littérature" "z" "+* 1601......- 1700......+:XVIIe siècle:") "</record>")
          r   (first (:records (convert/to-wemi :intermarc {} src)))]
      (doseq [to [:ntriples :linked-art]]
        (is (some #(= :intermarc/f606_z (get-in % [:detail :loss/source-field])) (:loss (convert/export-records to [r] {}))) to)
        (is (= :faithful (fid/verdict (fid/audit-record to r))) to)))))

;; --- MODS (ADR 0260) ---------------------------------------------------------

(defn- mods-audited [] (fid/audit-record :mods @book))

(defn- mods-var [n] (ns-resolve 'palomar.plugins.mods.export n))

(defn- mods-broken
  "The audit of the MODS export with the result of its private `var-name`
   passed through `f`."
  [var-name f]
  (let [g @(mods-var var-name)]
    (with-redefs-fn {(mods-var var-name) (fn [& xs] (f (apply g xs)))} mods-audited)))

(deftest mods-each-fact-has-its-place-or-its-loss
  (let [a (mods-audited)
        l ((convert/ledger-of :mods) @book)
        of (fn [p v] (some (fn [[[_ q w] e]] (when (= [p v] [q w]) e)) l))]
    (is (= :faithful (fid/verdict a)) (pr-str a))
    (is (= (:checked a) (+ (:present a) (:reported a))))
    (testing "a place is a text or an attribute of the n-th top-level element"
      (is (= [{:tag "name" :occurrence 2 :index 0 :code "namePart" :value "Doré, Gustave"}] (:at (of :canon/agent "Doré, Gustave"))))
      (is (= [{:tag "subject" :occurrence 0 :index 0 :code "@authority" :value "lcsh"}] (:at (of :canon/subject-scheme "lcsh")))))))

(deftest mods-a-fault-the-ledger-follows-is-seen
  (testing "a note written as one of another kind"
    (is (some #(= "Un résumé" (:value %))
              (get-in (mods-broken 'note-elements (partial map #(assoc % :tag "note"))) [:roles :unaccounted]))))
  (testing "a value left out with no loss"
    (is (some #(= "Un sommaire" (:value %)) (:unaccounted (mods-broken 'note-elements (constantly nil))))))
  (testing "a contributor written with a creator's role"
    (let [role {:tag "role" :attrs [] :content [{:tag "roleTerm" :attrs [["type" "text"]] :content [{:text "creator" :facts []}]}]}]
      (is (= :flagged (fid/verdict (mods-broken 'agent-elements (partial map #(cond-> % (= "name" (:tag %)) (update :content conj role)))))))))
  (testing "a function left out, with no loss"
    (is (some #(= "marc21:cartooner" (:value %)) (:unaccounted (mods-broken 'relator-roles (constantly nil)))))))

(deftest mods-a-lost-kind-excuses-no-other-kind
  (testing "a term of no stated type is written as a topic, its kind declared
            lost; written as a place, it says what the source does not"
    (let [term (-> (convert/to-wemi
                    :marc21 {}
                    (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 i 4500</leader>"
                         "<controlfield tag=\"001\">x2</controlfield>"
                         (df "245" "00" "a" "Un titre") (df "653" "  " "a" "Paris") "</record>"))
                   :records first)
          part (mods-var 'subject-kind->part)
          v    #(fid/verdict (fid/audit-record :mods term))]
      (is (= :faithful (v)))
      (is (= :flagged (with-redefs-fn {part (assoc @part :topic (:place @part))} v))))))

(deftest an-attribute-is-escaped
  (testing "a quotation mark in a scheme's code does not end the attribute"
    (is (= "<subject authority=\"a&quot;b\"></subject>"
           (@(mods-var 'render) (@(mods-var 'el) "subject" [["authority" "a\"b"]]))))))

(def ^:private described
  (delay (rec-of :marc21 "x3"
                 (df "020" "  " "a" "9782070413119" "q" "broché")
                 (df "041" "0 " "a" "fre" "b" "eng")
                 (df "245" "04" "a" "Les misérables ;" "b" "Hernani /" "c" "Victor Hugo")
                 (df "260" "  " "a" "Paris :" "b" "Hetzel," "c" "1862")
                 (df "300" "  " "a" "2 vol. ;" "c" "18 cm")
                 (df "490" "0 " "a" "Une série ;" "v" "3")
                 (df "650" " 0" "a" "Romans" "x" "Histoire" "y" "19e siècle"))))

(deftest mods-each-text-and-attribute-says-what-the-record-does
  (let [out     (:output (convert/export-records :mods [@described] {}))
        verdict (fn [o] (with-redefs [convert/exporters (assoc-in convert/exporters [:mods :render] (constantly o))]
                          (fid/verdict (fid/audit-record :mods @described))))
        body    (second (re-find #"(?s)(<mods .*</mods>)" out))]
    (is (= :faithful (verdict body)) body)
    (doseq [[was is*] [["<publisher>Hetzel</publisher>" "<publisher>Paris</publisher>"]
                       ["<title>Hernani</title>" "<subTitle>Hernani</subTitle>"]
                       ["<nonSort>Les </nonSort><title>" "<title>Les "]
                       [" type=\"statement of responsibility\"" ""]
                       [" objectPart=\"summary\"" ""]
                       [" authority=\"iso639-2b\"" " authority=\"rfc3066\""]
                       [" type=\"isbn\"" ""]
                       ["type=\"isbn\"" "type=\"isbn\" invalid=\"yes\""]
                       [" displayLabel=\"broché\"" " displayLabel=\"relié\""]
                       [" type=\"series\"" " type=\"host\""]
                       ["<partNumber>3</partNumber>" ""]
                       ["2 vol. ; 18 cm" "2 vol. ; 19 cm"]
                       ["<topic>Histoire</topic><temporal>19e siècle</temporal>" "<temporal>19e siècle</temporal><topic>Histoire</topic>"]
                       ["</mods>" "  <typeOfResource manuscript=\"yes\"/>\n</mods>"]
                       ["<recordIdentifier>x3</recordIdentifier>" ""]]]
      (testing (str was " -> " is*)
        (is (str/includes? body was) body)
        (is (= :flagged (verdict (str/replace-first body was is*))))))))

(deftest mods-a-statement-is-in-its-own-elements
  (testing "a native value is written, or lost, with the parts read from it,
            several codes in one subfield included"
    (let [r (rec-of :marc21 "x4" (df "041" "0 " "a" "engfre") (df "245" "00" "a" "Un titre"))
          l ((convert/ledger-of :mods) r)
          e (some (fn [[[_ p v] e]] (when (= [:marc21/f041_a "engfre"] [p v]) e)) l)]
      (is (= #{"eng" "fre"} (into #{} (map #(get-in % [2 :value/fields :text])) (:through e))))
      (is (= :faithful (fid/verdict (fid/audit-record :mods r)))))))
