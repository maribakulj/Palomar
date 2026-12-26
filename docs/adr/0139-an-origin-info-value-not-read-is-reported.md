# 0139 — An originInfo value the MODS reader does not read is reported

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0015](./0015-loss-model.md) (the loss model)

## Context

V1 promises that what Palomar does not write, it declares lost. The V10
oracle compares the LoC's MARC of each LoC MODS record with Palomar's
reading of that MODS. It found 836 agents and 53 dates that Palomar
neither read nor reported: silent losses.

The MODS reader read an `originInfo`'s `publisher`, its dates issued and
created, and a `dateOther` of a stated event or of none. It reported
nothing else of it:
- `agent`, the publisher of MODS 3.8, which the LoC writes 1,506 times in
  1,500 records (against 31 `publisher`);
- `place`, `edition`, `issuance`, `frequency`;
- `copyrightDate` and `dateCaptured`;
- a date's machine form beside its transcription.

## Decision

Each value of an `originInfo` child that the reader does not read is an
import `:loss/dropped`, with the value. Its source field is
`:mods/originInfo-<element>`.

Reading `agent` as a publisher is new coverage. It comes after V1, under
the same controls.

## Consequences

- On the 1,500 LoC MODS records, the silent agents fall from 836 to 22
  and the silent dates from 53 to 0.
- The 22 remaining agents are names inside a `relatedItem`. That element
  is reported lost whole, without its values.
- Every LoC MODS record reports more losses. No value written changes.
- Tests: `palomar.mods-origin-loss-test`, `palomar.plugins.mods-test`.
