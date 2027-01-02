(ns palomar.event-dates-test
  "A date is of the event its field states (ADR 0120): a MARC21 264 of
   second indicator 0 dates a production, 2 a distribution, 3 a
   manufacture, and none of them is a publication. The floor keeps the
   event as the date's role; MODS writes it as the `eventType` of an
   `originInfo` and a `dateOther`; MARC21 writes it back as a 264 of that
   indicator; Linked Art classifies a production as one; Dublin Core,
   which has no event, writes a `dc:date` and reports the event lost."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.qualified :as qualified]))

(defn- df [tag ind2 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\" \" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- marc [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000ngm a2200000 i 4500</leader><controlfield tag=\"001\">e1</controlfield>"
       (df "245" "0" "a" "Interview")
       (apply str fields) "</record></collection>"))

(def ^:private unpublished
  "A production and a distribution, no publication (LoC in00024857810, 20474316)."
  (marc (df "264" "0" "c" "06-Oct-00")
        (df "264" "2" "a" "[United States] :" "b" "New Video," "c" "[2010]")))

(def ^:private published
  (marc (df "264" "1" "a" "New York :" "b" "Pantheon," "c" "2000")
        (df "264" "0" "c" "1999")))

(defn- rec [src] (first (:records (convert/to-wemi :marc21 {} src))))

(defn- dates [r] (set (map (juxt :coord :value) (qualified/values r :canon/date :canon/role))))

(defn- out [to r] (:output (convert/export-records to [r] {})))

(deftest the-floor-keeps-the-event-of-a-date
  (is (= #{[:production "06-Oct-00"] [:distribution "[2010]"]} (dates (rec unpublished))))
  (is (= #{[nil "2000"] [:production "1999"]} (dates (rec published))))
  (testing "a 264 of second indicator 3 dates a manufacture; 4, a copyright notice, no date"
    (is (= #{[:manufacture "1998"]} (dates (rec (marc (df "264" "3" "c" "1998") (df "264" "4" "c" "©1997"))))))))

(deftest mods-writes-the-event
  (let [o (out :mods (rec unpublished))]
    (is (str/includes? o "<originInfo eventType=\"production\"><dateOther type=\"production\">06-Oct-00</dateOther></originInfo>") o)
    (is (str/includes? o (str "<originInfo eventType=\"distribution\"><place><placeTerm type=\"text\">[United States]</placeTerm></place>"
                              "<publisher>New Video</publisher><dateOther type=\"distribution\">[2010]</dateOther></originInfo>")) o)
    (is (not (str/includes? o "<dateIssued>")) o))
  (let [o (out :mods (rec published))]
    (is (str/includes? o (str "<originInfo eventType=\"publication\"><place><placeTerm type=\"text\">New York</placeTerm></place>"
                              "<publisher>Pantheon</publisher><dateIssued>2000</dateIssued></originInfo>")) o)
    (is (not (str/includes? o "<dateIssued>1999")) o))
  (testing "the MODS reader reads it back"
    (is (= #{[:production "06-Oct-00"] [:distribution "[2010]"]}
           (dates (first (:records (convert/to-wemi :mods {} (out :mods (rec unpublished))))))))))

(deftest marc21-writes-the-event-back-as-its-indicator
  (let [o (out :marc21 (rec published))]
    (is (re-find #"tag=\"264\" ind1=\" \" ind2=\"0\"><subfield code=\"c\">1999</subfield>" o) o)
    (is (re-find #"tag=\"264\" ind1=\" \" ind2=\"1\">[^\n]*<subfield code=\"c\">2000</subfield>" o) o)
    (is (not (re-find #"ind2=\"1\">[^\n]*1999" o)) o)))

(deftest linked-art-classifies-a-production-as-one
  ;; of a text: a film's class has no events, and states them as texts (ADR 0243)
  (let [doc  (json/read-str (out :linked-art (rec (str/replace published "00000ngm" "00000nam"))))
        acts (get doc "used_for")
        cls  (fn [a] (set (map #(get % "id") (get a "classified_as"))))]
    (is (= #{#{"http://vocab.getty.edu/aat/300054686"} #{"http://vocab.getty.edu/aat/300054713"}}
           (set (map cls acts)))
        (pr-str acts))
    (is (= #{"1999"} (set (for [a acts :when (= #{"http://vocab.getty.edu/aat/300054713"} (cls a))
                                n (get-in a ["timespan" "identified_by"])]
                            (get n "content")))))))

(deftest dublin-core-writes-a-date-and-reports-the-event
  (let [{:keys [output loss]} (convert/export-records :dc [(rec unpublished)] {})]
    (is (str/includes? output "<dc:date>06-Oct-00</dc:date>") output)
    (is (some #(and (= "06-Oct-00" (get-in % [:detail :loss/value])) (= :qualifier (dx/loss-aspect %))) loss) (pr-str loss))))

(deftest each-target-is-faithful
  (doseq [src [unpublished published]
          to  [:dc :mods :marc21 :linked-art :ntriples]]
    (is (= :faithful (fid/verdict (fid/audit-record to (rec src) [] {:with-proposals? false}))) (name to))))

(deftest the-audit-flags-a-production-written-a-publication
  (testing "a MODS output writing the production date as its date of issue is no longer faithful"
    (with-redefs [palomar.convert/exporters
                  (update-in (var-get #'palomar.convert/exporters) [:mods :render]
                             (fn [f] (comp #(str/replace % #"<originInfo eventType=\"production\"><dateOther type=\"production\">([^<]*)</dateOther></originInfo>"
                                                         "<originInfo><dateIssued>$1</dateIssued></originInfo>")
                                           f)))]
      (is (not= :faithful (fid/verdict (fid/audit-record :mods (rec unpublished) [] {:with-proposals? false})))))))
