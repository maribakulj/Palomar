# 0242 — The key title and the publisher's headings of INTERMARC are on the floor

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0104](./0104-an-intermarc-record-s-agents-are-its-headings.md)
  (72X and 73X stay native)
- Extends: [ADR 0220](./0220-the-main-author-made-the-whole-an-added-entry-a-part.md)

## Context

A serial the BnF has not seen has no 245: its only title is the key title,
222 (`La *Gazette de Compiègne`). Every target said it had none. The BnF's
UNIMARC gives the same title in a 540, and its Dublin Core writes it as the
title.

The publisher, distributor, producer and manufacturer headings (720–727,
730–737) had stayed native until the publication area was carried. They were
declared lost in Dublin Core, MODS and MARC 21, where the same headings of the
UNIMARC record (702, 712) were written.

## Decision

- **222 and 540 are the title of a record that has no other**
  (`:untitled`, as an INTERMARC 243 is). A record with a 245 or a 200 keeps
  it, and its key title is declared.
- **72X and 73X are contributors of the floor**, as 702 and 712 are. They are
  not said to be the publisher a 260 transcribes: one is a controlled heading,
  the other a text of the resource. What each did is its relator.
- **Their function codes have a MARC relator** when the BnF converts the code,
  in the records it serves in both formats, to one UNIMARC code whose
  equivalent the table has: 3050, 3060, 3150, 3160, 3170, 3210, 3250, 3260.
  3200 (725) is in no such pair: it keeps its scheme and is declared.
- **A qualifier before its number is that number's.** INTERMARC 028
  `$b chapitre 1 $a 4008 $b chapitre 2 $a 4009` begins with a qualifier and
  ends with a number, so each qualifies the number after it. It was read after
  the number, and 4008 said to be of chapter 2. (The BnF's UNIMARC of these
  two records has the same displacement.)

## Consequences

The graph already related these agents to the resource; its ids are unchanged.
