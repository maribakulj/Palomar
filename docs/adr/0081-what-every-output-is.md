# 0081 — What every output is

- Status: Accepted (the refused types partially superseded by [ADR 0195](./0195-the-marc-21-type-of-a-bnf-record-is-the-bnf-s-own.md))
- Date: 2026-12-22
- Applies: [ADR 0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md)
  (E1 in part, E6; safety before loss)

## Context

ADR 0079 counts an output its target's schema or syntax rejects as an
error (E6), and a stray character as an altered value (E1). Neither was
checked on the outputs: the audit compares values, not documents. Checked
against the outputs the December campaigns wrote (s7 and s8b, 2 000 records
per corpus and target), three things were wrong:

- **No MARC 21 output was valid MARCXML.** The bibliographic export wrote
  no leader, which the MARC 21 slim schema requires: 2 000 records out of
  2 000 in every corpus.
- **Text was not in Unicode NFC.** A source in NFD (a letter, then its
  combining accent, as MARC-8 conversions write it) was written as it came:
  in the DNB corpus 880 to 1 903 records out of 2 000 per target, in the LoC
  MARC 21 and MODS corpora 122 to 239, one INTERMARC record.
- **Control characters**, which ADR 0080 has since read out at the source.

A leader is not a formality. Its Leader/06 (type of record) and 07
(bibliographic level) state what the resource is, and MARC 21 has no code
for "unknown" in either. The floor carries neither.

## Decision

1. **Every output of a guaranteed conversion holds three invariants**: no
   control character but tab, line feed and carriage return; its text in
   NFC; valid in its syntax. MARCXML is validated against the MARC 21 slim
   schema and MODS against MODS 3.7, both vendored under
   `resources/palomar/schemas/www.loc.gov/` with the schemas they import,
   never fetched; Dublin Core holds in each `metadata` only the fifteen
   elements of the element set, as text with at most an `xml:lang`, which
   is what `simpledc` allows; the RDF targets parse in Jena, strictly; IIIF
   and Linked Art are JSON documents with their context, `id` and `type`
   (Linked Art's own schema, stricter than Linked Art, stays its
   conformance eval's). `palomar.eval.output-invariants` checks them, in a
   property test over generated hostile records of the seven source
   formats, and in every campaign.
2. **Text is read in NFC.** A record is put in NFC before it is normalised,
   so that the mappings, the tables and the outputs see one text. NFD and
   NFC are canonically equivalent: nothing is lost, and nothing is reported.
3. **The MARC 21 leader says what the source says.** Leader/06 and 07 are
   taken from the source's own leader, through code tables kept to the
   codes whose definitions say the same:
   - MARC 21: copied, when they are MARC 21 codes (LoC, *MARC 21
     Bibliographic, Leader*);
   - UNIMARC: record label positions 6 and 7 (IFLA, *UNIMARC Bibliographic,
     Record label*): `a b c d e f g i j k l r` give `a t c d e f g i j k m r`;
     `m` (multimedia) is not a MARC 21 kit, which is meant for instruction;
     an analytic (`a`) is a part of a monograph or of a serial, which
     MARC 21 tells apart;
   - INTERMARC (B): guide position 22, type of document, and 08, type of
     record (BnF, *INTERMARC (B), zone 000*, version 11.7, October 2019): a
     printed text is `a`, a moving image `g`, an object or a numismatic
     object `r`; music is printed or manuscript (the BnF's own UNIMARC of
     the same records writes `c` for 312 and `d` for 170), a fixed image
     projectable or not, a sound recording musical or not, so none of them
     has one MARC 21 code; a monograph, a serial and a collection of pieces
     are `m`, `s`, `c`.

   The status (05) is the source's when MARC 21 has its code, else `n`;
   the coding scheme is Unicode, as the output is; encoding level and
   cataloguing form are `u` (unknown), which MARC 21 defines; lengths and
   base address are left at zero for a MARC tool to compute.
4. **A record of no known type is not written in MARC 21.** The export
   writes nothing for it, warns, and reports every value it holds lost
   (`:inexpressible`), as the IIIF export does for a manifest with no
   canvas. Writing a type the source does not give would be an invention
   (E4), writing none an invalid record (E6).
5. **MODS's type and issuance are not read for now.** The inverse of the
   LoC's own MARC 21 to MODS stylesheet (`MARC21slim2MODS3-7.xsl`) is exact
   for a type of resource, but not for issuance: `monographic` comes from
   Leader/07 `a`, `c`, `d` or `m`, `serial` from `b` or `s`. On the LoC
   MODS corpus that leaves 19 records out of 1 500 with a level. Reading
   more of the record to tell them apart (a host item, the collection
   attribute) is a loss to recover under the controls (the plan's V7), not
   a code table.

## Consequences

MARC 21 is written from the MARC family's sources only, and from them for
the types the tables give; from MODS, Dublin Core, LIDO and IIIF it writes
no record and reports why. That is a loss the campaigns measure; each
record it costs was an invalid one. Every output a campaign writes is
checked, and a violation is an error of the campaign's verdict.
