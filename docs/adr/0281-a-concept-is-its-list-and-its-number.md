# 0281 — A concept is its list and its number

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0080](./0080-known-errors-read-out-at-the-source.md), [ADR 0107](./0107-a-subject-s-scheme-in-the-rdf-view.md),
  [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md), [ADR 0230](./0230-a-subject-says-what-its-field-says.md)

## Context

The node of a subject was minted from its label and its kind. `Europe`, a place of
RAMEAU in one heading and a term of FAST in another, was one node, that both lists
held and RAMEAU's number identified: two statements no source makes. In MARC 21,
a list was written only when the BnF's name of it was its code, so that `Faceted
application of subject terminology`, `Gemeinsame Normdatei` or `frTAV` were
declared lost though the Library of Congress gives each a code.

## Decision

- The node of a subject, or of an element of one, is minted from its label, its
  kind, its list and its number. One label in two lists, or under two numbers of
  one, is two concepts.
- The audit refuses an RDF output with a concept that two lists hold, or two numbers
  identify, or whose list and number no subject of the source, nor an element of
  one, has under that label.
- A compound heading stays listed by no list (ADR 0230): RAMEAU has its elements,
  not each heading made of them. The loss says so, and names the `$2`.
- MARC 21: a 6XX `$2` is the code the Library of Congress's Source Codes give a
  list, by its code, by the title they print, in any case, or by the BnF's own name
  of it; those of its list of classification sources too (`frtav`), but in a 655 (ADR 0296). A list it codes
  in no list (`frTCP`) is declared.
- The undated `$z` of an INTERMARC 619 is the mark of a former catalogue
  (`Factums FN`): it follows the heading in parentheses, as in the UNIMARC 610 the
  BnF makes of it. It names no source and no period.
- The `$yy` of an INTERMARC subject says where the place of the `$y` before it is,
  and is its precision: `Fontfroide (Aude, France)`. `$zz`, the coded bounds of a
  period, is declared lost.

## Consequences

- The IRI of a subject that has a list or a number, minted by Palomar, changes.
