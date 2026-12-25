# 0118 — A name of no stated kind is no person

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0063](./0063-occurrence-local-agent-identity.md) (the class of a local agent), [ADR 0117](./0117-the-audit-compares-the-kind-of-each-agent.md) (decision 2)
- Applies: [ADR 0115](./0115-a-lido-actor-of-no-stated-kind-is-no-person.md)

## Context

ADR 0115 stopped calling a LIDO actor a person when its type states no
kind. Other sources were still read the old way:
- `mentions/node-class` made a local agent whose mention states no kind,
  and whose authority states none, an E21 Person: a Dublin Core
  `dc:creator`, a MODS `name` with no type, a MARC21 720 with a blank first
  indicator;
- the Linked Art export wrote every creator a `Person` unless its
  occurrence named a group.

Some of those names are not persons. HAL lists collaborations as authors
("ATLAS Collaboration"), and a Dublin Core `dc:creator` can be a body.

The MODS reader did not read `name/@type`, and did not report it lost.
In 300 LoC MODS records, all 452 agent names were of no kind, although
the source typed nearly all of them (1918 `personal`, 766 `corporate`,
16 `conference` across the corpus, against 40 untyped). The MODS export
then wrote every `name` with no type.

## Decision

1. A local agent whose mention states no kind is an E39 Actor, unless its
   authority's `entity-type` states one: `person` gives an E21 Person,
   `corporateBody` or `family` an E74 Group.
2. An E39 Actor may be identified with an authority of any agent type,
   since E21 and E74 are E39s (`identity/agent-types`). Linked Art writes
   no `equivalent` for it, because it writes no actor for it.
3. In Linked Art, a creator of no stated kind is a statement of the
   Creation (`referred_to_by`, Brief Text), as ADR 0117 does for a
   publisher. A creator whose occurrences state a kind is a `Person` or a
   `Group`. The audit no longer accepts a `Person` or a `Group` for a
   mention of no stated kind. A creator of no stated kind that a claim
   identifies with an authority of a stated type is the claim's local
   agent, of that type (decision 1), with its `equivalent` when the export
   rule allows it (`mentions/kind-nodes` gives the nodes such an
   occurrence takes). With no type on either side, the creator is a
   statement and the claim is reported as a loss.
4. The MODS reader keeps a `name`'s `@type` on the name's fragment
   (`:name-type` in its locator). The mention reads its kind from it:
   `personal` a person, `corporate` or `conference` a group, `family` a
   family. The MODS export writes it back from the occurrence's kind: a
   meeting is `conference`, another group `corporate`.
5. A meeting (`mentions/meeting?`) is a MARC21 111, 611 or 711, or a
   MODS `name` of type `conference`. The MARC21 export writes it as a 111
   or 711, with its units in `$e`. Before this change an added meeting was
   a 111. A UNIMARC 71X's first indicator, which UNIMARC defines as the
   meeting indicator, is not read as one. In 60 pages of the BnF corpus,
   the bodies' 712 have 0, but the BnF writes 1 for "Centre international
   Jules Verne", which is no meeting.
6. The audit flags an agent whose kind the record states but the
   re-import of a MARC21 or MODS output reads with none (ADR 0117,
   decision 1, extended).
7. The MARC21 reader puts a 711 `$a` on the floor as an added meeting
   that contributed, as it does a 710 (`:map/marc21-added-meeting-711`).
   Before this change a 711 was a native field only, and the MARC21
   export had nothing to write it from.
8. A bare name that no occurrence of the record gives takes its class
   from the authority's stated type, else E39. When an occurrence gives the
   name, the occurrence's own kind comes first, and the authority's type
   counts only when the occurrence states none.

## Consequences

- No reading or export calls a name a person unless its source says so.
- Linked Art writes fewer actors for Dublin Core and HAL. Each such name
  is now a statement of its activity, with no guessed type.
- Local agent ids of names of no kind change, because the class is part of
  the minted id. ADR 0063 already says those ids are not stable across
  re-imports.
- Linked Art has no actor of no kind. Two creators of one name and of no
  stated kind are two statements, so their two local agents are not
  written.
- Still open: an authority entity of no stated type is still minted as
  an E21 (`reconcile/agent-kind`).
