# Scale campaign (remediation 2026-12-17, phase A; instruments revised 2026-12-20)

Real corpora, harvested over public APIs, run through every target that
accepts them; the fidelity audit measured against an independent oracle and
against deliberate exporter mutations. Nothing harvested is versioned: the
corpora go to `target/corpora/`, the results to `target/campaign/`.

```bash
# 1. harvest (polite: one request at a time per host, a pause, retries)
python3 -I dev/campaign/harvest.py all            # or one source: loc-marc21, bnf-intermarc-bib, …
# 2. run one corpus through every target (one EDN row per record × target);
#    DUMP=1 writes each record's published output for the oracle;
#    PROPOSALS=1 exports and audits with the proposals (the only audit an
#    older Palomar has: use it on both sides of a before/after comparison)
DUMP=1 clojure -J-Xmx4g -M:sandbox:dev dev/campaign/run.clj target/corpora/loc-marc21 2000 target/campaign/after
# 3. the independent oracle (raw source vs output, record by record, without Palomar)
python3 -I dev/campaign/oracle.py target/corpora/loc-marc21 target/campaign/after
python3 -I dev/campaign/test_oracle.py              # its own test: a permutation scores 0 %
# 4. the mutation score of the audit (one row per record, target and operator)
clojure -J-Xmx4g -M:sandbox:dev dev/campaign/mutate.clj target/corpora/loc-marc21 150 target/campaign/after
# 5. before/after on paired populations only (same records, same instruments)
clojure -M:sandbox:dev dev/campaign/compare.clj target/campaign/before target/campaign/after
# 6. publish the aggregates, never the data, under docs/eval (manifests, summaries,
#    oracle and mutation tallies, compare.edn)
python3 -I dev/campaign/publish.py target/corpora docs/eval/campaign-2026-12 before=target/campaign/before after=target/campaign/after
```

What each measure means (review of 2026-12-20):

- **verdict and retention** (`run.clj`): the audit judges the output the
  export writes (facts only, unless `PROPOSALS=1`); the retention is the
  present values over the checked ones plus the import losses (each row's
  `:ingest-lost`, and `<corpus>.pages.edn` for a page's losses about no
  record), as `palomar.fidelity/audit` reckons it; an empty output whose
  every value is reported lost is `:empty`, counted apart and never
  faithful (V9);
- **the two audits of the MARC 21 or MODS export** (`ledger_compare.clj`, ADR 0168, 0300):
  the audit by ledger against the audit by loss, on a corpus's records, on
  altered outputs and on seeded faults of the exporter itself.
- **value and kind mutations** (`mutate.clj`, V9): besides moving a field
  or a role, an operator changes a value or a kind (a body written as a
  person, a name cut to its entry element, a place or a publisher no
  source names); **Linked Art schema** (`la_validate.clj`): every document
  against the official json-validator schema of its type, errors tallied
  by message and path;
- **oracle** (`oracle.py`): each source record is aligned with its own
  output by a key read in the raw source (OAI header identifier, MARC 001,
  LIDO record id); a value is *found* in that output, *in role* where the
  target says that element; the RDF view writes no subject (found only) and
  its dates are in role on a time-span only; a record with no output of its
  key is *unaligned*;
- **compare** (`compare.clj`): a score is compared only on what both sides
  measured (same record, target, value or operator); the rest is counted
  apart.

Each corpus directory holds the pages as served and a `manifest.json` (URLs,
date, licence, record count, SHA-256 of each page). Licences: BnF Licence
Ouverte; Library of Congress public domain; DNB CC0; HAL metadata Licence
Ouverte; Städel and museum-digital CC0; Yale Center for British Art under its
Open Data terms (attribution: *Data Source: Yale Center for British Art*);
IIIF manifests per institution (Bodleian, IIIF Cookbook CC-BY 4.0). Only short
excerpts under an open licence may become test fixtures, with their provenance.
