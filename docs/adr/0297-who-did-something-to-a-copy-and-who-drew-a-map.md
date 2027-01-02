# 0297 — Who did something to a copy, and who drew a map

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0291](./0291-a-703-of-an-author-names-an-author.md)

## Decision

- **UNIMARC 703, 713 and 723 are of the copy**, whatever the function (an annotator, an
  expert), unless every function is plainly one of the work (an author, a translator).
  They were of the resource unless their function was known to be of a copy.
- **The body that drew a map none heads is its creator.** INTERMARC 710 of function 0150 with no 100
  or 110, and UNIMARC 710 and 711 of function 180: the BnF's Dublin Core has a creator
  there. Other bodies stay contributors (ADR 0129).

## Consequences

Dublin Core, MODS and MARC 21 no longer say that an annotator of a copy contributed to the book.
