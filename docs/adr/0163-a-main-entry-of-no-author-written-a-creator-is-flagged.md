# 0163 — A main entry of no author written a creator is flagged

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md), [ADR 0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md)

## Context

ADR 0119 and 0153 write a main entry whose coded functions make it no
author (an editor, a publisher, an engraver, an illustrator) a
contributor in Dublin Core and MODS, and report the change. The floor
keeps the field's role, creator. The re-import audit compared an output
with the floor: a Dublin Core or MODS output that wrote such a name a
creator matched the floor's fact and was faithful. A unit test held that
choice. An output could thus assert that "J.F. Jarvis, Publishers"
(`110 $4 pbl`) made the content, the statement ADR 0119 avoids, and the
audit would not see it.

The mutation campaign on the V13 control lot showed it: the operator that
writes every `dc:contributor` a `dc:creator` was not caught on 16 records
(14 BnF UNIMARC, 1 BnF INTERMARC, 1 Library of Congress MARC 21), each a
main entry of such a function.

## Decision

For a target that writes a creator by its field in the role its coded
functions give it (Dublin Core and MODS, `agents/written-role`), a name
that is a creator by its field only in occurrences whose written role is
contributor, read back a creator, is an unaccounted fact: the output is
flagged. A name that is also an author's (another occurrence a creator
by its functions) is not.

## Consequences

The audit holds Dublin Core and MODS to the role they declare they write.
The floor, MARC 21 and Linked Art are unchanged.
