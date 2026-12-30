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
   `ycba-dc`, `staedel-dc`, `md`, `dnb-marc-of-mods`, `dnb-marc-of-dc`. With `<source-dir>`, each
   disagreement is sorted by an independent reading of the source.
   `dnb-marc-of-mods` and `dnb-marc-of-dc` (the V13 lot) compare Palomar's
   reading of the DNB's MODS (SRU) and of its Dublin Core (OAI-PMH) with
   the DNB's MARC 21 of the same record, read by the MARC 21 field
   definitions; `dnb_harvest.py` fetches it for every DNB corpus given.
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
- `less-precise`: `role-weaker`, `role-unconfirmed`, `name-unqualified`
  (the institution's name with its dates or a fuller form in brackets,
  which Palomar keeps out of the name and reports, ADR 0147);
- `loss`: `oracle-only…`, `role-missed`;
- `error`: `palomar-only`, `role`, `elsewhere`, `in-source-other-field`;
- `to-examine` (ADR 0154): `sub-part`, a value that is a strict part of the
  institution's (its words a strict run of the other's), `super-part`, one
  that holds the institution's and more, `sub-part-of-source`, one the
  source's reading finds only as a strict part of a field, and
  `reordered-in-source`, one that has a field's words in another order.

None of the `to-examine` outcomes is explained: a truncation, a heading
cut to its head, a value composed of more than its source says look like
them. A value that holds the institution's and that the source's field
gives whole (`as-in-source`) is `institution-part`: the institution writes
less than its source. What the source's explainer accounts for
(`as-in-source`…) is counted as `explained`, and the source is read as its
format's documentation composes a value (`documented`: a name heading
without its dates, a title proper with its part, a subject heading with its
subdivisions, a one-subfield value), not as any run of subfields. A bound
is given only when no error and no value to examine remains, and only for
at least 100 records in common.

A subject's kind is its role (ADR 0157): MODS states it by the subject's
first element (`topic`, `geographic`, `temporal`, `genre`, `titleInfo`, a
`name` by its `@type`; a name then a title is a work), MARC 21 by its tag
(600 a person's or, first indicator 3, a family's; 600, 610 or 611 with
`$t` a work's; 650 a topic's, 651 a place's…; 653 none). A different kind
is a `role` error; a heading of no stated kind (`term`) says less
(`role-weaker`). Where the institution states a role contrary to
Palomar's, a role the source Palomar read codes by its standard is
`role-as-in-source`.

The readers of the institutions' forms read them by their own conventions
and copy none of Palomar's: a MARC 21 245 with a part (`$n`, `$p`) is one
title; a name is its heading (with `$b`, `$c`, `$q`), never its `$a`
alone; a MODS name keeps its `termsOfAddress`, and its first `namePart`
alone is no name; a MODS identifier `@invalid` is not the resource's; a
subject is its whole heading, never its head or one of its parts; the
Dublin Core title of the BnF and the DNB has its title proper before
ISBD's " : " or " / ", a DNB identifier written as its resolving address
is that identifier too.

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
