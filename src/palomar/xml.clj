(ns palomar.xml
  "Hardened XML-parsing façade — the single entry point through which every
   Palomar importer reads untrusted documentary input.

   All XML reaches the runtime through `clojure.data.xml` (StAX under the hood).
   Two of its parsing defaults are unsafe against hostile input:

   - **Entity-expansion DoS (`billion laughs`).** DTD processing is on by
     default and internal general entities expand with *no* size bound. A small
     payload of nested entity references (`&lol9;` → ten `&lol8;` → …) expands
     to gigabytes in memory. The JDK's `jdk.xml.entityExpansionLimit` does *not*
     fire through data.xml's StAX path — verified: a five-level payload expanded
     to 100 000 characters with no error.
   - **XXE / external entities.** data.xml does *not* resolve external
     `SYSTEM`/`PUBLIC` identifiers — verified: an `&xxe;` referencing a local
     file is left unresolved, so there is no file-disclosure or SSRF surface.
     But a DTD is still the vehicle for the expansion DoS above.

   Both holes close the same way: **refuse DTDs entirely.** `:support-dtd false`
   makes the parser ignore a `<!DOCTYPE …>`: its entities are never declared,
   so a document that uses one fails (\"referenced, but not declared\") and
   none is ever expanded; a DTD nothing references is passed over (corrected,
   the parser does not throw on the DOCTYPE itself,
   `palomar.xml-test/an-unused-dtd-is-ignored-not-honoured`). Palomar has no fixture or
   supported format that legitimately needs a DTD (verified WP-9 across every
   committed fixture), so the policy is total rather than per-format.
   `:supporting-external-entities false` is the data.xml default; it is pinned
   here explicitly so the posture is self-documenting and survives a default
   change upstream.

   Every importer MUST parse through `parse-str` / `parse` here and never call
   `clojure.data.xml/parse{,-str}` directly. SECURITY.md cites this namespace as
   the input-parsing posture; `palomar.xml-test` pins the behaviour."
  (:require [clojure.data.xml :as data-xml])
  (:import [javax.xml.stream XMLInputFactory XMLStreamException]))

;; data.xml / StAX option semantics:
;;   :support-dtd false               -> ignore <!DOCTYPE …>, its entities
;;                                       undeclared (a reference throws); kills the
;;                                       entity-expansion DoS *and* any
;;                                       DTD-borne XXE in one move.
;;   :supporting-external-entities    -> already false by default; pinned for
;;     false                            defence in depth and auditability.
(def ^:private safe-opts
  [:support-dtd                  false
   :supporting-external-entities false])

(defn- read-to-the-end!
  "Read XML `s` to its end, keeping nothing: throws when it is not one
   well-formed document. `clojure.data.xml`'s tree is lazy and stops at the
   end of the root element, so a second document after it (two exports
   concatenated) or a file cut short would otherwise pass unseen (ADR 0213)."
  [^String s]
  (let [r (.createXMLStreamReader (doto (XMLInputFactory/newInstance)
                                    (.setProperty XMLInputFactory/SUPPORT_DTD false)
                                    (.setProperty XMLInputFactory/IS_SUPPORTING_EXTERNAL_ENTITIES false))
                                  (java.io.StringReader. s))]
    (try
      (while (.hasNext r) (.next r))
      (catch XMLStreamException e
        (throw (XMLStreamException. (str "the input is not one well-formed XML document"
                                         " (several documents in one file must be converted one by one): "
                                         (.getMessage e))
                                    (.getLocation e) e)))
      (finally (.close r)))))

(defn parse-str
  "Parse XML `s` (a String) like `clojure.data.xml/parse-str`, but refuse DTDs,
   and refuse what is not one document to its end (`read-to-the-end!`).
   Throws on an entity a `<!DOCTYPE …>` would declare — see the namespace doc for why this is the whole
   input-hardening story (entity-expansion DoS + DTD-borne XXE)."
  [s]
  (read-to-the-end! s)
  (apply data-xml/parse-str s safe-opts))

(defn parse
  "Parse XML from `readable` (a `Reader`/`InputStream`) like
   `clojure.data.xml/parse`, but refuse DTDs. Throws on an entity a `<!DOCTYPE …>` would declare.
   This is the streaming variant; see `parse-str` and the namespace doc."
  [readable]
  (apply data-xml/parse readable safe-opts))

(defn event-seq
  "The lazy StAX event seq of `readable`, like `clojure.data.xml/event-seq`, but
   refusing DTDs. For streaming a document whose records are nested: a tree
   would make the parser buffer an element's whole content as soon as its next
   sibling is referenced, while events can be consumed one record at a time."
  [readable]
  (data-xml/event-seq readable (apply hash-map safe-opts)))
