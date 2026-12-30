# 0149 — What a MODS record says of a value is read with it

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0121](./0121-a-link-to-a-part-is-not-the-resource-s-object.md)
  (a link's label), [ADR 0128](./0128-a-date-of-no-stated-event-is-no-publication-date.md)
  (a qualified date)

## Context

The final independent review (2026-12-27) found four places where the
MODS reader read a value without what the record says of it:

- `url/@displayLabel` ("Table of contents only", "Sample text") was not
  read, and the link was written as the resource's digital object; ADR
  0121 had fixed the same for a MARC 856 `$3`. In the LoC MODS campaign
  output, 31 such links were written as the resource.
- `identifier/@invalid="yes"` (the LoC's `020 $z`, `022 $z`, `010 $z`)
  was not read: 109 of the 1 500 development records carry one, and an
  invalid ISBN was written as the resource's identifier in every target.
- `@qualifier` and `@point` were read only on a date in a machine form. A
  transcribed date `qualifier="questionable"` was written as a firm date,
  and a transcribed range `point="start"`/`"end"` as two dates.
- Typed `namePart`s were joined by a space whatever their type: `family`
  Smith, `given` John, `date` 1900-1980 gave "Smith John 1900-1980".

Linked Art also classified every digital object of a text as a
`VisualItem` shown by a `Digital Image`, though nothing in a MARC 856 or a
MODS `url` says the link is an image.

## Decision

- A `url` with a display label is kept native (`:mods/labelled-url`), not
  the resource's digital object, and is reported by every export that
  does not write it.
- An identifier the source says is invalid is kept native
  (`:mods/invalid-identifier`), not an identifier of the resource, and is
  reported.
- A transcribed date the institution qualifies is not read, nor a range
  one of whose transcribed bounds it qualifies; each is reported, as a
  qualified machine form already was (ADR 0128). A transcribed range's
  bounds are one value, `start-end`.
- A name joins its untyped parts in document order, its family name and
  its given name after a comma, a term of address after the name (a
  numeration after a space, any other after a comma). A `date` part is no
  part of the name (ADR 0147) and is reported.
- In Linked Art a text's links are written as Linked Art writes a web
  page: `subject_of` a `LinguisticObject`, the content a `DigitalObject` at
  that address `digitally_carries`, unclassified (the text schema has no
  `digitally_carried_by`). An image is still a `VisualItem`
  shown by a `Digital Image` where the source says it is one: a IIIF
  canvas, a LIDO resource of an image type.

## Consequences

Fewer values are written: a labelled link, an invalid identifier, a
qualified date. Each is reported. The oracle's reading of MODS identifiers
is corrected separately (plan row W14).
