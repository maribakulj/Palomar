# 0099 — Two rules of one field place their values by occurrence

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0021](./0021-responsibility-kind-and-extent-qualifiers.md), [ADR 0086](./0086-a-marc21-value-of-another-resource.md)

## Context

A mapping with a constant qualifier (`{:value :contributor :as :canon/role}`)
places each value on a fragment minted from the native predicate, an index
and the coord: `[anchor idx coord 0]`. The index was the value's rank
among the rule's own matches.

Since ADR 0086 two rules read MARC21 700 $a (and 710 $a): the added entry
(no $t), and the analytical name/title entry (second indicator 2, a $t).
Each counts its matches from 0. On a record with both, the first
analytical entry's name was minted the fragment of the first added entry's
name: one fragment held two names, and the relators read from the added
entry's field went to both. Library of Congress record 18924851 made
George Herbert, its author, the editor of his own poems, as John Drury is.
119 of the 4,000 Library of Congress records have both kinds of entry;
none of the DNB's 3,000.

The audit flagged the record in one of the five targets checked. The V5
oracle found it: the relator `edt` for Herbert is in neither the source
nor the Library of Congress's MODS of it.

## Decision

A rule with a `:mapping/where` places each value by the first occurrence
of the native field it takes the value from (the `:occurrence` of the
field's fragment), not by its rank among its matches. Two rules of one
field partition its occurrences, so their fragments are apart. A rule
without `where`, which takes every occurrence, keeps its rank, and its
ids.

## Consequences

Each field's name is its own agent, with its own relators. The fragment
ids of 700/710 added entries change where an earlier occurrence was a
name/title entry; nothing refers to them across records.
