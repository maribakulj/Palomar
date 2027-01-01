# 0251 — Nothing is said of an agent whose name is out of force

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0201](./0201-a-claim-taken-out-of-force-takes-what-rests-on-it.md)

## Context

A curator who rejects the name of an agent rejects the agent. But the exporters
read who made the resource from the source's fields, which still hold the name:
Linked Art wrote the creator, and RDF an actor of no name with a function, a
birth and a death. MARC 21 wrote a corrected name of a BnF record as its source
gave it.

## Decision

- What a record says of its agents is read in one place, `mentions/mentions`. An
  occurrence whose `:canon/agent` claim is rejected, superseded, retracted, or
  withheld from the export is not there, and so has no name, function or dates
  in any target. `model/filter-assertions` keeps what it left out as metadata
  (`model/dropped`), so that a name taken out is told from one never read.
- When another claim gives the name of the same field, the agent has that name.
- A subfield whose own claim is out of force (the life dates) is not read
  either.
- A claim that rests on the agent's node goes with its name (`curate`).
- MARC 21 writes a heading in the parts of its source only when they give the
  name in force; a corrected name is whole in `$a`.

## Consequences

- A corrected name loses the form of its parts in MARC 21 (its numeration, its
  dates).
