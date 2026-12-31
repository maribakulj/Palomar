# 0173 — The images of one Canvas stay on it

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0031](./0031-source-evidence.md), [ADR 0134](./0134-an-output-states-no-identifier-or-event-kind-its-source-does-not.md)

## Context

The IIIF export wrote one Canvas per image. Since ADR 0134 each keeps its
source's id, so a Canvas with two images (a page in two halves, the
alternatives of a `Choice`) came out as two Canvases of one id, with two
pages and two annotations of one id: an invalid manifest, audited faithful.

## Decision

The images painted on one Canvas are written on one Canvas, one annotation
each. The alternatives of one `Choice` are one annotation whose body is the
`Choice`, in order. The importer keeps, in the evidence of each image, which
Choice it belongs to. The first annotation keeps the id it had; the next ones
end in `/2`, `/3`.

The invariants of the outputs check that no Canvas, page or annotation id is
written twice.

The audit no longer counts as an invention what the re-import of an output
reports carrying less precisely, with no value named: such a loss names no
element the reader dropped.

## Consequences

The other targets still carry the alternatives as separate images, which the
import reports. An IR stored before this decision holds no Choice, and its
images are written each in an annotation of the one Canvas.
