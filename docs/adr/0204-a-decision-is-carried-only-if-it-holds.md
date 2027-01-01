# 0204 — A decision is carried only if it holds

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0067](./0067-decisions-survive-a-reimport.md) §2

## Context

`carry-decisions` counted a decision as kept when its claim was found. A
supersession was then undone: the re-import stated the old value, the
replacement, which no source holds, was gone, and the exit code was 0.

## Decision

- A supersession is done again: the claim is superseded, its replacement (and
  the entity it names) taken from the curated record, on the re-import's nodes
  when the claim was re-anchored. Claims are taken in the order they were first
  decided, so a correction of a correction holds.
- `:kept` and `:reanchored` say that the decision holds. Otherwise the outcome
  is `:not-applied`, with the reason: `:stated-as-fact` (the re-import asserts
  what was rejected; the claim is left, as ADR 0067 chose), `:not-pending`,
  `:no-replacement`. It gets the warning an orphan gets, is counted as not
  applied, and the command exits 1.

## Consequences

The report's `:status` values `:not-applied` and `:not-pending` are replaced by
that outcome.
