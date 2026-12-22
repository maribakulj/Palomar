# 0073 — The BnF's function codes are read through the published lists

- Status: Accepted
- Date: 2026-12-22
- Amends: [ADR 0072](./0072-a-creator-s-relator-is-read-or-presumed.md)
  (decision 1, the creator relators; the BnF consequence)
- Follows: ADR 0072's "left to a decision"

## Context

ADR 0072 read a UNIMARC or INTERMARC function code only where Palomar
stated its MARC21 equivalent: the author (070, 0070) and the translator
(730, 0680). Every other BnF code was unread, and a main entry attesting
only unread codes was a presumed author whose creation is a proposal. Most
of the BnF's prints and scores had no stated creator in the published RDF.
ADR 0072 left open a table taken from the lists that define the codes and
checked code by code.

Three published lists bear on the question:

- the Library of Congress's *UNIMARC to MARC 21 Conversion Specifications*
  (August 2001), table 2, "Relator codes used in subfield $4": one MARC21
  code for each of 109 UNIMARC codes;
- the BnF's French UNIMARC Appendix C (*Annexe C, Codes de fonction*,
  2011): each UNIMARC code with its French label, obsolete codes marked;
- the BnF's *Référentiel du format INTERMARC Bibliographique, Fonctions*
  (July 2015): four lists (authors, technical and artistic collaborators,
  distributors, performers), one French label per code, **with no MARC21
  or UNIMARC equivalent**.

No list maps INTERMARC to MARC21. The BnF itself converts INTERMARC to
UNIMARC: 2 481 records of the campaign are served in both formats, so its
conversion can be observed agent by agent.

Checking ADR 0072's list of creator relators against the MARC Code List for
Relators (id.loc.gov) and the RDA element set (rdaregistry.info, Work
object properties, the sub-properties of "has creator agent of work") found
two errors: `pnt` is no MARC21 code, and RDA does not name the printmaker
(`prm`, "who makes a relief, intaglio, or planographic printing surface") a
creator of the Work.

## Decision

1. **UNIMARC is read through the LoC's table** (`resources/palomar/vocab/
   bnf/function-codes.edn`, `mentions/relator-equivalents`). A code is
   kept when the BnF's Appendix C gives it the same meaning and its MARC21
   code is in the current relator list: 101 codes. Excluded: 240 and 400,
   obsolete in UNIMARC; 205 and 410, whose MARC21 codes (`clb`, `grt`) are
   no longer listed; 090, which the LoC gives as `aus` (screenwriter) but
   now means the author of dialogue; 595, `res` (researcher) for a research
   director; 330, `dub` for the BnF's *Auteur présumé*, which Palomar reads
   as a presumed author; 570, `oth` (other), to which the BnF converts its
   INTERMARC 9990 (*Fonction indéterminée*) and 0990 (*Auteur ou
   responsable intellectuel*), neither of which means "a function not
   listed".
2. **INTERMARC is read through the BnF's own labels.** A code of the
   authors' list whose label is, word for word, the label of a UNIMARC code
   in the BnF's Appendix C takes that code's MARC21 equivalent, unless the
   BnF's conversion gives it another UNIMARC code: 37 codes, 0070 and 0680
   kept as before. Excluded on the conversion: 0040 *Annotateur* (the BnF
   converts it to 212), 0650 *Signataire* (450), 4020 *Auteur de l'envoi*
   (650); and 0340 *Dialoguiste*, whose UNIMARC code is 090. No code is
   equated with a MARC21 term on its label alone. A qualified code
   (*présumé*, *prétendu*, *du modèle*, *de l'œuvre reproduite*, *adapté*)
   has no MARC21 equivalent and stays unread; so does every code of the
   other three lists, and 0BE0, which the 2015 list does not hold.
3. **The creator relators are those of RDA's element set**, as ADR 0072
   meant: `pnt` and `prm` are taken out (`agents/author-relators`). No
   MARC21 corpus of the campaign attests either.

A code the table does not hold is kept in its scheme (`unimarc:330`), and a
main entry attesting only such codes is a presumed author, as ADR 0072
decided. A code the table holds is read as its MARC21 relator: MARC21 now
writes it as `$4` instead of declaring it lost.

## Consequences

Main entries of the campaign's BnF corpora, before and after (a record
counts as authored if one main entry is an author, else presumed if one is
presumed):

| | UNIMARC (1 731 records) | INTERMARC (3 151 records) |
|---|---|---|
| stated author | 5 → 444 | 1 118 → 1 824 |
| presumed author | 1 726 → 74 | 2 033 → 261 |
| no creation | 0 → 1 213 | 0 → 1 066 |

- **Scores and maps have a stated creator.** UNIMARC 230 and INTERMARC
  0220 are `cmp`, INTERMARC 0150 is `ctg`: with a few lyricists and
  photographers, 439 UNIMARC and 706 INTERMARC
  records move from a proposed creation to a stated one.
- **Prints have no creation at all.** Their main entry is an engraver
  (UNIMARC 350, 1 005 records; INTERMARC 0410, 1 007) or an illustrator
  (440, 189): `egr` and `ill`, contributors to the Manifestation or the
  Expression, which RDA does not name creators of the Work. Under ADR 0072
  their creation was a proposal; it is now none, the relator kept on the
  floor and written as MARC21 `$4`.
- **Left to a decision:** whether a print's engraver in the BnF's main
  entry is the creator of the print. INTERMARC's 100 is the *vedette
  principale auteur*: the BnF's structure says author, its code says
  engraver, and RDA counts an engraver as no creator of the Work. Reading
  the tag over the code would contradict ADR 0071, which keeps a main
  entry's editor from creating the Work.
- **Left to a decision:** RDA names 46 creators of the Work with a MARC21
  code; Palomar reads 18. The others (among them the calligrapher `cll`,
  the inventor `inv`, the dedicator `dto`, the collector `col`, the
  director `drt` and the producer `pro`) create nothing in Palomar. Taking
  them in would change MARC21 records too, and some BnF labels that match
  them by name mean something else (INTERMARC 4030 *Collectionneur* is a
  former owner of the item, not RDA's collector of a collection).
- The table is data: a later list from the BnF, or an INTERMARC to MARC21
  table it publishes, replaces it without a change of code.

## Alternatives considered

- **Match INTERMARC labels to MARC21 terms directly.** The labels are
  French and the terms English; *Collectionneur*, *Dessinateur* and
  *Annotateur* each look like a MARC21 term and mean something else in the
  BnF's practice. Rejected: a match only between two BnF documents, checked
  against the BnF's own conversion, is what the sources establish.
- **Take the BnF's observed INTERMARC to UNIMARC conversion as the table.**
  It is evidence, not a published list, and it collapses distinctions the
  INTERMARC codes make (0412 *Graveur du modèle* becomes 350, *Graveur*).
  Used only to reject a label match it contradicts.
- **Keep ADR 0072's state.** Every BnF score and map keeps a proposed
  creator although the source states the composer and the cartographer.
