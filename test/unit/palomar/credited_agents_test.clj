(ns palomar.credited-agents-test
  "What a record says of an agent beside its name, in Dublin Core, MODS and
   MARC 21: the dates of its life, a function no MARC relator is known for, the
   number of its authority record."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.mxc :as mxc :refer [out]]))

(def ^:private model-drawer
  {:intermarc (mxc/record :intermarc ["245" "1 " "a" "Coriolan"]
                          ["700" "  " "3" "12345678" "a" "Boll" "m" "André" "d" "1896-1983" "4" "0312"]
                          ["100" "  " "3" "12345679" "a" "Roy" "m" "Claude" "d" "1929-...." "4" "0070"])
   :unimarc   (mxc/record :unimarc ["200" "1 " "a" "Coriolan"] ["801" " 0" "a" "FR" "b" "FR-751131015"]
                          ["702" " |" "3" "12345678" "a" "Boll" "b" "André" "f" "1896-1983" "4" "330"]
                          ["700" " |" "3" "12345679" "a" "Roy" "b" "Claude" "f" "1929-...." "4" "070"])})

(deftest the-dates-of-an-agent-are-with-its-name
  (doseq [[fmt r] model-drawer]
    (is (re-find #"<dc:creator>Roy, Claude \(1929-\.\.\.\.\)</dc:creator>" (out :dc r)) fmt)
    (is (re-find #"<dc:contributor>Boll, André \(1896-1983\)</dc:contributor>" (out :dc r)) fmt)
    (is (str/includes? (out :mods r) "<namePart>Boll, André</namePart><namePart type=\"date\">1896-1983</namePart>") fmt)
    (is (not-any? #(re-find #"f\d{3}_[df]$" (str (first %))) (concat (mxc/lost :dc r) (mxc/lost :mods r))))
    (is (= {} (mxc/faults r)) fmt)))

(deftest a-function-of-the-list-of-its-source-is-said-by-its-name
  (let [r (:intermarc model-drawer)]
    (is (str/includes? (out :mods r) "<role><roleTerm type=\"text\">Dessinateur du modèle</roleTerm></role>"))
    (is (some #(str/includes? % "$eDessinateur du modèle") (mxc/marc (out :marc21 r) "700")))))

(deftest the-number-of-an-authority-record-is-after-its-organization
  (doseq [[_ r] model-drawer]
    (is (str/includes? (out :mods r) "<nameIdentifier type=\"local\">(FrPBN)12345678</nameIdentifier>"))
    (is (not (contains? (mxc/lost :mods r) [:canon/agent-authority "12345678"])))))

(deftest the-audit-sees-what-is-another-agents
  (let [r (:intermarc model-drawer)
        sees (fn [to from in] (is (not= :faithful (mxc/verdict to r #(str/replace % from in))) (str to " " from)))]
    (sees :mods "1896-1983" "1896-1984")
    (sees :mods "<namePart type=\"date\">1896-1983</namePart>" "")
    (sees :mods "Dessinateur du modèle" "Auteur")
    (sees :mods "(FrPBN)12345678" "(FrPBN)12345679")
    (sees :dc "(1896-1983)" "(1929-....)")
    (sees :dc " (1896-1983)" "")
    (sees :marc21 "Dessinateur du modèle" "Auteur")))

(deftest a-heading-of-marc-21-keeps-what-it-says-beside-the-name
  (let [r    (first (:records (convert/to-wemi
                               :marc21 {}
                               (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000nam a2200000 c 4500</leader><controlfield tag=\"001\">1</controlfield>"
                                    "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"0\">(DE-588)1208023829</subfield><subfield code=\"0\">(FrPBN)12345678</subfield>"
                                    "<subfield code=\"a\">Rekel, Gerhard J.,</subfield><subfield code=\"d\">1965-</subfield><subfield code=\"e\">Verfasser</subfield></datafield>"
                                    "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Der Weg</subfield></datafield></record>"))))
        mods (out :mods r)]
    (is (str/includes? mods "<namePart type=\"date\">1965-</namePart>"))
    (is (re-find #"(?i)<roleTerm type=\"text\">Verfasser</roleTerm>" mods))
    (is (= {} (mxc/faults r)))
    (is (not= :faithful (mxc/verdict :mods r #(str/replace % "(DE-588)1208023829" "(DE-588)1208023820"))))))
