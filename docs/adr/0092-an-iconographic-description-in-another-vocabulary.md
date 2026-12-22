# 0092 — An iconographic description, in another vocabulary

- Status: Accepted
- Date: 2026-12-22
- Extends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
- Relates to: [ADR 0042](./0042-facts-only-by-default.md),
  [ADR 0055](./0055-a-projection-states-what-its-rules-declare.md),
  [ADR 0068](./0068-retention-and-the-causes-of-loss.md),
  [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)

## Context

ADR 0091 says what a concept becomes. A record says more than a concept: what
its object shows or is about, as its source states it, with its status. The
exporters write the subjects a record holds; none should have to know that one
was translated. And an inventory often has its indexing as a cell of a table,
with no record around it.

## Decision

1. **A translation is a layer on a projected record.** The source's subject
   stays. The translation is a claim of its own beside it, under
   `:rule.iconography/translate`, declared among the inferences, derived from
   the source's claim and evidenced by the row of the set it applies.
2. **It is written as the record writes its subjects**, and linked by the same
   predicate as the subject it translates: `P62_depicts` stays `P62_depicts`.
3. **It is asserted when the source's claim is in force and the answer is
   sure** (ADR 0091); else proposed. A plain export withholds it, and a
   curator decides it as any proposal.
4. **Translating again adds nothing**, and a curator's decision is kept,
   whatever has become of the label: a subject said before keeps the one it
   had. A bibliographic translation's fragment takes its id from the source's
   fragment and the target IRI, so a carried decision
   ([ADR 0067](./0067-decisions-survive-a-reimport.md)) reaches that concept only.
5. **What does not carry over is a loss on a new edge, `:translation`**: a
   concept with no answer or only proposed ones is dropped; a broader answer
   is less precise; a compound loses that its parts were one subject. Each
   translation into a vocabulary replaces the losses of the last one into it.
6. **The fidelity audit checks a translation.** It is derived, but copies no
   value of the source, so the audit's exemption for derived values does not
   cover it.
7. **A table is not a record.** `tables` reads a cell (a list, or the Joconde
   syntax with its nesting) and gives a report by term. A term is an id when
   it is an IRI, an Iconclass notation, or an id the scheme holds; else it is
   a label, and one several concepts share is taken for none.
8. **`palomar translate` is outside the V1 perimeter** (ADR 0079) and says so.

## Alternatives considered

- **Replace the source's subject.** The conversion could not be undone, nor
  checked.
- **A pivot vocabulary.** Every pair would pay the pivot's gaps: Iconclass
  gives Hinduism, Buddhism and Jainism one class.
- **A new spoke for tables.** A table names no document; its lines are not
  records.
- **Translate in the exporters.** Each would do it its own way.

## Consequences

- Every exporter that writes subjects writes translated ones.
- **A subject proposed, then accepted, is depicted in Linked Art.** Its
  exporter read only `:asserted` links and wrote an accepted one under
  `about`. The MARC21 object profile likewise wrote no proposed subject under
  `--with-proposals`. Both are corrected, for every subject.
- A proposed target leaves its type triple (`<iri> a crm:E55_Type`) in a plain
  RDF export, with nothing linking it to the object: an export keeps every
  entity that has an IRI. Changing that would concern every export.
- A target with no label is written by its IRI, not by its number as a name.
- Translating a translated record adds and does not withdraw: when a table is
  corrected, translate the source again and carry the decisions.
- An IRI the record holds as a person or a place is not said as a concept, and
  that is a loss. Between records of one export, nothing checks it.
- A translation says nothing of agents: `11H(JEROME)` is a subject, not an
  identity claim on a person ([ADR 0061](./0061-an-agent-is-no-skos-concept.md)).
