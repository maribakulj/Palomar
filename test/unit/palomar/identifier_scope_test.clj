(ns palomar.identifier-scope-test
  "An identifier says what its source says it is the number of (ADR 0231): the
   resource, one volume of it, or a binding; one that has not the form of its
   kind is kept, where a target has a place for it, as malformed."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]
            [palomar.plugins.identifiers :as identifiers]))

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

(defn- lost
  "The values the export of `r` to `to`, or the reading of its source, declares lost of `field`."
  [to r field]
  (set (keep #(when (= field (dx/loss-source-field %)) (get-in % [:detail :loss/value]))
             (concat (:loss (export to r)) (dx/losses (:diagnostics r))))))

(defn- verdict
  ([to r] (verdict to r identity))
  ([to r mutate]
   (let [real (var-get #'convert/exporters)]
     (with-redefs [convert/exporters (update-in real [to :render] (fn [f] (comp mutate f)))]
       (fid/verdict (fid/audit-record to r))))))

(def ^:private targets [:marc21 :mods :dc :ntriples :turtle :linked-art])

(def ^:private set-of-two
  {:intermarc (mxc :intermarc ["020" "  " "a" "84-313-0561-4" "b" "vol. 1"] ["020" "  " "a" "84-313-1133-9" "b" "vol. 2"] ["020" "  " "a" "84-313-0000-0" "b" "rel."])
   :unimarc   (mxc :unimarc ["010" "  " "a" "84-313-0561-4" "b" "vol. 1"] ["010" "  " "a" "84-313-1133-9" "b" "vol. 2"] ["010" "  " "a" "84-313-0000-0" "b" "rel."])})

(deftest the-number-of-a-volume-does-not-identify-the-set
  (doseq [[fmt src] set-of-two :let [r (pivot fmt src)]]
    (testing (name fmt)
      (is (= {"84-313-0561-4" true "84-313-1133-9" true "84-313-0000-0" false}
             (into {} (keep #(when (= :isbn (:kind %)) [(:value %) (:part? %)])) (identifiers/occurrences r))))
      (is (str/includes? (out :marc21 r) "<subfield code=\"a\">8431305614</subfield><subfield code=\"q\">vol. 1</subfield>"))
      (is (re-find #"(?s)<relatedItem type=\"constituent\"><part><text>vol. 1</text></part><identifier type=\"isbn\">84-313-0561-4</identifier></relatedItem>" (out :mods r)))
      (is (str/includes? (out :mods r) "displayLabel=\"rel.\">84-313-0000-0</identifier>"))
      (doseq [to [:dc :ntriples :linked-art]]
        (testing to
          (is (str/includes? (out to r) "ISBN 84-313-0561-4 (vol. 1)") "a text about the set")
          (is (not (re-find #"(<dc:identifier>|content\":\"|\")84-313-0561-4" (out to r))) "no identifier of it")
          (is (str/includes? (out to r) "84-313-0000-0"))
          (is (not (contains? (lost to r :canon/identifier) "84-313-0561-4")))))
      (doseq [to targets] (is (= :faithful (verdict to r)) to)))))

(deftest the-number-of-the-volume-the-record-describes-is-its-own
  (let [r (pivot :unimarc (str/replace (mxc :unimarc ["010" "  " "a" "84-313-0561-4" "b" "vol. 1"] ["225" "1 " "a" "Collection" "v" "1"]) "zzz" ""))]
    (is (= [false] (keep #(when (= :isbn (:kind %)) (:part? %)) (identifiers/occurrences r))))
    (is (str/includes? (out :dc r) "84-313-0561-4"))))

(deftest a-volume-s-number-written-as-the-set-s-is-seen
  (let [r (pivot :unimarc (:unimarc set-of-two))]
    (is (= :flagged (verdict :mods r #(-> % (str/replace "<relatedItem type=\"constituent\"><part><text>vol. 1</text></part>" "") (str/replace "84-313-0561-4</identifier></relatedItem>" "84-313-0561-4</identifier>")))))
    (is (= :flagged (verdict :mods r #(str/replace % "<text>vol. 1</text>" "<text>vol. 3</text>"))))))

(deftest a-product-code-of-twelve-digits-is-well-formed
  (let [r (pivot :intermarc (mxc :intermarc ["038" "  " "a" "807297458817"]))]
    (is (re-find #"tag=\"024\" ind1=\"3\"[^>]*>\s*<subfield code=\"a\">807297458817<" (out :marc21 r)))
    (is (not (str/includes? (out :mods r) "invalid")))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))

(deftest a-malformed-number-is-kept-and-is-no-isbn
  (doseq [[fmt src] {:intermarc (mxc :intermarc ["038" "  " "a" "978233287708"] ["020" "  " "a" "ISBN058255818"] ["022" "  " "a" "1234-56"])
                     :unimarc   (mxc :unimarc ["073" " 0" "a" "978233287708"] ["010" "  " "a" "ISBN058255818"] ["011" "  " "a" "1234-56"])}
          :let [r (pivot fmt src) marc (out :marc21 r) mods (out :mods r)]]
    (testing (name fmt)
      (testing "MARC 21 has a subfield for an invalid one"
        (is (re-find #"tag=\"020\"[^>]*>\s*<subfield code=\"z\">ISBN058255818<" marc))
        (is (re-find #"tag=\"024\" ind1=\"3\"[^>]*>\s*<subfield code=\"z\">978233287708<" marc))
        (is (re-find #"tag=\"022\"[^>]*>\s*<subfield code=\"y\">1234-56<" marc)))
      (testing "MODS an attribute"
        (is (str/includes? mods "<identifier type=\"isbn\" invalid=\"yes\">ISBN058255818</identifier>"))
        (is (str/includes? mods "invalid=\"yes\">978233287708</identifier>")))
      (testing "the others say that it is a wrong one"
        (is (str/includes? (out :dc r) "<dc:description>ISBN erroné : ISBN058255818</dc:description>"))
        (is (not (re-find #"(?i)urn:isbn" (out :dc r)))))
      (doseq [to targets] (is (= :faithful (verdict to r)) to))
      (testing "written as a valid one, it is seen"
        (is (= :flagged (verdict :marc21 r #(str/replace % "<subfield code=\"z\">ISBN" "<subfield code=\"a\">ISBN"))))
        (is (= :flagged (verdict :mods r #(str/replace % "<identifier type=\"isbn\" invalid=\"yes\">ISBN058255818" "<identifier>ISBN05825581"))))))))

(deftest the-numbers-of-printed-music-are-read-as-the-bnf-converts-them
  (let [r (pivot :intermarc (mxc :intermarc ["023" "2 " "a" "H.M. 9021"] ["023" "1 " "a" "HA 9021"] ["024" "  " "a" "M-2018-9021-0"] ["027" "  " "m" "XPARTX 1234"]))
        marc (out :marc21 r)]
    (is (re-find #"tag=\"028\" ind1=\"2\"[^>]*>\s*<subfield code=\"a\">H.M. 9021<" marc))
    (is (re-find #"tag=\"028\" ind1=\"3\"[^>]*>\s*<subfield code=\"a\">HA 9021<" marc))
    (is (re-find #"tag=\"028\" ind1=\"1\"[^>]*>\s*<subfield code=\"a\">XPARTX 1234<" marc))
    (is (re-find #"tag=\"024\" ind1=\"2\"[^>]*>\s*<subfield code=\"a\">M201890210<" marc))
    (doseq [to targets] (is (= :faithful (verdict to r)) to))))
