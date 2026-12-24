# 0110 — An agent's authority record and identifier are kept and written

- Status: Accepted
- Date: 2026-12-24
- Extends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md)
  (what a heading attests is kept on the floor),
  [ADR 0109](./0109-a-mods-name-s-marc-relator-code.md) (a MODS name read
  on its own fragment)

## Context

A MARC-family heading links its name to an authority record. It may also
identify the agent itself:

| Format    | Authority record    | The agent itself |
|-----------|---------------------|------------------|
| MARC 21   | `$0`                | `$1` (a URI)     |
| UNIMARC   | `$3`                | `$o`             |
| INTERMARC | `$3`                | `$1`             |
| MODS      | the name's `@valueURI` | `nameIdentifier` |

The Library of Congress's MODS of a MARC record writes the same split: a
`$0` URI as `@valueURI`, a `$1` as `nameIdentifier`.

Palomar read these subfields only to reconcile agents
(`mentions/field-ids`, `mentions/authority-record`). It did not keep them
on the floor, and no target wrote them. Even MARC 21 to MARC 21 lost a
`$0`. In 300 records of the losses measure, every target reported lost:

- 194 identifiers of BnF INTERMARC records;
- 347 of BnF UNIMARC records;
- 50 of LoC MARC 21 records.

The DNB writes several `$0` per heading, such as `(DE-588)118554727`,
`https://d-nb.info/gnd/118554727` and `(isni)…`. The MODS reader did not
read `@valueURI` or `nameIdentifier`, and did not report them either. That
was a silent loss.

## Decision

1. Two canonical coords qualify `:canon/agent`, each holding the source's
   own value as written (trimmed), not a reconciled identifier:
   - `:canon/agent-authority` is the authority record the source controls
     the name by: a MARC 21 `$0`, a UNIMARC or INTERMARC `$3`, a MODS
     `@valueURI`.
   - `:canon/agent-id` is an identifier of the agent itself: a MARC 21
     `$1`, a UNIMARC `$o`, an INTERMARC `$1`, a MODS `nameIdentifier`, a
     IIIF Agent's `id` (as before).

   They are kept apart because the sources keep them apart. A `$1` written
   as a `$0` would say that a person's URI is an authority record.
2. A normalise step (`palomar.plugins.agent-ids`) reads them from each
   agent occurrence's field. It states them, asserted and evidenced by
   that field, on the agent's canonical fragment, as the relator step
   states relators. Some fields name no agent of the resource, such as a
   copy's former owner. They have no agent fragment, and none of their
   identifiers is stated. Nor is one of a MARC 21 name/title entry (`$t`):
   there `$0` and `$1` identify the work.
3. A MODS name with an `@valueURI` or a `nameIdentifier` is read on its own
   fragment, as a name with a relator code is (ADR 0109). Two mapping
   rules lift them: `:map/mods-name-authority` and
   `:map/mods-name-identifier`.
4. Writers:
   - MARC 21 writes each authority as a `$0` and each URI id as a `$1`.
     The value is written as the source has it, so a UNIMARC `$3` is a bare
     `$0`, as a subject's `$3` already is.
   - MODS writes the first authority that is a URI as `@valueURI`, and
     each id as a `nameIdentifier`.
5. What a target cannot place stays reported, by its value:
   - In MARC 21, an id that is no URI, which a `$1` cannot hold, and a
     publisher's identifiers, because a 260 `$b` has none.
   - In MODS, an authority that is no URI, a second URI (a `name` has one
     `@valueURI`), and a publisher's identifiers.
   - Dublin Core, the RDF views and Linked Art do not write them yet. The
     coverage report reports them lost.
6. The audit treats an agent's authority and id as it treats a relator: a
   fact of one agent, keyed by the agent's name (`canonical-facts`). The
   native subfields are lifted to them (`agent-ids/native-targets`), value
   by value. A name/title entry's `$0` is not lifted, and its own native
   value still counts.

## Consequences

- Authority links round-trip through MARC 21 and, for URIs, through MODS.
- Reconciliation is unchanged. It still reads its ids from the source
  field, under its own normalisation.
- The RDF views can write these identifiers as the subject's own id is
  written (ADR 0108). That is a separate decision.
