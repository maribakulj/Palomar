# 0134 — An output states no identifier or event kind its source does not

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0120](./0120-a-date-is-of-the-event-its-field-states.md) (the kind of an event), the IIIF exporter (`palomar.plugins.iiif.export`)

## Context

The targeted review of defaults and fallbacks (review of 2026-12-26, point 7)
found two outputs that state something no field of the source says.

1. **IIIF Canvases.** The IIIF importer reads each painted image with the id
   of its Canvas and the region it paints ([ADR 0031](./0031-source-evidence.md)). The exporter wrote every
   Canvas under an id it made up from the manifest's, `…/canvas/1`. That id
   sits in the source's namespace, names no resource the source published, and
   breaks every annotation that targets the source's Canvas. The painting
   annotation had no `target`, which a Web Annotation requires. An image the
   source painted on part of a Canvas was thus given as filling it.
2. **The kind of an event.** Linked Art classifies the activity of a
   Manifestation Creation from the kind its field states (ADR 0120): a
   publication or a production. An event whose kind no field of the record
   states was classified a publishing by default.

## Decision

1. **IIIF.**
   - A Canvas is written with the id of the Canvas the source painted the image
     on. A made-up id remains only for an image whose source gave none, which
     only a source that is not a IIIF manifest can be.
   - The painting annotation targets its Canvas, with the region the source
     painted, when it painted only part of it.
   - The AnnotationPage and the Annotation keep ids derived from the Canvas's.
     The source's own are not carried (a residual limit).
2. **Events.** An event of no stated kind is an `Activity` with no
   classification: neither a publishing nor a production.

## Consequences

- A manifest round-trip keeps the Canvas ids, so annotations made on the
  source still target the output's Canvases.
- A Linked Art reader no longer reads a publication where the source states
  none. With the current importers this does not arise, as every event is
  made from a field that states its kind. The default is gone all the same, so
  that no later path inherits it.
- Tests: `palomar.plugins.iiif.export-ids-test`;
  `linked-art-test/an-event-of-no-stated-kind-is-no-publishing`.
