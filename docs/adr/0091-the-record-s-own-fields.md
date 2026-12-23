# 0091 — The record's own fields, and descriptive retention

- Status: Accepted
- Date: 2026-12-23
- Extends: [ADR 0068](./0068-what-the-reading-loses.md) (retention)

## Context

A source record holds data about itself, beside its description of the
resource: its number, its version, the agency that made it, the numbers
other systems gave it. It may also hold data about the copy a library
keeps, such as its location. Raw retention counts all of these alike, so a
former system's record number weighs as much as a title. The losses plan
(`docs/cleanup/losses-2026-12-22.md`, L1) asks for a retention without
these fields. It also asks for a loss's cause to be just: `:inexpressible`
when the target has no place for the value. The fields must be named from
each format's own documentation, not from a guess.

The documentation read:

- **MARC 21** (Library of Congress, *MARC 21 Format for Bibliographic
  Data*). The 9XX fields are "reserved for local implementation". By their
  definitions, the following fields are about the record or a copy:
  - the leader;
  - 001 control number, 003 control number identifier, 005 date and time
    of latest transaction;
  - 016 national bibliographic agency control number, 035 system control
    number;
  - 040 cataloging source, 042 authentication code, 066 character sets
    present;
  - 850 holding institution, 852 location;
  - 883 metadata provenance, 884 description conversion information.

  Field 008 gives coded information "about the record as a whole and about
  special bibliographic aspects of the item". It is about both.
- **UNIMARC** (IFLA, *UNIMARC Bibliographic*). The fields about the record
  or a copy:
  - 001 record identifier, 003 persistent record identifier, 005 version
    identifier, 035 other systems' identifiers;
  - 801 originating source, 802 ISSN centre, 830 cataloguer's note;
  - 850 holding institution, 852 location;
  - 886 data not converted from the source format.

  The 9XX block is for national use. Field 100 holds the date the record
  was entered beside the resource's dates and language. It is about both.
- **INTERMARC (B) de diffusion** (BnF, one sheet per field, on its
  "INTERMARC bibliographique de diffusion" page). The fields about the
  record:
  - 000 guide, 001 record number, 003 the record's persistent URL;
  - 015 the record's number in the *Bibliographie nationale française*;
  - 017 a record taken from a foreign pool; 018 the same resource's record
    in another base;
  - 082 sub-record identifier; 093 image identifier for digitisation;
  - 905 the reason no ISSN was given;
  - 917, 918, 919, 987, 996 and 998, numbers of former, loaded, parent or
    merged records.

  No sheet documents the other 9XX fields, such as the 990 the corpus
  holds. Fields 008 and 009 are coded information about the resource.
- **LIDO 1.0**: `lidoRecID` and `recordWrap`, which hold what the record
  says of itself.

## Decision

1. `palomar.retention/record-fields` declares these fields, per format, as
   that documentation names them. Two kinds of field stay descriptive:
   - a field the documentation gives as about both the record and the
     resource (MARC 21 008, UNIMARC 100);
   - a field no documentation declares (INTERMARC 990).

   Declaring a field as the record's takes it out of what descriptive
   retention counts, so a doubtful field stays counted.
2. The audit counts the facts of these fields apart: `:record-checked`,
   and `:record-present` for those the output writes. It also gives each
   reported value's field and cause (`:lost-fields`). `retention/retention`
   gives the raw retention, and the descriptive retention, which leaves
   these facts out on both sides. The campaign prints both.
3. What the reading of the source lost (`:ingest-lost`) counts as
   descriptive, since its field is not always known.
4. A Dublin Core output describes the resource, and DC has no element for
   the record that described it. A record field that DC does not write is
   lost `:inexpressible`. To MARC 21 and MODS, such a field keeps the cause
   `:unimplemented`: they can write it, MARC 21 in 035 and MODS in
   `recordInfo`. For Linked Art and the RDF views, the cause is not changed
   here: their models could hold the record, and Palomar's does not.
5. `dev/campaign/losses.clj` tallies each value reported lost by target,
   field and class. The classes are:
   - `:record`, a record field;
   - `:written-elsewhere`, read to the canonical floor but not written by
     this target;
   - `:unread`, a native field no mapping reads.

## Consequences

The losses plan of 2026-12-22 counted 00X among the control fields; 008
and 009 are now descriptive. Its shares of control and local fields are
therefore not comparable with the shares measured here.

Descriptive retention is no reading gain. It only says which losses
matter. A record field written as an identifier (INTERMARC 003, the
record's ARK, which Dublin Core and MODS write) is counted as present on
both sides. Its share is reported in the V7 report.
