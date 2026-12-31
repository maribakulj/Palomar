# 0167 — A statement's agent and date are of the event it states

- Status: Accepted
- Date: 2026-12-31
- Amends: [ADR 0120](./0120-a-date-is-of-the-event-its-field-states.md), [ADR 0127](./0127-records-of-one-identifier-are-sorted-before-any-is-written.md), [ADR 0152](./0152-an-identifier-is-of-the-kind-its-source-states.md), [ADR 0164](./0164-a-meeting-is-named-with-its-parts.md)

## Context

The independent review of the V14 control lot found five places where a
value was written under a meaning its source does not give it.

A MODS `originInfo/publisher` was read as a publisher whatever the
`eventType` of its `originInfo`: the digitizer of a digitization, the
printer of a manufacture became the resource's publisher in every target.

An INTERMARC 260 was read as a publication whatever its second indicator.
INTERMARC B 11.7 defines it: blank undetermined (the address), 1 a
publication, 2 a distribution, 3 an audiovisual and 4 a phonographic
production. A 260 of a distribution made a publication event of the
distributor and a date of publication of its date (6 such fields in the
BnF corpora, against 144 of a publication and 1 231 of none).

The MARC 21 export of a MARC 21 meeting wrote its `$a $q $e` and its `$0`,
not its `$n $d $c`: the heading named the series of meetings, the `$0`
the session (DNB 368845389).

Linked Art typed `ISBN` the content of a 020 `$a`, which AACR2 fills with
a qualifier and ISBD punctuation ("1856979253 (lib. bdg.) :").

A conversion that withheld the different records of one identifier
(ADR 0127) said so as an error, and exited 0.

## Decision

A MODS `publisher` is read in an `originInfo` of a publication, or of no
stated event; in any other it is no publisher, and is reported as a value
not read.

An INTERMARC 260 states its event by its second indicator: 1, or none, a
publication (the address, as a MARC 21 260); 2 a distribution, its `$d` a
date of distribution and no event made; 3 and 4 a production, its `$d` a
date of production.

The MARC 21 export of a MARC 21 meeting writes its `$n $d $c` in the
heading, with their codes, as it writes its `$q $e` (ADR 0164).

Linked Art types an identifier ISBN or ISSN only when its content has the
form of one (ten or thirteen digits, eight for an ISSN, hyphens and spaces
aside); otherwise it is an identifier of no stated kind.

A conversion that withholds the records of a collision and writes others
exits 4.

## Consequences

Each is less precise or as precise, never contrary: a digitizer or a
distributor is no longer a publisher, a distribution no publication, a
qualified ISBN an identifier of no kind. A pipeline sees a collision by its
exit code.
