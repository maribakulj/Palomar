# 0290 — A record has the type its other codes say

- Status: Accepted
- Date: 2027-01-02

## Context

MARC 21 needs a type and a level of record (Leader 06 and 07). Where the BnF's leader
left one blank, the whole record was refused, though its coded fields say what it is. A
Web site the BnF follows was written as a serial.

## Decision

- **INTERMARC sound, with no 051.** The leader says sound (`g`) and the 051 which. With no
  051, the genre of the recording (640 `$b`) says it: 10300 is speech (`i`); 10200,
  10700, 10800, 10900, 11000, 11300, 11500, 11700 and 12200 are music (`j`). The list is the one that
  the records the BnF gives in both formats show; no other genre is taken.
- **UNIMARC, blank type.** The content types of the 181 say it when they are all of
  one type of record, and no 200 `$b` says it is a manuscript.
- **UNIMARC, blank level.** It is a monograph when its type of date (100 `$a` 8) is one that
  UNIMARC keeps for monographs (`d` to `i`).
- **INTERMARC, a serial of type `w`** (008, position 35), an updated Web site, is an integrating
  resource (`i`), as the BnF's UNIMARC of the same records has it.
- Nothing else is guessed: two types, no type of date, and the record is refused as
  before, with its reason.
- The audit holds the level against the 008 of the source itself.

## Consequences

Such records are in MARC 21 where they were refused.
