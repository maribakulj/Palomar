# 0089 — An occurrence of a value accounts for no other

- Status: Accepted
- Date: 2026-12-23
- Extends: [ADR 0085](./0085-a-loss-accounts-only-for-what-it-names.md),
  [ADR 0082](./0082-the-audit-s-blind-spots.md)

## Context

After ADR 0083 to 0088, the mutation rows the V3 campaign had missed were
tried again on the current code (`dev/campaign/mutate.clj <corpus> 150 <out>
<rows.edn>`). Of the 269 misses on the MARC 21, MODS and BnF corpora, 18
remained. Eight were the BnF authority records of ADR 0088. Eight came from
three blind spots of the audit; in each, an occurrence of a value accounted
for another occurrence of the same value:

- **A role lost, counted twice.** A name was both the creator (100) and
  the author of a work the resource contains (700, second indicator 2):
  Kinsella, John. MODS writes the creator with its role, and the
  contributor as a bare name, reporting its role lost under its name. When
  the creator's `<name>` was dropped, the bare name read back, and the
  loss of its role accounted for both facts of that name, the creator's
  too. This happened on 2 records, each missed by two operators.
- **A form taken for a topic.** A heading was both a topic (650) and a form
  (655): "Indie pop music.". The Linked Art audit compared roles only for a
  museum object. For a text, it checked a subject's label wherever the
  output wrote it, so a form dropped from `classified_as` was found in
  `about`. This happened on 2 records ("Fantasy" was a 655 and a 653 on
  the second).
- **A creator's name, still a subject.** A body was both the creator (110)
  and a subject (610). When its `<name>` was dropped, the string audit
  found the name in the subject, without its ending comma. The re-import
  audit checks only the facts whose value the output writes, and it looked
  for the value with its comma, so it checked nothing. This happened on 1
  record, read from MARC 21 and from MODS.

The last two were equivalent mutants. One of two nodes of one heading,
indexed in two schemes, was dropped, and Linked Art writes neither scheme.
A subject the record already had was written a second time.

## Decision

1. A loss of a value's role (aspect `:qualifier`, naming the value)
   accounts for one fact of that value in its field. When several facts of
   one value are accounted for only by such losses, there must be as many
   losses as facts; the facts beyond them are unaccounted.
2. The Linked Art audit compares the roles of a text as it compares a
   museum object's. A form (a subject of relation `:form` linked to the
   text) is written in `classified_as`, and every other subject in `about`.
   A label written in the other role is invented there, and one missing
   from its own role is unaccounted for unless a loss names it.
3. The re-import audit checks a fact when the output writes its value or
   writes it without its ending punctuation, as the string audit finds it.
4. The mutation tool treats as equivalent:
   - two Linked Art types of one label whose ids Palomar minted;
   - a Dublin Core output whose set of elements is unchanged.

## Consequences

The 18 misses come down to none that the audit should catch. Each has its
own test (`palomar.audit-occurrence-test`). A text's Linked Art output with
a form written as what it is about, or a topic written as its form, is now
flagged.
