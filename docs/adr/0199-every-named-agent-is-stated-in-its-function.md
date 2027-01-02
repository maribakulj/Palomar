# 0199 — Every named agent is stated, in its function

- Status: Accepted (partially superseded by [ADR 0241](./0241-a-trade-mark-is-no-agent.md))
- Date: 2026-12-31
- Amends: [ADR 0069](./0069-the-creator-is-the-actor-of-a-creation.md), [ADR 0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md)

## Context

An added entry reached the RDF view or Linked Art only when it was an author,
a translator or a publisher. The other names, and every function, were
declared lost.

## Decision

`palomar.plugins.contributions` states each occurrence of an agent by the
relation that claims no more than its function says
(`vocab/functions.edn`, read by the content the record says it has,
`palomar.plugins.content`):

- a function of making content of that kind (the preface writer of a text, the
  performer of a recording, the engraver of an image) is a part of the
  creation of the Expression: `F28 —P9_consists_of→ E7 —P14→` the agent,
  `E7 —P2→` the function. What an editor did is not the creation of the whole;
- a publisher's is a part of the publication (F30), a distributor's an
  activity that used the Manifestation, a printer's an `F32`;
- any other, or none, is `E13 Attribute Assignment —P140→` the Manifestation,
  `—P141→` the agent, `—P177→` the function: the record relates the agent to
  the resource, and the graph says exactly that. So are a presumed or alleged
  author, the author of the work adapted, a dedicatee and a name with no code.

CRM and LRMoo have no property "contributed to": P14 states that the agent
carried out the event, which a dedicatee did not. E13 is the class the CRM
gives for a relation somebody asserts.

A function of a copy (INTERMARC 4010–4990, 703: a former owner, a binder) is
none of the resource's: the record describes no Item, and the agent is lost,
and declared.

The dates a heading gives a person are a text that refers to the person, as
written. A birth and a death (P98i, P100i) are stated only for a single year
the heading gives for certain; "19..-1990?" makes neither.

Linked Art writes the same: a part of `created_by`, or an
`attributed_by` whose `assigned_property` is the function's type. Its actors
are references, so they carry no dates and no authority number; both are
declared.

## Consequences

Ids of existing agents and creations are unchanged; the E7, E13, F32, E67,
E69 and E33 above are new.
