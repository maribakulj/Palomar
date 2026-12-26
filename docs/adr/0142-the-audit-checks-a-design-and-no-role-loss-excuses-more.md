# 0142 — The audit checks a design's creator, and a lost role excuses no more

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md)
  (misattributed creations),
  [ADR 0135](./0135-a-qualifier-loss-accounts-only-for-a-value-read-back-in-its-field.md)
  (a qualifier lost)

## Context

The V9 control lot, now development data, was run through the campaign.
It showed the fidelity audit wrong in both directions.

**A false alarm.** In the CRM views, a LIDO designing event is an
`E65_Creation` that `P94_has_created` an `E29_Design_or_Procedure`
(ADR 0052). The audit read every `E65` that is no `E12` as a Work's
creation. Its actor was then checked against the Work's authors. The
Städel's drawings after a design (Cimabue, "Erfinder") were flagged as
misattributed in seven graph targets, though the output says what the
source says.

**Defects let through.** Mutation found three outputs the audit passed:
- A contributor written as a creator. A loss of the contributor's role
  ("contributor role not carried by MODS `<name>`") accounted for the name
  in any role, a stronger one included.
- A contributor's name dropped from MODS. The same name was still written
  as the publisher. The loss of the contributor's role accounted for it,
  because the name was still read back in its field.
- A subject's place subdivision ("Switzerland.") written as a subject
  heading of its own. The loss of the subdivision accounted for the new
  heading.

## Decision

- An `E65_Creation` that created an `E29` is a design's creation. Its
  actors are checked against the source's designing events. An actor
  there is allowed if its role is not passive and no qualifier says that
  the design is another's or that the actor only took part. A Work's
  creation is checked as before.
- A loss of a value's role accounts for the value written in a role that
  says less, never more. Roles are ranked creator over contributor; other
  roles are not ranked.
- Such a loss accounts for the value only when it is read back in its
  field in no role that the record gives another occurrence of it.
- A loss of a qualifier explains a value read back only when the record
  states that value in that field. A subdivision lost is no heading.

Two mutation operators of the campaign tool changed meaning in no way and
were counted as missed. They no longer apply in those cases:
- exchanging a MARC 100 and 700 that name the same person (a name-title
  added entry of the author's own work);
- dropping one of two `classified_as` entries that name the same AAT
  concept under two labels.

## Consequences

- The Städel's design creations are no longer flagged.
- The three defects above are flagged.
- One missed mutation remains on the V9 lot, and it is no defect. LoC
  21898349 writes the editor of its 100 as `dc:contributor`, because no
  function says that the editor made the content. Writing it as
  `dc:creator` matches the record's floor (a 100 is a creator by its
  field) and the LoC's own crosswalk.
- Tests: `palomar.design-creation-audit-test`,
  `palomar.role-loss-audit-test`.
