# 0259 — A class mark has its scheme

- Status: Accepted
- Date: 2027-01-01

## Context

INTERMARC 676 and 680 and UNIMARC 675, 676 and 686 class a resource by the Dewey
or the Universal Decimal Classification or by the scheme of the Bibliographie nationale
française. One mark of 462 was written.

## Decision

1. MARC 21 writes Dewey in 082 (first indicator 0 with its edition in `$2`, second
   4, an agency other than the Library of Congress), the UDC in 080, another
   scheme in 084. That scheme has no MARC source code, and its name is declared.
2. MODS writes `classification` with `authority="ddc"` or `"udc"` and its
   `edition`, or the scheme's name in `displayLabel`.
3. RDF and Linked Art have a text about the resource of the type of its scheme.
4. Dublin Core has none: the BnF's own does not write them, and a bare number
   in `dc:subject` says nothing. It is declared.

## Consequences

The edition and the caption of a mark are declared where a target has no place
for them.
