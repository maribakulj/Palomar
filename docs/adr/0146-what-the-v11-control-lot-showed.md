# 0146 — What the V11 control lot showed

- Status: Accepted
- Date: 2026-12-27
- Amends: [ADR 0140](./0140-a-rejected-attribution-names-no-maker.md) (a
  former attribution's claim)

## Context

The V11 control lot (2 081 records, seven sources) was run through the
campaign and the oracle battery on `main` at 876272c. Its results were
recorded before any of its records was read
(`docs/eval/controle-v11-resultats-aveugles.md`): 2 outputs flagged of
25 291, 1 mutation missed, 1 record in error by the oracles. Reading them
made the lot development data.

**A stated maker taken out of force.** A LIDO production can name its
maker and also record a former attribution to that same maker. YCBA 54430
names Francis Harwood, then "Formerly attributed to Studio of Francis
Harwood" and "Formerly attributed to Francis Harwood", all by one ULAN
IRI. Städel 3751z names Denis Calvaert, then the same GND actor "nach
Passepartoutnotiz UND abgelehnt". An authority's actor is one node, so
the rules claimed one fact twice: asserted (the maker) and superseded
(the former attribution, ADR 0140). Status join puts superseded above
asserted (ADR 0064). The maker was therefore out of force and written by
no target. Linked Art reported him as one "who only took part", a reason
the record does not give. The audit counted his name unaccounted.

**A former attribution written as a part.** Once the maker held, Linked
Art wrote each former attribution's occurrence as a `part` of the
production carried out by him. The node it names did carry the
production out, but the occurrence says that he formerly was held to.

**An oracle reading the institution's term too far.** DNB 1107253233 is a
manuscript letter (leader `t`) whose 264 has second indicator 0, a date
of production by MARC 21. Palomar writes a production. The DNB's RDF
writes `dcterms:issued`, which the oracle read as a publication, and it
counted Palomar's role as an error.

**An audit residual.** The mutation that drops a Linked Art object's
first type (YCBA 15930, AAT 300015636 "landscape") is missed: the same
IRI is a subject of the visual item in the same document. The audit
checks that each value is written. It does not check under which
relation, so a value moved off one relation it holds under another is
not seen. The output loses a statement and states nothing false.

## Decision

1. A former attribution of an actor of a production makes no claim when
   the same authority's actor is named in that production otherwise. The
   former attribution remains a loss in the targets that state none, as
   ADR 0140 decided.
2. Linked Art writes no occurrence a former or uncertain attribution names
   as a maker or as a part of the production, whatever its node did.
3. The oracle's DNB explainer reads the event a 264 dates by its second
   indicator, as MARC 21 defines it. A role the source codes so, where the
   institution's conversion gives another, is `role-as-in-source`: an
   explained outcome, not an error.
4. The relation-blind residual of the audit is declared in the report. It
   can drop a statement, never add one.

## Consequences

- YCBA 54430 and Städel 3751z are faithful in every target, and their
  maker is written.
- A former attribution alone still names no maker.
- DNB 1107253233 is no longer in error by the oracle.
- The V11 lot is development data. A final measure needs a new lot.
- Tests:
  `palomar.rejected-attribution-test/a-maker-formerly-attributed-too-is-still-the-maker`.
