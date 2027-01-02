# 0165 — Each uncontrolled term is a subject

- Status: Accepted (partially superseded by [ADR 0230](./0230-a-subject-says-what-its-field-says.md))
- Date: 2026-12-31
- Amends: [ADR 0084](./0084-an-index-term-of-no-stated-type.md)

## Context

The subject step reads a field's main part, the subfields that are neither
a subdivision nor a control subfield, joined into one heading. For a
controlled heading this is right: a 650 `$a` is one, and the parts of a
UNIMARC heading make one name. For an uncontrolled index term field it is
not. MARC 21 defines the 653 `$a` as repeatable, each repetition a distinct
uncontrolled term, and UNIMARC defines the 610 `$a` the same way. Two terms
of one field were joined into one heading that no source and no vocabulary
states. Every target wrote that heading: `653 $a Aleksa Šantić, Antun
Branko Šimić, and Zuko Džumhur $a Bosnian and Serbian literature` became one
subject in Dublin Core, MODS, MARC 21, Linked Art and RDF, and the audit
judged them faithful, because they repeat the reading. The independent
review of the V14 control lot found it on 3 of its 299 LoC records and 12
of its 298 DNB MARC 21 records, one with 18 keywords joined.

## Decision

Each main subfield of a MARC 21 653 and of a UNIMARC 610 is a subject of
its own, read with the field's control subfields, in the field's order. A
653 of one `$a` reads as before. The INTERMARC 619 is not changed: its
guide does not say that a repeated `$a` is a distinct term, and neither the
development data nor the V13 and V14 lots hold one.

## Consequences

An uncontrolled term field of several terms gives as many subjects, and
every target writes each term on its own: a `dc:subject`, a MODS `topic`, a
MARC 21 653 and a Linked Art `about` each. The subjects keep the field as
their evidence.
