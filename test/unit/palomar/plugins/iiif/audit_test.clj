(ns palomar.plugins.iiif.audit-test
  "The audit of a IIIF manifest's rights and provider, written to MARC21 and
   Dublin Core: what the export writes for them is no invention, and no
   role is lost unaccounted (ADR 0080)."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.fidelity :as fidelity]))

(def ^:private manifest (slurp "test/fixtures/documentary/iiif/manifest_rights.json"))

(defn- audit [to] (fidelity/audit {:from :iiif :to to :source manifest :export {:with-proposals? false}}))

(deftest a-manifest-s-rights-and-provider-are-audited-faithful
  (testing "MARC21's 540 $3 \"digital reproduction\" says the rights are the digital surrogate's, as the manifest does"
    (is (empty? (:invented (audit :marc21))))
    (is (= :faithful (fidelity/verdict (audit :marc21)))))
  (testing "Dublin Core"
    (is (= :faithful (fidelity/verdict (audit :dc))) (pr-str (:roles (audit :dc))))))

(def ^:private video
  (str "{\"@context\":\"http://iiif.io/api/presentation/3/context.json\","
       "\"id\":\"https://example.org/iiif/video/manifest.json\",\"type\":\"Manifest\","
       "\"label\":{\"en\":[\"A clock\"]},"
       "\"rights\":\"http://creativecommons.org/licenses/by/3.0/\","
       "\"requiredStatement\":{\"label\":{\"en\":[\"Attribution\"]},\"value\":{\"en\":[\"<span>Made by <a href='https://example.org/'>someone</a></span>\"]}},"
       "\"items\":[{\"id\":\"https://example.org/iiif/video/canvas/1\",\"type\":\"Canvas\",\"duration\":10.0,"
       "\"items\":[{\"id\":\"https://example.org/iiif/video/page/1\",\"type\":\"AnnotationPage\","
       "\"items\":[{\"id\":\"https://example.org/iiif/video/anno/1\",\"type\":\"Annotation\",\"motivation\":\"painting\","
       "\"body\":{\"id\":\"https://example.org/clock.mp4\",\"type\":\"Video\",\"duration\":10.0,\"format\":\"video/mp4\"},"
       "\"target\":\"https://example.org/iiif/video/canvas/1\"}]}]}]}"))

(deftest a-manifest-the-export-cannot-write-is-reported-whole
  ;; the IIIF export writes nothing for a manifest with no image, and says
  ;; every field lost: its attribution is lost with the rest
  (let [a (fidelity/audit {:from :iiif :to :iiif :source video :export {:with-proposals? false}})]
    (is (= :faithful (fidelity/verdict a)) (pr-str (:unaccounted a)))))
