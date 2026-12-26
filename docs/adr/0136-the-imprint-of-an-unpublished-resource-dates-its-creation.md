# 0136 — The imprint of an unpublished resource dates its creation

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0128](./0128-a-date-of-no-stated-event-is-no-publication-date.md) (a date of no stated event), [ADR 0120](./0120-a-date-is-of-the-event-its-field-states.md) (the event of a date)

## Context

Palomar read every MARC 21 260 as an imprint: its `$c` the date of a
publication, its `$b` the publisher, and the field a publication event.
MARC 21 types some resources as unpublished in Leader/06:
- `d`, manuscript music;
- `f`, manuscript cartographic material;
- `p`, mixed materials, an archival collection;
- `t`, manuscript language material.

For these, the 260 records the production, and its `$c` the date of creation.
The Library of Congress's own MODS conversion writes that date as
`dateCreated`.

The V10 oracle reads the event of each date. It found eight LoC manuscript
scores whose 260 `$c` Palomar gave as a publication date, while the LoC gives
it as the date of creation: false information, which no earlier campaign
compared.

## Decision

1. The MARC 21 reader marks each field of a record of Leader/06 `d`, `f`,
   `p` or `t` as of an unpublished resource (`:unpublished`, on its
   fragment's locator).
2. Of such a record:
   - the 260 `$c` is a `:canon/date` of role `:creation`;
   - the 260 `$b` is no publisher: like the `$b` of a 264 of second
     indicator 0, it is not projected to the floor, and its loss is reported;
   - the 260 makes a production event (`:production`): Linked Art classifies
     its activity Production.
3. MARC 21 writes a date of creation as the 260 `$c` of a record of one of
   these types, and only there. Elsewhere it stays unwritten and reported
   (ADR 0128).
4. A 264 says its event by its second indicator, whatever the type of
   record (ADR 0120).

## Consequences

- MODS writes such a date as `dateCreated`, as the LoC does. Dublin Core
  writes a `dc:date` and reports its event lost.
- The oracle reads a LoC 260 of these types as the creation's, from the
  MARC 21 definition, not from Palomar (`dev/oracle/compare.py`).
- UNIMARC states an unpublished resource by the 210 second indicator 1
  (ADR 0128). INTERMARC has no manuscript type in the records read.
- Tests: `palomar.unpublished-imprint-test`.
