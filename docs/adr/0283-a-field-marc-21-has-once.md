# 0283 — A field MARC 21 has once

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0155](./0155-a-uniform-title-is-its-whole-access-point.md), [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md),
  [ADR 0258](./0258-another-title-and-a-related-resource-say-what-they-are.md)

## Context

Three things of a BnF record have one place in MARC 21 and were written in it
more than once, or under a code that says another thing. A recording of two works
has two uniform titles, and had two 240, a field that is not repeated. The
unknown status of a monograph was an 008/06 `u`, which is a continuing resource's.
And a 246 has no statement of responsibility, so that what a second 245 or a
parallel title (247) says of its makers was declared lost.

## Decision

- **Uniform titles.** With several, the one the source says is the main one (UNIMARC
  500, second indicator 1) is the 240, and each other a 730. When it says it of
  none, all are 730. A MARC 21 source's are left as they are.
- **008/06.** INTERMARC `n` and UNIMARC `c` are `u` in a serial or an integrating
  resource alone (leader 07 `s`, `i`). In any other, one year is a single date (`s`),
  no year, unknown dates (`n`, `uuuuuuuu`); of two years nothing says what they are,
  and the type is not coded and is declared.
- **Responsibility of another title.** A 500 gives it, in the words of the
  BnF's own notes: `Autre titre et mention de responsabilité : Bayangan 2020 /
  Emma, Vocalist ; Lan, Composer`, or `Mention parallèle de titre ou de
  responsabilité : …`. A statement with no title proper has none, and is declared.

## Consequences

- The audit refuses an 008 `u` in the record of a monograph, and reads the note whole:
  its words, its title and its names in their order, the first after a slash.
