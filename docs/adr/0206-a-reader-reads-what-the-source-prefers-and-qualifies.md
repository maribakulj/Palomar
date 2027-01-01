# 0206 — A reader follows what the source says of its values

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0052](./0052-museum-objects-from-lido.md), [ADR 0134](./0134-an-output-states-no-identifier-or-event-kind-its-source-does-not.md)

## Context

LIDO says which of several names is preferred, and whether an actor's dates
are of life or of activity; the reader took the first name and made any
dates a birth and a death. IIIF says which region of a Canvas an image is
painted on with a fragment or with a FragmentSelector; only a fragment of
one dimension was read, and the image was otherwise written over the whole
Canvas. A Collection was read as a manifest with no image.

## Decision

- `lido:pref`: the preferred name, title or term comes first, an alternative
  last, in the record's order otherwise. The words `preferred`, `alternate`
  and `alternative`, alone or ending an IRI, are read; any other value is
  reported.
- A life date whose type or label says an activity is no birth and no death:
  it is reported. One typed estimated is read, and its type reported.
- A IIIF target's region is the `xywh` of its fragment or of its
  FragmentSelector. What the target says besides (a time, another selector,
  another Canvas) is reported.
- Only a Presentation 3 `Manifest` is read. A Collection, a Presentation 2
  manifest and any other JSON are refused, as is a text that is not one JSON
  value (`palomar.input/json-value`).
- Writing IIIF is guaranteed from IIIF only (ADR 0079): of the campaign's
  sources no other states an image with the extent of its Canvas, which a
  manifest requires.

## Consequences

The creator of a museum object may change to the name the museum prefers, and
so may the local node minted from it. The LIDO Terminology's own codes for a
preference are not known to the reader: a record that uses them keeps its
order, and the report says so.
