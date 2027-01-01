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
4. **A direction that is not stated is not guessed.** A UNIMARC 462 of a
   resource that is no set, and an INTERMARC 455 of no indicator, are declared.
5. **The address of a resource** (856) is a `dc:relation`, and in RDF a text about it
   of the type "Electronic Location": a record does not say whether the resource, a
   copy or a site is found there. A number in `$u` is no address.

6. **A part alone names nothing.** The date, the number or the label of another title
   with no title proper, the other title information of a related resource with no
   title, number of its own, address or reference, and the edition or the caption
   of a class mark with no number are no statement: a date is not a title, and no
   field is written. Each is declared lost in every target.

## Consequences

A related resource is described, not linked: a graph node for it would need an
identifier the field seldom has. Dublin Core cannot say what relation it is, and
the loss says so.
