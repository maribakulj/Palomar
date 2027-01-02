# 0078 — INTERMARC's subjects, as the BnF documents them

- Status: Accepted (partially superseded by [ADR 0230](./0230-a-subject-says-what-its-field-says.md))
- Date: 2026-12-22
- Extends: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
  (the fields it reads; INTERMARC was left unread until its 6XX were
  checked against the BnF's own reference)

## Context

ADR 0075 reads the MARC21 and UNIMARC subject fields and left INTERMARC
unread: its 6XX are not UNIMARC's, and nothing was to be read on a guess.
The BnF publishes one PDF per field of INTERMARC (B) on its "INTERMARC
bibliographique de diffusion" page. The fields 600 to 610, 616, 617, 619,
641, 646 and 647 were read there (versions 9.0 of December 2008 to 11.7 of
October 2019); 690 and 691 have no PDF on that page.

What they say, and what the campaign's 6 013 INTERMARC records hold:

- **600 to 610 are subject headings linked to authority records**: 600 a
  person (ind2 5 a family), 601 a uniform textual title, 602 a serial
  title, 603 an anonymous work, 604 a musical uniform title, 605 a
  conventional title with its author, 606 a common noun, 607 a place, 608
  a genre, form or function (created in 2018), 609 a trademark, 610 a
  corporate body. Their head is the first linked authority's heading,
  each subdivision another one's (`$x` topic or form, `$y` place, `$z`
  period), and each element is preceded by its own `$3` authority number.
  Within an element, `$g` is a precision, `$o` an inversion, `$s` the rest
  of the element, `$7` a complement no authority controls; `$n` is a
  location within the document and `$u` a numbering for sorting, neither
  part of the heading. First indicator 1 marks indexing of an image's
  content rather than of a document's.
- **616** is the theme of a map (`Fortifications`, `Cartouches $g
  ornement`), **617** a hierarchical geographic heading (`Seine $c France
  $g cours d'eau`), both linked to the BnF's geographic authorities, not
  to RAMEAU.
- **619** is an uncontrolled subject term, used to migrate subject chains
  not linked to RAMEAU; its second indicator says what it names (0 a
  person, 1 a body, 3 to 5 a title, 6 a common noun, 7 a place, blank not
  said). Its `$z` is documented as "source of the term or chronological
  subdivision": in the corpus it holds dates (`17e siècle`, a coded
  `1774-1792`) and sources (`HL`, `Actes royaux`, `Factums FA`), and no
  value is both. Its `$2` is the field's source (`GMB_BNU`).
- **641** (iconographic genre), **646** (typology of images) and **647**
  (typology of maps) are values of BnF tables, `641 $z` a period.
- 621, 630, 640, 645, 649 (work and expression typology and complements),
  676, 680, 681 (classifications), 690 (6 083 fields, one per record: a
  project or department code, `Histoire`, `Est18IFFb`) and 691 (a
  collection's thematic tree, given twice, in French and in English) are
  not subjects of the record.

Two forms the documentation does not explain were measured: a **coded
date** in `$z`, `+* 1601......- 1700......+:XVIIe siècle:`, which the
BnF's own UNIMARC of the record writes as its label, `XVIIe siècle`; and
**`$zz`**, which the 2019 tables list as a chronological subdivision but
which in the served records holds the normalised form of the `$z` before
it (`XVIIe siècle $zz 1601 1700`), not displayed in the BnF's UNIMARC.

2 481 of the corpus's records are also served in UNIMARC. Paired by their
first `$3` (else their `$a`), the INTERMARC fields map to UNIMARC 600 (from
600), 601 (from 610), 604 (605), 605 (603), 606, 607 and 608 (same tags),
all with `$2 rameau`; 641 and 646 to 608 `$2 frTICO`; 619 to 610 (no
scheme), its heading written whole. That conversion is the BnF's own
reading of its fields: it is what the scheme decisions below rest on.

## Decision

1. **The INTERMARC fields read are 600 to 608, 610, 616, 617, 619, 641,
   646 and 647** (`subjects/intermarc-fields`), with the kinds above:
   601 to 605 `:work`, 606 and 616 `:topic`, 607 and 617 `:place`, 610
   `:corporate`, 608, 641, 646 and 647 `:genre` with relation `:form`,
   619 by its second indicator (blank `:topic`, as a MARC21 653 without
   one). The relation is `:about` otherwise, an iconographic indexing
   (ind1 1) included: what an image shows is what it is about. 609 is not
   read: ADR 0075 has no kind for a trademark, and the corpus has none.
2. **The scheme is the one the field implies**, since an INTERMARC subject
   field carries no `$2`: `rameau` for 600 to 610 (measured on 600, 603,
   605 to 608 and 610; 601, 602 and 604 belong to the same family of
   RAMEAU headings and have no paired occurrence), `frTICO` for 641 and
   646. 616, 617, 619 and 647 get none: no code for their vocabularies is
   measured. The id is the first `$3`; 619's `$1` (a BN-Opale number kept
   for migration) is not one.
3. **The heading is built as the BnF displays it.** Each element is the
   main part or a subdivision, a subdivision code starting one; `$a` is
   the main part's wherever it stands; any other part belongs to the
   element it follows: `$g` in parentheses (successive precisions in one,
   `Tibre (Italie ; cours d'eau)`), `$s` after a space (`Bustes
   (sculpture) antiques`), every other part after a comma (`Viole de
   gambe, Musique de`). A coded value gives its label. Only the subfields
   a field's documentation defines as parts of its heading are read;
   `$3`, `$n`, `$u`, `$zz` and undocumented codes (`$i` in 606) are not.
4. **619's `$z` is a period when it is a date** (coded, or holding a
   digit), **its source otherwise**, and `$2` is its source too
   (`:canon/subject-source`). `$i` is its documented chronological
   subdivision. Of the 26 distinct values of the corpus's 370 619 `$z`,
   one is a period without a digit (`Antiquité`, one field): it is read
   as a source.
5. **INTERMARC subjects are linked to the record's Expression** as the
   others are (ADR 0076), after the enriched WEMI derivation.
6. **The re-import audit** reads a coded part of a heading as its label,
   and accounts for a native lifted to a qualifier coord among other
   fields (619 `$z`) by a loss naming that very value.

## Consequences

- On the 2 481 paired records, 3 636 of the 3 907 INTERMARC subjects have
  the heading Palomar reads from the BnF's UNIMARC of the same record, and
  3 329 of the 3 382 that are not 619s. Each controlled field that differs
  is a place where that UNIMARC leaves out or alters what the INTERMARC
  field states: a `$7` complement or a `$g` (`nom d'alliance`) dropped, a
  610 `$o` dropped, a 603 date dropped, a later 608 subdivision dropped, a
  coded `$z` written `-- --`. For 619, the UNIMARC writes the source and
  a dated `$z` in parentheses (`Strasbourg (GMB_BNU)`, `Airs (18e
  siècle)`); Palomar keeps them as the documentation defines them, a
  source and a period.
- The non-sorting mark of a title (`Le |malade imaginaire`, two 605s in
  the corpus) stays in the heading, as it does in the INTERMARC title.
- 616, 617 and 647 (maps) have no paired UNIMARC in the corpus; they are
  read from the documentation alone.

## Alternatives considered

- **Mapping INTERMARC onto UNIMARC's tags and reusing its reader**: the
  subfields differ (`$m` the forename, `$d` the dates, `$e` a
  qualifier), the modifiers `$g`, `$o`, `$s` have no UNIMARC counterpart,
  and 616, 617, 619, 641, 646 and 647 have no UNIMARC tag of their own.
- **Reading 619's `$z` always as a period, as its first label says**:
  `HL` and `Actes royaux` would become periods. Always as a source: `17e
  siècle` would.
- **Reading `$zz` as a subdivision, as the 2019 tables do**: every dated
  heading would say its period twice.
- **Reading 690 and 691**: 690 is a code on every record, not a subject;
  691 is one collection's tree, not the BnF's indexing. Neither has a
  published field description.
