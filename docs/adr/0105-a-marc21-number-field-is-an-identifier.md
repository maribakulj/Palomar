# 0105 — A MARC21 number field is an identifier of the resource

- Status: Accepted (the field it is written in amended by [ADR 0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md))
- Date: 2026-12-24
- Amends: [ADR 0007](./0007-plugins-as-data.md) (the MARC21 plugin's
  mapping, which read 010, 020, 022, 024 and 035 alone)

## Context

The MARC21 mapping read five number fields as identifiers: 010, 020,
022, 024 and 035. The other number fields stayed native. No target wrote
them. Every record that holds one reported the loss, and the losses lot
(L2) names them. The V5 oracle found two such fields:

- the 016 of the 2,944 DNB records, which the DNB's RDF writes as
  "(DE-101)" followed by the number;
- the 028 publisher numbers of the LoC records, which the LoC's MODS
  writes as an `identifier`.

On the 3,957 LoC records and the 2,944 DNB records, these fields occur
with a `$a` (field counts):

- 015, national bibliography number (251 LoC, 2,738 DNB);
- 016, national bibliographic agency control number (466 LoC, 2,944 DNB);
- 017, copyright or legal deposit number (51 LoC);
- 025, overseas acquisition number (33 LoC);
- 028, publisher or distributor number (1,616 LoC, 613 DNB);
- 030, CODEN (11 LoC);
- 032, postal registration number (49 LoC);
- 037, stock number (27 LoC; most 037s have no `$a`).

MARC 21 Bibliographic defines the `$a` of each as a number assigned to
the resource. The other subfields say who assigned it (`$2`, `$b`), or
what it costs (`$c`). They are not part of the number.

## Decision

1. The `$a` of 015, 016, 017, 025, 028, 030, 032 and 037 is a
   `:canon/identifier`, trimmed, like the `$a` of 010–035.
2. Its source is not read into the value. The floor's identifier carries
   no scheme, and "(DE-101)1208023829" would be a composition the source
   does not state. The `$2` and `$b` stay native and are reported where
   they are not written.
3. The MARC21 export writes these numbers in 024 with first indicator 8
   (unspecified type), as it writes every identifier. The tag they came
   from is not on the floor.

## Consequences

- MODS, DC, RDF and Linked Art write a record's national bibliography
  number, publisher number and stock number.
- The 016 is a field about the record (ADR 0091). It stays counted as
  such by the descriptive retention. It is read like the 001 of an
  INTERMARC or UNIMARC record, which the floor holds as an identifier.
