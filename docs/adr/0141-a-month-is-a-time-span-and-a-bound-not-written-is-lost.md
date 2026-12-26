# 0141 — A month is a time-span, and a bound not written is reported

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0052](./0052-museum-objects-from-lido.md) (museum objects
  from LIDO)

## Context

The Linked Art object profile writes a LIDO event's earliest and latest
dates as the `begin_of_the_begin` and `end_of_the_end` of its time-span.
Both are `xsd:dateTime` values. The profile read only a year or a full
date. In the V9 lot, now development data, the Städel dates some events
to the month ("1890-06"). The profile wrote no bound for them, while its
coverage said both were written. The LIDO corpora also hold other bounds
that are no calendar date: "316 v", "270 v.".

The profile also checked only the shape of a full date. A date such as
"1890-02-30" was written as an invalid `xsd:dateTime`.

The fidelity audit compared only the production's time-span with the
record. An acquisition's time-span was not checked, so its two ends could
be swapped unseen. Ten mutations of the V9 lot were missed this way at
the YCBA.

## Decision

- A LIDO bound may be a year, a month (`YYYY-MM`) or a day of the
  calendar. A month begins on its first day and ends on its last
  (28, 29, 30 or 31 days, by the proleptic Gregorian calendar).
- A bound that is none of these, or that names no day of the calendar,
  is not written. A `:loss/dropped` of the production or acquisition
  event reports it, with the bound's field (`:earliest` or `:latest`)
  and its value.
- The audit compares the acquisitions' time-spans by year, as it already
  did for the production's. It checks that no time-span written begins
  after it ends, the acquisitions' included. A bound a loss reports
  accounts for its absence.

## Consequences

- The Städel's month dates are written. A bound Linked Art cannot write
  is reported, not dropped silently.
- An acquisition date swapped or changed in the output is flagged.
- Tests: `palomar.linked-art-dates-test`.
