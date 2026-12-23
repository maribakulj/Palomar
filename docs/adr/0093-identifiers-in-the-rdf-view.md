# 0093 — The RDF view writes the record's identifiers on its Manifestation

- Status: Accepted
- Date: 2026-12-23
- Extends: [ADR 0022](./0022-domain-faithful-serialisation.md) (strings in
  the view), [ADR 0092](./0092-a-field-written-through-its-twin.md)

## Context

The RDF view wrote no identifier. Linked Art, Dublin Core, MODS and
MARC 21 write the floor's `:canon/identifier`: the ISBN, ISSN, LCCN, the
024 standard number and the 035 of MARC 21; the record number and ARK of
INTERMARC; a DC `dc:identifier`; a IIIF manifest's id. In RDF they were
lost. The measure of ADR 0091 counted, on 300 records, 600 lost values
of BnF INTERMARC, 894 of LoC MARC 21 and 1,194 of the DNB, beside their native
fields (020, 024).

CIDOC CRM has a place for them: `P1_is_identified_by`, with range E41
Appellation, of which E42 Identifier is a subclass. An identifier
identifies the publication, the LRMoo Manifestation (F3).

## Decision

1. For a record with one Manifestation, the view writes each of its
   `:canon/identifier` values as:
   F3 —P1_is_identified_by→ E42_Identifier —P190_has_symbolic_content→ "v".
   An E42 is a symbolic object (E90), so the string sits on the node
   itself, not on an appellation of it as an entity's title does
   (ADR 0022). The node's IRI is deterministic: a hash of the
   Manifestation's IRI and the value, under `--base-iri` when given.
2. No type is written. The floor does not say which scheme an identifier
   is of: it holds the value, not its field. A type would be a guess.
3. A record with no Manifestation, or with several, gets no identifier
   triple from this rule. Its identifiers stay reported lost, as before.
   A LIDO object's view, which has no F3, is unchanged.
4. The audit expects these triples (`identifier-forms`): an identifier on
   another node is an invention. It counts an identifier present when its
   value is on the Manifestation's node through P1. A native field lifted
   to `:canon/identifier`, such as MARC 21 020 `$a`, is present through
   its twin (ADR 0092).

## Consequences

The record number and the ARK of a BnF record are written as identifiers
of the Manifestation, as Linked Art, DC and MODS already write them. They
identify the record more than the publication (ADR 0091 counts them as
the record's own fields). The view follows the floor, which has one field
for both. Telling them apart is a reading of the source, left to L4 and
beyond.

PROV-O writes the record's assertions as PROV entities, not the view's
triples: it is unchanged.

The CRM re-import (`crm-import`) read any node an entity is identified by
as an appellation, and its string as the entity's title. On this view's
output it would have read the ISBN as a title of the Manifestation. It
now reads a string only through a node typed E41 or F12, or not typed, as
earlier exports wrote it. The E42 triples are reported as unrecovered, so
a round trip through RDF loses the identifiers and says so.
