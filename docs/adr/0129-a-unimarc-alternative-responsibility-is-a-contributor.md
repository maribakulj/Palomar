# 0129 — A UNIMARC alternative responsibility is a contributor

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md) (the UNIMARC 7X1 role)
- Applies: [ADR 0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md), decision 5

## Context

UNIMARC's 701, 711 and 721 record an "alternative" intellectual
responsibility. Palomar read them as creators, like the primary 700, 710
and 720. The oracle (lot V10, T3) found five records where Palomar wrote
`dc:creator` for a 701 name and the BnF's own Dublin Core of the same
record writes `dc:contributor`: BnF 39579481, 44927710 (two names),
44927611 (two names).

What was measured on the 2 000 BnF UNIMARC records of the corpora, for
each 701 name, against the BnF's Dublin Core of the same record:
- by function `070` (author): 30 creators and 32 names absent;
- by function `230` (composer): 20 creators and 1 contributor;
- by function `570` (undetermined): 4 creators and 4 contributors.

The BnF catalogues in INTERMARC and derives UNIMARC from it. The 701 of
44927611 (Moline, Calzabigi) is an INTERMARC 700, an added entry, which
Palomar's INTERMARC spoke reads as a contributor. Palomar therefore gave
one person two roles, by the format of one record.

## Decision

1. A UNIMARC 701, 711 or 721 is a contributor, on the floor
   (`:map/unimarc-author-701`, `:map/unimarc-corporate-711`) and in its
   mention (`mentions`). The 700, 710 and 720 stay creators, and the 702,
   712 and 722 stay contributors.
2. ADR 0119, decision 5, applies: a contributor is no false statement
   about a co-author, and it is not promoted, whatever its function. A
   co-author is written as a contributor. Against the BnF's Dublin Core
   that is the outcome `role-weaker`, less precise and not contrary.
3. The creation reads the mention's responsibility, so a 701 name carries
   out no creation unless its function makes it an author
   (`agents/author-relators`). The audit reads the floor, and the two
   agree.

## Consequences

- The five role disagreements with the BnF's Dublin Core become
  agreements or `role-weaker`.
- One disagreement is left, in both BnF corpora: BnF 44439843, an
  INTERMARC 100 coded engraver (`0410`), which the BnF's Dublin Core
  writes as a contributor. The same Dublin Core writes 1 004 of the 1 006
  such names as creators. Palomar's creator follows the field and the
  function, and the report explains the case. It is no correction.
- Tests: `palomar.plugins.unimarc-names-test/an-alternative-responsibility-is-a-contributor`
  and `a-person-s-name-is-read-within-its-field`.
