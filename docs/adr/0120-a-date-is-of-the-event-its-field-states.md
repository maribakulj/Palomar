# 0120 — A date is of the event its field states

- Status: Accepted
- Date: 2026-12-25
- Amended by: [ADR 0181](./0181-a-unimarc-214-says-its-event-by-its-own-indicator.md) (the UNIMARC 214 is read)
- Amends: [ADR 0086](./0086-a-marc21-value-of-another-resource.md) (the 264 `$c` read as the date), [ADR 0036](./0036-publication-events.md) (the Linked Art class of an event)

## Context

A MARC21 264 states one event by its second indicator:

| Second indicator | Event |
|---|---|
| 0 | production |
| 1 | publication |
| 2 | distribution |
| 3 | manufacture |
| 4 | copyright notice |

ADR 0086 stopped reading the date of a copyright notice. Any other 264
`$c` was still read as the floor's `:canon/date`, with nothing to say
which event it dated. Every export then wrote it as a date of
publication:
- MODS wrote a `dateIssued`;
- MARC21 wrote a 260 `$c`;
- Linked Art classified the F30 that the events step makes of a 264 0 as
  a Publishing.

Two LoC records show the error (review I2):
- in00024857810 is an unreleased tape, with a 264 0 `$c 06-Oct-00`;
- 20474316 is a distribution, with a 264 2 `$c [2010]`.

Palomar published both dates as dates of issue. The LoC's MODS writes an
`originInfo` of `eventType` production or distribution, with a
`dateOther` of that type.

In 4 000 LoC records, 19 have a 264 0 with a date and 7 a 264 2 with a
date. The 3 000 DNB records have none.

The audit did not see it. The MODS re-import read a `dateIssued` back as
the same `:canon/date`.

## Decision

1. **The floor keeps the event.** A 264 `$c` of second indicator 0, 2 or
   3 is a `:canon/date` with the event as its `:canon/role` (`:production`,
   `:distribution`, `:manufacture`). A date with no role is a date of
   publication, as before: a 260 `$c`, a 264 1 `$c`. A date's role is the
   event it dates, just as an agent's role is its part.
2. **MODS** writes a dated event as an `originInfo` of that `eventType`,
   with a `dateOther` of that type, as the LoC does. It writes no
   `dateIssued` for it. The MODS reader reads such a `dateOther` back with
   its event (`mods/event-types`).
3. **MARC21** writes the date as the `$c` of a 264 with that second
   indicator. The date of a publication stays in the 260 imprint.
4. **Linked Art** classifies the activity of a production event as
   Production (`aat:300054713`, "production (process)"), not Publishing
   (`events/kinds`). A distribution or a manufacture makes no event (ADR
   0036), as before.
5. **Dublin Core** has no event. It writes a `dc:date`, which says only
   that the date is of the resource, and reports the event lost
   (`export-coverage/date-event-losses`).
6. **The audit now sees it.** The date's role is part of its canonical
   fact. A MODS output that writes the production date as its
   `dateIssued` is no longer faithful.
7. **The oracle** compares the event of each date (`dev/oracle/compare.py`):
   - a date of no stated event is a publication's;
   - a 264 dates the event of its second indicator;
   - a MODS `dateOther` dates its `originInfo`'s `eventType`;
   - a `dateCreated` states no event of the record.

## Consequences

LoC MARC21 against the LoC's MODS (4 000 records):

| | Before this decision | After |
|---|---|---|
| Records with a date of another event published as an issue | 12 | 0 |
| Dates the institution also states as of another event | 13 | 8 |

The second row is counted as `role-missed`. In each of the 8 remaining
cases, the LoC also gives the same year as a `dateIssued`, from the 008
field, which Palomar does not read.

LoC MODS against the LoC's MARC: 2 159 dates agree, against 2 154
before, because a `dateOther` is now read. There is no new disagreement.

Two other formats state an event by their indicator, and neither changes
here:
- **UNIMARC 214:** its `$d` is not read onto the floor.
- **INTERMARC:** its 260 is a publication.
