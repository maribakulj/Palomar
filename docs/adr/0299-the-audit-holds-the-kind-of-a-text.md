# 0299 — The audit holds the kind of a text, and not its words only

- Status: Accepted
- Date: 2027-01-02

## Context

A reviewer seeded faults in true outputs: a meeting typed `corporate`, a thesis as a
general note, a summary as a note, a title in another script as a translation, a 880 linked to
another tag, an object *destroyed* by its maker, two subtitles exchanged in one
string. The words were all there, and the audit found nothing.

## Decision

`palomar.fidelity.kinds` reads the source again and refuses a true text said to be of another
kind: the type of a note or of a name in MODS, the type of a title, the `$6` of a 880,
the source of a term, the review and the survey, the creator of a Dublin Core, and the
type of the activity a Linked Art property leads to. `palomar.fidelity.reading` holds a
subtitle beside its own title.

## Consequences

The seven faults are refused. One is still not seen: an authority number of a type of Linked Art
exchanged for another, where no source says which is right.
