# 0253 — A subfield that is read is written or declared

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0092](./0092-a-field-written-through-its-twin.md)

## Context

A native value is not declared lost when a canonical value carries it. Whether
one does was decided by the field's mapping, and a mapping has conditions: a 309
was read from its `$a`, so one that has only `$v` gave nothing, and nothing said
so. The same held for a 650 of `$x` alone, a 653 of `$v`, an invalid code in an
041, an INTERMARC 100 without `$a`.

## Decision

- A native value a mapping names, and that no canonical value of its own field
  holds, is declared lost by every target (`export-coverage`).
- A note whose field may have no `$a` (INTERMARC 309, 321, 331; UNIMARC 321,
  464) is made of the subfields it has.
- The parts of an INTERMARC 100 are joined within their field: a 100 with no
  name is no agent and lends nothing to another.
- An uncontrolled term (653, UNIMARC 610) is its `$a`; any other subfield is
  declared.
- A subfield made of punctuation alone holds no value, but in a title: it is
  declared at the import. The mark that closes a medium or a parallel title is
  no part of it.
- The title statement is the first with a title proper. A second 245 of a MARC 21
  source is a 246, and only what the 246 does not hold is declared.

## Consequences

- `palomar.lone-subfield-test` gives each subfield a mapping names alone in a
  field, for every target, and requires an account of it.
