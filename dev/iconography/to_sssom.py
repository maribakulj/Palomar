"""Write public Iconclass concordances as SSSOM/TSV, for `palomar align` and
`palomar translate`.

    python3 -I dev/iconography/to_sssom.py textbase <dump.dmp> <set iri> <date> > set.sssom.tsv
    python3 -I dev/iconography/to_sssom.py wikidata <ids.tsv> <relations.tsv> <P-number> <set iri> <date> > set.sssom.tsv

`textbase` reads a concordance the Iconclass editors publish
(https://iconclass.org/view/<id>.dmp): one record a concept of the other
vocabulary, `URL_WEBPAGE` its page, `IC` its notations. Their annual report
for 2025 says the links are made by hand; the file gives none a relation. So
a row is `skos:mappingRelation`: made by a person, of no stated kind, and
Palomar only ever proposes it. No licence is stated for these files: use them
locally, do not publish them again.

`wikidata` reads two answers of the Wikidata Query Service (CC0), as TSV: the
items with an Iconclass notation (P1256) and their direct claims (?i ?x ?d
?v), and those statements with their mapping relation type (P4390) if any
(?i ?x ?rel). P1256 writes Iconclass to Wikidata; any other property writes
Wikidata to the vocabulary that property identifies.
"""
import csv
import re
import sys
from urllib.parse import quote

RELATIONS = {"Q39893449": "exactMatch", "Q39893184": "closeMatch", "Q39894595": "broadMatch",
             "Q39893967": "narrowMatch", "Q39894604": "relatedMatch"}
TARGETS = {"P1014": "http://vocab.getty.edu/aat/%s", "P227": "https://d-nb.info/gnd/%s", "P5986": "http://vocab.getty.edu/ia/%s"}
COLUMNS = ["subject_id", "subject_label", "predicate_id", "object_id", "object_label", "mapping_justification", "comment"]


def notation(n):
    return "https://iconclass.org/" + quote(re.sub(r"\s+", "", n), safe="")


def emit(set_iri, date, licence, rows):
    out = ["# mapping_set_id: " + set_iri, "# mapping_date: " + date]
    if licence:
        out.append("# license: " + licence)
    out.append("\t".join(COLUMNS))
    seen = set()
    for r in rows:
        cells = [re.sub(r"\s+", " ", r.get(c, "")).strip() for c in COLUMNS]
        if tuple(cells) not in seen:
            seen.add(tuple(cells))
            out.append("\t".join(cells))
    print("\n".join(out))


def textbase(path):
    rec, last = {}, None
    for line in open(path, encoding="utf8"):
        line = line.rstrip("\n")
        if line == "$":
            yield rec
            rec, last = {}, None
        elif line.startswith("; ") and last:
            rec[last].append(line[2:])
        elif " " in line:
            last, v = line.split(" ", 1)
            rec.setdefault(last, []).append(v)
    yield rec


def concept_iri(page):
    m = re.search(r"subjectid=(\d+)", page)
    return "http://vocab.getty.edu/aat/" + m.group(1) if m else page


def from_textbase(path, set_iri, date):
    rows = []
    for r in textbase(path):
        page = (r.get("URL_WEBPAGE") or [""])[0].split(";")[0].strip()
        for n in filter(None, (x.strip() for x in r.get("IC", []))):
            if page:
                rows.append({"subject_id": concept_iri(page), "subject_label": re.sub(r"^s\.v\. ", "", " ".join(r.get("LOC", []))),
                             "predicate_id": "skos:mappingRelation", "object_id": notation(n),
                             "mapping_justification": "semapv:ManualMappingCuration", "comment": "relation not stated by the source"})
    emit(set_iri, date, None, rows)


def from_wikidata(ids, relations, prop, set_iri, date):
    tsv = lambda p: list(csv.reader(open(p, encoding="utf8"), delimiter="\t", quoting=csv.QUOTE_NONE))[1:]
    bare = lambda v: v.strip('<>"')
    rel = {(bare(r[0]), bare(r[1])): RELATIONS.get(bare(r[2]).rsplit("/", 1)[-1]) for r in tsv(relations) if len(r) > 2}
    rows = []
    for i, x, *rest in tsv(ids):
        i, x = bare(i), bare(x)
        if prop == "P1256":
            # Wikidata's P4390 says what the item is to the external concept
            r = {"broadMatch": "narrowMatch", "narrowMatch": "broadMatch"}.get(rel.get((i, x)), rel.get((i, x)))
            rows.append({"subject_id": notation(x), "predicate_id": "skos:" + (r or "mappingRelation"), "object_id": i})
        elif len(rest) == 2 and bare(rest[0]).endswith("/" + prop):
            rows.append({"subject_id": i, "predicate_id": "skos:mappingRelation", "object_id": TARGETS[prop] % bare(rest[1])})
    for r in rows:
        r["mapping_justification"] = "semapv:UnspecifiedMatching"
    emit(set_iri, date, "https://creativecommons.org/publicdomain/zero/1.0/", rows)


if __name__ == "__main__":
    {"textbase": from_textbase, "wikidata": from_wikidata}[sys.argv[1]](*sys.argv[2:])
