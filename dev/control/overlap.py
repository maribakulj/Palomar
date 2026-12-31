"""Check that a control sample shares no record with the development data.

    python3 -I dev/control/overlap.py <control-dir> <out.json> [--move <excluded-dir>] <dev-dir>...

<control-dir> holds one directory per drawn corpus (dev/control/sample.py),
each page one record. Every <dev-dir> is walked whole: the development
corpora, the institutions' conversions of them, and any earlier control
sample that has since been consulted (it is development data then). The
identifiers of each control page are matched against every identifier
found in the development files: MARC 001, MODS recordIdentifier, LIDO
lidoRecID, OAI header identifiers, the ARK a BnF record carries as its id,
the object URL a museum-digital record gives as its own link, and a IIIF
manifest's own id. A record number (MARC 001, MODS recordIdentifier, the
DNB's IDN in its OAI identifier) is matched whatever the representation. These
identify the record itself; an identifier a record cites (an authority, a
related deposit, the recordIdentifier of a MODS relatedItem) is not one.
Only identifiers are extracted; no record is otherwise read.

A page whose identifier is in the development data is no independent
observation. With --move, it is moved unread to <excluded-dir>/<corpus>/,
and its corpus manifest.json lists it under "excluded" and counts the
records left. <out.json> records, per corpus, the pages checked and the
pages found in development, with their SHA-256.
"""
import hashlib
import json
import os
import re
import shutil
import sys

PATTERNS = {
    # identifiers of the record itself, never of what it cites: a LIDO
    # record cites BnF and GND authorities, a HAL deposit other deposits
    "marc-001": r'<(?:\w+:)?controlfield tag="001">\s*([^<]+?)\s*<',
    "mods-recordIdentifier": r"<(?:\w+:)?recordIdentifier[^>]*>\s*([^<]+?)\s*<",
    "lido-lidoRecID": r"<(?:\w+:)?lidoRecID[^>]*>\s*([^<]+?)\s*<",
    "oai-identifier": r"<(?:\w+:)?header[^>]*>\s*<(?:\w+:)?identifier>\s*([^<]+?)\s*<",
    "bnf-record-ark": r'<(?:\w+:)?record\b[^>]*\bid="ark:/12148/(cb[0-9a-z]+)"',
    "museum-digital-record": r"<(?:\w+:)?recordInfoLink[^>]*>\s*https?://([\w-]+)\.museum-digital\.(?:de|org)/object/([0-9]+)\s*<",
    # the DNB's IDN as its OAI-PMH header gives it (the same number is the
    # 001 of its MARC 21 and the recordIdentifier of its MODS)
    "dnb-idn": r"<(?:\w+:)?identifier>\s*oai:dnb\.de/dnb/(\w+)\s*<",
    # a IIIF manifest's own id: the first id of the top-level object,
    # before any nested one
    "iiif-manifest": r'\A\s*\{[^{]*?"(?:@id|id)"\s*:\s*"([^"]+)"',
}
# Kinds that name one record whatever its representation: a catalogue's
# record number is the 001 of its MARC, the recordIdentifier of its MODS,
# and (DNB) the end of its OAI identifier. They are matched by value, so a
# record drawn in MODS or Dublin Core is found among the development MARC
# of the same record. A number two catalogues share by chance would
# exclude a record wrongly: the error is on the side of exclusion.
RECORD_NUMBER = {"marc-001", "mods-recordIdentifier", "dnb-idn"}
TEXT = (".xml", ".json", ".jsonl", ".nt", ".rdf", ".txt")


RELATED = re.compile(r"<(?:\w+:)?relatedItem\b(?:(?!<(?:\w+:)?relatedItem\b).)*?</(?:\w+:)?relatedItem>", re.S)
"""A MODS relatedItem with none inside it: the series, host or other record
a record cites, whose recordInfo names that record, not this one."""


def own(text):
    """`text` without its MODS relatedItems, innermost first."""
    while True:
        cut = RELATED.sub("", text)
        if cut == text:
            return text
        text = cut


def ids_of(text):
    text = own(text)
    out = set()
    for kind, pat in PATTERNS.items():
        for m in re.finditer(pat, text):
            v = "/".join(g.strip() for g in m.groups())
            if kind == "iiif-manifest":
                # the Wellcome serves one manifest under /v2/ and /v3/
                v = re.sub(r"/presentation/v[23]/", "/presentation/", v)
            if v:
                out.add(("record-number" if kind in RECORD_NUMBER else kind, v))
    return out


def digest(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def dev_ids(roots):
    seen = {}
    for root in roots:
        for dirpath, _, names in os.walk(root):
            for n in names:
                if not n.endswith(TEXT):
                    continue
                p = os.path.join(dirpath, n)
                try:
                    text = open(p, encoding="utf-8", errors="replace").read()
                except OSError:
                    continue
                for i in ids_of(text):
                    seen.setdefault(i, p)
    return seen


def main():
    args = sys.argv[1:]
    control, out = args[0], args[1]
    rest = args[2:]
    excluded_dir = None
    if rest[:1] == ["--move"]:
        excluded_dir, rest = rest[1], rest[2:]
    seen = dev_ids(rest)
    report = {"control": control, "development": rest, "identifiers-in-development": len(seen), "corpora": {}}
    for corpus in sorted(os.listdir(control)):
        base = os.path.join(control, corpus)
        man = os.path.join(base, "manifest.json")
        if not os.path.isfile(man):
            continue
        pages = sorted(n for n in os.listdir(base) if n.startswith("page-"))
        found = []
        for n in pages:
            p = os.path.join(base, n)
            ids = ids_of(open(p, encoding="utf-8", errors="replace").read())
            hits = sorted(i for i in ids if i in seen)
            if hits:
                found.append({"file": n, "sha256": digest(p),
                              "identifiers": ["%s %s" % h for h in hits],
                              "in": sorted({seen[h] for h in hits})[:3]})
        report["corpora"][corpus] = {"records": len(pages), "in-development": len(found), "excluded": found}
        if excluded_dir and found:
            dest = os.path.join(excluded_dir, corpus)
            os.makedirs(dest, exist_ok=True)
            m = json.load(open(man, encoding="utf-8"))
            gone = {f["file"] for f in found}
            for f in found:
                shutil.move(os.path.join(base, f["file"]), os.path.join(dest, f["file"]))
            kept = [pg for pg in m.get("pages", []) if pg.get("file") not in gone]
            m.setdefault("excluded", [])
            for pg in m.get("pages", []):
                if pg.get("file") in gone:
                    m["excluded"].append(dict(pg, reason="also a development record; moved unread to " + dest))
            m["pages"] = kept
            m["records"] = sum(pg.get("records", 1) for pg in kept)
            json.dump(m, open(man, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    json.dump(report, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    for c, r in report["corpora"].items():
        print(c, r["records"], "pages,", r["in-development"], "in development")


if __name__ == "__main__":
    main()
