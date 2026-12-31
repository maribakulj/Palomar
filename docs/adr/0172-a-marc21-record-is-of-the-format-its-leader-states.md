# 0172 — A MARC 21 record is of the format its Leader states

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0088](./0088-an-authority-record-is-no-description.md)

## Context

ADR 0088 reads INTERMARC and UNIMARC authority records with no bibliographic
meaning. A MARC 21 one was still read as a description: the person a 100
establishes became the creator of a resource, in Dublin Core and the graphs,
and the audit found it faithful. MARC 21 states a record's format in
Leader/06: `z` authority, `w` classification, `q` community information,
`u`, `v`, `x` and `y` holdings.

## Decision

The MARC 21 spoke gives each record the kind its Leader/06 states. Those of
the four other formats keep their floor and are projected as no description;
no record target writes them, as ADR 0088 decides for authority records. Any
other value is a bibliographic record, as before.

## Consequences

A file of authorities is refused by the bibliographic targets, naming what it
holds; in a mixed file the guard withholds those records and writes the rest.
Reconciliation reads MARC 21 authorities by its own reader and is unchanged.
