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
  or a publisher, and it is not a disagreement;
- `role-missed` is a role the institution states and Palomar does not,
  and it is a loss.

A LoC MODS name without `usage` states no role. `facts.clj` dumps the
role that Dublin Core and MODS write (`agents/written-role`).

A date's role is the event it dates (ADR 0120):
- a date of no stated event is a publication's;
- a MARC 264 dates the event of its second indicator;
- a MODS `dateOther` dates its `originInfo`'s `eventType`;
- a `dateCreated` states none.
