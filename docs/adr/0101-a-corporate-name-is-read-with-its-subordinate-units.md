# 0101 — A corporate name is read with its subordinate units

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0083](./0083-a-unimarc-name-is-read-within-its-field.md),
  [ADR 0009](./0009-mapping-schema.md)

## Context

The canonical name of a corporate body was its field's `$a` alone: MARC21
110 and 710, UNIMARC 710 to 712. The entry element alone names another
body. "Indiana. $b Department of public instruction." became "Indiana.",
the State. "France $b Parlement de Paris" became "France". Every
bibliographic target wrote the entry element as the record's creator or
contributor, and reported the `$b` lost. The audit found nothing to flag,
since the output wrote what was read. The V5 oracles did: the Library of
Congress's MODS and the BnF's Dublin Core name the whole body.

Records with such a field: 194 of the 4,000 Library of Congress MARC21
records, 7 of the DNB's 3,000, 3 of the 2,532 of the BnF UNIMARC corpus,
and 244 of the 5,964 BnF UNIMARC records harvested with the oracle.

ADR 0083 reads a UNIMARC person's name within its field. Its join took one
value of each subfield, and called the field ambiguous when a subfield
repeats. A body's `$b` repeats: "United States. $b Congress. $b House.".

## Decision

A corporate name is its entry element and its subordinate units, in the
field's order, joined within the field by ". ": MARC21 110/710 and
UNIMARC 710–712 `$a $b`. "Klett-Cotta Verlag $b Tropen-Verlag" gives
"Klett-Cotta Verlag. Tropen-Verlag", as the BnF displays its bodies. A
joined value's separator does not double the mark a part already ends
with, so the Library of Congress's punctuated "Indiana. $b Department of
public instruction." gives "Indiana. Department of public instruction.".

Within one field (`:mapping/combine-within :field`), every value of a
repeated subfield is joined, in the order its selector gives. One field's
values are not ambiguous. A value read in several fields is joined once.
A rule with a `:mapping/where` places a joined value by its field's
occurrence, as ADR 0099 places a renamed one.

## Consequences

The canonical name is the body the source names. Other parts of the
field, such as a UNIMARC `$c` qualifier or a meeting's number and place,
stay native values, reported where they are not written.
