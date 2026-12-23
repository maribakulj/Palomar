# 0085 — A loss accounts only for what it names

- Status: Accepted
- Date: 2026-12-23
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E3, E5), [ADR 0082](./0082-the-audit-s-blind-spots.md)

## Context

The mutation campaign run on the V3 code (`dev/campaign/mutate.clj`, 150
records a corpus) still missed two operators on the BnF's UNIMARC corpus:

- **MODS `creator-role-dropped`, 86 of 125.** The MODS export writes a
  contributor as a bare `<name>` and reported it with one record-level
  loss on `:canon/agent` that named no value. The re-import audit took any
  value-less loss on a field for "this format does not carry the field's
  roles" (`role-reported?`), so on any record with a contributor (a UNIMARC
  702) the creator's role, dropped, was excused too. A loss of another
  aspect counted as well: a name written once for two occurrences
  (`ambiguity-collapsed`) excused every agent read back with no role.
- **Linked Art `drop-one-type`, 123 of 124.** A record indexed twice under
  one heading and kind ("Portraits", RAMEAU and frTICO) has two subjects
  and one node, so one link, whose evidence names both fragments. The
  export counted only the first fragment as written, and reported the
  second's claims, the record's reference to it included, as "not
  expressed": a value-less loss on `:canon/subject` about the record, which
  accounted for the first subject's heading when the node was dropped.

Both are E5 errors the audit could not see: a value silently lost, excused
by a loss about something else.

## Decision

1. A loss that says a field's roles are not carried names **each value
   whose role is lost**: the MODS export reports one loss per contributor,
   with its name.
2. A value read back with no role is excused only by a value-less loss on
   its field **of aspect `:qualifier`** (the role), never by a loss of
   another aspect. A value-less loss of any aspect still accounts for a
   value written under another field because its own is not written at all.
3. Linked Art counts as written **every subject fragment a written link
   names**, not its first: two subjects that share a node are both written,
   and neither is reported.

## Consequences

The re-import audit flags a creator's role dropped on a record that also
has a contributor, and a subject dropped from a node it shares. A loss
naming no value remains a statement about a whole field, so an exporter that
reports one about a field it in fact writes masks a drop; such over-reporting
is a defect of the exporter, and the mutation campaigns are what find it.
