(ns palomar.part-links-test
  "A link to materials the field specifies is not the resource's own
   digital object (ADR 0121). A MARC21 856 with a `$3` applies to that part
   of the resource (a table of contents, a sample text, one volume), as its
   definition says. It is not read onto the floor as the resource's digital
   object: MODS, Linked Art and MARC21 do not write it as the record's, and
   its loss is reported. A MODS `url` that the record also gives as the
   location of a `relatedItem` is that item's."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

(defn- df [tag ind1 ind2 & kvs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 kvs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private source
  "LoC 988615: a table of contents, beside a digitised copy."
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000nam a2200000 a 4500</leader><controlfield tag=\"001\">988615</controlfield>"
       (df "245" "1" "0" "a" "Fair trial")
       (df "856" "4" "1" "3" "Table of contents" "u" "http://www.loc.gov/catdir/toc/uchi051/86013635.html")
       (df "856" "4" "1" "u" "http://example.org/digitised")
       "</record></collection>"))

(defn- rec [] (first (:records (convert/to-wemi :marc21 {} source))))

(defn- objects [r]
  (set (keep #(when (and (= :canon/digital-object (:predicate %)) (string? (:value %))) (:value %)) (:assertions r))))

(deftest a-link-to-a-part-is-not-the-resource-s-object
  (is (= #{"http://example.org/digitised"} (objects (rec)))))

(deftest no-target-writes-it-as-the-record-s
  (doseq [to [:mods :marc21 :linked-art]]
    (let [out (:output (convert/export-records to [(rec)] {}))]
      (is (not (str/includes? out "catdir/toc")) (name to))
      (is (str/includes? out "example.org/digitised") (name to)))))

(deftest its-loss-is-reported-and-each-target-is-faithful
  (doseq [to [:dc :mods :marc21 :linked-art :ntriples]]
    (is (= :faithful (fid/verdict (fid/audit-record to (rec) [] {:with-proposals? false}))) (name to))))

(def ^:private mods
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\"><titleInfo><title>Fair trial</title></titleInfo>"
       "<location><url displayLabel=\"Publisher description\">http://www.loc.gov/catdir/description/uchi051/86013635.html</url></location>"
       "<location><url>http://example.org/digitised</url></location>"
       "<relatedItem><location><url displayLabel=\"Publisher description\">http://www.loc.gov/catdir/description/uchi051/86013635.html</url></location></relatedItem>"
       "<recordInfo><recordIdentifier>988615</recordIdentifier></recordInfo></mods>"))

(deftest a-mods-url-of-a-related-item-is-that-item-s
  (let [r (first (:records (convert/to-wemi :mods {} mods)))]
    (is (= #{"http://example.org/digitised"} (objects r)))
    (testing "and the record is still faithful on each target"
      (doseq [to [:dc :mods :linked-art]]
        (is (= :faithful (fid/verdict (fid/audit-record to r [] {:with-proposals? false}))) (name to))))))
