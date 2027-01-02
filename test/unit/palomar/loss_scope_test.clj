(ns palomar.loss-scope-test
  "A loss accounts only for what it names (ADR 0085). Linked Art writes two
   subjects of one heading, list and number as one node, and reports neither as
   unwritten: a loss that called the second not expressed, naming no value,
   accounted for the first one's heading, dropped."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(def ^:private source
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"UNIMARC\" id=\"ark:/12148/cbl1\" type=\"Bibliographic\">"
       "<mxc:leader>     kam  22        450 </mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNFl1</mxc:controlfield>"
       "<mxc:datafield tag=\"200\" ind1=\"1\" ind2=\" \"><mxc:subfield code=\"a\">Mademoiselle Bony</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"608\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"3\">11932843</mxc:subfield><mxc:subfield code=\"a\">Portraits</mxc:subfield><mxc:subfield code=\"2\">rameau</mxc:subfield></mxc:datafield>"
       "<mxc:datafield tag=\"608\" ind1=\" \" ind2=\" \"><mxc:subfield code=\"3\">11932843</mxc:subfield><mxc:subfield code=\"a\">Portraits</mxc:subfield><mxc:subfield code=\"2\">rameau</mxc:subfield></mxc:datafield>"
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- drop-type [label doc]
  (str/join "\n" (for [l (str/split-lines doc)]
                   (let [d (json/read-str l)]
                     (if-let [t (first (filter #(= label (get % "_label")) (get d "classified_as")))]
                       (json/write-str (update d "classified_as" #(vec (remove #{t} %))))
                       l)))))

(deftest two-subjects-of-one-node-are-both-written
  (let [{:keys [output loss]} (convert/convert {:from :unimarc :to :linked-art :source source})
        r      (first (:records (convert/to-wemi :unimarc {} source)))
        losses ((get-in (var-get #'convert/exporters) [:linked-art :losses]) r)]
    (is (= 1 (count (re-seq #"\"_label\":\"Portraits\"" output))) output)
    (is (not-any? #(= :canon/subject (dx/loss-source-field %)) losses))
    (is (= :faithful (fid/verdict (fid/audit {:from :unimarc :to :linked-art :source source}))))
    (is (some? loss))))

(deftest the-shared-node-dropped-is-flagged
  (doseq [label ["Portraits" "text"] :let [real (var-get #'convert/exporters)]]
    (with-redefs [convert/exporters (update-in real [:linked-art :render] (fn [render] (comp (partial drop-type label) render)))]
      (is (= :flagged (fid/verdict (fid/audit {:from :unimarc :to :linked-art :source source})))))))
