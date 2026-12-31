(ns palomar.plugins.iiif.export-ids-test
  "A manifest written from a IIIF source keeps its Canvases' ids and paints
   each image where the source painted it (ADR 0134): no Canvas id is made
   up in the source's namespace, and an image painted on part of a Canvas is
   not said to fill it."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]))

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

(defn- ids
  "Every `id` of a Canvas, an AnnotationPage or an Annotation of manifest `m`."
  [m]
  (for [x (tree-seq coll? seq m) :when (and (map? x) (#{"Canvas" "AnnotationPage" "Annotation"} (get x "type")))] (get x "id")))

(defn- manifest-of
  "A one-Canvas manifest whose annotations have `bodies`, and `targets`."
  [& body-targets]
  (json/write-str
   {"@context" "http://iiif.io/api/presentation/3/context.json"
    "id" "https://example.org/iiif/m2/manifest" "type" "Manifest" "label" {"none" ["M"]}
    "items" [{"id" "https://example.org/iiif/m2/c1" "type" "Canvas" "width" 100 "height" 200
              "items" [{"id" "https://example.org/iiif/m2/c1/p" "type" "AnnotationPage"
                        "items" (map-indexed (fn [i [body region]]
                                               {"id" (str "https://example.org/iiif/m2/c1/a" i) "type" "Annotation" "motivation" "painting"
                                                "body" body "target" (str "https://example.org/iiif/m2/c1" region)})
                                             body-targets)}]}]}))

(defn- image [n] {"id" (str "https://example.org/img/" n ".jpg") "type" "Image"})

(deftest the-images-of-one-canvas-stay-on-one-canvas
  (testing "a Canvas two images are painted on is written once, with both (ADR 0173)"
    (let [src (manifest-of [(image 1) "#xywh=0,0,50,200"] [(image 2) "#xywh=50,0,50,200"])
          m   (out src)
          as  (get-in m ["items" 0 "items" 0 "items"])]
      (is (= ["https://example.org/iiif/m2/c1"] (canvas-ids m)))
      (is (apply distinct? (ids m)))
      (is (= [(image 1) (image 2)] (map #(get % "body") as)))
      (is (= ["https://example.org/iiif/m2/c1#xywh=0,0,50,200" "https://example.org/iiif/m2/c1#xywh=50,0,50,200"] (targets m)))
      (is (= :faithful (fid/verdict (fid/audit {:from :iiif :to :iiif :source src})))))))

(deftest the-alternatives-of-a-choice-stay-alternatives
  (testing "one annotation, whose body is the Choice; an image painted beside it is no alternative (ADR 0173)"
    (let [src (manifest-of [{"type" "Choice" "items" [(image 1) (image 2)]} ""] [(image 3) ""])
          m   (out src)]
      (is (= 1 (count (canvas-ids m))))
      (is (apply distinct? (ids m)))
      (is (= [{"type" "Choice" "items" [(image 1) (image 2)]} (image 3)]
             (map #(get % "body") (get-in m ["items" 0 "items" 0 "items"]))))
      (is (= :faithful (fid/verdict (fid/audit {:from :iiif :to :iiif :source src}))))
      (testing "and the output reads back to the same"
        (is (= m (out (json/write-str m))))))))
