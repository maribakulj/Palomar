# 0100 — A numeric subfield is no part of a MARC21 heading

- Status: Accepted
- Date: 2026-12-24
- Amends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)

## Context

A MARC21 subject field's heading is its name or term subfields; its
control subfields (ids, sources, linkage) are not part of it. The subject
reading listed them as `$0`–`$6`, `$8` and `$e`. In MARC 21 every numeric
subfield is a control subfield: `$7` (control subfield, data provenance)
and `$9` (local) were missing.

The DNB marks the fields of its subject chains with `$9 rswk-swf`. The
heading read was "Symboldidaktik rswk-swf", beside the "Symboldidaktik" of
the same concept from another field, and every target wrote it. In the
DNB corpus, 223 subject fields of 67 of the 3,000 records carry a `$9`;
none of the Library of Congress's. The audit, which compares Palomar's
reading with its output, did not see it: the output wrote what was read.
The V5 oracle did: the heading is in neither the source's heading
subfields nor the DNB's Dublin Core of the record.

## Decision

Every numeric subfield, `$0` to `$9`, is a control subfield of a MARC21
subject field, not part of its heading.

## Consequences

The 223 headings are read without the marker. A `$7` or `$9` is still a
native value of the record, reported where it is not written.
