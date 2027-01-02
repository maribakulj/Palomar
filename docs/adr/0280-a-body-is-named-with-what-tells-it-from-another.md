# 0280 — A body is named with what tells it from another

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0101](./0101-a-corporate-name-is-read-with-its-subordinate-units.md), [ADR 0159](./0159-a-name-s-form-is-written-only-where-it-is-established.md),
  [ADR 0248](./0248-the-form-of-a-name-is-read-from-its-heading.md), [ADR 0270](./0270-an-agent-has-its-dates-its-function-and-its-number.md)

## Context

A heading of the BnF's authority file says which body it names: `Geological
survey $c Etats-Unis`, `Conseil d'État $q 13..-1791`, `Colloque
d'océanographie $i 13 $d 2008 $l Marseille, France`. Only `$a` and `$b` were
read, so that every target named the Geological Survey of no country, and every
session of a congress alike. An agent of one copy was named by its entry element
(`Louis (1638-1715)`). A UNIMARC 703, 713 or 723 was taken for the
provenance of a copy whatever its function, a scenarist's included. And 24 bodies
of the acceptance records that have an authority record were a 720, the field of a
name that has none, for want of a rule that reads the form of their headings.

## Decision

- **Name.** A body's name is its entry element, its units after full stops, and
  what qualifies each of them in one pair of parentheses after it: INTERMARC
  `$c $q $i $d $l`, UNIMARC `$c $d $f $e`. A parenthesis the source opens and
  does not close is not kept.
- **Meeting.** An INTERMARC or a UNIMARC body with the number of a meeting, or its
  date and its place, is one: MARC 21 111 or 711, `$n (13 : $d 2008 : $c
  Marseille, France)`, and a MODS name of type `conference`.
- **MARC 21.** A qualifier is in the `$a` or the `$b` of what it qualifies.
- **Form.** A word that names a body (`:body-words`), or an acronym that a country
  qualifies, makes an entry under its own name (2). A region, a department or a
  town with a unit, a name of a French town that says where it is
  (`Villiers-sur-Marne`), or a unit that only those have (`Cambrai. Atelier
  monétaire`) makes an entry under a jurisdiction (1). The lists are in
  `vocab/iso/name-forms.edn`.
- **720.** A name of no established form (`Livourne (Italie)`, `Lanoux, Claude`) stays
  a 720, which MARC 21 has also for a name "not formulated according to cataloging
  rules". It keeps its number: `$0` and `$1` are defined in 720 since 2023.
- **Copies.** An agent of one copy is named whole, its numeral and its titles too
  (`Ancien possesseur : Louis XIV, roi de France (1638-1715)`).
- **Provenance fields.** A UNIMARC 703, 713 or 723 is a copy's when one of its
  functions is a copy's (110, 120, 320, 390, 753), or none says what it did (570, or
  no `$4`). Under any other function it is a contributor.

## Consequences

- The name of a qualified body changes in every target, and with it the nodes
  minted from it in the graph.
- A MARC 21 source's 111 or 711 is read as before (ADR 0164): its number, its date
  and its place are no part of the name on the floor.
- The audit reads the form of a name and the parts of a meeting by rules of its own.
