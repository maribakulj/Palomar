#!/usr/bin/env python3
"""Produce Palomar's outputs for a corpus, through its command line only.

  python3 -I convert.py <workdir> --im DIR [--im DIR…] --um DIR [--chunk 400] [--palomar /home/user/Palomar]
                        [--to dc,mods,marc21,ntriples,turtle,linked-art] [--only im|um]

Records are deduplicated by ARK, merged into MARCXChange collections of --chunk records
(<workdir>/in/<fmt>-NNN.xml) and converted, two JVMs at most, to <workdir>/out/<fmt>-NNN.<target> with the
loss report beside it (.loss, and .report.json from `palomar report`). An output newer than its input is kept."""
import argparse, glob, os, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
from lxml import etree
MXC = "info:lc/xmlns/marcxchange-v2"
FMT = {"im": "intermarc", "um": "unimarc"}

def records(dirs):
    seen = {}
    p = etree.XMLParser(resolve_entities=False, no_network=True, huge_tree=True)
    for d in dirs:
        for f in sorted(glob.glob(os.path.join(d, "*.xml"))):
            try: t = etree.parse(f, p)
            except etree.XMLSyntaxError as e: print("skipped", f, e); continue
            for r in t.iter("{%s}record" % MXC):
                if r.get("id"): seen.setdefault(r.get("id"), r)
    return seen

def merge(recs, wd, key, chunk):
    os.makedirs(wd + "/in", exist_ok=True); out = []
    ids = list(recs)
    for n in range(0, len(ids), chunk):
        root = etree.Element("{%s}collection" % MXC, nsmap={"mxc": MXC})
        for i in ids[n:n + chunk]:
            r = etree.fromstring(etree.tostring(recs[i])); r.tail = "\n"; root.append(r)
        fn = "%s/in/%s-%03d.xml" % (wd, key, n // chunk)
        data = etree.tostring(root, xml_declaration=True, encoding="UTF-8")
        if not (os.path.exists(fn) and open(fn, "rb").read() == data): open(fn, "wb").write(data)
        out.append(fn)
    return out

def loaded(wd):
    """The transaction time of the lot, MARC 21 005: that of <workdir>/loaded.txt, or a fixed one, which is then written there."""
    p = wd + "/loaded.txt"
    if not os.path.exists(p): open(p, "w").write("2027-01-01T12:00:00")
    return open(p).read().strip()
def convert(job):
    pal, src, fmt, to, out, when = job
    if os.path.exists(out + '.report.json') and os.path.getmtime(out + '.report.json') >= os.path.getmtime(src): return
    r = subprocess.run(["clojure", "-M:sandbox:run", "convert", src, "--from", fmt, "--to", to, "--out", out, "--transaction-time", when],
                       cwd=pal, capture_output=True, text=True)
    open(out + ".loss", "w").write(r.stderr)
    j = subprocess.run(["clojure", "-M:sandbox:run", "report", src, "--from", fmt, "--to", to, "--format", "json", "--transaction-time", when],
                       cwd=pal, capture_output=True, text=True)
    open(out + ".report.json", "w").write(j.stdout)
    print(os.path.basename(out), "exit", r.returncode, flush=True)

if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("workdir"); a.add_argument("--im", action="append", default=[]); a.add_argument("--um", action="append", default=[])
    a.add_argument("--chunk", type=int, default=400); a.add_argument("--palomar", default="/home/user/Palomar")
    a.add_argument("--to", default="dc,mods,marc21,ntriples,turtle,linked-art"); a.add_argument("--jvms", type=int, default=2)
    o = a.parse_args(); wd = os.path.abspath(o.workdir); os.makedirs(wd + "/out", exist_ok=True); jobs = []
    im = records(o.im); um = {k: v for k, v in records(o.um).items() if not im or k in im}
    for key, recs in (("im", im), ("um", um)):
        for src in merge(recs, wd, key, o.chunk):
            for to in o.to.split(","):
                jobs.append((o.palomar, src, FMT[key], to, "%s/out/%s.%s" % (wd, os.path.basename(src)[:-4], to), loaded(wd)))
    print(len(im), "INTERMARC,", len(um), "UNIMARC records;", len(jobs), "conversions")
    with ThreadPoolExecutor(max_workers=o.jvms) as ex: list(ex.map(convert, jobs))
