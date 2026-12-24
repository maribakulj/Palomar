# 0103 — A MODS part number and part name are read, in a title and in a subject

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0015](./0015-loss-model.md) (no silent drop, as the MODS
  importer applies it)

## Context

A MODS `titleInfo` may hold a `partNumber` ("Vol. 1") and a `partName`
("The complete season one") beside its `title`. The MODS importer read
the `title`, the `nonSort` and the `subTitle`. It neither read nor
reported the other two children. `titleInfo` is an element the importer
handles, so the check for unmodelled elements did not see them either.

The V5 oracle found this. For each fact an institution writes and
Palomar does not, it now looks for the value among what Palomar holds of
the record (its natives) and what Palomar reports it did not read (its
import losses). Of the 1,500 LoC MODS records, 8 part numbers and names
were in neither: they were dropped silently.

The same oracle found a wrong subject. A MODS `subject` that names a
part of a work (`<titleInfo><title>Bible</title><partName>Genesis</partName></titleInfo>`)
was read by its `title` alone. "Bible -- Criticism, interpretation, etc"
names a broader subject than the record's own. This happened in 5 of the
1,500 records.

## Decision

A `titleInfo`'s `partNumber` and `partName` are read as the natives
`:mods/part-number` and `:mods/part-name`, as `subTitle` is read as
`:mods/subtitle`. No canonical field holds them, so a target that does
not write them reports each as a dropped native. Placing them in the
title is the work of the losses plan (L2), once their reading as part of
the title is settled, as for MARC21 245 `$n` and `$p`.

In a `subject`, a `titleInfo` is read as its `title`, then its
`partNumber` and `partName` in document order, joined by ". " ("Bible.
Genesis"), as the Library of Congress displays the heading.

## Consequences

No value of a MODS `titleInfo` is dropped silently. The facts the oracle
found are reported, each by its value, wherever they are not written.
