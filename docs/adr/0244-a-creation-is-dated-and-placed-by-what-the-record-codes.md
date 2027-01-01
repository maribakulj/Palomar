# 0244 — A creation is dated and placed by what the record codes, and each publisher by its own group

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0198](./0198-the-graph-says-what-the-record-describes.md)
  (the coded dates are not written; the country needs a transcribed event)
- Amends: [ADR 0225](./0225-a-publication-field-is-read-group-by-group.md),
  [ADR 0192](./0192-dublin-core-and-mods-write-the-statements-from-one-table.md)

## Context

A newspaper, a manuscript or a photograph often has no imprint: its dates and
its country are in the 008 (UNIMARC 100 and 102) alone. The graph and Linked
Art declared them lost (country 80 to 91 % kept, coded dates 31 to 40 %).

A field that names two publishers in two towns (`Cambridge : Black Bear ;
Mainz : Schott, 1997`) made one event with both names and both places: who
published where was lost, and a reader could infer that Schott published in
Cambridge.

`[distrib. Abeille musique]` named an actor "distrib. Abeille musique".

A loss of a part of the description was declared as `:canon/statement-part`,
which no reader of the report could find in the source.

## Decision

**The coded period dates the creation of the manifestation.** INTERMARC's 008
and UNIMARC's 100 define their dates as those of the publication, or of the
production of what is not published. `F30 Manifestation Creation` covers both.
It is written only when the record transcribes no date at all, or a formula for
none (`[s.d.]`), and only when every year of it is known (`coded-date`): not
`18??`, not the type `p` of a distribution. Beside `1984 (DL)`, `cop. 1991`, `P
2005` or a distributor's date, the year coded may be that of the deposit, the
copyright or the distribution, and nothing says which: it stays declared. When no field states the creation, an F30 is
minted for the coded country and dates.

**Linked Art names an activity only when the record says what it was**: a
manuscript is produced, a text, a score, a map or a recording whose leader says
it is published is published. Of photographs with no imprint the record does not
say: the country and the date are statements "… of Publication or Production".

**Several publishers of several places are parts of one F30** (ADR 0225 keeps
one: an edition is created once). `F30 —P9→ E7`, one E7 for each, with its own
P14 and P7; the F30 keeps every P14 and the date, which closes the field, and
no P7. MODS has one `originInfo` for each, and Linked Art one Publishing
activity, each with that date.

**An actor's name is its name** (`events/agent-name`): a function word in
brackets or before the name ("distrib.", "[prod. délégué]", "distributed by")
is its function. One that is a word of the name stays ("Éd. Fleurus", "Impr.
Lussaud"). The statement keeps the words of the source.

**A loss names the field of the source**: the native subfield a part, or the
authority number of an element of a heading, was read from
(`:intermarc/f245_f`, `:intermarc/f606_3`).

## Consequences

Ids that change: the E39 whose name held a function word, and the E7 of a
distribution that had it as its key; the Expression of a serial that had no
title and has its key title (ADR 0242). New nodes: the F30 of a record of no
imprint, the E7 of each of several publishers. No other id changes.

In Linked Art the country and the coded date of a recording or a score, whose
class has no events, and of a resource not known to be published are
statements of their own types, not places or time-spans.

Not written, and declared: the country of a record that states several
creations (which of them it is of is not said), a date whose year is not known,
the type of the coded date.
