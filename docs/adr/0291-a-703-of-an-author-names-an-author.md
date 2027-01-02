# 0291 — A 703 of an author names an author

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0270](./0270-an-agent-has-its-dates-its-function-and-its-number.md) (point 4)

## Context

An INTERMARC 703 or 713 was the field of an agent of one copy unless its function was
`0920`, *Participant*. The BnF also writes there the author of a commentary (`0120`) or a
scenarist. Each was said to have owned a copy, a false statement, where the BnF's own Dublin
Core of the record has a contributor.

## Decision

An INTERMARC 703 or 713 is a copy's when its function is one of a copy (4010 to 4990), or
when it has none. Of any other function it is a contributor of the resource, with that
function. A UNIMARC 703, 713 or 723 is held to the same rule (ADR 0280). The audit has
the rule in its own tables.

## Consequences

Such a person is an agent in the canonical floor and in the graph, and no provenance.
