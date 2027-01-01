(ns palomar.bnf-notes-test
  "The notes of the BnF's records (ADR 0233): each read with the kind its field
   has, by the evidence of the BnF's own conversion of INTERMARC to UNIMARC;
   one on a copy, or whose meaning is not known, declared by its tag."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.qualified :as qualified]))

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

(defn- notes [r] (mapv (juxt :value :coord) (qualified/values r :canon/note :canon/note-kind)))
(defn- note-of [fmt & field] (notes (pivot fmt (mxc fmt (vec field)))))

(deftest each-intermarc-note-is-read-with-its-kind
  (doseq [[field want]
          {["331" "1 " "a" "Nadina" "e" "chanté en shwali" "l" "9 min 34 s"]                       [["Nadina : chanté en shwali (9 min 34 s)" :contents]]
           ["331" "  " "a" "Love" "l" "3 min 56 s" "j" "remix by DJ Fly"]                          [["Love (3 min 56 s) / remix by DJ Fly" :contents]]
           ["313" "  " "k" "Avec" "a" "Gérard Volat" "a" "Claude Berne"]                           [["Avec Gérard Volat, Claude Berne" :credits]]
           ["313" "  " "a" "Détail du personnel"]                                                  [["Détail du personnel" :credits]]
           ["314" "2 " "p" "fr" "a" "Paris" "c" "BnF" "d" "20050608"]                              [["Enregistrement : (fr) Paris, BnF, 20050608" nil]]
           ["314" "2 " "d" "19660804" "d" "19660800"]                                              [["Enregistrement : 19660804 - 19660800" nil]]
           ;; a part of blanks says nothing, and a field of them is no note
           ["314" "2 " "a" "Paris" "d" "        "]                                                 [["Enregistrement : Paris" nil]]
           ["314" "2 " "d" "        "]                                                             []
           ["315" "1 " "a" "Paris" "p" "fr" "c" "Opéra-Bastille" "d" "2025-11-11"]                 [["Première représentation : Paris (fr), Opéra-Bastille, 2025-11-11" nil]]
           ["316" "  " "p" "fr" "d" "19920214"]                                                    [["Première diffusion : (fr), 19920214" nil]]
           ["309" "  " "a" "Le Peintre graveur / Bartsch" "v" "150-152"]                           [["Le Peintre graveur / Bartsch, 150-152" nil]]
           ["325" "  " "a" "Dans Fables" "m" "Paris" "n" "BnF" "u" "Impr. 4"]                      [["Source : Dans Fables. Paris. BnF. Impr. 4" nil]]
           ["337" "  " "k" "Configuration requise" "a" "Mega Drive" "a" "téléviseur" "k" "Autre" "a" "Genesis" "a" "téléviseur"]
           [["Configuration requise : Mega Drive ; téléviseur. Autre : Genesis ; téléviseur" :system-requirements]]
           ["326" "  " "a" "Mensuel"]                                                              [["Mensuel" :frequency]]
           ["350" "  " "a" "Titre de la jaquette"]                                                 [["Titre de la jaquette" nil]]
           ["830" "  " "a" "Un résumé"]                                                            [["Un résumé" :abstract]]}]
    (testing (pr-str field)
      (is (= want (apply note-of :intermarc field)))
      (let [r (pivot :intermarc (mxc :intermarc field))]
        (doseq [to targets] (is (= :faithful (verdict to r)) to))))))

(deftest each-unimarc-note-is-read-with-its-kind
  (doseq [[field want]
          {["464" " 1" "t" "Nadina" "o" "chanté en shwali (9 min 34 s)"] [["Nadina : chanté en shwali (9 min 34 s)" :contents]]
           ["323" "  " "a" "Avec Gérard Volat"]                          [["Avec Gérard Volat" :credits]]
           ["321" "1 " "a" "Bartsch" "c" "150-152"]                      [["Bartsch, 150-152" nil]]
           ["320" "  " "a" "Bibliogr. p. 12"]                            [["Bibliogr. p. 12" :bibliography]]
           ["322" "  " "a" "Images de X"]                                [["Images de X" :production-credits]]
           ["333" "  " "a" "À partir de 9 ans"]                          [["À partir de 9 ans" :audience]]
           ["326" "  " "a" "Mensuel"]                                    [["Mensuel" :frequency]]
           ["337" "  " "a" "Configuration requise : PC"]                 [["Configuration requise : PC" :system-requirements]]}]
    (testing (pr-str field) (is (= want (apply note-of :unimarc field))))))

(deftest each-kind-of-note-has-its-field
  (let [src (mxc :unimarc ["320" "  " "a" "Bibliogr."] ["322" "  " "a" "Images"] ["323" "  " "a" "Avec X"] ["326" "  " "a" "Mensuel"]
                 ["327" "  " "a" "Sommaire"] ["330" "  " "a" "Résumé"] ["333" "  " "a" "Enfants"] ["337" "  " "a" "PC"] ["300" "  " "a" "Autre"])
        r   (pivot :unimarc src)
        marc (out :marc21 r) mods (out :mods r)]
    (is (= {"504" "Bibliogr." "508" "Images" "511" "Avec X" "310" "Mensuel" "505" "Sommaire" "520" "Résumé" "521" "Enfants" "538" "PC" "500" "Autre"}
           (into {} (for [[_ t v] (re-seq #"(?s)tag=\"(310|5\d\d)\"[^>]*>\s*<subfield code=\"a\">([^<]*)" marc)] [t v]))))
    (doseq [e ["<note type=\"bibliography\">Bibliogr.</note>" "<note type=\"creation/production credits\">Images</note>" "<note type=\"performers\">Avec X</note>"
               "<frequency>Mensuel</frequency>" "<tableOfContents>Sommaire</tableOfContents>" "<abstract>Résumé</abstract>"
               "<targetAudience>Enfants</targetAudience>" "<note type=\"system details\">PC</note>" "<note>Autre</note>"]]
      (is (str/includes? mods e) e))
    (testing "and comes back of that kind"
      (doseq [[to doc] {:marc21 marc :mods mods}]
        (is (= (set (notes r)) (set (notes (first (:records (convert/to-wemi to {} doc)))))) to)))
    (testing "a note moved to another kind's field is seen"
      (is (= :flagged (verdict :marc21 r #(str/replace % "tag=\"538\"" "tag=\"500\""))))
      (is (= :flagged (verdict :marc21 r #(str/replace % "tag=\"521\" ind1=\"8\"" "tag=\"520\" ind1=\" \"")))))))

(deftest a-note-on-a-copy-or-of-unknown-meaning-is-declared-by-its-tag
  (doseq [[fmt field] [[:unimarc ["316" "  " "a" "Exemplaire relié"]] [:unimarc ["317" "  " "a" "Ex-libris"]] [:unimarc ["371" "  " "a" "libre"]]
                       [:unimarc ["325" "  " "t" "Reproduction"]] [:intermarc ["393" "  " "a" "560 feuilles à la BnF"]]
                       ;; the BnF writes "Tournage" of a print of 1714
                       [:intermarc ["314" "3 " "d" "17140000"]] [:intermarc ["314" "  " "a" "Puteaux"]]]
          :let [r (pivot fmt (mxc fmt field)) p (keyword (name fmt) (str "f" (first field) "_" (nth field 2)))]]
    (testing (pr-str field)
      (is (empty? (notes r)))
      (doseq [to targets]
        (is (some #(= p (dx/loss-source-field %)) (:loss (export to r))) to)
        (is (not (str/includes? (out to r) (nth field 3))) to)))))

(deftest the-same-record-says-the-same-in-both-formats
  (testing "a track, as the BnF itself converts it"
    (is (= (note-of :intermarc "331" "  " "a" "Sarah" "l" "11 min 49 s") (note-of :unimarc "464" " 1" "t" "Sarah (11 min 49 s)")))))
