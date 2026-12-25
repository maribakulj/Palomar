# 0117 — The audit compares the kind of each agent

- Status: Accepted
- Date: 2026-12-25
- Amends: [ADR 0113](./0113-an-inferred-actor-is-stated-as-its-field-reads-it.md) (what the audit checks of an actor)
- Applies: [ADR 0115](./0115-a-lido-actor-of-no-stated-kind-is-no-person.md), [ADR 0116](./0116-marc21-writes-an-agent-in-the-field-of-its-kind.md)

## Context

ADR 0113 made the audit compare a record's inferred actors with its own
floor. It did not compare the output: an export that wrote a corporate
body as a personal name, or a Linked Art Group as a Person, kept every
name and every role, so the re-import or the structure read the same
facts and the audit called it faithful. The value and kind mutations
added to the campaign's mutation run (the plan's R1) showed this on 40
LoC records:
- MARC21 `body-to-person` (a 110 or 710 rewritten as a 100 or 700) was
  caught 7 times of 19. Only the bodies with a `$b` were caught, by the
  `$b` a 700 does not read.
- Linked Art `group-to-person` was caught 0 times of 38, and
  `person-to-group` 0 of 14.

On 40 BnF INTERMARC records, Linked Art was caught 0 times of 26 and 0 of
13.

## Decision

1. A re-imported output (MARC21, MODS) is read for its mentions. An agent
   that the re-import reads with a kind (person, group, family) is
   `:invented` when the record names it but never with that kind. That
   covers a body written as a personal name, a person written as a body,
   a family written as a person, and an agent of no stated kind written
   as one's. A name the re-import reads with no kind (a MARC21 720) is not
   compared here. Nor is a name the record does not state: the string
   audit already covers it.
2. A Linked Art output is read for its `Person` and `Group` nodes. A node
   whose `_label` is the name of an actor or a mention of the record is
   misattributed (`:actor-class`) when the record never gives that name
   that kind. An E21 Person or a person mention is a `Person`. An E74 Group
   or a group or family mention is a `Group`. An E39 Actor is neither
   (ADR 0115). A mention of no stated kind may be either.
3. A name both a person and a body in one record is not compared: the
   record states both, and the output may write either.
4. The Linked Art export stops writing a publisher of no stated kind as a
   `Group`. Its check under decision 2 found this on every MARC sample: a
   260 or 264 `$b` ("C. Ballard", "apud L. Roulland", "dtv
   Verlagsgesellschaft") states no kind, and the graph makes it an E39
   Actor. A publisher is the actor of the Publishing activity only when its
   source states the kind: an E74 Group or a group or family mention is a
   `Group`, an E21 Person or a person mention a `Person`. Otherwise it is a
   statement of that activity (`referred_to_by`, Brief Text, as notes are).
   The name stays in the document, on the activity, with no kind. The view
   counts such a statement as the agent written (ADR 0094).
5. A Linked Art actor that bears no id takes an identity claim's
   `equivalent` by its name only when that name is of one agent occurrence
   of the record. Before this change, a creator and a publisher of one name
   were a Person and a Group, and the two types kept the name from
   matching. With the publisher a statement, a claim about the publisher's
   occurrence would have gone to the creator's Person. A name of several
   agent occurrences now gets no equivalent unless an actor bears the
   claim's local agent id. Otherwise the claim is reported as not written.

## Consequences

- The audit checks kinds in the output the way it checks roles: an agent
  of the wrong kind stays flagged even when every value is in place.
- A source whose reader reads kinds from a field the export does not write
  in kind would be flagged. The campaign measures that before the change is
  accepted.
- A local agent whose source states no kind is still an E21 Person in the
  graph (`mentions/node-class`), and a creator of no stated kind is a Linked
  Art `Person`: a DC `dc:creator`, a MARC21 720 of blank first indicator.
  This change does not settle that. It is the next step of the plan.
