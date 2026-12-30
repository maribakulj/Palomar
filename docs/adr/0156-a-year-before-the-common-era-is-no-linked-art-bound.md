# 0156 — A year before the common era is no Linked Art bound

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0141](./0141-a-month-is-a-time-span-and-a-bound-not-written-is-lost.md)

## Context

Linked Art writes a LIDO event's earliest and latest dates as the
`begin_of_the_begin` and `end_of_the_end` of its time-span, typed
`xsd:dateTime`. A negative year was written with its sign: LIDO `-0200`
as `-0200-01-01T00:00:00Z`. The two numberings differ by a year. In XSD
1.1, which follows ISO 8601, `-0200` is 201 BCE: year `0000` is 1 BCE. In
XSD 1.0 there is no year zero, and `-0200` is 200 BCE. museum-digital,
the one producer of the lots that writes such years (54 events of its
lot have a negative bound, 12 of them `-9999`), numbers them historically: "200 v. Chr." is `-0200`, "6. Jahrhundert
v. Chr." runs from `-0600` to `-0501`. Its years were therefore published
one year off under XSD 1.1, and which numbering a consumer applies is not
said. The same producer writes `-9999-12-31` as the earliest date of
"Vor 1987": a placeholder for an open bound, not a year.

## Decision

A LIDO date whose year is negative or zero is not written as a bound of
a Linked Art time-span. Its numbering is not established: LIDO refers to
ISO 8601, the producer numbers historically, and `xsd:dateTime` itself
numbers in two ways. The bound is declared lost (`unwritable-bounds`),
with the reason that it is before the common era. The event's display
date ("200 v. Chr.") stays the time-span's name. A bound of the common era
is written as before.

The audit accounts for a bound not written by the loss of its event
that names that date: until now it did so only when neither bound was
written, so that a placeholder begin beside a written end would have been
unaccounted.

The CRM view writes the source's earliest and latest dates as the source
writes them, as plain literals: it states no numbering, and is unchanged.

## Consequences

museum-digital's dated antiquities keep their display date in Linked Art
and lose their machine-readable bounds, which are reported. No year is
published one year off, and no placeholder as a year.
