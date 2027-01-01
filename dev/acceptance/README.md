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
    python3 -I accept.py $D/run --vocab $D/vocab --bnf-dc $D/src/dc   # report in $D/run/report; about a minute for 2500 records
    python3 -I selftest.py --vocab $D/vocab                          # correct outputs must pass, injected errors must be seen: run it after every change here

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
| `accept.py` | runs the checks on all files; `report.py` writes the report |
| `source.py`, `tables.py`, `codes.py` | the source record as facts: the meaning of each subfield, functions, codes of countries and languages |
| `outputs.py` (Dublin Core, MODS), `marc21.py`, `linkedart.py`, `rdf.py` | each output as claims: a value and the meaning the target gives it |
| `text.py`, `checks.py` | is a value the source's, and in a role of its own? titles, notes, dates, coded fields |
| `events.py` | each publisher, distributor or printer with its own places and dates, in an event of its own kind; performances |
| `agents.py` | name, authority number, ISNI, dates and function of one heading; who is said to have created what |
| `subjects.py`, `idents.py` | headings, their list, the element an authority number identifies; standard numbers |
| `compare.py` | entities several records share; INTERMARC against UNIMARC; both against the BnF's Dublin Core |
| `lost.py` | what is missing, and whether it is declared |
| `marcformat.py`, `schemas.py` | the formats themselves; `marcformat.py` and `codes.py` are generated from the loc.gov pages of MARC 21 |
| `fixtures.py`, `selftest.py` | invented records with their correct outputs, and the errors injected in them |
| `cases.py` | one small record for each pattern of the BnF's records: the right output that a rule must accept, the wrong one it must see |
| `draw.py` | draws a lot; `fetch.py`, `convert.py`, `pair.py` prepare and compare a corpus |

## What it cannot see

- An error the BnF's own record contains: the source is taken as true.
- The loss report gives totals per field for a whole file, not per record: a loss is taken as declared when the total of its field
  is large enough. This favours the converter. Some of its names are lumps (`canon/statement-part` is the publisher, the place, the statement
  of responsibility, the edition, the scale… together): the same. It also names no record it refuses: only their number is compared.
- A value that is right but stands in a source field whose meaning is ambiguous (free notes, 9XX, local subjects).
- Two agents of the same name in one record cannot be told apart unless the output carries their authority number.
- Several publishers in one MODS `originInfo` or MARC 21 264: only their order tells them apart; it is read in that order.
- INTERMARC codes are read through the BnF's function list and its UNIMARC; kitcat.bnf.fr (the INTERMARC manual) could not be opened, so
  what follows is inferred from the pairs of records: the second indicator of 260 (1 publication, 2 and 4 distribution), the words that
  introduce 314, 316 and 325 (`INTRO` in `tables.py`), 315 as another performance than the one described.
- A language given as a word is not checked; subject source codes of MARC 21 are only refused when they contain a space.
- Whether a record should share a Work with another one is a cataloguing judgement: sharing is reported, a missing share is not.
- Whether the record of a single object may be an F3 Manifestation is not judged; that it is no `PropositionalObject` is.
- A title made by the cataloguer (INTERMARC 243) without its brackets is a false value in MARC 21 and MODS, which have a mark for it; in
  Dublin Core, RDF and Linked Art, where a title is any name of the resource, the missing mark is a loss.
- The words "[sans réf.]" are accepted in MARC 21 028 $a, where the field is transcribed, and false as an identifier elsewhere.
