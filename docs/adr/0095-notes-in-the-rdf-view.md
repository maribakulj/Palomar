# 0095 — The RDF view writes the record's notes on its Manifestation

- Status: Accepted
- Date: 2026-12-23
- Extends: [ADR 0093](./0093-identifiers-in-the-rdf-view.md)

## Context

The RDF view wrote no note. Linked Art, DC, MODS and MARC 21 write the
floor's `:canon/note`: a MARC 21 5XX, a UNIMARC 3XX, a MODS abstract,
table of contents or note, a DC description. In RDF they were lost. On
300 records, the measure of ADR 0091 counted 925 lost values of BnF
UNIMARC, 717 of LoC MODS and 303 of LoC MARC 21.

CIDOC CRM has `P3_has_note`, with domain E1 (any entity) and a literal
range. A note describes the publication the record describes, which is
the LRMoo Manifestation.

## Decision

1. For a record with one Manifestation, the view writes each of its
   notes as `F3 —P3_has_note→ "text"`. A note is a string `:canon/note`
   either on the record or on a fragment the record points at through
   `:canon/note` (a MODS or DC note: `record-note?`).
2. The note's kind (`:canon/note-kind`: contents, abstract, credits), its
   label and its language are not written. CRM has no property for an
   abstract or a table of contents that the floor's kinds could name
   without a guess. These stay reported as lost.
3. A record with no Manifestation, or with several, gets no note triple.
   Its notes stay reported lost, as before.
4. The audit expects these triples (`note-forms`), so a note on another
   node is an invention. It counts a note present only as that exact
   triple.

## Consequences

The CRM re-import does not read a P3 note. It reports the triple as
unrecovered, so a round trip through RDF loses the notes and says so. The
re-import reads a P3 only as the twin of an R33 title of the same node, as
earlier exports wrote one, and a note equal to no such title is read as
nothing.
