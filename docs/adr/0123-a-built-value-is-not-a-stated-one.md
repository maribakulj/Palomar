# 0123 — A built value is not a stated one, and a heading is typed whole

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md) (decisions 3 and 8:
  the class of a subject's node)

## Context

The independent review found two values that the graph targets state
but that no source states.

1. **I10, a built identifier.** The WEMI view names an INTERMARC
   record's Manifestation by an IRI it builds from the record's ARK:
   `http://data.bnf.fr/` followed by the ARK. Linked Art also wrote that
   IRI as an `Identifier` of the text, a System-Assigned Number. No source
   states that value. The record states its ARK, in 003, as the catalogue
   gives it (`http://catalogue.bnf.fr/ark:/12148/cb…`), and Linked Art
   writes that one too. Written as an identifier, the built value reads
   as an identifier the BnF assigned.
2. **I9, a heading typed by its entry element.** A subject heading with
   subdivisions was typed by the kind of its first element. For example,
   "Scotland -- History -- Sources -- Bibliography" was typed as an
   `E53_Place`, and as a Linked Art `Place`. The review counted 640 such
   nodes in the LoC N-Triples, in 412 of 2 000 records. The heading names a concept: an
   aspect of the history of a place, not the place. Typed as the place,
   its node says that the text is about a place whose name is the whole
   chain. A person's heading with a subdivision ("Hussein, Saddam,
   1937-2006 -- Songs and music") was a Linked Art `Person` in the same
   way.

## Decision

1. Linked Art does not write a node's IRI as an `Identifier`. The IRI
   stays the node's `id`. The identifiers that a record states
   (`:canon/identifier`, among them an INTERMARC 003 ARK) are written as
   before.
2. The node of a subject heading with subdivisions is a concept:
   - in the WEMI view, an `E55_Type` (`subjects/node-class`);
   - in Linked Art, a reference of type `Type`.

   This holds whatever its entry element names. A heading with no
   subdivision keeps the class of its kind (ADR 0075): an `E53_Place`
   for a place.
3. The kind of the entry element is then not written. Each graph target
   reports it lost (`:canon/subject-kind`), through the subject's
   read-back. MARC21 and MODS keep it, since the field (651) or the
   element (`geographic`) says it.

## Consequences

- No graph target states a value as an identifier that the source does
  not state.
- Subdivided headings are no longer places, persons or periods in the
  graph targets. The headings that change class, measured on the
  corpora:

  | corpus | headings | records | places | persons | bodies | other |
  |---|---|---|---|---|---|---|
  | LoC MARC21 (4 000 records) | 899 | 581 | 678 | 116 | 82 | 23 |
  | BnF INTERMARC (6 013 records) | 1 162 | 819 | 960 | 134 | 22 | 46 |
  | LoC MODS (1 500 records) | 706 | 423 | 607 | 35 | 43 | 21 |
  | DNB MARC21 (3 000 records) | 0 | 0 | | | | |

  In N-Triples a person's or a body's heading was already an
  `E1_CRM_Entity`, which says no kind; it now says it is a concept. In
  Linked Art it was a `Person` or a `Group`.
- **Not done here.** The concept is not linked to the entry element's
  place, person or period. That link would need a node for the entry
  element of its own, with its own authority id, which the heading's id
  does not give.
