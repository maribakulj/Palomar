# 0240 — The MODS export keeps a ledger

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
   non-filing prefix.
5. A text, an attribute, an element or a second record that no fact claims is
   invented, and so is the absence of the record's own identifier.

## Consequences

The documents and the declared losses are the same, byte for byte, on 807 real
records (Library of Congress, DNB, BnF INTERMARC and UNIMARC) and on the 2 874
readings of the fixtures.

@@FIGURES@@

Limits:

- A misreading of the source is not seen: the audit compares an export with
  the record Palomar read.
- What a publication statement states (`statement-export/nature`), and which
  function makes an agent an author (`agents/written-role`), are rules the
  exporter and the audit share. A fault in one of them is not seen here.
- The faults and the alterations are ours. They do not show that every fault
  is seen.
