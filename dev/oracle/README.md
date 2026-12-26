# V5 oracle tooling

Compares Palomar's reading of each corpus record with the conversion its
own institution publishes of the same record (plan V5; report in
`docs/eval/v5-oracle-2026-12.md`). Downloaded data is untrusted: each
harvest writes to its own directory under `target/oracle/`, and the Python
scripts are run with `python3 -I`.

1. Harvest the oracle: `dnb_harvest.py`, `dnb_rdf_small.py`,
   `loc_harvest.py`, `hal_harvest.py`, `bnf_harvest.py`, `md_harvest.py`,
   `oai_dc_harvest.py` (Städel, YCBA)
   (each prints its usage in its first lines). They send the generic
   User-Agent `schema-fetch/1.0` and pause between requests.
2. Dump Palomar's facts:
   `clojure -J-Xmx3g -M:sandbox:dev dev/oracle/facts.clj <corpus-dir> <out.jsonl>`.
3. Compare:
   `python3 -I dev/oracle/compare.py <oracle> <palomar.jsonl> <oracle-dir> <out.json> [<source-dir>]`,
   `<oracle>` one of `dnb-mods`, `dnb-rdf`, `dnb-dc`, `hal`,
   `loc-mods-of-marc`, `loc-marc-of-mods`, `bnf-dc-intermarc`, `bnf-dc-unimarc`, `iiif`,
   `ycba-dc`, `staedel-dc`, `md`. With `<source-dir>`, each
   disagreement is sorted by an independent reading of the source.
4. `md_alias.py` checks that each museum-digital maker the JSON names and
   Palomar does not is another appellation of the same LIDO actor.

`loc_relators.json` is the Library of Congress's relator list
(`id.loc.gov/vocabulary/relators`), label to code, used as is.

Roles are compared as sets, by field and value (ADR 0119):
- `role` is a role Palomar states and the institution does not, and it
  is a disagreement;
- `role-weaker` is a contributor where the institution writes a creator
  or a publisher. It says less and nothing contrary: it is neither a
  disagreement nor an exact agreement;
- `role-unconfirmed` is a role Palomar states where the institution gives
  the value with no role. It is not contrary, and it is not confirmed;
- `role-missed` is a role the institution states and Palomar does not,
  and it is a loss.

Each outcome falls in one of four classes, which each comparison reports
(`classes`):
- `exact`: `agree`, `agree-but-punctuation`;
- `less-precise`: `role-weaker`, `role-unconfirmed`;
- `loss`: `oracle-only…`, `role-missed`;
- `error`: `palomar-only`, `role`, `elsewhere`, `in-source-other-field`.

What the source's explainer accounts for (`as-in-source`…) is counted
as `explained`. A bound is given only when no error remains, and only for
at least 100 records in common.

A LoC MODS name without `usage` states no role. `facts.clj` dumps the
role that Dublin Core and MODS write (`agents/written-role`).

A date's role is the event the institution's form states (ADR 0120,
0128). The oracle assumes none, and in particular never a publication:
- a MARC 260, or a 264 of second indicator 1, dates a publication; a 260
  of a record Leader/06 types as unpublished (`d`, `f`, `p`, `t`) dates the
  creation, as MARC 21 defines it (ADR 0136); a 264 of 0, 2 or 3 dates the
  event of that indicator; a 264 of another indicator, or a 008 date,
  states none;
- a MODS `dateIssued` dates its `originInfo`'s event, a publication when
  it names none; a `dateOther` dates its `originInfo`'s `eventType`; a
  `dateCreated` dates the creation. A machine form (`@encoding`) beside a
  transcription is another form of that date;
- `dcterms:issued` and HAL's `publicationDate_s` date a publication;
  `dc:date`, the other HAL dates and a museum's event time state none.

On Palomar's side, a date of no `:canon/role` is a publication's, which is
how the exporters write it, and `:unspecified` states none.
