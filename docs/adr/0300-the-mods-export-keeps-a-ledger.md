# 0300 — The MODS export keeps a ledger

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
4. An element may have only the attributes its place and what it holds give
   it (`known-attributes`); any other says what the record does not. Those it
   has are checked: the type and the validity of an identifier, the bound and the
   encoding of a coded date, the code list of a language, a `gmd` term, a
   non-filing prefix, the type of a title, the mark of a title the cataloguer
   made.
5. What belongs together is in one element (`units-ok?`): the parts of a title,
   of a related resource, of a publisher, with the date that closes the field in
   each publisher's; the edition and the scheme with the class mark they follow.
6. A native value that two fields give is said for each, in an element read from
   that field, or declared lost (`from-of`).
7. What the record says in words (a trade mark, the agent of a copy, a number
   its source calls wrong), a function of a list other than MARC's and the
   number of an authority record are judged by tables of the audit's own, each
   in its element. Such a text says each fact the ledger claims there, sign for
   sign, and no word more; the name of an agent is in the order of its field.
8. A text, an attribute, an element or a second record that no fact claims is
   invented, and so is the absence of the record's own identifier.

An element that two fields say is written once (ADR 0313), and its ledger names
the facts of both: each statement with a part there must explain the whole of it.
The country a performance's record codes is in its note by its name (ADR 0310),
and the audit looks for that name there, and for the code in a `placeTerm`.

## Consequences

Against the exporter it replaces, the document is the same, byte for byte, for
1 000 records of the Library of Congress and the DNB, for the 2 874 readings of
the fixtures, and for 7 976 of 7 979 records of the BnF not used to write this.
The three that differ are corrected, and the audit found them: it flagged them
when they were thought honest. One ran two printers of a field together, which
are now told apart as publishers are; in two a number given as a barcode and as a
publisher's of no stated kind had no type, and has the barcode's. MARC 21, which
has a field for each, gives such a number in both, its 028 with its label, and so
one that is both a matrix number and another of the publisher's, which MODS gives
in an `identifier` of each type. Two more
corrections show in none of these records: several class marks of one field each
have the edition that follows them, and the several labels of a variant title are
all written.

Two losses nobody declared came to light, in every target: a subfield of a
UNIMARC 610 or a MARC 21 653 other than `$a`, taken for a part of a term that is
its `$a` alone, and the control subfield `$w` of an INTERMARC 723, taken for
written when its letters were in the mark.

Measured at the head this was written on:

- Honest exports: 1 684 real records are all found faithful, and 2 872 of the
  2 874 readings of the fixtures. The other two (`:no-isbn`, `:event-of-date`)
  are flagged by the audit this one replaces too.
- The two lots of the BnF's, once the three are corrected: all faithful.
- Seeded faults: 1 352 applied to 90 records (30 each of the Library of
  Congress, BnF INTERMARC and BnF UNIMARC). The ledger saw 1 351 and the audit
  it replaces 1 259. The one it did not see, `16..-17..?` cut to `16..-17`, is
  corrected and is a test. After the second review below, 903 of 903 on 60
  records (the former audit, 839).
- Alterations: every text and every attribute of 53 records, 7 065 in all, each
  flagged. Earlier runs had found five that were not, corrected since.

An independent review found faults of the audit that none of this had shown,
corrected here: a loss accounted for any fact it named, whatever it said; a
fact written twice, once wrongly, passed; a qualifier could say more than its
source; a person and a body of one name were both written persons by the
exporter; an ISBN with its qualifier in the same subfield was written with no
type. A second review, of the elements of ADR 0255 to 0294, found no wrong
document that is new, and fifteen faults of the audit, or limits it did not
say. Those corrected: an attribute nothing states passed on a title, a series, a
subject; a publisher passed with the place of another, and one thing said in two
elements; the note of a copy could say less than its ledger claimed; a qualifier
passed on the number of another field; the direction of the dates of a life was
not read; the loss of a former owner excused the loss of an author of the same name,
and made an honest export wrong; a value two fields give, written for one, was
neither written nor lost for the other. Each is a case of
`palomar.mods-ledger-test`. The reviewer's own alterations (an element, a child
or an attribute exchanged, moved, copied, dropped or repeated) were run again on
48 records: of 4 978, those not flagged are eleven whose loss the export then
declares.

Limits:

- What a record says in words is composed by `palomar.plugins.asides`; the
  audit takes each fact there as its field writes it, not the punctuation between
  them, nor the order of two qualifiers.
- A number two fields give as of two kinds is written once, of one of them; the
  other kind is not declared lost.
- A role term that repeats one of its name adds nothing, and is not flagged.
- The loss of a native field names a value, not the field occurrence it was in:
  when one of two equal values is lost, the message does not say which.
- A misreading of the source is not seen: the audit compares an export with
  the record Palomar read.
- What a publication statement states (`statement-export/nature`), and which
  function makes an agent an author (`agents/written-role`), are rules the
  exporter and the audit share. A fault in one of them is not seen here.
- The faults and the alterations are ours. They do not show that every fault
  is seen.
