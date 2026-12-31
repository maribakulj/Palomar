# 0168 — An export says, fact by fact, where it is written or why not

- Status: Accepted, for the MARC 21 export
- Date: 2026-12-31
- Amends: [ADR 0015](./0015-loss-model.md), [ADR 0142](./0142-the-audit-checks-a-design-and-no-role-loss-excuses-more.md)

## Context

An exporter writes its output in one place and declares its losses in
another. Nothing ties the two, so the fidelity audit has to guess which
declared loss accounts for which absent value. It does so by comparing
fields, values, aspects and roles, in a set of functions each written for a
case the ones before it misjudged (`reported?`, `fact-reported?`,
`coord-reported?`, `field-reported?`, `role-reported?`, `elsewhere?`…).

Two faults follow. A loss excuses what it is not about: on the V15 control
lot, 26 agents' functions dropped from a MARC 21 output were each excused by
a loss of something else. And a value counts as written when its string is
anywhere in the output: an INTERMARC 009 was "present" because another
field held the same characters.

## Decision

An exporter keeps a **ledger** (`palomar.ledger`): for each fact of the
record (`[subject predicate value]`), the places it is written in, or the
losses that say why it is not. It comes from the pass that writes: each
subfield is made with the facts it writes, and the document and the ledger
are both read off them; each loss names the facts it is about. A native
field is written, or lost, through the canonical fact read from it. A fact
in none of these has no entry, and is a silent loss.

A ledger is a claim, never evidence. The audit
(`palomar.fidelity.ledger-audit`), for each fact:

1. finds in the document the subfield the ledger names;
2. takes what Palomar's reader makes of that very field, and looks there
   for the fact;
3. compares the coords (role, kind of note or subject, relation, scope); one
   that differs must be a loss of that fact, and never says more than the
   record;
4. compares them with what MARC 21 says of that subfield, a table of the
   audit's own, written from the format: a fault the exporter and the reader
   share would pass 2 and 3.

The loss of a subject's kind excuses a topic, a term, or a genre for a form,
never another kind: read as a place, the subject says what the source does
not.

A loss of a value's role says the value is written, and accounts for no
absence. A subfield no fact claims, or a fact read where none claimed there
states it, is invented.

MARC 21 is the first target. The others keep the audit by loss
(`audit-by-loss`) until each has a ledger; the comparison on real records
(`dev/campaign/ledger_compare.clj`, below) says they should.

## Consequences

On the 791 records of `test/fixtures` (692 distinct) the MARC 21 export
writes the same documents, byte for byte, and both audits find every one
faithful. The declared losses are the same but for one record, below.

- Altered outputs: both audits see all of them, but for a main entry's
  function dropped, which the audit by ledger sees 13 times out of 13 and
  the other 2 out of 13.
- Seeded faults of the exporter, which its ledger follows: the audit by
  ledger also sees a note's kind lost (7 of 7, against 0) and a relator's
  loss not declared (13 of 13, against 0).
- The MARC 21 retention figures fall (9 732 values present of 34 997,
  against 10 374): a native field is no longer counted as written because
  its characters are somewhere in the output. Figures published before this
  ADR are not comparable.
- It found a silent loss: BnF 34774792's 600 has a third `$3`, a
  subdivision's, on no canonical field, excused because a 607 of the record
  holds the same number. `export-coverage/unlifted` now looks for a native's
  canonical value among those read from the same field.

- On 1 000 DNB records it flags one the audit by loss accepted, rightly
  (1419939270): a name with two added entries, an illustrator's and an
  artist's, had "Illustrator" as the function term of both. Each now keeps
  its own.

On real records harvested on 2026-12-31 (1 000 from the Library of Congress,
1 000 from the DNB, 1 000 BnF INTERMARC, 1 032 BnF UNIMARC, and of the V15
lot drawn again, 300 DNB and 260 Library of Congress; its BnF part could not
be drawn, the service having cut the connection), both audits find every
honest output faithful, once the two faults below are corrected. Alterations
and seeded faults, on up to 400 records of each, counted where the honest
output is faithful: the audit by ledger flags all 21 207; the audit by loss
misses 1 290, 318 of them a main entry's function dropped (it sees 13 of 331).
These alterations are ours: they show that the audit sees what we thought to
break, not that it sees everything.

- Both audits flagged 82 of the BnF UNIMARC records, rightly: `Le Blond,
  Jean $d II`, written `$a Le Blond, Jean $c II` (ADR 0159), was read back
  as "Le Blond, Jean, II", another name. A comma no longer opens a Roman
  numeral when a heading's parts are joined.

What this does not see: a misreading of the source, since the audit starts
from the record as Palomar read it. The oracles and the independent reviews
remain necessary. The record's type (Leader/06, 07) is still compared with
the exporter's own rule.
