# 0131 — A record the target cannot write is counted refused

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0122](./0122-one-record-does-not-decide-the-batch.md) (a conversion that writes no record fails)

## Context

A conversion reports how many records it converted. It counted the
records it handed the target, not the records the target wrote. Some
targets cannot write a record. MARC 21 needs a type of record in its
leader (ADR 0081): a MODS or Dublin Core record states none, and a
museum object of no type MARC 21 has a code for has none either. The
renderer then writes nothing and declares the loss.

A MODS file converted to MARC 21 thus reported "(1 record converted)",
exited 0 and published an empty collection. The review of 2026-12-26 asked
that a conversion whose target refuses every record fail. It also asked
that the counts of records imported, processed and exported be told apart.

## Decision

1. `export-records` counts the documents it writes (`:written`). A record
   the target renders to nothing is refused, and its loss stays declared.
2. `convert` and `convert-stream` give `:records`, the records written, and
   `:refused`, the records the target refused.
3. The command line reports the refused records. A conversion that writes no
   record fails, exit 3, and publishes nothing (ADR 0122). This now includes
   a conversion whose target refused every record.

## Consequences

- "N records converted" means N records written to the target.
- The campaign keeps the three counts apart for each page: records read,
  records the conversion processed, and records written.
- Tests: `palomar.refused-records-test`.
