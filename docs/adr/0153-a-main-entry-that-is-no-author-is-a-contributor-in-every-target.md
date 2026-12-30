# 0153 — A main entry that is not an author is a contributor in every target

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md) (which functions keep a main entry a creator)

## Context

ADR 0119 wrote a main entry a contributor in Dublin Core and MODS only
when its every coded function says it made none of the content (an
editor, a translator) or that its part is presumed. An illustrator, an
engraver, an arranger in a 100 stayed a creator there, as "making some of
the content". Linked Art and the CRM graph name as the text's creators
only its authors (ADR 0072, `agents/author?`): `100 1_ $a Roe, Richard,
$4 ill` with a `700 $e author.` was a creator in Dublin Core and MODS, and
in Linked Art the 700 was the text's one creator while Roe was dropped.
The final independent review raised the contradiction between targets
(B3). The plan arbitrated: a less precise statement is better than a
contradiction between targets.

## Decision

A main entry whose coded functions do not make it an author is written a
contributor by Dublin Core and MODS, as by every target that names a
creator: `agents/creation-unasserted?` holds for a creator by its field
that codes at least one function, when no function is an author's
(`author-relators`) and it is not a presumed author (every code of a
scheme Palomar does not read, ADR 0072), or, as before, when every function
says it made none of the content or that its part is presumed (ADR 0119).
A main entry with no coded function, or with an author's function, stays
a creator. An engraver, an illustrator, an arranger in a 100 is now a
contributor in Dublin Core and MODS. The floor and MARC 21 keep the
field's role, and the change stays reported (ADR 0119, point 3).

## Consequences

Where the BnF's Dublin Core writes an engraver's main entry a creator, the
oracle finds Palomar's contributor less precise (`role-weaker`), not
contrary.
