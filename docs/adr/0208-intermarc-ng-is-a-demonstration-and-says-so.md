# 0208 — INTERMARC-NG is a demonstration, and says what it does not read

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0019](./0019-conversion-directionality.md)

## Context

The reader was written against one synthetic document, and described as the
least lossy path of the system. It reported no loss. A document of two books
became one record with the title of one and the creators of both, a
translator became the Work's creator, and a VIAF id an ISNI.

## Decision

It stays, as a demonstration on the entities of one Manifestation. Every
subfield it does not read is reported (ADR 0205). A document of several
Manifestations is refused. A `700` is a creator's on a Work and a
contributor's on an Expression or a Manifestation. An id is an ISNI only when
it says so.

## Consequences

It makes no claim for native INTERMARC-NG exports, which it has never read:
how they state the type of an entity is not known here.
