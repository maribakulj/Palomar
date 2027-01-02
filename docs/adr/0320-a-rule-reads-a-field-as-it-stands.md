# 0320 — A rule reads a field as it stands

- Status: Proposed (trial on INTERMARC; measured in `docs/eval/field-occurrence-trial-2027-01.md`)
- Date: 2027-01-02
- Extends: [ADR 0031](./0031-source-evidence.md), [ADR 0083](./0083-a-unimarc-name-is-read-within-its-field.md), [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md)

## Context

An audit (2027-01-01, core, F7) found that the occurrence of a field is not in
the model, and that the mapping recovers it from provenance. The proposal was
to make each occurrence a node that interpreted claims point to.

The repository shows that the first half is done. The importer keeps each field
as a fragment, whose locator holds its tag, occurrence, indicators and ordered
subfields. Statements (ADR 0190), agents (`mentions`), subjects, relators and
identifiers read that locator, and the claims of the floor cite the fragment.

One reader did not: the mapping engine. It reads the flat native values
(`:intermarc/f700_a`), a set of triples in which two fields of one value are one,
and groups them by the fragments their evidence names. ADR 0080, 0083, 0097,
0099, 0101 and 0155 each corrected that grouping.

## Decision

- **The node of a field is its fragment.** No second node is made.
  `palomar.plugins.fields` reads it: the fields in order, each subfield with its
  place, and the evidence of a place.
- **A rule with `:mapping/read :occurrence` reads each field on its own**, its
  subfields in order, and looks for nothing in evidence. Every INTERMARC rule has
  it. The other formats keep their reading until this one is accepted.
- **A value a field says twice** is there twice where the field's order makes the
  text (`Direction. Bureau. Direction`), and once where it does not.
- **The node a rule mints** is named by the occurrence of its field and the rank of
  the value in it, and no longer by a rank among the matches of the rule.
- **A subfield that is not read keeps its place** among those of its code, so that
  the XPath of the next one is right.

## What it gives, and what it does not

It makes two properties hold by construction, which are tested on generated
records: a field is read the same whatever fields stand beside it, and the floor
does not depend on evidence. Without evidence, the former reading loses or changes
5 186 of 10 717 claims of 1 275 records; this one, none.

**It removes no false value of the MODS**, and the rule engine writes only a part of it
(about a quarter of the values, by the counter-check of PR 182): no place, publisher, date
or title. It says nothing of the readers that are not the engine. On 5 292 BnF records it changes 11 MODS documents,
by the order of their elements alone. Put in the version that preceded the V1
corrections, it leaves the 302 false values the independent checker finds there; but the MODS of that version wrote no place and no publisher, so their faults
could not show.

The principle does remove false values elsewhere. `events/own-parts`, which the graph and
Linked Art read, told two subfields apart by their text; PR 182 tells them by their rank
in the field, and counts 81 false values fewer of 132.

A mapping reads the source at import, before any decision is taken: it does not look
at the status of a native value.

## Migration, if it is accepted

1. **MARC 21 and UNIMARC take the same reading.** A probe changes 12 MODS documents
   of 9 096. Then the code that groups by evidence is removed for those formats, which
   is the point: two engines are worse than either. A rule that joins across a
   record (`:combine-within :subject`) is first given its field.
2. **The ids of some floor nodes change** (7 records of 1 275; no N-Triples line).
   An EDN pivot with decisions is carried by `carry-decisions`, which must be tried on
   such a record before the release.
3. **It is merged after the V1 lots are judged**, and measured again on main as it
   then is, with every target.

Not proposed, for want of a fault that asks for it:

- **A claim for each occurrence** (`record → field → value`), so that two fields of one
  value make two claims. In 5 292 records, 225 claims have several fields, and 8 join
  fields of different tags; the one wrong output known, a barcode of 028 and 038, is
  corrected by reading every evidence (PR 178). It would also lift two limits of the ledger (ADR 0300). The cost is every exporter, every
  id and every stored pivot.
- **Premises of derived claims** (ADR 0201, alternatives). The place of a subfield gives
  them an address. It is a matter of curation, to be judged by faults of curation.

## To settle with PR 182

Here an unread subfield keeps its rank in the XPath (`marcxml`). `ranked` in `events`, of
PR 182, gives it none. Whichever is merged second must make the two count alike; a test
of PR 182 covers the case.

## Alternatives considered

- *Native claims on the fragment, a node for each subfield*: the same knowledge as the
  locator, several times the assertions, and every reader rewritten.
- *Leave the engine as it is*: defensible. Its known faults are corrected, and the
  generated records find none left but order.
