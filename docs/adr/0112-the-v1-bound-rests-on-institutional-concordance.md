# 0112 — The V1 bound rests on concordance with the institutions' conversions

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (§4, the measured bound)

## Context

ADR 0079 rests the V1's measured error bound on a person who catalogues,
checking 300 records per guaranteed source format field by field. No such
check has been made. It would take 25,227 facts, and a bound that waits on
it bounds nothing.

What a person would bring is a reading of the source that does not depend
on Palomar's code. The institutions that produce the records publish one
of their own: the same record in another format, through their own
conversion (the DNB's MODS, DC and RDF; the LoC's MODS and MARC; the BnF's
Dublin Core; HAL's structured record; museum-digital's JSON; the Städel's
and the YCBA's OAI DC). The V5 tooling (`dev/oracle/`) compares Palomar's
reading of each record with it, fact by fact (`[field role value]`), on
every record of every corpus for which one is published.

## Decision

1. The V1 bound is the concordance with the institution's conversion, not
   a check by a person. For each source format, the release states the
   records and the facts compared, and the facts Palomar states that
   neither the institution's conversion nor the source says
   (*palomar-only*, the class of errors).
2. With no *palomar-only* fact among *n* records compared, the release
   bounds the share of records with such a fact at 3/*n* at 95 %
   confidence. It counts records, not facts, because the facts of one
   record are not independent.
3. The release says "concorde avec la conversion de l'institution",
   never "vérifié par une personne". It names the fields no oracle covers.
   A field is in the bound only where an oracle covers it. Otherwise the
   audit (ADR 0082) and the output invariants (ADR 0081) cover it, and
   nothing more.
4. A corpus with no published second reading (the BnF's INTERMARC
   authorities) has no bound. IIIF has only an independent re-reading of
   its JSON. The release marks that reading as weaker.

## Consequences

The bound measures agreement with an institution. An error that Palomar
made exactly as the institution's own conversion does is not seen. Two
oracles for one source (the DNB's MODS, DC and RDF) narrow this without
closing it. A check by a person remains possible later, and would add
to this bound rather than replace it.
