# 0066 — Entity ids, scheme 2: 128 bits, a kept key, a map between schemes

- Status: Accepted
- Date: 2026-12-14
- Amends: [ADR 0016](./0016-wemi-derivation.md) (content-based entity
  identity), [ADR 0017](./0017-entity-representation.md) (the `Entity` shape)
  and [ADR 0034](./0034-library-api-and-edn-ir.md) (the IR version)

## Context

An entity id (`model/mint-entity-id`) is a pure function of its kind and its
canonical key: two records that imply the same Work mint the same id and
collapse at merge, with no shared state (ADR 0008, 0016). The id was the kind
and the first 64 bits of a SHA-256. Entity ids are global: they collapse
across every record of a batch, and across batches merged later. For n
entities of one kind the chance of a collision is about n²/2⁶⁵, about 3·10⁻²
for 10⁹, the size of a union catalogue. A collision merges two Works with no
trace, because the key was not stored and the collision could not be seen
afterwards (audit S36; audit of 2026-12-14, R6).

Widening the digest changes every id. Without the key, an id cannot be
computed again under another scheme, so any later change would be a manual
re-import, not a migration. Curation decisions are annotations about
assertion ids, and an assertion id is a digest of its subject. A curated
document therefore loses its decisions when its entity ids change, unless
they are moved with it.

## Decision

1. **Scheme 2: 128 bits.** `mint-entity-id` keeps the first 32 hex digits of
   the same SHA-256 of the same input (`[kind key]`). For n entities of a
   kind a collision is about n²/2¹²⁹, about 10⁻²⁰ for 10⁹.
   `model/entity-id-scheme` is 2. `mint-entity-id-v1` still computes
   scheme 1, so any document written under scheme 1 can be matched.
2. **The entity keeps its key.** `Entity` takes an optional `:key`,
   `[mint-kind key]`, the arguments it was minted from. The kind is the one
   minted under: a projection may refine `:kind` later, as LIDO's object does
   when it becomes an E22. `model/entity` builds it from `:key` and, if
   needed, `:mint-kind`. `model/remint` computes the id again under any
   scheme. Every importer, projection, rule (`:construct`), reconciliation and
   clustering step that mints an entity keeps its key. A test checks, on
   every fixture format and through the clustering, that the key gives the
   id back.
3. **A collision is seen.** The runtime already flagged one id with two
   `:iri`s. It now also flags one id with two `:key`s as an
   `:entity-id-collision` error. A re-mint that brings a key the first lacked
   adds it.
4. **The IR is version 2.** `ir/->edn` writes `{:palomar/ir 2 …}` and
   `ir/read-records` reads 1 and 2 (`ir/readable-versions`). The record shape
   only gains `:key`, but a version 1 reader must refuse a version 2
   document: it would not collapse the new ids with its own, and the
   envelope's version exists to say so. A version 1 document is read as it
   is; its ids are not rewritten on reading.
5. **The manifest names the schemes.** A run manifest has
   `:identifiers {:entity-scheme 2 :entity-digest-bits 128
   :assertion-digest-bits 64 :ir-version 2}`, so that two runs' ids are known
   comparable before they are compared.
6. **A map between schemes: `palomar.ids`, `palomar ids-map`.**
   - One document: each id is paired with its id under the other scheme,
     computed from the entity's key. A key may name another entity: an event
     is keyed by its Manifestation, a person node by a local agent's id
     printed in a string. That inner id is taken to the target scheme first.
     A scheme 1 id is therefore not always the first half of its scheme 2 id:
     it is only when its key names no other entity. A scheme 1 document
     keeps no key, so alone its ids are reported unmapped, never guessed.
   - Two documents: an old one (scheme 1) and a re-import of the same sources
     (scheme 2). Each old id is paired with the new entity whose scheme 1 id
     it is.
   - Output: TSV (`from`, `to`) by default. `--same-as` writes `owl:sameAs`
     N-Triples between the entity IRIs (under `--base-iri`, remediation item C2), so that a
     consumer of the old IRIs can follow them; an entity with an authority
     `:iri` is written under that IRI and has no line. `--migrate` writes the
     old document moved onto the new ids. The run exits 1 when an old id maps
     to nothing.
7. **A migration keeps the decisions.** `ids/migrate` rewrites every entity
   id of a document wherever it occurs: entities, subjects, references,
   annotations, diagnostics, and a string that is such an id printed (a
   cluster's `?cluster` binding). It then re-points each annotation from the
   old id of its assertion to the new one. A curated claim stays accepted
   under its new subject, and `curate/history` still gives its decision. The
   test curates a document under scheme 1, writes it as IR version 1, maps it
   onto a re-import and checks this.

## Why assertion ids stay at 64 bits

An assertion id (`model/assertion-id`, `model/assertion-id-hex` = 16) is
matched within one record: its curation decisions (`:about`), its duplicates
(`model/duplicate-assertion-ids`), the claims the reconciliation and the
clustering look up. A record holds hundreds of assertions, not billions, so 64
bits keep a collision far out of reach there.

Across records, an assertion id only names a statement in a PROV export
(`urn:palomar:stmt:`). A collision among 10⁷ statements has a probability of
about 3·10⁻⁶, and it would join two reifications in one exported file; no
fact and no curation decision would change.

Widening the assertion id would rewrite every decision's `:about` in every
curated document, a migration bought for nothing. If a PROV export ever
reaches 10⁹ statements, widen it under its own scheme number, with the same
kind of map.

## Consequences

- Every entity id changes, once. A document written before is read, and
  mapped (`ids-map`), not silently mixed: an older Palomar refuses the new
  IR, and the new ids have a different width from the old ones.
- An entity id is 16 hex digits longer in every output (IRIs, EDN, Linked
  Art). Nothing parses its width but `palomar.ids`.
- Keys are stored in the IR: a WEMI key holds the normalized creator and
  title, an event key the Manifestation's id. This is data the record already
  holds, now kept beside the id it made.
- `entity-id-v1` (truncation) is right only for an entity whose key names no
  other entity. `palomar.ids` uses the key whenever it is there.
