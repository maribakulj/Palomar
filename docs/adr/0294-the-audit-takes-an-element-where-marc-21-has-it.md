# 0294 — The audit takes an element where MARC 21 has it

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0284](./0284-a-value-is-judged-in-its-own-field.md)

## Context

The audit of MARC 21 refused right outputs: a qualifier in the
parentheses of the element before it, a printer with no place, the second date of a
collective title, a person who is both the donor of a copy and the illustrator. It passed a
false one: the function of a meeting in the `$e` of a 711. And ADR 0284 left open whether RDF takes a
value for written because another field has it.

## Decision

- RDF needs no check of its own for that: a value is present on its own node, by its own statement, or it is
  declared or refused. It is held to the same test as the other targets.
- An element written in the subfield of another is in its place by what MARC 21 and
  ISBD say of it: a qualifier in parentheses right after what it qualifies, a printer that opens
  the parentheses of a 260, a further date in the `$f` of a 243. Elsewhere it is refused.
- One person named in two fields, of a copy and of the resource, is judged field by field: the
  one with a `$5` is the copy's.
- A number to sort by (INTERMARC `$u`) is in no other value because its digit is:
  `3` is none of `1873`.
- The term of a meeting's function is the `$j` of its 711: the `$e` of a 111 or a 711 is a
  subordinate unit. The audit refuses it under the other code.
- A UNIMARC 464 of several titles and nothing else lists the pieces of the resource: one note
  of contents. An INTERMARC 255 `$e` is a numbering, which the BnF converts to a 207.
- The elements of a uniform title stay in the order of their source: `$g` is repeatable in a 240.

## Consequences

- Two fields of one tag with one value are still one to this check: a field that repeats another's
  text, and whose loss is not declared, is not seen.
