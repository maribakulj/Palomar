# 0162 — A MODS title with a part is the part's title

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0103](./0103-a-mods-part-number-and-name-are-read.md)
- Applies: [ADR 0151](./0151-a-title-with-a-part-is-the-part-s-title.md)

## Context

ADR 0151 reads a MARC title field that names a part whole: the title
alone names the publication the part belongs to, another resource, which
the plan arbitrated a false output. It left MODS aside. ADR 0103 reads a
MODS `titleInfo`'s `partNumber` and `partName` as natives, reported by
every export that does not write them, while the title proper stayed the
`title` alone: `<title>Abbott & Costello cartoons</title><partName>Two on
the isle</partName>` was written "Abbott & Costello cartoons", the
series, in every target. The V13 control lot showed it against the
Library of Congress's MARC of the same records ("Abbott & Costello
cartoons. Two on the isle"); 58 of the 1,500 LoC MODS records of the
development corpora have such a title.

## Decision

The title proper of an untyped `titleInfo` is its `nonSort` and `title`,
then its `partNumber` and `partName` in document order, each joined by
". ", as ADR 0151 joins a UNIMARC or INTERMARC part and as ADR 0103
already reads a subject's `titleInfo`. The part's number and name stay
natives, reported by an export that does not write them in their own
elements.

## Consequences

The title of a part is longer in every target. An alternative, uniform
or translated title is unchanged.
