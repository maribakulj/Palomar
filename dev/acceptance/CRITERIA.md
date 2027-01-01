# When is a version fit for production?

These criteria say what a library must be able to rely on, not what a version achieves (the version at hand when they were written
meets few of them). They are not to be lowered to let one pass. A version is fit when **every** line of the table holds on **two lots in a row**, each never seen before,
with no change to the converter between them.

| # | criterion | measured by | threshold |
|---|---|---|---|
| 1 | No false value: the output never says what the source does not say | `accept.py`, "false" | 0 |
| 2 | No breach of the output format | `accept.py`, "breach" | 0 |
| 3 | Every record read is written, or reported as not written | `accept.py`, family M ("absent… does not say so", "no output and no report") | 0 unreported |
| 4 | No record is refused when its target can express it | `accept.py`, retention of "ARK" | 100 % (MARC 21 has no record type for a show: the only exception) |
| 5 | No loss goes unsaid: the converter's loss report counts every value lost | `lot.py`, "Losses the converter does not declare", checked **in each record** (the totals of a file hide a silent loss behind a declared one) | 0 |
| 6 | Identity is never lost | retention, elements of `IDENTITY` in `lost.py` | 100 % |
| 7 | What readers search and cite by is kept | retention, elements of `ACCESS` | 99 % |
| 8 | The rest is kept | retention, every other element | 90 % |
| 9 | Nothing is left undecided | `accept.py`, "to read" | every line read and decided by a cataloguer; none judged false |
| 10 | The checker itself can be trusted | `selftest.py`; reading by hand, below | no miss, no false alarm |

`lot.py` measures 1 to 9, and the self-test of 10, for each source format and target, and gives the exit code (0: all met). Criteria 1, 2, 3 and 5
alone give that of `accept.py`. Each holds for each source format and each target taken alone: a target that fails does not go into production, the others may.

## Elements

- **Identity (100 %)**: title proper, main author, date of publication (or the coded date when there is no other), language, type of
  resource, ARK, record number, ISBN, ISSN, ISMN, EAN. A record without one of these is not found, or is taken for another one.
- **Access (99 %)**: subtitle, parts, parallel, uniform and further titles, statement of responsibility, other agents, their functions and
  authority numbers, publisher, place, extent, series, edition, notes, contents, abstract, subjects and genres with their authority
  numbers, publisher's numbers, link to the digital copy, scale, numbering, place and date of a performance. The one in a hundred is for
  a pattern of cataloguing met for the first time; criterion 5 still requires that it be declared.
- **The rest (90 %)**: variant titles, dimensions, printer, distributor, classification, life dates, trade marks, index terms, copy-level agents…

**Elements a target cannot express** are left out of the count, with the reason: `NO_ELEMENT` and `NO_RECORD` in `lost.py`, printed under the
retention tables. Dublin Core has no element for the place of publication, country, printer, function of an agent, authority
numbers, edition, numbering, scale, statement of responsibility, or the facts of a performance; Linked Art gives agents and subjects as references, whose
dates and authority numbers belong to their own documents; MARC 21 has no record for a performance. To add a line to this list is a
decision of standards: it needs the clause, never a result.

"Kept" counts a value that stands under another meaning ("elsewhere"). A value put where it is false is a false value (criterion 1).

## Decisions of standards

What a rule asks when the converter and the checker disagreed, and the clause.

- **005 is asked for** (criterion 2). MARC 21 National level requirements: mandatory, full and minimal. LoC, *UNIMARC to MARC 21 Conversion Specifications*, 005:
  from 801 $c, else "create new MARC 21 005 … based on the date and time of conversion". INTERMARC has no such date: the time of conversion is then the
  true one, since the field is the "date and time of latest transaction" of the MARC 21 record.
- **A monograph published over several years has type of date m** (MARC 21 008/06: c, d, u are for continuing resources), even where the source codes a serial. The code of
  the source is then no fault of the converter either: it goes to the cataloguers, as for LDR/06 and 181.
- **315 is the first performance**, 265 the one described. "Création", "Première représentation" are true of 315; "Représentation" only when it is the
  one described, or when both are one; "Autre représentation" only when they are not.
- **A family** is a family in MODS (`@type="family"`) and MARC 21 (first indicator 3), a group in CIDOC CRM and Linked Art, which have one class for bodies and families.
- **An abbreviated function in the name** ("Baco distrib") is not the name (ISBD 4.3): without it the name is whole. Where nothing says that it is one, the full word stays.
- **One company may be publisher and distributor**: each of its statements counts.
- **An entity of the graph may be named by another form of the same place** (Tōkyō, [Tokyo]); where the description is transcribed, MODS and MARC 21, each field keeps its own.
- **A record whose only title is a key title** has it as title proper. Where there is a title proper, a variant in its place is false.

## Lots

`draw.py` draws a lot at random from the BnF's whole catalogue and fetches each record in INTERMARC, UNIMARC and Dublin Core:

    python3 -I draw.py $D/lot-7 --seed 7 --exclude $D/corpus --exclude $D/lot-6/arks.txt

- **Never seen.** Every ARK used in development, in an earlier lot or in a test fixture is excluded (`--exclude`). A lot is burnt once its
  findings have been read by someone who works on the converter: it joins the corpus of development and its `arks.txt` the exclusions.
- **Random**, and drawn by someone who does not choose the seed after seeing the result: the seed of the lot is the next whole number.
- **By document type**: 300 printed texts and 50 of each of the eleven other types, 850 records, in both formats where the BnF publishes both. A
  purely random lot would hold three shows and no museum object.
- **Recorded**: `lot.json` keeps the seed, the queries, the size of each type and the ARKs. Keep it with the report.

### What a lot can prove

With no error in *n* records drawn at random, the true rate of records in error is below 1 − 0.05^(1/n), about 3/n, with 95 % confidence.

| records without error | the rate is below | |
|---|---|---|
| 50 | 5.8 % | one document type, one lot |
| 100 | 3.0 % | one document type, two lots |
| 300 | 1.0 % | printed texts, one lot |
| 600 | 0.5 % | printed texts, two lots |
| 3000 | 0.1 % | |

A lot by type does not represent the catalogue as it is, so its 850 records do not prove 3/850. Weighted by the size of each type (16.5 million
records in 2027-01, 70 % of them printed texts), no error in one lot proves a rate below **0.7 %** of the catalogue's records, in two lots
below **0.35 %**: 3 × the largest (share of the type in the catalogue / records drawn of it). Even then, up to 58 000 records of the catalogue could be
wrong. Two lots are the least to begin production, not a proof of perfection: to claim 0.1 % takes about 2 100 printed texts and 220
sound recordings without an error, the other types in proportion, and lots must go on being drawn after the start.

The bound holds for the errors the checker can see. Those it cannot are bounded by the reading below.

### Two in a row

One error in a lot: the lot fails; the cause is corrected, with a case in the tests of the converter; the count of clean lots returns to
zero, and a new lot is drawn. A correction is never validated on the lot that showed the error. If the checker was wrong, its rule is
corrected with a case it must accept and the false value it must still see (`cases.py`), the lot is checked again, and counts.

## What remains a human judgement

1. **Reading by hand.** In each lot a cataloguer reads 25 records in full, drawn at random over all types, source beside all outputs,
   and looks for what the checker did not report. A miss fails the lot, and gives the checker a new rule. With no miss in 50 records the
   checker misses something in fewer than 6 % of records: a modest proof, hence its repetition at each lot.
2. **The findings "to read"**, and a sample of five in each family of false values, before anyone corrects the converter for it.
3. **Contradictions of the sources** ("for the cataloguers"): the BnF's record says two things. The converter is not at fault; someone must
   decide whether the record is to be corrected.
4. **Model choices** no standard settles: whether two records share a Work; whether an actor seen in two records is one node; what an Expression with no
   Work needs. Counted under "Measures of the graphs".
5. **Whether a declared loss is acceptable** for the use made of the output, where the table of retention shows one.
