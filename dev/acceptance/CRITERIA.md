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
| 10 | The checker itself can be trusted | `selftest.py`; reading by hand, below (`reading.tsv`) | no miss, no false alarm |
| 11 | No code of the source is shown to readers as a word | `report.md`, "Raw codes shown to readers as words" | 0 |

`lot.py` measures 1 to 9 and 11, and the self-test of 10, for each source format and target, and gives the exit code (0: all met). Criteria 1, 2, 3 and 5
alone give that of `accept.py`. Each holds for each source format and each target taken alone: a target that fails does not go into production, the others may.

## Elements

- **Identity (100 %)**: title proper, main author, date of publication (or the coded date when there is no other), language, type of
  resource, ARK, record number, ISBN, ISSN, ISMN, EAN. A record without one of these is not found, or is taken for another one.
- **Access (99 %)**: (each function of an agent counts, not one for all; the ISNI counts apart from the BnF's number, and MARC 21 holds it in $0 "(isni)…" or $1) subtitle, parts, parallel, uniform and further titles, statement of responsibility, other agents, their functions and
  authority numbers, publisher, place, extent, series, edition, notes, contents, abstract, subjects and genres with their authority
  numbers, publisher's numbers, the qualifier of the name of a body or a congress ("Musée de l'Éphèbe (Agde)": without it, another body), the date of what a facsimile reproduces, link to the digital copy, scale, numbering, place and date of a performance. The one in a hundred is for
  a pattern of cataloguing met for the first time; criterion 5 still requires that it be declared.
- **The rest (90 %)**: variant titles, dimensions, printer, distributor, classification, life dates, trade marks, index terms, copy-level agents, the wording of an old imprint (INTERMARC 260 and 270 $r, where $a $c are normalized), and, in RDF and Linked Art, the date of the making of an object as an event
  (CIDOC CRM E12 and P4, Linked Art `produced_by.timespan`): in the words of a statement alone, no program can search it…
  Likewise, in RDF and Linked Art, a plain place name and a plain name of a publisher, printer or distributor as an entity (E53, E39; Place, Group). Counted: what is beyond doubt one name ("Iwanami shoten", "Livraria Duas cidades", "دمشق"), not what has a comma,
  a figure, a bracket or an abbreviated function ("Loft [prod.]", "17-Saint-Jean-d'Angély"). A Linked Art PropositionalObject can have no activity (`used_for`): it is left out.

**Elements a target cannot express** are left out of the count, with the reason: `NO_ELEMENT` and `NO_RECORD` in `lost.py`, printed under the
retention tables. Dublin Core has no element for the place of publication, country, printer, function of an agent, authority
numbers, edition, numbering, scale, statement of responsibility, or the facts of a performance; Linked Art gives agents and subjects as references, whose
dates and authority numbers belong to their own documents; MARC 21 has no record for a performance. To add a line to this list is a
decision of standards: it needs the clause, never a result.

**Small populations.** Where an element has fewer than 100 cases in a lot, one of them may be missing, provided that it is written somewhere. The reason: under 100 cases, 99 % means every one, so a single
odd record would fail an element as surely as a fault of the converter, and the lot would say nothing of the rate. Identity stays at 100 % whatever the number. Criterion 5 still requires that the miss be declared.

**The function of an agent** is kept when a reader or a program can tell it: a code of marcrelator, a code of the source under the name of its list, or its label ("Graveur", MARC 21 $e, MODS `roleTerm[@type="text"]`). The reason: marcrelator has no code for some
functions of the BnF, and the label says them as well. A function given neither way is lost.

**Raw codes** (criterion 11). "Technique et support : pap", "Langue des sous-titres : por", a genre named `payur`: nothing is false, and a reader learns nothing. The reason for a criterion of its own: retention counts such a value as kept, and criterion 1 as true. It is counted
by kind of code. A code in its own place is right: dc:language, MODS `@type="code"`, MARC 21 041, 044 and the coded fields, P72, identifiers, class numbers. Remedies: the word of the published list (ISO 639-2 names, the BnF's terms), or nothing and a declared loss.

**The list of a heading** ($2: frTAV, RAMEAU) is one of the rest, at 90 %. Two elements are measured apart: a list that can be opened and searched (RAMEAU, FAST, MeSH, LCSH, GND, frTAV), and an internal mark written in its place (GMB_BNU, SGE_OM, Electre, éditeur, frTICO, frTCP, "source non spécifiée":
`MARKS` in `lost.py`). The reason: without the first a reader no longer knows where to look for the heading; the second says only who supplied the word, and its losses would hide those of the first, or be hidden by them. For the first: MODS `@authority`, CIDOC CRM P71i, MARC 21 6XX $2 when the list has a code there (`ram`, `cdcng`, `fast`, `gnd`, `mesh`, `sears`, `swd`, `lcgft`, `frtav`, which stands in the list of classification schemes, "may also be used" for subjects: 600 to 651). MARC 21 655 takes its $2 from another list, Genre/Form Code and Term Source Codes, where frTAV has no code: 655 with second indicator 4 and without $2 is right, and its list is not counted there.

**Any other subfield** is not an element of these tables, but criterion 5 holds for it: when its words stand nowhere in the output, the converter's report of the record must name its field ("other value: 676 $a").

"Kept" counts a value that stands under another meaning ("elsewhere"). A value put where it is false is a false value (criterion 1).

## Decisions of standards

What a rule asks when the converter and the checker disagreed, and the clause.

- **005 is asked for, and is the time that the converter was given** (criteria 1 and 2). MARC 21 National level requirements: mandatory, full and minimal. The field is the "date and time of latest
  transaction" of the MARC 21 record: whoever loads the lot knows it, the source does not. Absent: a breach. Another time than the one given (`loaded.txt`): false.
- **A related resource has the relation of its field**, in the type of the element and in every word beside it. MODS: 430, 432, 434, 436 preceding; 440, 442, 444, 446, 447 succeeding; 451, 453 otherVersion;
  452, 455, 456 otherFormat; 454, 455 original; 462, 464, and what is issued with the record (423), constituent; 461, 463 host. MARC 21: the LoC table for 4XX, with the second indicator of 780 and 785. "Related
  resource", 787 without words and dc:relation are true of any of them. All the words are those of one field.
- **461 goes to MARC 21 773, not 774.** The LoC table reads 461 as a set of which the record lists the parts; in the BnF's records 461 names the host (INTERMARC 460, 455 first indicator 1), which is 773. 774 is then false.
- **A label must be true of its field**: "Titre développé" of 532 (INTERMARC 750, second indicator 0), "Titre de forme" of 501, 503 (140, 143), "Vedette de série" of the headings of map series, "Marque" of 716, 071 $b (723,
  028 $e)… The source's own words (INTERMARC 750, 751 $k) are always accepted. Words that the checker does not know are left to read.
- **243 and 247 exist** in MARC 21: collective uniform title (INTERMARC 140, UNIMARC 501), with its language in $l and its date in $f; former title (INTERMARC 753, UNIMARC 520).
- **Dublin Core title is "a name given to the resource"**: a parallel title, the second title of an item without a collective one, the title of the part may each have a dc:title, beside one that gives the title proper.
- **084 needs $2**, a code of the LoC's list of classification schemes (MARC 21 084). The BnF's "Cadre de classement de la Bibliographie nationale française" has none there, so its numbers go to 500, after the name of the scheme. `frbnpnav`, which
  the page of the field gives as an example, is not in the list, and nothing says that it is this scheme: written in $2 it is a breach. (An earlier version of this line asked for it; that was wrong.)
- **The function of an agent as a code of the source, in MODS.** `roleTerm@authority` is a free string in the schema; the guidelines ask it to "indicate the source of the code" and the LoC's list of sources (marcrelator, rbmsrel) is not closed. So
  `authority="intermarc"` or `"unimarc"` is right when the record comes from that format and the code is one of the agent's own; the same code under the other format, under marcrelator, or without a list is not. A reader gets more from the label beside it.
- **Words that say what a value is must be true of its subfield**: "Ancien possesseur : …" names an agent and one of his functions, "Langue des sous-titres" is UNIMARC 101 $j and INTERMARC 041 $e, "Référence commerciale 4008 (chapitre 1)" a number and its own label, "Dewey
  Decimal Classification : …" a field 676. Dublin Core has no better element for most of them, and description is "an account of the resource".
- **An authority number is in every list that the record names for it**: 15225445, Hydrographie, in 615 $2 BnF Cartes et plans and in 607 $2 AFNOR NF Z 44-081 of the same record, is a term of both.
- **720 may carry an authority number.** The format defines $0 and $1 there since 2023, and the field is "also used for names that have not been formulated according to cataloging rules", when "the structure of the name does not meet the requirements of the other access fields": a body whose first indicator in 710 (inverted, jurisdiction, direct order) the source does not give. It is a less precise access point, no breach.
 - **A review is no summary**: INTERMARC 833 and UNIMARC 329 are what a critic says of the document. MARC 21 520 says which by its first indicator (blank, Summary; 1, Review). MODS abstract has no such list of values, and takes both.
 - **A printer-bookseller in his modern form (INTERMARC 260 $e $f) may stand as place and publisher** of an old book, when the address as the book has it is given beside: the cataloguer chose him from that address.
- **An object was made, not published**: a Production Statement drawn from INTERMARC 260 is right for a single object (009/00 o, 051 tdf alone), false for a publication.
- **The filing mark \* is no part of a title**, in a related title neither ("Le \*Commissionnaire"): false in every target, even if the BnF's Dublin Core leaves it.
- **Names for codes.** A language may be shown by its French name in ISO 639-2, a country by its French name in ISO 3166 (short form, or the one in use before); the name is then judged as the code. A name of no
  list, or the name of another code, is a false value. The country of the record (102, 008) may be the place of the publication; it is not a place that the imprint names.
- **Codes of MARC 21 048.** INTERMARC "vz", other voices, has no code in MARC 21: "vu" or "vn" with the same number of parts; any other voice is false.
- **028 first indicator of a book with a disc or a cassette**: 5, distributor, is accepted beside the kind of the disc (4, 0), since INTERMARC 028 does not say of which part the number is. On a film or a disc alone it is false.
- **Functions**: INTERMARC 3310 is UNIMARC 350, Graveur; 3150, 3160 and 3170 are UNIMARC 630, Producteur (every pair of the lots).
- **An object that bears a picture or words** (a printed fan: 051 tdf with sti or txt, 009 o or p) was made, not published: its 260 is a Production Statement (RDA 2.7; MARC 21 264 second indicator 0).
- **Publisher and distributor in one town** (260 $a Paris $c Lusafrica $a Paris $c distrib. Lusafrica): in a graph the place belongs to the publication as well as to the distribution. Left to the distribution alone, it is a false statement about the publisher.
- **INTERMARC 744 and 745** name the work performed in the record of a show (record type v) alone. Elsewhere they are one more uniform title (UNIMARC 500, second indicator 0): "Œuvre représentée : Heures de Rome" is false. $k is the number of a print in a printed catalogue.
  On a disc, the musical work of 744 may be said to be performed.
- **Several countries** (INTERMARC 040, 008 "zz"; UNIMARC 102 repeated): each is counted.
- **A title that is itself worded with a code** (145 $m lat) is transcribed, and is no raw code.
- **What a target cannot hold.** Dublin Core: the language of the original (language is that of the resource), the owner or binder of one copy (who contributed nothing to the resource). MARC 21: the number of one element of a
  compound heading ($0 is that of the heading). It **can** hold, and its absence is a loss: a class number in Dublin Core (subject: "keywords, key phrases, or classification codes"); in MODS the number of a heading (`subject/@valueURI`), and of each
  element (`topic/@valueURI`, `geographic/@valueURI`, `name/nameIdentifier`); the former owner of a copy (MODS `name` with role fmo, MARC 21 700/710 $4 fmo $5, CIDOC CRM E13, Linked Art attributed_by); the
  language of the original in MODS (`relatedItem[@type="original"]/language`), LRMoo (F2 R76 F2, P72) and Linked Art (a statement).
- **What is not counted as lost**: words that say there is nothing ("[sans réf.]", "sans marque", "marque indéterminée"); a function that is "indéterminée"; a language code outside ISO 639-2; in 856 $u what is no address; what the BnF
  says of its own holdings (INTERMARC 385, 393, absent from its UNIMARC).
- **A monograph published over several years has type of date m** (MARC 21 008/06: c, d, u are for continuing resources), even where the source codes a serial. The code of
  the source is then no fault of the converter either: it goes to the cataloguers, as for LDR/06 and 181.
- **315 is the first performance**, 265 the one described. "Création", "Première représentation" are true of 315; "Représentation" only when it is the
  one described, or when both are one; "Autre représentation" only when they are not.
- **A family** is a family in MODS (`@type="family"`) and MARC 21 (first indicator 3), a group in CIDOC CRM and Linked Art, which have one class for bodies and families.
- **An abbreviated function in the name** ("Baco distrib") is not the name (ISBD 4.3): without it the name is whole. Where nothing says that it is one, the full word stays.
- **A distributor in a phrase** ("distribué en France par Mindscape France", "[diff. Cartothèque EGG]") is a distributor, under the name alone: MARC 21 264 second indicator 2, MODS `originInfo/@eventType`, CIDOC CRM E7.
- **A subtitle follows its own title** (ISBD 1.4): "Kleine Suite : op. 13 : op. 29b" gives the second the subtitle of a title that the value leaves out.
- **The number of a heading is that of its own list**: 11931301, Europe in RAMEAU, is not the number of the heading Europe of FAST, even when one record has both.
- **An 856 $u that is no address** in the source (520480) is for the cataloguers, like a 100 whose later year comes first.
- **One company may be publisher and distributor**: each of its statements counts.
- **An entity of the graph may be named by another form of the same place** (Tōkyō, [Tokyo]); where the description is transcribed, MODS and MARC 21, each field keeps its own.
- **A record whose only title is a key title** has it as title proper. Where there is a title proper, a variant in its place is false.

- **A place or an actor of an imprint is a plain name.** An entity (CIDOC CRM E53, E39; Linked Art Place, Person, Group) is what the words name, not the words: "impr. en Espagne", "puis Chicago", "Paris, Masson", "In Venetia", "Druck von B. Paul", "Philippe Pigouchet pour Simon Vostre" are
  phrases, false as entities, true in a statement, in MODS `originInfo` and in MARC 21 260 and 264, which transcribe. The name taken out of the phrase is right when the source names one: Espagne as a place of printing, Atari as a distributor.
- **"Distribuido por", "distribution", "diffusion", "Vertrieb"** before a name say a distributor in any target that says which event it is: MARC 21 264 second indicator 2, MODS `@eventType="distribution"`, an activity that is no publication. MARC 21 260 $b ("publisher, distributor, etc.") and an `originInfo` without `@eventType` say neither, and are right.
- **A year before our era** (INTERMARC 008 with a minus sign, "475-470 av. J.-C.") written 0475 is a year of our era: false. Right: the words; a minus sign with the year 0 of ISO 8601 (475 BC is -0474); in MARC 21 008/06 b with blanks, and 046.
- **028 first indicator says what the number is of.** 0 is a sound recording: false of a game or a film. INTERMARC 028 does not say; the content (051) does.
- **The number of the book sold with a recording** (INTERMARC 028 $b livre, partition) is no number of a recording: 028 first indicator 5 (or 2, 3, printed music), not 0.
- **240 needs 100, 110 or 111.** MARC 21 240: the uniform title "when the bibliographic description is entered under a main entry field" of a person, a body or a meeting. Without one (Bible, Ars moriendi) the uniform title is the main entry: 130, and 245 first indicator 1.
- **"Arr. pour orgue" is $o** of 240 and 130, arranged statement for music; $k is a form (Choix, Extraits).
- **An object that bears a picture or words is an object.** Where the source calls the whole "Objet" (INTERMARC 245, 243 $d) and says tdf among its contents, a fan or a hand screen, Linked Art `HumanMadeObject`. A kit ("Multimédia multisupport") in which one piece is an object may be a PropositionalObject.
- **The id of an access point is an IRI** (JSON-LD, Linked Art): 162522, the number that UNIMARC 856 $u has for the picture of a cover, is none, and is read as an address relative to the document. The source is odd; the output is invalid. Right: nothing, and a declared loss, as in MARC 21 and MODS.
- **856 first indicator blank** ("no information provided") where the source says 4, HTTP: no false value, a statement left out; counted as a measure.
- **490 first indicator 0 beside an 830 of the same series** contradicts itself: the indicator says that the series is not traced.

## Lots

`draw.py` draws a lot at random from the BnF's whole catalogue and fetches each record in INTERMARC, UNIMARC and Dublin Core:

    python3 -I draw.py $D/lot-7 --seed 7 --exclude $D/corpus --exclude $D/lot-6/arks.txt

- **Never seen.** Every ARK used in development, in an earlier lot or in a test fixture is excluded (`--exclude`). A lot is burnt once its
  findings have been read by someone who works on the converter: it joins the corpus of development and its `arks.txt` the exclusions.
- **Random**, and drawn by someone who does not choose the seed after seeing the result: the seed of the lot is the next whole number.
- **By document type**: 300 printed texts and 50 of each of the eleven other types, 850 records, in both formats where the BnF publishes both. A
  purely random lot would hold three shows and no museum object.
- **Cut off** (the server of the BnF refuses, 429): the same command goes on where it stopped, from the answers kept in `<lot>.answers`; the draw is the same. That folder may be deleted afterwards.
- **For development**, `--plan broad.plan` draws about 3 400 records over 55 kinds (centuries, scripts, serials, sets, theses, games…), to find kinds of errors early. It counts for no lot, proves no rate, and its `arks.txt` joins the exclusions.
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
   and looks for what the checker did not report. `lot.py` draws them (each kind in turn; the draw is computed from the ARKs of the lot, so it is the same each time and nobody chooses) and writes `report/reading/index.html`, one page for each record, and
   `report/reading/reading.tsv`, the sheet to fill: `read`, yes; `miss`, what is wrong and was not reported. What the checker said is at the end of the page, closed, to be opened after the reading. The next `lot.py --checked` keeps the sheet, counts it in the verdict, and fails on a miss. A miss fails the lot, and gives the checker a new rule. With no miss in 50 records the
   checker misses something in fewer than 6 % of records: a modest proof, hence its repetition at each lot.
2. **The findings "to read"**, and a sample of five in each family of false values, before anyone corrects the converter for it.
3. **Contradictions of the sources** ("for the cataloguers"): the BnF's record says two things. The converter is not at fault; someone must
   decide whether the record is to be corrected.
4. **Model choices** no standard settles: whether two records share a Work; whether an actor seen in two records is one node; what an Expression with no
   Work needs. Counted under "Measures of the graphs".
5. **Whether a declared loss is acceptable** for the use made of the output, where the table of retention shows one.
