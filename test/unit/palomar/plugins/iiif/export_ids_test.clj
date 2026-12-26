(ns palomar.plugins.iiif.export-ids-test
  "A manifest written from a IIIF source keeps its Canvases' ids and paints
   each image where the source painted it (ADR 0134): no Canvas id is made
   up in the source's namespace, and an image painted on part of a Canvas is
   not said to fill it."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]))

(defn- canvas-ids [m] (map #(get % "id") (get m "items")))
(defn- targets [m] (for [c (get m "items") p (get c "items") a (get p "items")] (get a "target")))
(defn- out [src] (json/read-str (first (remove str/blank? (str/split-lines (:output (convert/convert {:from :iiif :to :iiif :source src})))))))

(deftest a-canvas-keeps-the-source-s-id
  (let [src (slurp "test/fixtures/documentary/iiif/manifest_book_simple.json")
        in  (json/read-str src)
        m   (out src)]
    (testing "each Canvas is written with the id the source gave it"
      (is (= (canvas-ids in) (canvas-ids m))))
    (testing "each painting annotation targets its Canvas, as a Web Annotation must"
      (is (= (canvas-ids in) (targets m))))))

(deftest an-image-painted-on-part-of-a-canvas-is-painted-there
  (let [src (json/write-str
             {"@context" "http://iiif.io/api/presentation/3/context.json"
              "id" "https://example.org/iiif/m1/manifest" "type" "Manifest" "label" {"none" ["M"]}
              "items" [{"id" "https://example.org/iiif/m1/c1" "type" "Canvas" "width" 100 "height" 200
                        "items" [{"id" "https://example.org/iiif/m1/c1/p" "type" "AnnotationPage"
                                  "items" [{"id" "https://example.org/iiif/m1/c1/a" "type" "Annotation" "motivation" "painting"
                                            "body" {"id" "https://example.org/img/1.jpg" "type" "Image"}
                                            "target" "https://example.org/iiif/m1/c1#xywh=0,0,50,100"}]}]}]})
        m   (out src)]
    (is (= ["https://example.org/iiif/m1/c1"] (canvas-ids m)))
    (is (= ["https://example.org/iiif/m1/c1#xywh=0,0,50,100"] (targets m)) "the region the source painted, not the whole Canvas")))
