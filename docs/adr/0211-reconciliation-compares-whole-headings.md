# 0211 — Reconciliation compares whole headings

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0147](./0147-a-person-is-named-by-the-whole-heading.md) and
  [ADR 0113](./0113-an-inferred-actor-is-stated-as-its-field-reads-it.md) (the engines no longer compare
  a mention's entry element), [ADR 0038](./0038-authority-files.md) (the
  INTERMARC pool)

## Context

The floor names an agent by its whole heading, and one engine compared that
name; the other compared the entry element, and the BnF's INTERMARC pool held
entry elements too. So Louis XIV, undated, was proposed outright as the one
Louis of a pool, King Sr. as his son, and both "France. Tribunat" and "France.
Assemblée nationale" as France, one cluster. The historical engine, which had
the whole name, proposed Louis XV for Louis XIV: two words of three.

## Decision

There is one reader of a bibliographic heading, the floor's mapping
(`mentions/full-name`), and both engines start from it. What a heading adds to
the entry element is read by one function (`agent-match/designation`):

- **a numeration or a generation** (XIV, `Jr.`, *fils*) is part of the name
  compared. When the mention and the candidate both state one and they differ,
  the candidate is rejected (`:another-designation`);
- **a unit** of a corporate body is part of its name. The body itself is no
  candidate for its unit: rejected the same way;
- **titles** (`graveur`, `roi de France`) are not compared as names, since one
  cataloguer writes them and another does not. When both headings give titles
  that share no word and the dates do not agree, the candidate is for review at
  most (`:other-titles`).

The INTERMARC pool reads `$h` and `$e` beside `$a, $m`: the numeration and the
generation in the label, the whole headings under `:headings`. A candidate from
another file is one string: its numeration and generation are read where it
writes them, and its titles are not, since a string does not say where the name
ends. A capital alone after a forename ("Smith, John V") is an initial.

## Consequences

- On 2,852 BnF records without the numbers they state, the links are the same
  as before, mention for mention in number: 1,602 (M2) and 1,644 (N3) of 1,663,
  one wrong. What changes is the headings the sample hardly holds.
- A decision names the mention by the name compared ("Louis XIV").
- A candidate that states no numeration is not rejected: the longer name then
  weighs as the model makes it, which proposes nothing outright.
- The frozen benchmarks pass plain names with no designation and are unchanged.
- The INTERMARC pool still reads no 110: an authority file of bodies must be
  MADS, SKOS, EAC-CPF or a GND index.
