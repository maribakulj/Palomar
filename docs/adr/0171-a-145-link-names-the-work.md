# 0171 — A 145 link names the Work

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0016](./0016-wemi-derivation.md), [ADR 0070](./0070-the-record-s-own-expression-is-stated.md)

## Context

INTERMARC 145 `$3` was read as the id of an Expression, which every record
with the link shared. The BnF's sheet defines it as the number of the linked
conventional title authority record, and that record is the work's:
data.bnf.fr groups by the same number, as `workManifested`, the committed
Bovary gold. An original and its translations carry the same one. Palomar
therefore stated, as asserted, that *Jane Eyre* and its French translation
are one Expression, in contradiction with LRMoo, where a translation is
another Expression of one Work, and gave the translator a part in it.

The Work itself was keyed by the author's authority and the 145 title, so
that two spellings of the title made two Works of one linked authority.

## Decision

A 145 `$3` names an F1 Work, minted from that number, asserted; its title is
the `$a` of the same field. The record realises it (R3, asserted) in the
Expression its Manifestation embodies, which is the record's own, as for
every other record (ADR 0070).

Which of these Expressions are the same (two printings of one text) is not
stated by the source, and Palomar states nothing of it.

With no 145 `$3` the Work stays the proposed one of the author and title. A
record linked to several title authorities realises the first; the others are
reported.

## Consequences

The published ids of the Expressions and Works of INTERMARC records with a
145 link change. `ids-map --by-record` pairs the old and the new ones, and reports
the shared Expression as split: it becomes one per record.

The clusters by Work are the same on the Bovary gold (28 records, precision
and recall 1.0), which measures the transcription of the link, no inference.

`100 $3` no longer keys a linked record's Work; the projection reports it as
not represented there.
