# 0126 — An authority of no stated type is no person

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0118](./0118-a-name-of-no-stated-kind-is-no-person.md)

## Context

ADR 0115 and 0118 say that an actor whose kind no source states is an
`E39_Actor`: neither a person nor a group. `mentions/node-class` follows
that rule. `reconcile/agent-kind` gives the CRM class of an authority's
`entity-type` (EAC-CPF `entityType`, the MADS name class). It still made
every type other than a corporate body or a family a person: an absent
type, and an undifferentiated name (a GND `Tn`), became `E21_Person`.
No path of the compiler calls it today, but it is public, and the second
review of 2026-12-26 asked that no such fallback remain.

## Decision

`reconcile/agent-kind` is `mentions/node-class` with no stated kind: a
person for `"person"`, a group for `"corporateBody"` or `"family"`, an
`E39_Actor` for any other type, or none.

## Consequences

- No caller changes: the function had none.
- Test: `palomar.kindless-agents-test/an-authority-of-no-stated-type-is-no-person`.
