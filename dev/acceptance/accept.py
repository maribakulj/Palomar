#!/usr/bin/env python3
"""Independent acceptance check of Palomar's outputs.

  python3 -I accept.py <workdir> [--vocab DIR] [--bnf-dc DIR] [--report DIR] [--targets dc,mods,…]

<workdir> is what convert.py fills: in/<im|um>-NNN.xml and out/<im|um>-NNN.<target>. Exit code 1 when anything is confirmed false."""
import os, sys; sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import argparse, glob, json, time
from collections import Counter, defaultdict
from lxml import etree
import source, outputs, rdf, checks
from checks import F
TARGETS = ["dc", "mods", "marc21", "ntriples", "turtle", "linked-art"]

class Schemas:
    """The Library of Congress XSDs, local copies. MODS imports two schemas by URL: they are resolved to files of --vocab."""
    def __init__(self, d):
        self.s = {}
        if not d: return
        class R(etree.Resolver):
            def resolve(s, url, i, ctx):
                n = os.path.basename(url)
                if n in ("xlink.xsd", "xml.xsd"): return s.resolve_filename(os.path.join(d, n), ctx)
        p = etree.XMLParser(no_network=True); p.resolvers.add(R())
        for t, f in (("mods", "mods-3-7.xsd"), ("marc21", "MARC21slim.xsd")):
            try: self.s[t] = etree.XMLSchema(etree.parse(os.path.join(d, f), p))
            except (OSError, etree.Error) as e: print("schema %s not used: %s" % (f, e), file=sys.stderr)
    def check(self, t, path):
        x = self.s.get(t)
        if not x: return []
        x.validate(etree.parse(path, source.PARSER)); return [(e.line, e.message) for e in x.error_log]

class Run:
    def __init__(self, vocab=None, bnfdc=None):
        tsv = os.path.join(vocab, "crm_vocab.tsv") if vocab else None
        self.vocab = rdf.Vocab(tsv if tsv and os.path.exists(tsv) else None); self.schemas = Schemas(vocab)
        self.find, self.miss, self.docs, self.recs, self.n = [], Counter(), {}, {}, Counter()
        self.missing_by_key, self.declared = defaultdict(set), Counter(); self.example = {}
        self.ref = {}
        for f in sorted(glob.glob(os.path.join(bnfdc, "*.xml"))) if bnfdc else []:
            for r in etree.parse(f, source.PARSER).iter("{http://www.loc.gov/zing/srw/}record"):
                a = source.ARK.search(r.findtext("{*}recordIdentifier") or ""); data = r.find("{*}recordData")
                if a and data is not None:
                    d = outputs.Doc(a.group(1), r)
                    for c in data.iter():
                        if isinstance(c.tag, str) and "purl.org/dc" in c.tag and (c.text or "").strip():
                            n = outputs.L(c); d.add({"title": "title", "date": "date", "language": "lang"}.get(n, "x"), c.text, "dc:" + n)
                    self.ref[a.group(1)] = d
    def put(self, f, ark, fmt, target):
        f["ark"], f["from"], f["target"] = ark, fmt, target; self.find.append(f)
    def check_file(self, src_recs, fmt, target, path, report=None):
        """src_recs: {ark: Record} that went in; path: the document that came out."""
        put = lambda f, ark: self.put(f, ark, fmt, target); std = checks.STD[target]; g = None; self.n[(fmt, target, "in")] += len(src_recs)
        try:
            if path is None: docs = []
            elif target in ("ntriples", "turtle"):
                tr, bad = rdf.nt(path) if target == "ntriples" else (rdf.turtle(path), [])
                for b in bad[:20]: put(F("confirmed", "V N-Triples syntax", None, "line", b, "", "W3C N-Triples"), None)
                g = rdf.Graph(tr); docs = rdf.docs(g)
            else: docs = outputs.READ[target](path)
        except Exception as e:
            put(F("confirmed", "V output not well-formed", None, "document", "%s: %s" % (type(e).__name__, str(e)[:200]), path, std), None); return
        for line, m in self.schemas.check(target, path) if path else []: put(F("confirmed", "V XSD: " + m[:110], None, "line %s" % line, m, "", "loc.gov XSD"), None)
        seen = Counter(d.ark for d in docs)
        for a, n in seen.items():
            if a and n > 1: put(F("confirmed", "E one record written %d times" % n, None, "record", a, "", std), a)
        good = {}
        for d in docs:
            if d.ark is None: put(F("confirmed", "E output record without an ARK", None, "record", str([c.value for c in d.claims][:3]), "", std), None); continue
            if d.ark not in src_recs: put(F("confirmed", "E output record that is not in the source", None, "record", d.ark, "", std), d.ark); continue
            good.setdefault(d.ark, d)
        for a, r in src_recs.items():
            d = good.get(a)
            if d is None: put(F("confirmed", "M the whole record is absent from the output", None, "record", "", "%s | %s" % (r.leader, r.raw("245", "243", "200")[:200]), std), a)
            else:
                for f in checks.check(r, d, target): put(f, a)
            for name, v, keys, st in checks.missing(r, d, target):
                self.miss[(target, fmt, name, st if d is not None else "record absent")] += 1
                if st in ("missing", "altered", "truncated"):
                    self.missing_by_key[(target, fmt, name, keys[0])].add(a); self.example.setdefault((target, fmt, name), (a, v))
        if g is not None:
            for lv, fam, det, node, n in rdf.structure(g, self.vocab): 
                f = F(lv, "V " + fam if fam.startswith("RDF") else "E " + fam, None, "graph", det, "", "LRMoo 1.0 / CIDOC CRM 7.1", str(node)); f["count"] = n; m = source.ARK.search(det); put(f, m and "Manifestation" in fam and m.group(1) or None)
            for a, f in checks.shared(g, [d for d in good.values()], src_recs): put(f, a)
        if report and os.path.exists(report):
            try:
                for k, n in json.load(open(report))["by-edge"]["export"]["by-source-field"].items(): self.declared[(target, fmt, k)] += n
            except (ValueError, KeyError) as e: print("no loss report for", path, e, file=sys.stderr)
        self.docs.setdefault((fmt, target), {}).update(good); self.recs.setdefault(fmt, {}).update(src_recs)
        if g is not None: return tr
    def cross(self):
        for (fmt, t), ds in sorted(self.docs.items()):
            if t == "turtle": continue
            if fmt == "im":
                um = self.docs.get(("um", t), {})
                for a in ds.keys() & um.keys():
                    for f in checks.contradictions(ds[a], um[a], self.recs["im"][a], self.recs["um"][a], t): self.put(f, a, "im+um", t)
            for a in ds.keys() & self.ref.keys():
                for f in checks.bnf_dc(ds[a], self.ref[a], t, self.recs[fmt][a]): self.put(f, a, fmt, t)

def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0]); ap.add_argument("workdir"); ap.add_argument("--vocab"); ap.add_argument("--bnf-dc"); ap.add_argument("--report"); ap.add_argument("--targets", default=",".join(TARGETS))
    o = ap.parse_args(); t0 = time.time(); run = Run(o.vocab, o.bnf_dc)
    for src in sorted(glob.glob(os.path.join(o.workdir, "in", "*.xml"))):
        b = os.path.basename(src)[:-4]; fmt = b[:2]; recs = source.read(src, fmt); nt = None
        for t in o.targets.split(","):
            p = os.path.join(o.workdir, "out", b + "." + t)
            if not os.path.exists(p):
                if not os.path.exists(p + ".loss"): print("no output", p, file=sys.stderr); continue
                p = None   # converted, and the converter wrote no document: every record is absent
            if t == "turtle" and nt is not None and p:   # the same graph in another syntax: compare, do not check twice
                try: tt = rdf.turtle(p)
                except Exception as e: run.put(F("confirmed", "V output not well-formed", None, "document", str(e)[:200], p, "W3C Turtle"), None, fmt, t); continue
                run.n[(fmt, t, "in")] += len(recs)
                for s, q, x in sorted(tt ^ nt)[:20]: run.put(F("confirmed", "V Turtle and N-Triples state different graphs", None, "triple", "%s %s %s" % (s, q, x), "only in " + ("Turtle" if (s, q, x) in tt else "N-Triples"), "RDF 1.1"), None, fmt, t)
                continue
            r = run.check_file(recs, fmt, t, p, os.path.join(o.workdir, "out", b + "." + t + ".report.json"))
            if t == "ntriples": nt = r
    run.cross(); write(run, o.report or os.path.join(o.workdir, "report"), time.time() - t0)
    c = Counter(f["level"] for f in run.find); print("%d confirmed, %d to read, %.0f s" % (c["confirmed"], c["read"], time.time() - t0)); sys.exit(1 if c["confirmed"] else 0)

CANON = {"title proper": "title", "subtitle": "title", "uniform title": "title", "variant title": "title", "part number or title": "title", "parallel title": "title", "main author (100/110; 700/710)": "agent", "other named agent": "agent",
         "publisher/printer heading": "agent", "copy-level agent": "agent", "function of a kept agent": "relator role", "authority id of a kept agent": "agent-id agent-authority", "life dates of a kept agent": "agent-dates agent-date",
         "publisher": "publisher", "place of publication": "place", "date of publication": "date", "subject heading (6XX)": "subject", "form/genre heading (608)": "subject genre", "genre (640s)": "genre subject", "notes (3XX)": "note",
         "ISBN": "identifier", "ISSN": "identifier", "EAN": "identifier", "language": "language"}
def retention(run):
    """rows: (element, from, target) -> counts, declared"""
    rows = {}
    for (t, fmt, name, st), n in run.miss.items(): rows.setdefault((name, fmt, t), Counter())[st] += n
    und = Counter()
    pre = {"im": "intermarc/", "um": "unimarc/"}
    # the loss report counts records per field, so records are compared with records; it may name the field natively or by its canonical name
    for (t, fmt, name, k), arks in run.missing_by_key.items(): und[(name, fmt, t)] += max(0, len(arks) - run.declared.get((t, fmt, pre[fmt] + k), 0))
    for (name, fmt, t) in und:
        und[(name, fmt, t)] = max(0, und[(name, fmt, t)] - sum(run.declared.get((t, fmt, "canon/" + c), 0) for c in CANON.get(name, "").split()))
    return rows, und
def write(run, out, dt):
    os.makedirs(out, exist_ok=True)
    with open(out + "/findings.jsonl", "w") as f:
        for x in run.find: f.write(json.dumps(x, ensure_ascii=False) + "\n")
    fam = defaultdict(list)
    for x in run.find: fam[(x["level"], x["family"])].append(x)
    L = ["# Acceptance report", "", "%.0f s. Records in: %s" % (dt, ", ".join("%s→%s %d" % (a, b, n) for (a, b, _), n in sorted(run.n.items()))), ""]
    for lv, title in (("confirmed", "Confirmed false (by the cited standard)"), ("read", "To read by a human")):
        L += ["## " + title, ""]
        for (l, f), xs in sorted(fam.items(), key=lambda kv: -len(kv[1])):
            if l != lv: continue
            by = Counter((x["from"], x["target"]) for x in xs); e = xs[0]
            L += ["### %s — %d findings, %d records" % (f, sum(x.get("count", 1) for x in xs), len({x["ark"] for x in xs})), "", ", ".join("%s→%s %d" % (a, b, n) for (a, b), n in sorted(by.items())), ""]
            for x in xs[:1] + xs[len(xs) // 2:len(xs) // 2 + 1] * (len(xs) > 2): L += ["- `%s` %s→%s, %s = `%s`" % (x["ark"], x["from"], x["target"], x["element"], x["output"][:200].replace("`", "'")), "  - source: `%s`" % (x["source"] or "—")[:400].replace("`", "'"), "  - %s%s" % (x["standard"], "; " + x["note"] if x["note"] else "")]
            L.append("")
    rows, und = retention(run); L += ["## Retention", "", "Kept / values in the source, per target. `!n`: at least n records lose the element while the converter's loss report (`report`, export edge) does not count it for them.", ""]
    ts = [t for t in TARGETS if t != "turtle" and any(k[2] == t for k in rows)]
    with open(out + "/retention.tsv", "w") as tsv:
        tsv.write("element\tfrom\ttarget\tkept\telsewhere\taltered\ttruncated\tmissing\trecord absent\tnot declared\n")
        for (n, a, t), c in sorted(rows.items()): tsv.write("\t".join(map(str, (n, a, t, *(c[s] for s in ("kept", "elsewhere", "altered", "truncated", "missing", "record absent")), und[(n, a, t)]))) + "\n")
    names = []
    for k in run.miss:
        if k[2] not in names: names.append(k[2])
    for fmt in ("im", "um"):
        L += ["### From " + {"im": "INTERMARC", "um": "UNIMARC"}[fmt], "", "| element | " + " | ".join(ts) + " |", "|---" * (len(ts) + 1) + "|"]
        for n in names:
            if any((n, fmt, t) in rows for t in ts):
                cell = []
                for t in ts:
                    c = rows.get((n, fmt, t), Counter()); s = sum(c.values()); u = und[(n, fmt, t)]
                    cell.append("%d/%d (%d%%)%s" % (c["kept"], s, 100 * c["kept"] // s if s else 0, " !%d" % u if u else "") if s else "–")
                L.append("| %s | %s |" % (n, " | ".join(cell)))
        L.append("")
    open(out + "/report.md", "w").write("\n".join(L) + "\n")
if __name__ == "__main__": main()
