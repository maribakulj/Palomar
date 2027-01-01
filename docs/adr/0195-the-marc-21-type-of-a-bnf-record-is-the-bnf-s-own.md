# 0195 — The MARC 21 type of a BnF record is the one the BnF gives it

- Status: Accepted
- Date: 2026-12-31
- Partially supersedes: [ADR 0081](./0081-what-every-output-is.md), for the types it refused

## Context

MARC 21 requires a type of record (Leader/06) that has no code for
"unknown", so a record of no known type is not written (ADR 0081). On 1 375
BnF records in INTERMARC, 925 were refused, and 47 of 1 182 in UNIMARC:
their type was thought to say too little. The BnF serves the same records in
both formats, and the Library of Congress publishes the conversion of
UNIMARC's types to MARC 21's. 1 932 records served in both, and samples of
the catalogue for the rarer types, tell what each INTERMARC type is.

## Decision

| INTERMARC guide 22 | with | BnF UNIMARC | MARC 21 | records compared |
|---|---|---|---|---|
| `a` | | `a` | `a` | all |
| `c` | 009/1 `d` | `d` | `d` | 70 of 70 |
| `c` | any other 009 | `c` | `c` | 200 of 200 |
| `e` | 009/1 `d` | `f` | `f` | 20 of 20 |
| `e` | any other 009 | `e` | `e` | 165 of 165 |
| `g` | a 051 `$a` `prm` | `j` | `j` | all but one |
| `g` | a 051 `$a` `spw` or `snd`, no `prm` | `i` | `i` | all but three |
| `h` | | `g` | `g` | all |
| `i` | | `k` | `k` | all |
| `o`, `p` | | none served | `r` | (ADR 0081) |
| `r` | | `m` | `o` | all |
| `s` | | `l` | `m` | all |
| `t` | | `b` | `t` | all |

In UNIMARC, `m` (multimedia) is MARC 21's `o`, as the Library of Congress
converts it. The exceptions of `g` are records whose UNIMARC label
contradicts their own content type (181).

A recording of music and speech together is `j`: the BnF says so of 16 of
18, and MARC 21's `i` is of nonmusical sound.

The level (guide 08) is `m`, `s` or `c`, the same letter in the three
formats (1 614, 117 and 201 records, no exception).

## Not decided, and still refused

- `v`, a live performance ("Spectacle"): MARC 21 has no type for one, and the
  BnF serves no UNIMARC of these records. 120 of the 1 375 records.
- `g` with no 051: the BnF writes `i` for each, whatever the recording holds.
- `b`: nine records in the catalogue, none served in UNIMARC.
- An analytic (`d`; UNIMARC `a`): of a monograph or of a serial, which MARC 21
  tells apart.

## Consequences

1 255 of the 1 375 INTERMARC records and all of the UNIMARC ones are written.
