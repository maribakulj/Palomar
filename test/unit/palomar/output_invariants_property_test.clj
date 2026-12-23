(ns palomar.output-invariants-property-test
  "Whatever the input, an output of a guaranteed conversion holds no control
   character, is in Unicode NFC and is valid in its syntax (ADR 0081,
   `palomar.eval.output-invariants`). Records of the seven source formats of
   the V1 perimeter are generated with hostile text in their fields: XML
   markup, C1 control characters (XML 1.0 allows them), the non-sorting
   marks, letters in NFD, characters outside the BMP, zero-width and
   right-to-left characters; each is converted to the thirteen targets."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [palomar.convert :as convert]
            [palomar.eval.output-invariants :as inv]
            [palomar.perimeter :as perimeter]))

(def ^:private alphabet
  ["a" "Z" "é" "e\u0301" "u\u0308" " " "  " "-" "," "." ":" ";" "/" "(" ")" "[" "]" "?" "1" "0" "9"
   "<" ">" "&" "\"" "'" "]]>" "&amp;" "\u0088" "\u0089" "\u0098" "\u009C" "\u0085" "\u0081"
   "\u200B" "\u200D" "\u200F" "\u0627\u0644" "\u4E2D" "\uD835\uDC00" "\u00A0" "\t" "\n"])

(def ^:private text
  (gen/fmap str/join (gen/vector (gen/elements alphabet) 0 12)))

(defn- x
  "`s` escaped for XML text or an attribute value."
  [s]
  (-> s (str/replace "&" "&amp;") (str/replace "<" "&lt;") (str/replace ">" "&gt;") (str/replace "\"" "&quot;")))

(defn- sf [code v] (str "<subfield code=\"" code "\">" (x v) "</subfield>"))
(defn- msf [code v] (str "<mxc:subfield code=\"" code "\">" (x v) "</mxc:subfield>"))

(defn- marc21 [[type a b c d e]]
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000n" type "m a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">p1</controlfield>"
       "<datafield tag=\"100\" ind1=\"1\" ind2=\" \">" (sf "a" a) (sf "4" "aut") "</datafield>"
       "<datafield tag=\"245\" ind1=\"1\" ind2=\"0\">" (sf "a" b) "</datafield>"
       "<datafield tag=\"260\" ind1=\" \" ind2=\" \">" (sf "b" c) (sf "c" "1901") "</datafield>"
       "<datafield tag=\"500\" ind1=\" \" ind2=\" \">" (sf "a" d) "</datafield>"
       "<datafield tag=\"650\" ind1=\" \" ind2=\"0\">" (sf "a" e) (sf "x" a) "</datafield>"
       "</record></collection>"))

(defn- srw [fmt leader body]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cbp1\" type=\"Bibliographic\">"
       "<mxc:leader>" leader "</mxc:leader><mxc:controlfield tag=\"001\">FRBNFp1</mxc:controlfield>"
       body
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(defn- df [tag & sfs] (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\" \">" (apply str sfs) "</mxc:datafield>"))

(defn- unimarc [[type a b c d e]]
  (srw "UNIMARC" (str "     n" type "m  22        450 ")
       (str (df "200" (msf "a" b)) (df "210" (msf "c" c) (msf "d" "1901"))
            (df "300" (msf "a" d)) (df "606" (msf "a" e)) (df "700" (msf "a" a) (msf "4" "070")))))

(defn- intermarc [[type a b c d e]]
  (srw "INTERMARC" (str "     c0 m 22        45" type " ")
       (str (df "100" (msf "a" a) (msf "m" e) (msf "4" "0070"))
            (df "245" (msf "a" b)) (df "260" (msf "c" c) (msf "d" "1901")) (df "300" (msf "a" d)))))

(defn- mods [[_ a b c d e]]
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.7\">"
       "<titleInfo><title>" (x b) "</title></titleInfo>"
       "<name><namePart>" (x a) "</namePart><role><roleTerm type=\"code\" authority=\"marcrelator\">aut</roleTerm></role></name>"
       "<originInfo><publisher>" (x c) "</publisher><dateIssued>1901</dateIssued></originInfo>"
       "<note>" (x d) "</note><subject><topic>" (x e) "</topic></subject>"
       "<recordInfo><recordIdentifier>p1</recordIdentifier></recordInfo></mods>"))

(defn- dc [[_ a b c d e]]
  (str "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
       "<dc:title>" (x b) "</dc:title><dc:creator>" (x a) "</dc:creator><dc:publisher>" (x c) "</dc:publisher>"
       "<dc:date>1901</dc:date><dc:description>" (x d) "</dc:description><dc:subject>" (x e) "</dc:subject></metadata>"))

(defn- lido [[_ a b _ d _]]
  (str "<lido:lido xmlns:lido=\"http://www.lido-schema.org\"><lido:lidoRecID>P-1</lido:lidoRecID><lido:descriptiveMetadata>"
       "<lido:objectIdentificationWrap><lido:titleWrap><lido:titleSet><lido:appellationValue>" (x b)
       "</lido:appellationValue></lido:titleSet></lido:titleWrap></lido:objectIdentificationWrap>"
       "<lido:eventWrap><lido:eventSet><lido:event><lido:eventType><lido:term>production</lido:term></lido:eventType>"
       "<lido:eventActor><lido:actorInRole><lido:actor><lido:nameActorSet><lido:appellationValue>" (x a)
       "</lido:appellationValue></lido:nameActorSet></lido:actor></lido:actorInRole></lido:eventActor>"
       "<lido:eventDate><lido:displayDate>" (x d) "</lido:displayDate></lido:eventDate>"
       "</lido:event></lido:eventSet></lido:eventWrap></lido:descriptiveMetadata></lido:lido>"))

(defn- iiif [[_ a b c d _]]
  (json/write-str
   {"@context" "http://iiif.io/api/presentation/3/context.json"
    "id" "https://example.org/iiif/p/manifest.json" "type" "Manifest"
    "label" {"en" [b]}
    "summary" {"en" [d]}
    "requiredStatement" {"label" {"en" ["Attribution"]} "value" {"en" [c]}}
    "provider" [{"id" "https://example.org/about" "type" "Agent" "label" {"en" [a]}}]
    "items" [{"id" "https://example.org/iiif/p/canvas/1" "type" "Canvas" "height" 10 "width" 10
              "items" [{"id" "https://example.org/iiif/p/page/1" "type" "AnnotationPage"
                        "items" [{"id" "https://example.org/iiif/p/anno/1" "type" "Annotation" "motivation" "painting"
                                  "body" {"id" "https://example.org/p.jpg" "type" "Image" "format" "image/jpeg"}
                                  "target" "https://example.org/iiif/p/canvas/1"}]}]}]}))

(def ^:private sources
  {:marc21    [marc21 ["a" "j" "k" "t"] {}]
   :unimarc   [unimarc ["a" "k" "c"] {}]
   :intermarc [intermarc ["a" "i" "c"] {}]
   :mods      [mods [""] {}]
   :dc        [dc [""] {:record-id :dc/p1}]
   :lido      [lido [""] {:validate? false}]
   :iiif      [iiif [""] {}]})

(def ^:private record-gen
  (gen/bind (gen/elements (sort (keys sources)))
            (fn [from]
              (let [[render types opts] (sources from)]
                (gen/fmap (fn [[type & vs]] [from (render (cons type vs)) opts])
                          (apply gen/tuple (gen/elements types) (repeat 5 text)))))))

(defn- violations
  "Each target's invariant errors for the `[from source opts]` record."
  [[from source opts]]
  (into {} (for [to (sort perimeter/targets)
                 :when (convert/accepts? to (convert/source-resource-type from))
                 :let [out  (:output (convert/convert {:from from :to to :source source :opts opts}))
                       errs (inv/errors to (str out))]
                 :when (seq errs)]
             [to errs])))

(defspec every-output-keeps-the-invariants 200
  (prop/for-all [r record-gen]
                (empty? (violations r))))
