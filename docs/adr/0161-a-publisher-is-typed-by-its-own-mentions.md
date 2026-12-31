# 0161 — A publisher is typed by its own mentions

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0117](./0117-the-audit-compares-the-kind-of-each-agent.md), [ADR 0118](./0118-a-name-of-no-stated-kind-is-no-person.md)

## Context

ADR 0117 and 0118 write a publisher whose source states no kind as a statement of
the Linked Art Publishing activity, and one whose kind is stated as its
`Group` or `Person`. The Linked Art export took that kind from any mention
of the same name. A MODS record naming the Wallraf-Richartz-Museum as its
corporate author and, in `originInfo`, as its publisher wrote the
publisher a `Group` on the author's kind, and with no `id`, since the
publisher has no node of its own: the document failed the Linked Art
schema (`/used_for/*/carried_out_by/*`). One name is no identity (ADR
0133): the author's kind says nothing of what the publisher is. The V13
control lot showed it, in one DNB MODS record of 298; no Linked Art
document of the development corpora had such an actor.

## Decision

A mention types a publisher only when its name is no other agent
occurrence's than a publisher's, and only with the node of that mention:
the publisher is then that `Group` or `Person`, with its `id`. Otherwise it
is a statement of the activity, as ADR 0118 writes a publisher of no
stated kind. No actor is written without its node.

## Consequences

A publisher named like an author of the record is a statement in Linked
Art; a publisher whose own source states its kind is an actor with its
node.
