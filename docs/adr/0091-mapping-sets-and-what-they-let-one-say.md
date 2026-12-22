# 0091 — Mapping sets, and what they let one say

- Status: Accepted
- Date: 2026-12-22
- Relates to: [ADR 0060](./0060-candidate-generation-is-not-ranking.md),
  [ADR 0062](./0062-what-a-weight-may-say-and-when-a-candidate-competes.md),
  [ADR 0090](./0090-iconographic-vocabularies-as-concept-schemes.md)

## Context

Public tables between iconographic vocabularies exist and rarely say what
their links mean. The six concordances of Iconclass's editors read here state
no relation; 20 of Wikidata's 4 234 Iconclass statements do. Where a relation
is published it is not always meant: the BnF's note on Mandragore announces
unchecked `closeMatch` links and its file holds 6 712 `exactMatch`.

SKOS says how two concepts relate. It does not say what follows for an image
that shows one of them, which is the question a translation asks.

## Decision

1. **A mapping set is SSSOM/TSV**, read and written. Each row has a subject, a
   relation, an object and a justification, and may name its authors,
   reviewers and date. A row that cannot be read is refused with its line.
   The mappings a SKOS file states are read as such a set.
2. **A link of no stated kind is `:unspecified`** (`skos:mappingRelation`). It
   is never read as an equivalence.
3. **An object may be a compound or nothing**: all of several concepts, any of
   them (ISO 25964-2), or `sssom:NoTermFound`, a search that found none.
4. **A mapping is curated when a person decided it**: made by hand, or
   reviewed by someone who agreed. One its reviewer disagreed with is not,
   whoever made it. A published SKOS link states neither, so it is not, unless
   whoever imports it signs it.
5. **What passes from the subject to the object.** An image that shows a
   concept shows what is exactly it, what is broader, and every member of a
   compound of all. It may show what is narrower, close, one of several, or
   linked in no stated way. Being related says nothing.
6. **An answer is asserted only when it passes surely and the mapping is
   curated**, for a concept its vocabulary holds. Any other answer is
   proposed. All answers are given; one that a no less sure answer implies is
   left out, unless a cycle makes each imply the other.
7. **A concept with no sure mapping takes the exact or broader mapping of its
   nearest mapped ancestors**, as a broader answer, with its distance. A
   curated `Not` row (`broadMatch`, or no stated kind) on the concept, or on
   one between it and the ancestor, forbids that object and what is under it.
   A denial nobody decided refutes no mapping somebody did.
8. **Two sets compose into proposals only**, justified as
   `semapv:MappingChaining`. An unspecified step gives an unspecified chain.
9. **Candidates are lexical, and state no relation.** Their score is a
   similarity (`similarity_score`), not a confidence.

## Alternatives considered

- **Take a published `exactMatch` at its word.** Unchecked links would become
  statements of the museum's records.
- **Take a hand-made concordance as exact.** Twenty-one Biblissima entries
  share `47I2133` (lamb), and one entry maps to a person and four scenes.
- **Transitive closure of `exactMatch`**, as SKOS allows. Published chains
  drift: half of the `owl:sameAs` links of one judged sample were wrong.
- **JSKOS** as the format. It is richer on compounds; nobody has provided a
  set in it.
- **A language model as a judge.** The best mean F1 on humanities thesauri is
  0.64 (OAEI 2025), and some models accept nearly every candidate.

## Consequences

- With the public tables as they are, every answer is a proposal.
- A curator edits a table, not a record: one decision serves every record.
- A broader answer is true and may say little: an ancestor eight levels up is
  "animals" (`docs/eval/iconography.md`). `:max-steps` bounds the climb; there
  is no default bound.
- A compound on the subject side is refused: an SSSOM set is written with the
  compound as its object.
