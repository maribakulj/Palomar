# 0090 — A guarded conversion writes only what the audit vouches for

- Status: Accepted
- Date: 2026-12-23
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (decision 3, safety before loss; the perimeter)

## Context

The campaigns measure the fidelity audit on the corpora Palomar was tested
against. Every target was faithful on every record of the eleven corpora
(V2, V3). A user converts other records, though. On those records, a
reading Palomar gets wrong is found only if someone runs the audit.
`palomar audit` judges a whole conversion, but it writes nothing.
`palomar convert` writes everything, flagged or not. So the user had to
choose between a conversion they could not check and a check that gave
them nothing to publish.

## Decision

1. `convert` takes `:guard? true` (`palomar convert --guard`). Each record
   is audited as `convert` writes it: facts only unless
   `:with-proposals?`, under its `:base-iri`, with the import's losses
   counted as reported.
2. A record is quarantined, not written, when any of these holds:
   - the conversion is outside the V1 perimeter (`:outside-perimeter`);
   - no target of this conversion describes a resource of its type
     (`:not-described`), as with a MARC authority record (ADR 0088), or a
     LIDO object sent to MODS;
   - it is not valid (`:invalid`);
   - the audit flags its output (`:flagged`);
   - the audit cannot check it (`:unchecked`). What was not checked is not
     vouched for.
3. The other records are written exactly as an unguarded conversion writes
   them. The result's `:quarantine` lists each quarantined record with its
   reasons, and at most five of the facts the audit could not account for.
   The CLI report names each one. A streamed conversion quarantines the
   same way, record by record: it hands each quarantined record to
   `:quarantine`, with its place in the stream.
4. Without `:guard?`, nothing changes.

## Consequences

The guard is measured on the first page of four corpora: LoC MARC 21, BnF
INTERMARC, HAL DC and Städel LIDO. Each page was written to MODS, Linked
Art and Turtle; LIDO, which MODS does not describe, went to Linked Art and
Turtle only. No record was quarantined on any of these pages, and each
guarded output was identical to its unguarded output. A guarded conversion
took 1.0 to 2.1 times as long to MODS and Linked Art, and 3.3 to 4.0 times
as long to Turtle, whose audit re-reads the graph. These times come from a
single run in one JVM, so they include its warm-up.

A guarded conversion publishes no record the audit flags. An error of
Palomar's reading reaches a guarded output only where the audit misses it
too. Losses are not errors (ADR 0079): a record whose
losses are all reported is written.

The guard checks what the audit checks. A value that the source itself
carries wrong is written: a stray character in a source field (E1) is
written as the field gives it. The guard does not run the output
invariants of ADR 0081 (control characters, NFC, schema validity); the
tests and each campaign check those, on every output.
