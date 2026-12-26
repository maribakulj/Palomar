# 0135 — A qualifier loss accounts only for a value read back in its field

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0085](./0085-a-loss-accounts-only-for-what-it-names.md) (a loss accounts only for what it names)

## Context

A loss of aspect `:qualifier` says that a value is written without its
qualifier: a name without its role, a date without its event. The value
itself is written. The fidelity audit compares the facts an output reads
back with the record's. In that comparison, such a loss accounted for a
record's fact whose value did not come back in its field at all.

Since ADR 0128, every publication date written to Dublin Core carries such
a loss, because `dc:date` names no event. The V10 campaign's mutations then
moved the date of 146 INTERMARC and 77 UNIMARC records from `dc:date` to
`dc:coverage`. The audit caught none of them: the date's qualifier loss
accounted for the date, which was no longer a date. In V9 it caught them
all.

## Decision

In the comparison of the facts read back, a loss of a qualifier, a
granularity or a provenance accounts for a fact only when its value is read
back in its field, in any role. A fact whose value is not read back there is
accounted for only by a loss of the value itself. A coord's own value is the
exception, as before: a loss of a subject's subdivision accounts for the
subdivision, which a format such as Dublin Core writes but does not split.

## Consequences

- The audit again flags a date written outside `dc:date`, and any value whose
  role loss is declared but which is written in another field.
- No honest output of the test suite or of the campaign is flagged by the
  change (see the V10 campaign report).
- Tests: `palomar.qualifier-loss-audit-test`.
