(ns palomar.plugins.lrmoo.ntriples-test
  "The RDF 1.1 N-Triples reader on RDF Palomar did not write (audit test 10):
   escaped literals, language tags, datatypes, blank nodes, comments, and
   located syntax errors."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.plugins.lrmoo.ntriples :as nt]))

(deftest reads-iris-literals-and-blank-nodes
  (is (= [[{:iri "http://ex/s"} {:iri "http://ex/p"} {:iri "http://ex/o"}]
          [{:bnode "b0"} {:iri "http://ex/p"} {:bnode "b1"}]]
         (nt/parse (str "<http://ex/s> <http://ex/p> <http://ex/o> .\n"
                        "_:b0 <http://ex/p> _:b1 .")))))

(deftest unescapes-literals
  (testing "ECHAR and UCHAR escapes become the characters they stand for"
    (is (= {:lit "a \"quoted\"\ttab\nline \\ é 𝄞"}
           (nth (first (nt/parse (str "<s:x> <p:y> \"a \\\"quoted\\\"\\ttab\\nline \\\\ "
                                      "\\u00E9 \\U0001D11E\" ."))) 2)))))

(deftest keeps-language-tags-and-datatypes
  (is (= {:lit "Les Misérables" :lang "fr-FR"}
         (nth (first (nt/parse "<s:x> <p:y> \"Les Misérables\"@fr-FR .")) 2)))
  (is (= {:lit "1862" :datatype "http://www.w3.org/2001/XMLSchema#gYear"}
         (nth (first (nt/parse "<s:x> <p:y> \"1862\"^^<http://www.w3.org/2001/XMLSchema#gYear> .")) 2))))

(deftest skips-comments-and-blank-lines
  (is (= 1 (count (nt/parse (str "# a comment\n\n"
                                 "   <s:x> <p:y> \"v\" . # trailing comment\n"
                                 "\t\n"))))))

(deftest a-blank-node-label-does-not-swallow-the-final-dot
  (is (= {:bnode "a.b"} (nth (first (nt/parse "<s:x> <p:y> _:a.b.")) 2))))

(deftest syntax-errors-are-located-never-guessed
  (doseq [[label bad col] [["no final dot"            "<s:x> <p:y> <o:z>"        18]
                           ["unterminated literal"    "<s:x> <p:y> \"open ."     13]
                           ["a literal as a subject"  "\"s\" <p:y> <o:z> ."      1]
                           ["a space inside an IRI"   "<s:x> <p:y> <o z> ."      15]
                           ["a bad escape"            "<s:x> <p:y> \"a\\qb\" ."  15]
                           ["a bad language tag"      "<s:x> <p:y> \"v\"@-x ."   16]
                           ["trailing garbage"        "<s:x> <p:y> <o:z> . x"    21]]]
    (testing label
      (let [e (try (nt/parse (str "<a:b> <c:d> <e:f> .\n" bad)) nil
                   (catch clojure.lang.ExceptionInfo e e))]
        (is (some? e))
        (is (= {:line 2 :column col} (ex-data e)))))))

(deftest the-grammar-edges-are-held
  (testing "an escape that is no Unicode scalar value is a located error, not a JVM exception (audit L7)"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"not a Unicode scalar value"
                          (nt/parse "<http://ex/s> <http://ex/p> \"\\U00110000\" .")))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"not a Unicode scalar value"
                          (nt/parse "<http://ex/s> <http://ex/p> \"\\uD800\" ."))))
  (testing "an IRI must be absolute, and an escape cannot smuggle in a forbidden character"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"not an absolute IRI"
                          (nt/parse "<s> <http://ex/p> <http://ex/o> .")))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"not allowed in an IRI"
                          (nt/parse "<http://ex/a\\u0020b> <http://ex/p> <http://ex/o> ."))))
  (testing "a blank node label may hold ':', a combining mark and a character beyond the BMP"
    (is (= [{:bnode "a:b\u0301\uD835\uDC00"} {:iri "http://ex/p"} {:bnode "c"}]
           (first (nt/parse "_:a:b\u0301\uD835\uDC00 <http://ex/p> _:c .")))))
  (testing "a lone CR ends a line"
    (is (= 2 (count (nt/parse "<http://ex/s> <http://ex/p> \"1\" .\r<http://ex/s> <http://ex/p> \"2\" .\r\n"))))))

(deftest reads-n-quads
  (testing "a graph label is optional; N-Triples is valid N-Quads"
    (is (= [[{:iri "http://ex/s"} {:iri "http://ex/p"} {:lit "o"} {:iri "http://ex/g"}]
            [{:iri "http://ex/s"} {:iri "http://ex/p"} {:lit "o"} nil]]
           (nt/parse-quads "<http://ex/s> <http://ex/p> \"o\" <http://ex/g> .\n<http://ex/s> <http://ex/p> \"o\" .")))
    (is (thrown? clojure.lang.ExceptionInfo
                 (nt/parse "<http://ex/s> <http://ex/p> \"o\" <http://ex/g> .")))))

(deftest term-key-names-a-node
  (is (= "http://ex/s" (nt/term-key {:iri "http://ex/s"})))
  (is (= "_:b0" (nt/term-key {:bnode "b0"})))
  (is (nil? (nt/term-key {:lit "x"}))))

(defn- reference-iri-problem
  "`iri-problem` as it was written before it was made a single pass
   (remediation 2026-12, D1): the definition the fast one must agree with."
  [iri]
  (let [bad? (fn [c] (or (<= (int c) 0x20) (#{\< \> \" \{ \} \| \^ \` \\} c)))]
    (cond
      (not (string? iri))                             "not a string"
      (not (re-find #"^[A-Za-z][A-Za-z0-9+.-]*:" iri)) "not an absolute IRI (no scheme)"
      (some bad? iri)                                 (str "holds " (pr-str (first (filter bad? iri)))
                                                           ", which an IRI may not"))))

(deftest iri-problem-agrees-with-its-definition
  (let [alphabet (vec (concat "aZ09+.-:/#%_~" [(char 0xE9) (char 0) (char 0x20) (char 0x21) (char 9) (char 10)]
                              [\< \> \" \{ \} \| \^ \` \\] [(str (char 0xD83D) (char 0xDE00))]))
        rnd      (java.util.Random. 20261214)
        gen      (fn [] (apply str (repeatedly (.nextInt rnd 12) #(alphabet (.nextInt rnd (count alphabet))))))
        cases    (concat [nil 42 "" ":" "a:" "1a:b" "http://x/y" "urn:palomar:ent:x" "http://x/a b" "h ttp://x" "é:x"
                          "http://x/\u0000" "a+b-c.d:x" "a_b:x"]
                         (repeatedly 5000 gen)
                         (map #(str "http://x/" %) (repeatedly 2000 gen)))]
    (doseq [c cases]
      (is (= (reference-iri-problem c) (nt/iri-problem c)) (pr-str c)))))
