# 0108 — The RDF view writes a subject's id that is no IRI on its node

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
  (the WEMI view of a subject), extends
  [ADR 0093](./0093-identifiers-in-the-rdf-view.md)

## Context

A subject whose authority id is an IRI is that IRI's node in the RDF view
(ADR 0075, decision 3). The view wrote no other id: a MARC 21 `$0`
"(OCoLC)fst01027204" or "(DE-588)118554727", a UNIMARC or INTERMARC `$3`
"13557958" (the BnF's authority record number). These were reported lost.
In 300 records of the losses measure, there were 197 in LoC MARC 21 and 208
in BnF UNIMARC.

ADR 0093 writes the identifiers of the Manifestation as CRM identifiers:
`F3 —P1_is_identified_by→ E42_Identifier —P190_has_symbolic_content→ "v"`.
A subject's id identifies the heading in its authority file, which the
subject's node stands for.

## Decision

1. For a linked subject whose id is a string that is no IRI the node is
   (`subjects/written-id`), the view writes
   `node —P1→ E42 —P190→ "id"`, with the E42's IRI minted from the node and
   the id (`export/identifier-iri`), as in ADR 0093.
2. No type is written. The floor does not say which file the id is of,
   beyond what its prefix says. The E42 is not linked to the scheme's
   authority document (ADR 0107): the floor does not say that the id is
   one of that scheme.
3. The audit expects these triples (`subject-id-forms`). It counts an id
   present when it is the node's IRI or an identifier of the node.

## Consequences

- The RDF view no longer reports a linked subject's id as lost. A subject
  that is not linked writes neither node nor id, and its id stays
  reported.
- The CRM re-import does not read these triples. They are reported as
  unrecovered, as the subject nodes are.
