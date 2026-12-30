# 0154 — The oracle explains no strict part

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md) (point 7, the oracle's outcomes)

## Context

The final independent review (C1, C2) found that the oracle
(`dev/oracle/compare.py`) excused what it should have caught. Before it
called a Palomar value `palomar-only`, an explainer read the source: any
run of one to eight consecutive subfields of a field, joined by any of
eight separators, made a value `as-in-source`; a value whose words were
all words of one name or subject field was `composed-from-one-field`; on
the institution's side, a value that began with a source value and a
comma was `composed-in-oracle`. All three were `explained`, never an
error. A name cut to its entry element ("Louis" for "Louis XV, roi de
France"), a reordered heading, a subject reduced to its head passed by
construction. Some readings of the institutions' forms also copied
Palomar's: the LoC MODS name without its `termsOfAddress`, its first
`namePart` alone accepted as the name, an `@invalid` identifier read as
the resource's, the MARC 21 title as 245 `$a` alone, a subject's head and
each of its parts accepted as the subject.

## Decision

1. **A strict part is to examine.** A value whose words are a strict run of
   the words of an institution's value of the same field (`sub-part`), or
   that holds one and more (`super-part`), is in a new class,
   `to-examine`, before any explainer is consulted. The source's reading
   classes a value that only a strict run of a field gives
   (`sub-part-of-source`), or one that has a field's words in another order
   (`reordered-in-source`), in the same class. A record with any of them
   is a record to explain: the bound is not given while one remains. The
   institution's value that Palomar states a part of, or more than, is
   `oracle-only-part`, a loss.
2. **The source is read as documented.** A field gives a canonical field
   the values its format's documentation composes (`documented`): the
   whole field's text; a name heading without its dates (INTERMARC `$d`,
   UNIMARC `$f`, which the BnF's Dublin Core puts in brackets); a title
   proper with the number and name of its part, or each title proper of a
   field that names none; a subject heading with its subdivisions; each
   subfield of a field of one-subfield values (an identifier, a note, a
   publisher, a date, a URL). `composed-from-one-field` requires the
   field's words in their order.
3. **The institution writing less.** A value that holds the
   institution's, and that the source's field gives whole, is
   `institution-part` (explained): the institution's conversion writes less
   than its source ("1963" for "cop. 1963").
4. **A name without its qualifiers.** A Palomar name that is the
   institution's without its dates or a group in brackets (a fuller form,
   "Mayer, J. C. A." for "Mayer, J. C. A. (Johann Christoph Andreas),
   1747-1801") is `name-unqualified`, less precise: ADR 0147 keeps them out
   of the name and reports them. An entry element alone ("Louis") stays a
   `sub-part`.
5. **The readers copy nothing of Palomar's.** MARC 21: a 245 with `$n` or
   `$p` is one title; a name is its heading (`$a $b $c $q`, with or
   without `$d`). MODS: a name keeps its `termsOfAddress`; its first part
   alone is no name; an `@invalid` identifier is not read. A subject is its
   whole heading. The BnF's and the DNB's Dublin Core: the title proper is
   the title before ISBD's " : " or " / "; a BnF name is also read with the
   qualifiers of its brackets ("Louis XV (1710-1774 ; roi de France)": "Louis
   XV, roi de France"); a DNB identifier written as the address that
   resolves it is that identifier too; a DNB publisher "München : Gloriella
   Music" is also its name.

The rules are tested (`dev/oracle/test_compare.py`).

## Consequences

Re-run on the facts of the V12 control battery (Palomar before this lot of
corrections), the comparisons find records to examine where they found
none: 29 of 300 for BnF INTERMARC, 33 of 299 for UNIMARC, 87 of 301 for the
DNB's Dublin Core, 36 and 87 of 299 for the LoC. Among them are faults of
Palomar that the explainers hid (a uniform title without its language
`$l` or its form `$k`, a title without its part, which ADR 0151 fixed),
and forms of the institutions the readers do not yet read. The final
campaign reports them by kind.
