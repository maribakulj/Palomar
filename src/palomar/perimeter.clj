(ns palomar.perimeter
  "The conversions the V1 guarantees (ADR 0079): a source format and a
   target format both measured by the campaign on real corpora, with the
   fidelity audit, the oracle and the mutations. Any other conversion runs,
   and is experimental: its output carries no guarantee beyond the tests."
  (:require [palomar.plugins.oai :as oai]))

(def sources
  "The source formats the V1 guarantees: each read on a real corpus by the
   campaign (`docs/eval/campaign-2026-12.md`). An OAI-PMH response is read
   through the spoke of its metadata format (`source-format`). Of INTERMARC
   and UNIMARC, the bibliographic records: an authority record is written by
   no record target (ADR 0088)."
  #{:marc21 :unimarc :intermarc :mods :dc :lido :iiif})

(def targets
  "The target formats the V1 guarantees: the thirteen the campaign exports
   and audits for every corpus. IIIF is one from a IIIF source only
   (`status`)."
  #{:marc21 :mods :dc :iiif :ntriples :turtle :jsonld :nquads :trig :prov
    :crm :crm-only :linked-art})

(defn source-format
  "The format whose spoke reads `from`: for `:oai`, the spoke of the
   response's metadata prefix (`:metadata-prefix` in `opts`, default
   `oai_dc`); otherwise `from` itself."
  [from opts]
  (if (= :oai from)
    (get oai/formats (get opts :metadata-prefix "oai_dc"))
    from))

(defn status
  "`:guaranteed` when the V1 guarantees converting `from` (with its `opts`)
   to `to`, else `:experimental`. Writing IIIF is guaranteed from IIIF only
   (ADR 0206): no other source states an image with the extent of its
   Canvas, so the others' records get no manifest."
  ([from to] (status from to {}))
  ([from to opts]
   (if (and (contains? sources (source-format from opts)) (contains? targets to)
            (or (not= :iiif to) (= :iiif from)))
     :guaranteed
     :experimental)))

(defn warning
  "The line a conversion outside the perimeter prints, or nil within it."
  ([from to] (warning from to {}))
  ([from to opts]
   (when (= :experimental (status from to opts))
     (str "warning: " (name from) " -> " (name to)
          " is outside the V1 perimeter (ADR 0079): experimental, no guarantee beyond the tests"))))
