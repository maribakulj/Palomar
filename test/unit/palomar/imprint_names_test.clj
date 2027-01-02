(ns palomar.imprint-names-test
  "A Place and an actor of an imprint are stated only of a text that is a plain name
   (ADR 0295); what is not is transcribed, and what it identifies nobody by is declared."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.marc-source :as s]
            [palomar.plugins.events :as events]
            [palomar.plugins.imprint-names :as imprint-names]
            [palomar.plugins.lrmoo.description :as description]))

(def ^:private phrases-of-place
  ["impr. en Espagne" "Impr. en Italie" "puis Chicago" "puis (4, rue de Gramont, 75002)" "Paris, Masson" "Cahors, impr. Coueslant"
   "De l'imprimerie de Charles Chappelain, ruë des Carmes" "@c" "Printed in Italy" "Imprimé en Chine" "IMPRIMÉ EN CHINE" "Gedruckt in Leipzig"
   "Stampato in Italia" "Impreso en México" "Wydrukowano w Polsce" "Paris 75008" "Lieux divers" "In Venetia" "À Paris" "Paris et Bruxelles"
   "Paris ?" "S. l" "À Amsterdam" "Te Leyden" "Paris, R. Julliard" "Mutinae [modènè]" "In's Graven-Hage" "Chicago, New York" "Publié par Gérard Jollain" "Londres : Nourse"])

(def ^:private phrases-of-agent
  ["Lyon chez Brunet" "Philippe Pigouchet pour Simon Vostre" "Published by D. Hale." "Pub. by the Society" "Druck von F. Feldhuss"
   "For the author" "Hachette : distributed by Tin Tin" "fait par Jean" "chez l'auteur" "impr. de L. Parent" "vendu par Jean Petit"
   "Stampato da Giovanni" "se vend à Paris" "25 rue Surcouf" "Tipografia di X per conto dell'autore" "@" "Éditeurs divers"
   "S.n." "publisher not identified" "apud C. Bilanconum" "venundantur ab Joanne Parvo" "nakładem Uniwersytetu Jagiellońskiego" "Juventa Verlag ein Imprint der Beltz Verlagsgruppe"
   "Cambridge University Press in association with the Open University" "Warszawa, Kraków" "bey M. Hubert" "A. & G. Way, printers"
   "Xin hua shu dian jing xiao" "宛委山堂藏板" "刻書者不詳" "въ Университетской типографіи, у Н. Новикова" "वितरक सूर्य प्रकाशन"])

(deftest a-phrase-names-nothing
  (doseq [p phrases-of-place] (is (nil? (events/place-name p)) p))
  (doseq [a phrases-of-agent] (is (nil? (events/agent-name a)) a)))

(deftest a-plain-name-is-one
  (doseq [p ["Paris" "[Paris]" "Aix-en-Provence" "New York" "Cambridge, Mass." "Cambridge (Mass.)" "Bruges (Belgique)" "Rothenburg ob der Tauber"
             "L'Haÿ-les-Roses" "Saint-Denis" "St. Louis, Mo." "Washington, D.C." "Le Mans" "Αθήνα" "Łódź" "Noisy-sur-École" "Villeneuve d'Ascq"
             "서울" "دمشق" "南京" "ירושלים" "Đà nẵng" "He fei" "Bei jing" "Qui Nhon" "al-Kuwayt" "17-Saint-Jean-d'Angély" "59-Roubaix" "K. Polis" "Frankfurt/Main"
             "Halle a. S." "College Station, Tex." "Šenov u Ostravy"]]
    (is (some? (events/place-name p)) p))
  (doseq [a ["Gallimard" "A. Colin" "Presses universitaires de France" "Hachette livre" "l'Harmattan" "les Belles lettres" "P.U.F."
             "Centre for Policy Studies" "Philipp von Zabern" "J. Ferenczi et fils" "Harvard university press" "Société française de photographie"
             "W. Heinemann, ltd." "Impr. nationale" "Hachette diffusion" "Imprimerie Royale" "CBS (Europe)"
             "Iwanami shoten" "Livraria Duas cidades" "Droit de cité" "SE-UNSA" "Издательство восточной литературы" "双葉社" "دار الآداب" "הוצאת עם עובד"
             "Farrar, Straus & Giroux" "Gruner + Jahr" "CBS/FOX" "Antenne 2" "le Clou dans le fer" "Hội nhà văn" "BoD - Books on Demand" "Reclam, Philipp"
             "Key Publishing s.r.o." "Königshausen u. Neumann" "C.H.Beck" "Publie.net" "Dept. of History, Ball State University" "Изд-во Уральского университета"
             "Bund Naturschutz in Bayern" "Leibniz-Zentrum für Archäologie" "btb" "Garland Pub." "Springer-Verl." "libr. Gallimard"]]
    (is (some? (events/agent-name a)) a)))

(defn- actors-and-places
  "The names `r` gives the places and the actors of its graph."
  [r]
  (let [kinds (into {} (map (juxt :id :kind)) (:entities r))]
    (into #{} (keep #(when (and (#{:crm/E53_Place :crm/E39_Actor :crm/E21_Person :crm/E74_Group} (kinds (:subject %)))
                                (= :crm/P190_has_symbolic_content (:predicate %))) (:value %)))
          (:assertions r))))

(defn- sources
  "`[format record place agent]` of the imprints each format has, of `p` and `a`."
  [p a]
  [[:intermarc (s/record :intermarc (s/intermarc ["245  " "a" "T"] ["260  " "a" p "c" a "d" "1998"])) :f260_a :f260_c]
   [:intermarc (s/record :intermarc (s/intermarc ["245  " "a" "T"] ["260  " "a" "Paris" "c" "X" "d" "1998"] ["270  " "a" p "c" a])) :f270_a :f270_c]
   [:unimarc   (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["210  " "a" p "c" a "d" "1998"])) :f210_a :f210_c]
   [:unimarc   (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["214 0" "a" p "c" a "d" "1998"])) :f214_a :f214_c]
   [:unimarc   (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["210  " "a" "Paris" "c" "X" "d" "1998" "e" p "g" a])) :f210_e :f210_g]
   [:marc21    (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["264 1" "a" p "b" a "c" "1998"])) :f264_a :f264_b]
   [:marc21    (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" p "b" a "c" "1998"])) :f260_a :f260_b]])

(deftest a-phrase-is-transcribed-and-declared
  (doseq [[p a] [["impr. en Espagne" "Lyon chez Brunet"] ["puis Chicago" "For the author"]]
          [from r fp fa] (sources p a)]
    (testing (str from " " fp " " p)
      (is (not-any? #(or (str/includes? % p) (str/includes? % a)) (actors-and-places r)))
      (doseq [to [:ntriples :linked-art]]
        (is (str/includes? (s/output to r) p))
        (is (str/includes? (s/output to r) a))
        (is (not (re-find (re-pattern (str "\"type\":\"(?:Place|Group|Person)\",\"_label\":\"[^\"]*" (java.util.regex.Pattern/quote p))) (s/output to r))))
        (let [l (s/lost to r)]
          (is (contains? l (keyword (name from) (name fp))) (str to))
          (is (contains? l (keyword (name from) (name fa))) (str to))))
      (is (= [] (s/flagged r))))))

(deftest a-name-loses-nothing
  (doseq [a ["Brunet" "Bartholomaeus von Unckel" "Aubin impr." "Impr. E. Lasserre" "Society for History in the Federal Government" "Impr. nationale" "Impr. les Ateliers de la Verrerie" "Road editions" "Academia portuguesa da história" "Auto. Imp. A. Broise & Courtier" "South Street Seaport Museum" "Iwanami shoten" "Droit de cité" "双葉社" "BoD - Books on Demand" "Regard en marche" "Antenne 2"] [from r fp fa] (sources "Lyon" a)]
    (testing (str from " " fp " " a)
      (is (every? (actors-and-places r) ["Lyon" a]))
      (doseq [to [:ntriples :linked-art] :let [l (s/lost to r)]]
        (is (not (contains? l (keyword (name from) (name fp)))))
        (is (not (contains? l (keyword (name from) (name fa))))))
      (is (= [] (s/flagged r))))))

(deftest a-field-that-says-it-is-of-a-publication-is-of-one
  (testing "its own words say of a name that it distributes"
    (doseq [a ["Distributed Art Publishers" "Diff. CDE" "Edilivre (distrib. Hachette)"]
            r [(s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["214 0" "a" "Paris" "c" a "d" "1998"]))
               (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["264 1" "a" "Paris" "b" a "c" "1998"]))
               (s/record :intermarc (s/intermarc ["245  " "a" "T"] ["260 1" "a" "Paris" "c" a "d" "1998"]))]]
      (is (= 1 (count (s/written r "260" "264"))) a)
      (is (re-find #"^264 _1 \$a Paris.*1998" (first (s/written r "264"))) a)
      (is (str/includes? (s/output :ntriples r) "F30_Manifestation_Creation"))
      (is (= [] (s/flagged r)))))
  (testing "one that says nothing, and another name"
    (let [r (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["210  " "a" "Paris" "c" "Edilivre (distrib. Hachette)" "d" "1998"]))]
      (is (not (events/distributor? "Edilivre (distrib. Hachette)")))
      (is (= [] (s/flagged r))))))

(deftest a-distributor-is-one-in-any-language
  (doseq [a ["distribuido por Atari" "distribution SAEM Transport presse" "distribuito da Mondadori" "Vertrieb: Ullstein"]]
    (is (events/distributor? a) a)
    (let [r (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["210  " "a" "Lyon" "c" a "d" "2007"]))]
      (is (not (str/includes? (s/output :ntriples r) "F30_Manifestation_Creation")) a)
      (is (= [] (s/flagged r)) a))))

(deftest the-audit-sees-a-phrase-made-a-name
  (let [reasons (fn [to r] (into #{} (map :reason) (:misattributed (s/audit to r))))]
    (doseq [[p a] [["impr. en Espagne" "Lyon chez Brunet"] ["puis Chicago" "For the author"] ["Paris 75008" "Druck von F. Feldhuss"]
                   ["À Amsterdam" "apud C. Bilanconum"]]
            to [:ntriples :linked-art]]
      (with-redefs [imprint-names/place? (constantly true)]
        (doseq [[_ r] (sources p "Brunet")] (is (contains? (reasons to r) :no-name) (str to " " p))))
      (with-redefs [imprint-names/agent? (constantly true) events/no-name #"-"]
        ;; Linked Art gives a publisher of no stated kind in a text
        (when (= :ntriples to) (doseq [[_ r] (sources "Lyon" a)] (is (contains? (reasons to r) :no-name) (str to " " a)))))
      (testing "and one it identifies nobody by, undeclared"
        (with-redefs [description/identity-losses (constantly nil)]
          (doseq [[_ r] (sources p a)] (is (contains? (reasons to r) :unidentified-undeclared) (str to " " p))))))))

(deftest the-audit-sees-a-publisher-made-a-distributor
  (with-redefs [events/part-events (let [f events/part-events] (fn [ps _] (f ps nil)))]
    (doseq [to [:linked-art :mods :marc21]]
      (is (= :flagged (s/verdict to (s/record :unimarc (s/unimarc ["2001 " "a" "T"] ["214 0" "a" "Paris" "c" "Distributed Art Publishers" "d" "1998"])))) (str to)))))

(deftest a-town-and-who-a-heading-names-are-no-phrases
  (doseq [[from r] [[:marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "New York city," "b" "Brunet" "c" "1998"])]
                    [:marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "Bloomington, IN :" "b" "Brunet" "c" "1998"])]
                    [:marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" "Reinbeck bei Hamburg :" "b" "Brunet" "c" "1998"])]
                    [:unimarc (s/unimarc ["200 1" "a" "T"] ["210  " "a" "St Denis (île de la Réunion)" "c" "Brunet" "d" "1998"])]
                    [:unimarc (s/unimarc ["200 1" "a" "T"] ["210  " "a" "Nancy" "c" "Centre régional de documentation pédagogique" "d" "1998"]
                                         ["71202" "a" "Centre régional de documentation pédagogique" "c" "Nancy ; Metz" "4" "650"])]
                    [:intermarc (s/intermarc ["245  " "a" "T"] ["260  " "a" "Huê ́" "c" "Brunet" "d" "1998"])]
                    [:intermarc (s/intermarc ["245  " "a" "T"] ["260  " "a" "Metz" "c" "K 617" "d" "1998"] ["730  " "3" "13962524" "a" "K 617" "4" "3250"])]]]
    (is (= [] (s/flagged (s/record from r))) r)))

(deftest a-place-not-known-is-no-phrase
  (doseq [p ["[n.p.]" "[n. p.," "S.l."]
          :let [r (s/record :marc21 (s/marc21 ["24510" "a" "T"] ["260  " "a" p "b" "Brunet" "c" "1998"]))]]
    (is (= [] (s/flagged r)) p)))

(deftest a-name-in-lower-case-or-of-another-script-is-stated
  (doseq [p ["Đà nẵng" "서울" "He fei" "59-Roubaix"] [from r fp] (sources p "Brunet")]
    (testing (str from " " fp " " p)
      (is (contains? (actors-and-places r) p))
      (is (= [] (s/flagged r))))))
