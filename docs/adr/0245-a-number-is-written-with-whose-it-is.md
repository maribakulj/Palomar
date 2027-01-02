# 0245 — A MARC 21 number is written with whose it is

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md) (a record number in a bare 035), [ADR 0110](./0110-an-agent-s-authority-and-id.md) (an authority number in a bare `$0`)

## Context

MARC 21 writes the number of a record of another system (035) and of an
authority record (`$0`, appendix A) after the code of its organization in
parentheses. The export wrote both bare. Its 001 was the ARK of the record,
with no 003, and the record's own number was an 035, which is for the number
of a system *other* than the one of the 001.

## Decision

**The code of the BnF is `FrPBN`**, read in the Library of Congress's MARC
Organization Codes database (www.loc.gov/marc/organizations/org-search.php,
2027-01-01): "Bibliothèque nationale, National Library". It has no entry for
`FR-PaBFN`, nor for `FR-751131015`, the ISIL, which the BnF's records give as
their cataloguing agency and which a 040 keeps as it is.

**Whose a record is** comes from its source:

| source | organization |
|---|---|
| INTERMARC | the BnF |
| UNIMARC with an ARK of naming authority 12148, or whose issuing agency (801, second indicator 3) is the BnF | the BnF |
| UNIMARC that names one issuing agency, or one agency in all | that one's 801 `$b`, when it is a code (no space) |
| any other | not said: 003 is absent, the numbers are not written, and both are declared |

LoC's 2001 tables put the country before the `$b` with a hyphen. They are not
followed: of `US` and `OCoLC` that makes `US-OCoLC`, no organization's code.

**The fields.** 001 is the record's number in its source, 003 whose it is. The
ARK is an 024 of type 7 with `$2 ark`, the code of the LoC's Standard
Identifier Source Codes, as the source writes it. `$0` is `(FrPBN)11902966`. A
URI is not qualified. A MARC 21 source's numbers stay as they are.

**The audit** reads the organization from the source by itself, and takes a
bare number, one of another code, a control number without its 003 and an ARK
without its `$2` for faults.

## Consequences

- A record of the BnF read back from MARC 21 is known by its number and
  `FrPBN`, no more by its ARK, which is one of its identifiers.
- The Palomar reader keeps `(FrPBN)…` as it is: it does not make an ARK of it.
