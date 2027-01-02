# 0271 — A made thing is no Manifestation

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0200](./0200-linked-art-types-a-document-by-what-it-holds.md), [ADR 0243](./0243-every-linked-art-document-validates.md)

## Context

A prop, a costume, a model or a medal (INTERMARC leader `o` or `p`, 051 `tdf`; 69
records) was an F3 Manifestation embodying an F2, and a Linked Art
`PropositionalObject`: an abstract thing. LRMoo's F3 is the product of a
publication that carries an F2; CIDOC CRM's E22 is a physical object that people
made.

## Decision

1. **The record describes an E22 Human-Made Object**, `HumanMadeObject` in Linked
   Art, when its type of record is one for objects, its content is a
   three-dimensional form, alone or, when the record calls it an "Objet", with the images
   and the text it bears (a painted fan), and it has no number of an edition
   (`content/object?`). It has no F1, F2, F3, F28 or F30.
2. **What the record says is said of that node**: its titles and identifiers,
   its statements (physical, imprint, responsibility), its country and coded date
   as statements, its agents each by function (E13 with P177; Linked Art
   `attributed_by`).
   The imprint is a "Production Statement": a medal of `[Paris], [1953]` was
   made, and no one says that it was published.
3. **Nobody is said to have made it** beyond the function the source gives: a
   dessinateur of a costume did not produce it, so there is no E12 with an actor.
4. **A form is its type** (P2), and a subject a text applied to it, "Subject Heading",
   that refers to the concept (P67): CIDOC CRM says of no E22 that it is about
   something. Linked Art has the relation by an `AttributeAssignment` of `about`, as
   ADR 0243 does where a schema has no such property.
5. A game or a doll with a publisher's number or an EAN stays a Manifestation: it
   has many copies.

## Consequences

The language code of such a record is declared in RDF and Linked Art: an E22 has no
language. The identifiers of these nodes change.
