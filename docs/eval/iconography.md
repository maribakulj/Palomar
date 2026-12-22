# Iconographic descriptions across vocabularies

*2026-12-22. What `palomar.iconography` does on real vocabularies, tables and
records (ADR 0090, 0091, 0092). No iconographer took part: nothing here says
that a mapping is right, except where a published link is taken as reference.*

## In short

- Joconde's whole export (413 324 rows, 2 656 137 indexed terms) is read and
  translated towards Iconclass in about nine seconds a pass.
- With the ministry's 118 links as published, **nothing is asserted**: 234 463
  terms (8.8 %) get a proposal.
- Were those 118 links reviewed, 19 % of the rows would get a sure answer from
  a mapping of the concept itself, 34 % with the ancestors' mappings. Most of
  that difference is the answer "animals".
- The right concept is the first lexical candidate for 40 concepts of 118, and
  among the first ten for 77.

## Data

| Data | Version | Licence | In the repository |
|---|---|---|---|
| Iconclass | `github.com/iconclass/data`, commit 0595358b0e6e | CC0 | an extract, for the tests |
| Joconde vocabulary `th285` | Opentheso, 2026-12-22, 32 895 concepts | contradictory: CC-BY-SA in the file, Licence Ouverte in the ministry's catalogue | no |
| Joconde records | `joconde.csv`, 2026-12-22, 1 074 350 records, 413 324 with a subject | Licence Ouverte 2.0 | no |
| Städel LIDO | 1 500 OAI-PMH records by `dev/campaign/harvest.py`, 470 live and 1 030 deleted at the source | CC0 | no |
| Six Iconclass concordances | `iconclass.org/view/<id>.dmp`, 2026-12-22 | none stated | no |
| Wikidata P1256 and other ids | query service, 2026-12-22 | CC0 | no |

The scripts are in `dev/iconography`: `to_sssom.py` turns the concordances and
Wikidata's answers into SSSOM, `measure.clj` prints each measure below.

## Iconclass, read whole

Each of the 40 716 base notations is parsed and written back unchanged. Of the
1 346 423 published notations, 39 800 are found listed, 1 306 531 keyed, 40
named and 52 unknown.

## Joconde towards Iconclass

`measure.clj joconde <th285.rdf> <joconde.tsv> <iconclass-data>`. The 118 links
of `th285` to Iconclass (102 exact, 8 broader, 5 close, 3 narrower) are the
only typed table towards Iconclass an institution publishes that we found.

| Outcome, by term | As published | Taken as reviewed | Reviewed, the concept's own mapping only |
|---|---|---|---|
| exact | 0 | 94 397 | 94 397 |
| broader | 0 | 137 337 | 4 608 |
| proposed | 234 463 | 2 729 | 2 729 |
| unmapped | 2 254 232 | 2 254 232 | 2 386 961 |
| no term of `th285` | 164 111 | 164 111 | 164 111 |
| label of several concepts | 3 331 | 3 331 | 3 331 |
| rows with a sure answer | 0 | 140 868 (34.1 %) | 79 604 (19.3 %) |

"Taken as reviewed" supposes that someone signed the 118 links. Nobody has: it
shows what a review would give.

**The broader answers are true and often say little.** 102 263 of them are
`25F`, animals; 78 970 of 137 331 come from an ancestor six levels up or more.
`--max-steps` bounds the climb, and the report gives the distance.

**Where to start.** Use is concentrated:

| Most used concepts | 100 | 500 | 1 000 | 2 000 | 29 304 (all used) |
|---|---|---|---|---|---|
| Share of the uses | 47.2 % | 73.0 % | 83.6 % | 91.6 % | 100 % |

478 cells have unbalanced parentheses; they are read as far as they go, and
counted.

## Lexical candidates

`measure.clj candidates <th285.rdf> <iconclass-data>`. The 118 linked concepts
are looked up by their French labels, and the ministry's link is the reference.

| Right concept within the first | 1 | 3 | 5 | 10 | 50 |
|---|---|---|---|---|---|
| of 118 | 40 | 62 | 68 | 77 | 80 |

14 concepts have no candidate. The first candidate, by its score:

| What is equal to the label | Score | Right |
|---|---|---|
| a whole label | 1.0 | 21 of 29 |
| its last segment | 0.95 | 3 of 11 |
| a segment | 0.8 | 14 of 56 |
| a keyword | 0.7 | 2 of 8 |

So a candidate is never stated, whatever its score. "Right" is agreement with
the published link: another candidate may be right too. The reference is
small, and holds the common concepts someone chose to link first.

## Städel: two indexings of one object

`measure.clj coindexed <lido-dir> <iconclass-data> <iconclass-to-wikidata>,<wikidata-to-gnd>`.
The museum indexes its objects in Iconclass and in the GND. Wikidata's links
compose into 2 516 rows from Iconclass to the GND, all unspecified. What they
propose for an object's Iconclass subjects is looked for among its GND ones.

| | |
|---|---|
| Objects | 470 |
| Iconclass concepts used, with a proposal | 309 of 1 611 |
| Objects with a proposal | 403 |
| GND terms proposed | 1 174 |
| also stated by the museum | 722 (61.5 %) |
| found among another object's terms, taken at random | 88 (7.5 %) |
| Share of the museum's GND terms reached | 3.1 % |

This is not a precision: a term the museum does not state may be right, and
its two indexings may come from one another.

## The published tables, checked

`measure.clj check <iconclass-data> <set>…`. No row of any set names a person
who decided its relation. The rows of the editors' concordances are made by
hand, by their report, and state no relation.

| Set | Rows | Relation stated | Unknown Iconclass notations |
|---|---|---|---|
| Wikidata, by the Iconclass editors | 5 125 | 0 | 9 |
| Wikidata P1256 | 4 047 | 20 | 6 |
| Princeton Index of Medieval Art | 2 515 | 0 | 7 |
| Warburg Institute | 1 782 | 0 | 3 |
| Biblissima | 789 | 0 | 1 |
| Chinese Iconography Thesaurus | 611 | 0 | 2 |
| AAT | 524 | 0 | 3 |

Rows count distinct pairs whose notation could be written as an IRI, hence
fewer than the links the review counts in the same files.

## What this does not show

- That a translation is right for a reader or a cataloguer: no specialist has
  read one.
- What a reviewed table of some size gives: none was available.
- Anything on Mandragore, Initiale, Warburg or the CIT beyond their tables.
- Whether the candidates do better in English or German.

## A defect these measures found

The first run over Joconde rejected 2 647 501 of its 2 656 137 terms as unknown
concepts: a word was taken for an id, because an ARK has no form of its own.
The tests, written on Iconclass, could not see it. A term is now an id only
when the scheme holds it.

These measures did not find the twelve defects a separate review of the code
found next (`docs/iconography/audit-du-plan.md`, section 3, in French): no
published table is decided by a person, so nothing here was asserted. Run
again on the corrected code, they give the same numbers.
