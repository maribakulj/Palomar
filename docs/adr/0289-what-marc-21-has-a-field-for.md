# 0289 — What MARC 21 has a field for

- Status: Accepted
- Date: 2027-01-02
- Amends: [ADR 0283](./0283-a-field-marc-21-has-once.md)

## Context

Four things MARC 21 has a place for were declared, or were in another: the instruments of a
piece, a title and its responsibility in another script, the function of a body that is a
meeting, and the label of a recording with no number.

## Decision

- **048.** INTERMARC 048 and UNIMARC 128 `$b $c` are the `$a` (a performer or an ensemble) and
  `$b` (a soloist) of a 048, when the code is one of the list MARC 21 has for it
  (`marcmusperf`, in `vocab/loc/marc-codes.edn`). Another code (`vz01`) is declared.
- **880.** A second title field in another script is the 880 of the first, both with their
  `$6`, and its responsibility is in it. A field is of the script most of its letters are of:
  `[автор тома …] [and others]` is Cyrillic.
- **111 and 711.** The name of a function is in `$j`; `$e` is there a subordinate unit.
- **500.** A label with no number (028 `$e`, UNIMARC 071 `$b`) is a note, `Marque : RS UMG`. A
  028 with no `$a` is none.

## Consequences

The audit holds the two subfields of a 048 to the two of the source, and a note of a label to
its 028.
