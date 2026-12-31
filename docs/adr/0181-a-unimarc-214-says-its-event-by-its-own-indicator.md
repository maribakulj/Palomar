# 0181 — A UNIMARC 214 says its event by its own indicator

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0036](./0036-publication-events.md) (the values of a UNIMARC 214), [ADR 0120](./0120-a-date-is-of-the-event-its-field-states.md) (UNIMARC 214, left unread)

## Context

The events step read a UNIMARC 214 and the mapping did not: the graph had
an event with its date, Dublin Core, MODS and MARC 21 no date, a declared
loss.

The event it read was wrong. ADR 0036 gave the 214 the second indicators
of a MARC 21 264, 0 production and 1 publication. In UNIMARC they are the
other way round (BnF, *UNIMARC (B)*, October 2023, zone 214): 0
publication, 1 production, 2 distribution, 3 manufacture, 4 copyright or
protection date. The BnF's records agree: in the fixtures, `214 #0` names
Lettres modernes Minard, `214 #3` the printer Corlet, `214 #1` dates a
manuscript. So Linked Art typed the publication a Production, and the
production of a manuscript a Publishing.

## Decision

1. `events/field-events` holds the UNIMARC 214's own values.
2. The mappings of the 214 `$d` are made from that table
   (`unimarc/date-214-mappings`): the date of a publication has no role,
   that of a production, a distribution or a manufacture has the event as
   its role, that of an indicator that states none is `:unspecified` (ADR
   0128). A copyright notice's is no date of the resource (ADR 0086).
3. A manuscript's 214 is read by its indicator, as a MARC 21 264 is (ADR
   0137): the field states its event, whatever the type of record.
4. The 214 `$c` stays off the floor, as the 210 `$c` does: a publisher of
   a UNIMARC record is written by the graph targets and declared lost by
   the others.

## Consequences

A record described with a 214, the BnF's field since 2020, has its date
in every target. In the three UNIMARC fixtures, 6 of 148 records have a
214; the V4 campaign counted 576 fields.

`palomar.plugins.unimarc-214-test/the-floor-and-the-graph-read-one-event`
converts every field of `events/field-events` under every indicator, in
the three MARC families, and fails when the event the graph makes is not
the one the floor's date is of.
