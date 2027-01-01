(ns palomar.plugins.iiif-test
  "Unit tests for the IIIF Presentation 3.0 spoke (WP-4) on the real cookbook
   fixtures: nested JSON extraction of label/id/images onto the canonical floor,
   the creator-less WEMI shape (Manifestation + Expression, no Work), the
   report-at-ingest loss, and composition with the other spokes."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.diagnostics :as dx]
            [palomar.model :as model]
            [palomar.plugins :as plug]
            [palomar.plugins.dc :as dc]
            [palomar.plugins.iiif :as iiif]
            [palomar.plugins.lrmoo.export :as export]
            [palomar.plugins.lrmoo.project :as project]
            [palomar.plugins.lrmoo.view :as view]
            [palomar.plugins.mapping :as mapping]
            [palomar.plugins.marc21 :as marc21]
            [palomar.plugins.mods :as mods]
            [palomar.runtime :as runtime]))

(defn- fixture [name] (slurp (str "test/fixtures/documentary/iiif/" name ".json")))

(defn- ingest+normalize [name]
  (let [reg      (plug/register plug/empty-registry iiif/plugin)
        compiled (mapping/compile-mappings (plug/all-mappings reg)
                                           (plug/effective-transforms reg))
        {:keys [records diagnostics]} (iiif/importer {} (fixture name))]
    {:record (first records)
     :canon  (:record (runtime/run-phase (first records) compiled :normalize))
     :ingest diagnostics}))

(defn- literals [record pred]
  (->> (:assertions record)
       (filter #(and (= pred (:predicate %)) (string? (:value %))))
       (map :value)
       set))

(deftest image-manifest-maps-label-id-and-image-onto-the-floor
  (testing "a single-image manifest: label->title, id->identifier, body->digital-object"
    (let [{:keys [record canon]} (ingest+normalize "manifest_image_simple")]
      (is (= :iiif/m-0001-mvm-image-h207087643c (:id record)))                     ; slug of the manifest URI
      (is (= "https://iiif.io/api/cookbook/recipe/0001-mvm-image/manifest.json" (:source record)))
      (is (= #{"Single Image Example"} (literals canon :canon/title)))
      (is (= #{"https://iiif.io/api/cookbook/recipe/0001-mvm-image/manifest.json"}
             (literals canon :canon/identifier)))
      (is (= 1 (count (literals canon :canon/digital-object))))
      (is (str/includes? (first (literals canon :canon/digital-object)) "page1-full.png")))))

(deftest book-manifest-collects-every-canvas-image
  (testing "a multi-canvas book manifest yields one digital-object per painted image"
    (let [{:keys [canon ingest]} (ingest+normalize "manifest_book_simple")]
      (is (= #{"Simple Manifest - Book"} (literals canon :canon/title)))
      (is (= 5 (count (literals canon :canon/digital-object))))         ; five canvases
      (testing "every value not read is reported: the key, the Canvas labels, the images' format, size and service (ADR 0205)"
        (is (= #{:iiif/behavior :iiif/canvas-label :iiif/body-format :iiif/body-width :iiif/body-height :iiif/body-service}
               (set (map #(get-in % [:detail :loss/source-field]) (dx/losses ingest)))))))))

(deftest only-painted-images-are-digital-objects-and-the-rest-is-reported
  (testing "a thumbnail, a commenting annotation and a painted Text body are not images of the object (audit S14/S15)"
    (let [m  {"@context" "http://iiif.io/api/presentation/3/context.json"
              "id" "https://ex/t/manifest.json" "type" "Manifest" "label" {"en" ["T"]}
              "items" [{"id" "https://ex/t/c1" "type" "Canvas" "height" 20 "width" 10
                        "thumbnail" [{"id" "https://ex/t/thumb.jpg" "type" "Image"}]
                        "items" [{"id" "https://ex/t/p1" "type" "AnnotationPage"
                                  "items" [{"id" "https://ex/t/a1" "type" "Annotation" "motivation" "painting"
                                            "body" {"type" "Choice"
                                                    "items" [{"id" "https://ex/t/colour.jpg" "type" "Image"}
                                                             {"id" "https://ex/t/grey.jpg" "type" "Image"}]}}
                                           {"id" "https://ex/t/a2" "type" "Annotation" "motivation" "commenting"
                                            "body" {"id" "https://ex/t/note.jpg" "type" "Image"}}
                                           {"id" "https://ex/t/a3" "type" "Annotation" "motivation" "painting"
                                            "body" {"type" "TextualBody" "value" "OCR"}}]}]}]}
          {:keys [records diagnostics]} (iiif/importer {} (json/write-str m))
          rec    (first records)
          images (set (keep #(when (= :iiif/image (:predicate %)) (when (string? (:value %)) (:value %)))
                            (:assertions rec)))
          fields (set (map #(get-in % [:detail :loss/source-field]) (dx/losses diagnostics)))]
      (is (model/record-consistent? rec))
      (is (= #{"https://ex/t/colour.jpg" "https://ex/t/grey.jpg"} images))   ; both Choice alternatives
      (is (contains? fields :iiif/canvas-thumbnail))
      (is (contains? fields :iiif/annotation))
      (is (contains? fields :iiif/painting-body))
      (testing "the Choice is reported: its alternatives become separate images"
        (is (some #(and (= :iiif/image (get-in % [:detail :loss/source-field]))
                        (= :under-specified (dx/loss-category %)))
                  (dx/losses diagnostics))))
      (testing "each image keeps its canvas extent"
        (is (= #{10} (set (keep #(when (= :iiif/width (:predicate %)) (:value %)) (:assertions rec)))))
        (is (= #{20} (set (keep #(when (= :iiif/height (:predicate %)) (:value %)) (:assertions rec)))))))))

(deftest what-the-importer-cannot-keep-from-items-and-metadata-is-reported
  (testing "an id-less Image, a non-integer extent, several metadata strings (audit S3)"
    (let [m  {"id" "https://ex/u/manifest.json" "type" "Manifest" "label" {"en" ["U"]}
              "metadata" [{"label" {"en" ["Author"]} "value" {"en" ["A" "B"]}}]
              "items" [{"id" "https://ex/u/c1" "type" "Canvas" "height" 20.5 "width" 10
                        "items" [{"id" "https://ex/u/p1" "type" "AnnotationPage"
                                  "items" [{"id" "https://ex/u/a1" "type" "Annotation" "motivation" "painting"
                                            "body" {"type" "Image"}}]}]}]}
          {:keys [diagnostics]} (iiif/importer {} (json/write-str m))
          by (into {} (map (juxt dx/loss-source-field dx/loss-category))
                   (dx/losses diagnostics))]
      (is (= :dropped (by :iiif/image)))
      (is (= :dropped (by :iiif/canvas-extent)))
      (is (= :coerced (by :iiif/metadata))))))

(deftest a-creatorless-manifest-projects-to-manifestation-and-expression-no-work
  (testing "IIIF carries a title but no creator -> Manifestation + Expression, no Work (the honest floor result)"
    (let [{:keys [canon]} (ingest+normalize "manifest_book_simple")
          wemi (project/project canon)
          nt   (export/->ntriples wemi)]
      (is (= 1 (count (view/manifestations wemi))))
      (is (= 1 (count (view/expressions wemi))))
      (is (= 0 (count (view/works wemi))))                             ; no agent -> no Work key
      (is (str/includes? nt "lrmoo/F3_Manifestation"))
      (is (str/includes? nt "Simple Manifest - Book")))))

(deftest the-corrupt-newspaper-fixture-is-a-saved-404-not-a-manifest
  (testing "manifest_newspaper_ocr.json is HTML (a saved 404), so it fails to parse as JSON"
    (is (thrown? Exception
                 (iiif/ingest (fixture "manifest_newspaper_ocr") {})))))

(deftest the-plugin-conforms-and-composes-with-the-other-spokes
  (testing "IIIF is a well-formed plugin; its mapping ids don't collide with the XML spokes"
    (is (= :palomar/iiif (:id iiif/plugin)))
    (is (= :json (:input-format iiif/plugin)))
    (is (= 16 (count (:mapping iiif/plugin))))
    (let [reg (reduce plug/register plug/empty-registry
                      [iiif/plugin dc/plugin marc21/plugin mods/plugin])]
      (is (some? (mapping/compile-mappings (plug/all-mappings reg)
                                           (plug/effective-transforms reg)))))))

(deftest a-repeated-image-is-reported-per-occurrence
  (testing "two canvases painting one image: the floor keeps it once and reports the second painting (post-audit test 05)"
    (let [canvas (fn [n] {"id" (str "https://ex.org/c" n) "type" "Canvas" "width" 10 "height" 10
                          "items" [{"type" "AnnotationPage"
                                    "items" [{"type" "Annotation" "motivation" "painting" "target" (str "https://ex.org/c" n)
                                              "body" {"id" "https://ex.org/img.jpg" "type" "Image"}}]}]})
          m      {"@context" "http://iiif.io/api/presentation/3/context.json" "id" "https://ex.org/manifest"
                  "type" "Manifest" "label" {"en" ["Two canvases"]} "items" [(canvas 1) (canvas 2) (canvas 3)]}
          {:keys [records diagnostics]} ((:importer iiif/plugin) {} (json/write-str m))
          repeats (filter #(and (= :iiif/image (dx/loss-source-field %)) (str/includes? (:message %) "painted again"))
                          diagnostics)]
      (is (= 1 (count (filter #(= "https://ex.org/img.jpg" (:value %)) (:assertions (first records))))))
      (is (= 2 (count repeats)) "one loss per repeated painting")
      (is (str/includes? (:message (first repeats)) "https://ex.org/c2")))))

(defn- coord-of
  "The `coord` of the fragment carrying `pred` literal `v` in `record`."
  [record pred v coord]
  (let [subj (some #(when (and (= pred (:predicate %)) (= v (:value %))) (:subject %)) (:assertions record))]
    (some #(when (and (= subj (:subject %)) (= coord (:predicate %))) (:value %)) (:assertions record))))

(deftest rights-attribution-and-provider-are-carried-not-lost
  (testing "manifest rights, requiredStatement and provider, and a Canvas's rights, reach the floor (M1)"
    (let [{:keys [record canon ingest]} (ingest+normalize "manifest_rights")
          fields (set (map dx/loss-source-field (dx/losses ingest)))
          note   "Provided by the Example Herbarium"]
      (testing "as native :iiif/* assertions, the requiredStatement's label and value apart"
        (is (= #{"http://creativecommons.org/licenses/by/4.0/"} (literals record :iiif/rights)))
        (is (= #{note} (literals record :iiif/required-statement)))
        (is (= "Attribution" (coord-of record :iiif/required-statement note :iiif/required-statement-label)))
        (is (= #{"Example Herbarium"} (literals record :iiif/provider)))
        (is (= "https://example.org/about" (coord-of record :iiif/provider "Example Herbarium" :iiif/provider-id)))
        (is (= "http://rightsstatements.org/vocab/InC/1.0/"
               (coord-of record :iiif/image "https://example.org/images/leaf-2.jpg" :iiif/canvas-rights))))
      (testing "and as canonical assertions"
        (is (= #{"http://creativecommons.org/licenses/by/4.0/"} (literals canon :canon/rights)))
        (is (= :digital-surrogate (coord-of canon :canon/rights "http://creativecommons.org/licenses/by/4.0/" :canon/rights-scope))
            "a manifest's rights are the digital surrogate's, not the work's")
        (is (= :attribution (coord-of canon :canon/note note :canon/note-kind)))
        (is (= "en" (coord-of canon :canon/note note :canon/lang)))
        (is (= "Attribution" (coord-of canon :canon/note note :canon/note-label)))
        (is (= "en" (coord-of canon :canon/note note :canon/note-label-lang)))
        (is (= :provider (coord-of canon :canon/agent "Example Herbarium" :canon/role)))
        (is (= "https://example.org/about" (coord-of canon :canon/agent "Example Herbarium" :canon/agent-id)))
        (is (= "http://rightsstatements.org/vocab/InC/1.0/"
               (coord-of canon :canon/digital-object "https://example.org/images/leaf-2.jpg" :canon/canvas-rights)))
        (is (nil? (coord-of canon :canon/digital-object "https://example.org/images/leaf-1.jpg" :canon/canvas-rights))
            "a Canvas without rights gives its image none"))
      (testing "they are no longer reported as lost"
        (is (not-any? fields [:iiif/rights :iiif/requiredStatement :iiif/provider :iiif/canvas-rights])))
      (testing "what is still not carried is reported: the French strings, the provider's homepage"
        (is (= :coerced (some #(when (= :iiif/required-statement (dx/loss-source-field %)) (dx/loss-category %))
                              (dx/losses ingest))))
        (is (contains? fields :iiif/provider-homepage)))
      (testing "a provider is not a creator: the manifest still keys no Work"
        (is (= 0 (count (view/works (project/project canon)))))))))

(defn- one-canvas-manifest [extra canvas-extra body-extra]
  (json/write-str
   (merge {"id" "https://ex/r/manifest.json" "type" "Manifest" "label" {"en" ["R"]}
           "items" [(merge {"id" "https://ex/r/c1" "type" "Canvas" "height" 20 "width" 10
                            "items" [{"id" "https://ex/r/p1" "type" "AnnotationPage"
                                      "items" [{"id" "https://ex/r/a1" "type" "Annotation" "motivation" "painting"
                                                "body" (merge {"id" "https://ex/r/1.jpg" "type" "Image"} body-extra)}]}]}
                           canvas-extra)]}
          extra)))

(deftest a-body-s-and-its-canvas-s-rights-are-both-kept
  (testing "rights on the painted Image body and on its Canvas are each kept, apart (M1 review)"
    (let [{:keys [records diagnostics]}
          (iiif/importer {} (one-canvas-manifest {} {"rights" "http://rightsstatements.org/vocab/InC/1.0/"}
                                                 {"rights" "http://creativecommons.org/publicdomain/zero/1.0/"}))]
      (is (= "http://creativecommons.org/publicdomain/zero/1.0/"
             (coord-of (first records) :iiif/image "https://ex/r/1.jpg" :iiif/image-rights)))
      (is (= "http://rightsstatements.org/vocab/InC/1.0/"
             (coord-of (first records) :iiif/image "https://ex/r/1.jpg" :iiif/canvas-rights)))
      (is (not-any? #(= :iiif/canvas-rights (dx/loss-source-field %)) (dx/losses diagnostics))))))

(deftest a-blank-string-is-no-value
  (testing "an empty rights, an empty requiredStatement value, are reported, not carried as \"\" (M1 review)"
    (let [{:keys [records diagnostics]}
          (iiif/importer {} (one-canvas-manifest {"rights" "" "requiredStatement" {"label" {"en" ["A"]} "value" {"en" [" "]}}}
                                                 {"rights" ""} {}))
          vals (set (keep #(when (#{:iiif/rights :iiif/canvas-rights :iiif/required-statement} (:predicate %)) (:value %))
                          (:assertions (first records))))
          fields (set (map dx/loss-source-field (dx/losses diagnostics)))]
      (is (empty? (filter string? vals)))
      (is (contains? fields :iiif/rights))
      (is (contains? fields :iiif/requiredStatement)))))

(deftest a-required-statement-keeps-the-languages-of-its-label-and-value
  (testing "the label's language is its own, not the value's; a label-less statement is reported (M1 review)"
    (let [{:keys [records]} (iiif/importer {} (one-canvas-manifest {"requiredStatement" {"label" {"en" ["Attribution"]}
                                                                                         "value" {"fr" ["Fourni par X"]}}} {} {}))]
      (is (= "en" (coord-of (first records) :iiif/required-statement "Fourni par X" :iiif/required-statement-label-lang)))
      (is (= "fr" (coord-of (first records) :iiif/required-statement "Fourni par X" :iiif/lang))))
    (let [{:keys [records diagnostics]} (iiif/importer {} (one-canvas-manifest {"requiredStatement" {"value" {"en" ["Provided by: X"]}}} {} {}))]
      (is (= #{"Provided by: X"} (literals (first records) :iiif/required-statement)))
      (is (nil? (coord-of (first records) :iiif/required-statement "Provided by: X" :iiif/required-statement-label)))
      (is (some #(and (= :iiif/required-statement (dx/loss-source-field %)) (= :under-specified (dx/loss-category %)))
                (dx/losses diagnostics))))))

(deftest a-loss-names-the-string-or-body-it-loses
  (testing "each metadata string beyond the one kept, and each painted body that is no Image, is its own loss naming it (ADR 0102)"
    (let [m {"@context" "http://iiif.io/api/presentation/3/context.json"
             "id" "https://ex/v/manifest.json" "type" "Manifest" "label" {"en" ["V"]}
             "metadata" [{"label" {"en" ["Alternative titles"]}
                          "value" {"en" ["Whistler's Mother" "Arrangement in Grey and Black No. 1"]
                                   "fr" ["La Mère de Whistler"]}}]
             "items" [{"id" "https://ex/v/c1" "type" "Canvas" "duration" 10.0
                       "items" [{"id" "https://ex/v/p1" "type" "AnnotationPage"
                                 "items" [{"id" "https://ex/v/a1" "type" "Annotation" "motivation" "painting"
                                           "body" {"id" "https://ex/v/sound.mp4" "type" "Sound"}}
                                          {"id" "https://ex/v/a2" "type" "Annotation" "motivation" "painting"
                                           "body" {"id" "https://ex/v/clip.mp4" "type" "Video"}}]}]}]}
          {:keys [diagnostics]} (iiif/importer {} (json/write-str m))
          named (fn [field] (set (keep #(when (= field (dx/loss-source-field %)) (get-in % [:detail :loss/value]))
                                       (dx/losses diagnostics))))]
      (is (= #{"Arrangement in Grey and Black No. 1" "La Mère de Whistler"} (named :iiif/metadata)))
      (is (= #{"https://ex/v/sound.mp4" "https://ex/v/clip.mp4"} (named :iiif/painting-body))))))

(defn- lost
  "`[source-field value]` of each import loss of manifest `m`."
  [m]
  (set (map (juxt dx/loss-source-field #(get-in % [:detail :loss/value]))
            (dx/losses (:diagnostics (iiif/importer {} (json/write-str m)))))))

(defn- painted
  "A manifest of one Canvas, painted by an Image annotation with `anno`'s keys."
  [anno]
  {"id" "https://ex/w/manifest.json" "type" "Manifest" "label" {"en" ["W"]}
   "items" [{"id" "https://ex/w/c1" "type" "Canvas" "height" 20 "width" 10
             "items" [{"id" "https://ex/w/p1" "type" "AnnotationPage"
                       "items" [(merge {"id" "https://ex/w/a1" "type" "Annotation" "motivation" "painting"
                                        "body" {"id" "https://ex/w/1.jpg" "type" "Image"}} anno)]}]}]})

(defn- region [m]
  (some #(get-in % [:provenance :evidence 0 :selector :value])
        (:assertions (first (:records (iiif/importer {} (json/write-str m)))))))

(deftest an-image-painted-on-a-region-is-read-on-it
  (testing "a FragmentSelector and a fragment of several dimensions say the region as a plain fragment does (ADR 0206)"
    (let [selected {"type" "SpecificResource" "source" "https://ex/w/c1"
                    "selector" {"type" "FragmentSelector" "value" "xywh=1,2,3,4"}}]
      (doseq [t ["https://ex/w/c1#xywh=1,2,3,4" selected (assoc selected "source" {"id" "https://ex/w/c1" "type" "Canvas"})]]
        (is (= "xywh=1,2,3,4" (region (painted {"target" t}))))
        (is (empty? (lost (painted {"target" t})))))
      (is (nil? (region (painted {"target" "https://ex/w/c1"}))))))
  (testing "what the target says besides is reported: a time, another selector, another Canvas"
    (let [timed "https://ex/w/c1#t=0,3&xywh=1,2,3,4"]
      (is (= "xywh=1,2,3,4" (region (painted {"target" timed}))))
      (is (contains? (lost (painted {"target" timed})) [:iiif/annotation-target timed])))
    (is (contains? (lost (painted {"target" {"type" "SpecificResource" "source" "https://ex/w/c1"
                                             "selector" {"type" "SvgSelector" "value" "<svg/>"}}}))
                   [:iiif/annotation-target "<svg/>"]))
    (is (contains? (lost (painted {"target" "https://ex/w/c9"})) [:iiif/annotation-target "https://ex/w/c9"]))))

(deftest only-a-presentation-3-manifest-is-read
  (testing "a Collection, a Presentation 2 manifest, a JSON of no type are refused, by name (ADR 0206)"
    (doseq [[s re] [[(json/write-str {"id" "https://ex/c" "type" "Collection" "label" {"en" ["C"]} "items" []}) #"a Collection"]
                    [(json/write-str {"@id" "https://ex/m" "@type" "sc:Manifest" "label" "M"}) #"Presentation 2"]
                    [(json/write-str {"id" "https://ex/m"}) #"no stated type"]
                    ["[1]" #"no stated type"]
                    [(str (json/write-str (painted {})) " {}") #"not one JSON value"]]]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo re (iiif/importer {:record-id :iiif/x} s)) s))))

(deftest every-value-of-a-manifest-is-read-or-reported
  (testing "a service, a format, an alternative's label, a pair with no label, an empty Canvas, a language (ADR 0205)"
    (let [m (-> (painted {"label" {"en" ["recto"]}
                          "body" {"type" "Choice"
                                  "items" [{"id" "https://ex/w/1.jpg" "type" "Image" "format" "image/jpeg" "label" {"en" ["Visible"]}
                                            "service" [{"id" "https://ex/iiif/1" "type" "ImageService3" "profile" "level2"}]}]}})
                (assoc "metadata" [{"label" {} "value" {"none" ["No label"]}} {"label" {"en" ["Author"]} "value" {"fr" ["Dupont"]}}])
                (update "items" conj {"id" "https://ex/w/c2" "type" "Canvas" "height" 1 "width" 1 "items" []}))]
      (is (every? (lost m)
                  [[:iiif/annotation-label "recto"] [:iiif/body-format "image/jpeg"] [:iiif/body-label "Visible"]
                   [:iiif/body-service "https://ex/iiif/1"] [:iiif/body-service "level2"] [:iiif/metadata "No label"]
                   [:iiif/metadata-lang "fr"] [:iiif/canvas-id "https://ex/w/c2"]]))))
  (testing "a key no reader foresaw, wherever it is"
    (is (contains? (lost (painted {"body" {"id" "https://ex/w/1.jpg" "type" "Image" "unforeseen" {"deep" [true]}}}))
                   [:iiif/body-unforeseen "true"]))))
