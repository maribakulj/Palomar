# 0143 — A field lost beside a form of the same string is reported

- Status: Accepted
- Date: 2026-12-26
- Amends: [ADR 0142](./0142-the-audit-checks-a-design-and-no-role-loss-excuses-more.md)
  (corrects the record it names)

## Context

The V9 control lot, now development data, flagged LoC 21898349 in its
Dublin Core output. The record has a uniform title "Songs." (240 $a) and a
genre "Songs." (655 $a, lcgft).

The output itself is right:
- The uniform title is not written, and a loss says so
  (":canon/uniform-title is not written by the Dublin Core export").
- The genre is written as `dc:type`, and an under-specified loss says that
  a Dublin Core reading takes it for no subject.

The audit was wrong. It found the string "Songs." in the output and so
checked the uniform title. A field loss accounts for such a value only
when the re-import reads the string back in another field the record
states. The re-import drops a `dc:type` it cannot place, so nothing was
read back, and the uniform title was counted unaccounted. The record was
flagged for a value that was not written and was declared lost.

ADR 0142 also named the wrong record. Its last missed mutation, a
contributor written as `dc:creator`, is LoC 23218975, not 21898349.

## Decision

A value not read back in its field is explained by the loss of its field
also when the export says it wrote the same string from another field the
record states, in a form a reading does not place: an under-specified loss
of that other field with that value. The value must be stated in that
other field. Otherwise the string in the output is the lost value itself,
written in the wrong field, and it stays unaccounted.

## Consequences

- LoC 21898349 is faithful in Dublin Core.
- The same string written as `dc:type` with no genre to account for it is
  still flagged.
- The record of the last missed mutation of ADR 0142 is LoC 23218975.
- Tests: `palomar.form-elsewhere-audit-test`, on a synthetic record and on
  the real one (`test/fixtures/campaign/loc-21898349.xml`).
