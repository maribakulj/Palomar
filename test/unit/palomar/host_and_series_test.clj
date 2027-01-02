(ns palomar.host-and-series-test
  "The heading of a series (INTERMARC 290 and 410, UNIMARC 410) and the
   publication a resource is a part of (INTERMARC 450, 455, 460, 470, UNIMARC
   461): each statement of its own (ADR 0234). Only a link up is read."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.statements :as statements]))

(defn- mxc
  "A BnF record of `fmt` (`:intermarc`, `:unimarc`), each field `[tag inds code value …]`."
  [fmt & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" (str/upper-case (name fmt)) "\" id=\"ark:/12148/cbe1\" type=\"Bibliographic\">"
       (if (= :unimarc fmt) "<mxc:leader>     cam  22        450 </mxc:leader>" "<mxc:leader>00527c0 m 2200027 a 45a </mxc:leader>")
       "<mxc:controlfield tag=\"001\">FRBNFe1</mxc:controlfield>"
       (apply str (for [[tag inds & sfs] (cons [(if (= :unimarc fmt) "200" "245") "1 " "a" "Le livre"] fields)]
                    (str "<mxc:datafield tag=\"" tag "\" ind1=\"" (first inds) "\" ind2=\"" (second inds) "\">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
                         "</mxc:datafield>")))
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- pivot [fmt src] (first (:records (convert/to-wemi fmt {} src))))
(defn- export [to r] (convert/export-records to [r] {}))
(defn- out [to r] (:output (export to r)))

(defn- verdict
  ([to r] (verdict to r identity))
  ([to r mutate]
   (let [real (var-get #'convert/exporters)]
     (with-redefs [convert/exporters (update-in real [to :render] (fn [f] (comp mutate f)))]
       (fid/verdict (fid/audit-record to r))))))

(def ^:private targets [:marc21 :mods :dc :ntriples :turtle :linked-art])

(def ^:private sources
  {:intermarc (pivot :intermarc (mxc :intermarc ["295" "  " "a" "Points" "v" "12"] ["410" "  " "3" "34252639" "t" "Points. Histoire" "x" "0768-0457" "v" "12"]
                                     ["470" " 1" "3" "34371486" "t" "Les Cahiers de la photographie" "x" "0294-4081" "v" "n° 16"]))
   :unimarc   (pivot :unimarc (mxc :unimarc ["225" "| " "a" "Points" "v" "12"] ["410" " 0" "0" "34252639" "t" "Points. Histoire" "x" "0768-0457" "v" "12"]
                                   ["461" " 0" "t" "Les Cahiers de la photographie" "x" "0294-4081" "v" "n° 16"]))})

(deftest a-series-entry-and-a-host-are-written-where-each-target-has-them
  (doseq [[fmt r] sources]
    (testing (name fmt)
      (is (= [[:title :issn :number] [:title :issn :number]] (for [a [:series-entry :host] s (statements/of-area r a)] (map :kind (:parts s)))))
      (let [marc (out :marc21 r) mods (out :mods r)]
        (is (re-find #"(?s)tag=\"830\" ind1=\" \"[^>]*>.*?Points. Histoire.*?code=\"v\">12" marc))
        (is (re-find #"(?s)tag=\"490\" ind1=\"1\"" marc) "the series has an entry")
        (is (re-find #"(?s)tag=\"773\" ind1=\"1\"[^>]*>\s*<subfield code=\"t\">Les Cahiers de la photographie</subfield>\s*<subfield code=\"x\">0294-4081</subfield>\s*<subfield code=\"g\">n° 16<" marc))
        (is (re-find #"(?s)<relatedItem type=\"host\">\s*<titleInfo>\s*<title>Les Cahiers de la photographie</title>" mods)))
      (is (str/includes? (out :dc r) "<dc:relation>Les Cahiers de la photographie</dc:relation>"))
      (doseq [to targets] (is (= :faithful (verdict to r)) to)))
    (testing "the host written as the series is seen"
      (is (= :flagged (verdict :marc21 r #(str/replace % "tag=\"773\" ind1=\"1\"" "tag=\"830\" ind1=\" \""))))
      (is (= :flagged (verdict :mods r #(str/replace % "type=\"host\"" "type=\"series\"")))))))

(deftest a-link-goes-the-way-its-field-says
  (doseq [[area field] [[:related ["455" "2 " "t" "Une partie"]] [:host ["490" "  " "t" "Un album"]]]
          :let [r (pivot :intermarc (mxc :intermarc field))]]
    (is (= [[(last field)]] (map #(map :text (:parts %)) (statements/of-area r area))) (pr-str field))))

(deftest a-link-of-no-stated-direction-is-declared
  (testing "a 462 of no set is related, and no more"
    (let [r (pivot :unimarc (mxc :unimarc ["462" " 0" "t" "Une partie"]))]
      (is (= [[:other]] (map (fn [s] [(:event s)]) (statements/of-area r :related))))
      (is (re-find #"tag=\"787\"" (out :marc21 r)))
      (is (not (re-find #"type=\"(host|constituent)\"" (out :mods r))))
      (doseq [to targets] (is (= :faithful (verdict to r)) to))))
  (doseq [[fmt field] [[:intermarc ["455" "  " "t" "Une partie"]]]
          :let [r (pivot fmt (mxc fmt field))]]
    (testing (pr-str field)
      (is (empty? (statements/of-area r :host)))
      (doseq [to targets]
        (is (not (str/includes? (out to r) (last field))) to)
        (is (some #(= (keyword (name fmt) (str "f" (first field) "_t")) (dx/loss-source-field %)) (:loss (export to r))) to)))))

(deftest an-intermarc-uniform-title-is-its-access-point
  (let [r (pivot :intermarc (mxc :intermarc ["145" "  " "3" "17153343" "w" ".0..b.eng." "a" "Turrican" "u" "02" "h" "II" "i" "The final fight" "m" "anglais"]))]
    (is (= ["Turrican. II. The final fight. anglais"] (keep #(when (= :canon/uniform-title (:predicate %)) (:value %)) (:assertions r))))
    (is (re-find #"(?s)<titleInfo type=\"uniform\">\s*<title>Turrican. anglais</title>" (out :mods r)))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))

(deftest the-plus-before-an-accompanying-item-is-written-once
  (doseq [[sfs want] {["a" "210 p. ;" "c" "23 cm +" "e" "1 CD"] "210 p. ; 23 cm + 1 CD"
                      ["a" "210 p. ;" "c" "23 cm + "]           "210 p. ; 23 cm"
                      ["a" "1 logiciel C++"]                    "1 logiciel C++"}
          :let [src (str "<record xmlns=\"http://www.loc.gov/MARC21/slim\"><leader>00000cam a2200000 i 4500</leader><controlfield tag=\"001\">t1</controlfield>"
                         "<datafield tag=\"245\" ind1=\"0\" ind2=\"0\"><subfield code=\"a\">T</subfield></datafield><datafield tag=\"300\" ind1=\" \" ind2=\" \">"
                         (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>"))) "</datafield></record>")
                r   (pivot :marc21 src)]]
    (is (= want (statements/compose (first (statements/of-area r :physical)))))
    (is (str/includes? (out :dc r) (str "<dc:format>" want "</dc:format>")))
    (is (str/includes? (out :mods r) (str "<extent>" want "</extent>")))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))

(deftest several-languages-is-said-of-the-text
  (let [r (pivot :intermarc (str/replace (mxc :intermarc) "</mxc:controlfield>" (str "</mxc:controlfield><mxc:controlfield tag=\"008\">970701c 1834                 bemul aaxxb      </mxc:controlfield>")))]
    (is (= [["mul"]] (map #(map :text (:parts %)) (statements/of-area r :language))))
    (is (str/includes? (out :dc r) "<dc:language>mul</dc:language>"))
    (is (str/includes? (out :mods r) ">mul</languageTerm>"))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))
