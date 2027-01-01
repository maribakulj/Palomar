# 0231 — An identifier says what it is the number of, and a malformed one is not of its kind

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md)
  (a malformed number is an 024 of unspecified type)
- Extends: [ADR 0152](./0152-an-identifier-is-of-the-kind-its-source-states.md)

## Context

A set in two volumes has an ISBN for each, `$b vol. 1` and `$b vol. 2`. Both
were written as the set's identifiers, in every target. A number that has not
the form of its kind (`ISBN2708004735`, `978233287708`) was an identifier of
no kind in one target and an ISBN in another. The BnF's plate numbers (023),
ISMN (024) and matrix numbers (027) were not read.

## Decision

**The qualifier is kept with its number** (UNIMARC 010 `$b`, INTERMARC 020
`$b`, MARC 21 `$q`, the parentheses of an old 020 `$a`): MARC 21 `$q`, MODS
`@displayLabel`.

**A number qualified by a numbered part is the part's**, unless the record
describes that very part (its title's part number, or its number in its series
or host).

| target | the number of a part |
|---|---|
| MARC 21 | 020 `$a` with its `$q`, as the format has it |
| MODS | a `relatedItem` of type `constituent`: its `part` says which, its `identifier` the number |
| Dublin Core, RDF, Linked Art | declared lost: each would say that it identifies the whole |

**A number without the form of its kind is kept, and is no number of that
kind.** "Without the form" is a claim on its digits only: nine or twelve
digits and a check character, and not that the check is right. An EAN of twelve digits is a UPC,
whose leading zero is not written, when its check digit is right, and
otherwise a number that lacks a digit (`978233287708`). MARC 21 writes
it in 020 `$z`, 022 `$y` or 024 `$z`; MODS with the `@type` its field states
and `invalid="yes"`. Dublin Core, RDF and Linked Art write it as an identifier
of no kind. Neither `$z` nor `invalid` is read back as an identifier: there
they also hold the cancelled number of another edition.

**INTERMARC's numbers are read as the BnF converts them**: 023 to a 071 of
first indicator 2 (a plate) or 3, 024 to a 013, 027 `$m` to a 071 of 1.

## Consequences

- The audit finds a part's number written as the whole's, a qualifier changed,
  and a malformed number written as a good one.
- IIIF writes identifiers as it did.
