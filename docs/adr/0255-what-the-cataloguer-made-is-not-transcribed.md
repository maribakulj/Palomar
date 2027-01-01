# 0255 — What the cataloguer made is not given as transcribed

- Status: Accepted
- Date: 2027-01-01

## Context

An INTERMARC 243 is a title the cataloguer made for a resource that bears none
(129 records of 1 375). It was written as if it had been read on the resource.
A 028 or a 071 may hold `[sans réf.]`, which says that there is no number (39
records), and was published as one. An INTERMARC 315 was read as the performance a
record describes.

## Decision

1. **A title of a 243 is supplied.** MODS says so with `titleInfo
   supplied="yes"` (3.7). MARC 21, Dublin Core, RDF and Linked Art write it in
   the square brackets ISBD prescribes and the BnF's own UNIMARC 200 and Dublin
   Core have. What the source brackets whole is not bracketed twice, and brackets
   within the title stay (`[Gala [suite]]`). What the cataloguer added to the title
   (`$c accessoire de costume`) is within the same brackets. The title proper,
   `$a`, always leads; a 243 `$e` is its remainder, never the title alone.
   Beside a title the resource bears (a 245), it is still supplied: bracketed in the
   MARC 21 246, and in MODS `type="alternative" supplied="yes"`.
2. **A formula that says that there is no number is no identifier**
   (`identifiers/no-number?`). MARC 21 keeps it in 028 `$a`, which
   transcribes; the other targets declare it.
3. **A 315 of first indicator 1 is the first performance of the work**, as the
   BnF's UNIMARC 300 and its Dublin Core word it: `Première représentation : …`.
   It is never the performance of a 265.
4. MODS has a date of performance only from a day the record gives:
   `dateOther type="performance"`.

## Consequences

A consumer that matches titles must expect the brackets, as in the BnF's own
records. A formula of another wording is an identifier until the table names it.
