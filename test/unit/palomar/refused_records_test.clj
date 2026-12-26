(ns palomar.refused-records-test
  "A conversion counts the records the target writes, not the records it
   hands the target (ADR 0131): a record the target cannot write (a MODS
   record to MARC 21, which needs a type of record MODS gives no code for;
   a museum object of no type MARC 21 has a code for) is refused, counted
   as refused, and its loss declared. When the target refuses every record
   the conversion writes none: it fails, exit 3, in batch and in stream, as
   when the import reads none."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]))

(def ^:private mods
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>A book</title></titleInfo>"
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods>"))

(defn- lido [id work-type]
  (str "<lido:lido><lido:lidoRecID lido:source=\"X\" lido:type=\"local\">" id "</lido:lidoRecID><lido:descriptiveMetadata xml:lang=\"en\">"
       (when work-type
         (str "<lido:objectClassificationWrap><lido:objectWorkTypeWrap><lido:objectWorkType><lido:term>" work-type
              "</lido:term></lido:objectWorkType></lido:objectWorkTypeWrap></lido:objectClassificationWrap>"))
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>T " id
       "</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "</lido:descriptiveMetadata></lido:lido>"))

(defn- lido-wrap [& recs]
  (str "<lido:lidoWrap xmlns:lido=\"http://www.lido-schema.org\">" (apply str recs) "</lido:lidoWrap>"))

(defn- tmp [content suffix]
  (let [f (java.io.File/createTempFile "palomar-refused-" suffix)]
    (.deleteOnExit f)
    (spit f content)
    (.getPath f)))

(deftest a-record-the-target-cannot-write-is-not-counted-written
  (let [r (convert/convert {:from :mods :to :marc21 :source mods})]
    (is (= 0 (:records r)))
    (is (= 1 (:refused r)))
    (is (contains? (get-in r [:loss :by-edge :export :by-source-field]) :marc21/leader)
        "its loss is declared")))

(deftest a-conversion-whose-every-record-is-refused-fails
  (testing "batch"
    (let [in  (tmp mods ".xml")
          out (str in ".out")
          res (cli/run ["convert" "--from" "mods" "--to" "marc21" "--out" out in])]
      (is (= 3 (:exit res)) (:err res))
      (is (str/includes? (:err res) "no record written") (:err res))
      (is (not (.exists (io/file out))) "nothing published")))
  (testing "stream: an object of no type MARC 21 has a code for"
    (let [in  (tmp (lido-wrap (lido "1" nil)) ".xml")
          out (str in ".out")
          res (cli/run ["convert" "--from" "lido" "--to" "marc21-object" "--stream" "--out" out in])]
      (is (= 3 (:exit res)) (:err res))
      (is (str/includes? (:err res) "no record written") (:err res))
      (is (not (.exists (io/file out))))))
  (testing "a stream that writes some records counts those"
    (let [res (atom [])
          r   (convert/convert-stream {:from :lido :to :marc21-object
                                       :records (with-open [rd (java.io.StringReader. (lido-wrap (lido "1" nil) (lido "2" "painting")))]
                                                  (doall (convert/stream-source :lido {:validate? false} rd)))}
                                      #(swap! res conj %))]
      (is (= 1 (:records r)))
      (is (= 1 (:refused r)))
      (is (= 1 (count @res))))))
