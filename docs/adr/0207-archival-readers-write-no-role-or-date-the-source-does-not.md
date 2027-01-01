# 0207 — The archival readers write no role and no date the source does not state

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0045](./0045-ric-o-projection.md), [ADR 0050](./0050-marc21-for-archives.md), [ADR 0051](./0051-marc21-authority-for-eac-cpf.md)

## Context

Every name of an EAD `origination` was a creator, a collector included. A
component inside an item made its parent a second, empty RecordSet beside the
item's Record. An EAC-CPF agent known by its death alone was written as born
that year (`046 $f`), and of several `entityId` or `biogHist` one was read.

## Decision

- A name whose `role` or `relator`, or else whose origination's `label`, says
  a collector is a `rico:hasCollector`, a contributor in Dublin Core and a
  `720 $e collector`. One of another stated role is a provenance
  (`rico:hasOrganicOrFunctionalProvenance`) and a contributor. With no role
  stated, it stays the creator.
- What an item holds is a `rico:Record`, a constituent of the item's.
- A `head` is no part of a note. A `unitdate` inside the `unittitle` is the
  unit's date when the `did` has no other.
- EAC-CPF dates keep their form: a range is `from/to`, a lone end `/1885`, a
  `046 $g`. One date of no stated nature is coded neither as a beginning nor
  as an end: it stays in `678`.
- Every `entityId` and `biogHist` is read; the first `entityId` that is an
  IRI names the agent. When no name is said authorized, the first is still
  the heading, and the report says the record does not say so.

## Consequences

The values of `existDates` change from `1802 1885` to `1802/1885`. EAD and
EAC-CPF stay experimental: read on a few fixtures, with no corpus.
