# 0107 — The RDF view writes a subject's scheme as its authority document

- Status: Accepted (partially superseded by [ADR 0230](./0230-a-subject-says-what-its-field-says.md))
- Date: 2026-12-24
- Amends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
  (the WEMI view of a subject)

## Context

The RDF view links each subject to the record's Expression
(`P129_is_about`, `P2_has_type`) and labels its node with the heading
(ADR 0075). It did not write the subject's scheme: "lcsh", "fast",
"rameau", "lcgft", the MARC 21 second indicator or `$2`, a MODS
`@authority`. On 300 records each, the measure of the losses plan counted
1,012 lost schemes in LoC MARC 21, 1,473 in LoC MODS and 398 in BnF
UNIMARC. It was the RDF view's largest loss of a field the floor reads.

CIDOC CRM has `E32_Authority_Document` ("a document that lists terms for
reference purposes") and `P71_lists`, from an E32 to the entity it lists
(range E1). A subject scheme is such a document, and the subject's node is
an entry of it.

## Decision

1. For each subject linked to the Expression whose scheme is a string, the
   view writes `E32 —P71_lists→ node`. The scheme's code (or name, as a MODS
   `@authority` may give it) identifies the E32 as its appellation:
   `E32 —P1→ E41 —P190→ "lcsh"`, as every string of the view is written
   (ADR 0022).
2. There is one E32 per code (`subjects/scheme-node`). It is minted from
   the code alone, so two records indexed in LCSH name the same
   authority document. Codes are not normalised: "lcsh" and
   "Library of Congress Subject Headings" are two documents, because
   equating them would be a guess.
3. The statement is a transcription of the record (`P71_lists` is declared
   `:transcribes` for `:rule.subjects/link`) and is asserted, whatever the
   status of the link to the Expression.
4. The audit counts a scheme present only when the E32 of its code carries
   the code and lists the subject's node.

## Consequences

- The RDF view no longer reports a linked subject's scheme as lost. Its
  source, its subdivisions and a non-IRI id are still reported.
- A subject that is not linked (a record with no single Expression)
  writes no scheme, as it writes no node.
- The CRM re-import does not read an E32. Its triples are reported as
  unrecovered, as the notes of ADR 0095 are.
