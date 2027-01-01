# 0203 — Two decisions on one record are a collision

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0127](./0127-records-of-one-identifier-are-sorted-before-any-is-written.md), [ADR 0034](./0034-library-api-and-edn-ir.md)

## Context

IR documents may be concatenated. The digest that tells a repeated record from
a different one read neither statuses nor annotations: a record accepted in one
copy and rejected in the other was "repeated", and the first copy won.

And a line was written without knowing that it reads back: a decision dated by
a `java.time.Instant` gave a file no reader opens.

## Decision

The digest holds each claim's status and the record's annotations. Copies a
curator decided otherwise are a collision: none is written, and both places
are named.

`ir/->edn-line` reads each line again and refuses, naming the value, what does
not come back equal. An instant is written as `#inst`, to the millisecond.

## Consequences

- An uncurated record and its curated copy in one document collide too.
- Writing IR costs one more read of each line.
