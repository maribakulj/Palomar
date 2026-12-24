# 0111 — An agent's authority and ids in the RDF view

- Status: Accepted
- Date: 2026-12-24
- Extends: [ADR 0110](./0110-an-agent-s-authority-and-id.md) (an agent's
  authority record and identifier on the floor),
  [ADR 0108](./0108-a-subject-s-id-in-the-rdf-view.md) (a subject's id
  as an E42)

## Context

Since ADR 0110, the floor keeps an agent's authority record
(`:canon/agent-authority`) and identifiers (`:canon/agent-id`). The RDF
views (N-Triples, Turtle, JSON-LD, pure CRM) wrote neither, and reported
them lost.

The view writes an agent as the actor of an event: the creation of a Work
or an Expression (ADR 0069), the production of a Manifestation (ADR
0036). The actor is a node of its own, which the creation step states,
with its name. The canonical fragment of the agent and the actor node are
two statements read from one source field.

## Decision

1. An actor node is the agent's when its name was read from the same
   source field as the fragment's `:canon/agent`: the same evidence
   fragment, or the same selector (`agent-ids/actor-nodes`). Both of the
   actor's claims must be in force. A proposed actor, such as a presumed
   author (ADR 0072), is written in a dataset's proposals graph. Its ids
   are facts. Writing them about a proposal would put them in neither
   graph, so they are reported lost.
2. On each such node, the view writes each of the agent's authorities and
   ids as an identifier, as it writes a subject's id that is no IRI (ADR
   0108):

       actor —P1_is_identified_by→ E42_Identifier
             —P190_has_symbolic_content→ "(DE-588)118554727"

   An authority record number, such as a BnF or GND record number, is what
   CIDOC CRM calls an E42: a code an organisation assigns to identify the
   entity. A URI is written as such a code too. The view does not make it
   the node's IRI: the actor is Palomar's local agent (ADR 0063), and
   saying it is the authority's entity is a reconciliation the source did
   not make. The view does not say which of the two kinds (authority or
   agent id) an identifier is.
3. An agent the view writes no actor for keeps its identifiers reported,
   with the agent: a contributor, or a MODS name (MODS has no creation
   step).
4. The audit reads an actor's name from its appellations only, not from an
   E42 (`creation-actor-names`, `creation-actors`). Otherwise an id would
   read as a second name, and a creation as misattributed. An agent's
   authority or id is present when its actor's E42 says it
   (`agent-id-forms`).

## Consequences

- An INTERMARC, UNIMARC or MARC 21 creator's authority link reaches RDF.
- Linked Art still does not write them. It would need the actor's
  `equivalent` for a URI, and has no place for a record number.
