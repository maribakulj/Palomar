# Independent acceptance check

Decides whether Palomar's outputs say what the BnF's records say. It shares no code, table or test data with Palomar and was
written without reading them: the rules come from the format standards, the BnF's INTERMARC and UNIMARC documentation, and the
pairing of the same records as the BnF publishes them in INTERMARC, UNIMARC and Dublin Core.

## Run

Needs Python 3, `lxml`, `rdflib` (Turtle only), and `clojure` for `convert.py`. Downloaded data stays outside the repository.

    D=/path/outside/the/repository
    python3 -I fetch.py <intermarc-dir>[,<another>] $D/src          # UNIMARC and Dublin Core of the same records; resumable; --watch 120 follows a growing corpus
    python3 -I convert.py $D/run --im <intermarc-dir> --um $D/src/um   # Palomar's command line, two JVMs at most
    python3 -I accept.py $D/run --vocab $D/vocab --bnf-dc $D/src/dc   # report in $D/run/report; exit code 1 if anything is confirmed false
    python3 -I selftest.py --vocab $D/vocab                          # injects errors in correct outputs: run it after every change here

`--vocab` holds the official schemas and terms; without a file, its check is skipped and the skip is printed:
`mods-3-7.xsd`, `MARC21slim.xsd`, `xml.xsd` (loc.gov), `xlink.xsd` (loc.gov answers this one with a web page to scripts: declare the seven
XLink attributes by hand), `crm_vocab.tsv` (CIDOC CRM classes and properties with domain and range, from the Getty's `cromulent`
package on PyPI, because cidoc-crm.org was not reachable). The LRMoo 1.0 terms are in `tables.py`, taken from the published declaration.

The report has `report.md` (families of findings, examples with the raw source, retention tables), `findings.jsonl` (every finding) and
`retention.tsv`. **Confirmed** means false by the cited standard; **to read** means a human must decide, and is no verdict.
A confirmed finding counts one value in one target: one cause in the converter usually gives several.

## What it checks

- each value of the output is derivable from a source field of the same meaning (`tables.py` gives the meaning of each subfield);
  otherwise it is absent, altered, truncated, merged, or taken from another role;
- in RDF, that agents hang on the right creation event, that no two records, works or persons are merged, that terms exist and
  their domains and ranges hold; Turtle states the same graph as N-Triples;
- what is lost, per element and target, and whether the converter's own loss report counts it. That report gives totals per
  field for a whole file, not per record, so a loss is taken as declared when the field's total is large enough: this favours the converter;
- MODS and MARC 21 schemas, mandatory and non-repeatable MARC 21 fields;
- the outputs of one record from INTERMARC and from UNIMARC, and both against the BnF's Dublin Core.

## What it cannot see

- An error the BnF's own record contains: the source is taken as true.
- An omission is never "false": it is only in the retention table. A function left off an agent is seen there, not as a finding.
- A value that is right but stands in a source field whose meaning is ambiguous (free notes, 9XX, local subjects).
- Two agents of the same name in one record cannot be told apart unless the output carries their authority number.
- INTERMARC codes are read through the BnF's function list and its UNIMARC; kitcat.bnf.fr (the INTERMARC manual) could not be opened, so
  the second indicator of 260 is inferred: 1 publication, 2 and 4 distribution.
- Country codes are compared for the 45 most frequent countries; a language given as a word is not checked; subject source codes of
  MARC 21 are only refused when they contain a space.
- Linked Art is checked for its values and roles, not against its JSON Schema (linked.art was not reachable).
- Whether a record should share a Work with another one is a cataloguing judgement: sharing is reported, a missing share is not.
