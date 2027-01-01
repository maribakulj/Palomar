# 0176 — The audit of an RDF view says what it expects with its own terms

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0142](./0142-the-audit-checks-a-design-and-no-role-loss-excuses-more.md)

## Context

The fidelity audit reads an RDF output and compares its triples with those
the record's assertions call for. It built that expectation with functions of
the exporter: the IRI of a term, which predicates a view expresses, the
language tag of a string, the node of an entity, the CRM super-terms. A
fault in one of them was in the output and in the expectation alike, and the
audit saw none. An independent audit showed it by redefining them: a
Manifestation embodying its Expression written as the Work's realisation was
called faithful on 40 records of 40, and dropped notes on 20 of 20.

A second fault hid behind the first. An exporter that wrongly leaves out a
predicate, a note or an identifier also declares it lost, in the same
condition, and the audit took the loss for an account of the absence.

## Decision

`palomar.fidelity.rdf-standard` holds the audit's own statement of these
terms, from CIDOC CRM 7.1, LRMoo 1.0 and the ADRs that set the shape of the
view, and the named graphs of a dataset and their classes. Of the exporter's
namespace the audit uses only the base IRI a run is configured with; what it
still shares with the exporter elsewhere is listed below.

What a view expresses, it cannot declare lost. The audit already flagged each
triple no assertion explains (`invention-audit`); it now also requires each
triple the assertions call for (`omission-audit`), in the graph of their
status:

- a relation the audit's table has a term for in that view is present or
  unaccounted for, whatever loss names it (the pure CRM view has none for a
  RiC-O relation, whose loss stands);
- so are the notes and identifiers of a record of one Manifestation;
- so is any string, date or other literal on a predicate the view expresses;
- each entity a view describes has every class of its kind, and the additive
  CRM view writes a relation under its own term and the CRM one.

## Consequences

- A change of the view's terms is made in two places, on purpose: a change
  made in one is flagged by the audit.
- The table is written by the same project as the exporter. It catches a
  slip in one, not a misreading of the standard made in both; that takes an
  outside oracle, or a reader of the standard.
- The identity relations between agents (`palomar.identity`), the splitting
  of a value and the field coverage of `export-coverage` are still shared,
  as are which actor an agent is (`agent-ids/actor-nodes`), which fragment a
  language qualifies (`qualified/values`) and what a status means
  (`model/in-force?`, `pending?`): a fault there is not seen.
- Two independent reviews led here: one showed the shared functions, the
  other, of this change's first version, that an omission was still excused
  by its own loss for titles and dates, and an untyped time-span not seen.
- Linked Art's losses are still computed from its own output; a ledger
  (ADR 0168) is what that target needs.
