#!/usr/bin/env python3
"""Independent acceptance check of Palomar's outputs.

  python3 -I accept.py <workdir> [--vocab DIR] [--bnf-dc DIR] [--report DIR] [--targets dc,mods,…]

<workdir> is what convert.py fills: in/<im|um>-NNN.xml and out/<im|um>-NNN.<target>. Exit code 1 when an output is false, breaks
its format, or loses a value that the converter's own report does not count."""
import os, sys; sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import argparse, glob, json, multiprocessing, re, time
from collections import Counter, defaultdict
from lxml import etree
import source, outputs, marc21, linkedart, rdf, form_graph, checks, compare, lost, report, schemas, isonames, rawcodes
from text import F
TARGETS = ["dc", "mods", "marc21", "ntriples", "turtle", "linked-art"]
READ = {"dc": outputs.dc, "mods": outputs.mods, "marc21": marc21.marc21, "linked-art": linkedart.read}

def bnf_dublin_core(d):
    """{ark: Doc} of the Dublin Core the BnF publishes (SRU answers)."""
    out = {}
    for f in sorted(glob.glob(os.path.join(d, "*.xml"))) if d else []:
        for r in etree.parse(f, source.PARSER).iter("{http://www.loc.gov/zing/srw/}record"):
            a = source.ARK.search(r.findtext("{*}recordIdentifier") or ""); data = r.find("{*}recordData")
            if not a or data is None: continue
            x = out[a.group(1)] = outputs.Doc(a.group(1), r)
            for c in data.iter():
                if isinstance(c.tag, str) and "purl.org/dc" in c.tag and (c.text or "").strip(): x.add({"title": "title", "date": "date", "language": "lang"}.get(outputs.L(c), "x"), c.text, "dc:" + outputs.L(c))
    return out

class Run:
    """The findings and the losses of all files."""
    def __init__(self, vocab=None, bnfdc=None, loaded=None):
        self.loaded = loaded        # when the lot was loaded, as the converter was told (MARC 21 005)
        tsv = os.path.join(vocab, "crm_vocab.tsv") if vocab else None
        self.vocab = rdf.Vocab(tsv if tsv and os.path.exists(tsv) else None); self.xsd = schemas.XSD(vocab); self.la = schemas.LinkedArt(vocab); self.ref = bnf_dublin_core(bnfdc)
        self.find, self.miss, self.docs, self.recs, self.n = [], Counter(), {}, {}, Counter()
        self.raw = defaultdict(list)        # (source format, target, kind of code) -> [(ark, path, value)]: rawcodes.py
        self.other = {}        # (source format, tag $subfield) -> {target: [lost, in all, a record]}
        self.undeclared, self.example, self.where, self.by_record = Counter(), {}, {}, True      # by_record: every loss report so far names the records
    def put(self, f, ark, fmt, target): f["ark"], f["from"], f["target"] = ark, fmt, target; self.find.append(f)
    def check_file(self, recs, fmt, target, path, loss=None):
        """recs: {ark: Record} that went in; path: the document that came out. Returns the triples of an RDF document."""
        put = lambda f, ark: self.put(f, ark, fmt, target); std = checks.STD[target]; self.n[(fmt, target, "in")] += len(recs)
        try: docs, g = self.load(target, path, put)
        except Exception as e: put(F("breach", "V output not well-formed", "document", "%s: %s" % (type(e).__name__, str(e)[:200]), path, std), None); return
        good = self.paired(docs, recs, put, std); self.records(recs, good, fmt, target, loss, put, std, g)
        if g is not None: self.graph(g, good, recs, put)
        if target == "linked-art": form_graph.identities(list(good.values()), lambda fam, what, v, a: put(F("false", fam, what, v, "", std), a))
        for d in good.values(): d.node = d.graph = None        # the document itself is read no more: free it
        self.docs.setdefault((fmt, target), {}).update(good); self.recs.setdefault(fmt, {}).update(recs)
        return g and g.t
    def load(self, target, path, put):
        if path is None: return [], None
        for line, m in self.xsd.check(target, path): put(F("breach", "V XSD: " + m[:110], "line %s" % line, m, "", "loc.gov XSD"), None)
        if target not in ("ntriples", "turtle"):
            docs = READ[target](path)
            if target == "linked-art":
                for d in docs: d.valid += [("Linked Art schema: %s%s %s" % (d.node.get("type"), p, m), str(d.node.get(p.split(".")[1].rstrip("[]") if "." in p else m.split()[-1], ""))[:200]) for p, m in self.la.check(d.node)]
            return docs, None
        tr, bad = rdf.nt(path) if target == "ntriples" else (rdf.turtle(path), [])
        for b in bad[:20]: put(F("breach", "V N-Triples syntax", "line", b, "", "W3C N-Triples"), None)
        g = rdf.Graph(tr); return rdf.docs(g), g
    def paired(self, docs, recs, put, std):
        for a, n in Counter(d.ark for d in docs).items():
            if a and n > 1: put(F("false", "E one record written %d times" % n, "record", a, "", std), a)
        good = {}
        for d in docs:
            if d.ark is None: put(F("false", "E output record without an ARK", "record", str([c.value for c in d.claims][:3]), "", std), None)
            elif d.ark not in recs: put(F("false", "E output record that is not in the source", "record", d.ark, "", std), d.ark)
            else: good.setdefault(d.ark, d)
        return good
    def records(self, recs, good, fmt, target, loss, put, std, g=None):
        gone = defaultdict(Counter); absent = [a for a in recs if a not in good]; known = len(absent) <= refused_records(loss)
        for d in good.values(): d.graph = g
        for a, r in recs.items():
            d = good.get(a); refused = r.performance and target in lost.NO_RECORD
            if d is not None:
                d.loaded = self.loaded
                for k, path, v in rawcodes.raw(r, d): self.raw[fmt, target, k].append((a, path, v))
                isonames.decode(r, d)
                for f in checks.check(r, d, target): put(f, a)
            elif not known: put(F("breach", "M a record is absent from the output and the converter does not say so", "record", "%d absent, %d reported" % (len(absent), refused_records(loss)), "%s | %s" % (r.leader, r.raw("245", "243", "200")[:200]), std), a)
            for name, v, k, st in lost.missing(r, d, target):
                if d is None: st = "no record type" if refused else "record absent"
                elif st != "kept" and (target, name) in lost.NO_ELEMENT and st != "elsewhere": st = "no element"
                self.miss[(target, fmt, name, st)] += 1
                if st in ("missing", "altered", "truncated", "record absent"): gone[a][(name, k)] += 1; self.example.setdefault((target, fmt, name), {}).setdefault(a, v)
        each = by_record(loss) or {}
        for a, d in good.items():
            if a not in each: continue
            def tally(k, gone, a=a): x = self.other.setdefault((fmt, k), {}).setdefault(target, [0, 0, None]); x[0] += gone; x[1] += 1; x[2] = x[2] or (gone and a) or None
            for (name, k), n in lost.silent(recs[a], d, each[a], target, tally).items(): self.undeclared[(target, fmt, name)] += n; self.example.setdefault((target, fmt, name), {}).setdefault(a, recs[a].raw(k[1:4])[:80]); self.where.setdefault((target, fmt, name), a)
        for name, n in self.unsaid(gone, loss, fmt, target).items(): self.undeclared[(target, fmt, name)] += n
    def unsaid(self, gone, loss, fmt, target):
        """The losses that the converter does not report: record by record where its report of each is there, else on the totals of the file."""
        each = by_record(loss)
        if each is not None:
            left = {a: lost.unsaid(g, each.get(a, {}), fmt) for a, g in gone.items()}
            for a, g in left.items(): self.where.update({(target, fmt, n): a for n in g if (target, fmt, n) not in self.where})
            return sum(left.values(), Counter())
        self.by_record = False; return lost.undeclared(sum((Counter(dict.fromkeys(g, 1)) for g in gone.values()), Counter()), declared(loss), fmt)
    def graph(self, g, good, recs, put):
        for lv, fam, det, node, n in rdf.structure(g, self.vocab):
            f = F(lv, "V " + fam if fam.startswith("RDF") else "E " + fam, "graph", det, "", "LRMoo 1.0 / CIDOC CRM 7.1", str(node)); f["count"] = n; m = source.ARK.search(det); put(f, m and "Manifestation" in fam and m.group(1) or None)
        for a, f in compare.shared(g, list(good.values()), recs): put(f, a)
        for lv, fam, det, node, n, _ in form_graph.links(g): f = F(lv, "E " + fam, "graph", det, "", "CIDOC CRM 7.1, LRMoo 1.0", str(node)); f["count"] = n; put(f, None)
    def same_graph(self, path, nt, fmt, n):
        """Turtle is the same graph in another syntax: compared with the N-Triples, not checked twice."""
        put = lambda *a: self.put(F("breach", *a), None, fmt, "turtle")
        try: tt = rdf.turtle(path)
        except Exception as e: put("V output not well-formed", "document", str(e)[:200], path, "W3C Turtle"); return
        self.n[(fmt, "turtle", "in")] += n
        for t in sorted(tt ^ nt)[:20]: put("V Turtle and N-Triples state different graphs", "triple", "%s %s %s" % t, "only in " + ("Turtle" if t in tt else "N-Triples"), "RDF 1.1")
    def cross(self):
        for (fmt, t), ds in sorted(self.docs.items()):
            if t == "turtle": continue
            um = self.docs.get(("um", t), {}) if fmt == "im" else {}
            for a in ds.keys() & um.keys():
                for f in compare.contradictions(ds[a], um[a], self.recs["im"][a], self.recs["um"][a], t): self.put(f, a, "im+um", t)
            for a in ds.keys() & self.ref.keys():
                for f in compare.bnf_dc(ds[a], self.ref[a], t, self.recs[fmt][a]): self.put(f, a, fmt, t)
def declared(path):
    """The converter's own loss report of one file: {field: number}, its export edge."""
    if not path or not os.path.exists(path): return {}
    try: return json.load(open(path))["by-edge"]["export"]["by-source-field"]
    except (ValueError, KeyError) as e: print("no loss report:", path, e, file=sys.stderr); return {}

def by_record(path):
    """{ark: {field: number}}: the same report, asked for each record alone (lot.py, convert.clj), or None."""
    p = (path or "").replace(".report.json", ".records.jsonl")
    return {x["ark"]: x["fields"] for x in map(json.loads, open(p, encoding="utf-8"))} if os.path.exists(p) else None
def refused_records(path):
    """How many records of the file the converter says it did not write, in the text report beside the output. It names none."""
    p = (path or "").replace(".report.json", ".loss")
    if not os.path.exists(p): return 0
    said = [int(n) for l in open(p, encoding="utf-8") for n in re.findall(r"\((\d+) records? the target cannot write|refused (\d+)", l) for n in n if n]
    return max(said, default=0)

def loaded(work):
    """The transaction time given to the converter for this lot: <workdir>/loaded.txt, which convert.clj and convert.py write."""
    p = os.path.join(work, "loaded.txt"); return open(p).read().strip() if os.path.exists(p) else None
def check_source(run, work, src, targets):
    b = os.path.basename(src)[:-4]; fmt = b[:2]; recs = source.read(src, fmt); nt = None
    for t in targets:
        p = os.path.join(work, "out", b + "." + t)
        if not os.path.exists(p):
            if not os.path.exists(p + ".loss"): run.put(F("breach", "M no output and no report for a file of records", p, "%d records" % len(recs), src, "robustness"), None, fmt, t); continue
            p = None                         # converted, and the converter wrote no document: every record is absent
        if t == "turtle" and "ntriples" in targets and (p is None or nt is not None):      # the same graph: its losses are those of the N-Triples
            if p: run.same_graph(p, nt, fmt, len(recs))
            elif nt is not None: run.put(F("breach", "V Turtle and N-Triples state different graphs", "document", "no Turtle", "N-Triples written", "RDF 1.1"), None, fmt, t)
            continue
        r = run.check_file(recs, fmt, t, p, os.path.join(work, "out", b + "." + t + ".report.json"))
        if t == "ntriples": nt = r
BASE = None        # the Run that the processes start from: its schemas are read once
def one_source(job):
    import copy
    work, src, targets = job; r = copy.copy(BASE)
    r.find, r.miss, r.docs, r.recs, r.n, r.raw, r.other, r.undeclared, r.example, r.where = [], Counter(), {}, {}, Counter(), defaultdict(list), {}, Counter(), {}, {}
    check_source(r, work, src, targets); return {k: getattr(r, k) for k in ("find", "miss", "docs", "recs", "n", "raw", "other", "undeclared", "example", "where", "by_record")}
def check_all(run, work, pages, targets, jobs=None):
    """Every file, several at once: each in a process of its own, and the results put together in the order of the files."""
    global BASE
    BASE = run; jobs = min(len(pages), jobs or processors())
    if jobs < 2:
        for src in pages: check_source(run, work, src, targets)
        return
    with multiprocessing.get_context("fork").Pool(jobs, maxtasksperchild=4) as pool:
        for x in pool.imap(one_source, [(work, src, targets) for src in pages], 1): merged(run, x)
def merged(run, x):
    run.find += x["find"]; run.by_record = run.by_record and x["by_record"]
    for k in ("miss", "n", "undeclared"): getattr(run, k).update(x[k])
    for k in ("docs", "recs"):
        for a, d in x[k].items(): getattr(run, k).setdefault(a, {}).update(d)
    for k, v in x["raw"].items(): run.raw[k] += v
    for k, v in x["example"].items():
        for a, e in v.items(): run.example.setdefault(k, {}).setdefault(a, e)
    for k, v in x["where"].items(): run.where.setdefault(k, v)
    for k, by in x["other"].items():
        for t, (gone, n, a) in by.items(): y = run.other.setdefault(k, {}).setdefault(t, [0, 0, None]); y[0] += gone; y[1] += n; y[2] = y[2] or a
def free_memory():
    """In GB; 4 where the system does not say."""
    try: return int(re.search(r"MemAvailable:\s+(\d+)", open("/proc/meminfo").read()).group(1)) // 2 ** 20
    except (OSError, AttributeError): return 4
def processors():
    """One for each processor, where the memory allows 1 GB for each."""
    return max(1, min(os.cpu_count() or 1, free_memory()))
def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0]); ap.add_argument("workdir"); ap.add_argument("--vocab"); ap.add_argument("--bnf-dc"); ap.add_argument("--report"); ap.add_argument("--targets", default=",".join(TARGETS))
    o = ap.parse_args(); t0 = time.time(); run = Run(o.vocab, o.bnf_dc, loaded(o.workdir))
    check_all(run, o.workdir, sorted(glob.glob(os.path.join(o.workdir, "in", "*.xml"))), o.targets.split(","))
    run.cross(); report.write(run, o.report or os.path.join(o.workdir, "report"), time.time() - t0)
    c = Counter(f["level"] for f in run.find); u = sum(run.undeclared.values())
    print("%d false, %d breaches of a format, %d losses not declared, %d elements kept less than asked, %d to read, %d contradictions of the sources, %.0f s" % (c["false"], c["breach"], u, len(report.below(run)), c["read"], c["source"], time.time() - t0)); sys.exit(1 if c["false"] or c["breach"] or u else 0)
if __name__ == "__main__": main()
