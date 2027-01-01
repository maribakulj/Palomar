# 0192 — Dublin Core and MODS write the statements from one table

- Status: Accepted
- Date: 2026-12-31
- Builds on: [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md)

## Context

The floor carries the areas of a MARC record's description (ADR 0190). A
list of what an exporter writes and a list of what it declares lost, kept
side by side, end up disagreeing, and the disagreement is a silent loss.

## Decision

**One table per target.** `statement-table` gives each kind of part the
element that holds it, or that there is none and why. The writer renders the
parts that have an element; the losses are the others, one per part, by
value (`palomar.plugins.statement-export`). The title, date and publisher a
statement gives are written from it, and not again from `:canon/title`,
`:canon/date` or `:canon/agent`. A record without statements is written as
before.

**In both.** A formula for no place, publisher or date is not written. The
coded date is written only when no transcribed one holds its years: `1875-1895`
stands beside `[1900]`, and `1900` does not. Two coded years are a
period only for the types of date that say so. `dc:language` and
`mods:language` are the language of the resource's content; the language of an
original is that of another text. MODS says so, a `relatedItem type="original"` of
that `language`, and `otherType="intermediate translation"`; Dublin Core has it, and the
language of a summary or of subtitles, in words: `Langue de l'original : eng`.

**Dublin Core**, where DCMI's definitions leave a choice, as the BnF's own
Dublin Core of the same records does:

- `dc:publisher` is "an entity responsible for making the resource
  available": a publisher and a distributor (declared under-specified), not
  a printer, a producer or a copyright holder. The place has no element.
- the title has its subtitle and parts, not the responsibility nor the
  medium, which is a `dc:type`;
- a series is a `dc:description` ("Collection : …"), as at the BnF.
  `dc:relation` recommends an identifier of the related resource, and does
  not say the relation is to a series. Its ISSN is declared lost, since a
  description would not say whose number it is, and so is a number whose
  field gives no title, which would read as the series' name;
- the date of a copyright is a `dc:date` when its own words say that it is one
  (`cop. 2000`), and is declared otherwise;
- edition, scale, numbering and country have no element.

**MODS 3.7**, as the Library of Congress maps MARC 21 to it: one
`originInfo` per statement and event, its places and publishers in the
source's order; `nonSort` where the source says that filing starts;
`language/@objectPart` for a summary, a libretto and the like. That mapping's
`objectPart="translation"` for an original's language is not followed: the
element's own definition makes it a language of the resource. An identifier
has the `@type` its MARC field states. A `location/url` that is no URI is
declared lost.

**The audit** (`palomar.fidelity.statement-audit`) reads each element of the
output and looks for one statement that explains it, whole and in order, from
its own table written from the standards. A part no element holds and no loss
names is unaccounted; an element no statement explains is read back as any
other output is, and is invented when the record does not say it.

## Consequences

A subtitle written as a note, a place moved to another publisher, a printer
written as a publisher or a truncated extent is flagged. DCMES 1.1 still
cannot say the place, edition, scale or responsibility: MODS is the target
for a record that needs them.
