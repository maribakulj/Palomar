# 0086 — A MARC 21 value of another resource is not the record's

- Status: Accepted
- Date: 2026-12-23
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E1, E2), [ADR 0036](./0036-publication-events.md) (`:mapping/where`)

## Context

The V4 cross-check ran the Library of Congress's own stylesheets
(MARC21slim2MODS3-7, MARC21slim2OAIDC) on the 2,000 records of the LoC
corpus and compared their output, value by value, with Palomar's
(`dev/campaign/loc_crosswalk.py`). Most disagreements are values one side
writes and the other does not (losses), or one value written under another
element. Three were errors: Palomar read as the record's a value the LoC's
stylesheet reads as another resource's.

- **264 of second indicator 4** is a copyright notice (`©2021`). Palomar read
  its `$c` as the resource's date, next to the publication date of the 264
  of indicator 1, and wrote it as a MODS `dateIssued` and a DC `date`; the
  LoC writes it as `copyrightDate`. 186 fields in the LoC corpus, 16 in the
  DNB's.
- **856 of second indicator 2** links a related resource: a publisher's
  description, a contributor's biography, a review, and at the DNB a
  "Inhaltstext" or "Inhaltsverzeichnis". Palomar read it as the record's
  digital object, written as its MODS `location/url`, its DC identifier, its
  Linked Art digital object; the LoC writes it under `relatedItem`. 170
  fields in the LoC corpus, 3,809 in the DNB's.
- **700 or 710 with a `$t`** is a name/title entry: it names a work. Of
  second indicator 2 (analytical) the resource contains the work; of any
  other, the work is related (the subject of a guide, a series of calendars
  the record describes). Palomar read the name as a contributor of the
  resource in every case; the LoC writes it within the `relatedItem` of the
  work. 83 fields of indicator other than 2 in the LoC corpus, none in the
  DNB's.

## Decision

1. A 264 `$c` is read as `:canon/date` unless the field's second indicator is
   4. A production, distribution or manufacture date stays read: it is a date
   of the resource, and the LoC writes a distribution's or a manufacture's as
   it writes a publication's.
2. An 856 `$u` is read as `:canon/digital-object` unless the field's second
   indicator is 2.
3. A 700 or 710 `$a` is read as a contributor when the field has no `$t`, or
   has one and second indicator 2: the author of a work the resource contains
   contributed to it.
4. A value left unread by these restrictions is reported as any unmapped
   value is. The MARC XML reader records a field's `$t` in its fragment's
   locator (`:titled "t"`) so a mapping can be restricted by it.

## Consequences

The copyright year, the related links and the related works' authors are no
longer written as the record's; each is reported lost. A record whose only 264
is a copyright notice has no date. The analytical entries keep their names as
contributors, where the LoC writes them within a constituent `relatedItem`:
that is a choice of granularity, not of fact.

Not decided here: a 264 of second indicator 0 dates a production, which
Palomar writes as a MODS `dateIssued` where the LoC writes a `dateOther`
(20 fields in the LoC corpus). The canonical date carries no event, so the
distinction waits for the losses' lot.
