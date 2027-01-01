(ns palomar.input-test
  "An input document is decoded as it says it is encoded, and never damaged
   in silence (ADR 0170)."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.cli :as cli]
            [palomar.convert :as convert]
            [palomar.input :as input]))

(defn- marcxml [encoding]
  (str (when encoding (str "<?xml version=\"1.0\" encoding=\"" encoding "\"?>\n"))
       "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record><leader>00000nam a2200000 a 4500</leader>"
       "<controlfield tag=\"001\">x1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \"><subfield code=\"a\">Orléans, Zoé</subfield></datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\"><subfield code=\"a\">Été à Orléans</subfield></datafield>"
       "</record></collection>"))

(defn- file-of
  "A temporary file of `bom` (byte values) then `s` in `charset`."
  [bom ^String s ^String charset]
  (let [f (java.io.File/createTempFile "palomar-input-" ".xml")]
    (.deleteOnExit f)
    (with-open [o (io/output-stream f)]
      (.write o (byte-array (map unchecked-byte bom)))
      (.write o (.getBytes s charset)))
    (.getPath f)))

(defn- convert-file [path & more]
  (cli/run (into ["convert" path "--from" "marc21" "--to" "dc"] more)))

(deftest a-document-is-read-in-the-encoding-it-states
  (doseq [[what path] {"ISO-8859-1, declared"        (file-of [] (marcxml "ISO-8859-1") "ISO-8859-1")
                       "windows-1252, declared"      (file-of [] (marcxml "windows-1252") "windows-1252")
                       "UTF-8, declared"             (file-of [] (marcxml "UTF-8") "UTF-8")
                       "UTF-8, nothing declared"     (file-of [] (marcxml nil) "UTF-8")
                       "UTF-8, byte-order mark"      (file-of [0xEF 0xBB 0xBF] (marcxml "UTF-8") "UTF-8")
                       "UTF-16LE, byte-order mark"   (file-of [0xFF 0xFE] (marcxml "UTF-16") "UTF-16LE")
                       "UTF-16BE, byte-order mark"   (file-of [0xFE 0xFF] (marcxml "UTF-16") "UTF-16BE")
                       "UTF-16BE, no mark"           (file-of [] (marcxml "UTF-16BE") "UTF-16BE")}]
    (testing what
      (let [{:keys [exit out err]} (convert-file path)]
        (is (= 0 exit) err)
        (is (str/includes? out "<dc:title>Été à Orléans</dc:title>"))
        (is (str/includes? out "<dc:creator>Orléans, Zoé</dc:creator>")))
      (testing "streamed, the same document"
        (let [out-file (str path ".out")
              {:keys [exit err]} (convert-file path "--stream" "--out" out-file)]
          (is (= 0 exit) err)
          (is (str/includes? (slurp out-file) "<dc:title>Été à Orléans</dc:title>"))
          (io/delete-file out-file true)))
      (testing "and one digest, in batch and in stream"
        (is (= (convert/source-digest path)
               (get-in (first (:records (convert/to-wemi :marc21 {} (input/text path)))) [:provenance :source :sha256])))))))

(deftest bytes-that-are-no-character-are-refused
  (testing "latin-1 bytes in a document that is UTF-8 by default, or declares it: an error, no U+FFFD"
    (doseq [path [(file-of [] (marcxml nil) "ISO-8859-1") (file-of [] (marcxml "UTF-8") "ISO-8859-1")]]
      (doseq [more [[] ["--guard"] ["--stream" "--out" (str path ".out")]]]
        (let [{:keys [exit out err]} (apply convert-file path more)]
          (is (= 2 exit) (str more))
          (is (= "" out))
          (is (str/includes? err "not valid UTF-8"))))
      (is (not (.exists (io/file (str path ".out")))) "nothing is published")))
  (testing "an unknown encoding is named"
    (let [{:keys [exit err]} (convert-file (file-of [] (marcxml "MARC-8") "UTF-8"))]
      (is (= 2 exit))
      (is (str/includes? err "\"MARC-8\"")))))

(deftest every-command-refuses-a-document-it-cannot-decode
  (let [path (file-of [] (marcxml nil) "ISO-8859-1")]
    (doseq [[command & more] [["validate"] ["inspect"] ["reconcile"] ["conformance"] ["report" "--to" "dc"] ["audit" "--to" "dc"]
                              ["apply-repairs" "--to" "dc"]]]
      (let [{:keys [exit out err]} (cli/run (into [command path "--from" "marc21"] more))]
        (is (= [2 ""] [exit out]) command)
        (is (str/includes? err "not valid UTF-8") command)))))

(deftest a-json-text-is-one-value
  (testing "what follows the value is an error, not ignored (RFC 8259)"
    (is (= {"a" [1]} (input/json-value " {\"a\":[1]}\n")))
    (is (= 1 (input/json-value "1")))
    (doseq [s ["{} {}" "{}x" "[1],"]]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"not one JSON value" (input/json-value s)) s))
    (doseq [s ["" "{" "<html>"]]
      (is (thrown? Exception (input/json-value s)) s))))
