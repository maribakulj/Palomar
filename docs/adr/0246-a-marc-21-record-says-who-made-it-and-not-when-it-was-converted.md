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

**Whoever loads the records may say when.** 005 is mandatory at national level, and
the one who loads knows its time. `--transaction-time 2027-01-01T12:00:00`
(`:transaction-time` in the library) writes it, `20270101120000.0`, in each record
whose source has none; a source's own stays. It is a local time in ISO 8601, as the
field has no zone: a value with one, or with no time of day, is refused. Without the
option no 005 is written, and a loss of each such record says so and names the
option. The clock is never read: the same command writes the same bytes. The
audit holds the 005 against the source's, else against the time given.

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

- Without `--transaction-time`, a checker of the national level reports that 005
  is absent from each record of the BnF: production gives the option, and the
  acceptance lots (`dev/acceptance/convert.clj`) do, with a fixed time.
- 801 `$c` and the country `$a` are declared, as the 017's number and date.
