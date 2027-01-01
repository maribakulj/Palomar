(ns palomar.input
  "The text of an input document, decoded as the document says it is encoded
   (ADR 0170): the single way a file or a byte stream becomes the text the
   readers parse.

   The encoding is, in this order (XML 1.0, appendix F; RFC 8259 for JSON,
   which has no declaration): the one its byte-order mark shows; UTF-16
   when its first characters are `<?` in UTF-16; the one its XML declaration
   names; else UTF-8. The byte-order mark is no part of the text. Decoding is
   strict: a byte sequence the encoding does not have is an error, never
   U+FFFD, since a character replaced here is lost before any audit reads
   the record. An encoding Java does not know is an error too."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io])
  (:import [java.io BufferedReader File FilterReader InputStream InputStreamReader PushbackInputStream PushbackReader Reader
            StringReader]
           [java.nio.charset CharacterCodingException Charset CodingErrorAction StandardCharsets]))

(def ^:private head-size
  "How many bytes are read to find the encoding: more than any XML
   declaration takes."
  1024)

(def ^:private marks
  "Byte-order marks, the longer first: UTF-32LE's begins with UTF-16LE's."
  [[[0x00 0x00 0xFE 0xFF] "UTF-32BE"]
   [[0xFF 0xFE 0x00 0x00] "UTF-32LE"]
   [[0xEF 0xBB 0xBF] "UTF-8"]
   [[0xFE 0xFF] "UTF-16BE"]
   [[0xFF 0xFE] "UTF-16LE"]])

(def ^:private unmarked
  "The first bytes of `<?` in an encoding of two bytes, with no mark."
  [[[0x00 0x3C 0x00 0x3F] "UTF-16BE"]
   [[0x3C 0x00 0x3F 0x00] "UTF-16LE"]])

(defn- charset-named ^Charset [n]
  (try (Charset/forName n)
       (catch IllegalArgumentException _
         (throw (ex-info (str "the document declares the encoding " (pr-str n) ", which is not known") {:encoding n})))))

(defn- detect
  "`[charset n]` of a document whose first bytes are `head`: its encoding, and
   the length of its byte-order mark."
  [^bytes head]
  (let [us       (mapv #(bit-and 0xFF (long %)) head)
        starts   (fn [[bs n]] (when (= bs (take (count bs) us)) [bs n]))
        declared (second (re-find #"^<\?xml\s[^>]*?\sencoding\s*=\s*[\"']([^\"']+)[\"']"
                                  (String. head StandardCharsets/ISO_8859_1)))]
    (if-let [[bs n] (some starts marks)]
      [(Charset/forName n) (count bs)]
      (if-let [[_ n] (some starts unmarked)]
        [(Charset/forName n) 0]
        (let [cs (if declared (charset-named declared) StandardCharsets/UTF_8)]
          ;; the declaration was read as ASCII: the document is in no encoding
          ;; that writes ASCII otherwise
          (when (and declared (not= "<?xml" (String. (.getBytes "<?xml" cs) StandardCharsets/ISO_8859_1)))
            (throw (ex-info (str "the document declares the encoding " (pr-str declared) ", which its first bytes are not in")
                            {:encoding declared})))
          [cs 0])))))

(defn- strict-reader
  "A reader of `in` in `charset` that throws on what the charset does not
   have, saying so."
  ^Reader [^InputStream in ^Charset charset]
  (let [r    (InputStreamReader. in (doto (.newDecoder charset)
                                      (.onMalformedInput CodingErrorAction/REPORT)
                                      (.onUnmappableCharacter CodingErrorAction/REPORT)))
        fail (fn [e] (throw (ex-info (str "the document is not valid " (.name charset)
                                          ": it holds bytes that are no character in this encoding; its XML declaration"
                                          " or byte-order mark must name the one it is in (UTF-8 when it has neither)")
                                     {:encoding (.name charset)} e)))]
    (proxy [FilterReader] [r]
      (read
        ([] (try (.read r) (catch CharacterCodingException e (fail e))))
        ([cs] (try (.read r ^chars cs) (catch CharacterCodingException e (fail e))))
        ([cs off len] (try (.read r ^chars cs (int off) (int len)) (catch CharacterCodingException e (fail e))))))))

(defn reader
  "A `java.io.BufferedReader` on the text of `source`, a file, a path or a
   byte stream, in its own encoding (see the ns doc). A `Reader` is already
   text, and is returned as is. The caller closes it."
  ^Reader [source]
  (if (instance? Reader source)
    source
    (let [in (PushbackInputStream. (io/input-stream (if (string? source) (File. ^String source) source)) head-size)]
      (try
        (let [head (.readNBytes in (int head-size))
              [charset n] (detect head)
              n    (long n)]
          (.unread in head n (- (alength head) n))
          (BufferedReader. (strict-reader in charset)))
        (catch Throwable t (.close in) (throw t))))))

(defn text
  "The whole text of `source` (as `reader` takes it), in its own encoding."
  ^String [source]
  (with-open [r (reader source)] (slurp r)))

(defn json-value
  "The one JSON value the text `s` holds (RFC 8259: a JSON text is one
   value): an empty text, or anything but white space after the value, is an
   error."
  [^String s]
  (let [r (PushbackReader. (StringReader. s) 64)
        v (json/read r)]
    (loop [c (.read r)]
      (cond (neg? c) v
            (contains? #{32 9 10 13} c) (recur (.read r))
            :else (throw (ex-info "the document is not one JSON value: something follows its first value" {:character (str (char c))}))))))
