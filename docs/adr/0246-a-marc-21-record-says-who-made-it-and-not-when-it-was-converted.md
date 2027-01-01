# 0246 — A MARC 21 record says who made it, and not when it was converted

- Status: Accepted
- Date: 2027-01-01
- Applies: [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md)

## Context

The national level of MARC 21 makes 005 (time of the latest transaction) and
040 (cataloguing source) mandatory. Neither was written.

## Decision

**005 is a source's 005, or nothing.** The tables of the LoC take it from
UNIMARC 801 `$c`, else from the clock. In all 1182 records of the BnF's sample
that are in both formats, 801 `$c` is the date of INTERMARC 008/00-05: the date
entered on file, which MARC 21 has in 008/00-05 and says never changes. No
field holds the date of the last change. So a record of the BnF has no 005: an
invented time would tell a system that its own copy is out of date, or is not.
The system that loads a record gives it its 005.

**040** comes from UNIMARC 801 by the same tables: second indicator 0 is `$a`,
1 `$c`, 2 and 3 `$d`; `$g` is `$e`, `AFNOR` under its Description Convention
code, `ncafnor`. The language of cataloguing, `$b`, is 100 `$a` 22-24. The
missing `$a` or `$c` is not made up from another.

INTERMARC says it of a record taken from another agency, in 017: `$k` is `$a`,
`$o` is `$d`, `$n` is `$e`, `$l` is `$b`. The BnF's UNIMARC of the 15 such records
of the sample says the same in 801 and 100. Of the 1170 records without 017 its
UNIMARC says that `FR-751131015` catalogued them in French, and so does the 040.
It also says AFNOR, which INTERMARC does not state: `$e` is absent.

A MARC 21 source's 005 and 040 are written as they are.

## Consequences

- A checker of the national level reports that 005 is absent from each record
  of the BnF. This is a limit of the source.
- 801 `$c` and the country `$a` are declared, as the 017's number and date.
