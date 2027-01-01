# 0202 — A fragment goes with the link to it

- Status: Accepted
- Date: 2027-01-01
- Extends: [ADR 0011](./0011-fragments-for-qualified-values.md), [ADR 0042](./0042-facts-only-by-default.md)

## Context

"This record has this agent" is a reference to a fragment that holds the name
and the role. With that link superseded, the exporters still read the name on
its fragment: the withdrawn agent was written beside the one replacing it.

## Decision

`model/filter-assertions`, which every export goes through, drops the claims
on a fragment whose link it drops as out of force or not yet in force, when no
kept claim links the fragment. A native link holds native values only, not
the floor's reading of them. It repeats through nested fragments.

## Consequences

- No exporter checks links itself.
- A fragment no claim ever linked is left alone, as are out-of-force claims,
  which the history graph quotes.
