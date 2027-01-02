# 0197 — The MARC 21 description is written from its source's areas

- Status: Accepted (partially superseded by [ADR 0234](./0234-a-series-has-a-heading-and-a-part-a-host.md))
- Date: 2026-12-31
- Applies: [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md), [ADR 0168](./0168-an-export-says-where-each-fact-is-or-why-not.md)
- Partially supersedes: [ADR 0137](./0137-a-manuscript-is-not-published.md), for a statement of no stated event

## Context

The floor carries what a record says of its resource area by area, in the
source's order. The MARC 21 export wrote only the title, the date and, for a
MARC 21 source, the publisher, the date and the publisher joined into one
imprint and each title in a 245 of its own.

## Decision

Each statement is written in the field of its area, by the Library of
Congress's UNIMARC to MARC 21 specifications: 245, 250, 254, 255, 256, 260 or
264, 300, 362, 490. ISBD's mark for a part ends the subfield before it. A
title, a date or a publisher read from the same field is written there and
nowhere else. A MARC 21 source's field is written as it is.

- **One 245.** The number and the name of a part are `$n` and `$p`; the first
  other title, parallel title or further title opens `$b`; the first statement
  of responsibility opens `$c`, and what follows it stays there, because MARC 21
  codes nothing after it.
- **A second title is in `$b`** (`$a Hamlet ;$b Othello`). The 2001
  specifications put it in `$a`. The current format ends `$a` at the first mark
  of ISBD and gives such examples, and a first title read from its `$a` stays
  itself. This is a deviation from the 2001 text.
- **A title field repeated for another script** is an 880 linked to the 245 by
  `$6`. An INTERMARC 243 beside a 245 is a 246.
- **The second indicator** is the source's filing mark; without one, ADR 0132.
- **264** is written when the source states the event, its second indicator;
  **260** when it does not (UNIMARC 210, INTERMARC 260 of blank indicator, 263).
  A 260 is of a publication, a distribution or a production alike: a date whose
  event is stated or unknown loses that there, and the loss is declared.
- **490** has first indicator 0: no series added entry is written.
- **A 246 ends as a title**: the mark that introduced what it leaves out (` /`) is
  left out too.
- **Leader/18** is `i` for a UNIMARC or INTERMARC source, whose description is
  written with ISBD's punctuation, and a MARC 21 source's own.

The audit judges each part by a table written from the format
(`palomar.fidelity.marc21-description`): the subfield means what the part is,
after the right mark; the parts of a statement are in one field and in order;
no word, code or indicator is there that no part states.

## Consequences

A second title in `$b` or `$c` of a 245 is read back as part of the title
statement, not as a title of its own.
