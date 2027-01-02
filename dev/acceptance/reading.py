"""The reading by hand of criterion 10: 25 records of a lot, drawn at random by kind, each on a page with its source and its five outputs side by side.
Used by lot.py. The draw depends on the records of the lot alone: the same lot gives the same 25, and nobody chooses them.

<report>/reading/index.html lists them; <report>/reading/reading.tsv is the sheet of the reader: ark, kind, read (yes), miss (what the checker did not say; empty: nothing). It is
never written over, and lot.py counts it in the verdict."""
import csv, glob, hashlib, html, json, os, random, re
from collections import defaultdict
from lxml import etree
import rdf, source
from draw import TYPES as KIND
from report import HEAD, FMT
from source import fold, MXC
N = 25
def kinds(work, recs):
    """{kind: [ark]}: as the lot was drawn (lot.json), or by the document type of INTERMARC 009, or the content of 051."""
    p = os.path.join(work, "lot.json"); arks = {a for r in recs.values() for a in r}
    drawn = json.load(open(p, encoding="utf-8")).get("lot", {}) if os.path.exists(p) else {}
    if drawn: return {k: sorted(set(v) & arks) for k, v in drawn.items() if set(v) & arks}
    out = defaultdict(list)
    for a in sorted(arks):
        r = recs.get("im", {}).get(a) or recs["um"][a]; out["performance" if r.performance else "+".join(sorted(r.content)) or "no content stated"].append(a)
    return dict(out)
TURN = 1        # --reading 2: the 25 records after those of the first reading, for a lot that is read again once its causes are corrected
def draw(by, n=N):
    """One of each kind in turn, until there are n: [(kind, ark)]"""
    n *= TURN
    rnd = random.Random(hashlib.sha256(" ".join(sorted(a for v in by.values() for a in v)).encode()).hexdigest()); left = {k: rnd.sample(sorted(v), len(v)) for k, v in sorted(by.items())}; order = rnd.sample(sorted(left), len(left)); out = []
    while len(out) < n and any(left.values()): out += [(k, left[k].pop()) for k in order if left[k]][:n - len(out)]
    return out[n - n // TURN:]

# ------------------------------------------------------------ one record, as lines of text
e_ = lambda s: html.escape(str(s), quote=False)
def marc(rec_el, ns, said=None):
    """A MARC record; said: all that the outputs say, to mark the words that stand in none of them."""
    out = ["LDR " + e_(rec_el.findtext(ns + "leader"))] + ["%s    %s" % (c.get("tag"), e_(c.text or "")) for c in rec_el.iter(ns + "controlfield")]
    for d in rec_el.iter(ns + "datafield"):
        sub = lambda s: ("<b>$%s</b> %s" % (s.get("code"), '<u title="these words stand in no output of this record">%s</u>' % e_(s.text or "") if said and fold(s.text or "") and fold(s.text) not in said else e_(s.text or "")))
        out.append("%s %s %s" % (d.get("tag"), ((d.get("ind1") or " ") + (d.get("ind2") or " ")).replace(" ", "#"), " ".join(map(sub, d))))
    return "\n".join(out)
def tree(x, d=0, k=""):
    """Linked Art: one line for each thing, its type and its label."""
    pad = "  " * d
    if isinstance(x, list): return [l for y in x for l in tree(y, d, k)]
    if not isinstance(x, dict): return ["%s%s: %s" % (pad, k, e_(x))] if k != "@context" else []
    head = "%s%s: <b>%s</b> %s %s" % (pad, k, e_(x.get("type", "")), e_(x.get("_label", "")), "<i>%s</i>" % e_(x["id"]) if "id" in x else "")
    return [head] + [l for a, v in x.items() if a not in ("type", "_label", "id", "@context") for l in tree(v, d + 1, a)]
def graph(g, n, seen, d=0, k=""):
    """RDF: what the Manifestation is linked to, each node opened once."""
    pad = "  " * d; short = lambda p: rdf.short(p)
    if n[:1] == '"': return ["%s%s: %s" % (pad, k, e_(rdf.lit(n)))]
    out = ["%s%s: <b>%s</b> <i>%s</i>%s" % (pad, k, e_("/".join(sorted(g.ty.get(n, ())))), e_(n.strip("<>")), " (above)" if n in seen and g.ty.get(n) else "")]
    if n in seen: return out
    seen.add(n)
    for p, o in sorted((p, o) for p, o in g.by.get(n, ()) if short(p) != "type"): out += graph(g, o, seen, d + 1, short(p))
    if d < 2: out += [l for p, s in sorted(g.to.get(n, ())) if s not in seen and short(p).split("_")[0] in ("R24", "R27", "R17", "R16", "R3", "P16", "P140", "P108") for l in graph(g, s, seen, d + 1, "is " + short(p) + " of")]
    return out
class Links:
    def __init__(self, path):
        self.g = rdf.Graph(rdf.nt(path)[0]); self.ty = self.g.ty; self.by, self.to = defaultdict(list), defaultdict(list)
        for s, p, o in self.g.t: self.by[s].append((p, o)); self.to[o].append((p, s))
def record(work, fmt, b, a):
    """{column: text} of one record of a file."""
    base = os.path.join(work, "out", b + "."); out = {}; exists = lambda t: os.path.exists(base + t)
    plain = lambda r: e_(re.sub(r'\n\s*\n', "\n", re.sub(r' xmlns(:\w+)?="[^"]*"', "", etree.tostring(r, encoding="unicode", pretty_print=True))).strip()); held = lambda r: a in "".join(r.itertext())
    for t in ("dc", "mods", "marc21"):
        r = next((r for r in etree.parse(base + t).getroot() if held(r)), None) if exists(t) else None
        if r is not None: out[t] = marc(r, "{http://www.loc.gov/MARC21/slim}") if t == "marc21" else plain(r)
    if exists("ntriples"):
        x = Links(base + "ntriples"); n = next((n for n in sorted(x.ty) if ("F3_Manifestation" in x.ty[n] or "F31_Performance" in x.ty[n]) and a in rdf.arks(x.g, n)), None) or next((n for n in sorted(x.ty) if n[:1] == "<" and a in rdf.arks(x.g, n)), None)
        if n: out["ntriples"] = "\n".join(graph(x, n, set(), 0, "the resource"))
    if exists("linked-art"):
        l = next((l for l in open(base + "linked-art", encoding="utf-8") if a in l), None)
        if l: out["linked-art"] = "\n".join(tree(json.loads(l), 0, "the resource"))
    said = fold(re.sub("<[^>]*>", " ", html.unescape(" ".join(out.values())))) + " ".join(fold(html.unescape(re.sub("<[^>]*>", "", v))) for v in out.values())
    r = next(r for r in etree.parse(os.path.join(work, "in", b + ".xml"), source.PARSER).iter(MXC + "record") if a in (r.get("id") or "")); return {"source": marc(r, MXC, said), **out}
STYLE = """<meta charset="utf-8"><meta name="viewport" content="width=device-width"><style>body{font:15px/1.4 system-ui,sans-serif;margin:1rem;color:#1a1a1a;background:#fff}main{display:grid;grid-template-columns:minmax(24rem,2fr) 3fr;gap:1rem}
.source{position:sticky;top:0;align-self:start;max-height:100vh;overflow:auto}pre{white-space:pre-wrap;overflow-wrap:anywhere;font:12.5px/1.45 ui-monospace,monospace;background:#f6f6f4;padding:.6rem;margin:.3rem 0 1rem}u{text-decoration:underline wavy #b00}i{color:#767676;font-style:normal;font-size:.85em}h2,h3{margin:.4rem 0}</style>"""
def page(no, kind, a, cols, found):
    out = ["<!doctype html><html lang=\"en\"><title>%d. %s</title>%s<h1>%d. %s, %s</h1><p>Does each output say what the source says, and only that? Underlined: words of the source that stand in no output. <a href=\"index.html\">All records</a></p>" % (no, a, STYLE, no, a, e_(kind))]
    for fmt, c in cols.items():
        out.append("<h2>%s</h2><main><section class=\"source\"><h3>Source</h3><pre>%s</pre></section><section>" % (FMT[fmt], c["source"]))
        out += ["<h3>%s</h3><pre>%s</pre>" % (HEAD[t], c.get(t) or "no output for this record") for t in HEAD] + ["</section></main>"]
    out.append("<details><summary>What the checker says of this record (to open after the reading): %d</summary><pre>%s</pre></details></html>" % (len(found), "\n".join(e_("%s→%s  %s: %s  [%s = %s]" % (f["from"], f["target"], f["level"], f["family"], f["element"], str(f["output"])[:150])) for f in found) or "nothing"))
    return "\n".join(out)
def folder(out): return os.path.join(out, "reading" + ("-%d" % TURN if TURN > 1 else ""))
def sheet(out): return os.path.join(folder(out), "reading.tsv")
def write(run, work, out):
    """Draws the records and writes their pages. -> [(kind, ark)]"""
    d = folder(out); os.makedirs(d, exist_ok=True); picked = draw(kinds(work, run.recs)); where = {}
    for old in glob.glob(os.path.join(d, "*.html")): os.remove(old)
    for p in sorted(glob.glob(os.path.join(work, "in", "*.xml"))):
        b = os.path.basename(p)[:-4]; text = open(p, encoding="utf-8").read(); where.update({(b[:2], a): b for _, a in picked if a in run.recs.get(b[:2], {}) and re.search(r'id="[^"]*' + a, text)})
    rows = []
    for no, (k, a) in enumerate(picked, 1):
        cols = {fmt: record(work, fmt, where[fmt, a], a) for fmt in FMT if (fmt, a) in where}; name = "%02d-%s.html" % (no, a); rows.append('<li><a href="%s">%s</a>, %s (%s)</li>' % (name, a, e_(KIND.get(k, k)), ", ".join(FMT[f] for f in cols)))
        with open(os.path.join(d, name), "w", encoding="utf-8") as f: f.write(page(no, KIND.get(k, k), a, cols, [x for x in run.find if x["ark"] == a and x["level"] in ("false", "breach", "read")]))
    with open(os.path.join(d, "index.html"), "w", encoding="utf-8") as f: f.write("<!doctype html><html lang=\"en\"><title>Reading by hand</title>%s<h1>Reading by hand: %d records</h1><p>Read each page in full, then write <code>yes</code> in the column <code>read</code> of <code>%s</code>, and in <code>miss</code> what is wrong and the checker does not say. One miss fails the lot.</p><ol>%s</ol></html>" % (STYLE, len(rows), e_(sheet(out)), "\n".join(rows)))
    if not os.path.exists(sheet(out)):
        with open(sheet(out), "w", encoding="utf-8", newline="") as f: csv.writer(f, delimiter="\t").writerows([("ark", "kind", "read", "miss")] + [(a, KIND.get(k, k), "", "") for k, a in picked])
    return picked
def result(out, picked):
    """(read, misses) of the sheet, for the records that were drawn."""
    if not os.path.exists(sheet(out)): return 0, []
    rows = [r for r in csv.DictReader(open(sheet(out), encoding="utf-8", newline=""), delimiter="\t") if r.get("ark") in {a for _, a in picked}]
    return len({r["ark"] for r in rows if (r.get("read") or "").strip().lower() in ("yes", "oui", "x")}), ["%s: %s" % (r["ark"], r["miss"]) for r in rows if (r.get("miss") or "").strip()]
