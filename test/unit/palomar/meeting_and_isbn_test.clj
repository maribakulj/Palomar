(ns palomar.meeting-and-isbn-test
  "A MARC 21 meeting's heading keeps its number, date and place in MARC 21,
   as its `$0` names that session (ADR 0167); an identifier is typed an
   ISBN or an ISSN in Linked Art only when its content has that form: a
   020 `$a` with a qualifier and ISBD punctuation is no ISBN."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- marcxml [& fields]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">t1</controlfield>"
       (apply str (for [[tag & sfs] fields]
                    (str "<datafield tag=\"" tag "\" ind1=\"2\" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
                         "</datafield>")))
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Proceedings</subfield></datafield>"
       "</record></collection>"))

(def ^:private congress
  (marcxml ["111" "a" "International Congress on X-Ray Optics and Microanalysis" "n" "12" "d" "1989" "c" "Krakau"
            "j" "Verfasser" "0" "(DE-588)1234567-8"]))

(defn- out [to src] (:output (convert/convert {:from :marc21 :to to :source src})))

(deftest a-meeting-s-heading-keeps-its-session
  (let [m (out :marc21 congress)]
    (doseq [[c v] [["n" "12"] ["d" "1989"] ["c" "Krakau"] ["0" "(DE-588)1234567-8"]]]
      (is (str/includes? m (str "<subfield code=\"" c "\">" v "</subfield>")) m)))
  (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
    (testing to (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to to :source congress})))))))

(defn- isbn-kinds [v]
  (let [la (json/read-str (out :linked-art (marcxml ["020" "a" v])))]
    (for [d (cons la (get la "used_for")) i (get d "identified_by") :when (= "Identifier" (get i "type"))]
      [(get i "content") (map #(get % "_label") (get i "classified_as"))])))

(deftest an-isbn-has-the-form-of-one
  (is (= [["9781856979252" ["ISBN"]]] (isbn-kinds "9781856979252")))
  (is (= [["2-07-036024-5" ["ISBN"]]] (isbn-kinds "2-07-036024-5")))
  (testing "a qualifier and ISBD punctuation: no ISBN"
    (is (= [["1856979253 (lib. bdg.) :" []]] (isbn-kinds "1856979253 (lib. bdg.) :")))
    (is (= [["9060775996 :" []]] (isbn-kinds "9060775996 :"))))
  (is (= :faithful (fid/verdict (fid/audit {:from :marc21 :to :linked-art :source (marcxml ["020" "a" "1856979253 (lib. bdg.) :"])})))))
