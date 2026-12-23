# 0092 — A source field written through its canonical twin is written

- Status: Accepted
- Date: 2026-12-23
- Extends: [ADR 0091](./0091-the-record-s-own-fields.md) (the loss tally),
  [ADR 0068](./0068-retention-and-the-causes-of-loss.md)

## Context

The losses plan (L2) asked first why the DNB's 653 keywords, which
Palomar reads, are not written in RDF. The L0 measure of ADR 0091 counted
7,455 of them lost on 300 records. They are written. Each is a subject
the view links to the Expression, under its own label. Two things said
otherwise:

- **The loss report.** The RDF view reported every predicate outside its
  own vocabulary as dropped: "`:marc21/f653_a` is not written by the
  LRMoo RDF view". It made two exceptions only: a linked subject's claims,
  and an agent written as an event's actor. So a 245 `$a` was reported
  lost although the view writes its value as the title of the Work, the
  Expression and the Manifestation. So were the floor's title and date,
  which the view writes on the WEMI entities and on a time-span.
- **The audit.** An RDF output is checked node by node, so a value counts
  as present only on its own subject. A native fact's subject is the
  record, and its value is written on another node, the one of the fact
  the native is read into. The audit found the value absent, took the
  false loss as its account, and counted it reported.

On 50 DNB records, 162 losses of canonical predicates were reported though
the audit found every value present. The L0 measure thus understated the
RDF retention: 0.30 for the DNB, where it is 0.44 on 100 records.

## Decision

1. A native fact is written by the RDF view through its **canonical
   twin** when three things hold:
   - the twin is read from the same source fragment, into a field the
     native is lifted to (`export-coverage/native-targets`);
   - the twin has the same value. For a native that a mapping joins with
     others, such as INTERMARC 100 `$a` + `$m`, the twin holds the value
     as a word of its own;
   - the twin is itself written.
2. The view writes a canonical fact where the audit looks for it:
   - a title as a string of a Work, an Expression or a Manifestation;
   - a date as a string of a time-span;
   - an agent as an event's actor;
   - a subject on its linked node.
3. The view's loss report no longer reports a predicate whose every value
   it writes, by decision 1 or 2. A predicate with one value not written is
   still reported, as before.
4. The audit counts a native fact present in an RDF output when its twin
   is present there. A twin the output does not write writes nothing: the
   native fact is then lost, and with no loss naming it, unaccounted.

## Consequences

The loss report of the RDF targets says less that is false. The audit
measures RDF retention as it measures the string targets', where a native
value written anywhere in its field already counted as present.

The rule is applied to the RDF view only. Linked Art and MODS report some
written fields lost too (`marc21/f245_a`, `marc21/f653_a` in Linked
Art). Their audit is by string, so their retention was not understated,
only their loss report. It is left for the Linked Art pass of L2.

A native fact is never written by a twin that the view does not write: a
twin dropped from the graph leaves the native unaccounted, and the audit
flags the output (`palomar.written-through-twin-test`).
