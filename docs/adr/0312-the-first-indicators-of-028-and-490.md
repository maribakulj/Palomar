# 0312 — The first indicators of 028 and 490 say what the source says

- Status: Accepted
- Date: 2027-01-02

## Context

A multimedia item of INTERMARC had all its publisher's numbers as those of a sound
recording (028, first indicator 0), also where it holds no sound. A 490 said that the
series is not traced (0) beside the 830 that traces it, when the title of the authority goes
on from the one transcribed (`Posebna izdanja` and `Posebna izdanja (Akademija …)`).

## Decision

The number of a multimedia item is of a sound recording only where its 051 names
music, speech or sound; else it is another publisher's number (5). A series statement is
traced (1) when an added entry has its number and a title that begins with its own.

## Consequences

The audit refuses both. The 071 of UNIMARC says the kind of its number itself, and is
followed.
