# 0087 — Dublin Core writes a form as `dc:type`

- Status: Accepted
- Date: 2026-12-23
- Amends: [ADR 0077](./0077-a-subject-s-language-and-dublin-core-subjects.md)
  (decision 4)
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E3), [ADR 0085](./0085-a-loss-accounts-only-for-what-it-names.md)

## Context

ADR 0077 had Dublin Core write every subject as `dc:subject`, a form
included, and report its relation lost. DCMI defines `dc:subject` as "the
topic of the resource" and `dc:type` as "the nature or genre of the
resource". A form term written as `dc:subject` (`Excerpts`, `Woodcuts`,
`Juvenile literature`) says what the resource is about, where its source
says what it is: a value in the wrong role (E3), which a loss on its
relation declares but does not undo. The Library of Congress's own MARC to
DC stylesheet (MARC21slim2OAIDC) writes a 655 as `dc:type`. The LoC corpus
has 2,549 fields 655 in its 2,000 records, the DNB's 1,627: each was written
as a topic.

The audit did not see it: the kind and relation of the subject, reported
lost and naming its heading, accounted for the heading read back as a
topic.

## Decision

1. Dublin Core writes a subject of relation `:form` as `dc:type`, with its
   language, and every other subject as `dc:subject`.
2. A DC reading does not read `dc:type` as a subject (ADR 0077, decision 3,
   unchanged): the export reports each form as `:under-specified`, naming
   its heading, and does not report its kind or relation, which are not
   written in another role but not as a subject at all.
3. The DC reader reports each value of an element it does not read, not
   each element once: a loss names what it accounts for (ADR 0085).
4. The re-import audit takes a value read back in its field, in a role the
   record does not give it, as accounted for only by a loss of that value's
   role (aspect `:qualifier`); a loss of the value says it is not written,
   which its presence contradicts. A value the reader drops is explained
   when an `:under-specified` loss of the export names it in the field the
   record states it in.

## Consequences

A form survives a DC export in the element made for it, and a form written
as a subject is flagged. A DC record read back has no form: the round trip
loses it, reported. A loss that reported a role by naming its value with
the aspect `:value` no longer excuses that value read back in another role;
such a loss must say `:qualifier`.
