# 0150 — A formula for no date is no date

- Status: Accepted
- Date: 2026-12-30
- Extends: [ADR 0114](./0114-an-unnamed-place-or-publisher-is-no-entity.md)

## Context

ADR 0114 made a transcribed formula for no place or no agent ("[S.l.]",
"s.n.") name no entity. The date had no such filter: "s.d.", "[n.d.]",
"(s. d.)" became an `E52_Time-Span` in the RDF view (`P82_at_some_time_within
"[n.d.]"`) and a `TimeSpan` in Linked Art, a time-span that bounds no time.
The final independent review counted, in the campaign's kept output pages
alone, 90 such time-spans from BnF INTERMARC, 19 from BnF UNIMARC and 31
from the LoC.

## Decision

A transcribed date whose letters alone are a formula for no date (ISBD
"s.d.", "s.a.", AACR2 "n.d.", RAK "o.J.", "sine anno", "sans date", RDA
"date of publication not identified" and its French and German forms),
with its full stops when it is an abbreviation and no digit, makes no
time-span. "s.d. [1985]" is still a date.

The record's date itself is unchanged: Dublin Core and MODS write the
transcription ("s.d.") as the source gives it, where it says that the
resource is undated, and never as a date the event happened within.

## Consequences

An event whose only date is such a formula has no time-span. Nothing is
lost: the formula is still the record's transcribed date where a target
writes one.
