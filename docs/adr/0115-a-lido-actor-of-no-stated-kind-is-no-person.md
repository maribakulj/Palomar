# 0115 — A LIDO actor of no stated kind is no person

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0052](./0052-museum-objects-from-lido.md), [ADR 0053](./0053-marc21-for-museum-objects.md)
- Applies: [ADR 0113](./0113-an-inferred-actor-is-stated-as-its-field-reads-it.md)

## Context

LIDO says what kind an actor is in `actor/@lido:type`: a person, a
corporation, a family, a group of persons. The vocabulary that gave a LIDO
actor its CIDOC CRM class (`lido/actor-classes`) made a group of the group
types and a Person of everything else. Three kinds of value were therefore
made Persons:

- `institution`: at YCBA, the museum itself, 300 actors in the V8 corpus;
- the TMS term `constituent`, which covers persons and institutions;
- no type at all: all 3,754 actors of the museum-digital corpus, and 1,142
  of its represented actors.

museum-digital's actor index holds persons and institutions together, and
the life dates every one of these actors carries do not tell them apart.
LIDO gives no default. Each of these Persons was a statement the source
does not make. The Linked Art export wrote them as `Person`, and the MARC21
object export as a personal name (100, 700, 600).

## Decision

1. `lido/actor-classes` maps `person` (and `individual`) to `E21_Person`.
   It maps the group types to `E74_Group`, now with `institution`,
   `organisation` and `corporate_body`. Any other type, or none, maps to
   `E39_Actor`: an actor, with no claim of which kind. The graph targets
   write that class.
2. Linked Art states an actor only as a `Person` or a `Group`. It writes no
   actor of no stated kind: neither a production's actor nor a represented
   one. It reports the actor (`:lido/actor`, `:lido/subject-person`) as an
   `:inexpressible` loss, and a creator also as its `:canon/agent`.
3. The MARC21 object export writes such an actor as a 720 (uncontrolled
   name) with a blank first indicator, which states no kind. It is never
   a main entry. A represented one becomes a 653 with a blank second
   indicator. Neither field takes life dates or an authority id, and those
   are reported lost.
4. The audit's actor check (ADR 0113) reads a LIDO actor by its name. It
   flags a Person or a Group that no actor of that name is typed as.

## Consequences

museum-digital's and YCBA's untyped actors leave the Linked Art output and
are reported, so Linked Art retention falls for these corpora. That is
the price of not stating what the source does not say. An institution that
types its actors gets them written. This decision does not infer a kind
from the authority an actor's id points to (a GND or ULAN record says
which). A later ADR may.
