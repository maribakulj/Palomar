(ns palomar.unpublished-imprint-test
  "The imprint of a resource MARC 21 types as unpublished dates its creation
   (ADR 0136): a manuscript's 260 `$c` is no date of publication, its 260
   no publication, and its `$b` no publisher."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.plugins.agents :as agents]
            [palomar.plugins.lrmoo.description :as description]))

(defn- marc [type]
  (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000c" type "m a2200000 a 4500</leader><controlfield tag=\"001\">u1</controlfield>"
       "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">Sonate</subfield></datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \"><subfield code=\"a\">[Paris,</subfield><subfield code=\"b\">Copiste X,</subfield><subfield code=\"c\">1947?]</subfield></datafield></record>"))

(defn- dates [src]
  (let [r (first (:records (convert/to-wemi :marc21 {} src)))
        role (into {} (for [a (:assertions r) :when (= :canon/role (:predicate a))] [(:subject a) (:value a)]))]
    (set (for [a (:assertions r) :when (and (= :canon/date (:predicate a)) (string? (:value a)))] [(:value a) (role (:subject a))]))))

(defn- out [to src] (:output (convert/convert {:from :marc21 :to to :source src})))

(deftest a-manuscript-s-imprint-dates-its-creation
  (testing "manuscript music: the 260 $c dates its creation, and its $b is no publisher"
    (is (= #{["1947?]" :creation]} (dates (marc "d"))))
    (is (empty? (filter #(= :publisher (:role %)) (agents/occurrences (first (:records (convert/to-wemi :marc21 {} (marc "d")))))))))
  (testing "printed music: the 260 $c dates its publication, as before"
    (is (= #{["1947?]" nil]} (dates (marc "c")))))
  (testing "MODS writes a date of creation, Linked Art a statement of production: its class has no activity"
    (is (str/includes? (out :mods (marc "d")) "<dateCreated>1947?]</dateCreated>"))
    (is (not (str/includes? (out :mods (marc "d")) "dateIssued")))
    (let [la (json/read-str (first (str/split-lines (out :linked-art (marc "d")))))]
      (is (nil? (get la "used_for")))
      (is (= ["Production Statement"]
             (for [t (get la "referred_to_by")
                   :when (str/includes? (str (get t "content")) "1947")
                   c (get t "classified_as")
                   :when (str/includes? (str (get c "_label")) "Statement")]
               (get c "_label"))))))
  (testing "MARC 21 writes it back in the 260 of a record of that type"
    (is (re-find #"tag=\"260\"[^\n]*<subfield code=\"c\">1947\?\]</subfield>" (out :marc21 (marc "d")))))
  (testing "every target's output of it is faithful"
    (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} (marc "d"))]
      (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
        (is (= :faithful (fid/verdict (fid/audit-record to (first records) ingest))) (str to))))))

(deftest the-audit-sees-a-manuscript-s-imprint-called-a-publication
  (with-redefs [description/statement-types (assoc description/statement-types :production {:label "Publication Statement"})]
    (let [{:keys [records ingest]} (convert/to-wemi :marc21 {} (marc "d"))]
      (doseq [to [:linked-art :ntriples]]
        (is (not= :faithful (fid/verdict (fid/audit-record to (first records) ingest))) (str to))))))
