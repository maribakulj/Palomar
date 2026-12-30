# 0157 — Errors of reading are mutated and seen

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0154](./0154-the-oracle-explains-no-strict-part.md)

## Context

The final independent review (C3) found that the audit compares an output
with Palomar's reading of the record, shares the reading's rules, and that
the mutations of the campaign (`dev/campaign/mutate.clj`) alter the output,
never the reading. None imitates an error of reading. The review named four:
a name reduced to its entry element, a subject of another kind, a date
read without its qualifier, and a link to a host read as the resource's own
value.

## Decision

Each of the four is mutated in a test, and each is seen by at least one of
the two instruments. Where the audit cannot see it by construction, the
oracle does, because it compares Palomar's reading with the institution's
own conversion.

1. **A name reduced to its entry element.** The audit sees it: the
   numeration and the title the source's own fields still hold (`$b`, `$c`)
   are unaccounted for in every target (`reading-mutation-test`). The oracle
   sees it as a `sub-part` (ADR 0154).
2. **A subject of another kind.** The oracle now reads each subject's kind
   as the institution's form states it:
   - in MODS, by its first element (`topic`, `geographic`, `temporal`,
     `genre`, `titleInfo`, or a `name` by its `@type`; a name followed by a
     title is a work);
   - in MARC 21, by its tag (600 a person's, or a family's for first
     indicator 3; 600, 610 or 611 with `$t` a work's; 650 a topic's, 651 a
     place's, and so on; 653 states none).

   A kind Palomar gives that differs is a `role` error. A heading of no
   stated kind (`term`, a 653) is less precise, not contrary. A kind the
   source Palomar read states by the standard is `role-as-in-source`. A
   source's role is consulted only where the institution states a contrary
   one, so that an exact agreement stays exact.
3. **A date read without its qualifier.** The oracle sees it: "1850" for
   the institution's "ca. 1850" is a `sub-part`. Palomar does not read a
   date the institution qualifies (ADR 0149). The audit cannot see the
   mutation, because the output repeats the mutated reading.
4. **A host's title read as the resource's.** The oracle sees it: a title
   the institution does not give the resource is `palomar-only`, an error.

The rules are in `dev/oracle/test_compare.py` (`ReadingMutations`) and
`palomar.reading-mutation-test`.

## Consequences

The audit's verdict still says only that an output agrees with Palomar's
reading. The release note says so, and says which errors of reading the
oracle alone can see. On the facts of the V12 battery, the subject kinds
show one disagreement that the source explains ("Tempest family", a 600
of first indicator 3 that the LoC's MODS writes as a personal name) and
five uncontrolled terms of no stated kind. The source's roles also explain
11 agents that Palomar writes in the roles their source codes (a body that
is both main entry and publisher) where the DNB and the LoC write only one
of them.
