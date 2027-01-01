# 0252 — The audit holds an output against tables of its own

- Status: Accepted
- Date: 2027-01-01
- Extends: [ADR 0176](./0176-the-audit-of-an-rdf-view-has-its-own-terms.md)

## Context

The audit of Linked Art, MODS and Dublin Core computed what it expects with the
functions the exporters use: what a date is of, whether a name distributes, the
kind of a number, what a subject is to the resource, what it is made of, who made
it. A fault of one of them was in the output and in the expectation alike.

## Decision

`palomar.fidelity.standard` holds the audit's own tables, written from MARC 21,
UNIMARC, the BnF's INTERMARC and RDA: marks of dates, formulas of no name, kinds
of number by field, relation of a subject by field, contents by leader and coded
type, functions that make nothing of the content. It reads the claims of an
output by its structure, finds the fields of the source that hold their text,
and refuses a claim they all contradict (`:misattributed`, with a reason).

It is no second converter: it never says what should have been written, and
judges no claim whose text it finds in no field.

It also refuses a title marked as supplied that the source neither brackets nor
says the cataloguer made, and a performance carried out by an agent of no
performer's function or without its dates.

`audit` and `convert --guard` give one verdict: what a record's audit finds
misattributed is in the result of `audit` for every target.

The MARC 21 audit has its own table of the indicators a note may have, and keeps
a MARC 21 source's own.

## Consequences

- Each table is tested by a fault put in the shared function
  (`palomar.source-contradiction-test`).
- A rule of these subjects is written twice, and a change to one that
  contradicts the standard is refused by the other.
- What stays unseen is in [`guarantees.md`](../guarantees.md).
