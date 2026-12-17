# Scale campaign (remediation 2026-12-17, phase A)

Real corpora, harvested over public APIs, run through every target that
accepts them; the fidelity audit measured against an independent oracle and
against deliberate exporter mutations. Nothing harvested is versioned: the
corpora go to `target/corpora/`, the results to `target/campaign/`.

```bash
# 1. harvest (polite: one request at a time per host, a pause, retries)
python3 -I dev/campaign/harvest.py all            # or one source: loc-marc21, bnf-intermarc-bib, …
# 2. run one corpus through every target (one EDN row per record × target)
clojure -J-Xmx4g -M:sandbox:dev dev/campaign/run.clj target/corpora/loc-marc21
# 3. the independent oracle (raw source vs output, without Palomar)
python3 -I dev/campaign/oracle.py target/corpora/loc-marc21
```

Each corpus directory holds the pages as served and a `manifest.json` (URLs,
date, licence, record count, SHA-256 of each page). Licences: BnF Licence
Ouverte; Library of Congress public domain; DNB CC0; HAL metadata Licence
Ouverte; Städel and museum-digital CC0; Yale Center for British Art under its
Open Data terms (attribution: *Data Source: Yale Center for British Art*);
IIIF manifests per institution (Bodleian, IIIF Cookbook CC-BY 4.0). Only short
excerpts under an open licence may become test fixtures, with their provenance.
