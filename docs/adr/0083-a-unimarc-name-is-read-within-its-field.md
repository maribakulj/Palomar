# 0083 — A UNIMARC name is read within its field

- Status: Accepted
- Date: 2026-12-23
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E1, E5)
- Extends: [ADR 0009](./0009-mapping-schema.md) (a combine within one field
  occurrence)

## Context

The BnF publishes each of its bibliographic records in INTERMARC and in
UNIMARC. The two are conversions of one catalogue record, so what Palomar
reads from one and from the other should agree wherever both state the
same thing. `dev/campaign/crosscheck.clj` keys the two corpora by ARK (2,481
records in both) and compares the canonical facts read from each.

No record agreed. Two disagreements came from the UNIMARC reading, not from
the sources:

- **The agent was a truncated name.** UNIMARC 700 `$a Eaubonne $b
  Gabriel-Joseph d'` was read as "Eaubonne", and every bibliographic target
  wrote the surname alone (`dc:creator`, MODS `namePart`, MARC 21 100 `$a`),
  where the INTERMARC reading of the same record wrote "Eaubonne,
  Gabriel-Joseph d'". The importer lifted `$a` only, because the combine
  mapping joined the first value of each subfield on the record: on a record
  with two 701s, the first forename would have gone with every surname. It
  is an E1 error (a truncation) on 3,132 agent values; the RDF view did not
  have it, since its agents come from `mentions/heading`, which reads the
  field.
- **The record's numbers were not read.** INTERMARC 001 and 003 (the BnF's
  ARK) are identifiers; their UNIMARC counterparts, the same values in the
  same tags, were not mapped, although the importer's documentation said
  001 was.

## Decision

1. A mapping that combines subfields can join them **within one field
   occurrence**: `:mapping/combine-within :field`. The values joined are
   those whose evidence names one fragment (a field occurrence), one value
   per field that holds the first predicate. A field without it gives no
   value: a forename alone is no name. A value read without evidence falls
   back to the record-level join.
2. UNIMARC 700, 701 and 702 map `$a, $b` (entry element, rest of the name)
   combined within the field, joined by ", " as INTERMARC `$a, $m` is and as
   `mentions/heading` already joined them. A group's name (710 to 712)
   stays its `$a`.
3. UNIMARC 001 and 003 map to `:canon/identifier`, as INTERMARC's do.

## Consequences

The UNIMARC agent is the name the source gives, in the form the INTERMARC
reading gives it; two authors of one record keep each their own forename.
The remaining disagreements of the cross-check are each explained in the
V1 plan's V4 note: most come from the BnF's UNIMARC export itself
(subdivisions dropped, written as " -- " or glued to their `$3`; an
INTERMARC 619's type lost in a 610; a 260 with no 210), the others from what
one importer reads and the other does not (losses, listed for V7). One is
an error of both, the type given to an index term whose source states none,
decided apart (ADR 0084).
