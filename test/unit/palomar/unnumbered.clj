(ns palomar.unnumbered
  "A MARC file whose records state no authority number (`$0`, `$1`, `$3`), so
   that a test of what names and dates decide is not answered by the
   cataloguer's links (ADR 0210).")

(defn copy
  "The path of a temporary copy of MARC file `path` without them."
  [path]
  (let [f (doto (java.io.File/createTempFile "palomar-unnumbered-" ".xml") (.deleteOnExit))]
    (spit f (.replaceAll ^String (slurp path) "<(\\w+:)?subfield code=\"[013]\">[^<]*</(\\w+:)?subfield>" "") :encoding "UTF-8")
    (str f)))
