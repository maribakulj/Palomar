# Independent acceptance check

Decides whether Palomar's outputs say what the BnF's records say. It shares no code, table or test data with Palomar and was
written without reading them: the rules come from the format standards, the BnF's INTERMARC and UNIMARC documentation, and the
pairing of the same records as the BnF publishes them in INTERMARC, UNIMARC and Dublin Core.

## Run

Needs Python 3, `lxml`, `rdflib` (Turtle only), and `clojure` for `convert.py`. Downloaded data stays outside the repository.

    D=/path/outside/the/repository
    python3 -I draw.py $D/lot-N --seed N --exclude <arks or corpus>   # a lot never seen, at random, by document type, in the three formats: see CRITERIA.md
    python3 -I fetch.py <intermarc-dir>[,<another>] $D/src          # UNIMARC and Dublin Core of the same records; resumable; --watch 120 follows a growing corpus
    python3 -I convert.py $D/run --im <intermarc-dir> --um $D/src/um   # Palomar's command line, two JVMs at most
    python3 -I accept.py $D/run --vocab $D/vocab --bnf-dc $D/src/dc   # report in $D/run/report; about 40 s and 0.5 GB for 2500 records
    python3 -I lot.py $D/lot-N --im <intermarc-dir> --um $D/src/um --vocab $D/vocab --bnf-dc $D/src/dc   # all of it: convert, check, report, verdict
    python3 -I inject.py $D/lot-N --vocab $D/vocab                   # what would the checker let pass? faults put in copies of the outputs; some minutes (--targets, --only)
    python3 -I selftest.py --vocab $D/vocab                          # correct outputs must pass, injected errors must be seen: run it after every change here

**`lot.py` is the command for a lot.** It converts in one JVM, as many files at once as the machine has processors and memory for (`--jobs`, `--heap` to decide; `convert.clj`; `--palomar DIR` for another copy of the converter than this
repository's), runs the self-test and the checks, and writes `report/verdict.md`: one line for each source format and target, one
column for each criterion of CRITERIA.md. Exit code 0 when every criterion that a machine can measure is met, 1 when one is not, 2 when the
lot could not be converted. It also asks for the converter's loss report of **each record alone**, so that a loss is checked where it
happens; `--checked` judges again a lot that is already converted.

**`<workdir>/loaded.txt`** holds the time of the transaction that the converter is given for the lot (`--transaction-time`). `convert.clj` and `convert.py` read it, or write
it with a fixed time when it is absent; the checker asks for that time in MARC 21 005. Without the file only the form of 005, and that it is no earlier than UNIMARC 801 $c, are checked.

`--vocab` holds the official schemas and terms; without a file, its check is skipped, the skip is printed, and the self-test
shows the errors that are no longer seen:
- `mods-3-7.xsd`, `MARC21slim.xsd`, `xml.xsd` (loc.gov), `xlink.xsd` (loc.gov answers this one with a web page to scripts: declare the
  seven XLink attributes by hand);
- `la/*.json`, the JSON Schemas that Linked Art publishes (core, text, image, abstract, digital, object, event…);
- `crm_vocab.tsv`, CIDOC CRM classes and properties with domain and range, from the Getty's `cromulent` package on PyPI, because
  cidoc-crm.org was not reachable. The LRMoo 1.0 terms are in `tables.py`, taken from the published declaration.

## Verdict

- **false**: the output says something that the source does not say. One finding counts one value in one target: one cause in the
  converter usually gives several.
- **breach**: the output breaks the rules of its own format (schema, indicators, mandatory field, a number in the wrong field).
- **lost**: the source states it, the output does not. Never a finding: counted per element, target and source format. A loss is
  *declared* when the converter's own loss report counts it, and has *no element* when the target has none, with the reason.
- **to read**: a human must decide; no verdict. A rule comes here only when no standard settles it.
- **for the cataloguers**: the BnF's own records contradict themselves (date of the imprint and of 008, leader and 181); no verdict on the converter.
- **measures**: qualities of the graphs that no standard requires, counted.

The exit code is 1 for a false value, a breach or a loss that is not declared. [CRITERIA.md](CRITERIA.md) says when a
version is fit for production. The report has `report.md` (tables a librarian can
read first, then examples with the raw source), `findings.jsonl` (every finding) and `retention.tsv`.

## Files

| file | concern |
|---|---|
| `lot.py` | one lot from the records to the verdict, by the criteria |
| `accept.py` | runs the checks on all files; `report.py` writes the report |
| `source.py`, `tables.py`, `codes.py` | the source record as facts: the meaning of each subfield, functions, codes of countries and languages |
| `terms.tsv` | the term of each INTERMARC code of 640, 645 and 833, learned from the 608, 329 and 333 that the BnF's UNIMARC gives to the same records: no term comes from the converter |
| `outputs.py` (Dublin Core, MODS), `marc21.py`, `linkedart.py`, `rdf.py` | each output as claims: a value and the meaning the target gives it |
| `text.py`, `checks.py` | is a value the source's, and in a role of its own? titles, notes, dates, coded fields |
| `isonames.py`, `languages.tsv` | a language (ISO 639-2, French names) or a country (ISO 3166) shown by its name is given back its code, then judged as the code |
| `entity.py` | a place or an actor of an imprint is a plain name, not the phrase around it |
| `form.py` (Dublin Core, MODS), `form_marc.py`, `form_graph.py` (Linked Art, RDF) | what an output says otherwise than by text: attributes, indicators, coded positions, classes, links, language tags. Each has a rule; what has none is left "to read", never passed over |
| `rawcodes.py` | codes of the source shown as words (criterion 11) |
| `reading.py` | the 25 records to read by hand |
| `inject.py` | faults of every kind put in the outputs of a lot, or in the fixtures (self-test): each must be seen, or stand in `KNOWN` with its reason |
| `events.py` | each publisher, distributor or printer with its own places and dates, in an event of its own kind; performances |
| `agents.py` | name, authority number, ISNI, dates and function of one heading; who is said to have created what |
| `subjects.py`, `idents.py` | headings, their list, the element an authority number identifies; standard numbers |
| `relations.py` | related resources (MODS relatedItem, MARC 21 760-787, statements, dc:relation): the words of one linking field, and its relation; labels ("Titre développé", "Trade Mark") true of their field |
| `compare.py` | entities several records share; INTERMARC against UNIMARC; both against the BnF's Dublin Core |
| `lost.py` | what is missing, and whether it is declared |
| `marcformat.py`, `schemas.py` | the formats themselves; `marcformat.py` and `codes.py` are generated from the loc.gov pages of MARC 21 |
| `fixtures.py`, `selftest.py` | invented records with their correct outputs, and the errors injected in them |
| `cases.py`, `cases_model.py`, `cases_links.py`, `cases_words.py`, `cases_lots.py`, `cases_broad.py`, `cases_notes.py`, `cases_entity.py`, `cases_form.py`, `cases_codes.py` | one small record for each pattern of the BnF's records: the right output that a rule must accept, the wrong one it must see |
| `draw.py`, `broad.plan` | draws a lot; with the plan, a broad one for development: every century, script and kind of record; `fetch.py`, `convert.py`, `pair.py` prepare and compare a corpus |

## What it cannot see

`inject.py` makes the faults below and reports them as "known" (`KNOWN`, with the full list). No finding is raised, on purpose:

- **Less precise, and true**: dc:format written as a description, a translated title called alternative, a MARC 21 502 written as 500, an author without his function.
- **Order**, where the format gives it no meaning: two dc:title, two notes, two identifiers. Where it has one (main entry first, the parts of a heading, $a $b $c of one imprint) it is checked.
- **Instructions for display**: MARC 21 247 second indicator, 773 first indicator, 520 first indicator 3.
- **What the source does not say**: whether a body is a jurisdiction (MARC 21 110, 710 first indicator 1 or 2), the kind of a free term (653 second indicator), a plate number against another number of music (028 2 or 3), 506 against 540.
- **A choice of model**: the author of a text on the Work or on the Expression.

A fault is also unseen where the false value stands in the source as well, in the same role: the year of publication that is also the year of printing, the language of the title that is also that of the text. `inject.py` counts
these as "partly". And it only proves the faults it makes: a kind of fault that nobody thought of is for the reading by hand.

Other limits:


- An error the BnF's own record contains: the source is taken as true.
- The converter's loss report of a file gives totals and names no record; no option of its command line does. `lot.py` goes round it by asking for the
  report of each record alone. There a field is counted once, however many of its values are lost: one author lost out of five cannot be told from five.
  Some names are lumps (`canon/statement-part` is the publisher, the place, the statement of responsibility, the edition, the scale… together):
  the loss of one is taken as declared when the lump is named. Both favour the converter. `accept.py` alone has the totals of the file only, which favours it more.
  To be checked in full, the loss report should give for each loss: the record (ARK or number), the field, its rank and its subfield, the value,
  the target, and the reason (no element in the target, not supported, refused); and the ARK of each record it does not write.
- A value that is right but stands in a source field whose meaning is ambiguous (free notes, 9XX, local subjects).
- Two agents of the same name in one record cannot be told apart unless the output carries their authority number.
- Several publishers in one MODS `originInfo` or MARC 21 264: only their order tells them apart; it is read in that order.
- INTERMARC codes are read through the BnF's function list and its UNIMARC; kitcat.bnf.fr (the INTERMARC manual) could not be opened, so
  what follows is inferred from the pairs of records: the second indicator of 260 (1 publication, 2 and 4 distribution), the words that
  introduce 314, 316 and 325 (`INTRO` in `tables.py`), and 315 as the first performance of a show: in the 50 records at hand its date is never later than
  that of 265, the performance described, and 044 is `$e d…` (creation) when the two are one, `$c r…` (revival) when they are not.
- The relation that an INTERMARC linking field states (`_IM` in `relations.py`) is read off the UNIMARC of the same records. Not seen in a pair, hence by their neighbours: 423, 480, 765,
  772, 775. 265 $e as the name of a house, and the second indicator of 615 as the kind of heading, rest on one record and on a few. A linking field outside the table is left "to read" when a relation is stated of it.
- INTERMARC 041 $h and $i are, like $f, the language of the accompanying material (UNIMARC 101 $i in the pairs). What its $b, $d, $g say is not known: none was seen in a pair. A language of these subfields under any name of a part is accepted.
- A label that the converter adds is judged by the words of the BnF's UNIMARC of the same records (304, 305, 306, 307, 315, 329) or, for a function, of its Dublin Core; the labels of coins (545, 280 $p $x) by what the field holds, for the UNIMARC has
  none of them. The BnF's published lists were not opened. Codes 11702, 11703, 11708, 285 $g and 689 $c have no term in the pairs: shown as they are, they are neither false nor a term.
- What 243 $p "eof" means, on 35 coins, is not known: it is taken as a code, and its absence is not counted.
- The Linked Art website and id.loc.gov were not reachable: the model is read from its JSON Schemas and the context in the Getty's `cromulent` package.
- A property assigned by an AttributeAssignment that is an identifier of the converter, not a relationship of the Linked Art context, is counted as a measure: JSON-LD
  and CIDOC CRM P177 allow it, the description in the schema does not foresee it.
- A language given as a word is not checked; subject source codes of MARC 21 are only refused when they contain a space.
- Whether a record should share a Work with another one is a cataloguing judgement: sharing is reported, a missing share is not.
- Whether the record of a single object may be an F3 Manifestation is not judged; that it is no `PropositionalObject` is.
- A title made by the cataloguer (INTERMARC 243) without its brackets is a false value in MARC 21 and MODS, which have a mark for it; in
  Dublin Core, RDF and Linked Art, where a title is any name of the resource, the missing mark is a loss.
- The words "[sans réf.]" are accepted in MARC 21 028 $a, where the field is transcribed, and false as an identifier elsewhere.
- UNIMARC 010 $b and INTERMARC 020 $b qualify the number of $a, also when its wrong number ($z) stands between them. In a field with several good numbers the source does not say which.
- A manuscript is produced, not published: INTERMARC 260 of a record 009/00 t, and of manuscript music and maps (009 cd, ed), may be stated as its production. UNIMARC: leader/06 b, d, f.
- INTERMARC 008/35 w on a continuing resource is read as an updating Web site, hence MARC 21 LDR/07 i: inferred from its pairs, whose UNIMARC leader has i.
- INTERMARC 503 $h is the quality of a person ("roi de France"), not the number of a part; 245 $v is the place of a print in its book ("P. 318 a"), not a number of its publisher.
- A responsibility in another script (a second 245, 200 $7) has its place in MARC 21 in 880 with $6; its loss counts as any other.
