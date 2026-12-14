# 0064 — Merging statuses is a join; two decisions that disagree are a conflict

- Status: Accepted
- Date: 2026-12-14
- Amends: [ADR 0005](./0005-status-model.md) (a workflow status, `:conflicted`;
  an absent status is `:asserted`), [ADR 0027](./0027-assertion-identity-and-annotations.md)
  (the status a merged fact keeps)

## Context

One fact claimed twice is one assertion (ADR 0008, 0027); the runtime picks
the status it keeps. Until now it ranked the statuses and, on a tie, kept the
one that came first. Every decision had the same rank, so an acceptance and a
rejection of one fact gave `:accepted` in one order and `:rejected` in the
other (audit of 2026-12-14, R1). Arrival order is no decision.

A second inconsistency: an assertion with no status was a fact for the export
(`in-force-or-unstated?`) but not for `model/in-force?`, and a merge ranked it
below a proposal, so a duplicate `:proposed` claim demoted a status-less fact,
which the export then withheld.

## Decision

1. **A conflict is a status.** `:conflicted` joins the workflow family. It is
   *pending*: out of force, withheld from a fact export (counted in
   `:withheld`), quoted in a dataset's proposals graph, and resolved by a
   curator like any pending claim (`curate/decide-one`, or a policy). It is
   never silently resolved.
2. **Merging is a join** (`model/status-join`), over this order:
   `:proposed` < `:asserted` < `:needs-review` < the decisions < `:conflicted`.
   The decisions that take a claim out of force agree with each other and are
   ordered: `:superseded` < `:retracted` < `:rejected` (a curator's rejection
   says the most). `:accepted` is ordered against none of them: an acceptance
   met by any of them is `:conflicted`. The join is commutative, associative and
   idempotent, so the status of a merged fact does not depend on the order its
   claims arrive in (`palomar.status-merge-property-test`).
3. **An absent status is `:asserted`**, everywhere: `in-force?` reads it so,
   the export and the dataset use `in-force?`, and the join reads it so.

## Consequences

- Aggregating claims from several sources or decision logs cannot turn a
  disagreement into an arbitrary winner; it surfaces as a pending claim.
- `model/statuses` and the IR schema accept `:conflicted`. An IR written
  before this ADR reads unchanged; an older Palomar does not read an IR that
  holds a conflict (it is not in its enum), which is the intended failure.
- The assertion id is unchanged: status is not part of it (ADR 0027).
