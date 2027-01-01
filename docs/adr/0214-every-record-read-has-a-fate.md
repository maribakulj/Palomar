# ADR 0214 — Every record read has a fate

- Status: Accepted
- Date: 2027-01-01

## Context

A conversion exited 0 as soon as it wrote one record: 99 of 100 quarantined,
or 9 of 10 without an identifier, was a success. The report said it in prose,
the manifest did not. `report`, `validate` and `conformance` passed files that
`convert` withheld records of, and a full disk behind stdout was a success.

## Decision

`convert/account` gives each record read one fate: written, repeated, deleted
at the source, or withheld (`unidentified`, `collided`, `no-metadata`,
`quarantined`, `refused`). `:read` is their sum. The report, the manifest
(`:account`) and the exit code come from it:

| exit | meaning |
|---|---|
| 0 | every record of the document is in the output, repeats one that is, or is deleted at the source |
| 4 | the output is published, and some records were withheld |
| 3 | no record was written, and nothing is published |
| 2 | error, a write to stdout that failed and an input too deeply nested included |
| 1 | the whole conversion is refused (`--fail-on-invalid`, `--require-provenance`) |

Exit 4 was for shared identifiers only (ADR 0127). `report` exits as `convert`;
`validate` and `conformance` count an error for what they could not check. An
OAI-PMH page that continues elsewhere says so, with its token; that is the
harvester's to follow, so it changes no exit code. The library refuses a
request key it does not know, as the CLI does (ADR 0174).

## Consequences

A guarded run that quarantines a record exits 4, not 0. A script that treats
any non-zero code as a failure must now accept 4, or look at what was
withheld, which is the point.
