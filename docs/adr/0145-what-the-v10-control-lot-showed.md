# 0145 — What the V10 control lot showed

- Status: Accepted
- Date: 2026-12-27
- Amends: [ADR 0084](./0084-an-index-term-of-no-stated-type.md) (point 3,
  a term's 653)

## Context

The V10 control lot (2 090 records, seven sources) was run through the
campaign and the oracle battery on `main` at 5bdb38d. Its results were
recorded before any of its records was read
(`docs/eval/controle-v10-resultats-aveugles.md`). Reading them made the
lot development data.

The lot showed 3 outputs flagged, 4 mutations missed and 3 records in
error by the oracles. Each was traced to its cause.

**A false output.** ADR 0084 wrote a `:term` as a 653 with its main part
in `$a`, the subdivisions reported lost. An INTERMARC 619 with a `$x` (BnF
cb33839651h, "Gand (Belgique) -- prise (1745)") was written as the term
"Gand (Belgique)". The source states no such index term: "Guerres
étrangères", written alone from "Guerres étrangères -- Guerre de la
Succession d'Autriche (1741-1748), prise de Gand (1745)", is a broader
term the cataloguer did not give. Dublin Core and MODS wrote the heading
whole.

**An audit gap.** A 260 `$b` transcribed in parentheses, "(Gesellschaft
Deutscher Metallhütten und Bergleute)" (LoC 6176786), is named by the
publication event as the events rule cleans it, without them (ADR 0114).
Linked Art writes that name. The audit looked for the value with its
parentheses and counted it unaccounted.

**An oracle gap.** DNB 1301752525 states "$4 oth $e Interviewer". Palomar
writes the relator `ivr`. The oracle's DNB reading took relators from `$4`
alone, and counted `ivr` as Palomar's only. Its LoC reading already read
a `$e` term through the Library of Congress's relator list.

**Mutations that changed nothing.** Two LoC records already index their
author as a subject (a 600 of the 100's name), so a 600 added from the 100
says nothing new. A BnF record has no title of its own (an INTERMARC 243,
reported as not written), so the MODS title mutation struck the title of
a work indexed as a subject.

**Residuals already declared.** BnF 43573363 and 45170567 name an
illustrator in the 100. Palomar writes a creator, by the field, and the
BnF's Dublin Core a contributor (ADR 0119, as for Garson). The DC mutation
`contributor-to-creator` on BnF cb395132437 is missed for the same reason.
Four Linked Art documents of BnF INTERMARC are refused by the schema for
`/part_of/*/type` (ADR 0133).

## Decision

1. MARC 21 writes a `:term` as a 653 whose `$a` is its heading whole, as
   the source states it. A 653 has no subdivision subfield, and a loss
   still reports that the subdivisions are not split. Its main part alone
   is never written as a term.
2. The audit takes an agent's or a place's name as written when the
   output carries it as the events rule cleans it (`events/clean`): its
   brackets, wrapping parentheses and closing ISBD punctuation gone, no
   letter changed.
3. The oracle's DNB reading takes a `$e` relator term (a meeting's `$j`)
   through the Library of Congress's relator list, as its LoC reading
   does. It reads the source's own words through a published list, not
   through Palomar.
4. The campaign's mutations do not apply where they would change nothing.
   No 600 is added from the 100 when a 600 already names the author. The
   title mutation strikes a top-level `<titleInfo>` only.

## Consequences

- BnF cb33839651h and cb338390092 are faithful in MARC 21, and their
  headings are written whole. A main part written alone is flagged.
- LoC 6176786 is faithful in Linked Art. A name altered in the event is
  still flagged.
- DNB 1301752525 is no longer in error by the oracle.
- On the V10 lot, the mutations still missed are the DC
  `contributor-to-creator` of ADR 0119.
- A record whose only title is an INTERMARC 243 (a devised title) has no
  title in MODS. The loss is declared. Writing it is coverage, deferred
  past V1.
- The V10 lot is development data. The final measure needs a new lot.
- Tests: `palomar.plugins.index-term-test/a-subdivided-term-is-written-whole`,
  `palomar.wrapped-name-audit-test`.
