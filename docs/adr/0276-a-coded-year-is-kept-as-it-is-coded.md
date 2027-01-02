# 0276 — A coded year is kept as it is coded

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0244](./0244-a-creation-is-dated-and-placed-by-what-the-record-codes.md)

## Context

A date that only the 008 or the 100 gives was not in the graph when it was open, partial or
of a type of date other than the single one (`18??`, `1928-192?`).

## Decision

1. The coded period is stated as the codes give it, its unknown digits as `?`, when no
   field transcribes a date.
2. It dates what the codes say: the publication of a printed text, the production of a
   manuscript or an object, the first and last issue of a serial. Where they do not say, it
   is a text about the resource.
3. When a field transcribes the date of a legal deposit, a copyright or a printing, the
   coded year may be that one. It is declared, and dates nothing.
4. The year of the copyright an INTERMARC 260 `$i` gives is a copyright statement,
   as in the UNIMARC 214 #4 the BnF makes of it. Its text does not say so, and Dublin
   Core declares it.

## Consequences

MARC 21 and MODS, which have codes for it, state the same date as the graph.
