# 0223 — A performance is no Manifestation, and a serial is one in a state

- Status: Accepted, amended by [ADR 0272](./0272-a-performance-is-an-activity.md)
- Date: 2027-01-01
- Amends: [ADR 0016](./0016-wemi-derivation.md)

## Context

INTERMARC type `v` (*Spectacle*, 120 of 1 375 records of the corpus) describes
an event: a place, a company, a date. It was published as an F3 Manifestation
that embodies an F2. The BnF converts none of them to UNIMARC.

## Decision

1. **A performance has no WEMI projection.** The RDF views and Linked Art do
   not write it; the record is refused for them, with one declared loss that
   says why. Dublin Core and MODS, which describe a resource of any kind, still
   write it.
2. **A serial stays one F3 embodying one F2, and the graph claims no more.**

### Why refuse the performance

LRMoo's F31 Performance is "always associated with a single identified instance
of F1 Work" (R80, 1,1); the performance of a programme is an E7 with F31 parts.
A `Spectacle` record links the work it performs in 17 cases of 120 (745 `$3`),
often names several, and gives each agent a function in the production (sets,
lighting) or in the work (its author), not always telling the two apart. An F31
would state a cardinality the record does not support, and a bare E7 with a
place and a date is a new published model for a tenth of it. A true pattern is
open for later: `E7 —P9→ F31 —R80→ F1`, with 265 as P7 and P4 and the 70X of
performance as P14, for the records that link their works.

### What is said of a serial, and why it is true

LRMoo says that there is in general no single Expression or Manifestation that
represents a complete serial work unless it has ended, and that an Expression
and a Manifestation are identified *with a certain state achieved at a particular
point in time*. IFLA LRM 5.8 describes a serial work as having one expression
and one manifestation. The F3 and F2 here are keyed by the record: they are what
the record describes, in the state it describes it. Palomar states no F18, no
Work for the serial unless the record links one, and no end: `1980-` is
published as transcribed. Nothing here says that they are the complete serial,
so nothing is false, and nothing is changed.

## Consequences

120 records of the corpus have no RDF and no Linked Art. A batch whose every
record is a performance ends with the exit code of a run in which every record
was refused. Their former F3, F2, E13 and E7 ids are no longer published.
