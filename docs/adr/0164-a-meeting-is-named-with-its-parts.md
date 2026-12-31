# 0164 — A meeting is named with its parts

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0101](./0101-a-corporate-name-is-read-with-its-subordinate-units.md), [ADR 0118](./0118-a-name-of-no-stated-kind-is-no-person.md)

## Context

ADR 0101 reads a corporate body with its subordinate units (MARC 21 110
and 710 `$a $b`). A MARC 21 meeting (111, 711) stayed its `$a`. A meeting
entered under a jurisdiction gives the jurisdiction in `$a` and the
meeting in `$q`: `111 1# $a Paris. $q Peace Conference, $d 1919. $e
American Commission to Negotiate Peace.` was read "Paris.", the city,
and every target wrote the city the record's creator. A meeting's `$e`
is its subordinate unit, as a body's `$b` is. The V13 control lot showed
it against the Library of Congress's MODS of the same record; 2 of the
4,000 LoC MARC 21 records of the development corpora have a 111 or 711
with a `$q` or an `$e`, none of the DNB's 3,000.

## Decision

A MARC 21 meeting's name is its `$a`, its `$q` and its `$e`, in the
field's order, joined by ". " (`:mapping/combine-order :source`). Its
number, date and place (`$n $d $c`) stay native and reported (ADR 0101).
A part's closing comma, left by the date the name does not hold, gives
way to the full stop that joins it ("Paris. Peace Conference. American
Commission to Negotiate Peace."). The MARC 21 export writes the `$q` and
the `$e` back in their own subfields. The audit finds a joined native
without its closing punctuation.

## Consequences

A meeting entered under a jurisdiction is named as the meeting in every
target.
