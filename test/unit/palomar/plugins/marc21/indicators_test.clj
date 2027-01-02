(ns palomar.plugins.marc21.indicators-test
  "The MARC 21 indicators the exporters write and do not take from a MARC 21
   source (ADR 0132, 0247): no guessed value. The count of nonfiling characters is
   the source's mark's, or 0, declared for a title that may begin with an
   article; the form of a name LIDO does not state is blank,
   and every value MARC 21 does not define is declared as a loss. An object
   no work type tells is not written."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.plugins.marc21.indicators :as ind]))

(deftest the-nonfiling-count-is-said-when-certain
  (testing "a first word that is no article in any language: 0"
    (is (= "0" (ind/nonfiling "Madame Bovary")))
    (is (= "0" (ind/nonfiling "[Sans titre]")) "a leading mark before a word that is no article is not counted")
    (is (= "0" (ind/nonfiling "1984")))
    (is (= "0" (ind/nonfiling "Jean-Marie")) "no article is four letters before a hyphen")
    (is (= "0" (ind/nonfiling "Война и мир"))))
  (testing "an article, an elision, a prefix, a joined article: not certain"
    (doseq [t ["Les misérables" "The waste land" "L'Étranger" "Der Rhein" "A la recherche du temps perdu"
               "'s Gravenhage" "al-Qur'an" "dell'arte" "Η Ιλιάδα" "الكتاب" "" nil]]
      (is (nil? (ind/nonfiling t)) (pr-str t)))))

(deftest the-nonfiling-count-written-is-the-source-s-mark-or-0
  (is (= {:digit "4" :stated? true} (ind/filing "The Cambridge journal" 4)))
  (is (= {:digit "0" :stated? true} (ind/filing "[Neujahrsblatt" 1)) "what the mark skips is no word")
  (is (= {:digit "0" :stated? false} (ind/filing "Aan de andere kant" 10)) "past nine the indicator has no value")
  (is (= {:digit "0" :stated? true} (ind/filing "Madame Bovary")))
  (is (= {:digit "0" :stated? false} (ind/filing "Les misérables")))
  (is (nil? (ind/filing-loss :r "a 245" "Madame Bovary")))
  (is (str/includes? (:message (ind/filing-loss :r "a 245" "Les misérables")) "does not say whether filing skips it")))

(deftest an-undefined-indicator-is-found
  (is (= [["245" 2 " "] ["100" 1 " "]]
         (ind/undefined (str "<datafield tag=\"245\" ind1=\"1\" ind2=\" \"></datafield>"
                             "<datafield tag=\"100\" ind1=\" \" ind2=\" \"></datafield>"
                             "<datafield tag=\"500\" ind1=\" \" ind2=\" \"></datafield>"
                             "<datafield tag=\"650\" ind1=\" \" ind2=\"0\"></datafield>")))))

(def ^:private sources
  [[:unimarc "test/fixtures/documentary/unimarc/sru/bnf-sru-verne-unimarc.xml" :marc21]
   [:unimarc "test/fixtures/documentary/unimarc/sru/bnf-sru-flaubert-unimarc.xml" :marc21]
   [:intermarc "test/fixtures/documentary/intermarc/sru/intermarcXchange/bib-flaubert-madame-bovary-start1-max30.xml" :marc21]
   [:marc21 "test/fixtures/documentary/marc21/marcxml/loc_collection.xml" :marc21]
   [:oai "test/fixtures/documentary/lido/museum-digital-hessen-lido.xml" :marc21-object]
   [:lido "test/fixtures/documentary/lido/staedel-lido-wrap.xml" :marc21-object]])

(def ^:private stated-elsewhere
  "The indicators no rule gives when the source is not MARC 21: the form of
   the name of a body that is a subject."
  #{["610" 1] ["611" 1]})

(deftest every-undefined-indicator-is-of-a-kind-no-rule-gives-and-is-declared
  (doseq [[from path to] sources
          :let [{:keys [records]} (convert/to-wemi from (if (= :oai from) {:metadata-prefix "lido"} {}) (slurp path))
                {:keys [render losses]} (get @#'convert/exporters to)]
          r records
          :let [xml (render r)]
          :when xml]
    (let [bad      (ind/undefined xml)
          declared (set (keep #(when (= :marc21/indicators (get-in % [:detail :loss/source-field]))
                                 (get-in % [:detail :loss/value]))
                              (losses r)))]
      (testing (str from " " (:id r))
        (is (every? #(stated-elsewhere (vec (take 2 %))) bad) (pr-str bad))
        (is (every? #(declared (str (first %) "/" (second %))) bad) (pr-str bad declared))
        (when (= :marc21 from)
          (is (empty? bad) "a MARC 21 source states its own"))))))

(defn- lido [work-type actor-type]
  (str "<lido:lidoWrap xmlns:lido=\"http://www.lido-schema.org\"><lido:lido>"
       "<lido:lidoRecID lido:source=\"X\" lido:type=\"local\">1</lido:lidoRecID><lido:descriptiveMetadata xml:lang=\"en\">"
       (when work-type
         (str "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>" work-type
              "</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"))
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>Die Nachtwache"
       "</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:term>production</lido:term></lido:eventType>"
       "<lido:eventActor><lido:actorInRole><lido:actor lido:type=\"" actor-type "\"><lido:nameActorSet><lido:appellationValue>Rembrandt</lido:appellationValue></lido:nameActorSet></lido:actor>"
       "</lido:actorInRole></lido:eventActor></lido:event></lido:eventSet></lido:eventWrap>"
       "</lido:descriptiveMetadata></lido:lido></lido:lidoWrap>"))

(deftest a-museum-object-gets-no-guessed-value
  (testing "the form of the creator's name LIDO does not state: a 720 of a person, no main entry, declared (ADR 0159)"
    (let [{:keys [output loss records]} (convert/convert {:from :lido :to :marc21-object :source (lido "painting" "person")})]
      (is (= 1 records))
      (is (str/includes? output "<datafield tag=\"720\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Rembrandt</subfield>"))
      (is (not (str/includes? output "tag=\"100\"")))
      (is (str/includes? output "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\">") "its article is not said to be skipped, and that is declared")
      (is (contains? (get-in loss [:by-edge :export :by-source-field]) :lido/creator))
      (is (contains? (get-in loss [:by-edge :export :by-source-field]) :marc21/indicators))))
  (testing "an object no work type tells is not written: no leader says what it is not known to be"
    (let [{:keys [output records refused loss]} (convert/convert {:from :lido :to :marc21-object :source (lido nil "person")})]
      (is (= 0 records))
      (is (= 1 refused))
      (is (not (str/includes? output "<leader>")))
      (is (contains? (get-in loss [:by-edge :export :by-source-field]) :lido/object)))))
