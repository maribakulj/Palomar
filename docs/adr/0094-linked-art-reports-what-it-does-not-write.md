# 0094 — Linked Art reports no loss of what its document writes

- Status: Accepted
- Date: 2026-12-23
- Extends: [ADR 0092](./0092-a-field-written-through-its-twin.md)

## Context

ADR 0092 stopped the RDF view from reporting as lost a field it writes
through its canonical twin. Linked Art had the same fault, and worse. Its
loss report named every predicate outside its profile as dropped. That
covered every native field, including a 245 `$a`, a 100 `$a`, a 020 `$a`
or a 653 `$a` whose value the document writes through the canonical fact
read from it. It also covered the floor's title and date, which the
profile writes as a Name and on a time-span. On one MARC 21 record of
the DNB, eleven such fields were reported lost though written.

The audit of Linked Art reads the document's strings and was not misled.
The loss report was, and it is what a user reads.

## Decision

1. A canonical fact counts as written by the Linked Art document when its
   value sits where the profile puts it:
   - a title in a Name outside a time-span;
   - a date in a time-span's Name or label;
   - an agent as the label of a Person or a Group;
   - an identifier as an Identifier's content;
   - a subject the text is linked to, as before;
   - any other expressed field's value anywhere in the document, unless
     that field is reported lost.

   Values are compared without the ISBD punctuation that ends a heading.
2. A native fact counts as written when its canonical twin, read from the
   same source field into a field the native is lifted to and of the
   same value, is written. This rule is now shared by the RDF view and
   Linked Art (`export-coverage/written-through-twin`). The audit applies
   it too.

   The source field is the fragment of the facts' evidence. ADR 0092 used
   only that, and a DC or MODS fact names no fragment: its evidence holds
   the selector of the element read, relative to the record's root. That
   selector is now the key (`source-keys`). Two facts of one record read
   from the same element are twins, as two facts of one MARC field are.
   Without it, no DC or MODS native was ever written through its twin. On
   300 records, the RDF measure counted 1,024 DC and 743 MODS identifiers
   lost, though their canonical twins were written.
3. A reference from the record to a fragment counts as written when every
   value of the same field on the fragment is written. A DC title, for
   instance, is the record pointing at the fragment that holds it.

   With these keys, a DC subject's `xml:lang` is written through the
   subject's language, which the RDF view writes as its heading's tag
   (`"Climate change"@en`). It is no longer reported, so the RDF audit now
   reads a subject's language from the tags of its node's literals. Until
   now that loss report was what accounted for the language. A heading
   written without its tag is flagged.
4. A native field, the floor's title or its date is no longer reported
   lost when every one of its values is written. Every other loss is
   reported as before, including a canonical field's own loss.
5. LIDO objects keep their own report (`object-losses`). This change
   applies to bibliographic records and IIIF manifests.

## Consequences

The output does not change. On one page of six corpora (500 records), the
Linked Art export losses reported fall from 28,965 to 23,736. The native
fields reported fall from 21,193 to 16,842, and the titles and dates from
1,091 to 213. Of the MODS natives, 264 of 886 are left; of the DC, 645 of
1,475. The titles and dates left are values the document does not write.
A MODS date such as `199u` or `[199-?]`, or a HAL record's DC date, sits
on no time-span.

The rule errs on the side of reporting. A value the document writes
under another form, such as a date written as a normalised timestamp, or
a heading written with its dates, stays reported. A value it writes for
another fact counts only where that fact's kind sits: a title equal to a
subject label is not taken for written. The audit stays faithful on one
page of each of the eight corpora.
