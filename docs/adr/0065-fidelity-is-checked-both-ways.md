# 0065 — Fidelity is checked both ways

- Status: Accepted
- Date: 2026-12-14
- Extends: [ADR 0033](./0033-loss-taxonomy-and-relation-fidelity.md) (relation
  fidelity) and the occurrence-level fidelity audit (audit S11/S12)

## Context

The fidelity audit (`palomar.fidelity`) looked one way: for each value of a
record, is it in the output, or reported lost? It looked for strings. An
exporter could therefore pass while it wrote an author as a subject, a date
under a note, a material as a technique (the string is there), or while it
wrote a fact no record states (nothing checks the output against the record).
Turtle and TriG were not checked at all. The audit of 2026-12-14 (R2, R5)
showed both, and the remediation's mutation harness (B1) made each a test:
an exporter wrapped in a mutation the audit had to see.

## Decision

1. **The audit checks both ways.** From the record to the output, a value is
   present only *in its role*; from the output to the record, everything the
   output states must be explained by the record. What is not is `:invented`.
2. **A role is read with the target's own structure**, never with the
   exporter's rules:
   - the RDF targets (N-Triples, CRM, CRM-only, N-Quads, Turtle, TriG,
     JSON-LD) are parsed back into triples (`palomar.plugins.lrmoo.rdf-read`
     for the last three, Apache Jena as the test oracle) and checked triple by
     triple: subject, predicate (or the super-property a CRM view writes),
     value; a dataset's graphs each by the assertions of its status;
   - DC, MODS and MARC21 are re-imported by Palomar's own reader for the
     format and compared by canonical field (`:canon/agent`, `:canon/title`,
     …), under `:roles`;
   - Linked Art, not rendered from the RDF view and with a remote context, is
     read by the paths of its model (`produced_by/carried_out_by`, `made_of`,
     `classified_as`, a VisualItem's `represents` and `about`, …) and compared
     with the CIDOC-CRM paths the record states, under `:roles`.
3. **Only a loss that names the value excuses a misplaced one.** A value-less
   loss (a role the format does not carry) says the role is gone, not that the
   name may be written under another field.
4. **The verdict has three values**: `:faithful` (nothing unaccounted, nothing
   invented), `:flagged` (anything unaccounted or invented, values, relations
   or roles) and `:unchecked` (the target, or a part of the check, could not be
   read back). An audit that could not look is not a pass. The CLI's `audit`
   verb exits 0, 1 and 3 for them; `palomar.api/audit-verdict` and
   `format-audit` give the verdict and its rendering.
5. **The mutation harness is the audit's own test.** Every mutation of B1 is
   seen (`expected-red` is empty). A mutation the audit cannot see is added to
   `expected-red`, pinned as unseen, never skipped.

## Consequences

- An exporter bug that keeps the strings but changes what they mean is now a
  failing audit, on every fixture the suite runs.
- The audit depends on Palomar's own readers for DC, MODS and MARC21. That is
  not an independent check (decision 6 of the remediation plan accepts it):
  each reader is tested on real fixtures, and the RDF readers are checked
  against Jena.
- The generated round trip of B3 found two Turtle writer bugs (a local name
  compacted that Turtle cannot hold, an undeclared subject prefix); both are
  fixed.
- Known limits: intermarc-ng → MARC21 writes no 001, which the MARC21 reader
  requires, so its roles are `:unchecked`; Linked Art roles are checked for
  museum objects (the roles of a text's Linked Art are its string audit's).
