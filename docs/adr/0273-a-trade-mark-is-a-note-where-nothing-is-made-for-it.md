# 0273 — A trade mark is a note where a format has nothing for it

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0241](./0241-a-trade-mark-is-no-agent.md)

## Context

ADR 0241 made a trade mark (INTERMARC 723, UNIMARC 716) a text about the resource:
a typed note in MODS, a typed text in RDF and Linked Art. Dublin Core and MARC 21 lost it,
unless it was also the label of a publisher's number. Neither has an element for a mark.

## Decision

Dublin Core writes a `dc:description` and MARC 21 a 500, both in words: `Marque :
Thomson TO7 (1982-1984)`. A mark is still no agent, no publisher and no subject.

## Consequences

The BnF's own Dublin Core does not have it. The authority number of the mark is
declared lost in both.
