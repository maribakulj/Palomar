(ns palomar.plugins.mods.stated-qualifiers-test
  "What a MODS record says of a value is read with it (ADR 0149): a `url`
   with a display label links what the label says, not the resource; an
   identifier the source says is invalid is not the resource's; a
   transcribed date the institution qualifies is no firm date, and a range's
   bounds are one value; a name's typed parts are joined as a name reads,
   its date no part of it. A text's links are not said to be images."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.diagnostics :as dx]
            [palomar.fidelity :as fid]))

(defn- mods [& body]
  (str "<modsCollection xmlns=\"http://www.loc.gov/mods/v3\"><mods version=\"3.7\">"
       "<titleInfo><title>A book</title></titleInfo>"
       (apply str body)
       "<recordInfo><recordIdentifier>m1</recordIdentifier></recordInfo></mods></modsCollection>"))

(defn- canon [src pred]
  (set (keep #(when (and (= pred (:predicate %)) (string? (:value %))) (:value %))
             (:assertions (first (:records (convert/to-wemi :mods {} src)))))))

(defn- import-losses [src]
  (let [{:keys [records ingest]} (convert/to-wemi :mods {} src)]
    (filter #(= :import (dx/loss-edge %)) (concat (dx/losses ingest) (mapcat (comp dx/losses :diagnostics) records)))))

(defn- out [src to] (:output (convert/convert {:from :mods :to to :source src})))

(def ^:private toc (mods "<location><url displayLabel=\"Table of contents only\">http://example.org/toc.html</url></location>"))
(def ^:private item (mods "<location><url usage=\"primary display\">http://example.org/item</url></location>"))

(deftest a-labelled-url-is-not-the-resource
  (is (empty? (canon toc :canon/digital-object)))
  (doseq [to [:dc :mods :linked-art]]
    (is (not (str/includes? (out toc to) "toc.html")) (name to)))
  (is (= :faithful (fid/verdict (fid/audit {:from :mods :to :linked-art :source toc})))))

(deftest a-text-s-link-is-no-image
  (let [doc (json/read-str (out item :linked-art))]
    (is (= [{"type" "LinguisticObject"
             "digitally_carried_by" [{"type" "DigitalObject" "access_point" [{"id" "http://example.org/item" "type" "DigitalObject"}]}]}]
           (get doc "subject_of")))
    (is (not (str/includes? (out item :linked-art) "Digital Image")))
    (is (nil? (get doc "representation")))))

(deftest an-invalid-identifier-is-not-the-resource-s
  (let [src (mods "<identifier type=\"isbn\" invalid=\"yes\">0316000000</identifier><identifier type=\"lccn\">50012345</identifier>")]
    (is (= #{"50012345"} (canon src :canon/identifier)))
    (doseq [to [:dc :mods :linked-art]]
      (is (not (str/includes? (out src to) "0316000000")) (name to)))))

(deftest a-qualified-transcribed-date-is-no-firm-date
  (let [src (mods "<originInfo><dateIssued qualifier=\"questionable\">1850</dateIssued></originInfo>")]
    (is (empty? (canon src :canon/date)))
    (is (not (str/includes? (out src :dc) "1850")))
    (is (some #(= "1850" (get-in % [:detail :loss/value])) (import-losses src)))))

(deftest a-transcribed-range-is-one-date
  (testing "its bounds unqualified: one value"
    (let [src (mods "<originInfo><dateCreated point=\"start\">1840</dateCreated><dateCreated point=\"end\">1845</dateCreated></originInfo>")]
      (is (= #{"1840-1845"} (canon src :canon/date)))))
  (testing "one bound qualified: neither is read, both reported"
    (let [src (mods "<originInfo><dateCreated point=\"start\" qualifier=\"approximate\">1840</dateCreated><dateCreated point=\"end\">1845</dateCreated></originInfo>")]
      (is (empty? (canon src :canon/date)))
      (is (every? (set (keep #(get-in % [:detail :loss/value]) (import-losses src))) ["1840" "1845"])))))

(deftest typed-name-parts-are-joined-as-a-name
  (let [src (mods "<name type=\"personal\"><namePart type=\"given\">John</namePart><namePart type=\"family\">Smith</namePart><namePart type=\"date\">1900-1980</namePart></name>"
                  "<name type=\"personal\"><namePart>Louis</namePart><namePart type=\"termsOfAddress\">XIV</namePart><namePart type=\"termsOfAddress\">King of France</namePart></name>")]
    (is (= #{"Smith, John" "Louis XIV, King of France"} (canon src :canon/agent)))
    (is (some #(= {:name "Smith, John" :date "1900-1980"} (get-in % [:detail :loss/value])) (import-losses src)))))
