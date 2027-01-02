(ns palomar.resource-facts-test
  "What a BnF record says of its resource, said as no more and no less in every
   target: a trade mark is no agent (ADR 0241), a performance is no publication
   (ADR 0240), the name of an actor holds no word of its function, each of
   several publishers is where and when its group says, a record that transcribes
   no publication is dated and placed by its codes (ADR 0244), a serial of no
   title proper has its key title (ADR 0242). Each output passes the audit, and
   the same output with the fault does not."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fidelity]
            [palomar.mentions :as mentions]
            [palomar.plugins.events :as events]
            [palomar.plugins.statements :as statements]))

(defn- record
  "The record of `fmt` of `leader` with the `fields`, `[tag value]` or `[tag
   inds code text ..]`."
  [fmt leader & fields]
  (first
   (:records
    (convert/to-wemi
     fmt {}
     (str "<record xmlns=\"info:lc/xmlns/marcxchange-v2\" format=\"" (name fmt) "\" type=\"Bibliographic\" id=\"ark:/12148/cb00000001x\">"
          "<leader>" leader "</leader><controlfield tag=\"001\">FRBNF1</controlfield>"
          (apply str (for [[tag inds & subs] fields]
                       (if (nil? subs)
                         (str "<controlfield tag=\"" tag "\">" inds "</controlfield>")
                         (str "<datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
                              (apply str (for [[c v] (partition 2 subs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield>"))))
          "</record>")))))

(def ^:private im-sound "00842c0 m 22000272  45g ")
(def ^:private im-text "00842c0 m 22000272  45a ")
(def ^:private im-show "00842c0 m 22000272  45v ")
(def ^:private um-text "00000nam 2200027   450 ")

(defn- out [to r] (:output (convert/export-records to [r] {})))
(defn- losses [to r] (:loss (convert/export-records to [r] {})))
(defn- lost-fields [to r] (set (map #(get-in % [:detail :loss/source-field]) (losses to r))))

(defn- verdict
  "The audit's verdict on `r` exported to `to`, `output` put in place of what
   the exporter writes."
  [to r output]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (cond-> real output (update-in [to :render] (fn [_] (constantly output))))]
      (fidelity/verdict (fidelity/audit-record to r [] {:with-proposals? false})))))

(defn- faithful? [r & targets]
  (doseq [to (or targets [:ntriples :linked-art :dc :mods])]
    (is (= :faithful (verdict to r nil)) (str to " " (pr-str (fidelity/audit-record to r [] {:with-proposals? false}))))))

(defn- document [r] (json/read-str (first (str/split-lines (out :linked-art r)))))

;; --- a trade mark -------------------------------------------------------------

(def ^:private marked
  [["245" "1 " "a" "Un disque" "d" "Enregistrement sonore"]
   ["260" "  " "a" "Paris" "c" "Barclay disques" "d" "1968"]])

(deftest a-trade-mark-is-no-agent
  (doseq [[what r] {"INTERMARC 723" (apply record :intermarc im-sound ["051" "  " "a" "prm"] (conj marked ["723" "  " "3" "13876507" "a" "Rice records"]))
                    "UNIMARC 716"   (record :unimarc "00000njm 2200027   450 " ["200" "1 " "a" "Un disque"] ["214" " 0" "a" "Paris" "c" "Barclay disques" "d" "1968"]
                                            ["716" "  " "3" "13876507" "a" "Rice records"])}
          :let [nt (out :ntriples r) node (second (re-find #"(?m)^(<[^>]+>) <[^>]*P190_has_symbolic_content> \"Rice records\"" nt))]]
    (testing what
      (is (not-any? #(= "Rice records" (:name %)) (mentions/mentions r)))
      (is (str/includes? (str node) "E33_Linguistic_Object") "a text about the resource")
      (is (str/includes? nt (str "P67i_is_referred_to_by> " node)))
      (is (str/includes? nt "\"Trade Mark\""))
      (is (not (re-find #"E13_Attribute_Assignment|E74_Group" nt)) "it did nothing, and is no body")
      (is (some #(and (= "Rice records" (get % "content")) (= "Trade Mark" (get-in % ["classified_as" 0 "_label"]))) (get (document r) "referred_to_by")))
      (is (str/includes? (out :mods r) "<note type=\"trade mark\">Rice records</note>"))
      (testing "Dublin Core has no element for one, and a description says what it is"
        (is (str/includes? (out :dc r) "<dc:description>Marque : Rice records</dc:description>")))
      (faithful? r)
      (testing "the audit sees a mark made a body, or another text called a mark"
        (let [la (out :linked-art r)]
          (is (not= :faithful (verdict :linked-art r (str/replace la "\"Rice records\"" "\"Rice reocords\"")))))))))

(deftest a-mark-keeps-what-qualifies-it
  (let [r (record :intermarc im-sound ["245" "1 " "a" "Jeu"] ["723" "  " "a" "Thomson TO7" "d" "1982-1984" "q" "ordinateurs"])]
    (is (str/includes? (out :ntriples r) "\"Thomson TO7 (1982-1984, ordinateurs)\""))
    (is (not-any? #{:intermarc/f723_a :intermarc/f723_d :intermarc/f723_q} (lost-fields :ntriples r)))
    (faithful? r)))

;; --- a performance ------------------------------------------------------------

(def ^:private show
  [["008" "960101s 1946                 frfre     b  001 "]
   ["245" "1 " "a" "Auprès de ma blonde" "d" "Spectacle"]
   ["250" "  " "a" "Reprise"]
   ["265" "  " "a" "Paris" "p" "fr" "c" "Théâtre de la Michodière" "n" "Yvonne Printemps" "d" "19460507"]])

(deftest a-performance-is-no-publication
  (let [r (apply record :intermarc im-show show) m (out :mods r) d (out :dc r)
        text "Représentation : Paris (fr) : Théâtre de la Michodière (Yvonne Printemps), 19460507"]
    (testing "MODS says where and when it was given, and that it was issued or made nowhere"
      (is (not (re-find #"<originInfo[ >](?!<dateOther type=\"performance\")" m)) m)
      (is (str/includes? m (str "<note type=\"venue\">" text "</note>")) m)
      (is (str/includes? m "<note type=\"version identification\">Reprise</note>")))
    (testing "Dublin Core as the BnF writes it: the year of the event the resource is, and the account of it"
      (is (str/includes? d "<dc:date>1946</dc:date>") d)
      (is (str/includes? d (str "<dc:description>" text "</dc:description>")) d)
      (is (not (str/includes? d "dc:publisher"))))
    (testing "no part of it is left out in silence"
      (is (contains? (lost-fields :mods r) :intermarc/f008))
      (faithful? r :dc :mods))
    (testing "the audit sees a theatre altered, a day dropped, a performance said to be published"
      (is (not= :faithful (verdict :mods r (str/replace m "Michodière" "Michaudière"))))
      (is (not= :faithful (verdict :mods r (str/replace m ", 19460507" ""))))
      (is (not= :faithful (verdict :dc r (str/replace d ", 19460507" ""))))
      (is (not= :faithful (verdict :mods r (str/replace m "</mods>" "<originInfo><dateIssued>1946</dateIssued></originInfo></mods>")))))))

(deftest a-performance-of-no-stated-day-has-its-coded-year
  (let [r (record :intermarc im-show ["008" "960101s 1995                 frfre     b  001 "] ["245" "1 " "a" "Un spectacle"]) m (out :mods r)]
    (is (= ["<originInfo><dateOther type=\"performance\" encoding=\"w3cdtf\">1995</dateOther></originInfo>"] (re-seq #"<originInfo.*?</originInfo>" m)) m)
    (faithful? r :dc :mods)))

;; --- who published, where -------------------------------------------------------

(deftest the-name-of-an-actor-is-its-name
  (doseq [[s n] {"[distrib. Abeille musique]" "Abeille musique" "Téléota [prod. délégué]" "Téléota" "X [éd., distrib.]" "X"
                 "distributed [...] by Softgold" "Softgold" "distrib. by Bandai" "Bandai" "Belin [diff.]" "Belin" "[Arrow films [distrib.]]" "Arrow films" "[20th century-Fox [prod.]]" "20th century-Fox" "[A] [B]" "A B" "X (prod., diff.)" "X"
                 "Les Films du losange [prod.]" "Les Films du losange" "Grasset :" "Grasset" "[S.n.]" "S.n."
                 ;; words of a name
                 "Éd. Fleurus" "Éd. Fleurus" "Diffusion generale de librairie" "Diffusion generale de librairie"
                 "Impr. Lussaud" "Impr. Lussaud" "Productions Loco" "Productions Loco" "EDP (Les Ulis)" "EDP (Les Ulis)"
                 "Vinyl France distribution" "Vinyl France distribution" "[éd.]" nil}]
    (is (= n (events/agent-name s)) s)))

(deftest a-function-word-is-in-no-actor-s-name
  (let [r  (record :intermarc im-sound ["245" "1 " "a" "T"]
                   ["260" "  " "a" "Paris" "c" "Téléota [prod. délégué]" "c" "[distrib. Abeille musique]" "d" "1998"])
        nt (out :ntriples r)]
    (is (re-find #"P190_has_symbolic_content> \"Téléota\"" nt))
    (is (re-find #"P190_has_symbolic_content> \"Abeille musique\"" nt))
    (is (not (re-find #"P190_has_symbolic_content> \"[^\"]*(Téléota prod|^distrib\. )" nt)))
    (is (re-find #"\"Paris : Téléota \[prod\. délégué\]" nt) "the statement keeps the words of the source")
    (faithful? r)
    (testing "the audit sees a function written in a name"
      (is (not= :faithful (verdict :ntriples r (str/replace nt "\"Téléota\"" "\"Téléota prod. délégué\"")))))))

(deftest each-publisher-is-where-its-group-says
  (let [r   (record :intermarc im-text ["051" "  " "a" "txt"] ["245" "1 " "a" "T"]
                    ["260" "  " "a" "Cambridge" "c" "Black Bear" "a" "Mainz" "c" "Schott" "d" "1997"])
        nt  (out :ntriples r) m (out :mods r)
        pub (filter #(= "Publishing" (get-in % ["classified_as" 0 "_label"])) (get (document r) "used_for"))]
    (is (= 1 (count (distinct (re-seq #"(?m)^<[^>]*F30_Manifestation_Creation[^>]*>" nt)))) "the edition is created once")
    (is (= 2 (count (re-seq #"F30_Manifestation_Creation[^>]*> <[^>]*P9_consists_of>" nt))) "by a part each")
    (is (empty? (re-seq #"(?m)^<[^>]*F30_Manifestation_Creation[^>]*> <[^>]*P7_took_place_at>" nt)))
    (testing "Linked Art: one Publishing each, with its place and the date"
      (is (= #{["Black Bear" "Cambridge" "1997"] ["Schott" "Mainz" "1997"]}
             (set (for [p pub] [(get-in p ["referred_to_by" 0 "content"]) (get-in p ["took_place_at" 0 "_label"])
                                (get-in p ["timespan" "identified_by" 0 "content"])])))))
    (is (= 2 (count (re-seq #"<originInfo>.*?<dateIssued>1997</dateIssued></originInfo>" m))) m)
    (is (str/includes? m "Cambridge</placeTerm></place><publisher>Black Bear</publisher><dateIssued>"))
    (faithful? r)
    (testing "the audit sees each publisher given the other's place"
      (let [swapped (fn [s re] (let [[x y] (distinct (map second (re-seq re s)))] (-> s (str/replace x "@@") (str/replace y x) (str/replace "@@" y))))]
        (is (not= :faithful (verdict :mods r (str/replace m #"(?s)Cambridge(.*?)Mainz" "Mainz$1Cambridge"))))
        (is (not= :faithful (verdict :ntriples r (swapped nt #"P9_consists_of> (<[^>]+>)"))) "RDF")
        (let [la (out :linked-art r)]
          (is (not= :faithful (verdict :linked-art r (-> la (str/replace "\"_label\":\"Cambridge\"" "\"_label\":\"@\"") (str/replace "\"_label\":\"Mainz\"" "\"_label\":\"Cambridge\"") (str/replace "\"_label\":\"@\"" "\"_label\":\"Mainz\"")))) "Linked Art"))))))

(deftest a-place-not-known-is-not-the-next-one-s
  (let [r (record :intermarc im-text ["051" "  " "a" "txt"] ["245" "1 " "a" "T"]
                  ["260" "  " "a" "[S.l.]" "c" "S.S.C." "a" "[France]" "c" "Ediciel" "a" "[S.l.]" "c" "Fisher-Price" "d" "1985"])]
    (is (= ["S.S.C." "Fisher-Price"] (map second (re-seq #"<originInfo><publisher>([^<]*)</publisher><dateIssued>1985</dateIssued></originInfo>" (out :mods r)))))
    (is (str/includes? (out :mods r) "[France]</placeTerm></place><publisher>Ediciel</publisher><dateIssued>1985<"))
    (faithful? r)))

(deftest publishers-of-one-place-are-one-group
  (is (nil? (events/part-groups [{:kind :place :text "Paris"} {:kind :agent :text "A"} {:kind :agent :text "B"} {:kind :date :text "1998"}])))
  (is (nil? (events/part-groups [{:kind :place :text "Paris"} {:kind :agent :text "A"} {:kind :place :text "[Paris]"} {:kind :agent :text "B"}])))
  (is (= 2 (count (events/part-groups [{:kind :place :text "[S.l.]"} {:kind :agent :text "A"} {:kind :place :text "[France]"} {:kind :agent :text "B"}]))))
  (is (= 3 (count (events/part-groups [{:kind :place :text "[S.l.]"} {:kind :agent :text "A"} {:kind :place :text "[France]"} {:kind :agent :text "B"}
                                       {:kind :place :text "[S.l.]"} {:kind :agent :text "C"}])))
      "one of three is in France, and it is said of no other"))

;; --- what only the codes say ------------------------------------------------------

(deftest the-period-a-coded-date-makes
  (let [p (fn [tag t a b] (:text (statements/coded-period {:locator {:tag tag} :parts (cond-> [{:kind :type :text t} {:kind :first :text a}] b (conj {:kind :second :text b}))})))]
    (is (= "1884-1886" (p "008" "m" "1884" "1886")))
    (is (= "1984" (p "008" "s" "1984" nil)))
    (is (= "1984-" (p "008" "c" "1984" "9999")))
    (is (= "1920-1960" (p "008" "s" "1920" "1960")) "a collection of papers")
    (is (= "1950-1959" (p "100" "f" "1950" "1959")))
    (is (= "1984" (p "100" "d" "1984" nil)))
    (is (nil? (p "008" "c" "18??" nil)))
    (is (nil? (p "008" "p" "1984" "1980")) "a distribution's")
    (is (nil? (p "100" "b" "1897" "19??")) "an end half known is not left out of the period")))

(deftest a-serial-of-no-imprint-is-dated-and-placed-by-its-codes
  (let [r  (record :intermarc "00460n05s02200027   45a " ["008" "261130d 1884 1944            frfre pxxx       "]
                   ["051" "  " "a" "txt"] ["245" "1 " "a" "La Gazette"])
        nt (out :ntriples r) doc (document r)]
    (is (re-find #"P82_at_some_time_within> \"1884-1944\"" nt))
    (is (re-find #"F30_Manifestation_Creation[^>]*> <[^>]*P7_took_place_at> <[^>]*E53_Place" nt))
    (is (= "Publishing" (get-in doc ["used_for" 0 "classified_as" 0 "_label"])) "a printed text is published")
    (is (= "FR" (get-in doc ["used_for" 0 "took_place_at" 0 "_label"])))
    (faithful? r)))

(deftest a-transcribed-date-is-the-one-stated
  (let [r (record :intermarc im-text ["008" "150506s 1894                 frfre     b  001 "] ["245" "1 " "a" "T"] ["260" "  " "a" "Paris" "c" "A" "d" "[ca 1894]"])
        nt (out :ntriples r)]
    (is (= ["[ca 1894]"] (map second (re-seq #"P82_at_some_time_within> \"([^\"]*)\"" nt))))
    (faithful? r)))

(deftest a-coded-year-that-may-be-another-event-s-dates-no-publication
  (doseq [d ["1984 (DL)" "cop. 1984" "P 1984" "impr. 1984"]
          :let [r (record :intermarc im-text ["008" "150506s 1984                 frfre     b  001 "] ["245" "1 " "a" "T"] ["260" "  " "a" "Paris" "c" "A" "d" d])
                e (re-find #"(?m)^(<[^>]*F30_Manifestation_Creation[^>]*>) <[^>]*P4_has_time-span>" (out :ntriples r))]]
    (is (nil? e) d)
    (is (contains? (lost-fields :ntriples r) :intermarc/f008))
    (faithful? r)))

(deftest a-formula-for-no-date-leaves-the-coded-one
  (let [r (record :intermarc im-text ["008" "150506s 1894                 frfre     b  001 "] ["245" "1 " "a" "T"] ["260" "  " "a" "Paris" "c" "A" "d" "[s.d.]"])]
    (is (re-find #"P82_at_some_time_within> \"1894\"" (out :ntriples r)))
    (faithful? r)))

(deftest a-resource-that-may-not-be-published-is-not-said-to-be
  (testing "photographs of no imprint: their country and date are statements, no event Linked Art could name"
    (let [r (record :intermarc "00360n64c 2200027   45i " ["008" "030729s 1985                 frund     b      "] ["051" "  " "a" "sti"] ["245" "1 " "a" "Photographies"])
          doc (document r) ss (into {} (for [s (get doc "referred_to_by")] [(get-in s ["classified_as" 0 "_label"]) (get s "content")]))]
      (is (nil? (get doc "used_for")))
      (is (= "FR" (ss "Country of Publication or Production")))
      (is (= "1985" (ss "Date of Publication or Production")))
      (faithful? r)))
  (testing "a manuscript is produced"
    (let [r (record :intermarc "00257n94c 2200027   45t " ["008" "131218s 1920 1968            frfre     b      "] ["051" "  " "a" "txt"] ["245" "1 " "a" "Papiers"])]
      (is (= "Production" (get-in (document r) ["used_for" 0 "classified_as" 0 "_label"])))
      (faithful? r))))

;; --- a title, and the source of a loss ----------------------------------------------

(deftest a-serial-of-no-title-proper-has-its-key-title
  (doseq [r [(record :intermarc im-text ["222" " 0" "a" "La *Gazette de Compiègne" "b" "1884-1886"])
             (record :unimarc um-text ["540" "1 " "a" "La *Gazette de Compiègne"])]]
    (is (str/includes? (out :dc r) "<dc:title>La Gazette de Compiègne</dc:title>"))
    (is (str/includes? (out :mods r) "<nonSort>La </nonSort><title>Gazette de Compiègne</title>"))
    (is (str/includes? (out :ntriples r) "\"La Gazette de Compiègne\""))
    (is (= "La Gazette de Compiègne" (get (document r) "_label")))
    (faithful? r))
  (testing "a record that has a title proper keeps it first, and has its key title too"
    (let [r (record :intermarc im-text ["222" " 0" "a" "Gazette"] ["245" "1 " "a" "La Gazette de Compiègne"])]
      (is (= ["La Gazette de Compiègne" "Gazette"] (map second (re-seq #"<dc:title>([^<]*)" (out :dc r)))))
      (faithful? r))))

(deftest a-loss-names-the-field-of-the-source
  (let [r (record :intermarc im-text ["008" "150506s 1894                 frfre     b  001 "] ["041" "  " "a" "fre" "c" "eng"]
                  ["245" "1 " "a" "T" "f" "par A"] ["250" "  " "a" "2e éd."] ["256" "  " "a" "1:80 000"]
                  ["260" "  " "a" "Paris" "c" "A" "d" "1894"])
        u (record :unimarc um-text ["101" "1 " "a" "fre" "c" "eng"] ["102" "  " "a" "FR"] ["200" "1 " "a" "T" "f" "par A"] ["207" " 0" "a" "No 1"])]
    (is (every? (lost-fields :dc r) [:intermarc/f245_f :intermarc/f250_a :intermarc/f256_a :intermarc/f260_a :intermarc/f008]))
    (is (every? (lost-fields :dc u) [:unimarc/f200_f :unimarc/f207_a :unimarc/f102_a]))
    (testing "the language of the original is said (ADR 0272)"
      (is (str/includes? (out :dc r) "<dc:description>Langue de l'original : eng</dc:description>"))
      (is (not-any? :intermarc/f041_c (map #(lost-fields % r) [:dc :mods]))))))

(deftest the-authority-number-of-an-element-is-lost-under-its-own-field
  (let [r (record :intermarc im-text ["245" "1 " "a" "T"] ["606" "  " "3" "11937439" "a" "Négociations collectives" "3" "11932145" "y" "Italie"])]
    (is (str/includes? (out :mods r) "<topic valueURI=\"http://catalogue.bnf.fr/ark:/12148/cb11937439") "MODS has its record's ARK")
    (doseq [to [:dc :linked-art]]
      (is (contains? (lost-fields to r) :intermarc/f606_3) (str to)))
    (is (str/includes? (out :ntriples r) "\"11937439\"") "RDF writes it, on the node of its element")
    (faithful? r)))

;; --- what a class has no property for --------------------------------------------

(deftest the-subject-of-a-program-is-assigned-to-it
  (let [r (record :intermarc "00842c0 m 22000272  45s " ["051" "  " "a" "ntc"] ["245" "1 " "a" "T"] ["606" "  " "3" "11932700" "a" "Renards"])
        d (document r)
        a (fn [d] (for [x (get d "attributed_by") :when (= "about" (get x "assigned_property"))] (get-in x ["assigned" 0 "_label"])))]
    (is (= "DigitalObject" (get d "type")))
    (is (nil? (get d "about")) "the schema of a program has no such property (ADR 0243)")
    (is (= ["Renards"] (a d)))
    (faithful? r :linked-art)
    (is (not= :faithful (verdict :linked-art r (str/replace (out :linked-art r) "\"Renards\"" "\"Loups\""))))))

;; --- what is a publisher's heading, and a number's part --------------------------

(deftest the-headings-of-the-publisher-are-agents-of-every-target
  (let [r (record :intermarc im-text ["051" "  " "a" "txt"] ["245" "1 " "a" "T"] ["260" "  " "a" "Paris" "c" "A" "d" "1763"]
                  ["727" "  " "3" "15366429" "a" "Aubert" "d" "17..?-17.." "e" "imprimeur" "4" "3060"]
                  ["730" "  " "3" "15334801" "a" "France" "b" "Dépôt de la guerre" "4" "3250"]
                  ["732" "  " "3" "13191113" "a" "Propriétaire" "4" "4010"])
        u (record :unimarc um-text ["200" "1 " "a" "T"] ["210" "  " "a" "Paris" "c" "A" "d" "1763"]
                  ["702" " |" "3" "15366429" "a" "Aubert" "f" "17..?-17.." "c" "imprimeur" "4" "610"]
                  ["712" "02" "3" "15334801" "a" "France" "b" "Dépôt de la guerre" "4" "650"])
        names (fn [x] (re-seq #"<name type=\"[a-z]+\"[^>]*><namePart>[^<]*</namePart>(?:<namePart type=\"date\">[^<]*</namePart>)?<role><roleTerm[^>]*>[^<]*" (out :mods x)))]
    (is (= ["Aubert, imprimeur (17..?-17..)" "France. Dépôt de la guerre"] (map second (re-seq #"<dc:contributor>([^<]*)<" (out :dc r)))))
    (is (= 2 (count (names r))))
    (is (= (names u) (names r)) "as in the UNIMARC of the same record: a printer, a publisher")
    (testing "who owned a copy is an agent of none, and is said of the copy"
      (is (not-any? #(str/includes? (second %) "Propriétaire") (re-seq #"<dc:(?:contributor|creator)>([^<]*)<" (out :dc r))))
      (is (str/includes? (out :dc r) "<dc:description>Ancien possesseur : Propriétaire</dc:description>"))
      (is (not (re-find #"<name[^>]*><namePart>Propriétaire" (out :mods r)))))
    (faithful? r)))

(deftest a-qualifier-before-its-number-is-that-number-s
  (let [m (out :mods (record :intermarc im-sound ["028" "  " "e" "Pathé-Baby" "b" "chapitre 1" "a" "4008" "b" "chapitre 2" "a" "4009"] ["245" "1 " "a" "Cow-boy"]))]
    (is (str/includes? m "<part><text>chapitre 1</text></part><identifier>4008</identifier>") m)
    (is (str/includes? m "<part><text>chapitre 2</text></part><identifier>4009</identifier>") m))
  (testing "one after its number is that number's, as the field defines it"
    (let [m (out :mods (record :intermarc im-sound ["028" "  " "a" "4008" "b" "CD 1" "a" "4009" "b" "CD 2"] ["245" "1 " "a" "T"]))]
      (is (str/includes? m "<part><text>CD 1</text></part><identifier>4008</identifier>") m))))
