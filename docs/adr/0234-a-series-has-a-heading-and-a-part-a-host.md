# 0234 — A series has a heading and a part a host; a uniform title is read in INTERMARC too

- Status: Accepted
- Date: 2027-01-01
- Extends: [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md),
  [ADR 0155](./0155-a-uniform-title-is-its-whole-access-point.md)
- Partially supersedes: [ADR 0197](./0197-the-marc-21-description-is-its-source-s-areas.md)
  (a 490 always has first indicator 0; the ` + ` of a 300 is left in the text)

## Context

The BnF's links to a series (INTERMARC 410, UNIMARC 410) and to the
publication a resource is a part of (INTERMARC 450, 455, 460, 470, UNIMARC
461), and the set of INTERMARC 290, were declared lost. So were INTERMARC's
uniform titles (144, 145), while UNIMARC 500 was read. The code `mul` of an
008 was taken for no language. `compose` doubled the `+` a MARC 21 300 ends
with, and two exporters removed every final `+`, that of "C++" too.

## Decision

**Two areas.** `:series-entry`, the heading the catalogue gives a series, and
`:host`, each with a title, a number and an ISSN. INTERMARC 290 is a `:series`
statement, as 295.

**Only a link that says it goes up is read.** 455 goes up when its first
indicator is 1 (the BnF converts it to a 461), down when it is 2 (462). UNIMARC
462 and 463 and INTERMARC 490 link up and down, and nothing in them says
which: declared.

| | series entry | host |
|---|---|---|
| MARC 21 | 830; the 490 it answers has first indicator 1 | 773 of first indicator 0, `$t $g $x` |
| MODS | `relatedItem[@type=series]` | `relatedItem[@type=host]`, its number a `part/text` |
| Dublin Core | `dc:description` "Collection : …" | `dc:relation`, its title; the number and the ISSN declared |
| RDF, Linked Art | a statement of type "Series Entry" | "Host Publication Statement" |

**INTERMARC 144 and 145 are uniform titles**, their elements in the field's
order, as the BnF's UNIMARC 500 has them in the 60 records that have both. Its
`$u`, a number to sort by, is none. The Work of an INTERMARC record is still
keyed by its 145 `$3`.

**`mul` is a language statement**: several languages.

**` + ` is a mark, not a part.** `compose` takes it off before the
accompanying item and at the end of the area, and no exporter removes it again.
Nor is a subfield of marks alone (`$b ;`) a part.

## Consequences

Not read, and declared: INTERMARC 140 and 143 (UNIMARC 501, 503: collective and
form headings, which MARC 21 converts to no title field), 247 and 750
(parallel and variant titles, UNIMARC 510 and 517), for which the floor has no
kind of title; 440, 443 and 448 (related resources, whose relation the tag
alone does not establish); INTERMARC 748 and UNIMARC 423, whose titles the 245
and the 200 already give for 58 of 61.
