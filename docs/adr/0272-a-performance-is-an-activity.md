# 0272 — A performance is an activity

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0223](./0223-a-performance-is-no-manifestation.md), [ADR 0240](./0240-a-performance-is-no-publication.md)

## Context

ADR 0223 refused the 120 records of performances (INTERMARC type `v`) for RDF and
Linked Art, because an F31 Performance performs exactly one identified Work, which
17 of them link. The criteria of the V1 ask for no refused record. CIDOC CRM E7
Activity claims none of that: it is an action carried out by actors, with a place
and a time.

## Decision

1. **The record describes an E7 Activity**, in Linked Art an `Activity` document that
   validates the schema of events. There is no F31, F2 or F3.
2. **The town and the theatre are where it took place** (P7), and its day is its
   time-span (P4, P82), as transcribed. The coded year dates it only when its 265
   gives no date. The whole 265 is also a text about it, "Performance Statement".
3. **Who performed carried out a part of it** (P9, P14), in Linked Art
   `carried_out_by`. Any other agent, an author or a set designer, is related to
   it by function (E13 with P177, `attributed_by`): a record does not tell
   the functions in the production from those in the work.
4. Its forms and its subjects are said as those of a made thing (ADR 0271).
5. **What it codes** is a text about it: its language ("Language Statement", Getty AAT
   300435433), for P72 is a property of a text and an E7 is none; and its country, which
   the field defines as that of a publication or a production. It is never the place
   of the performance: the records of performances given in Antwerp code France. MODS has
   that country in a note of that `displayLabel`, and the year of the day in a
   `dateOther type="performance"`.
6. **What it performs is not stated as a link.** A 745 or 740 that names the work
   is a typed text about it.

## Consequences

No record is refused for these targets. MARC 21 still writes none: its leader has
no type of record for an event, and the BnF converts none to UNIMARC.
