# 0166 — A function term is read as the source writes it

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0072](./0072-a-creator-s-relator-is-read-or-presumed.md), [ADR 0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md)

## Context

A MARC 21 function term (`$e`, a meeting's `$j`) gives its code through
`mentions/marc-relator-terms`, which held only the full English labels of
the Library of Congress's relator list. AACR2 writes the designation of
function abbreviated ("ed.", "comp.", "tr."), and the LoC's records
catalogued before RDA use those abbreviations. A term the table did not
hold attested nothing, and a main entry that attests nothing is an author
(ADR 0072, 0153): `100 1# $a Mitzschke, Gustav Adolf, $e ed.` made the
editor the Work's author, a `dc:creator`, a MODS creator, the agent of a
Linked Art and CIDOC CRM creation, and the MARC 21 export dropped the
`$e`, leaving a heading without its function. The audit judged every
output faithful, because none attested a function. The independent review
of the V14 control lot found it on 4 of the 299 LoC records of the V13
lot, and on about a hundred 1XX fields of the LoC development corpora (68
"ed.", 30 "comp.", 3 "tr.", 2 "arr.").

## Decision

The table holds the abbreviations AACR2 prescribes for a heading's
designation of function and their "joint" forms ("ed.", "eds.", "comp.",
"tr.", "trans.", "ill.", "illus.", "arr.", "joint ed."…) as the terms they
abbreviate, the LoC list's "creator" and "editor of compilation", and
"author-compiler", which the LoC writes for an author who compiled (LoC
18038295), an author.

A term the table does not hold is a function Palomar cannot read, not the
absence of one. It is kept as the source writes it, `marc21:<term>`, a
relator of no scheme Palomar reads. Its agent is no author and, unlike a
code of another scheme (ADR 0072), no presumed author either: the term
states a function, which may be no author's. A main entry of such a term
is a contributor in Dublin Core and MODS (ADR 0153), the agent of no
creation in RDF and Linked Art, and the MARC 21 export, which writes only
MARC 21 codes in `$4`, reports the term.

A `$4` code is not a term: the `$e` values alone are looked up.

## Consequences

An editor, a translator or an illustrator named in a main entry with
AACR2's abbreviation is that function in every target, and a compiler is
an author, as RDA's compiler creates the Work. A main entry whose function
is a term Palomar does not know loses the presumption of authorship: less
precise, nothing contrary. A term neither AACR2 nor the LoC list prescribes,
such as "redactor-in-chief", is such a term until the table holds it.
