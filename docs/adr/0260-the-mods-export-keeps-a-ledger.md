# 0260 — The MODS export keeps a ledger

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0168](./0168-an-export-says-where-each-fact-is-or-why-not.md), [ADR 0192](./0192-dublin-core-and-mods-write-the-statements-from-one-table.md)

## Context

ADR 0168 gave the MARC 21 export a ledger: for each fact, where it was written
or the loss that says why it was not. MODS was still audited by looking for
strings and guessing which loss was about which. It was written by joining
strings, which name no fact.

## Decision

1. The MODS exporter builds each top-level element as data, whose texts and
   valued attributes name the facts they write. The document and the ledger
   are both read off it.
2. A title, a date or a publisher that a statement says, and a native value a
   statement was read from, are written, or lost, with the parts of that
   statement (`statement-export/through`).
3. The audit of MODS is its own (`palomar.fidelity.mods-ledger`), since a MODS
   element is nested and MARC 21's is not. It reads the document from its XML.
   A leaf is a text or an attribute that holds a value, with the elements
   around it. Every leaf the ledger names must be there and say the fact:
   - a part of a statement, by what each element is for, and every leaf of the
     element must be explained by the parts claimed there, in order
     (`statement-audit/explain`);
   - any other fact, by what Palomar's reader makes of that very element and by
     a table of what MODS says of it, written from the MODS 3.7 guidelines.
4. Attributes that only say how to take a text are checked: one an element may
   not have, the type and the validity of an identifier, the bound and the
   encoding of a coded date, the code list of a language, a `gmd` term, a
   non-filing prefix, the type of another title, the mark of a title the
   cataloguer made.
5. What the record says in words (a trade mark, the agent of a copy, a number
   its source calls wrong), a function of a list other than MARC's and the
   number of an authority record are judged by tables of the audit's own, each
   in its element.
6. A text, an attribute, an element or a second record that no fact claims is
   invented, and so is the absence of the record's own identifier.

## Consequences

The documents are the same, byte for byte, on 807 real records (Library of
Congress, DNB, BnF INTERMARC and UNIMARC) and on the 2 874 readings of the
fixtures, but for what the review below corrected.

Two losses nobody declared came to light, in every target: a subfield of a
UNIMARC 610 or a MARC 21 653 other than `$a`, taken for a part of a term that is
its `$a` alone, and the control subfield `$w` of an INTERMARC 723, taken for
written when its letters were in the mark.

Measured at the head this was written on:

- Honest exports: 1 684 real records are all found faithful, and 2 872 of the
  2 874 readings of the fixtures. The other two (`:no-isbn`, `:event-of-date`)
  are flagged by the audit this one replaces too.
- Seeded faults: 1 352 applied to 90 records (30 each of the Library of
  Congress, BnF INTERMARC and BnF UNIMARC). The ledger saw 1 351 and the audit
  it replaces 1 259. The one it did not see, `16..-17..?` cut to `16..-17`, is
  corrected and is a test.
- Alterations: every text and every attribute of 53 records, 7 065 in all, each
  flagged. Earlier runs had found five that were not, corrected since.

An independent review found faults of the audit that none of this had shown,
corrected here: a loss accounted for any fact it named, whatever it said; a
fact written twice, once wrongly, passed; a qualifier could say more than its
source; a person and a body of one name were both written persons by the
exporter; an ISBN with its qualifier in the same subfield was written with no
type. Each is a case of `palomar.mods-ledger-test`. The review was of the
ledger before the elements of ADR 0255 to 0294 were added to it.

Limits:

- A number of the BnF's authority file is written as its URI and as a local
  number. When one of the two is missing the other still says it, and nothing is
  flagged.
- What a record says in words is composed by `palomar.plugins.asides`, and the
  audit takes each fact's words there, not the punctuation between them.
- A misreading of the source is not seen: the audit compares an export with
  the record Palomar read.
- What a publication statement states (`statement-export/nature`), and which
  function makes an agent an author (`agents/written-role`), are rules the
  exporter and the audit share. A fault in one of them is not seen here.
- The faults and the alterations are ours. They do not show that every fault
  is seen.
