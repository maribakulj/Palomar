# 0259 — A class mark has its scheme

- Status: Accepted
- Date: 2027-01-01

## Context

INTERMARC 676 and 680 and UNIMARC 675, 676 and 686 class a resource by the Dewey
or the Universal Decimal Classification or by the scheme of the Bibliographie nationale
française. One mark of 462 was written.

## Decision

1. MARC 21 writes Dewey in 082 (first indicator 0 with its edition in `$2`, second
   4, an agency other than the Library of Congress), the UDC in 080. The scheme
   of the Bibliographie nationale française is named in a 500, `Cadre de
   classement de la Bibliographie nationale française : 801`. An 084 takes the code of
   its scheme in `$2` and, by its own definition, is not used for a number whose
   source would have none; the Library of Congress's Classification Scheme Source Codes
   have none for it. An example of the 084 has `$2 frbnpnav`, with numbers of three
   digits; that code is not in the list, and what scheme it names was not verified.
2. MODS writes `classification` with `authority="ddc"` or `"udc"` and its
   `edition`, or the scheme's name in `displayLabel`.
3. RDF and Linked Art have a text about the resource of the type of its scheme.
4. Dublin Core has a `dc:subject`, which DCMI defines to hold classification codes,
   with the name of the scheme before the mark: `Dewey Decimal Classification : 813.54`.
   A bare number would say nothing, and one of no named scheme is declared. The BnF's
   own Dublin Core does not write them.

## Consequences

The edition and the caption of a mark are declared where a target has no place
for them.
