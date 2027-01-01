# 0257 — The other subject lists of the BnF are subjects

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0230](./0230-a-subject-says-what-its-field-says.md)

## Context

INTERMARC 615, 620 and 649 and UNIMARC 615 hold headings of lists other than
RAMEAU. They were not read, and their loss was not always declared
(`Altars -- History.`, cb37146773x).

## Decision

1. **A 615 is a subject heading**, whole as its `$a` gives it, of the list its `$2`
   names, when it names one.
2. **A 620 and a 649 are index terms** of no list: the BnF converts them to UNIMARC
   610. They are written as a 653 in MARC 21 and as texts about the resource in
   the graph, never as headings of an authority file.

## Consequences

A heading of a list the record does not name has no scheme in the output, and
none is guessed.
