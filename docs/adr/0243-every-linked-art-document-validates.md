# 0243 — Every Linked Art document validates against the published schema

- Status: Accepted
- Date: 2027-01-01
- Partially supersedes: [ADR 0200](./0200-linked-art-types-a-document-by-what-it-holds.md)
  (documents that do not validate strictly; `part_of` for the work)

## Context

ADR 0200 admitted documents the official JSON schemas refuse: `used_for` and
`part_of` on a `PropositionalObject`, `about` and `part_of` on a
`DigitalObject`, a `part_of` whose object has another class than the schema
gives it (454 records of the acceptance sample, counted by breach). A consumer that validates
rejects the record.

## Decision

**The classes stay those of ADR 0200.** The model's documentation calls the
abstract work the level that "does not even distinguish between text, audio,
video, image", and has no class for recorded or notated music. Its note on oral
histories makes recorded speech a `LinguisticObject`, which Palomar does. A
`LinguisticObject` of music, a `DigitalObject` of a vinyl disc or a
`HumanMadeObject` of an edition would be false; `PropositionalObject` is not.

**What the schema of a class has no property for is said another way**
(`class-properties`):

| what | where the class has the property | otherwise |
|---|---|---|
| the work | `conceptually_part_of` (image, abstract) | `attributed_by`: an `AttributeAssignment` of `assigned_property` `conceptually_part_of` |
| the subjects | `about` | an `AttributeAssignment` of `about` (digital) |
| the publication | `used_for`, an Activity | its statement, which `referred_to_by` already has; an agent of a stated function by an `AttributeAssignment` of it; the country and the coded date as statements "Country…" and "Date of Publication or Production" (abstract) |
| the rights | `subject_to` | a rights statement (digital) |

**The type of an imprint's statement is the event the record states**, in RDF
and in Linked Art alike, as MODS says it (`statement-export/nature`): a
"Production Statement" for the 260 of an unpublished MARC 21 resource, an
"Imprint Statement" for a field that may be of several events (a 264 or 214 of
no known indicator, the UNIMARC 210 of an unpublished resource), and a
"Publication Statement" for a publication alone.

The `AttributeAssignment` with `assigned_property` is the pattern the model
documents for a relation it has no other property for, and its `assigned` may
be anything. `part_of` is for a text that is a part of a text, and is no longer
used for the work.

**The tests validate** each document of every bibliographic fixture against
the schema of its class.

## Consequences

A reader that looks for the publication of a recording finds a statement, not
an event: the class allows no more. The documentation lists
`conceptually_part_of` for a textual work, and the schema does not: the schema
decides, and a text has the assignment.
