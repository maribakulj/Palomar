# 0144 — A value written as often as it is stated is written

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0142](./0142-the-audit-checks-a-design-and-no-role-loss-excuses-more.md)
  (a lost role accounts only for a value read back in its field)

## Context

ADR 0142 made a lost role account for a value only when the value is read
back in its field in no role that the record gives another occurrence of
it. This was meant for a contributor's name that is dropped while the same
name is still written as the publisher's.

The development campaign rerun on the corrected code then flagged 8 DNB
records in Dublin Core and 6 in MODS. Each states one string twice in its
subject field: as a GND heading (650, kind topic) and as a keyword (653,
kind term), for example "Religionspädagogik" in 134440457X.

Both outputs write the string twice. Dublin Core and MODS keep no kind of
heading, and a loss says so. The re-import reads both back as keywords.
The heading's occurrence was therefore read back only in the keyword's
role, and ADR 0142 counted it unaccounted, although it is written.

## Decision

A lost role still accounts for a value read back only in the role of
another of its occurrences, when the output writes as many occurrences of
the value in its field as the record states. Occurrences are counted by
subject: two headings, or two agents, of one string are two. A record
stating it once is unchanged. When one occurrence is dropped, the count
falls short and the value stays unaccounted, as ADR 0142 decided.

## Consequences

- The 8 DNB records are faithful in Dublin Core, and the 6 in MODS.
- A heading or a keyword dropped when the other of the same string is
  written is still flagged. So is the band's name dropped while it is still
  the publisher's (ADR 0142).
- Two facts of one field, role and value are one fact for the audit. An
  output that drops one of two identical occurrences is not detected. That
  limit was already there and is unchanged.
- Tests: `palomar.role-loss-audit-test/a-value-stated-twice-in-its-field-and-written-twice`,
  on a synthetic record and on the real one
  (`test/fixtures/campaign/dnb-134440457X.xml`).
