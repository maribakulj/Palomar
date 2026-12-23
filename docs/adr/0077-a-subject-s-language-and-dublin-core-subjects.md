# 0077 — A subject's language, and Dublin Core's subjects

- Status: Accepted
- Date: 2026-12-22
- Extends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
  (its coords and decision 7)

## Context

ADR 0075 gives a subject no language. Dublin Core states one: 12 551 of
the 16 379 `dc:subject` of the campaign's 3 000 HAL records (77 %) carry
`xml:lang` (`<dc:subject
xml:lang="en">Climate change</dc:subject>`), and MODS allows `@lang` on a
`subject` or a `genre`. Lifting `dc:subject` without it would lose it on
every import. DCMI defines `dc:type` as "the nature or genre of the
resource", which reads like a form; HAL's values are document types
(`Journal articles`, `info:eu-repo/semantics/article`), not genres of the
content.

## Decision

1. **A subject's language is `:canon/lang` on its fragment** (ADR 0011),
   as a title's, a note's or an agent's is: no subject-specific coord. It
   is the language of the heading as the source states it.
2. **Dublin Core reads `dc:subject` and `dcterms:subject`** as subjects of
   kind `:topic` and relation `:about`, with no scheme, id or
   subdivision, and their `xml:lang`. The kind is the reading a MARC21 653
   with no second indicator already gets: an index term that does not say
   what it names. A heading is kept whole, ` -- ` included.
3. **`dc:type` is not a form.** It stays reported as unmodelled; a
   document type is no subject.
4. **Dublin Core writes each subject as `dc:subject`**, a form included,
   with its language as `xml:lang`. What DC cannot say (the kind, the
   relation, the scheme, the id, the source, the subdivisions) is reported
   per subject (ADR 0075, decision 7).
5. **Where the language goes.** MODS writes it as `@lang` and reads it
   back; the RDF view tags the heading of the subject's node (an
   `rdf:langString`), as a title's; Linked Art's `about` and
   `classified_as` references carry only a `_label`, and MARC21's 6XX has
   no place for it: both report it lost per subject.

## Consequences

- HAL's subjects reach the floor with their language, and every target
  says them in role or reports them.
- A DC subject read back from MARC21 or MODS is a topic: its kind was
  never stated, and none is invented.
- A record whose `dc:type` is a genre (a DC record from a museum, say)
  keeps it as an unmodelled element. Reading some `dc:type` values as
  forms would need a vocabulary of them, a decision of its own.

## Alternatives considered

- **`:canon/subject-lang`**: a coord of its own, as the subject's other
  coords are. `:canon/lang` already means the language of the value it
  qualifies, on any documentary field; a second name would say the same.
- **`dc:type` as a form**: DCMI's definition allows it, but read as a form
  `Journal articles` would become what a text is a genre of, on every one
  of the campaign's 3 000 HAL records, each of which has a `dc:type`.
