# 0152 — An identifier is of the kind its source states

- Status: Accepted
- Date: 2026-12-30

## Context

The Linked Art export classified every identifier of a text as a record
identifier (AAT 300435704, "System-Assigned Number"), whatever its source
field: an ISBN, an ISSN, an LCCN, a DC identifier of no stated kind. In the
AAT a record identifier is a kind of identification number, a sibling of
the ISBN, not its genus: an ISBN so classified is classified wrongly. The
final independent review raised it (B2); the plan arbitrated it a false
output.

## Decision

An identifier is classified by the kind the field it was read from states,
and by nothing else:

- MARC 21 `020` an ISBN (AAT 300417443), `022` an ISSN (300417430), `035`
  (a system control number, a record's number in a system) a record
  identifier;
- UNIMARC `010` an ISBN, `011` an ISSN, `001` and `003` record identifiers;
- INTERMARC `001` and `003` record identifiers;
- MODS `identifier/@type` `isbn` an ISBN, `issn` an ISSN.

Any other identifier (an LCCN, a 024 of any type, a MODS identifier of
another or no type, a DC identifier, a IIIF or EAD identifier) is written
with no classification: Linked Art does not require one, and a kind the
source does not state would be a guess. An identifier that two fields of
different kinds give is not classified. The MODS reader keeps an
identifier's `@type` on its fragment's locator, as a subject keeps its
own. A LIDO inventory number stays an accession number.

## Consequences

Most identifiers of a DC or MODS record have no classification in Linked
Art. More kinds (ISMN, EAN, a 024's first indicator, the LCCN if the AAT
gains a term for it) are coverage, after V1.
