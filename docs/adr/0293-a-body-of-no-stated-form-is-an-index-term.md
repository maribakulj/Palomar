# 0293 — A body of no stated form is an index term

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0248](./0248-the-form-of-a-name-is-read-from-its-heading.md)

## Context

The first indicator of a 610 or a 611 says the form of the name: inverted, by
jurisdiction, in direct order. It has no value for a form that is not known. A body
whose heading does not tell was written with a blank one, which is no MARC 21.

## Decision

A subject that is a body or a meeting, from a BnF format, whose form neither the source
states nor its heading establishes is an index term: a 653 of second indicator 2 or 3, which
says that it is a body or a meeting. Such an agent is a 720 already. Its list and its
number have no place in a 653, and are declared. The lists the form is read from
have more words that name a body (`Banque`, `Akademie`, `Workshop`) and more jurisdictions (`Saxe`,
`Porto`). A name that no list tells stays a 720, where MARC 21 has a `$0` since 2023.

A meeting entered under a body (`France. Assemblée des notables (1788 : Versailles)`) is that
body's, in a 110 or a 710 with its number, its date and its place: MARC 21 keeps the X11 for a
meeting entered under its own name. It is `corporate` in MODS. The audit refuses a 600, a 610 or a
611 whose first indicator is blank.

## Consequences

No 6XX has an indicator MARC 21 does not define.
