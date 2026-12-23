# 0068 — The audit measures retention and names the cause of each loss

- Status: Accepted
- Date: 2026-12-17
- Amends: [ADR 0065](./0065-fidelity-is-checked-both-ways.md) (the verdict's
  text and the audit report) and [ADR 0015](./0015-loss-model.md)
  (a loss may name its cause)

## Context

`:faithful` means that nothing was lost without a declaration and nothing
invented. It does not mean that anything was kept. The review of 2026-12-17
(§3.1) converted thirty INTERMARC records of *Madame Bovary* to Turtle: 1 460
values checked, 174 written, 1 286 declared lost, verdict `faithful`, and the
name "Flaubert" in none of the outputs. A reader of the report took
`faithful` for "preserved". The losses were declared with a message saying
the agent was "not expressible in the LRMoo RDF export", which is false:
LRMoo writes a Work's creation and its actor (F27, R16, P14). A declared
loss mixed two different facts: the target has no place for the value, or
Palomar does not write it there. Values dropped while reading the source
(a DC subject, which has no canonical home) did not count at all.

## Decision

1. **A loss may name its cause** (`palomar.diagnostics/loss-causes`):
   `:inexpressible` when the target has no place for the value,
   `:unimplemented` when it has one and Palomar does not write it. A loss
   that names none is `:unclassified`; it stays allowed, and the audit counts
   it apart so the gap is visible rather than guessed.
2. **The audit reports retention**: the values written over the values
   checked plus the losses declared while reading the source
   (`:ingest-lost`, one per loss: a reader's loss names a field, not each of
   its values). `:declared` tallies the reported values by cause.
3. **Core values are named.** A title, an agent or a date (`:canon/title`,
   `:canon/agent`, `:canon/date`) declared lost is listed under `:core-lost`,
   and the verdict's text no longer reads `faithful` alone: it reads
   "faithful as declared … but agent, date, title values are declared lost,
   not written".
4. **The verdict keeps its meaning and its exit codes** (0, 1, 3). Retention
   is a measure, not a threshold: what is enough depends on the target and
   the use, so no number is made a failure here.
5. The LRMoo RDF view's loss is renamed to what it is: "not written by the
   LRMoo RDF view", `:unimplemented`.

## Alternatives considered

- **Flag a conversion that loses a core value.** It would turn the verdict
  into a quality judgement: a IIIF manifest cannot hold a bibliographic
  record without a canvas, and flagging it would say the exporter is wrong
  when the target is. The text says it; the exit code does not.
- **Infer the cause from the loss category** (`:dropped` as unimplemented,
  `:under-specified` as inexpressible). The category says what happened to
  the value, not why; the two do not line up (a 700 added entry could carry
  a relator code; a DC agent of no known role has no element).
- **Count lost values at ingest** rather than losses. The readers declare a
  field dropped, not each value; counting values would need each reader
  changed, for a measure that the losses already bound from below.

## Consequences

- The report of the Bovary case reads: retention 11.9 %, 1 286 declared
  lost, all `:unimplemented`, titles, agents and dates among them, "faithful
  as declared". The gap is Palomar's to close (ADR 0069 for the agents).
- Some loss sites name no cause yet (a few Linked Art object-profile losses);
  they are counted as `:unclassified`, and a site is classified when it is
  next touched.
- A consumer of the EDN or JSON report gets `:retention`, `:ingest-lost`,
  `:declared` and `:core-lost`; existing keys are unchanged.
