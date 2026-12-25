# 0116 — MARC21 writes an agent in the field of its kind

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0081](./0081-what-every-output-is.md) (the MARC21 export's datafields)
- Applies: [ADR 0101](./0101-a-corporate-name-is-read-with-its-subordinate-units.md), [ADR 0106](./0106-a-marc21-uncontrolled-name-is-a-contributor.md), [ADR 0113](./0113-an-inferred-actor-is-stated-as-its-field-reads-it.md)

## Context

The MARC21 export wrote every agent as a personal name: the main entry a
100, every other agent a 700, with blank indicators. A corporate body read
from a MARC21 110, an INTERMARC 110 or a UNIMARC 710 was a 700 "Indiana.
Department of public instruction." or a 100 "France. Parlement de Paris".
That field states a person, and its name puts the body's subordinate unit
in `$a`. A family lost the first indicator 3 that says it is a family. The
independent review of 24 December listed this as I1.

## Decision

1. An agent is written by the occurrence it was read from (the mention
   whose whole name, `mentions/full-name`, is the agent's):
   - a person: a 100 or 700;
   - a family: a 100 or 700 with first indicator 3;
   - a corporate body: a 110 or 710, with the source's entry element in
     `$a` and its subordinate units (MARC21 and INTERMARC `$b`, UNIMARC
     `$b`) in `$b`;
   - a MARC21 main-entry meeting: a 111, its units in `$e`.
2. From a MARC21 source, a person's or a body's first indicator is the
   source field's. From another format it stays blank, which MARC reads as
   undefined and not as a stated value. INTERMARC and UNIMARC do not state
   MARC21's forms of entry (surname, jurisdiction, direct order), and
   guessing one would state what the source does not say.
3. An agent that no occurrence gives a kind to (a MARC21 720, which states
   none, ADR 0106) is written as a 720 with a blank first indicator. It is
   never the main entry.
4. A UNIMARC meeting (710 first indicator 1) is written as a 110 or 710.
   MARC21 enters a meeting under a corporate name there. The MARC21 export
   writes no 711, since the floor reads none.

## Consequences

The re-import of the output reads the same whole name: the MARC21 110/710
mapping joins `$a` and `$b` with ". ", as the INTERMARC and UNIMARC ones
do. The loss declared for indicators now says that an agent's first
indicator is written. The other fields keep blank indicators.
