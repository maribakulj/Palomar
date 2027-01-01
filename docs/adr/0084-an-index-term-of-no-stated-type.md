# 0084 — An index term of no stated type

- Status: Accepted (partially superseded by [ADR 0230](./0230-a-subject-says-what-its-field-says.md))
- Date: 2026-12-23
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E2)
- Amends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
  (a MARC 21 653 and a UNIMARC 610 were `:topic`),
  [ADR 0077](./0077-a-subject-s-language-and-dublin-core-subjects.md) (a
  `dc:subject` was `:topic`),
  [ADR 0078](./0078-intermarc-subjects-as-the-bnf-documents-them.md) (a 619
  of blank second indicator was `:topic`)

## Context

The INTERMARC × UNIMARC cross-check (ADR 0083) found "Champs-Elysées
(Paris)" read as a place from the INTERMARC record (619, second indicator
7) and as a topic from the UNIMARC one (610). The BnF converts a 619 to a
610 and drops its type: the UNIMARC field states none. Palomar read it as a
topic all the same, and the MARC 21 target wrote it as a 650, a topical
term, which it is not. It is an E2 error, a value of the wrong kind; the
re-import audit could not see it, since the 650 read back as the topic the
record had been given.

The same default stood wherever a source gives an index term and no type:
a MARC 21 653 whose second indicator is blank (57,637 occurrences in the
DNB corpus, 46 in the LoC one), a UNIMARC 610 (527 in the BnF corpus, all
of blank second indicator), an INTERMARC 619 of blank second indicator (175),
a `dc:subject` (16,379 in the HAL corpus). Each went to MARC 21 as a 650.

## Decision

1. A subject's kind may be **`:term`**: an index term whose source states
   no type. No topic, place or name is guessed of it.
2. A MARC 21 653 of blank second indicator, or of one its table does not
   list, is a `:term`; so is every UNIMARC 610, an INTERMARC 619 of blank
   second indicator, and a `dc:subject`.
3. MARC 21 writes a `:term` as a 653 of blank indicators, its main part in
   `$a`. A 653 has no subdivision, scheme, authority id or indexing source:
   any it has is reported lost (the read-back reports what the field does
   not carry).
4. MODS writes a `:term` as a `<subject><topic>`, as LoC's own MARC 21 to
   MODS stylesheet writes every 653 (`MARC21slim2MODS`): MODS has no
   element for a term of no type, and `<topic>` is the one its crosswalk
   gives. Its kind is reported as not written.
5. Linked Art references a `:term` as a `Type`, and the RDF view gives its
   node no kind (`E1_CRM_Entity`), as already for a kind neither has a
   class for; Dublin Core writes no kind at all.

## Consequences

The MARC 21 target no longer turns keywords into topical headings: a DNB
record's 653s stay 653s, and a HAL record's subjects are 653s. The audit now
sees a 650 written for a `:term`, since the re-import reads a topic the
record never stated (tested by mutation). A MODS `<name>` subject with no `type` attribute is
still read as a person (none in the LoC MODS corpus's 186 subject names);
the strict mode of V6 is where such a default is to be held back.
