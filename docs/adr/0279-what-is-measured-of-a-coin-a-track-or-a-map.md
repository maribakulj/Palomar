# 0279 — What is measured or credited of a coin, a track or a map is said

- Status: Accepted
- Date: 2027-01-02

## Context

The legends and the weight of a coin, the performers and the durations of a track, and the
coded scale, coordinates and survey dates of a map were declared lost.

## Decision

1. The legend and the description of each side, the weight, the axis and the denomination of a coin are
   notes that say what they are.
2. The credits and the duration of a track follow its title in the contents.
3. The coded scale and coordinates of a map (INTERMARC 042, UNIMARC 123) are a MARC 21 034. In
   the other targets they are written in words when no field of the description gives them.
4. The dates of a survey (044 `$a`, `$b`) are a note that says what was done each time. A
   letter the BnF's format does not define is declared.
5. The price beside a number is `$c` of the 020. MODS, Dublin Core and the graph have nothing
   for it, and declare it.

## Consequences

The codes and the words of a map are audited apart: a 034 must hold the source's own
digits.
