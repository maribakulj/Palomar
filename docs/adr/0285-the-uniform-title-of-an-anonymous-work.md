# 0285 — The uniform title of an anonymous work

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0256](./0256-each-element-of-a-uniform-title-has-its-place.md)

## Context

INTERMARC names an anonymous classic or a sacred text in a 141, and another of the same
kind the resource holds in a 741. Neither was read: the title the work is known by was
declared lost. The BnF converts both to a UNIMARC 500, element by element.

## Decision

- 141 and 741 are uniform titles: `$a` the title, `$h` and `$i` the number and the name of a
  part, `$m` the language, `$l` the version, `$q` and `$j` its other elements. `$n`, which the
  BnF does not convert, is declared.
- MARC 21 has the 141 in its 240 when the record has a main author and in its 130 when it
  has none; a 741 is a 730.
- The audit holds the parts of these fields to the same table of codes as those of a 500.

## Consequences

The title of such a work is in every target, with its number where it has one.
