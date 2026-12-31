# 0182 — A MARCXChange record is identified by its ARK, or by its 001

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0122](./0122-one-record-does-not-decide-the-batch.md) (decision 1, a MARCXChange record with no ARK)

## Context

The INTERMARC and UNIMARC readers took a record's id from the `id`
attribute of its element, where the BnF's catalogue writes the ARK. The
attribute is the BnF's habit, not the format's: every UNIMARC record of
another library, and a BnF record exported another way, was
unidentified, and none was converted, although its 001 was there. The
readers also took any other `id` for an ARK: `id="rec1"` in two files
made one record, `:bnf/rec1`.

## Decision

A record's id comes from the first of these it states, and its `:source`
holds the text it came from:

1. the ARK of its `id` attribute: `:bnf/<name>` for a BnF ARK (naming
   authority 12148), else an id of the whole ARK. An `id` that is no ARK
   is local to its document and is not read;
2. the BnF ARK of its 003, when its 001 is a BnF number (`FRBNF…`). The
   two agree in all 2 970 BnF records of the fixtures and the
   development corpus, so a BnF record has one id with and without the
   attribute. A 003 kept by a library that copied the record, beside its
   own 001, is not its ARK;
3. its 001, qualified by the agency of its 801 `$b` (`:unimarc/o…`), or
   alone when it has none (`:unimarc/r…`), as a MARC 21 001 by its 003. Of
   several 801s, the last function's: the issuing agency (second
   indicator 3) before the modifying, the transcribing and the original
   cataloguing one.

A record that states none is unidentified, as before (ADR 0122).

## Consequences

UNIMARC from any library is converted. Two different records of one 001
and no agency have one id: in one conversion neither is written (ADR
0127); across two conversions nothing tells them apart, as for a MARC 21
001 with no 003. A library that publishes RDF from such records should
state its agency in the 801 or use its own `--base-iri`.

A record whose agency changes in its 801 changes id.
