# 0249 — A life date, a number and a single date have MARC 21's form

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0147](./0147-a-person-is-named-by-the-whole-heading.md), [ADR 0148](./0148-a-name-and-a-title-name-a-work.md), [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md), [ADR 0231](./0231-an-identifier-says-what-it-is-the-number-of.md)

## Context

The life dates of an agent were declared lost; those of a subject were in one
`$a` with its name. ISBNs kept the hyphens MARC 21 does not carry, and
`ISBN2708004735` was an invalid number. An 008 said a questionable date (`q`)
with no second date, and a single one (`s`) with one.

## Decision

- **Dates of a person** (INTERMARC `$d`, UNIMARC `$f`) are `$d` of a 100, 600 or
  700, as the source writes them, in the order `$a $b $c $d`, a comma before
  `$c` and `$d` (none before a numeral added to a surname: `Le Blond, Jean $c II`). A 720 has no `$d`: there they stay a loss. A 600 is split into the
  subfields of its source when they are all its heading is made of.
- **ISBN, ISMN, EAN** are written without hyphens, spaces and the word ISBN
  (020, 024). An ISBN whose check digit is wrong, or a number that has not the
  form of its kind, is in `$z` as its source writes it, and declared. To the
  audit, the hyphens are presentation: their absence is no loss.
- **Dates of publication**: `q` is a date between two. With one alone it is `s`,
  "single known date/probable date". `s` has no second date: one its source
  codes is declared lost.

## Consequences

- A heading read back from MARC 21 ends with its comma, as in the records of
  the Library of Congress: the reader keeps it.
- A subject whose titles follow its dates in the source (Norodom Sihanouk,
  1922-2012, roi du Cambodge) has them before in MARC 21.
