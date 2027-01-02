# 0292 — Linked Art gives the dates of a life

- Status: Accepted
- Date: 2027-01-02

## Context

`born` and `died` are members of a Person's own document. The schema of Linked Art
allows a reference to a person, in `carried_out_by` or `assigned`, an `id`, a `type`, a `_label`
and `equivalent`, and nothing else. Palomar writes the documents of a resource, and none of a person: the dates
were declared lost.

## Decision

The first activity or assignment of a document that names a person who has dates is
described by a text, in its `referred_to_by`, of the type *Life Dates Statement*: `Hugo, Victor (1802-1885)`. It
is said once for each person, in the source's own words. Activities, attribute
assignments and creations have that member in the schema, and the documents stay valid.

A document of each person, with `born` and `died`, is not written: it would assert an entity that the
institution's authority file holds, from what one heading says of it.

## Consequences

- The dates are declared lost no more where they are said. Those of a body still are.
- The audit takes the text for the dates of that person only.
