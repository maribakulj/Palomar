# 0240 — A performance is no publication

- Status: Accepted
- Date: 2027-01-01
- Extends: [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md),
  [ADR 0192](./0192-dublin-core-and-mods-write-the-statements-from-one-table.md)

## Context

An INTERMARC record of type `v` describes a performance: its 265 gives the
town (`$a`), the country (`$p`), the theatre (`$c`) and its director (`$n`),
and the day (`$d`); its 008 the year. MODS wrote the year as the `dateIssued`
of an `originInfo`, as if the performance had been published (120
records of the acceptance sample), and the 265 was declared lost.

## Decision

**An area of the floor, `:performance`**, holds the parts of the 265.

**MODS writes no `originInfo` for such a record.** Its `eventType` names an
event in the life of a resource that is issued (the Library of Congress's
guidelines list production, publication, distribution, manufacture), and every
date and place in it is of the making or the issue of the resource. MODS has an
open `note/@type`, whose published list has `venue`, "the place or the date of
an event". So: `<note type="venue">Représentation : Paris (fr) : Théâtre Marigny
(Léon Volterra), 19461212</note>`, the wording of the BnF's own Dublin Core. A
record of no day has its coded year there. What the edition area says of a
performance ("Reprise") is a `note` of type `version identification`.

**Dublin Core** has the same text as a `dc:description`, and the coded year as
`dc:date`. DCMI defines the date as "a point or period of time associated with
an event in the lifecycle of the resource", and the DCMI type of the resource
is Event: when it took place is such a date. The BnF's Dublin Core writes both.

**The graph, Linked Art and MARC 21** still refuse the record (ADR 0195, 0223).

## Consequences

The country code of an 008, which repeats the 265 `$p`, and the coded year
where the day is given are declared lost in MODS. The audit explains a `venue`
note by the parts of the 265, whole and in their order, and flags an
`originInfo` beside it.
