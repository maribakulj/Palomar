# 0241 — A trade mark is no agent

- Status: Accepted, amended by [ADR 0273](./0273-a-trade-mark-is-a-note-where-nothing-is-made-for-it.md)
- Date: 2027-01-01
- Partially supersedes: [ADR 0058](./0058-a-mention-is-one-occurrence.md)
  (a 723 is the mention of a label),
  [ADR 0199](./0199-every-named-agent-is-stated-in-its-function.md)
  (a label named in a 723 is a body related to the resource)

## Context

INTERMARC 723 names a mark: the label of a recording, the make of a game
console. Palomar had inferred from the data that it was a body, and the graph
and Linked Art related that body to the resource (129 records of the
acceptance sample), one of them a person's name taken for a group's. The BnF
converts it to UNIMARC 716, which the format defines as "Access point — trade
mark". A mark identifies products; who owns it, and what the owner did, is not
said.

## Decision

A mark is read by `palomar.plugins.trade-marks` and by nothing else: no
mention, no E39, no E13. It is a text about the resource, its name followed by
the dates and the qualifier its heading gives:

| | |
|---|---|
| RDF | `F3 —P67i→ E33 —P190→ "Thomson TO7 (1982-1984, ordinateurs)"`, the E33 of type "Trade Mark" |
| Linked Art | a `referred_to_by` statement classified "Trade Mark" |
| MODS | `<note type="trade mark">` |
| Dublin Core, MARC 21 | declared lost, by its native field |

It is no appellation (P1) of the resource: several works bear one mark, and it
names none of them. Dublin Core has no element for it, and the BnF's own writes
none; MARC 21 has one only as the source of a publisher's number (028 `$b`),
which the record does not say it is. The authority number of the mark (`$3`) is
declared lost everywhere: the text is no identified thing.

## Consequences

The E74, E21 and E13 nodes minted for a mark are gone, with their ids. The
audit knows a mark by its type: a body so named, another text called a mark, a
mark left out, is an error.
