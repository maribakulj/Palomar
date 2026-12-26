# 0130 — An agent of no stated role is no creator

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md) (who created what), [ADR 0082](./0082-the-audit-s-blind-spots.md) (a MODS name of no creator role)

## Context

The floor gives an agent the role its field states: a creator, a
contributor, a publisher. A MODS name whose role term does not say
creator has none (ADR 0082). Examples are an editor named by a text term,
or a name with no term.

Two functions read such an agent as a creator "when the source did not
say", as long as no agent of the record was a creator:
- `agents/creators` keys the LRMoo Work, chooses the MARC 21 main entry
  and gives the conformance check its creators;
- `agents/authors` names the creators of the text in Linked Art and the
  authors the audit accepts.

The review of 2026-12-26 found that a MODS editor became the creator of
the text in Linked Art (`created_by.carried_out_by`). The audit found
that output faithful, because it read the same fallback. The creation
step, which reads the responsibility each mention attests, made no such
creation, and the CRM view disagreed with Linked Art.

## Decision

1. An agent of no stated role is no creator. `agents/creators` gives the
   agents of role `:creator` only, and `agents/authors` the agents that
   `agents/author?` makes authors only. A record with no stated creator
   has none, and has no LRMoo Work keyed by a creator.
2. The MARC 21 main entry is a stated creator. An agent of no role is an
   added entry.
3. The audit reads the same rule, so a Linked Art output that makes such an
   agent a creator is flagged (`fidelity/misattributed`).

## Consequences

- A MODS record whose names have no creator role term gives no creator to
  Linked Art. That loses no stated fact: the name stays on the floor, and
  in every target that writes names.
- A LoC MODS name marked `usage="primary"`, with no role term, is no
  creator either. Reading `usage` as a role is a coverage improvement,
  left for after V1 (lot L4).
- Tests: `palomar.roleless-agents-test`; the fixtures of
  `palomar.conformance-test` and `palomar.plugins.lrmoo.linked-art-test`
  now state their creator.
- The integration fixtures that key a Work by a MODS or Dublin Core
  creator now state the creator's role
  (`marc-family-convergence-integration-test`,
  `multi-spoke-convergence-integration-test`,
  `universal-pivot-integration-test`).
