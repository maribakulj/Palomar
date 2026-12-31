# 0180 — A function Palomar cannot read presumes no author

- Status: Accepted
- Date: 2026-12-31
- Partially supersedes: [ADR 0072](./0072-a-creator-s-relator-is-read-or-presumed.md) (decision 2)
- Amends: [ADR 0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md), [ADR 0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md)

## Context

A BnF function code with no established MARC 21 equivalent stays in its
scheme (`intermarc:0550`), unread. ADR 0072 made the main entry of such a
code a presumed author: Dublin Core and MODS wrote it a creator, with no
word that the role was a guess, and the graph proposed its creation. The
code says what the agent did, and it may be no author's: 0550 is a
preface writer. ADR 0166 had already refused the presumption to a MARC 21
function term Palomar cannot read.

The case is common. In 996 INTERMARC records taken from the BnF's
catalogue on 2026-12-31 (document types drawn in equal shares, so not the
catalogue's own proportions), 113 of the 363 main entries (100, 101, 110,
111) code only functions Palomar does not read: all 61 performers (101,
111), whose codes the BnF lists apart from the authors', and 52 of the 302
others (24 of them 0310). In the UNIMARC fixtures, none of 114 does.

## Decision

1. A main entry that codes a function is an author only when a function it
   codes is an author's. Any other is written a contributor by Dublin Core
   and MODS, and the change is reported (`export-coverage/role-losses`),
   as for an editor. The code stays on the floor, and is reported where a
   target does not write it.
2. The presumed author is the one the BnF codes as presumed or alleged:
   the codes whose established form is an author's function
   (`agents/presumed-author-codes`: INTERMARC 0071, 0073, 0151, 0221,
   0223, 0471; UNIMARC 330). Its creation is proposed, as before. A
   presumed engraver, copyist, arranger or draughtsman (0411, 0BE1, 0271,
   0051, 0311) is no longer proposed an author.
3. No code is given a meaning the published lists cited in
   `function-codes.edn` do not establish.

## Consequences

Some authors are written contributors: less precise, nothing contrary, and
reported. Among them is 0310, which the table does not hold; UNIMARC 570 ("other", to which the BnF converts 9990, function
undetermined, and 0990); and a performer in a 101. Adding a code to the
table, from the BnF's own list, gives its agents back their function.

The MARC 21 export keeps the 1XX, whose field makes no claim of
authorship, and reports the code it cannot write; a reader of that MARC 21
output finds a main entry of no function, which Palomar reads as an
author's.
