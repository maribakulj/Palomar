# 0151 — A title with a part is the part's title

- Status: Accepted
- Date: 2026-12-30

## Context

The floor took a title from its main subfield alone: MARC 21 245 `$a`,
UNIMARC 200 `$a`, INTERMARC 245 `$a`. A title field that names a part
(MARC 21 `$n` number, `$p` name; UNIMARC and INTERMARC `$h` number, `$i`
name) was written as the title of the whole: `245 $a Annual report. $n
Part 2, $p Statistics` became "Annual report.", which names the
publication the part belongs to, another resource. The final independent
review raised it (B1), and the plan arbitrated it a false output. In the
development corpora, 106 of 4 000 LoC 245 fields carry a part, 26 of
3 000 DNB, 15 BnF.

## Decision

A title field that names a part is read whole, its parts in order: MARC
21 `$a $n $p` as the source punctuates them ("Annual report. Part 2,
Statistics /"); UNIMARC and INTERMARC `$a $h $i` joined by ". " (ISBD's
full stop before a part; "Aspasie. Acte 2. Le tombeau"). A repeated
number or name is joined in order. A title field that names no part is
read as before: a UNIMARC 200 with three `$a` (three titles of one
record without a collective title) still gives three titles. The MARC
reader marks a title field that names a part (`:parted`) and a mapping
picks it (`:mapping/where`).

MARC 21 writes a MARC 21 source's title in its own subfields (`$a $n
$p`). A title with a part from another source is written in one `$a`,
and MODS writes one in its `title` (it has `partNumber` and `partName`):
each export reports that the part's number and name are not told apart.
The INTERMARC WEMI derivation names its Manifestation, Expression and
Work by the floor's title.

## Consequences

The titles of parts are longer than before in every target, and a part's
Work and Expression, keyed by their title, are new entities. A MODS
source's `partNumber` and `partName` are not read yet (coverage, after
V1).
