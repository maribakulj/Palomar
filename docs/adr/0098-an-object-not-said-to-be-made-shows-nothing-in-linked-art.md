# 0098 — An object not said to be made shows nothing in Linked Art

- Status: Accepted
- Date: 2026-12-23
- Amends: [ADR 0056](./0056-who-did-what-and-what-it-shows-are-rules.md)

## Context

The CRM view's rules say what a made object shows: a subject is depicted
(`P62`) or what its visual item is about (`P65` → `E36` → `P129`), by the
subject set's type and the vocabulary that names it. `P62` and `P65` take
an `E24`: of an object the record does not say was made (no production,
no work type that names an artefact), the CRM view states neither, and
reports each subject lost at projection.

Linked Art writes such an object as a `HumanMadeObject`, its only class for
a physical object, and reports the class under-specified. Its subjects it
wrote as what the visual item is `about`: any subject the CRM view does not
say is depicted. For an object not said to be made the CRM view says
nothing is depicted, so every subject became `about`, a role the record
does not give it. The Linked Art audit flagged them as invented: 1,215
labels on 58 of the 140 museum-digital LIDO pages (a stage accessory of a
folk-metal band, "about" Folk metal).

Fixing the audit to want these labels would accept a role chosen by
default, never by the record: the same subject typed a description is
depicted on a made object. That is a guess, and V1 writes no guess.

## Decision

Linked Art writes no subject of an object not said to be made: no
`represents`, no `about`, no visual item unless rights are stated of it.
Each subject concept, person and place is reported dropped at export,
saying why.

The audit reads an object's names from the entities of a physical
object's class as well as from the subjects a production, a material, a
keeper or a subject is stated of: an object stated of nothing else (a
title alone) still has its names, which it wrongly called invented.

## Consequences

What such an object shows is lost, and reported, in Linked Art as in the
CRM view. It is written once the record says the object was made. On the
LIDO corpora (museum-digital, Städel, YCBA), the 58 flagged pages are
faithful, and no page changes otherwise.
