# 0312 — The first indicators of 028 and 490 say what the source says

- Status: Accepted
- Date: 2027-01-02

## Context

A multimedia item of INTERMARC had all its publisher's numbers as those of a sound
recording (028, first indicator 0), also where it holds no sound. A 490 said that the
series is not traced (0) beside the 830 that traces it, when the title of the authority goes
on from the one transcribed (`Posebna izdanja` and `Posebna izdanja (Akademija …)`). A
240, the title of the work of a main entry, stood in records with no 100, 110 or 111. An
856 had no access method where its source says HTTP (4).

## Decision

The number of a multimedia item is of a sound recording only where its 051 names
music, speech or sound; else it is another publisher's number (5). A series statement is
traced (1) when an added entry has its number and a title that begins with its own. The
number of what its own field says is a book (`livre`, `livret`) is another number (5).

The uniform title of a record with no name for a main entry is that entry: a 130, and
the 245 says that there is one (first indicator 1). An arrangement (`Arr. pour piano`) is
`$o`, and no form subheading. An 856 has the access method of its source. The voice
code `vz` of INTERMARC is `vu`, as the BnF converts it.

## Consequences

The audit refuses both. The 071 of UNIMARC says the kind of its number itself, and is
followed.
