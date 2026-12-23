"""Palomar's MARC 21 -> MODS and MARC 21 -> DC, record by record, against the
Library of Congress's own stylesheets (MARC21slim2MODS3-7, MARC21slim2OAIDC),
on a whole corpus: no Palomar code is run here.

Each source record is transformed by the LoC stylesheet, and its output is
compared with the output Palomar published for it (run.clj with DUMP=1,
aligned by the MARC 001). A value is a leaf's text, normalised (NFC,
casefold, spaces collapsed, punctuation trimmed at both ends); its place is
the path of element names to it, with the attribute that says what it is
(`titleInfo@type`, `name@type`, `identifier@type`, `namePart@type`,
`roleTerm@type`). For each value of a record:

- agree      : both write it at the same place;
- elsewhere  : both write it, at different places (a role in question:
               each pair of places is tallied);
- loc-only   : the LoC writes it and Palomar nowhere, nor any value that
               contains it or that it contains at that place (`partial`
               otherwise: the same value in another form);
- palomar-only: the reverse.

    python3 -I dev/campaign/loc_crosswalk.py <corpus-dir> <campaign-out-dir> <xsl-dir> [<max>]

`<xsl-dir>` holds MARC21slim2MODS3-7.xsl, MARC21slim2OAIDC.xsl and
MARC21slimUtils.xsl (the include they name by its loc.gov URL is resolved
there). Writes `<campaign-out-dir>/<corpus>.loc-crosswalk.json`.
"""
import collections
import glob
import json
import os
import re
import sys
import unicodedata

from lxml import etree

MARC = "http://www.loc.gov/MARC21/slim"


class Local(etree.Resolver):
    def __init__(self, d):
        super().__init__()
        self.d = d

    def resolve(self, url, pubid, context):
        name = url.rsplit("/", 1)[-1]
        p = os.path.join(self.d, name)
        if os.path.exists(p):
            return self.resolve_filename(p, context)
        return None


def stylesheet(d, name):
    parser = etree.XMLParser(no_network=True)
    parser.resolvers.add(Local(d))
    return etree.XSLT(etree.parse(os.path.join(d, name), parser))


def norm(s):
    s = unicodedata.normalize("NFC", s or "").casefold()
    s = re.sub(r"\s+", " ", s).strip()
    return re.sub(r"^[\W_]+|[\W_]+$", "", s)


def local(tag):
    return tag.rsplit("}", 1)[-1] if isinstance(tag, str) else None


KEY_ATTRS = {"titleInfo": "type", "name": "type", "identifier": "type", "namePart": "type",
             "roleTerm": "type", "note": "type", "date": None}


def leaves(root):
    """`(place, value)` of every leaf with text under `root`'s record element."""
    out = []

    def walk(e, path):
        n = local(e.tag)
        if n is None:
            return
        a = KEY_ATTRS.get(n)
        step = n + ("@" + e.get(a) if a and e.get(a) else "")
        kids = [k for k in e if local(k.tag)]
        p = path + [step]
        if not kids:
            v = norm(e.text)
            if v:
                out.append(("/".join(p), v))
        for k in kids:
            walk(k, p)

    for k in root:
        walk(k, [])
    return out


def mods_record(doc):
    """The `<mods>` element of a MODS document (or collection of one)."""
    r = doc.getroot() if hasattr(doc, "getroot") else doc
    if local(r.tag) == "modsCollection":
        ms = [k for k in r if local(k.tag) == "mods"]
        return ms[0] if ms else None
    return r


def dc_record(doc):
    """The record element of a DC document: the LoC's `oai_dc:dc` (inside its
    collection, if any), Palomar's `metadata`."""
    r = doc.getroot() if hasattr(doc, "getroot") else doc
    if local(r.tag) in ("dcCollection", "collection"):
        ds = [k for k in r if local(k.tag) == "dc"]
        return ds[0] if ds else None
    return r


def palomar_outputs(out_dir, corpus, to):
    m = {}
    for f in sorted(glob.glob(os.path.join(out_dir, "out", corpus, "*.%s.jsonl" % to))):
        with open(f, encoding="utf-8") as h:
            for line in h:
                j = json.loads(line)
                if j.get("key") and j.get("output"):
                    m[j["key"]] = j["output"]
    return m


def compare(loc, pal):
    by_v_l = collections.defaultdict(set)
    by_v_p = collections.defaultdict(set)
    for p, v in loc:
        by_v_l[v].add(p)
    for p, v in pal:
        by_v_p[v].add(p)
    res = []
    for v in set(by_v_l) | set(by_v_p):
        lp, pp = by_v_l.get(v, set()), by_v_p.get(v, set())
        if lp and pp:
            if lp & pp:
                res.append(("agree", sorted(lp & pp)[0], None, v))
            else:
                res.append(("elsewhere", sorted(lp)[0], sorted(pp)[0], v))
        elif lp:
            p = sorted(lp)[0]
            part = any(v in w or w in v for q, w in pal if q == p)
            res.append(("loc-partial" if part else "loc-only", p, None, v))
        else:
            p = sorted(pp)[0]
            part = any(v in w or w in v for q, w in loc if q == p)
            res.append(("palomar-partial" if part else "palomar-only", None, p, v))
    return res


def main():
    corpus_dir, out_dir, xsl_dir = sys.argv[1:4]
    mx = int(sys.argv[4]) if len(sys.argv) > 4 else None
    corpus = os.path.basename(os.path.normpath(corpus_dir))
    sheets = {"mods": stylesheet(xsl_dir, "MARC21slim2MODS3-7.xsl"),
              "dc": stylesheet(xsl_dir, "MARC21slim2OAIDC.xsl")}
    pal = {to: palomar_outputs(out_dir, corpus, to) for to in sheets}
    tally = {to: collections.Counter() for to in sheets}
    ex = {to: collections.defaultdict(list) for to in sheets}
    n = {to: 0 for to in sheets}
    unaligned = {to: 0 for to in sheets}
    seen = 0
    parser = etree.XMLParser(no_network=True, resolve_entities=False, huge_tree=True)
    for f in sorted(glob.glob(os.path.join(corpus_dir, "*.xml"))):
        doc = etree.parse(f, parser)
        for rec in doc.iter("{%s}record" % MARC):
            if mx is not None and seen >= mx:
                break
            seen += 1
            ids = [c.text for c in rec if local(c.tag) == "controlfield" and c.get("tag") == "001"]
            key = (ids[0] or "").strip() if ids else None
            coll = etree.Element("{%s}collection" % MARC, nsmap={None: MARC})
            coll.append(etree.fromstring(etree.tostring(rec)))
            for to, xs in sheets.items():
                mine = pal[to].get(key)
                if not mine:
                    unaligned[to] += 1
                    continue
                n[to] += 1
                lr = xs(etree.ElementTree(coll))
                loc_root = mods_record(lr) if to == "mods" else dc_record(lr)
                pal_root = etree.fromstring(mine.encode("utf-8"), parser)
                pal_root = mods_record(pal_root) if to == "mods" else pal_root
                if loc_root is None or pal_root is None:
                    unaligned[to] += 1
                    continue
                for kind, lp, pp, v in compare(leaves(loc_root), leaves(pal_root)):
                    k = (kind, lp, pp)
                    tally[to][k] += 1
                    if len(ex[to][k]) < 12:
                        ex[to][k].append([key, v])
    result = {"source": corpus, "records": seen,
              "targets": {to: {"n": n[to], "unaligned": unaligned[to],
                               "rows": [{"kind": k[0], "loc": k[1], "palomar": k[2], "count": c,
                                         "examples": ex[to][k]}
                                        for k, c in tally[to].most_common()]}
                          for to in sheets}}
    with open(os.path.join(out_dir, corpus + ".loc-crosswalk.json"), "w", encoding="utf-8") as h:
        json.dump(result, h, ensure_ascii=False, indent=1)
    for to in sheets:
        t = result["targets"][to]
        print("== %s  %d records compared, %d unaligned" % (to, t["n"], t["unaligned"]))
        kinds = collections.Counter()
        for r in t["rows"]:
            kinds[r["kind"]] += r["count"]
        print("   " + "  ".join("%s=%d" % kv for kv in sorted(kinds.items())))
        for r in t["rows"]:
            if r["kind"] != "agree" and r["count"] >= 1:
                print("   %-15s %6d  %-40s -> %-40s e.g. %s" % (r["kind"], r["count"], r["loc"], r["palomar"],
                                                              r["examples"][:2]))


if __name__ == "__main__":
    main()
