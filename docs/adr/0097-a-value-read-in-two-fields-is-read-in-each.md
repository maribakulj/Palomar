# 0097 — A value read in two fields is read in each

- Status: Accepted
- Date: 2026-12-23
- Amends: [ADR 0083](./0083-a-unimarc-name-is-read-within-its-field.md)

## Context

ADR 0083 reads a UNIMARC person's name within its field: `$a, $b` of one
700, 701 or 702 (`:mapping/combine-within :field`). The mapping groups a
record's values by the field they were read in, which it takes from the
fragment their evidence names.

A record's values are a set of triples. Two fields with the same `$a`, the
702 "Boydell, Josiah" and the 702 "Boydell, John" of BnF cb47277720g, give
one triple `[record :unimarc/f702_a "Boydell"]` with two attestations, one
per field. The grouping took the first fragment of the first attestation
only, so the second field was never a group: "Boydell, John" was read as
no agent, and nothing was reported. Its relator went to the field that
was read: a third 702 "Boydell, John" with relator 070 (author) gave
Josiah Boydell the relator `aut`. The MODS and DC audits flagged the
forename "John" as unaccounted; the RDF and Linked Art audits, which
check what the canonical floor states, did not.

On the BnF UNIMARC corpus, 11 of 2,532 records have two 7XX of one `$a`
with different `$b`: 12 persons were not read.

## Decision

A value is read in every field its evidence names. The per-field grouping
takes every fragment the anchor value's attestations name, one group per
fragment, and each group keeps only the values, and the attestations,
of its own field. A value read without evidence still joins on its
subject.

## Consequences

The 12 persons are read, each with its own relator. A name repeated in two
fields of one record is two groups with the same value; they place one
agent per field, as two fields of different names did.
