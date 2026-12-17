# 0067 — A curation decision survives a re-import: it is carried by the claim's fingerprint

- Status: Accepted
- Date: 2026-12-14
- Amends: [ADR 0063](./0063-occurrence-local-agent-identity.md) §2 (what an
  orphaned local agent id does to the decisions about it); extends
  [ADR 0034](./0034-library-api-and-edn-ir.md) (one function added to the
  library surface)
- Builds on: [ADR 0027](./0027-assertion-identity-and-annotations.md) (a
  claim is identified by its content; a decision is an annotation about it),
  [ADR 0005](./0005-status-model.md) (the curation workflow)

## Context

A curator's decision is an annotation about a claim, by the claim's
`assertion-id` (ADR 0027): a digest of its subject, predicate and value. For
an identity claim (`palomar:matchesAuthority`, `palomar:sameAgentAs`) the
subject is a local agent, minted per occurrence (ADR 0063 §2).

ADR 0063 chose to orphan a local agent's id rather than re-point it when a
record is edited: a name given once is keyed `[record-id name]`; given twice,
each occurrence is keyed by its content and an ordinal among identical
contents. So when a source record gains a second occurrence of a name (ADR
0063's scenario B: the first 7XX's name again in another field), the curated
occurrence's local agent gets a new id. Its claims get new ids. Re-import
the record, re-reconcile it, and every decision about those claims is about
no claim: the curator's work is lost, silently. ADR 0063 measured scenario B
on 150 BnF records: 25 of 76 agent occurrences change id.

Matching by the new id is impossible. Matching by the name alone is what ADR
0063 refused: it re-points an id to another occurrence.

## Decision

### 1. A claim has a fingerprint

`reimport/fingerprints`: a claim's fingerprint is

    [record-id subject predicate target]

where the subject and the target (a reference value's node) are each

- for a local agent, the **content of its occurrence**
  (`mentions/occurrence-contents`): `[record-id name field relators
  dates-text name-parts]`, the key ADR 0063 mints it from **without the
  ordinal**;
- for an entity with an IRI (an authority), `[:iri iri]`;
- for any other node, `[:id id]`;

and a value that is no reference is itself. The fingerprint does not depend
on how many other occurrences the record gives the name, nor where.

### 2. A re-import takes each decision by its claim's id, else its fingerprint

`reimport/carry` (and `carry-records`, `api/carry-decisions`, `palomar
carry-decisions <curated-ir> <reimported-ir>`) takes every annotation of the
curated record onto the re-imported one:

- **kept**: its claim's id is in the re-import (the occurrence and the claim
  are unchanged);
- **re-anchored**: exactly one claim of the re-import has its claim's
  fingerprint, and no other claim of the curated record had it. The
  annotation is about that claim now, and an annotation
  `:palomar.curation/reanchored` on it records the old claim's id;
- **not applied (orphaned)**: no claim has the fingerprint (the occurrence
  was edited: its name, its field, its relators, its dates once the name is
  given twice; or removed), or several do (an occurrence of the very same
  content was added; or the curated record already had two). The annotation
  is kept, about the old claim (it still says what was decided), and a
  `:curation/orphan-decision` warning on the record says why, naming the
  candidates when there are several. Nothing is guessed.

A kept or re-anchored claim takes the status of its last decision when the
re-import holds it pending (a re-import re-makes its claims `:proposed`); a
claim the re-import holds otherwise is left as it is, and the report says
so. The decision keeps its `:by` and `:curated`: a curator's per-claim
acceptance re-anchored on the same occurrence's claim still licenses
`owl:sameAs` (ADR 0061), since it is the same claim by everything the
curator read.

The CLI exits 1 when a decision is not applied, after writing the
document, so a pipeline can stop for a curator.

### 3. What it changes in ADR 0063

ADR 0063 §2 stands: an edit orphans a local agent's id, never re-points it,
and a local agent's IRI is no stable identifier. What this ADR adds is that
an orphaned id no longer orphans the curator's decisions about its claims:
they follow the occurrence's content, when it says one claim.

## Tests

`palomar.reimport-test`, on MARC21 records through the whole pipeline:

- **scenario B**: a 700 of the curated name inserted before the curated 700:
  the old claim's id is gone; the decision is re-anchored on the claim of
  the occurrence of the same content, which becomes `:accepted`, signed;
  the inserted occurrence's claim stays pending;
- **a homonym added after curation**: of another content (other dates), the
  decision is re-anchored; of the very same content, it is reported
  (`:several-claims`) and no claim is decided;
- **a corrected record**: another field corrected, the decision is kept;
  dates added to a name given once, kept (its id does not change); the
  occurrence's name corrected, reported (`:no-claim`);
- a rejected `sameAgentAs` kept across an inserted subject field; an
  unchanged re-import gets every decision back, the record equal to the
  curated one; the CLI and the API.

## Alternatives considered

- **Re-point by the name.** Refused by ADR 0063: with two occurrences of a
  name, the name does not say which one was curated.
- **Keep the ordinal in the fingerprint.** Then scenario B is lost again
  when the inserted field comes first among identical contents; and an
  ordinal is a position, which ADR 0063 refused as identity.
- **Mint local agents from the content alone, always.** It would change
  every id of a name given once (ADR 0063's measured table), and an
  occurrence of a name given once has no content conflict to resolve.
- **Pick one claim when several answer** (the first, the most similar).
  It guesses which homonym the curator meant. A reported decision costs a
  curator one look; a wrong one costs an identity.

## Consequences

- A re-import keeps a curator's decisions wherever the occurrence they were
  about is still there and still one: in scenario B, every one.
- A decision that cannot be placed is visible (a warning, a report line, an
  exit code), never dropped.
- `palomar.api` gains `carry-decisions` (a minor change, ADR 0034).
- Claims an older `apply-agent-links` accepted without an annotation are not
  decisions: re-applying the links re-makes them.
