# 0196 — A MARC 21 coded field says what its source codes, and a number is in its field

- Status: Accepted (partially superseded by [ADR 0231](./0231-an-identifier-says-what-it-is-the-number-of.md))
- Date: 2026-12-31
- Applies: [ADR 0190](./0190-the-floor-carries-the-areas-of-the-description.md)
- Amends: [ADR 0105](./0105-a-marc21-number-field-is-an-identifier.md): an identifier is written in the field of its kind

## Context

The 008 is mandatory in MARC 21 and was not written. The floor carries the
coded dates, country and languages. An identifier of any kind was an 024 of
unspecified type, an ISBN included.

## Decision

**008.** Each position is what the source codes, or MARC 21's fill character
`|`, "no attempt to code".

- 00-05, date entered on file: the source's own (INTERMARC 008/0-5, UNIMARC
  100 `$a` 2-7), else blanks, since a fill is not allowed there. Never the
  date of the conversion.
- 06: the Library of Congress's table for UNIMARC; for INTERMARC, as the BnF
  converts it to UNIMARC (`c` is a serial's `c`, a monograph's `m`; `p` is `q`).
- 07-14: the coded years. A digit the source does not know is `u`. The Library
  of Congress's 2001 specifications write `0`, which makes 19.. the year 1900:
  not followed.
- 15-17: the ISO 3166 code through the Library of Congress's table 1 and its
  current country list (`resources/palomar/vocab/loc/marc-codes.edn`). A code
  with no one equivalent is a fill and a declared loss; the 2001 text writes
  `xx`, unknown, of a country the source knows: not followed.
- 35-37: the first language of the text.
- A MARC 21 source's own 008 is written as it is.

**041, 044.** The 041 is written when it says more than the 008. Its
subfields are those of the current format (`$b` summary, `$d` sung, `$e`
libretto, `$f` contents, `$g` accompanying, `$h` original, `$j` subtitles, `$k`
intermediate), where the 2001 text had fewer. Its first indicator is blank, no
information, when the source does not state one; the 2001 text writes 0, not a
translation. The language of a title page or of a title has no subfield and is
a declared loss. Several countries are a 044.

**Numbers.** An ISBN is an 020, an ISSN an 022, an ISMN an 024 of first
indicator 2, an EAN an 024 of 3, a publisher's number an 028 with its label in
`$b`, a record's number an 035. A number that has not the form of its kind
(`ISBN2708004735`) is an 024 of unspecified type, and the loss of its kind is
declared. A MARC 21 source's number keeps its field, its indicators and its
source. The 035 `$a` is the bare number: the source gives no organization code
to put before it.

**Subject sources.** A 6XX `$2` holds a code of the Library of Congress's
lists. RAMEAU is `ram`; "AFNOR NF Z 44-081" is `cdcng`. A scheme with no code
(`frTAV`, `frTCP`, `frTICO`, `CNLJ`) is not written: the second indicator is 4,
source not specified, and the loss is declared.
