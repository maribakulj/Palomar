"""For each maker museum-digital's JSON names and Palomar's facts do not:
is a name Palomar gives the same LIDO actor (another appellation of it)?"""
import collections, glob, json, os, re, sys
import xml.etree.ElementTree as ET
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import compare as C
pal_path, md_dir, corpus = sys.argv[1:4]
pal = {}
for l in open(pal_path, encoding="utf-8"):
    r = json.loads(l)
    pal[r["key"]] = {C.norm(v) for f, _, v in r["facts"] if f == "canon/agent" and v}
oracle = C.md_json(md_dir)
groups = {}
L = C.LIDO
for f in sorted(glob.glob(os.path.join(corpus, "page-*.xml"))):
    for rec in ET.parse(f).getroot().iter(L + "lido"):
        link = rec.find(".//" + L + "recordInfoLink")
        m = link is not None and re.match(r"https?://([\w-]+)\.museum-digital\.(?:de|org)/object/(\d+)", (link.text or "").strip())
        if m:
            groups["%s-%s" % m.groups()] = [{C.norm(e.text) for e in a.iter(L + "appellationValue") if e.text and e.text.strip()}
                                            for a in rec.iter(L + "actor")]
c = collections.Counter(); ex = collections.defaultdict(list)
for k, facts in oracle.items():
    if k not in pal:
        continue
    for f, _, alts in facts:
        if f != "canon/agent":
            continue
        ns = {C.norm(a) for a in alts}
        if ns & pal[k]:
            continue
        g = [gr for gr in groups.get(k, []) if gr & ns]
        cls = "same-actor-other-name" if any(gr & pal[k] for gr in g) else ("actor-in-source" if g else "not-in-source")
        c[cls] += 1
        if len(ex[cls]) < 8:
            ex[cls].append([k, sorted(ns)[0], sorted(pal[k])])
print(dict(c)); print(json.dumps(ex, ensure_ascii=False, indent=0)[:3000])
