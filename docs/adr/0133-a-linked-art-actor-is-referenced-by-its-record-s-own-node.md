# 0133 — A Linked Art actor is referenced by its record's own node

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0041](./0041-resemblance-identity-shared-node.md) (an occurrence's local agent), [ADR 0118](./0118-a-name-of-no-stated-kind-is-no-person.md) (a name of no stated kind)

## Context

The Linked Art export wrote a creator the source does not identify as a
`Person` or a `Group` with a label and no `id`. The Linked Art schema requires
an `id` on every actor reference (`PersonRef`, `GroupRef`). The V9 campaign
counted these failures by the hundred: on development pages, 192 Persons and
44 Groups for the LoC, 433 actors for the DNB and 163 for the BnF UNIMARC.

Every occurrence of an agent already has a local agent (ADR 0041), minted from
the record's id and what the occurrence states. That node is stable from one
run to the next and is the record's own. It names no authority and claims no
identity beyond the record. Two records' actors of one name have two nodes,
because one name is no identity. The export already used this node for a
name that two occurrences of one record give.

The review of 2026-12-26 asked that the residual actor-reference failures be
corrected with stable local IRIs, where the model allows them. Such IRIs must
never be mistaken for authority identifiers.

## Decision

1. A Linked Art creator the source does not identify gets, as its `id`, the
   IRI of its occurrence's local agent (`urn:palomar:ent:…`).
   - Its type is the kind the occurrences state.
   - A name of no stated kind stays a statement of the Creation (ADR 0118).
2. A creator the source identifies keeps the authority's id. So does one
   that an accepted identity claim identifies (`agents/identified`).
3. A local IRI is never an authority id.
   - It is in Palomar's own namespace.
   - It is the record's alone.
   - An authority the source only points to, a MODS `valueURI` (ADR 0110),
     is not made the actor's id.
4. An occurrence of no stated responsibility gives no creator's local agent.
   This makes the export's choice of creators consistent with ADR 0130.

## Consequences

- No `created_by` actor reference lacks an `id`. The schema errors that
  remain are those of the objects Linked Art does not model as Palomar does:
  the Work as a `PropositionalObject` under `part_of`.
- An actor's `id` is no identity claim. A consumer that merges Linked Art
  documents by actor `id` merges no two records' actors unless an authority
  or an accepted claim identifies them.
- A creator of a record re-converted keeps its id: the key is the record's
  own, whatever other records the batch holds.
- Tests: `linked-art-actor-ids-test`; the schema check
  `an-unidentified-creator-is-a-valid-actor-reference`.
