# 0225 — A publication field is read group by group

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0036](./0036-publication-events.md), [ADR 0167](./0167-a-statement-s-agent-and-date-are-of-the-event-it-states.md), [ADR 0192](./0192-dublin-core-and-mods-write-the-statements-from-one-table.md)

## Context

One 260 or 210 may hold several groups of place, name and date:
`[Villars sur Glâne (Suisse)] Alia vox [France] [distrib. Abeille musique] P 2005`.
One F30 took them all: Abeille musique published, in France, in 2005.

## Decision

`events/part-events` says of each part which event it is of, when its own words
say so:

- a name whose transcribed function, set apart from the name, says that it
  distributes (`distrib.`, `diff.`, `distributed by`) is of a distribution, and
  so is its place when no other name shares it. A name that merely holds the
  word (*Association pour la diffusion du patrimoine*), or that publishes too
  (`[éd., distrib.]`), is a publisher;
- a date is of a copyright (`cop.`, `c`, `©`, `P`, `℗`), of a manufacture
  (`impr.`), of a distribution (`distrib.`), or of an event no target names (`DL`,
  `enr.`, `prod.`). A date with an unmarked year too (`1999, cop. 1998`) is the
  publication's.

The graph: the field's F30 keeps what is of it; a distribution is an E7 that
used the Manifestation (P16), a manufacture an F32. A field whose every name
distributes makes no F30. Linked Art: `used_for`, *Publishing* or
*Distributing*. MODS: an `originInfo` of the event, `copyrightDate`, or
`dateOther`. Dublin Core has no qualifier: a date that is no publication's is
not written and is declared, and the coded year (008, 100) is, as the BnF's own
Dublin Core does; distributors stay `dc:publisher`, as there. MARC 21 writes the
field as transcribed: an INTERMARC 260 has no separate events there, and 260
admits them.

### One F30 for co-publishers

Several groups could be several events. But two publishers who
share an edition (`Detroit, Information coordinators ; Warren, Harmonie park
press, 1978-1993`) created one Manifestation once: R24 *created* is, from the
Manifestation, of one F30. The groups are therefore parts of one event unless
their words say otherwise. What is lost is which publisher is at which place;
the transcribed statement, published beside it (ADR 0198), says it.

## Consequences

The id of an F30 does not change. On the corpus 15 F30 in each format, all of a
distributor or a printer, are no longer stated, 39 actors are no longer
publishers, and 223 dates in MODS are no longer `dateIssued`.
