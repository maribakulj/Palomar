# 0137 — A manuscript is not published, and a publication stays one

- Status: Accepted (a statement of no stated event partially superseded by [ADR 0197](./0197-the-marc-21-description-is-its-source-s-areas.md))
- Date: 2026-12-26
- Amends: [ADR 0128](./0128-a-date-of-no-stated-event-is-no-publication-date.md) (a date of no stated event), [ADR 0136](./0136-the-imprint-of-an-unpublished-resource-dates-its-creation.md) (the imprint of an unpublished resource)

## Context

The V10 campaign, run after ADR 0136, found 72 MARC 21 outputs that the
audit flagged: 70 of BnF UNIMARC records and 2 of LoC MARC 21 records.

- **UNIMARC.** The 70 are manuscripts: record label position 6 `d`
  (manuscript music) and a 210 of blank second indicator. Palomar read
  their 210 `$d` as a date of publication. MARC 21 writes such a record
  as Leader/06 `d`, and reads its 260 `$c` back as the date of a creation
  (ADR 0136), so the audit saw a changed role. The fault was upstream: a
  manuscript stated as published is false. ADR 0128 had removed that
  claim only for a 210 of second indicator 1.
- **MARC 21.** The 2 LoC records are of Leader/06 `t`, with a 264 of
  second indicator 1, a publication. The MARC 21 export wrote every
  publication in the 260, which a record of that type reads as a
  creation.

## Decision

1. The UNIMARC reader marks each field of a record of label position 6
   `b`, `d` or `f` (manuscript language material, music, cartographic
   material) as of an unpublished resource. The 210 `$d` of such a record
   dates no stated event (`:unspecified`), as that of a 210 of second
   indicator 1 does, and the 210 makes no publication event.
2. The MARC 21 export writes a publication date and a publisher, of a
   record written as unpublished (Leader/06 `d`, `f`, `p`, `t`), in a 264
   of second indicator 1. That field states a publication whatever the
   type of record (ADR 0120). Other records keep the 260.

## Consequences

- No target states a UNIMARC manuscript published. MARC 21 does not
  write its date, and reports it lost (ADR 0128).
- A LoC record that states a publication keeps it in every target.
- INTERMARC's type of document (guide position 22) is one code for printed
  and manuscript music (`c`) and for maps (`e`): position 1 of the 009, the form,
  says `d` of a manuscript. One reading of it (`content/manuscript?`) serves the
  reader and the MARC 21 leader. The 260 of an INTERMARC manuscript or made object
  is of its production (MARC 21 264 _0, MODS `eventType="production"` with
  `dateCreated`, no `dc:publisher`), a 260 of a distribution excepted.
- Tests: `palomar.manuscript-publication-test`.
