# 0284 — A value is judged in its own field

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0015](./0015-loss-model.md), [ADR 0252](./0252-the-audit-holds-an-output-against-tables-of-its-own.md)

## Context

A loss of a canonical value named the canonical field: the code of an INTERMARC
041 `$a frd` or the caption of a 676 `$a` was declared under `:canon/statement-part`. The value was
there, and an institution that looks for the losses of its 041 found none. On the
side of the audit, the targets with no ledger (Dublin Core, MODS, Linked Art) were
held against the strings of the output: a value lost from one field passed as
written when another field had the same one.

## Decision

- A loss of a canonical field also names, under `:loss/native`, the subfields of the
  source its value was read from, by the facts it is about and the field each cites.
  The loss report counts it under the canonical field and under each of those
  (`dx/loss-source-fields`), in the batch and in the streamed report alike. The
  number of losses does not change: one loss, counted under each name it has.
- In a target with no ledger, a source value that a field of another tag has too, and
  that nothing read from its own field holds, is not said by the string it finds: it
  is declared, or the audit refuses the record. What a target says in words
  (`asides`) and, in Linked Art, what its structure says are read from that field.

## Consequences

- The sum of `:by-source-field` is no longer the number of losses.
- A value that two subfields of one field share, or that two fields of one tag share,
  is still judged by the field.
- PROV-O is not held to this: it writes each native value as a statement of its own.
