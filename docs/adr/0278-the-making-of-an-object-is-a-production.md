# 0278 — The making of an object is a production

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0271](./0271-a-made-thing-is-no-manifestation.md)

## Context

A prop, a coin or a medal is an E22. Who made it, where and when was only the text of
its production statement.

## Decision

1. Its making is an E12 Production: `P108i_was_produced_by`, with its time-span (P4), its
   place (P7) and its makers (P14). Linked Art has it in `produced_by`.
2. Only the field of the production states it. An object with no known maker, place or date has none.
3. A maker is one by the rule of names of ADR 0275. An agent's heading keeps its
   own function, and is not taken for the maker.
4. The audit reads the production back from the graph and from Linked Art and compares its dates,
   places and makers with the field.

## Consequences

The transcribed production statement remains a text about the object.
