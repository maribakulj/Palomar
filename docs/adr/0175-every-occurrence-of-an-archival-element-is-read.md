# 0175 — Every occurrence of an archival element is read

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0039](./0039-archival-description.md)

## Context

The EAD reader took the first `unittitle`, `unitid`, `unitdate` and
`abstract` of a unit. Each may be repeated, and the others were lost with no
loss reported. The Library of Congress' EAD3 example gives inclusive dates
1789/1996 and bulk dates 1900/1981: the second were not in the IR.

## Decision

Each occurrence is read, with its own path. The dates of a
`unitdatestructured` are read one by one, in a `dateset` too.

A bulk date is a date of the floor, which has no such distinction: that it is
the bulk one is reported. A unit that states its dates in words and in
structure states them twice: the words are read, the structure is reported.

The MARC 21 archival profile has one 245; the further titles and dates it
does not write are reported.

## Consequences

A unit may have several titles and dates on the floor, and each target writes
or reports them. The ids of the units are unchanged: they rest on the first
`unitid`.
