# 0121 — A link to a part is not the resource's digital object

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0086](./0086-a-marc21-value-of-another-resource.md) (the 856 read as the digital object)

## Context

ADR 0086 reads the `$u` of a MARC21 856 as the resource's digital object
(`:canon/digital-object`), unless the second indicator is 2 (a related
resource). MODS then writes it as a `location/url` of the resource,
Linked Art as a `representation` of it, and MARC21 as an 856 with no
`$3`.

A `$3` (materials specified) names "the part of the described materials
to which the field applies". With one, the link applies to that part and
not to the whole resource. LoC 988615 has an 856 41 with `$3 Table of
contents`. Palomar published that table of contents as the digitised
resource (review I3).

The same error is made from a MODS source. The LoC's MODS writes the
link of a related resource twice: as a `location/url` of the record, and
as the `location` of a `relatedItem`. Palomar read the first one as the
resource's own.

Measured:
- **LoC MARC21** (4 000 records): 80 links, in 74 records, have a `$3`
  and a second indicator other than 2. Among the `$3` texts are 37
  "Table of contents only", 16 "Table of contents" and 4 "Sample text".
  Some others name a copy, such as "b&w film copy neg." or "digital file
  from original item".
- **DNB MARC21** (3 000 records): 10 links, in 5 records, have a blank
  second indicator and name the publisher in their `$3`.
- **LoC MODS:** 21 of the 112 `url` elements of the record's own
  `location` are also the location of a `relatedItem`, such as "Publisher
  description" and "Contributor biographical information".

## Decision

1. **MARC21.** An 856 with a `$3` is not read as the resource's digital
   object, whatever its second indicator (`:map/marc21-url-856`, `where
   {:materials :absent}`).
   - Palomar does not tell the `$3` that names a part from the one that
     names a copy: both say that the link applies to less than the whole
     resource.
   - The value stays native. Every export reports it as not written: it
     is a value that its mapping's condition left out
     (`export-coverage/unlifted`).
2. **The mapping condition `:absent`.** It says that the locator has no
   value at that key: an 856 with no `$3` (`palomar.plugins.mapping`).
3. **MODS.** A `location/url` whose value is also the `location` of a
   `relatedItem` of the record is that item's link. It is read as the
   native `:mods/related-url`, which no mapping lifts, and is reported as
   dropped.

## Consequences

- Links that are no longer published as the resource's digital object:
  - 80 LoC MARC21 links;
  - 10 DNB MARC21 links;
  - 21 LoC MODS `url` elements.

  Each is reported as a loss. No error is added: the link to the whole
  resource, an 856 with no `$3`, is read as before.
- The cost is a loss: a copy named by a `$3` ("digital file from
  original item") is no longer the record's digital object.
- **Not done here.** A `$3`, or a MODS `displayLabel`, is not written
  back as the label of a link. It would need a qualifier that a mapping
  takes from a subfield's text, and the mapping language has none.
