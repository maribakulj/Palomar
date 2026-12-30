# 0148 — A name and a title name a work

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md) (a subject's kind by its tag),
  [ADR 0125](./0125-a-subject-is-checked-by-the-kind-its-field-states.md)
  (the audit's expected type of a subject)

## Context

A subject's kind came from its tag alone: a MARC 21 600 was a person, a
610 a body, a UNIMARC 600 a person, a 601 a body. A 600 or 610 with a
`$t` does not name the person or the body: it names a work by its author
and its title (`600 $a Shakespeare, William, $d 1564-1616. $t Hamlet.`,
`610 $a United States. $t Constitution.`). Linked Art referred to it as a
`Person` or a `Group`, a kind the source does not state, while the RDF
view of the same record gave its node no kind; the audit expected the
same `Person` (ADR 0125). The final independent review found it in the
V12 control lot (LoC 1071381, 3364671).

MARC 21 also wrote the subject's whole main part in `$a`: `600 $a
Cooper, James Fenimore, 1789-1851. Last of the Mohicans.`, a name's dates
and a work's title in the name's subfield, with no loss declared. In the
LoC campaign output, 68 of 151 600 fields carried a year in `$a`.

## Decision

A MARC 21 600, 610 or 611, or a UNIMARC 600 or 601, that states a `$t`
is a subject of kind `:work`. Linked Art refers to it as a
`PropositionalObject`; the audit flags it written as a `Person` or a
`Group`.

MARC 21 writes a MARC 21 source's subject field with the source's own
subfields for its main part (`$a`, `$d`, `$t`, `$p` and the rest, as
read), in the field it came from (a name and a title stay in their 600,
610 or 611), when they make the main part the floor holds. From another
source, a main part the source states in several subfields is written in
one `$a`, and the export reports that its parts are not told apart. MODS
writes a name and a title as one `titleInfo/title`, and reports the same.

## Consequences

The name and title of such a subject are not separated on the floor: a
target with a place for each (MODS `name` beside `titleInfo`, a MARC 21
`$t` from a UNIMARC source) gets them joined, reported. Separating them
is coverage work, after V1.
