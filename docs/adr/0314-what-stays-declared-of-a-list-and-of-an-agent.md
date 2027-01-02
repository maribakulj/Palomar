# 0314 — What stays declared of a list, and of an agent of several records

- Status: Accepted
- Date: 2027-01-02

## Context

A check of the whole lot asked whether more could be said of the list of a heading, and
why one agent has several nodes in the graph.

## Decision

- A 655 of `frtav` has no `$2`. The Library of Congress has the code among the
  classification schemes, not among the genre lists; `local` would be false of a published
  list, and a 650 would make a genre a topic. The loss is declared.
- A compound heading in the graph is in no list: its elements are (ADR 0230, 0281). The
  loss of the list of the whole is declared.
- Marks that say who gave a term (`Electre`, `éditeur`, `GMB_BNU`) are no lists. They are
  declared.
- An agent of several records has a node in each. That two records name one person is a
  claim to be reconciled and accepted, not a consequence of the conversion (ADR 0059,
  0063). Each node has the number of its authority record, by which they can be joined.

## Consequences

No output changes.
