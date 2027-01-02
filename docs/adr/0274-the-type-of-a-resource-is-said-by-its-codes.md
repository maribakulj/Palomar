# 0274 — The type of a resource is said by its codes too

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0200](./0200-linked-art-types-a-document-by-what-it-holds.md)

## Context

The contents of a resource are coded (INTERMARC 051, UNIMARC 181, the type of
record of the leader). MODS and RDF said them only by the designation of the medium in
the title field (`Texte imprimé`), which 70 INTERMARC and 32 UNIMARC records of the
corpus do not have.

## Decision

1. MODS writes a `typeOfResource` for each content the record codes, from its
   own list. A performance has none: MODS has no value for an event.
2. In RDF, and so in Linked Art, the resource has the name of its content as a type
   (P2) when no designation says what it is. The names are MODS's.
3. Dublin Core has the same names in `dc:type`, under the same condition.
4. The audit compares the element with the codes of the record, both ways.

## Consequences

A MODS record of a MARC 21 source has the element too.
