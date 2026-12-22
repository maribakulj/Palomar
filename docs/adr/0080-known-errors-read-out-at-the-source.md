# 0080 — Known errors, read out at the source

- Status: Accepted
- Date: 2026-12-22
- Amends: [ADR 0078](./0078-intermarc-subjects-as-the-bnf-documents-them.md)
  (decision 4: an undated 619 `$z` is no longer read as the term's source)
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (safety before loss)

## Context

ADR 0079 counts as an error a value written in a form its source does not
give (E1) and a value read from the right text as the wrong thing (E2).
Four were known before the V1, all passed by the fidelity audit, which
compares an output with Palomar's own reading:

- **Non-sorting marks.** MARC 21 in Unicode marks the part of a value that
  is not sorted with U+0098 and U+009C (Library of Congress, *MARC 21
  Specifications*, part 1, "General character set issues": "non-sorting
  character(s) begin, 88(hex) in MARC-8 and 98(hex) in Unicode encoding";
  "non-sorting character(s) end, 89(hex) in MARC-8 and 9C(hex) in Unicode
  encoding"). The DNB's records use them (1 509 pairs in the campaign's
  3 000 records: 245 `$a` "␘Der␜ Duft des Kaffees", 100 `$a` "Volxem,
  Susanne ␘van␜"); the BnF's UNIMARC records use U+0088 and U+0089, the
  same marks in ISO 6630 (14 pairs). No UNIMARC page could be read to
  confirm it; the data shows the marks in pairs around an article. Palomar
  wrote them in every target: 605 to 638 DNB records out of 2 000, 4 to 9
  UNIMARC ones.
- **Control characters with no meaning.** A few source values hold a C1
  control character that is a decoding accident: museum-digital's
  "Dienstschirmm\x81tze" (6 values), a BnF INTERMARC note's "\x931685\x94"
  (one). Written as is, the output carries a control character; written
  without it, a word the source does not give ("Dienstschirmmtze").
- **An undated 619 `$z`.** The BnF documents 619 `$z` as "Source du
  mot-matière ou Subdivision chronologique". ADR 0078 read it as a period
  when it is a date and as the term's source otherwise. Of the 145 undated
  values in the corpus, 144 are sources (HL, HA, "Actes royaux", "Factums
  FA") and one is a period ("Antiquité"): nothing documented tells them
  apart.
- **A repeated heading.** Two BnF INTERMARC authority records repeat their
  100, a field the BnF does not repeat: three 100s (Martin, Alexander M. /
  A. M. / Aleksandr M.), or one 100 with three `$a` (Martin, Martin,
  Buschjan). The name joins the first `$a` with the first `$m`: the other
  values were lost unreported, and "Martin" alone was written as a name
  the record does not give.
- **Three IIIF verdicts the audit got wrong.** A MARC 21 540 `$3` "digital
  reproduction", which says the rights are the digital surrogate's as the
  manifest does, was read as an invented value (4 manifests); the language
  of a provider's label, lost with the provider, was read as a role lost
  unreported (1); an attribution of a manifest the IIIF export writes
  nothing for, and reports wholly lost, was looked for in pairs that an
  empty output cannot hold (1).
- **The audit did not see import losses carried by a record.** A stream
  carries the reading's losses on the record; the audit counted only the
  importer's.

## Decision

1. **Non-sorting marks are read out.** The MARC family's reader reads a
   subfield without U+0088, U+0089, U+0098 and U+009C, in its native
   assertion and in its field's locator alike. The sorting instruction is
   reported lost at import, one loss per subfield, of aspect `:qualifier`:
   the value is kept, what is not sorted in it is not.
2. **A value holding a control character is withheld.** After the reading,
   any assertion whose value holds a C0 control character other than tab,
   line feed and carriage return, DEL, or a C1 control character is
   withheld for review: its status is `:needs-review`, so no fact target
   states it, and the character is replaced by U+FFFD, so that no output,
   a history or `--with-proposals` included, carries a control character.
   Each such value read from the source is reported lost at import.
3. **An undated 619 `$z` is not read.** A dated one is a period, as
   before; an undated one is neither the term's source nor a period, and
   is reported lost at import with its value. The 619 `$2` stays the
   term's source.
4. **A joined value is read from one value of each part.** When a field
   that a combining mapping joins (INTERMARC 100 `$a` and `$m`, the only
   one) holds two different values on the record, no joined value is
   stated, and each value is reported lost at import.
5. **Three audit corrections.** A native value that a mapping is restricted
   to (`:mapping/where {:materials …}`) is placed when the coord that
   mapping states is read back; a coord in a role (a provider's label
   language) is accounted for by a loss of the field it qualifies in that
   role; an output that writes nothing pairs no attribution, and the
   export's losses account for its values.
6. **The audit reads the import losses a record carries**, as it reads the
   importer's, to account for an absent source value and to count what the
   reading lost against the retention. A record's projection diagnostics
   still account for nothing.

## Consequences

No output of the perimeter carries a non-sorting mark or a control
character, and the tests say so for every guaranteed target. The DNB's
titles lose their sorting instruction (reported); a later reading can write
it where a target has room for it (a MARC 21 245's second indicator). 144
INTERMARC source codes are reported lost rather than written, the price of
not writing "Antiquité" as one. Seven corrupt values are withheld rather
than stated, and two authority records state no name. The audit's three
corrections widen no acceptance beyond its case: each needs the very value,
coord or loss the record states.

## Alternatives

- *Keep the marks, as the source gives them.* Rejected: they are no text,
  and every target but MARC 21 has no use for them.
- *Drop a control character and write the rest.* Rejected: it writes a
  word the source does not give.
- *Decode a C1 character as Windows-1252* (0x93 as a quotation mark).
  Rejected: a guess about how the source was damaged.
- *Keep reading an undated 619 `$z` as a source, listing the period words.*
  Rejected: a list of words the BnF does not publish would be Palomar's
  guess.
