"""What each INTERMARC subfield is in the UNIMARC the BnF gives of the same record.

    python3 -I pair.py <workdir>      # <workdir>/in as written by convert.py

For each INTERMARC subfield: how many values, and the UNIMARC subfields of the
same record that hold the same value (ABSENT: none does). Report in
docs/eval/intermarc-unimarc-2026-12.md.
"""
import collections
import glob
import re
import sys

from lxml import etree

N = "{info:lc/xmlns/marcxchange-v2}"
TAGS = ("020 022 028 038 041 243 245 250 255 256 257 258 259 260 261 263 265 270 280 285 295 300 302 306 309 310 "
        "313 317 326 330 331 337 350 352 410 750").split()


def load(kind):
    return {r.get("id"): r for f in sorted(glob.glob("%s/in/%s-*.xml" % (sys.argv[1], kind)))
            for r in etree.parse(f).iter(N + "record")}


def fields(r):
    return [(d.get("tag"), d.get("ind1") + d.get("ind2"), [(s.get("code"), s.text or "") for s in d])
            for d in r.iter(N + "datafield")]


def norm(s):
    return re.sub(r"\W+", " ", s).strip().lower()


im, um = load("im"), load("um")
total, found = collections.Counter(), collections.defaultdict(collections.Counter)
for ark in um:
    if ark not in im:
        continue
    where = collections.defaultdict(set)
    for t, i, subs in fields(um[ark]):
        ind = "/" + i[1] if t in ("210", "214") else "/" + i[0] if t == "071" else ""
        for c, v in subs:
            if norm(v):
                where[norm(v)].add("%s%s$%s" % (t, ind, c))
    for t, i, subs in fields(im[ark]):
        if t in TAGS:
            for c, v in subs:
                k = t + ("/" + i if t in ("260", "261") else "") + "$" + c
                total[k] += 1
                for u in where.get(norm(v), ["ABSENT"]):
                    found[k][u] += 1
print(len(um), "records in both formats")
for k in sorted(total):
    if total[k] >= 3:
        print(k, total[k], ", ".join("%s %d" % x for x in found[k].most_common(4)))
