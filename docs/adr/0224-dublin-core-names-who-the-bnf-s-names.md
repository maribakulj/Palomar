# 0224 — An agent of a copy is not written, a presumed author is a contributor

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0191](./0191-a-bnf-main-entry-is-the-creator-as-the-bnf-publishes-it.md) ("the main entry of an INTERMARC or UNIMARC record is the creator", without exception)
- Amends: [ADR 0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md); restores [ADR 0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md) for presumed authors

## Context

ADR 0191 made every BnF main entry a `dc:creator` and a MODS `creator`. So was
Clément Bannel (cb457129832), whose one function, 4030 and 390, is of the copy:
he put the album together. The BnF's own Dublin Core of the record names
nobody. Of the 22 added entries of the corpus with 4010 alone, it names none.
And ADR 0119 had found that the BnF writes as contributors the authors it codes
as presumed.

## Decision

`agents/written-role` reads, in this order:

1. an agent whose **every** function is of a copy (INTERMARC 4010–4990, UNIMARC
   110, 320 and 390, MARC 21 `bnd`, `dnr`, `fmo`) is not written; the name and
   its functions are declared lost. One function of the resource is enough to be
   written;
2. a main entry the BnF codes as a presumed or alleged author (0071, 0073, …,
   330) is a contributor;
3. any other BnF main entry is the creator, as in ADR 0191;
4. elsewhere ADR 0153 stands.

The evidence is the Dublin Core the BnF publishes of the same 1 375 records. It
agrees with (1) in every case. For (2) there is a counter-example:
cb45786108h, whose presumed author stands alone, in a 700, and is written
`creator` there. Palomar writes an added entry as a contributor in any case,
which is no false statement of a presumed author.

MARC 21 keeps the field, with its function (ADR 0071).
