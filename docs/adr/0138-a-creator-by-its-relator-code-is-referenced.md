# 0138 — A creator that only its relator code makes one is referenced

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0133](./0133-a-linked-art-actor-is-referenced-by-its-record-s-own-node.md) (a Linked Art actor is referenced by its record's own node)

## Context

The Linked Art schema check of the V10 campaign rejected 8 of 1,500 LoC
MODS documents: a Creation's actor with no `id`.

Each is a MODS name that its relator code alone makes an author: a
`roleTerm` of code `aut`, held on the floor as a relator. The creation
names the text's creators from the floor (`agents/authors`). The actor's
reference, though, was found from the record's occurrences by the MARC
relators they attest, and a MODS occurrence attests none. So the creator
had no local agent, and its Person no `id`.

## Decision

A creator whose occurrences attest neither a translator nor an author
takes the local agents of the occurrences of its name. A name given by
one occurrence is that occurrence's local agent, as in ADR 0133. A name
given by several is one actor per occurrence.

## Consequences

- Every Linked Art actor of the LoC MODS corpus has an `id` (1,500
  records, 0 without one).
- No actor is added: the creators are those the creation already named.
- Tests: `palomar.plugins.lrmoo.linked-art-actor-ids-test/an-author-by-relator-code-only-has-an-id`.
