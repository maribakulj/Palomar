(ns palomar.plugins.lrmoo.rdf-read
  "Readers for the RDF syntaxes Palomar writes besides N-Triples and N-Quads:
   Turtle (https://www.w3.org/TR/turtle/), TriG (https://www.w3.org/TR/trig/)
   and compacted JSON-LD with an inline context (https://www.w3.org/TR/json-ld11/).
   The fidelity audit decodes these outputs with them (remediation B3), so a
   Turtle, TriG or JSON-LD export is checked triple by triple, as N-Triples is.

   Each reader covers a stated subset of its syntax, and refuses the rest:

   - Turtle and TriG: `@prefix`/`PREFIX`, IRIs (`<…>`, with `\\u`/`\\U`),
     prefixed names (with `\\` and `%hh` in the local part), blank node labels,
     `a`, `;` and `,` lists, string literals in single or double quotes with
     their escapes, language tags and datatypes, integers, decimals, doubles
     and booleans, comments; TriG adds `<g> { … }`, `GRAPH <g> { … }` and a
     bracketed default graph. Not read: `@base` and relative IRIs, `[ … ]`
     property lists, `( … )` collections and long (triple-quoted) strings.
   - JSON-LD: an `@context` map of prefixes and terms to IRIs; an `@graph` of
     node objects (or one node object, or an array of them); `@id`, `@type`;
     values as strings, integers, booleans, `{\"@id\"}`, `{\"@value\"}` with
     `@language` or `@type`, embedded node objects (a blank node when they have
     no `@id`) and arrays of these. Not read: remote contexts, expanded term
     definitions, `@vocab`, `@base`, `@list`, `@set`, `@reverse`, `@index`,
     `@nest`, `@included`, language and index maps, non-integer numbers, and a
     key the context does not map (a processor would drop it silently; the
     audit must not).

   What a reader does not cover throws `ex-info`, with the line and column for
   Turtle and TriG; it never returns a partial or guessed graph. Terms come back
   as `palomar.plugins.lrmoo.ntriples` returns them: `{:iri s}`, `{:bnode
   label}` or `{:lit s :lang tag :datatype iri}`."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [palomar.plugins.lrmoo.ntriples :as nt]))

(def ^:private rdf-type "http://www.w3.org/1999/02/22-rdf-syntax-ns#type")
(def ^:private xsd "http://www.w3.org/2001/XMLSchema#")

;; --- Turtle and TriG -----------------------------------------------------------

(defn- line-col
  "The 1-based line and column of offset `i` of `s`."
  [^String s i]
  (let [before (subs s 0 (min i (count s)))
        line   (inc (count (re-seq #"\r\n?|\n" before)))
        start  (max (inc (.lastIndexOf before "\n")) (inc (.lastIndexOf before "\r")))]
    [line (inc (- i start))]))

(defn- fail [st msg]
  (let [[line col] (line-col (:s st) @(:pos st))]
    (throw (ex-info (str (:syntax st) " syntax error at line " line ", column " col ": " msg)
                    {:line line :column col}))))

(defn- peek-char [st]
  (let [^String s (:s st) i @(:pos st)]
    (when (< i (count s)) (.charAt s (int i)))))

(defn- looking-at? [st ^String word]
  (.startsWith ^String (:s st) word (int @(:pos st))))

(defn- advance! [st n] (vswap! (:pos st) + n))

(defn- skip-ws!
  "Skip white space and comments."
  [st]
  (loop []
    (when-let [c (peek-char st)]
      (cond
        (Character/isWhitespace c) (do (advance! st 1) (recur))
        (= c \#) (do (while (when-let [c (peek-char st)] (not (#{\newline \return} c))) (advance! st 1))
                     (recur))))))

(defn- expect! [st ^String token]
  (skip-ws! st)
  (when-not (looking-at? st token) (fail st (str "expected '" token "'")))
  (advance! st (count token)))

(defn- hex-char! [st n]
  (let [^String s (:s st) i @(:pos st)
        h (when (<= (+ i n) (count s)) (subs s i (+ i n)))]
    (when-not (and h (re-matches #"[0-9A-Fa-f]+" h)) (fail st (str "expected " n " hex digits")))
    (let [cp (Long/parseLong h 16)]
      (when (or (> cp 0x10FFFF) (<= 0xD800 cp 0xDFFF))
        (fail st (str h " is not a Unicode scalar value")))
      (advance! st n)
      (String. (Character/toChars (int cp))))))

(defn- uchar!
  "After a backslash: read a `\\u`/`\\U` escape, or nil when the next character
   starts none."
  [st]
  (case (peek-char st)
    \u (do (advance! st 1) (hex-char! st 4))
    \U (do (advance! st 1) (hex-char! st 8))
    nil))

(defn- read-iriref! [st]
  (advance! st 1)
  (let [sb (StringBuilder.)]
    (loop []
      (let [c (peek-char st)]
        (cond
          (nil? c)  (fail st "unterminated IRI")
          (= c \>)  (advance! st 1)
          (= c \\)  (do (advance! st 1)
                        (.append sb ^String (or (uchar! st) (fail st "only \\u and \\U escapes are allowed in an IRI")))
                        (recur))
          :else     (do (.append sb c) (advance! st 1) (recur)))))
    (let [iri (str sb)]
      (when-let [why (nt/iri-problem iri)]
        (fail st (str "<" iri "> " why (when (str/includes? why "scheme") "; @base and relative IRIs are not read"))))
      iri)))

(defn- pn-char? [c]
  (or (Character/isLetterOrDigit (char c)) (#{\_ \-} c) (= 0xB7 (int c))
      (<= 0x0300 (int c) 0x036F) (<= 0x203F (int c) 0x2040)))

(defn- read-pname-ns!
  "The prefix before `:`, at a prefixed name or in a directive (the `:` consumed)."
  [st]
  (let [start @(:pos st)]
    (while (when-let [c (peek-char st)] (or (pn-char? c) (= c \.))) (advance! st 1))
    (when-not (= \: (peek-char st)) (fail st "expected a prefixed name (prefix:local)"))
    (let [pfx (subs (:s st) start @(:pos st))]
      (when (str/ends-with? pfx ".") (fail st "a prefix may not end with '.'"))
      (advance! st 1)
      pfx)))

(def ^:private pn-local-esc (set "_~.-!$&'()*+,;=/?#@%"))

(defn- read-pname!
  "A prefixed name, expanded against the prefixes read so far."
  [st]
  (let [pfx (read-pname-ns! st)
        ns  (or (get @(:prefixes st) pfx) (fail st (str "undeclared prefix '" pfx ":'")))
        sb  (StringBuilder.)]
    ;; PN_LOCAL may not start with '-', '.' or U+00B7 (nor a combining mark)
    (when-let [c (peek-char st)]
      (when (and (pn-char? c) (not (or (Character/isLetterOrDigit (char c)) (= c \_))))
        (fail st (str "a local name may not start with " (pr-str c)))))
    (loop []
      (let [c (peek-char st)]
        (cond
          (nil? c) nil
          (or (pn-char? c) (= c \:)) (do (.append sb c) (advance! st 1) (recur))
          ;; a '.' belongs to the name only when a name character follows it
          (= c \.) (let [^String s (:s st) j (inc @(:pos st))]
                     (when (and (< j (count s)) (let [d (.charAt s j)] (or (pn-char? d) (#{\: \% \\} d))))
                       (.append sb c) (advance! st 1) (recur)))
          (= c \%) (do (advance! st 1)
                       (let [^String s (:s st) i @(:pos st)
                             h (when (<= (+ i 2) (count s)) (subs s i (+ i 2)))]
                         (when-not (and h (re-matches #"[0-9A-Fa-f]{2}" h)) (fail st "expected two hex digits after %"))
                         (.append sb (str "%" h)) (advance! st 2) (recur)))
          (= c \\) (do (advance! st 1)
                       (let [d (peek-char st)]
                         (when-not (pn-local-esc d) (fail st (str "invalid escape \\" d " in a local name")))
                         (.append sb d) (advance! st 1) (recur))))))
    (str ns sb)))

(def ^:private echar
  {\t "\t" \b "\b" \n "\n" \r "\r" \f "\f" \" "\"" \' "'" \\ "\\"})

(defn- read-string! [st]
  (let [q (peek-char st)]
    (when (looking-at? st (str q q q)) (fail st "long (triple-quoted) strings are not read"))
    (advance! st 1)
    (let [sb (StringBuilder.)]
      (loop []
        (let [c (peek-char st)]
          (cond
            (or (nil? c) (#{\newline \return} c)) (fail st "unterminated string literal")
            (= c q)  (advance! st 1)
            (= c \\) (do (advance! st 1)
                         (if-let [u (uchar! st)]
                           (.append sb ^String u)
                           (let [e (echar (peek-char st))]
                             (when-not e (fail st (str "invalid escape \\" (peek-char st))))
                             (.append sb ^String e) (advance! st 1)))
                         (recur))
            :else    (do (.append sb c) (advance! st 1) (recur)))))
      (str sb))))

(declare read-iri-term!)

(defn- read-literal! [st]
  (let [lex (read-string! st)]
    (cond
      (= \@ (peek-char st))
      (let [m (re-find #"^@([a-zA-Z]+(?:-[a-zA-Z0-9]+)*)" (subs (:s st) @(:pos st)))]
        (when-not m (fail st "invalid language tag"))
        (advance! st (count (first m)))
        {:lit lex :lang (second m)})

      (looking-at? st "^^")
      (do (advance! st 2) {:lit lex :datatype (read-iri-term! st)})

      :else {:lit lex})))

(def ^:private numeric
  [[#"^[+-]?[0-9]+(?:\.[0-9]*)?[eE][+-]?[0-9]+|^[+-]?\.[0-9]+[eE][+-]?[0-9]+" "double"]
   [#"^[+-]?[0-9]*\.[0-9]+" "decimal"]
   [#"^[+-]?[0-9]+" "integer"]])

(defn- read-number! [st]
  (let [rest-s (subs (:s st) @(:pos st))]
    (or (some (fn [[re t]]
                (when-let [m (re-find re rest-s)]
                  (advance! st (count m))
                  {:lit m :datatype (str xsd t)}))
              numeric)
        (fail st "expected a number"))))

(defn- read-bnode! [st]
  (advance! st 2)
  (let [start @(:pos st)]
    (while (when-let [c (peek-char st)] (or (pn-char? c) (= c \.))) (advance! st 1))
    (while (and (> @(:pos st) start) (= \. (.charAt ^String (:s st) (dec @(:pos st))))) (advance! st -1))
    (when (= start @(:pos st)) (fail st "empty blank node label"))
    (subs (:s st) start @(:pos st))))

(defn- read-iri-term!
  "An IRI written as `<…>` or as a prefixed name."
  [st]
  (skip-ws! st)
  (if (= \< (peek-char st)) (read-iriref! st) (read-pname! st)))

(defn- keyword-at?
  "Is `word` (case-insensitive) at the cursor, followed by a non-name character?"
  [st word]
  (let [^String s (:s st) i @(:pos st) n (count word)]
    (and (<= (+ i n) (count s))
         (.equalsIgnoreCase ^String (subs s i (+ i n)) word)
         (or (= (+ i n) (count s)) (not (pn-char? (.charAt s (+ i n))))))))

(defn- read-term!
  "A subject, object or graph term; `allowed` ⊆ #{:iri :bnode :lit}."
  [st allowed what]
  (skip-ws! st)
  (let [c (peek-char st)]
    (cond
      (nil? c) (fail st (str "expected " what))
      (= c \[) (fail st "[ … ] property lists are not read")
      (= c \() (fail st "( … ) collections are not read")
      (and (= c \_) (looking-at? st "_:") (allowed :bnode)) {:bnode (read-bnode! st)}
      (and (#{\" \'} c) (allowed :lit)) (read-literal! st)
      (and (or (Character/isDigit c) (#{\+ \- \.} c)) (allowed :lit)) (read-number! st)
      (and (allowed :lit) (or (keyword-at? st "true") (keyword-at? st "false")))
      (let [b (if (keyword-at? st "true") "true" "false")]
        (advance! st (count b))
        {:lit b :datatype (str xsd "boolean")})
      (and (= c \<) (allowed :iri)) {:iri (read-iriref! st)}
      (allowed :iri) {:iri (read-pname! st)}
      :else (fail st (str "expected " what)))))

(defn- read-verb! [st]
  (skip-ws! st)
  (if (and (= \a (peek-char st)) (keyword-at? st "a"))
    (do (advance! st 1) {:iri rdf-type})
    {:iri (read-iri-term! st)}))

(defn- read-triples!
  "A subject and its predicate-object list, added to the output under `graph`.
   Stops before the closing `.` (or `}`)."
  [st graph]
  (let [subj (read-term! st #{:iri :bnode} "a subject (IRI or blank node)")]
    (loop []
      (let [pred (read-verb! st)]
        (loop []
          (let [obj (read-term! st #{:iri :bnode :lit} "an object")]
            (vswap! (:out st) conj (if (:quads? st) [subj pred obj graph] [subj pred obj])))
          (skip-ws! st)
          (when (= \, (peek-char st)) (advance! st 1) (recur))))
      (skip-ws! st)
      (when (= \; (peek-char st))
        (while (do (skip-ws! st) (= \; (peek-char st))) (advance! st 1))
        (skip-ws! st)
        (when-not (#{\. \} nil} (peek-char st)) (recur))))))

(defn- read-directive!
  "`@prefix p: <ns> .` or `PREFIX p: <ns>`; `@base`/`BASE` is refused."
  [st]
  (let [sparql? (not (looking-at? st "@"))]
    (cond
      (or (looking-at? st "@base") (keyword-at? st "BASE")) (fail st "@base and relative IRIs are not read")
      :else
      (do (advance! st (if sparql? 6 7))
          (skip-ws! st)
          (let [pfx (read-pname-ns! st)]
            (skip-ws! st)
            (when-not (= \< (peek-char st)) (fail st "expected the namespace IRI"))
            (vswap! (:prefixes st) assoc pfx (read-iriref! st))
            (when-not sparql? (expect! st ".")))))))

(defn- directive? [st]
  (or (looking-at? st "@prefix") (looking-at? st "@base") (keyword-at? st "PREFIX") (keyword-at? st "BASE")))

(defn- read-block!
  "The statements of a `{ … }` graph block, the cursor on `{`."
  [st graph]
  (advance! st 1)
  (loop []
    (skip-ws! st)
    (if (= \} (peek-char st))
      (advance! st 1)
      (do (read-triples! st graph)
          (skip-ws! st)
          (case (peek-char st)
            \. (do (advance! st 1) (recur))
            \} (advance! st 1)
            (fail st "expected '.' or '}'"))))))

(defn- parse-doc [doc syntax quads?]
  (let [st {:s (str doc) :pos (volatile! 0) :prefixes (volatile! {}) :out (volatile! [])
            :syntax syntax :quads? quads?}]
    (loop []
      (skip-ws! st)
      (when (peek-char st)
        (cond
          (directive? st) (read-directive! st)

          (and quads? (= \{ (peek-char st))) (read-block! st nil)

          (and quads? (keyword-at? st "GRAPH"))
          (do (advance! st 5)
              (let [g (read-term! st #{:iri :bnode} "a graph name")]
                (skip-ws! st)
                (when-not (= \{ (peek-char st)) (fail st "expected '{'"))
                (read-block! st g)))

          :else
          (let [mark @(:pos st)
                term (read-term! st #{:iri :bnode} "a subject or a graph name")]
            (skip-ws! st)
            (if (and quads? (= \{ (peek-char st)))
              (read-block! st term)
              (do (vreset! (:pos st) mark)
                  (read-triples! st nil)
                  (expect! st ".")))))
        (recur)))
    @(:out st)))

(defn parse-turtle
  "Parse a Turtle document into `[subject predicate object]` term triples, in
   document order (see the namespace doc for the subset read)."
  [doc]
  (parse-doc doc "Turtle" false))

(defn parse-trig
  "Parse a TriG document into `[subject predicate object graph]`, `graph` nil
   for a statement of the default graph."
  [doc]
  (parse-doc doc "TriG" true))

;; --- JSON-LD -------------------------------------------------------------------

(defn- jfail [msg & [data]]
  (throw (ex-info (str "JSON-LD not read: " msg) (or data {}))))

(defn- absolute? [s] (boolean (re-find #"^[A-Za-z][A-Za-z0-9+.-]*:" s)))

(defn- read-context [ctx]
  (cond
    (nil? ctx) {}
    (map? ctx) (reduce-kv (fn [m k v]
                            (cond
                              (str/starts-with? k "@") (jfail (str "the context keyword " k " is not read"))
                              (string? v)              (assoc m k v)
                              :else (jfail (str "the expanded term definition of " (pr-str k) " is not read"))))
                          {} ctx)
    (sequential? ctx) (reduce merge {} (map read-context ctx))
    :else (jfail "a remote context is not read" {:context ctx})))

(defn- expand-iri
  "Expand `s` against the context: a term (when `vocab?`), a compact IRI
   `prefix:suffix`, or an absolute IRI. Anything else is refused."
  [ctx s vocab?]
  (let [i      (str/index-of s ":")
        pfx    (when i (subs s 0 i))
        suffix (when i (subs s (inc i)))
        iri    (cond
                 (and vocab? (contains? ctx s))                      (ctx s)
                 (and pfx (contains? ctx pfx) (not (str/starts-with? suffix "//"))) (str (ctx pfx) suffix)
                 (absolute? s)                                       s
                 :else (jfail (str (pr-str s) " maps to no IRI (no term, prefix or scheme)")))]
    (when-let [why (nt/iri-problem iri)] (jfail (str (pr-str s) ": " why)))
    iri))

(def ^:private unread-keywords
  #{"@list" "@set" "@reverse" "@index" "@nest" "@included" "@graph" "@context" "@vocab" "@base"
    "@direction" "@json"})

(declare node-triples)

(defn- value-terms
  "The object terms of JSON-LD value `v`, each with the triples an embedded
   node adds."
  [ctx v next-bnode]
  (cond
    (nil? v) []
    (sequential? v) (mapcat #(value-terms ctx % next-bnode) v)
    (string? v) [[{:lit v} []]]
    (boolean? v) [[{:lit (str v) :datatype (str xsd "boolean")} []]]
    (integer? v) [[{:lit (str v) :datatype (str xsd "integer")} []]]
    (number? v) (jfail (str "the non-integer number " v " is not read"))
    (map? v)
    (cond
      (contains? v "@value")
      (do (when-let [k (first (remove #{"@value" "@language" "@type"} (keys v)))]
            (jfail (str "a value object with " k " is not read")))
          (let [lex (get v "@value")]
            (when-not (string? lex) (jfail (str "the non-string @value " (pr-str lex) " is not read")))
            [[(cond-> {:lit lex}
                (get v "@language") (assoc :lang (get v "@language"))
                (get v "@type")     (assoc :datatype (expand-iri ctx (get v "@type") true)))
              []]]))
      (some unread-keywords (keys v)) (jfail (str (some unread-keywords (keys v)) " is not read"))
      :else (let [[subj ts] (node-triples ctx v next-bnode)]
              [[subj ts]]))
    :else (jfail (str "the value " (pr-str v) " is not read"))))

(defn- node-triples
  "`[subject-term triples]` of node object `node`."
  [ctx node next-bnode]
  (when-let [k (some unread-keywords (keys node))] (jfail (str k " in a node object is not read")))
  (let [subj (if-let [id (get node "@id")] {:iri (expand-iri ctx id false)} {:bnode (next-bnode)})
        types (let [t (get node "@type")] (if (sequential? t) t (when t [t])))]
    [subj
     (concat
      (for [t types] [subj {:iri rdf-type} {:iri (expand-iri ctx t true)}])
      (for [[k v] node
            :when (not (#{"@id" "@type"} k))
            [o more] (value-terms ctx v next-bnode)
            t (cons [subj {:iri (expand-iri ctx k true)} o] more)]
        t))]))

(defn parse-jsonld
  "Parse a compacted JSON-LD document into `[subject predicate object]` term
   triples (see the namespace doc for the subset read)."
  [doc]
  (let [data  (try (json/read-str (str doc))
                   (catch Exception e (jfail (str "not JSON: " (ex-message e)))))
        n     (volatile! -1)
        bnode #(str "b" (vswap! n inc))
        top   (cond (map? data) data
                    (sequential? data) {"@graph" data}
                    :else (jfail "the document is not an object or an array"))
        ctx   (read-context (get top "@context"))
        nodes (if (contains? top "@graph")
                (do (when-let [k (first (remove #{"@context" "@graph"} (keys top)))]
                      (jfail (str "a top-level " k " beside @graph is not read")))
                    (get top "@graph"))
                [(dissoc top "@context")])]
    (into [] (mapcat #(second (node-triples ctx % bnode))) nodes)))
