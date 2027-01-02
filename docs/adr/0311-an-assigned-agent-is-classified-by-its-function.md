# 0311 — An assigned agent is classified by its function

- Status: Accepted
- Date: 2027-01-02

## Context

An agent who did not create the whole is assigned to the resource by an
`AttributeAssignment` of Linked Art. Its `assigned_property` was the IRI of the function, a
type of ours. That key names a relationship of the Linked Art model, such as `about`, and a
program that looks for the relationship finds none.

## Decision

The assignment is `classified_as` the function, and has no `assigned_property`. Only a
real property is named there: `about` and `conceptually_part_of` (ADR 0243). The graph is
unchanged: P177 takes a type.

An `access_point` is a URI: a number of the catalogue's own is not written, and is
declared. The distribution of a resource whose class has no `used_for`, and the other
name of a place whose reference has one label, are declared too.

## Consequences

The function is still on the assignment, with its label. The audit refuses an
`assigned_property` that is no property. **Breaking** for who read the function there
(this replaces that point of ADR 0199).
