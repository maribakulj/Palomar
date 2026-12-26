# 0127 — Records of one identifier are sorted before any is written

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0122](./0122-one-record-does-not-decide-the-batch.md)
  (two records of one identifier)

## Context

ADR 0122 found that two records of one conversion with one identifier
merge into one resource, their statements mixed. It flagged each record
after the first as not valid, and a guarded conversion withheld that
record. An ordinary conversion still wrote both, merged. A guarded one
wrote the first, though nothing says the first is the right one.

The second review of 2026-12-26 asked that a conversion never publish
different records under one identity, guarded or not. Strictly
identical duplicates may be told apart, and batch and stream must agree.

## Decision

1. Before any record is written, the records of one identifier are
   compared by what they state. The digest covers their assertions
   (subject, predicate, value) and their entities (id, kind), in no
   order and without provenance, since provenance names the place where
   each was read (`convert/content-digest`).
2. **Collision.** Records of one identifier that state otherwise are a
   collision. None of them is written, in any mode. The result lists the
   identifier and the records' places in the document (`:collisions`).
   The CLI reports each as an `error:` line.
3. **Repeat.** A record that states what an earlier record of its
   identifier states is a repeat. The first is written, once
   (`:repeats`), and the CLI notes it.
4. **Stream from a file.** The CLI first reads the file through for the
   identifiers that different records share (`convert/identity-census`).
   It then streams the file and withholds every record of those
   identifiers. Batch and stream write the same records.
5. **Stream read once (a pipe, or `convert-stream` with no census).** A
   record that differs from an earlier record of its identifier refuses
   the conversion: the earlier record is already written. Nothing is
   published.
6. A conversion whose every record is withheld writes nothing, exits 3
   and publishes nothing (ADR 0122).
7. **Commands that read and do not convert.** `inspect`, `reconcile` and
   `curate` read the same records. A collision refuses them, exit 2, with
   the same `error:` lines, as they cannot tell which record the
   identifier names. A repeat is read once and noted. Before, they
   dropped those records unsaid.

Each identifier is kept in the stream as a 64-bit digest, with the
digest of its record's content and its place.

## Consequences

- `:record/duplicate-id` is no longer a diagnostic of a convert record.
  A guarded conversion has no duplicate left to quarantine.
- OAI and LIDO still flag a repeated identifier at import
  (`:oai/duplicate-id`, `:lido/duplicate-id`), as a warning.
- The streaming tests that cycle a corpus give each cycle its own
  identifiers. A repeated record is written once, and those tests
  measure scale, not repetition.
- Tests: `palomar.robust-batch-test`:
  `two-different-records-with-one-identifier-are-not-written` and
  `a-record-repeated-identically-is-written-once`;
  `palomar.plugins.lido-test/a-duplicate-record-id-is-reported`;
  `palomar.reconcile-cli-test/reconcile-refuses-what-it-does-not-know`.
  Reconciliation no longer reports "the batch names mention … twice" for
  a record given twice: the record is read once.
