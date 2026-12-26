# 0128 — A date of no stated event is no publication date

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0120](./0120-a-date-is-of-the-event-its-field-states.md) (a date with no `:canon/role`)

## Context

ADR 0120 gave a date the event its field states: a production, a
distribution or a manufacture. Every other date had no `:canon/role`,
and the exporters wrote it as a publication date: a MODS `dateIssued`, a
MARC 21 260 `$c`. The second review of 2026-12-26 asked that a date
whose event the source does not state never become a publication date.

Which source dates state no event:
- **Dublin Core.** `dc:date` is "associated with an event in the
  lifecycle of the resource" (DCMI), unnamed. HAL's 3 000 records give
  one each.
- **MARC 21 264.** A blank, absent or invalid second indicator says no
  event. The mapping matched every indicator but 0, 2, 3 and 4, so it
  read such a 264 as a publication. None occurs in the corpora: the LoC
  and DNB 264s have indicators 0 to 4.
- **UNIMARC 210.** A second indicator 1 describes a resource not
  published. The 1 668 UNIMARC 210s of the corpora all have a blank one.

`dcterms:created` and MODS `dateCreated` date the creation of the
content, not a publication.

MODS gives one date several ways. In the 1 500 LoC MODS records:
- 823 records give a transcribed `dateIssued` and its machine form
  (`encoding="marc"`) in one `originInfo`, and Palomar read them as two
  dates;
- 318 `originInfo` give the machine form only: 216 a single date, 102 a
  range (`point="start"` and `"end"`, the end sometimes the MARC 9999),
  which Palomar read as two publication dates;
- 21 dates are qualified `questionable`, and the qualifier was dropped;
- a `dateIssued` under an `originInfo` of `eventType` production was
  read as a publication.

## Decision

1. **Two more roles of a date.**
   - `:unspecified`: a date of no stated event. It is given to:
     - `dc:date` and `dcterms:date`;
     - a MARC 21 264 of no valid second indicator
       (`:map/marc21-unspecified-date-264`);
     - a UNIMARC 210 of second indicator 1. Its date makes no publication
       event (`events/field-kind`);
     - a MODS `dateIssued` of an `originInfo` whose event the floor has no
       role for;
     - a MODS `dateOther` of no event and no type.
   - `:creation`: `dcterms:created` and MODS `dateCreated`.
   - A 264 of second indicator 1, a 260, `dcterms:issued` and a MODS
     `dateIssued` of a publication or of no event stay publication dates,
     of no role.
2. **MODS dates.**
   - A `dateIssued` is of its `originInfo`'s event.
   - A machine form beside a transcription is that date's machine form,
     not a second date.
   - A machine form alone is the date, and a range is one value: `start-end`,
     or `start-` when the end is 9999. A 9999 alone dates nothing.
   - A machine form alone that the institution qualifies (approximate,
     inferred, questionable) is no firm date. It is not read, and its loss
     is declared on `:mods/date-issued`.
3. **What the exporters write.**
   - MODS writes a date of no stated event as a `dateOther` of no type and
     a creation date as a `dateCreated`, never as a `dateIssued`.
   - MARC 21 has no field that holds them without saying which event they
     are of. They are not written, and each is an `:export :dropped` loss
     (`marc21-export/unwritten-dates`).
   - Dublin Core writes every date as a `dc:date`. For a date of a stated
     event, a publication included, the event is a declared
     `:under-specified` loss (`export-coverage/date-event-losses`).
4. **The oracle** reads each date in the event the institution's form
   states. Elsewhere it states none (`UNSTATED`). It does not assume a
   publication: a MARC 008 date, a `dc:date`, a museum's event time. A
   role Palomar gives where the institution states none is
   `role-unconfirmed`, not an agreement. The oracle's MODS reader reads the
   machine form as the MODS rule above says, as a form of the institution's
   own date.

## Consequences

- A HAL record converted to MARC 21 has no date: it is reported lost,
  where the conversion used to write a 260 `$c` that HAL does not state.
- In MODS, a Dublin Core date is a `dateOther`, not a `dateIssued`.
- 823 LoC MODS records give one date where Palomar wrote two. Ranges are
  one value, and no 9999 is written as a date.
- Tests: `palomar.date-nature-test` (every case above);
  `palomar.plugins.mods-test/book-maps-the-nested-core-onto-the-floor`;
  `palomar.event-dates-test`.
