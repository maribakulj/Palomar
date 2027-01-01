# 0209 — No command writes an identity claim, so no code does

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0018](./0018-entity-resolution-at-scale.md) (amendments M4 and
  M8), [ADR 0032](./0032-graded-alignments.md),
  [ADR 0057](./0057-the-identity-relation-between-persons.md),
  [ADR 0060](./0060-candidate-generation-is-not-ranking.md),
  [ADR 0063](./0063-occurrence-local-agent-identity.md)

## Context

`reconcile` reports decisions. It writes nothing into a record, from the
command line or from `palomar.api`. Beside it stood the code that would
write them: proposals put into records (`align-agents`), accepted links
applied (`accepted-links`, `apply-agent-links`, `confirm-identity`),
memberships (`cluster-records`), two occurrences proposed one agent
(`propose-same-agents`). Only tests called it. So did the relational
evidence of lot M8 (`palomar.agent-relations`), which no command could ask
for and which changed no decision when it was measured, the EM estimate of
M4, measured worse than the labelled one, and the recall measures of the
candidate lanes.

`docs/guarantees.md` stated what this code did as guarantees of the product.

## Decision

This code is removed, with its tests and its rows of `guarantees.md`. The
identity check of an export read one thing from it, the pairs a curator kept
apart: it now reads them itself.

What stays:

- **the identity relations and everything that reads them**: an IR document
  may hold identity claims, and Palomar loads, upgrades, curates, carries
  over a re-import, checks and exports them as before. Their tests write the
  claims by hand (`palomar.identity-claims`, under `test/`);
- **`agent-cluster/cluster`** whole, which `reconcile clusters` runs;
- **confidence and calibration** (`agent-match`): a model given to the API may
  carry a calibration report;
- **what the published external benchmark runs**, and the fit of the models
  Palomar ships.

## Consequences

A proposal becomes a claim of the IR only when a command to do so exists:
that is a decision to take, with its interface, not code to keep in wait.
The removed evaluations (relational evidence, EM, lane recall) keep their
written results in `docs/eval/`; their code is in the history, at commit
d3be12b.
