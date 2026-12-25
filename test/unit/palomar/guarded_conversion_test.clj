(ns palomar.guarded-conversion-test
  "A guarded conversion writes only what the fidelity audit vouches for
   (ADR 0090): a record whose output the audit does not find faithful, that
   no target describes, or that is outside the perimeter is quarantined
   with its reasons, and the rest is written as an unguarded conversion
   writes it."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]))

(defn- field [tag ind1 ind2 & subfields]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 subfields)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(defn- record [id & fields]
  (str "<record><leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">" id "</controlfield>"
       (apply str fields) "</record>"))

(def ^:private two
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\">"
       (record "g1" (field "100" "1" " " "a" "Doe, Jane," "e" "author.")
               (field "245" "1" "0" "a" "Kept"))
       (record "g2" (field "100" "1" " " "a" "Roe, Richard," "e" "author.")
               (field "245" "1" "0" "a" "Dropped"))
       "</collection>"))

(defn- with-render [to f thunk]
  (let [real (var-get #'convert/exporters)]
    (with-redefs [convert/exporters (update-in real [to :render] (fn [render] (comp f render)))]
      (thunk))))

(defn- drop-roe [doc] (str/replace doc #"<name[^>]*><namePart>Roe[^<]*</namePart>.*?</name>" ""))

(deftest a-faithful-conversion-is-written-whole
  (let [plain   (convert/convert {:from :marc21 :to :mods :source two})
        guarded (convert/convert {:from :marc21 :to :mods :source two :guard? true})]
    (is (= [] (:quarantine guarded)))
    (is (= (:output plain) (:output guarded)))
    (is (= 2 (:records guarded)))
    (is (not (contains? plain :quarantine)) "an unguarded conversion says nothing of a quarantine")))

(deftest a-record-the-audit-flags-is-not-written
  (with-render :mods drop-roe
    #(let [{:keys [output quarantine records]} (convert/convert {:from :marc21 :to :mods :source two :guard? true})]
       (is (= 1 records))
       (is (= 1 (count quarantine)))
       (is (= [:flagged] (:reasons (first quarantine))))
       (is (str/includes? (pr-str (get-in (first quarantine) [:detail :unaccounted])) "Roe"))
       (is (str/includes? output "Kept"))
       (is (not (str/includes? output "Dropped")) "the flagged record is not written"))))

(deftest a-record-outside-the-perimeter-is-not-written
  (let [{:keys [output quarantine records]} (convert/convert {:from :marc21 :to :edn :source two :guard? true})]
    (is (= 0 records))
    (is (= #{[:outside-perimeter]} (set (map :reasons quarantine))))
    (is (not (str/includes? output "Kept")))))

(deftest an-authority-record-is-not-written
  (let [aut (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
                 "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"INTERMARC\" id=\"ark:/12148/cbA9\" type=\"Authority\">"
                 "<mxc:leader>00531n1 ap22000272  45  </mxc:leader>"
                 "<mxc:controlfield tag=\"001\">FRBNFA9</mxc:controlfield>"
                 "<mxc:datafield tag=\"100\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"a\">Martín Martín</mxc:subfield></mxc:datafield>"
                 "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>")
        {:keys [quarantine records]} (convert/convert {:from :intermarc :to :mods :source aut :guard? true})]
    (is (= 0 records))
    (is (seq quarantine))
    (is (every? #(some #{:not-described} (:reasons %)) quarantine))))

(deftest a-stream-quarantines-as-a-batch-does
  (with-render :mods drop-roe
    #(let [held (atom [])
           out  (atom [])
           res  (with-open [r (java.io.StringReader. two)]
                  (convert/convert-stream {:from :marc21 :to :mods :guard? true
                                           :quarantine (fn [q] (swap! held conj q))
                                           :records (convert/stream-source :marc21 {} r)}
                                          (fn [doc] (swap! out conj doc))))]
       (testing "the record is not written, and is handed over with its place"
         (is (= 1 (:records res)))
         (is (= 1 (:quarantined res)))
         (is (= [2] (map :at @held)))
         (is (= [[:flagged]] (map :reasons @held)))
         (is (= 1 (count @out)))
         (is (str/includes? (first @out) "Kept"))))))

(deftest the-cli-names-each-record-quarantined
  (let [marc21 "test/fixtures/documentary/marc21/marcxml/loc_collection.xml"
        cli-run (requiring-resolve 'palomar.cli/run)]
    (testing "faithful: written whole, and said"
      (let [{:keys [exit out err]} (cli-run ["convert" marc21 "--from" "marc21" "--to" "mods" "--guard"])]
        (is (= 0 exit))
        (is (str/includes? out "Ray Charles"))
        (is (str/includes? err "every record written was found faithful"))))
    (testing "outside the perimeter: nothing written, each record named, and a conversion that writes none fails (ADR 0122)"
      (let [{:keys [exit out err]} (cli-run ["convert" marc21 "--from" "marc21" "--to" "edn" "--guard"])]
        (is (= 3 exit))
        (is (str/includes? err "no record written"))
        (is (not (str/includes? out "Ray Charles")))
        (is (str/includes? err "2 records quarantined"))
        (is (str/includes? err "outside-perimeter"))))
    (testing "a stream quarantines as a batch does"
      (let [path (str (java.io.File/createTempFile "guard" ".xml"))
            {:keys [exit err]} (cli-run ["convert" marc21 "--from" "marc21" "--to" "edn" "--stream" "--guard" "--out" path])]
        (is (= 3 exit))
        (is (str/includes? err "2 records quarantined"))
        (is (str/includes? err "quarantined :marc/r12149120: outside-perimeter"))))))
