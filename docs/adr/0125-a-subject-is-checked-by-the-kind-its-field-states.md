# 0125 — A subject is checked by the kind its field states

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0118](./0118-a-name-of-no-stated-kind-is-no-person.md) (the
  audit of a Linked Art Person or Group)

## Context

ADR 0117 and 0118 have the audit check, by name, the type of each
`Person` and `Group` node that a Linked Art document writes. The
expected type comes from the record's actors and mentions. A mention of
no stated kind expects neither type. The check walks every node of the
document, the subject references in `about` included. The kind a
subject field states was not among the expected ones.

The final campaign of 2026-12-26 flagged one record out of 2 000 LoC
MARC21 records (7455606). Its 260 `$b` names the publisher "National
Poetry Association", of no stated kind, and its 610 names the subject
"National Poetry Association.", a body. Linked Art writes the subject
as a `Group`, the type the 610 states. The audit compared that `Group`
with the publisher, which expects neither type, and flagged it. The
export was right and the audit was wrong.

The same gap went the other way too. A subject whose name is no actor's
was never checked: a person heading (600) written as a `Group` passed.

## Decision

The expected types of a name include those of the subjects of that
name. A person subject expects a `Person`. A family, a body or a meeting
expects a `Group`. A subject heading with subdivisions is a `Type` (ADR
0123), so it is not checked here.

## Consequences

- LoC 7455606 is faithful.
- A subject written with the wrong type is now flagged, whether or not
  an actor has its name.
- Only the audit changes. No export changes, so the oracle comparison,
  the Linked Art schema conformance and the dumped outputs of the
  campaign stay as they were. The verdicts and the mutation scores are
  measured again on this code.
- Tests: `palomar.kindless-agents-test`,
  `a-body-named-as-the-subject-is-a-group` and
  `a-subject-of-the-wrong-kind-is-flagged`.
