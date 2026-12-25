# 0113 — An inferred actor is stated as its field reads it

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0069](./0069-the-creator-is-the-actor-of-a-creation.md) (the creation's actors),
  [ADR 0082](./0082-the-audit-s-blind-spots.md) (what the audit checks)
- Applies: ADR 0079 (E1, E2, E3), ADR 0101

## Context

The independent review of 24 December found that every graph target wrote
the actor of a creation as an `E21_Person`, and Linked Art as a `Person`,
whatever its field said. A corporate body was a person. Its name was the
entry element alone. "France $b Parlement de Paris" (BnF cb33721835h) was a
person named "France", and since ADR 0111 that person carried the ISNI of
the Parlement de Paris. "Indiana. $b Department of public instruction." was
a person named "Indiana.". The review counted 183 BnF INTERMARC records of
2,000 with a body written so, and 97 at the Library of Congress.

ADR 0101 had made the floor read a body's whole name, and the mentions
layer already knew its kind (`:group`, node `E74_Group`). The creation rule
did not use either. It called `mentions/local-agent` without the mention's
kind, so `node-class` fell back to a Person. It wrote the mention's name,
which for a body is the entry element. Linked Art wrote `Person` for every
text creator.

The audit saw none of it. It finds an output faithful when each triple is
explained by an assertion of the record, and the inference's own
assertions count as explanations. A wrong inference explained its own
wrong output.

## Decision

1. The creation rule states an actor as the occurrence's field reads it.
   Its kind is the mention's (a Group for a group or a family, a Person
   for a person). Its name is the floor's `:canon/agent` read from the
   same field (`mentions/full-name`): a body's subordinate units with it.
   Linked Art writes a `Group` for a group or a family.
2. The audit checks the record's inferred actors against its own floor
   (`fidelity/actor-errors`), for every graph target and Linked Art. An
   event's actor (`:crm/P14_carried_out_by` target) is flagged when its
   name is not the floor's name of the agent read in the same field
   (`:actor-name`), or when its class is not the kind that field states,
   or is a Person where the field states no kind (`:actor-class`). Either
   makes the record's verdict `:flagged`, as a misattributed creation does.
3. The check compares the inference with the floor, not with an output.
   With the existing check that every output triple is explained by the
   record, it covers what the output states of its actors.

## Consequences

The bodies the review found are written as groups, with their whole name,
and the ids of ADR 0111 sit on the group. The check stays as a guard. The
tests mutate a correct record (a group stated as a Person named by its
entry element) and require the audit to flag it. Actors whose field states
no kind (a LIDO actor without `lido:type`, ADR 0063) are flagged when they
are made Persons. Their class is decided separately.
