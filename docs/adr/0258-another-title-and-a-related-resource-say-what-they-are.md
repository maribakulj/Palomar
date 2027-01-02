# 0258 — Another title and a related resource say what they are

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0234](./0234-a-series-has-a-heading-and-a-part-a-host.md), [ADR 0242](./0242-the-key-title-and-the-publisher-s-headings-of-intermarc.md)

## Context

Variant, parallel and form titles and the links between resources were lost for
most BnF records (185 links of 351, 103 variant titles): INTERMARC 210 to 247,
421 to 490, 744 to 790; UNIMARC 501 to 540, 42X to 48X, 856 in part.

## Decision

1. **Each is a statement of the floor with an event**: `:variant` with what
   title it is, `:related` with what relation. The meaning of a tag comes from
   the UNIMARC manual, or from the pairs of records the BnF publishes in both
   formats. A field whose meaning is not established is not read.
2. **MARC 21** writes them in 246 (with its type, or `$i`), 247, 222, 210 and 243,
   and in 765 to 787. **MODS** has `titleInfo` of a `type` with `otherType`, and
   `relatedItem` of a `type` or `otherType`. **RDF and Linked Art** have a text
   about the resource, of the type of that title or relation. **Dublin Core** has
   `dc:title` and `dc:relation`.
3. **A heading of the catalogue is no title of the resource.** A form title, a
   collective title and the heading of a map series are no `dc:title` and no
   appellation: they are descriptions.
4. **A direction that is not stated is not guessed.** A UNIMARC 462 or 463 of a
   record whose hierarchical level does not say which way it goes is a related
   resource and no more: a MARC 21 787, a MODS `relatedItem` of no `type`. One 463
   alone in a record of no level is of its host, as the Library of Congress's
   specifications convert it (773) and as the BnF's own pairs have it (INTERMARC
   490). An INTERMARC 455 of no indicator is declared.
5. **The address of a resource** (856) is a `dc:relation`, and in RDF a text about it
   of the type "Electronic Location": a record does not say whether the resource, a
   copy or a site is found there. A number in `$u` is no address.

6. **Each thing said of it has its subfield.** The ISSN of a former title is 247
   `$x`; the qualifier of a key title, 222 or 210 `$b`, in parentheses; the form and
   the language of a collective title, 243 `$k` and `$l`. The date of a related
   resource is `$d` of 765 to 787 and the `originInfo` of a MODS `relatedItem`;
   `$g` is its number. The first indicator of a linking entry is 0 where the
   source makes a note and 1 where it makes none: the reverse of the second of a
   UNIMARC 4XX; for INTERMARC, as the BnF converts the field.
7. **A field MARC 21 does not repeat, or does not have.** A 243 is not repeated: the
   second collective title is a 246 with `$i Titre de regroupement :`. A form title
   (UNIMARC 503) is a 246 with `$i Titre de forme :`. The specifications
   put both in an 886, which the format keeps for data of no corresponding field,
   which no catalogue shows or searches; a 246 of blank second indicator has no
   type of its own, and its `$i` says what the title is.
8. **A part alone names nothing.** The date, the number or the label of another title
   with no title proper, the other title information of a related resource with no
   title, number of its own, address or reference, and the edition or the caption
   of a class mark with no number are no statement: a date is not a title, and no
   field is written. Each is declared lost in every target.

## Consequences

A related resource is described, not linked: a graph node for it would need an
identifier the field seldom has. Dublin Core cannot say what relation it is, and
the loss says so.
