# 0191 — A BnF main entry is the creator, as the BnF publishes it

- Status: Accepted
- Partially superseded by: [ADR 0224](./0224-dublin-core-names-who-the-bnf-s-names.md) (an agent of a copy, a presumed author)
- Date: 2026-12-31
- Partially supersedes: [ADR 0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md) and [ADR 0180](./0180-a-function-palomar-cannot-read-presumes-no-author.md), for BnF sources in Dublin Core and MODS

## Context

A main entry whose function is no author's (an engraver, a performer), or is
a code Palomar cannot read, was written `contributor` in Dublin Core and
MODS. On 1 375 BnF records in INTERMARC and 1 182 of them in UNIMARC, 256
such names contradicted the BnF's own Dublin Core of the same record, which
writes the main entry `creator`; two names contradicted it the other way.

## Decision

In Dublin Core and MODS, the main entry of an INTERMARC or UNIMARC record is
the creator. DCMI defines `creator` as the entity primarily responsible for
making the resource, which is what a main entry states; it is not a claim
about the Work. The function, where it is read, still goes with the name in
MODS. The graph is unchanged: it says who created what, and an agent of no
author's function creates no Work there (ADR 0072, 0180).

Other sources keep ADR 0153.
