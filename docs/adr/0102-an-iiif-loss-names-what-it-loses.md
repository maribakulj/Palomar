# 0102 — An IIIF loss names what it loses

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0015](./0015-loss-model.md) (as the IIIF importer
  applies it)

## Context

The IIIF importer reported two of its losses once per manifest, with no
value:

- one loss per type of painted body that is no Image (Sound, Video, a
  `SpecificResource` region);
- one loss for every `metadata` entry whose label or value holds several
  strings, of which it keeps the first.

The V5 re-reading of the 39 Presentation 3 manifests found 15 facts that
Palomar does not write: 11 painted bodies and 4 metadata strings. Each
loss was reported, but none named the body or string it was about. A
reader of the loss report could not tell which video or which
alternative title was left out. A tool could not match the loss to the
fact either.

## Decision

The importer reports one loss per painted body that is no Image, naming
its id when it has one. It also reports one loss per string a `metadata`
label or value holds beyond the one kept, naming the string (`:value`).
The categories are unchanged: `:dropped` for a body, `:coerced` for a
metadata entry.

## Consequences

Each of the 15 facts is now named by a loss. A loss with a value accounts
only for that value in the fidelity audit. These values are not natives,
since the importer never reads them, so no written value loses its
account.
