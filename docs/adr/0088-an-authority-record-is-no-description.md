# 0088 — A MARC authority record is not a bibliographic description

- Status: Accepted
- Date: 2026-12-23
- Amends: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (decision 1, the perimeter)
- Applies: ADR 0079 (E2, E3; decision 3, safety before loss)

## Context

The V3 mutation campaign missed a MODS operator on 8 of the BnF's INTERMARC
authority records: a title written as an alternative title went unflagged.
The output it mutated was the error: the record of the firm "CF Martin &
co" was written as a MODS description with two subjects. One was its
biographical note ("Entreprise de lutherie (guitares) fondée à New York…",
INTERMARC authority 600), as a personal name. The other was its postal
address ("510 Sycamore Street, PO Box 329, Nazareth…", 605), as a title.

An INTERMARC or UNIMARC authority record went through the bibliographic
pipeline: the bibliographic mapping, the subject step and the WEMI
projection. The fields of an authority format do not mean what the same
tags mean in a bibliographic record. In an INTERMARC authority, 600 is a
note, 605 an address, 606 a web site and 610 a source. The record of a
person, Martín Martín, Víctor, became a resource created by that person,
about "Docteur en géographie" and about the book cited as the source of the
heading. Every record target wrote it so, and the graph targets wrote the
authority as an `F3_Manifestation`. On the first page of the corpus (50
records), 44 headings were written as creators and 113 notes, addresses and
sources as subjects.

The audit found these outputs faithful, because it compares an output with
the floor, and the floor itself was misread. ADR 0079 had put "INTERMARC
(bibliographic and authority records)" in the perimeter on the strength of
those verdicts.

## Decision

1. An INTERMARC or UNIMARC authority record (`type="Authority"` in a BnF
   MARCXChange) is of resource type `:marc-authority` (`convert/
   resource-type`).
2. Its floor is not projected. No subject is read from its fields, no
   edition, work or creation is derived, and no event either
   (`convert/authority-kinds`).
3. No bibliographic target writes it. MARC21, MODS, Dublin Core, Linked Art
   and IIIF refuse it, as they refuse an EAC-CPF record, and so does the
   MARC21 authority target, whose profile is EAC-CPF's. A graph target
   states nothing of it as a description, and reports what it does not
   write.
4. The V1 perimeter covers INTERMARC and UNIMARC **bibliographic** records.
   Authority records are still read as reconciliation pools (ADR 0038) and
   as mentions (`palomar.mentions`). Their conversion is a loss, reported,
   until an authority profile is decided, after the V1.

## Consequences

The BnF authority corpus no longer gives any record target output: what it
gave was wrong. The heading's reading (ADR 0080, a repeated 100 states no
name) is unchanged; it serves the mentions and the pools. A mixed file is
refused by a record target, as a mix of archival units and descriptions is.
